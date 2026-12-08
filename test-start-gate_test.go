package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The start-connect gate is the sdk's (connect_start_gate.go; owner,
// 2026-12-08: "Fix now, through the SDK"). This app read the live contract
// status, which the device clears with every destination change, the user's
// Disconnect included, so after a held, out-of-balance session was
// disconnected the next Connect started a tunnel that was held again; and a
// location picked while held and connected was switched to, where the owner's
// rule is that it is a new connect, blocked with the upgrade prompt and the
// connection left as it is. The sdk now latches out of balance and decides
// every gesture (its tests pin the rules). The app is Kotlin that can't run
// here, so these read it, with its comments blanked so prose can't satisfy a
// check:
//   - every connect surface asks the sdk's gate through StartConnect, which
//     decides nothing itself;
//   - an in-app connect while connected (another location) asks it too;
//   - the app tells the gate what it reads (contract status, balance, plan,
//     poll) and feeds it on each contract status change;
//   - the connects that skip it are the balance recovery's retry and system
//     Always-on, neither of them a gesture;
//   - no copy of the gate's decision, freshness, read or wait is left.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-start-gate_test.go

const startGateSourceRoot = "app/app/src/main/java/com/bringyour/network"

func startGateRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func startGateRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(startGateRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func startGateCode(source string) string {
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

func startGateKotlin(t *testing.T, name string) string {
	t.Helper()
	return startGateCode(startGateRead(t, filepath.Join(startGateSourceRoot, name)))
}

// The brace-matched block that opens at the first '{' after marker.
func startGateBlock(t *testing.T, where, source, marker string) string {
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
func startGateInOrder(t *testing.T, where, text string, needles ...string) {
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

func startGateNone(t *testing.T, where, text string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if strings.Contains(text, needle) {
			t.Errorf("%s still has %q", where, needle)
		}
	}
}

// StartConnect asks the sdk's gate for every connect it does not wave through
// (a connect to what is already requested), and acts on its answer; it
// decides nothing about the balance itself.
func TestStartGateStartConnectAsksTheSdk(t *testing.T) {
	start := startGateKotlin(t, "ui/connect/StartConnect.kt")
	startGateInOrder(t, "SdkStartGate", start,
		"internal class SdkStartGate(private val gate: ConnectStartGate) : StartGate",
		"gate.admitConnect(gesture, ConnectAdmissionCallback { admission -> onAnswer(admission) })",
		"gate.cancelStartWait()")
	request := startGateBlock(t, "StartConnect.request", start, "fun <R> request(")
	startGateInOrder(t, "StartConnect.request", request,
		"if (!connect) {", "cancel()",
		"if (connectEnabled && !newConnect) {",
		"val startGate = gate()",
		"startGate.admitConnect(gesture) { answer ->",
		"postMain { answered(token, answer, apply, ended, onResult) }",
		"StartGateValues.ADMITTED -> {", "apply(false)",
		"StartGateValues.BLOCKED -> {", "apply(true)")
	startGateNone(t, "StartConnect.kt", start,
		"insufficientBalance", "accountBalanceExhausted", "WidgetSnapshotStore",
		"currentTimeMillis", "isPro", "Polling")
	cancel := startGateBlock(t, "StartConnect.cancel", start, "fun cancel() {")
	startGateInOrder(t, "StartConnect.cancel", cancel, "gate()?.cancelStartWait()")
}

// Every connect surface goes through StartConnect: the connect screen (a
// location picked while connected included, as a new connect) and the quick
// connect surfaces. The two connects that skip it are no gesture.
func TestStartGateEveryConnectSurfaceAsks(t *testing.T) {
	model := startGateKotlin(t, "ui/connect/ConnectViewModel.kt")
	connect := startGateBlock(t, "ConnectViewModel.connect", model, "val connect: (ConnectLocation?) -> Unit = { location ->")
	startGateInOrder(t, "ConnectViewModel.connect", connect,
		"startConnect.request(",
		"newConnect = true,",
		"if (blocked) {", "app?.startConnectBlocked(location)",
		"runCommand(connect = true) { vc ->")
	startGateInOrder(t, "ConnectViewModel.connect", connect, "gesture = if (location != null) StartGateValues.GESTURE_LOCATION else StartGateValues.GESTURE_CONNECT_BUTTON,")
	if n := strings.Count(model, "runCommand(connect = true)"); n != 1 {
		t.Errorf("ConnectViewModel.kt: %d connect commands, want the one behind the gate", n)
	}

	quick := startGateKotlin(t, "QuickConnect.kt")
	setConnected := startGateBlock(t, "QuickConnect.setConnected", quick, "fun setConnected(")
	startGateInOrder(t, "QuickConnect.setConnected", setConnected,
		"app.startConnect.request(",
		"gesture = com.bringyour.network.ui.connect.StartGateValues.GESTURE_TRAY,",
		"apply = { blocked -> apply(app, connect, blocked, source) },")
	if n := strings.Count(quick, "runOnDevice("); n != 1 || !strings.Contains(startGateBlock(t, "QuickConnect.apply", quick, "private fun apply("), "app.connectCommands.runOnDevice(connectDevice, connect)") {
		t.Errorf("QuickConnect.kt: a connect outside the gated apply (%d)", n)
	}

	// the app's own connects: the balance recovery's retry (decided on a fresh
	// balance past the gate) and system Always-on, which owns its connection
	app := startGateKotlin(t, "MainApplication.kt")
	if n := strings.Count(app, "connect = true"); n != 2 {
		t.Errorf("MainApplication.kt: %d connects of its own, want the recovery's and Always-on's", n)
	}
	startGateInOrder(t, "MainApplication.observeBalanceRecovery",
		startGateBlock(t, "observeBalanceRecovery", app, "fun observeBalanceRecovery("),
		"connectCommands.runOnDevice(", "connect = true,")
	startGateInOrder(t, "MainApplication.ensureAlwaysOnConnected",
		startGateBlock(t, "ensureAlwaysOnConnected", app, "private fun ensureAlwaysOnConnected("),
		"connectCommands.runOnDevice(com.bringyour.network.ui.connect.SdkConnectDevice(current), connect = true)")
}

// The gate is the device's network space's; the app tells it what it reads,
// on each contract status change, plan or poll change and before each ask.
func TestStartGateTheAppFeedsIt(t *testing.T) {
	app := startGateKotlin(t, "MainApplication.kt")
	startGateInOrder(t, "MainApplication.startConnect", app,
		"internal val startConnect = com.bringyour.network.ui.connect.StartConnect(",
		"feedStartGate()",
		"device?.networkSpace?.connectStartGate?.let { com.bringyour.network.ui.connect.SdkStartGate(it) }",
		"postMain = { run -> Handler(Looper.getMainLooper()).post { run() } },")
	feed := startGateBlock(t, "MainApplication.feedStartGate", app, "fun feedStartGate() {")
	startGateInOrder(t, "MainApplication.feedStartGate", feed,
		"val gate = current.networkSpace?.connectStartGate ?: return",
		"gate.setContractInsufficientBalance(current.contractStatus?.insufficientBalance == true)",
		"gate.setAccountPro(uiIsPro || deviceManager.isPro)",
		"gate.setConfirmingPurchase(uiPollingSubscriptionBalance)",
		"gate.setAccountBalance(",
		"(System.currentTimeMillis() - balance.updatedAtMillis).coerceAtLeast(0L)")
	startGateInOrder(t, "the contract status listener", app,
		"contractStatusChangeSub = device?.addContractStatusChangeListener {",
		"insufficientBalanceDeviceChanged()", "feedStartGate()")
	effect := startGateKotlin(t, "ui/connect/InsufficientBalanceNoticeEffect.kt")
	startGateInOrder(t, "InsufficientBalanceNoticeEffect", effect,
		"balanceChanges) {", "application.feedStartGate()", "application.observeBalanceRecovery(")
}

// No copy of the gate is left in the app: its decision, its 60 s freshness,
// its 5 s read and the wait it kept.
func TestStartGateNoAppCopyRemains(t *testing.T) {
	if _, err := os.Stat(filepath.Join(startGateRoot(t), startGateSourceRoot, "ui/connect/StartConnectAdmission.kt")); !os.IsNotExist(err) {
		t.Error("StartConnectAdmission.kt is still there")
	}
	policy := startGateKotlin(t, "ui/connect/InsufficientBalancePolicy.kt")
	startGateNone(t, "InsufficientBalancePolicy.kt", policy,
		"fun checkStartConnect(", "fun startConnectBlocked(", "START_CONNECT_BALANCE_MAX_AGE_MILLIS",
		"START_CONNECT_BALANCE_FETCH_TIMEOUT_MILLIS", "fun startConnectBalance(", "class FirstBalance",
		"fun startConnectBalanceFresh(")
	root := filepath.Join(startGateRoot(t), startGateSourceRoot)
	scanned := 0
	err := filepath.Walk(root, func(path string, info os.FileInfo, err error) error {
		if err != nil || info.IsDir() || !strings.HasSuffix(path, ".kt") {
			return err
		}
		scanned++
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		code := startGateCode(string(data))
		rel, _ := filepath.Rel(root, path)
		startGateNone(t, rel, code, "checkStartConnect(", "StartConnectAdmission(", "FirstBalance(",
			"startConnectBalanceFresh(", "START_CONNECT_BALANCE")
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if scanned < 50 {
		t.Errorf("scanned %d Kotlin files; the tree moved", scanned)
	}
}
