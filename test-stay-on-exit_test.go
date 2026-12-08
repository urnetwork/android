package main

import (
	"os"
	"path/filepath"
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

func TestStayOnExitIsTheSdks(t *testing.T) {
	model := stayKotlin(t, stayDir+"ProviderLocationsViewModel.kt")
	for _, part := range []string{
		"fun stayOnExit(row: ProviderLocationRow): StayOnExit? = vc?.getStayOnExit(row.clientId)",
		"fun stayOnExitLocation(row: ProviderLocationRow): ConnectLocation? = vc?.getStayOnExitLocation(row.clientId)",
		"fun stayingExtenderIp(): String = vc?.stayingExtenderIp ?: \"\"",
	} {
		if !strings.Contains(model, part) {
			t.Errorf("ProviderLocationsViewModel.kt no longer has %q", part)
		}
	}
	if strings.Contains(model, "ConnectLocation()") || strings.Contains(model, "networkPeer = false") {
		t.Error("the view model still builds the stay's location itself")
	}
	screen := stayKotlin(t, stayDir+"ProviderLocationsScreen.kt")
	for _, part := range []string{
		"remember(row, selectedClientId, stayingClientId) { viewModel.stayOnExit(row) }",
		"stayState = stay?.state ?: Sdk.StayOnExitNone",
		"stayExtenderIp = stay?.extenderIp ?: \"\"",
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
	if _, err := os.Stat(filepath.Join(stayRoot(t), stayDir+"StayOnExit.kt")); err == nil {
		t.Error("StayOnExit.kt is back: the stay decision is the sdk's")
	}
	// the pin's words are in the catalog
	strings_ := stayKotlin(t, "app/app/src/main/res/values/strings.xml")
	for _, key := range []string{"stay_on_this_exit_extender_note", "staying_on_this_exit_through_extender", "waiting_for_this_exit_through_extender"} {
		if !strings.Contains(strings_, `name="`+key+`"`) {
			t.Errorf("strings.xml has no %s", key)
		}
	}
}
