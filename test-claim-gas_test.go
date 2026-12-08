package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The claim dialogs' gas on Android (owner, 2026-12-08: "Fix now, through the
// SDK"; gas: "Hold only if one claim can't be paid"). The sdk decides when a v1
// or v2 claim dialog opens on the gas top-up and holds Claim, and what the
// top-up asks for: SnClaimNeedsGas holds Claim only after a claim came back
// needs_gas or while a known balance is under one claim's 0.02 TAO, never on a
// balance that could not be read, and SnClaimGasTopUpTao asks for 0.02 TAO for
// each claim still to send (sdk sn_claim_gas.go, with its tests). Android held
// Claim under a known 0.015 TAO of its own (EarningsViewModel.MIN_GAS_TAO) and
// always asked for 0.02 (SUGGESTED_GAS_TAO).
//
// The app is Kotlin that can't run here, so these read it, with its comments
// blanked so prose can't satisfy a check:
//   - the app's gas rules are the sdk's two calls, and no threshold of its own;
//   - the v1 dialog and the v2 flow ask the sdk with the balance as read, a
//     failed read included;
//   - the top-up asks the sdk for the claims still to send.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-claim-gas_test.go

const claimGasWalletRoot = "app/app/src/main/java/com/bringyour/network/ui/wallet"

func claimGasRead(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), claimGasWalletRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return claimGasCode(string(data))
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func claimGasCode(source string) string {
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

// The body of the declaration that starts at `declaration`, to its closing
// brace.
func claimGasBody(t *testing.T, source string, declaration string) string {
	t.Helper()
	start := strings.Index(source, declaration)
	if start < 0 {
		t.Fatalf("no %q", declaration)
	}
	open := strings.Index(source[start:], "{")
	if open < 0 {
		t.Fatalf("%q has no body", declaration)
	}
	depth := 0
	for i := start + open; i < len(source); i++ {
		switch source[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return source[start : i+1]
			}
		}
	}
	t.Fatalf("%q does not close", declaration)
	return ""
}

func TestClaimGasRulesAreTheSdks(t *testing.T) {
	models := claimGasRead(t, "EarningsModels.kt")
	rules := claimGasBody(t, models, "object SdkClaimGasRules : ClaimGasRules")
	for _, call := range []string{
		"Sdk.snClaimNeedsGas(claimNeededGas, gasTao != null, gasTao ?: 0.0)",
		"Sdk.snClaimGasTopUpTao(pendingClaimCount.toLong())",
	} {
		if !strings.Contains(rules, call) {
			t.Errorf("SdkClaimGasRules does not call %s", call)
		}
	}
	// no threshold of the app's own: no gas balance compared with a number,
	// and the old constants gone
	compare := regexp.MustCompile(`(gasTao|\.tao)\s*[<>]=?\s*[0-9A-Z]`)
	for _, name := range []string{"EarningsViewModel.kt", "SnLedger.kt", "ClaimDialog.kt", "SnLedgerTile.kt", "EarningsScreen.kt", "EarningsModels.kt"} {
		code := claimGasRead(t, name)
		for _, gone := range []string{"MIN_GAS_TAO", "SUGGESTED_GAS_TAO"} {
			if strings.Contains(code, gone) {
				t.Errorf("%s still has %s", name, gone)
			}
		}
		if match := compare.FindString(code); match != "" {
			t.Errorf("%s compares the gas balance itself: %q", name, match)
		}
	}
}

func TestClaimGasV1DialogAsksTheSdk(t *testing.T) {
	model := claimGasRead(t, "EarningsViewModel.kt")
	load := claimGasBody(t, model, "private suspend fun loadClaimDialog()")
	if !strings.Contains(load, "_claimDialog.value = if (claimable.isNotEmpty() && SdkClaimGasRules.needsGas(false, gasTao)) {\n"+
		"            ClaimDialogState.NeedsGas(_gasKey.value, gasTao ?: 0.0, total, claimable.size)\n") {
		t.Error("the v1 dialog does not ask the sdk whether the gas key pays for a claim, with the balance as read")
	}
	// the epochs that all came back needs_gas are the claims the top-up asks for
	finish := claimGasBody(t, model, "private suspend fun finishEpochClaim(")
	if !strings.Contains(finish, "ClaimDialogState.NeedsGas(_gasKey.value, gasTao, progress.sumOf { it.amountRao }, progress.size)") {
		t.Error("the v1 top-up after a claim does not count the epochs still to send")
	}
}

func TestClaimGasV2DialogAsksTheSdk(t *testing.T) {
	ledger := claimGasRead(t, "SnLedger.kt")
	if !strings.Contains(ledger, "_dialog.value = snLedgerClaimDialog(_load.value, s.gasKey(), gasTao, claimGas.needsGas(false, gasTao), transferFloorRao())") {
		t.Error("the v2 flow does not ask the sdk whether the gas key pays for a claim, with the balance as read")
	}
	dialog := claimGasBody(t, ledger, "fun snLedgerClaimDialog(")
	if !strings.Contains(dialog, "return if (takes.isNotEmpty() && needsGas) {\n"+
		"        SnLedgerClaimDialogState.NeedsGas(gasKey, gasTao ?: 0.0, total, takes.size)") {
		t.Error("the v2 dialog does not open on the top-up from the sdk's answer, a claim for each account it takes")
	}
	model := claimGasRead(t, "EarningsViewModel.kt")
	start := strings.Index(model, "val ledgerFlow = SnLedgerFlow(")
	if start < 0 {
		t.Fatal("no ledgerFlow")
	}
	end := strings.Index(model[start:], "\n    )")
	if end < 0 || !strings.Contains(model[start:start+end], "claimGas = SdkClaimGasRules,") {
		t.Error("the v2 flow is not given the sdk's gas rules")
	}
}

func TestClaimGasTopUpAsksTheSdk(t *testing.T) {
	model := claimGasRead(t, "EarningsViewModel.kt")
	if !strings.Contains(model, "fun claimGasTopUpTao(pendingClaimCount: Int): Double = SdkClaimGasRules.topUpTao(pendingClaimCount)") {
		t.Error("the view model does not ask the sdk what the top-up asks for")
	}
	dialog := claimGasRead(t, "ClaimDialog.kt")
	content := claimGasBody(t, dialog, "internal fun NeedsGasContent(")
	if !strings.Contains(content, "EarningsFormat.tao(gasTopUpTao(state.pendingClaimCount)),") {
		t.Error("the top-up does not name the sdk's figure for the claims still to send")
	}
	screen := claimGasRead(t, "EarningsScreen.kt")
	if count := strings.Count(screen, "gasTopUpTao = earningsViewModel::claimGasTopUpTao,"); count != 2 {
		t.Errorf("the screen gives %d of the two claim dialogs the sdk's top-up", count)
	}
	tile := claimGasRead(t, "SnLedgerTile.kt")
	if !strings.Contains(tile, "state = ClaimDialogState.NeedsGas(state.gasKey, state.gasTao, state.totalRao, state.pendingClaimCount),") ||
		!strings.Contains(tile, "gasTopUpTao = gasTopUpTao") {
		t.Error("the v2 dialog's top-up does not pass on its accounts still to claim and the sdk's figure")
	}
}
