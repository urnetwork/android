package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The connect screen's status line draws the sdk's display state (owner,
// 2026-12-08: "Fix now, through the SDK"; for Connected, "Extras for all
// apps"). With one provider added and the window minimum unmet this app said
// "Connecting to providers" from the controller's status, windows said
// "Connected" and linux "Finding providers…", and only the desktop apps held
// Connected through a blip and said "Connection degraded" after it. The sdk
// now decides all of it (ConnectViewController.getSnapshot().displayState;
// sdk connect_view_controller_snapshot_test.go pins the rule and the hold on
// a manual clock). The app is Kotlin that can't run here, so these read it,
// with its comments blanked so prose can't satisfy a check:
//   - the adapter reads the snapshot's display state and its listener;
//   - the view model reads it with the status, hears the snapshot listener
//     (the hold ends with no status event), and holds it over a tap as it
//     holds the status;
//   - the status line draws it, with finding providers and degraded in this
//     app's words, and no longer decides connected from the status itself;
//   - both strings are in every catalog.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-connect-display_test.go

const connectDisplaySourceRoot = "app/app/src/main/java/com/bringyour/network"

func connectDisplayRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func connectDisplayRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(connectDisplayRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func connectDisplayCode(source string) string {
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

func connectDisplayKotlin(t *testing.T, name string) string {
	t.Helper()
	return connectDisplayCode(connectDisplayRead(t, filepath.Join(connectDisplaySourceRoot, name)))
}

// Each needle occurs in text, each after the one before it.
func connectDisplayInOrder(t *testing.T, where, text string, needles ...string) {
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

func connectDisplayNone(t *testing.T, where, text string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if strings.Contains(text, needle) {
			t.Errorf("%s must not contain %q", where, needle)
		}
	}
}

// The function or class body that starts at signature, through its closing
// brace.
func connectDisplayBody(t *testing.T, where, text, signature string) string {
	t.Helper()
	start := strings.Index(text, signature)
	if start < 0 {
		t.Fatalf("%s no longer has %q", where, signature)
	}
	open := strings.Index(text[start:], "{")
	if open < 0 {
		t.Fatalf("%s: %q has no body", where, signature)
	}
	depth := 0
	for i := start + open; i < len(text); i++ {
		switch text[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return text[start : i+1]
			}
		}
	}
	t.Fatalf("%s: %q does not close", where, signature)
	return ""
}

// The adapter reads the sdk snapshot's display state and its listener.
func TestConnectDisplayAdapterReadsTheSdkSnapshot(t *testing.T) {
	sdk := connectDisplayKotlin(t, "ui/connect/ConnectSdk.kt")
	controller := connectDisplayBody(t, "ConnectSdk.kt", sdk, "internal interface ConnectController")
	connectDisplayInOrder(t, "ConnectController", controller,
		"val displayState: String?", "fun addSnapshotListener(listener: () -> Unit): Sub")
	adapter := connectDisplayBody(t, "ConnectSdk.kt", sdk, "internal class SdkConnectController(")
	connectDisplayInOrder(t, "SdkConnectController", adapter,
		"override val displayState: String? get() = controller.snapshot?.displayState",
		"override fun addSnapshotListener(listener: () -> Unit): Sub =",
		"controller.addSnapshotListener { listener() }")
}

// The view model reads the display state with the status, hears the snapshot
// listener, and holds it over a tap: a wait or a queued connect reads
// connecting, a queued disconnect disconnected, else the sdk's.
func TestConnectDisplayViewModelHoldsTheSdkDisplayState(t *testing.T) {
	model := connectDisplayKotlin(t, "ui/connect/ConnectViewModel.kt")
	update := connectDisplayBody(t, "ConnectViewModel.kt", model, "private fun updateConnectionStatus()")
	connectDisplayInOrder(t, "updateConnectionStatus", update,
		"vc.displayState?.let { ConnectDisplayState.fromString(it) }",
		"connectDisplay.reportedDisplayState(state)",
		"vc.connectionStatus")
	connectDisplayInOrder(t, "ConnectViewModel", model,
		"private val addSnapshotListener = {",
		"addListener { vc -> vc.addSnapshotListener { viewModelScope.launch { updateConnectionStatus() } } }")
	open := connectDisplayBody(t, "ConnectViewModel.kt", model, "private fun openConnectViewController(")
	connectDisplayInOrder(t, "openConnectViewController", open,
		"addConnectionStatusListener()", "addSnapshotListener()")
	connectDisplayInOrder(t, "ConnectViewModel", model,
		"val displayState: StateFlow<ConnectDisplayState> = connectDisplay.displayState")

	display := connectDisplayKotlin(t, "ui/connect/ConnectStatusDisplay.kt")
	publish := connectDisplayBody(t, "ConnectStatusDisplay.kt", display, "private fun publish()")
	connectDisplayInOrder(t, "ConnectStatusDisplay.publish", publish,
		"startWaiting -> ConnectDisplayState.CONNECTING",
		"pendingStatus == ConnectStatus.DISCONNECTED -> ConnectDisplayState.DISCONNECTED",
		"pendingStatus != null -> ConnectDisplayState.CONNECTING",
		"else -> sdkDisplayState")
}

// The status line draws the sdk's display state in this app's words, and the
// screen hands it the view model's.
func TestConnectDisplayStatusLineDrawsTheSdkDisplayState(t *testing.T) {
	indicator := connectDisplayKotlin(t, "ui/connect/ConnectStatusIndicator.kt")
	body := connectDisplayBody(t, "ConnectStatusIndicator.kt", indicator, "fun ConnectStatusIndicator(")
	connectDisplayInOrder(t, "ConnectStatusIndicator", body,
		"displayState: ConnectDisplayState,",
		"displayState == ConnectDisplayState.CONNECTED",
		"R.plurals.connected_provider_count",
		"displayState == ConnectDisplayState.FINDING_PROVIDERS ->",
		"stringResource(id = R.string.conn_finding_providers)",
		"displayState == ConnectDisplayState.DEGRADED -> stringResource(id = R.string.conn_degraded)",
		"displayState == ConnectDisplayState.CONNECTING ->",
		"displayState == ConnectDisplayState.FAILED -> stringResource(id = R.string.conn_failed)")
	// connected, connecting and failed are no longer read off the status
	connectDisplayNone(t, "ConnectStatusIndicator", body,
		"status == ConnectStatus.CONNECTED",
		"status == ConnectStatus.CONNECTING",
		"status == ConnectStatus.DESTINATION_SET",
		"status == ConnectStatus.CONNECT_FAILED",
		"when (status)")

	screen := connectDisplayKotlin(t, "ui/connect/ConnectScreen.kt")
	connectDisplayInOrder(t, "ConnectScreen", screen,
		"val displayState by connectViewModel.displayState.collectAsState()",
		"ConnectStatusIndicator(",
		"displayState = displayState,")
}

// Both words are in every catalog.
func TestConnectDisplayStringsAreInEveryCatalog(t *testing.T) {
	res := filepath.Join(connectDisplayRoot(t), "app/app/src/main/res")
	catalogs, err := filepath.Glob(filepath.Join(res, "values*", "strings.xml"))
	if err != nil || len(catalogs) < 2 {
		t.Fatalf("no catalogs under %s: %v", res, err)
	}
	for _, catalog := range catalogs {
		data, err := os.ReadFile(catalog)
		if err != nil {
			t.Fatal(err)
		}
		text := string(data)
		if !strings.Contains(text, "<string name=") {
			// a values directory with no strings (night, v33)
			continue
		}
		for _, key := range []string{`name="conn_finding_providers"`, `name="conn_degraded"`} {
			if !strings.Contains(text, key) {
				t.Errorf("%s has no %s", catalog, key)
			}
		}
	}
}

// The processing line and the dot's tone are the sdk's (owner, 2026-12-08:
// every app shows the same "Processing subscription balance..." while a
// purchase is confirmed, and degraded takes the failure colour as failed
// does): the screen asks Sdk.connectStatusNoticeFor and Sdk.connectDotToneFor
// with the display state the line shows, and the indicator draws each tone.
func TestConnectDisplayProcessingAndToneAreTheSdks(t *testing.T) {
	screen := connectDisplayKotlin(t, "ui/connect/ConnectScreen.kt")
	connectDisplayInOrder(t, "ConnectScreen", screen,
		"val displayState by connectViewModel.displayState.collectAsState()",
		"val statusNotice = Sdk.connectStatusNoticeFor(subscriptionBalanceViewModel.isPollingSubscriptionBalance)",
		"ConnectDotTone.fromString(Sdk.connectDotToneFor(displayState.name, statusNotice))",
		"ConnectStatusIndicator(",
		"processing = statusNotice == Sdk.ConnectStatusNoticeProcessing,",
		"dotTone = dotTone,")

	indicator := connectDisplayKotlin(t, "ui/connect/ConnectStatusIndicator.kt")
	body := connectDisplayBody(t, "ConnectStatusIndicator.kt", indicator, "fun ConnectStatusIndicator(")
	connectDisplayInOrder(t, "ConnectStatusIndicator", body,
		"processing: Boolean,",
		"dotTone: ConnectDotTone,",
		"processing -> stringResource(id = R.string.processing_subscription_balance)",
		"val toneIndicatorId = when (dotTone) {",
		"ConnectDotTone.CONNECTED -> R.drawable.circle_indicator_green",
		"ConnectDotTone.CONNECTING -> R.drawable.circle_indicator_yellow",
		"ConnectDotTone.FAILURE -> R.drawable.circle_indicator_red",
		"ConnectDotTone.IDLE -> R.drawable.circle_indicator_blue",
		"processing -> toneIndicatorId",
		"else -> toneIndicatorId")
	// the display state no longer picks a dot of its own
	connectDisplayNone(t, "ConnectStatusIndicator", body,
		"isPollingSubscriptionBalance",
		"displayState == ConnectDisplayState.CONNECTED -> R.drawable",
		"displayState == ConnectDisplayState.DEGRADED -> R.drawable",
		"displayState == ConnectDisplayState.FAILED -> R.drawable")

	model := connectDisplayKotlin(t, "ui/shared/models/ConnectDisplayState.kt")
	connectDisplayInOrder(t, "ConnectDisplayState.kt", model,
		"enum class ConnectDotTone {", "IDLE,", "CONNECTING,", "CONNECTED,", "FAILURE;",
		`"FAILURE" -> FAILURE`)
}
