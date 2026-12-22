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
	// a report asks for a reading of the snapshot, made off the main thread:
	// the rows, their counts, the notice and the state of one snapshot
	listener := locationFeedSection(t, "LocationsListViewModel.kt", model,
		"private fun addFilteredLocationsListener(vc: LocationsViewController) {", "init {")
	locationFeedInOrder(t, "the locations listener", listener,
		"ConflatedSnapshot(",
		"readContext = Dispatchers.Default,",
		"read = { readLocations(vc) },",
		"publishLocations(it)",
		"vc.addFilteredLocationsListener { _, _ -> readings.request() }",
	)
	reading := locationFeedSection(t, "LocationsListViewModel.kt", model,
		"private fun readLocations(vc: LocationsViewController): LocationsReading? {", "private fun publishLocations(")
	locationFeedInOrder(t, "the locations reading", reading,
		"val snapshot = vc.snapshot",
		"if (snapshot.showLocations) snapshot.locations else null",
		"providerCounts = providerCounts,",
		"feedNotice = snapshot.feedNotice,",
		"FilterLocationsState.fromString(snapshot.state)",
	)
	if n := strings.Count(model, "vc.snapshot"); n != 1 {
		t.Errorf("the snapshot is read in %d places, not only in the reading", n)
	}
	publish := locationFeedSection(t, "LocationsListViewModel.kt", model,
		"private fun publishLocations(reading: LocationsReading) {", "private fun addFilteredLocationsListener(")
	locationFeedInOrder(t, "the locations drawn", publish,
		"providerCounts = reading.providerCounts",
		"_feedNotice.value = reading.feedNotice",
		"reading.state?.let { _filterLocationsState.value = it }",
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
	for _, screen := range []string{"ConnectScreen.kt", "BrowseLocationsScreen.kt", "AdvancedSettings.kt"} {
		code := locationFeedKotlin(t, screen)
		if !strings.Contains(code, ".feedNotice }.collectAsState()") || !strings.Contains(code, "feedNotice = feedNotice,") {
			t.Errorf("%s no longer passes the sdk's notice to the location list", screen)
		}
	}
	browse := locationFeedKotlin(t, "BrowseLocations.kt")
	if !strings.Contains(browse, "if (feedNotice == Sdk.LocationsFeedNoticeFailed) {") {
		t.Fatal("the browse screen no longer shows the error card from the sdk's notice")
	}
	list := locationFeedKotlin(t, "LocationsList.kt")
	locationFeedInOrder(t, "LocationsList.kt", list,
		"val failed = feedNotice == Sdk.LocationsFeedNoticeFailed",
		"val noResults = feedNotice == Sdk.LocationsFeedNoticeNoResults",
		"if (failed) {",
		"FetchLocationsError(",
		"} else if (noResults) {",
		"NoLocationsFound()",
	)
}

// Every location list draws the sdk's notice (the follow-up to
// fix/location-feed-1208): the Advanced editor's backup picker reads the feed
// as the location chooser does, so the notice is every caller's to pass, and
// the list's older reading, kept only for that picker, is gone: no error card
// from the old state, and no "no locations" line or error card guessed from
// empty rows and the query.
func TestEveryLocationListDrawsTheSdkNotice(t *testing.T) {
	dir := filepath.Join(locationFeedRoot(t), locationFeedSourceRoot)
	entries, err := os.ReadDir(dir)
	if err != nil {
		t.Fatal(err)
	}
	callers := 0
	for _, entry := range entries {
		if !strings.HasSuffix(entry.Name(), ".kt") {
			continue
		}
		code := locationFeedKotlin(t, entry.Name())
		for at := strings.Index(code, "BrowseLocations("); at >= 0; {
			if !strings.HasSuffix(code[:at], "fun ") {
				callers++
				// the call's arguments, to its closing parenthesis
				depth := 0
				end := at
				for i := at + len("BrowseLocations"); i < len(code); i++ {
					if code[i] == '(' {
						depth++
					} else if code[i] == ')' {
						depth--
						if depth == 0 {
							end = i
							break
						}
					}
				}
				if !strings.Contains(code[at:end], "feedNotice = feedNotice,") {
					t.Errorf("%s shows a location list without the sdk's notice", entry.Name())
				}
				if !strings.Contains(code, ".feedNotice }.collectAsState()") {
					t.Errorf("%s does not read the sdk's notice", entry.Name())
				}
			}
			next := strings.Index(code[at+1:], "BrowseLocations(")
			if next < 0 {
				break
			}
			at += 1 + next
		}
	}
	if callers < 3 {
		t.Fatalf("found %d location lists: the chooser, the dialog and the backup picker should each show one", callers)
	}
	browse := locationFeedKotlin(t, "BrowseLocations.kt")
	list := locationFeedKotlin(t, "LocationsList.kt")
	for name, code := range map[string]string{"BrowseLocations.kt": browse, "LocationsList.kt": list} {
		if !strings.Contains(code, "feedNotice: String,") {
			t.Errorf("%s takes the notice as optional", name)
		}
		for _, older := range []string{"feedNotice != null", "fetchLocationsState == FilterLocationsState.Error", "noRows", "feedNotice: String? = null"} {
			if strings.Contains(code, older) {
				t.Errorf("%s keeps the list's older reading (%s)", name, older)
			}
		}
	}
}
