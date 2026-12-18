package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// "Stay on this exit" pins the row's extender (connect EXTENDER.md K10, the
// user's decision of 2026-10-22). This app built the stay's location itself
// and never set ConnectLocation.ExtenderIp, so a stay through an extender was
// not held to it. The decision is the sdk's now
// (ProviderLocationsViewController's GetStayOnExit, GetStayOnExitLocation and
// GetStayingExtenderIp; sdk provider_locations_stay_test.go; owner
// 2026-12-08: "Fix now, through the SDK"). These read the Kotlin, which can't
// run here, with its comments blanked.
// Run: GOWORK=off go test -count=1 test-stay-on-exit_test.go

const stayDir = "app/app/src/main/java/com/bringyour/network/ui/connect/providerlocations/"

func stayRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// The Kotlin with its comments blanked, every run of white space one space.
func stayKotlin(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(stayRoot(t), rel))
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

// The body of the function or block whose code starts with `signature`, braces
// balanced from the first '{' after it; "" when it is not found.
func stayFunction(code, signature string) string {
	at := strings.Index(code, signature)
	if at < 0 {
		return ""
	}
	open := strings.Index(code[at:], "{")
	if open < 0 {
		return ""
	}
	open += at
	depth := 0
	for i := open; i < len(code); i++ {
		switch code[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return code[open : i+1]
			}
		}
	}
	return ""
}

// Each part occurs after the one before it.
func stayInOrder(t *testing.T, where, code string, parts ...string) {
	t.Helper()
	at := 0
	for _, part := range parts {
		i := strings.Index(code[at:], part)
		if i < 0 {
			t.Errorf("%s: %q is missing, or not after the parts before it %q", where, part, parts)
			return
		}
		at += i + len(part)
	}
}

func TestStayOnExitIsTheSdks(t *testing.T) {
	model := stayKotlin(t, stayDir+"ProviderLocationsViewModel.kt")
	if !strings.Contains(model, "fun stayOnExitLocation(row: ProviderLocationRow): ConnectLocation? = vc?.getStayOnExitLocation(row.clientId)") {
		t.Error("ProviderLocationsViewModel.kt no longer stays on the sdk's location")
	}
	screen := stayKotlin(t, stayDir+"ProviderLocationsScreen.kt")
	for _, part := range []string{
		"stayState = stay?.state ?: Sdk.StayOnExitNone",
		"stayExtenderIp = stay?.extenderIp ?: \"\"",
		"viewModel.stayOnExitLocation(row)?.let { location -> onStayOnExit?.invoke(location) }",
		"Sdk.StayOnExitOffer ->",
		"R.string.stay_on_this_exit_extender_note",
		"Sdk.StayOnExitStaying ->",
		"R.string.staying_on_this_exit_through_extender",
		"R.string.waiting_for_this_exit_through_extender",
	} {
		if !strings.Contains(screen, part) {
			t.Errorf("ProviderLocationsScreen.kt no longer has %q", part)
		}
	}
	// the pin's words are in the catalog
	strings_ := stayKotlin(t, "app/app/src/main/res/values/strings.xml")
	for _, key := range []string{"stay_on_this_exit_extender_note", "staying_on_this_exit_through_extender", "waiting_for_this_exit_through_extender"} {
		if !strings.Contains(strings_, `name="`+key+`"`) {
			t.Errorf("strings.xml has no %s", key)
		}
	}
}

// The sdk's answers are read again on every refresh of the rows, whether or
// not they changed, on every selection change and on every connect location
// change, and the screen draws the answers last read. Before, the screen kept
// each row's answer in remember, keyed on the row, the selection and the
// client id of the connect controller's selected location, and the empty
// sheet's pin on that client id alone: an answer that changed with none of
// them, such as the device's location keeping its client id with another pin
// or none, or a new device's controller, was not drawn. Linux draws the sdk's
// answer on every refresh (linux cde6b03); this does the same. A reading is a
// call over JNI per row, so it is made off the main thread and published on
// it (ConflatedSnapshot, factury crash/android A12).
func TestStayOnExitIsReadOnEveryRefresh(t *testing.T) {
	model := stayKotlin(t, stayDir+"ProviderLocationsViewModel.kt")
	stayInOrder(t, "readStays",
		stayFunction(model, "private fun readStays(controller: ProviderLocationsViewController): StayReading"),
		"for (row in _providerLocations.value) {",
		"controller.getStayOnExit(row.clientId)",
		"controller.stayingExtenderIp",
	)
	if n := strings.Count(model, "getStayOnExit("); n != 1 {
		t.Errorf("the view model calls getStayOnExit %d times, want once, in readStays off the main thread", n)
	}
	if !strings.Contains(stayFunction(model, "private fun refreshStays()"), "staySnapshot?.request()") {
		t.Error("refreshStays does not ask for a reading of the stays")
	}
	// every reading of the rows, published on the main thread, asks for the
	// stays again (TestProviderLocationsAreReadOffTheMainThread)
	publish := stayFunction(model, "private fun publishRows(rows: List<ProviderLocationRow>)")
	if !strings.HasSuffix(publish, "_providerLocations.value = rows } refreshStays() }") {
		t.Error("a refresh does not read the stays again after every reading of the rows, changed rows or not")
	}
	if !strings.Contains(stayFunction(model, "private fun refreshSelection()"), "refreshStays()") {
		t.Error("a selection change does not read the stays again")
	}
	attach := stayFunction(model, "private fun attach(device: DeviceLocal?)")
	stayInOrder(t, "attach", attach,
		"connectLocationSub?.close()",
		"staySnapshot?.close()",
		"ConflatedSnapshot(",
		"readContext = Dispatchers.Default,",
		"read = { readStays(controller) },",
		"_stays.value = reading.stays",
		"_stayingExtenderIp.value = reading.stayingExtenderIp",
		"connectLocationSub = device?.addConnectLocationChangeListener { snapshot?.request() }",
	)
	cleared := stayFunction(model, "override fun onCleared()")
	for _, part := range []string{"connectLocationSub?.close()", "staySnapshot?.close()"} {
		if !strings.Contains(cleared, part) {
			t.Errorf("onCleared leaves %q undone", part)
		}
	}

	screen := stayKotlin(t, stayDir+"ProviderLocationsScreen.kt")
	for _, part := range []string{
		"val stays by viewModel.stays.collectAsState()",
		"val stayingExtenderIp by viewModel.stayingExtenderIp.collectAsState()",
		"val waitingExtenderIp = if (onStayOnExit != null) stayingExtenderIp else \"\"",
		"val stay = if (onStayOnExit != null) stays[row.clientId] else null",
	} {
		if !strings.Contains(screen, part) {
			t.Errorf("ProviderLocationsScreen.kt does not draw the stays last read: no %q", part)
		}
	}
	if regexp.MustCompile(`remember\([^)]*\)\s*\{[^}]*(stayOnExit|stayingExtenderIp|getStayOnExit)`).MatchString(screen) {
		t.Error("ProviderLocationsScreen.kt keeps an sdk stay answer in remember")
	}
}

