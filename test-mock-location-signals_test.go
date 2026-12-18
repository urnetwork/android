package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The mock location setup signals are framework reads that never throw, and a
// process reads them only when the feature is on or its screen shows (factury
// crash C17). A Galaxy S23 FE on Android 16 threw NoSuchMethodError from inside
// LocationManager.isLocationEnabled. isLocationServicesEnabled did not guard
// the call, the controller's start read every signal in every process, the
// feature on or not, and the Error on the controller's thread killed the
// process. The guard's behavior is MockLocationSignalTest (JVM); these read the
// Kotlin, which can't run here, with its comments blanked:
//   - each signal is one guarded read (readSignal through readMockLocationSignal,
//     which catches Throwable), with no framework call outside it;
//   - location services falls back to Settings.Secure.LOCATION_MODE;
//   - the controller's start reads the signals only with the toggle on;
//   - each flavor's Play services check stays guarded;
//   - the hotspot proxy's tether reads, also started in every process on a
//     thread of its own, are guarded (the sweep).
// Run: GOWORK=off go test -count=1 test-mock-location-signals_test.go

const mockSignalSourceRoot = "app/app/src"

func mockSignalRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Join(filepath.Dir(source), mockSignalSourceRoot)
}

// The Kotlin with its comments blanked, every run of white space one space.
func mockSignalKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(mockSignalRoot(t), name))
	if err != nil {
		t.Fatal(err)
	}
	source := string(data)
	var code strings.Builder
	inLineComment, inBlockComment, inString := false, false, false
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
	return strings.Join(strings.Fields(code.String()), " ")
}

// The body of the function declared by `declaration`, between its braces.
func mockSignalBody(t *testing.T, where, code, declaration string) string {
	t.Helper()
	start := strings.Index(code, declaration)
	if start < 0 {
		t.Fatalf("%s no longer has %q", where, declaration)
	}
	open := strings.Index(code[start:], "{")
	if open < 0 {
		t.Fatalf("%s: %q has no body", where, declaration)
	}
	open += start
	depth := 0
	for i := open; i < len(code); i++ {
		switch code[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return strings.TrimSpace(code[open+1 : i])
			}
		}
	}
	t.Fatalf("%s: %q's body does not close", where, declaration)
	return ""
}

// The end of the parenthesized call that starts at `at`, its closing parenthesis included.
func mockSignalCallEnd(code string, at int) int {
	depth := 0
	for i := at; i < len(code); i++ {
		switch code[i] {
		case '(':
			depth++
		case ')':
			depth--
			if depth == 0 {
				return i + 1
			}
		}
	}
	return -1
}

func TestMockLocationSignalsAreOneGuardedRead(t *testing.T) {
	const where = "location/MockLocationEligibility.kt"
	code := mockSignalKotlin(t, "main/java/com/bringyour/network/"+where)
	for _, declaration := range []string{
		"fun isDeveloperOptionsEnabled(context: Context): Boolean",
		"fun isSelectedMockLocationApp(context: Context): Boolean",
		"fun isLocationServicesEnabled(context: Context): Boolean",
		"fun hasLocationPermission(context: Context): Boolean",
	} {
		body := mockSignalBody(t, where, code, declaration)
		// the whole body is the one guarded read: no framework call before or after it
		if !strings.HasPrefix(body, "return readSignal(") || mockSignalCallEnd(body, len("return readSignal")) != len(body) {
			t.Errorf("%s: %q reads the framework outside readSignal: %s", where, declaration, body)
		}
	}
	readSignal := mockSignalBody(t, where, code, "private fun readSignal(name: String, vararg reads: () -> Boolean): Boolean")
	if !strings.HasPrefix(readSignal, "return readMockLocationSignal(reads.toList())") {
		t.Errorf("%s: readSignal no longer goes through readMockLocationSignal: %s", where, readSignal)
	}
}

func TestMockLocationSignalGuardCatchesErrors(t *testing.T) {
	const where = "location/MockLocationSignal.kt"
	code := mockSignalKotlin(t, "main/java/com/bringyour/network/"+where)
	body := mockSignalBody(t, where, code, "fun readMockLocationSignal(")
	// NoSuchMethodError is an Error: a catch of Exception lets it kill the process
	if !strings.Contains(body, "try { return read() } catch (e: Throwable) { onFailure(e) }") {
		t.Errorf("%s: a read is no longer guarded with a catch of Throwable: %s", where, body)
	}
	if !strings.HasSuffix(body, "return false") {
		t.Errorf("%s: every read failing no longer reads as not set up: %s", where, body)
	}
}

