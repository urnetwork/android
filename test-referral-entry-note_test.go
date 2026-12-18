package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// A sign-up referral code whose check failed (the sdk ReferralCodeEntry's
// check_failed) shows a neutral note, not a red error: the code still goes
// with network create, and the server checks it there (coordinator,
// 2026-12-08, under the owner's "Fix now, through the SDK"). The field drew it
// as rejected, in red, with "Something went wrong".
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked and white space collapsed.
// Run: GOWORK=off go test -count=1 test-referral-entry-note_test.go

func entryNoteCode(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network", name))
	if err != nil {
		t.Fatal(err)
	}
	var code strings.Builder
	text := string(data)
	inLineComment, inBlockComment, inString := false, false, false
	for i := 0; i < len(text); i++ {
		c := text[i]
		switch {
		case inLineComment:
			if c == '\n' {
				inLineComment = false
				code.WriteByte(c)
			}
		case inBlockComment:
			if c == '*' && i+1 < len(text) && text[i+1] == '/' {
				inBlockComment = false
				i++
			}
		case inString:
			if c == '\\' && i+1 < len(text) {
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
			}
		default:
			if strings.HasPrefix(text[i:], "//") {
				inLineComment = true
				i++
			} else if strings.HasPrefix(text[i:], "/*") {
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

func TestReferralCheckFailedIsANeutralNote(t *testing.T) {
	const controller = "ui/components/referral/ReferralCodeInputController.kt"
	code := entryNoteCode(t, controller)
	if want := "ReferralCodeVerdict.CheckFailed -> R.string.referral_code_check_failed"; !strings.Contains(code, want) {
		t.Errorf("%s does not have %q", controller, want)
	}
	if strings.Contains(code, "R.string.something_went_wrong") {
		t.Errorf("%s still words a failed check as an error", controller)
	}
	// the field draws red only for a refused code
	want := "val isRejected: Boolean get() = verdict == ReferralCodeVerdict.Invalid || verdict == ReferralCodeVerdict.Capped val"
	if !strings.Contains(code, want) {
		t.Errorf("%s: a failed check still counts as rejected (want %q)", controller, want)
	}
}
