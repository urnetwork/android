package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// A failed v1 claims read on Android (owner, 2026-12-08: "Fix now, through the
// SDK"; the coordinator chose Android's behaviour for every app): the read
// keeps the claims last read and shows a line chosen by the sdk's kind of its
// error (Sdk.snClaimsReadErrorKind: unreachable, connect_wallet or other, with
// its tests in the sdk). The app keeps only its strings: its own table of
// codes (claimsReadFailureRes over SN_CODE_* constants) is gone, and the claim
// relay's Claim now failure reads through the same kind.
//
// The app is Kotlin that can't run here, so these read it, with its comments
// blanked so prose can't satisfy a check.
// Run: GOWORK=off go test -count=1 test-claims-read-failure_test.go

const claimsReadWalletRoot = "app/app/src/main/java/com/bringyour/network/ui/wallet"

func claimsReadRead(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), claimsReadWalletRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return claimsReadCode(string(data))
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func claimsReadCode(source string) string {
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
func claimsReadBetween(t *testing.T, where, code, from, to string) string {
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

func TestClaimsReadFailureKindIsTheSdks(t *testing.T) {
	model := claimsReadRead(t, "EarningsViewModel.kt")
	for _, call := range []string{
		"ClaimsReadFailure(Sdk.snClaimsReadErrorKind(code.orEmpty(), detail), detail, code.orEmpty())",
		"claimsReadFailureOf((error as? SnProtocolException)?.code, error.message.orEmpty())",
	} {
		if !strings.Contains(model, call) {
			t.Errorf("the failure's kind is not the sdk's: %s", call)
		}
	}
	// the app keeps its strings, by the sdk's kinds, and no table of codes
	res := claimsReadBetween(t, "EarningsViewModel.kt", model, "fun claimsReadFailureRes(kind: String): Int? = when (kind) {", "}")
	for _, want := range []string{
		"Sdk.SnClaimsReadErrorKindUnreachable -> R.string.chain_rpc_unreachable",
		"Sdk.SnClaimsReadErrorKindConnectWallet -> R.string.connect_wallet_first",
	} {
		if !strings.Contains(res, want) {
			t.Errorf("claimsReadFailureRes does not read the sdk's kind: %s", want)
		}
	}
	for _, gone := range []string{"SN_CODE_CHAIN_NOT_CONFIGURED", "SN_CODE_ARTIFACT_UNAVAILABLE", "SN_CODE_CONNECT_WALLET_FIRST", "SN_CODE_LOCAL_STATE_UNAVAILABLE", "claimsReadFailureMessage"} {
		if strings.Contains(model, gone) {
			t.Errorf("the view model keeps its own table: %s", gone)
		}
	}
}

func TestClaimsReadFailureKeepsTheClaims(t *testing.T) {
	model := claimsReadRead(t, "EarningsViewModel.kt")
	read := claimsReadBetween(t, "EarningsViewModel.kt", model, "private suspend fun refreshClaims(): Long {", "return read\n    }")
	// the claims read's own failure, after the gas balance's
	failure := claimsReadBetween(t, "refreshClaims", read, ".onFailure {\n                Log.i(TAG, \"claims: ", "\n            }")
	if !strings.Contains(failure, "_claimsError.value = claimsReadFailure(it)") {
		t.Error("a failed read does not say why in the sdk's kind")
	}
	// the total it keeps is the sdk's (test-claims-total_test.go)
	for _, cleared := range []string{"_claims.value", "answered = true", "_schedule.value"} {
		if strings.Contains(failure, cleared) {
			t.Errorf("a failed read changes what the last read listed: %s", cleared)
		}
	}
	// the tile keeps its figure and says why; the dialog says why
	screen := claimsReadRead(t, "EarningsScreen.kt")
	tile := claimsReadBetween(t, "EarningsScreen.kt", screen, "private fun UnclaimedTile(", "URButton(")
	for _, want := range []string{"claimsError: ClaimsReadFailure?,", `if (claimsTotal.known) formatAlpha(claimsTotal.claimableRao) else "-",`, "claimsReadFailureText(claimsError),"} {
		if !strings.Contains(tile, want) {
			t.Errorf("the Unclaimed tile: %s", want)
		}
	}
	dialog := claimsReadRead(t, "ClaimDialog.kt")
	if !strings.Contains(dialog, "claimsReadFailureText(state.failure),") {
		t.Error("the claim dialog does not say why a read failed")
	}
	if !strings.Contains(dialog, "claimsReadFailureRes(failure?.kind ?: Sdk.SnClaimsReadErrorKindUnreachable)?.let { stringResource(id = it) }") {
		t.Error("the failure's words are not the kind's string")
	}
	// the claim relay's Claim now failure reads through the same kind
	source := claimsReadRead(t, "SdkProtocolSource.kt")
	if !strings.Contains(source, "SnClaimNowOutcome.Failed(claimsReadFailureOf(result.error.code, result.error.message))") {
		t.Error("Claim now's failure does not take the sdk's kind")
	}
}
