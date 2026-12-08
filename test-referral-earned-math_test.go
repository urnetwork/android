package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The GiB per day a network's referrals earn is the sdk referral snapshot's
// EarnedGibPerDay (paid referrals, capped at the cap, times the bonus), not
// the app's own sum (coordinator, 2026-12-08, under the owner's "Fix now,
// through the SDK"). ReferralTerms kept paidReferrals and earnedGibPerDay, a
// copy of the sdk's math, and the gold panel and the usage bar called it.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked and white space collapsed.
// Run: GOWORK=off go test -count=1 test-referral-earned-math_test.go

const earnedMathSourceRoot = "app/app/src/main/java/com/bringyour/network"

func earnedMathRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Join(filepath.Dir(source), earnedMathSourceRoot)
}

func earnedMathCode(text string) string {
	var code strings.Builder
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

func earnedMathRead(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(earnedMathRoot(t), name))
	if err != nil {
		t.Fatal(err)
	}
	return earnedMathCode(string(data))
}

// The figure is the snapshot's, carried from the view model to the screens.
func TestReferralEarnedGibPerDayIsTheSnapshots(t *testing.T) {
	for _, c := range []struct {
		name string
		want string
	}{
		{"ui/shared/viewmodels/ReferralCodeViewModel.kt", "_earnedGibPerDay.value = snapshot?.earnedGibPerDay ?: 0L"},
		{"ui/MainNavHost.kt", "LocalReferralEarnedGibPerDay provides referralEarnedGibPerDay,"},
		{"ui/components/referral/ReferralGoldPanel.kt", "LocalReferralEarnedGibPerDay.current.toInt()"},
		{"ui/components/referral/ReferralBonusLine.kt", "SectionLoad.Loaded -> ReferralBonusLine.Earned(totalReferrals, earnedGibPerDay.toInt())"},
		{"ui/components/UsageBar.kt", "earnedGibPerDay = LocalReferralEarnedGibPerDay.current,"},
	} {
		if !strings.Contains(earnedMathRead(t, c.name), c.want) {
			t.Errorf("%s does not have %q", c.name, c.want)
		}
	}
}

// The app keeps no copy of the sdk's referral math.
func TestReferralAppKeepsNoEarnedMath(t *testing.T) {
	terms := earnedMathRead(t, "ui/components/referral/ReferralTerms.kt")
	for _, own := range []string{"fun paidReferrals(", "fun earnedGibPerDay("} {
		if strings.Contains(terms, own) {
			t.Errorf("ReferralTerms.kt still has %q", own)
		}
	}
	root := earnedMathRoot(t)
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
		code := earnedMathCode(string(data))
		for _, call := range []string{".earnedGibPerDay(", ".paidReferrals("} {
			if strings.Contains(code, call) {
				rel, _ := filepath.Rel(root, path)
				t.Errorf("%s still calls %s", rel, call)
			}
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
}