// No Kotlin keeps a copy of the stay's rule, or a key standing in for it: which
// client id the connection stays on, its pin, the extender an offer pins, the
// stay's name and its location are the sdk's (connect CODESTYLE.md, SDK).
func TestStayOnExitKeepsNoCopyOfTheSdk(t *testing.T) {
	if _, err := os.Stat(filepath.Join(stayRoot(t), stayDir+"StayOnExit.kt")); err == nil {
		t.Error("StayOnExit.kt is back: the stay decision is the sdk's")
	}
	err := filepath.WalkDir(filepath.Join(stayRoot(t), "app/app/src/main"), func(path string, entry fs.DirEntry, err error) error {
		if err != nil || entry.IsDir() || !strings.HasSuffix(path, ".kt") {
			return err
		}
		rel, err := filepath.Rel(stayRoot(t), path)
		if err != nil {
			return err
		}
		code := stayKotlin(t, rel)
		for _, copy := range []string{
			"stayingClientId", "enum class StayOnExitState", "fun stayOnExitState(",
			"class StayOnExitTarget", "fun stayOnExitTarget(", "fun stayOnExitName(",
			"fun stayOnExitPinnedExtenderIp(",
		} {
			if strings.Contains(code, copy) {
				t.Errorf("%s has %q: the stay is the sdk's", rel, copy)
			}
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	for _, name := range []string{"ProviderLocationsViewModel.kt", "ProviderLocationsScreen.kt"} {
		code := stayKotlin(t, stayDir+name)
		for _, copy := range []string{
			"ConnectLocation()", "ConnectLocationId()", "networkPeer", "connectLocationId",
			"supportsExtenderPin",
		} {
			if strings.Contains(code, copy) {
				t.Errorf("%s has %q: the stay's location and its pin are the sdk's", name, copy)
			}
		}
	}
	nav := stayKotlin(t, "app/app/src/main/java/com/bringyour/network/ui/MainNavHost.kt")
	route := stayFunction(nav, "composable<Route.ProviderLocations>(")
	if !strings.Contains(route, "ProviderLocationsScreen(") {
		t.Fatal("MainNavHost.kt has no provider locations route")
	}
	if strings.Contains(route, "connectLocationId") {
		t.Error("the provider locations route reads the current location's client id: which provider the connection stays on is the sdk's")
	}
}

// The connected providers are read off the main thread too. refresh asks for
// a reading, and readRows makes it on Dispatchers.Default (ConflatedSnapshot):
// each provider is a dozen calls over JNI. publishRows publishes it on the
// main thread. refresh used to read the whole list on the main thread at
// every change of the connected providers, after the stays had moved off it
// (factury crash/android A12; android a4cf2a93a for the stats view models).
func TestProviderLocationsAreReadOffTheMainThread(t *testing.T) {
	model := stayKotlin(t, stayDir+"ProviderLocationsViewModel.kt")
	if refresh := stayFunction(model, "fun refresh()"); refresh != "{ rowsSnapshot?.request() }" {
		t.Errorf("refresh reads the providers itself: %s", refresh)
	}
	attach := stayFunction(model, "private fun attach(device: DeviceLocal?)")
	stayInOrder(t, "attach", attach,
		"rowsSnapshot?.close()",
		"val rowsReading = if (controller == null) null else ConflatedSnapshot(",
		"readContext = Dispatchers.Default,",
		"read = { readRows(controller) },",
		"publish = { rows -> publishRows(rows) },",
		"rowsSnapshot = rowsReading",
		"sub = device?.addConnectedProviderLocationChangeListener { rowsReading?.request() }",
	)
	// the list and its values are read in readRows only
	read := stayFunction(model, "private fun readRows(controller: ProviderLocationsViewController): List<ProviderLocationRow>")
	for _, value := range []string{".providerLocations", "locations.len()", "locations.get(i)", "location.cityLat", "location.extenderIps"} {
		if n := strings.Count(read, value); n == 0 || n != strings.Count(model, value) {
			t.Errorf("%s is read outside readRows, on the main thread", value)
		}
	}
	if !strings.Contains(stayFunction(model, "override fun onCleared()"), "rowsSnapshot?.close()") {
		t.Error("onCleared leaves the rows' readings open")
	}
}
