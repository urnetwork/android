package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The v1 claims total on Android (owner, 2026-12-08, through the coordinator:
// a total never read shows "-" on every app): the sdk's SnClaimsTotal is
// unknown until a claims read answers, and a failed read keeps the last
// answer's (SnClaimsTotalAfterRead, with its tests in the sdk). Android showed
// 0 before any read had answered, where Windows and Linux showed "-".
//
// The app is Kotlin that can't run here, so these read it, with its comments
// blanked so prose can't satisfy a check.
// Run: GOWORK=off go test -count=1 test-claims-total_test.go

const claimsTotalWalletRoot = "app/app/src/main/java/com/bringyour/network/ui/wallet"

func claimsTotalRead(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), claimsTotalWalletRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return claimsTotalCode(string(data))
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func claimsTotalCode(source string) string {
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
	return code.String()
}

// The text from `from` to the first `to` after it.
func claimsTotalBetween(t *testing.T, where, code, from, to string) string {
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

func TestClaimsTotalIsTheSdks(t *testing.T) {
	model := claimsTotalRead(t, "EarningsViewModel.kt")
	if !strings.Contains(model, "private val _claimsTotal = MutableStateFlow(ClaimsTotal())") {
		t.Error("the total does not start unknown")
	}
	read := claimsTotalBetween(t, "EarningsViewModel.kt", model, "private suspend fun refreshClaims(): Long {", "\n    }\n")
	for _, want := range []string{
		"_claimsTotal.value = claimsTotalAfterRead(_claimsTotal.value, answered = true, it.totalClaimableRao)",
		"_claimsTotal.value = claimsTotalAfterRead(_claimsTotal.value, answered = false, 0)",
	} {
		if !strings.Contains(read, want) {
			t.Errorf("the claims read does not take the sdk's total: %s", want)
		}
	}
	for _, want := range []string{
		"Sdk.snClaimsTotalAfterRead(sdkClaimsTotal(before), answered, claimableRao)",
		"Sdk.snClaimsTotalReadStarted(sdkClaimsTotal(before))",
	} {
		if !strings.Contains(model, want) {
			t.Errorf("the total is not the sdk's: %s", want)
		}
	}
	if strings.Contains(model, "_totalClaimableRao") {
		t.Error("the view model keeps a bare total, 0 before any read")
	}
}

func TestClaimsTotalNeverReadIsADash(t *testing.T) {
	screen := claimsTotalRead(t, "EarningsScreen.kt")
	tile := claimsTotalBetween(t, "EarningsScreen.kt", screen, "private fun UnclaimedTile(", "@Preview")
	if !strings.Contains(tile, `if (claimsTotal.known) formatAlpha(claimsTotal.claimableRao) else "-"`) {
		t.Error("the unclaimed tile does not draw an unknown total as -")
	}
	if strings.Contains(tile, "formatAlpha(totalClaimableRao)") {
		t.Error("the unclaimed tile draws a total never read as 0")
	}
}

// A claims read out keeps the last known total (owner, 2026-12-08, through the
// coordinator: no app blanks it during a re-read; the sdk's
// SnClaimsTotalReadStarted).
func TestClaimsTotalRereadKeepsTheTotal(t *testing.T) {
	model := claimsTotalRead(t, "EarningsViewModel.kt")
	read := claimsTotalBetween(t, "EarningsViewModel.kt", model, "private suspend fun refreshClaims(): Long {", "s.claims()")
	if !strings.Contains(read, "_claimsTotal.value = claimsTotalReadStarted(_claimsTotal.value)") {
		t.Error("the claims read does not keep the total through the sdk while it is out")
	}
}
