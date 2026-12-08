package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// What a balance code's redeem did (owner 2026-12-08: "Fix now, through the
// SDK"). The redeem view model ran its own flow (BalanceCodeRedeemFlow):
// redeem, then the redeemed list, matched with its own normalization, and an
// "already redeemed" read of the server's words. Apple, Windows and Linux each
// had another copy, and Apple's had three bugs. The sdk runs the flow now
// (Api.redeemBalanceCodeAndClassify, its rules pinned by the sdk's Go tests),
// and the view model maps its outcome to the sheet's words. These read the
// Kotlin, which can't run here, with its comments blanked so prose can't
// satisfy a check. No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-redeem-outcome_test.go

const redeemOutcomeViewModel = "app/app/src/main/java/com/bringyour/network/ui/components/redeemTransferBalanceCode/RedeemTransferBalanceCodeViewModel.kt"

// The Kotlin with its comments blanked, outside string literals. Line breaks
// are kept.
func redeemOutcomeCode(source string) string {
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

func redeemOutcomeKotlin(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), rel))
	if err != nil {
		t.Fatal(err)
	}
	return redeemOutcomeCode(string(data))
}

// The view model redeems through the sdk and maps its outcome; its own flow,
// matching and normalization are gone.
func TestRedeemViewModelMapsTheSdksOutcome(t *testing.T) {
	model := redeemOutcomeKotlin(t, redeemOutcomeViewModel)
	for _, snippet := range []string{
		"api.redeemBalanceCodeAndClassify(code.text.trim()) { classification, _ ->",
		"val outcome = classification?.outcome ?: Sdk.BalanceCodeRedeemOutcomeUnknown",
		"val redeemed = redeemedBalanceCodeFor(",
		"val failure = redeemFailureForOutcome(outcome) ?: RedeemBalanceCodeFailure.Transport",
		"if (redeemed != null) onSuccess(redeemed) else onError(failure)",
		"if (outcome == Sdk.BalanceCodeRedeemOutcomeRedeemed) RedeemedBalanceCode(addedByteCount, pro) else null",
		"): Boolean = isFormatValid(typed)",
	} {
		if !strings.Contains(model, snippet) {
			t.Errorf("RedeemTransferBalanceCodeViewModel.kt: missing %q", snippet)
		}
	}
	for _, unwanted := range []string{
		"BalanceCodeRedeemFlow",
		"isAlreadyRedeemedAnswer",
		"balanceCodeMatches",
		"normalizedBalanceCode",
		"ListedBalanceCode",
		"api.redeemBalanceCode(",
		"getNetworkRedeemedBalanceCodes",
		"classifyBalanceCodeRedeem",
		`"already redeemed"`,
	} {
		if strings.Contains(model, unwanted) {
			t.Errorf("RedeemTransferBalanceCodeViewModel.kt: still has %q", unwanted)
		}
	}
}
