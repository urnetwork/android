package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The network reliability window is read off the main thread, and the
// screens draw a plain reading of it (factury crash/android A23). The window
// is a gomobile object and each of its values is a call over JNI. The view
// model read the window in a main launch, and the screens read its lists one
// item at a time in a LaunchedEffect, its chart runs in the composition and
// its mean at each composition, all on the main thread, at the open and every
// 30 s while they showed: Play Android vitals anr-ccf839bf had the main thread
// inside GetNetworkReliabilityResult.getReliabilityWindow, the A12 class the
// stats view models were fixed for. These read the Kotlin, which can't run
// here, with its comments blanked:
//   - the view model reads the window and its values only inside a launch on
//     Dispatchers.Default, through readNetworkReliability, and publishes the
//     reading;
//   - no app source but NetworkReliabilityReading.kt names the window's sdk
//     types or the sdk's chart read, so no screen can read the window again.
// Run: GOWORK=off go test -count=1 test-reliability-off-main_test.go

const reliabilityOffMainSourceRoot = "app/app/src/main/java/com/bringyour/network"

func reliabilityOffMainRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Join(filepath.Dir(source), reliabilityOffMainSourceRoot)
}

// Kotlin source with its comments blanked, every run of white space one space.
func reliabilityOffMainCode(source string) string {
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

func reliabilityOffMainKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(reliabilityOffMainRoot(t), name))
	if err != nil {
		t.Fatal(err)
	}
	return reliabilityOffMainCode(string(data))
}

// The block that opens at the first `{` at or after `at`, its braces excluded.
func reliabilityOffMainBlock(code string, at int) string {
	open := strings.Index(code[at:], "{")
	if open < 0 {
		return ""
	}
	open += at
	depth := 0
	for i := open; i < len(code); i++ {
		switch code[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return strings.TrimSpace(code[open+1 : i])
			}
		}
	}
	return ""
}

func TestNetworkReliabilityWindowIsReadOffTheMainThread(t *testing.T) {
	const where = "ui/shared/viewmodels/NetworkReliabilityViewModel.kt"
	code := reliabilityOffMainKotlin(t, where)

	// the window is read in exactly one place, and that place is a launch
	// off the main thread that reads it through readNetworkReliability
	if n := strings.Count(code, "result.reliabilityWindow"); n != 1 {
		t.Fatalf("%s reads the window %d times, expected once, in the off-main reading", where, n)
	}
	launch := strings.Index(code, "viewModelScope.launch(Dispatchers.Default)")
	if launch < 0 {
		t.Fatalf("%s no longer reads the window in a launch on Dispatchers.Default", where)
	}
	reading := reliabilityOffMainBlock(code, launch)
	if !strings.Contains(reading, "_reliabilityWindow.value = result.reliabilityWindow?.let { readNetworkReliability(it) }") {
		t.Errorf("%s: the off-main launch no longer publishes readNetworkReliability's reading: %s", where, reading)
	}
	// what the screens collect is the plain reading, never the gomobile window
	if !strings.Contains(code, "val reliabilityWindow: StateFlow<NetworkReliabilityReading?>") {
		t.Errorf("%s no longer publishes a NetworkReliabilityReading", where)
	}
}

func TestNoScreenReadsTheReliabilityWindow(t *testing.T) {
	const reader = "ui/wallet/NetworkReliabilityReading.kt"
	// the window's sdk types and the sdk's chart read, by any import or name
	sdkReads := regexp.MustCompile(`\b(ReliabilityWindow|ReliabilityChartRunList|CountryMultiplier|reliabilityChartOf)\b`)
	root := reliabilityOffMainRoot(t)
	readerFound := false
	err := filepath.WalkDir(root, func(path string, entry os.DirEntry, err error) error {
		if err != nil {
			return err
		}
		if entry.IsDir() || !strings.HasSuffix(path, ".kt") {
			return nil
		}
		rel, err := filepath.Rel(root, path)
		if err != nil {
			return err
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		code := reliabilityOffMainCode(string(data))
		if filepath.ToSlash(rel) == reader {
			readerFound = true
			if !strings.Contains(code, "internal fun readNetworkReliability(window: ReliabilityWindow): NetworkReliabilityReading") {
				t.Errorf("%s no longer reads the window into a NetworkReliabilityReading", reader)
			}
			return nil
		}
		// the view model's poll names readNetworkReliability, and the
		// fetch and poll functions name the window in their names only
		for _, match := range sdkReads.FindAllString(code, -1) {
			t.Errorf("%s names %s: only %s reads the reliability window, off the main thread", rel, match, reader)
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if !readerFound {
		t.Fatalf("%s not found", reader)
	}
}
