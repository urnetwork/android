package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// What the location list says when it is loading, failed or found nothing is
// the sdk's (LocationsViewController.GetSnapshot: LocationsSnapshot's
// FeedNotice and the rows that show; sdk locations_feed_notice_test.go). This
// app replaced the rows with its "check internet" card on any error, a failed
// refresh of a usable list included, and on a cold load, whose rows are empty
// (owner 2026-12-08: "Fix now, through the SDK"). These read the Kotlin, which
// can't run here, with its comments blanked:
//   - the view model takes its rows and the notice from the snapshot, and asks
//     for a query through the sdk's setQuery, which retries a failure;
//   - the location screens pass the notice to the list, which draws the error
//     card and the "no locations" line from it.
// Run: GOWORK=off go test -count=1 test-location-feed-notice_test.go

const locationFeedSourceRoot = "app/app/src/main/java/com/bringyour/network/ui/connect"

func locationFeedRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// The Kotlin with its comments blanked, every run of white space one space.
func locationFeedKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(locationFeedRoot(t), locationFeedSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	source := string(data)
	var code strings.Builder
	inLineComment, inBlockComment, inString := false, false, false
	for i := 0; i < len(source); i++ {
		c := source[i]
		switch {
		case inLineComment:
			if c == '\n' {
				inLineComment = false
				code.WriteByte(c)
			}
		case inBlockComment:
			if c == '*' && i+1 < len(source) && source[i+1] == '/' {
				inBlockComment = false
				i++
			}
		case inString:
			code.WriteByte(c)
			if c == '\\' && i+1 < len(source) {
				code.WriteByte(source[i+1])
				i++
			} else if c == '"' || c == '\n' {
				inString = false
			}
		default:
			if strings.HasPrefix(source[i:], "//") {
				inLineComment = true
				i++
			} else if strings.HasPrefix(source[i:], "/*") {
				inBlockComment = true
				i++
			} else {
				if c == '"' {
					inString = true
				}
				code.WriteByte(c)
			}
		}
	}
	return strings.Join(strings.Fields(code.String()), " ")
}

// The text from `from` to the first `to` after it.
func locationFeedSection(t *testing.T, where, code, from, to string) string {
	t.Helper()
	start := strings.Index(code, from)
	if start < 0 {
		t.Fatalf("%s no longer has %q", where, from)
	}
	end := strings.Index(code[start:], to)
	if end < 0 {
		t.Fatalf("%s: no %q after %q", where, to, from)
	}
	return code[start : start+end+len(to)]
}

// Each part occurs after the one before it.
func locationFeedInOrder(t *testing.T, where, code string, parts ...string) {
	t.Helper()
	at := 0
	for _, part := range parts {
		i := strings.Index(code[at:], part)
		if i < 0 {
			t.Fatalf("%s: %q is missing, or not after the parts before it %q", where, part, parts)
		}
		at += i + len(part)
	}
}

func TestLocationListTakesTheSdkSnapshot(t *testing.T) {
	model := locationFeedKotlin(t, "LocationsListViewModel.kt")
	listener := locationFeedSection(t, "LocationsListViewModel.kt", model,
		"private fun addFilteredLocationsListener(vc: LocationsViewController) {", "private fun clearLocations()")
	locationFeedInOrder(t, "the locations listener", listener,
		"val snapshot = vc.snapshot",
		"(if (snapshot.showLocations) snapshot.locations else null)?.let {",
		"_feedNotice.value = snapshot.feedNotice",
		"FilterLocationsState.fromString(snapshot.state)",
	)
	filter := locationFeedSection(t, "LocationsListViewModel.kt", model,
		"val filterLocations:(String) -> Unit = { search ->", "}")
	if !strings.Contains(filter, "locationsVc?.setQuery(search)") {
		t.Fatal("a search no longer asks through the sdk's setQuery")
	}
	if strings.Contains(filter, "FilterLocationsState.Error") || strings.Contains(filter, "filterLocations(search)") {
		t.Fatal("the search still decides itself when to ask again")
	}
}

func TestLocationScreensDrawTheSdkNotice(t *testing.T) {
	for _, screen := range []string{"ConnectScreen.kt", "BrowseLocationsScreen.kt"} {
		code := locationFeedKotlin(t, screen)
		if !strings.Contains(code, ".feedNotice }.collectAsState()") || !strings.Contains(code, "feedNotice = feedNotice,") {
			t.Errorf("%s no longer passes the sdk's notice to the location list", screen)
		}
	}
	browse := locationFeedKotlin(t, "BrowseLocations.kt")
	if !strings.Contains(browse, "if (if (feedNotice != null) feedNotice == Sdk.LocationsFeedNoticeFailed else") {
		t.Fatal("the browse screen no longer shows the error card from the sdk's notice")
	}
	list := locationFeedKotlin(t, "LocationsList.kt")
	locationFeedInOrder(t, "LocationsList.kt", list,
		"val failed = if (feedNotice != null) feedNotice == Sdk.LocationsFeedNoticeFailed else",
		"val noResults = if (feedNotice != null) feedNotice == Sdk.LocationsFeedNoticeNoResults else",
		"if (failed) {",
		"FetchLocationsError(",
		"} else if (noResults) {",
		"NoLocationsFound()",
	)
}
