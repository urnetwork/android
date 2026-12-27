package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// Out of balance, the connect controls are the upgrade, on every app (owner,
// 2026-12-08: a clear upgrade action, never a disabled Connect), and the button
// names its action, Get Pro, never "Insufficient balance" (owner, 2026-12-15:
// parity P17). This app drew it from its own rule: the live contract
// status, or before a connection the last account balance read with nothing
// left, read again by its own 60 s staleness check. The sdk decides it now:
// the connect snapshot's main control is the upgrade with nothing connected,
// out of balance (the start gate's latch included) or on that balance, and the
// gate reads a stale balance again itself (ConnectStartGate
// RefreshBalanceIfStale). Its rules are tested in the sdk. The app is Kotlin
// that can't run here, so these read it, with its comments blanked:
//   - the controller adapter reads the snapshot's upgrade;
//   - the view model publishes it with the display state, and the connect
//     screen draws it, with no rule of its own;
//   - the stale balance is the gate's to read again, with no 60 s of the app's.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-out-of-balance-upgrade_test.go

const upgradeScanSourceRoot = "app/app/src/main/java/com/bringyour/network"

func upgradeScanRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func upgradeScanRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(upgradeScanRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func upgradeScanCode(source string) string {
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

func upgradeScanKotlin(t *testing.T, name string) string {
	t.Helper()
	return upgradeScanCode(upgradeScanRead(t, filepath.Join(upgradeScanSourceRoot, name)))
}

// The brace-matched block that opens at the first '{' after marker.
func upgradeScanBlock(t *testing.T, where, source, marker string) string {
	t.Helper()
	at := strings.Index(source, marker)
	if at < 0 {
		t.Fatalf("%s: no %q", where, marker)
	}
	open := strings.Index(source[at:], "{")
	if open < 0 {
		t.Fatalf("%s: no block after %q", where, marker)
	}
	open += at
	depth := 0
	for i := open; i < len(source); i++ {
		switch source[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return source[open : i+1]
			}
		}
	}
	t.Fatalf("%s: the block after %q does not close", where, marker)
	return ""
}

// Each needle occurs in text, each after the one before it.
func upgradeScanInOrder(t *testing.T, where, text string, needles ...string) {
	t.Helper()
	from := 0
	for _, needle := range needles {
		at := strings.Index(text[from:], needle)
		if at < 0 {
			t.Errorf("%s is missing %q (after the needles before it)", where, needle)
			return
		}
		from += at + len(needle)
	}
}

func upgradeScanNone(t *testing.T, where, text string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if strings.Contains(text, needle) {
			t.Errorf("%s still has %q", where, needle)
		}
	}
}

// The connect screen draws the snapshot's upgrade.
func TestOutOfBalanceUpgradeIsTheSnapshots(t *testing.T) {
	sdk := upgradeScanKotlin(t, "ui/connect/ConnectSdk.kt")
	upgradeScanInOrder(t, "SdkConnectController", sdk,
		"internal class SdkConnectController(",
		"override val outOfBalanceUpgrade: Boolean",
		"get() = controller.snapshot?.let { snapshot ->",
		"snapshot.outOfBalance || snapshot.mainControl?.action == Sdk.ConnectMainActionUpgrade",
		"} ?: false")

	model := upgradeScanKotlin(t, "ui/connect/ConnectViewModel.kt")
	update := upgradeScanBlock(t, "ConnectViewModel.updateConnectionStatus", model, "private fun updateConnectionStatus()")
	upgradeScanInOrder(t, "ConnectViewModel.updateConnectionStatus", update,
		"_outOfBalanceUpgrade.value = connectVc?.outOfBalanceUpgrade ?: false")
	upgradeScanInOrder(t, "ConnectViewModel", model,
		"val outOfBalanceUpgrade: StateFlow<Boolean> = _outOfBalanceUpgrade",
		"vc.addSnapshotListener { viewModelScope.launch { updateConnectionStatus() } }")

	screen := upgradeScanKotlin(t, "ui/connect/ConnectScreen.kt")
	upgradeScanInOrder(t, "ConnectScreen", screen,
		"val displayInsufficientBalance by connectViewModel.outOfBalanceUpgrade.collectAsState()",
		"LaunchedEffect(displayInsufficientBalance) {",
		"if (displayInsufficientBalance) {",
		"?.refreshAccountBalanceIfStale()",
		"insufficientBalance = displayInsufficientBalance,")
	upgradeScanNone(t, "ConnectScreen", screen,
		"accountBalanceExhausted(", "displayInsufficientBalance(", "contractStatus?.insufficientBalance")

	actions := upgradeScanKotlin(t, "ui/connect/ConnectActions.kt")
	upgradeScanInOrder(t, "ConnectActions", actions,
		"if (actionButtons.upgrade) {",
		"navController.navigateToUpgradeForBalanceBlock()",
		"stringResource(id = R.string.get_pro)")
	upgradeScanNone(t, "ConnectActions", actions, "R.string.insufficient_balance)", "R.string.insufficient_balance,")
}

// No rule of the app's own is left: not the display rule, not its 60 s.
func TestOutOfBalanceUpgradeNoAppCopyRemains(t *testing.T) {
	policy := upgradeScanKotlin(t, "ui/connect/InsufficientBalancePolicy.kt")
	upgradeScanNone(t, "InsufficientBalancePolicy.kt", policy,
		"fun accountBalanceExhausted(", "fun displayInsufficientBalance(")
	app := upgradeScanKotlin(t, "MainApplication.kt")
	refresh := upgradeScanBlock(t, "MainApplication.refreshAccountBalanceIfStale", app, "fun refreshAccountBalanceIfStale()")
	upgradeScanInOrder(t, "MainApplication.refreshAccountBalanceIfStale", refresh,
		"device?.networkSpace?.connectStartGate?.refreshBalanceIfStale()")
	upgradeScanNone(t, "MainApplication.refreshAccountBalanceIfStale", refresh,
		"60_000", "updatedAtMillis", "loadBalance")
	upgradeScanNone(t, "MainApplication.kt", app, "fun fetchAccountBalance(")
	tile := upgradeScanKotlin(t, "QuickConnectTileService.kt")
	upgradeScanInOrder(t, "QuickConnectTileService", tile, "app.refreshAccountBalanceIfStale()")
}