func TestLocationServicesFallsBackToTheLocationMode(t *testing.T) {
	const where = "location/MockLocationEligibility.kt"
	code := mockSignalKotlin(t, "main/java/com/bringyour/network/"+where)
	body := mockSignalBody(t, where, code, "fun isLocationServicesEnabled(context: Context): Boolean")
	managerRead := strings.Index(body, "locationManager.isLocationEnabled")
	modeRead := strings.Index(body, "{ isLocationModeOn(context) }")
	if managerRead < 0 || modeRead < 0 || modeRead < managerRead {
		t.Errorf("%s: location services no longer reads LocationManager first, then the location mode: %s", where, body)
	}
	mode := mockSignalBody(t, where, code, "private fun isLocationModeOn(context: Context): Boolean")
	if !strings.Contains(mode, "Settings.Secure.LOCATION_MODE,") {
		t.Errorf("%s: the fallback no longer reads Settings.Secure.LOCATION_MODE: %s", where, mode)
	}
}

func TestMockLocationStartReadsSignalsOnlyWhenOn(t *testing.T) {
	const where = "location/MockLocationController.kt"
	code := mockSignalKotlin(t, "main/java/com/bringyour/network/"+where)
	body := mockSignalBody(t, where, code, "private fun ensureStarted()")
	if strings.Count(body, "refreshEligibilitySignals()") != 1 || !strings.Contains(body, "if (enabled) { refreshEligibilitySignals() }") {
		t.Errorf("%s: the start reads the setup signals with the toggle off: %s", where, body)
	}
	// the toggle the condition reads is the persisted one, loaded before it
	load := strings.Index(body, "enabled = prefs.getBoolean(PREF_KEY_ENABLED, false)")
	read := strings.Index(body, "if (enabled) { refreshEligibilitySignals() }")
	if load < 0 || read < load {
		t.Errorf("%s: the start no longer loads the toggle before it decides to read the signals: %s", where, body)
	}
}

func TestPlayServicesCheckStaysGuarded(t *testing.T) {
	for _, flavor := range []string{"google", "solana_dapp", "ethos_dapp"} {
		where := flavor + "/java/com/bringyour/network/location/FusedMockLocationSupport.kt"
		code := mockSignalKotlin(t, where)
		body := mockSignalBody(t, where, code, "fun supportsFusedMockLocation(context: Context): Boolean")
		if !strings.HasPrefix(body, "return try {") || !strings.HasSuffix(body, "} catch (e: Throwable) { false }") {
			t.Errorf("%s: the Play services check is no longer guarded with a catch of Throwable: %s", where, body)
		}
	}
}

// The sweep for the same flaw (factury crash C17): the hotspot proxy starts in
// every process too, on its own thread, where a throw kills the process. Its
// tether state receiver's registration and the broadcast's extras are guarded.
func TestHotspotTetherReadsAreGuarded(t *testing.T) {
	const where = "HotspotProxyManager.kt"
	code := mockSignalKotlin(t, "main/java/com/bringyour/network/"+where)
	start := mockSignalBody(t, where, code, "fun start()")
	register := strings.Index(start, "ContextCompat.registerReceiver(")
	if register < 0 || !strings.HasSuffix(start[:register], "val current = runCatching { ") {
		t.Errorf("%s: the tether state receiver's registration is no longer guarded: %s", where, start)
	}
	names := mockSignalSection(t, where, code, "private fun activeTetheredInterfaceNames(intent: Intent?): List<String> =", "private fun onTetheredInterfaces(")
	if !strings.Contains(names, "= runCatching { intent?.getStringArrayListExtra(EXTRA_ACTIVE_TETHER)") {
		t.Errorf("%s: the tether broadcast's extras are no longer read guarded: %s", where, names)
	}
}

// The text from `from` to the first `to` after it.
func mockSignalSection(t *testing.T, where, code, from, to string) string {
	t.Helper()
	start := strings.Index(code, from)
	if start < 0 {
		t.Fatalf("%s no longer has %q", where, from)
	}
	end := strings.Index(code[start:], to)
	if end < 0 {
		t.Fatalf("%s: no %q after %q", where, to, from)
	}
	return code[start : start+end]
}
