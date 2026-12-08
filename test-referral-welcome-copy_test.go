package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The royal welcome, shown when a referral network is linked, names both
// bonuses from the sdk's referral terms: "you get +A GiB/day and your friend
// gets +B GiB/day" (coordinator, 2026-12-08, under the owner's "Fix now,
// through the SDK"). It said "you and your friend each get +N", one figure for
// two terms: the referred bonus the new network gets and the bonus per
// referral its friend gets.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-referral-welcome-copy_test.go

const welcomeCopySourceRoot = "app/app/src/main/java/com/bringyour/network"

func welcomeCopyRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept), every run of white space one space.
func welcomeCopyCode(source string) string {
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
			}
		case inString:
			if c == '\\' && i+1 < len(source) {
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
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

func welcomeCopyRead(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(welcomeCopyRoot(t), welcomeCopySourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return welcomeCopyCode(string(data))
}

// The welcome names the referred bonus (you) and then the bonus per referral
// (your friend), both from the terms the sdk's snapshot fills.
func TestRoyalWelcomeNamesBothBonuses(t *testing.T) {
	const royalty = "ui/components/referral/ReferralRoyalty.kt"
	code := welcomeCopyRead(t, royalty)
	want := "stringResource( id = R.string.referral_royal_welcome_bonuses, LocalReferralTerms.current.referredBonusGibPerDay, LocalReferralTerms.current.bonusGibPerDay, )"
	if !strings.Contains(code, want) {
		t.Errorf("%s does not have %q", royalty, want)
	}
}

// The "each get" copy is retired: no Kotlin source looks it up.
func TestRoyalWelcomeEachCopyIsRetired(t *testing.T) {
	root := filepath.Join(welcomeCopyRoot(t), welcomeCopySourceRoot)
	err := filepath.WalkDir(root, func(path string, entry fs.DirEntry, err error) error {
		if err != nil {
			return err
		}
		if entry.IsDir() || !strings.HasSuffix(path, ".kt") {
			return nil
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		if strings.Contains(welcomeCopyCode(string(data)), "referral_royal_welcome_detail") {
			rel, _ := filepath.Rel(root, path)
			t.Errorf("%s still looks up referral_royal_welcome_detail", rel)
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
}
