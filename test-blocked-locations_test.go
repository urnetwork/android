package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The blocked locations screen is the sdk's BlockedLocationsViewController
// (sdk blocked_locations_view_controller_test.go): the blocked list, the
// countries a block can add (every provider country not blocked yet, matched
// by the sheet's search, whatever the location list's search or post-quantum
// filter), and the blocks and unblocks with their errors. This app took the
// candidates from the location list's current countries, searched and
// post-quantum filtered, and kept its own model of the edits (owner
// 2026-12-08: "Fix now, through the SDK"). These read the Kotlin, which can't
// run here, with its comments blanked.
// Run: GOWORK=off go test -count=1 test-blocked-locations_test.go

const blockedSourceRoot = "app/app/src/main/java/com/bringyour/network"

func blockedRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// The Kotlin with its comments blanked, every run of white space one space.
func blockedCode(source string) string {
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

func blockedKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(blockedRoot(t), blockedSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return blockedCode(string(data))
}

// Each part occurs after the one before it.
func blockedInOrder(t *testing.T, where, code string, parts ...string) {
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

func TestBlockedLocationsScreenDrawsTheSdkController(t *testing.T) {
	model := blockedKotlin(t, "ui/blocked_regions/BlockedRegionsViewModel.kt")
	// each report asks for a reading, read off the main thread and published
	// on it (ConflatedSnapshot), as the stats screens' are (factury
	// crash/android A12; android a4cf2a93a): the snapshot with the blocked
	// list and every candidate country is many calls over JNI
	blockedInOrder(t, "BlockedRegionsViewModel.kt", model,
		"val vc = deviceManager.device?.api?.openBlockedLocationsViewController()",
		"val snapshot = ConflatedSnapshot(",
		"scope = viewModelScope,",
		"readContext = Dispatchers.Default,",
		"read = { readSnapshot(vc) },",
		"publish = { reading -> reading?.let { publish(it) } },",
		"controllerSub = vc.addBlockedLocationsListener { snapshot.request() }",
		"vc.start()",
	)
	// the snapshot is read in the reading only, never on the main thread
	if n := strings.Count(model, "vc.snapshot"); n != 1 || !strings.Contains(model,
		"private fun readSnapshot(vc: BlockedLocationsViewController): BlockedLocationsReading? { val snapshot = vc.snapshot ?: return null") {
		t.Errorf("BlockedRegionsViewModel.kt reads the controller's snapshot outside its reading (%d reads)", n)
	}
	for _, part := range []string{
		"_candidates.value = reading.candidates", "snapshot.candidates",
		"candidatesNotice = snapshot.candidatesNotice", "_candidatesNotice.value = reading.candidatesNotice",
		"Sdk.BlockedLocationsErrorBlockFailed", "Sdk.BlockedLocationsErrorUnblockFailed",
		"controller?.block(location)", "controller?.unblock(it)", "controller?.setCandidateQuery(query)",
	} {
		if !strings.Contains(model, part) {
			t.Errorf("BlockedRegionsViewModel.kt no longer has %q", part)
		}
	}
	sheet := blockedKotlin(t, "ui/blocked_regions/AddBlockedLocationSheet.kt")
	blockedInOrder(t, "AddBlockedLocationSheet.kt", sheet,
		"when (candidatesNotice) {",
		"Sdk.LocationsFeedNoticeLoading ->",
		"Sdk.LocationsFeedNoticeFailed ->",
		"Sdk.LocationsFeedNoticeNoResults ->",
		"itemsIndexed( candidates,",
	)
	if strings.Contains(sheet, "hiltViewModel()") {
		t.Error("the add sheet still has a view model of its own: the candidates and their search are the sdk's")
	}
	nav := blockedKotlin(t, "ui/MainNavHost.kt")
	if strings.Contains(nav, "countries = locationsListViewModel.connectCountries") {
		t.Error("the blocked locations screen still takes the location list's countries")
	}
}

// No Kotlin keeps a copy of the screen's rules or asks the Api for it.
func TestBlockedLocationsNoAppCopy(t *testing.T) {
	for _, gone := range []string{
		"ui/blocked_regions/BlockedRegionsModel.kt",
		"ui/blocked_regions/AddBlockedLocationViewModel.kt",
	} {
		if _, err := os.Stat(filepath.Join(blockedRoot(t), blockedSourceRoot, gone)); err == nil {
			t.Errorf("%s is back: the screen's rules are the sdk controller's", gone)
		}
	}
	err := filepath.WalkDir(filepath.Join(blockedRoot(t), "app/app/src/main"), func(path string, entry fs.DirEntry, err error) error {
		if err != nil || entry.IsDir() || !strings.HasSuffix(path, ".kt") {
			return err
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		code := blockedCode(string(data))
		for _, call := range []string{"getNetworkBlockedLocations", "networkBlockLocation(", "networkUnblockLocation("} {
			if strings.Contains(code, call) {
				rel, _ := filepath.Rel(blockedRoot(t), path)
				t.Errorf("%s still calls %s itself", rel, call)
			}
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
}
