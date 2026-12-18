package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The create network form's name check is the sdk's: its
// NetworkNameValidationViewController debounces, checks, times out and re-runs
// a failed check, and decides whether the name allows create (sdk
// network_name_check.go; owner 2026-12-08: "Fix now, through the SDK").
// Android ran its own copy (ui/login/NetworkNameCheck.kt) behind a 500 ms
// debounce of its own, showed checking while it re-ran a failed check, and
// held Continue disabled while it did (!isValidatingNetworkName), up to 45 s.
// Apple, Windows and Linux kept Create usable through the re-runs.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-network-name-check_test.go

const nameCheckSourceRoot = "app/app/src"

func nameCheckRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func nameCheckCode(source string) string {
	var code strings.Builder
	inLineComment := false
	inBlockComment := false
	inString := false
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
			} else if c == '\n' {
				code.WriteByte(c)
			}
		case inString:
			if c == '\\' && i+1 < len(source) {
				code.WriteString("  ")
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
			} else {
				code.WriteByte(' ')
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
	return code.String()
}

func nameCheckKotlin(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(nameCheckRoot(t), nameCheckSourceRoot, rel))
	if err != nil {
		t.Fatal(err)
	}
	return nameCheckCode(string(data))
}

// The text from `start` to the first `end` after it, or fails.
func nameCheckBetween(t *testing.T, source string, start string, end string) string {
	t.Helper()
	at := strings.Index(source, start)
	if at < 0 {
		t.Fatalf("no %q", start)
	}
	stop := strings.Index(source[at:], end)
	if stop < 0 {
		t.Fatalf("no %q after %q", end, start)
	}
	return source[at : at+stop]
}

// The app's own name check: its class and its state enum, as words.
var nameCheckAppCopy = regexp.MustCompile(`\bNetworkNameCheck\(|\bNetworkNameCheckState\.`)

const (
	nameCheckViewModel = "main/java/com/bringyour/network/ui/login/LoginCreateNetworkViewModel.kt"
	nameCheckForm      = "main/java/com/bringyour/network/ui/login/LoginCreateNetwork.kt"
)

// The form's view model reports each edit to the sdk's name check and draws
// its snapshot; it keeps no state machine, timer or debounce of its own.
func TestNetworkNameCheckViewModelDrawsTheSdks(t *testing.T) {
	model := nameCheckKotlin(t, nameCheckViewModel)
	for _, want := range []string{
		"networkNameValidationVc?.setNetworkName(",
		"networkNameValidationVc?.networkNameCheck",
		"snapshot.allowsCreate",
		"addNetworkNameCheckListener(",
	} {
		if !strings.Contains(model, want) {
			t.Errorf("LoginCreateNetworkViewModel does not draw the sdk's name check: missing %s", want)
		}
	}
	if found := nameCheckAppCopy.FindString(model); found != "" {
		t.Errorf("LoginCreateNetworkViewModel still runs its own name check: %s", found)
	}
	for _, gone := range []string{".networkCheck(", "delay("} {
		if strings.Contains(model, gone) {
			t.Errorf("LoginCreateNetworkViewModel still runs its own name check: %s", gone)
		}
	}
}

// Continue follows the sdk's allows create alone: a re-run of a failed check
// no longer disables it, and the form keeps no length rule or debounce of its
// own.
func TestNetworkNameCheckContinueFollowsTheSdk(t *testing.T) {
	form := nameCheckKotlin(t, nameCheckForm)
	gate := nameCheckBetween(t, form, "val isBtnEnabled = when(params)", "val createNetworkErrorMsg")
	if !strings.Contains(gate, "networkNameIsValid") {
		t.Error("Continue does not read the sdk's allows create (networkNameIsValid)")
	}
	for _, gone := range []string{"isValidatingNetworkName", "networkNameErrorExists", "networkName.text.length"} {
		if strings.Contains(gate, gone) {
			t.Errorf("Continue still decides the name itself: %s", gone)
		}
	}

	field := nameCheckBetween(t, form, "label = stringResource(id = R.string.network_name_label)", "placeholder =")
	if !strings.Contains(field, "validateNetworkName(newNetworkName.text)") {
		t.Error("an edit of the name field does not reach the name check")
	}
	if strings.Contains(field, "delay(") || strings.Contains(form, "debounceJob") {
		t.Error("the field still debounces the check itself; the sdk does")
	}
	if !strings.Contains(form, "R.string.network_name_check_failed") {
		t.Error("a failed check no longer reads network_name_check_failed")
	}
}

// The app's copy is gone, from the main source set and every flavor.
func TestNetworkNameCheckHasNoAppCopy(t *testing.T) {
	root := filepath.Join(nameCheckRoot(t), nameCheckSourceRoot)
	if _, err := os.Stat(filepath.Join(root, "main/java/com/bringyour/network/ui/login/NetworkNameCheck.kt")); err == nil {
		t.Error("ui/login/NetworkNameCheck.kt, the app's own name check, is back")
	}
	scanned := 0
	err := filepath.Walk(root, func(path string, info os.FileInfo, err error) error {
		if err != nil {
			return err
		}
		if info.IsDir() || !strings.HasSuffix(path, ".kt") || strings.Contains(path, string(filepath.Separator)+"test"+string(filepath.Separator)) {
			return nil
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		scanned += 1
		if found := nameCheckAppCopy.FindString(nameCheckCode(string(data))); found != "" {
			rel, _ := filepath.Rel(root, path)
			t.Errorf("%s still uses the app's own name check: %s", rel, found)
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if scanned < 100 {
		t.Fatalf("scanned %d Kotlin files; the app has hundreds", scanned)
	}
}
