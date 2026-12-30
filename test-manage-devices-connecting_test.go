package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// "Connecting this device…" after a removal added this device again is the
// sdk's, timed (owner, 2026-12-08: "Fix now, through the SDK"):
// ManageDevicesSnapshot.connectingThisDevice is set with each add retry and
// cleared 10 s later. The store timed it itself, a 10 s handler timer started
// when the snapshot's addRetryCount rose, while Windows and Linux kept it up
// until the sheet closed. The page reads the field of the store's values.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-manage-devices-connecting_test.go

const (
	manageDevicesConnectingSource = "app/app/src/main/java/com/bringyour/network/ui/account/ManageDevicesStore.kt"
	manageDevicesConnectingScreen = "app/app/src/main/java/com/bringyour/network/ui/account/ManageDevicesScreen.kt"
)

func manageDevicesConnectingKotlin(t *testing.T, path string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), path))
	if err != nil {
		t.Fatal(err)
	}
	return manageDevicesConnectingCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func manageDevicesConnectingCode(source string) string {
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
			if c == '\\' && i+1 < len(source) {
				code.WriteString("  ")
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
			} else {
				code.WriteByte(' ')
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

func TestManageDevicesConnectingIsTheSdks(t *testing.T) {
	store := manageDevicesConnectingKotlin(t, manageDevicesConnectingSource)
	if !strings.Contains(store, "connectingThisDevice = snapshot.connectingThisDevice") {
		t.Error("the store does not take the snapshot's connectingThisDevice")
	}
	if !strings.Contains(store, "val connectingThisDevice: Boolean") {
		t.Error("the page's values do not have the sdk's field (val connectingThisDevice: Boolean)")
	}
	// the page shows the line by that field and nothing else
	screen := manageDevicesConnectingKotlin(t, manageDevicesConnectingScreen)
	const line = "R.string.manage_devices_connecting)"
	if count := strings.Count(screen, line); count != 1 {
		t.Fatalf("the page says it is connecting in %d places, not one", count)
	}
	const shown = "if (ui.connectingThisDevice) {"
	at := strings.Index(screen, shown)
	if at < 0 || strings.Count(screen, "connectingThisDevice") != 1 {
		t.Fatalf("the page does not show the line by the sdk's field alone (%s)", shown)
	}
	depth, end := 0, at+len(shown)-1
	for ; end < len(screen); end++ {
		if screen[end] == '{' {
			depth++
		} else if screen[end] == '}' {
			depth--
			if depth == 0 {
				break
			}
		}
	}
	if !strings.Contains(screen[at:end], line) {
		t.Errorf("the page says it is connecting outside %s", shown)
	}
	if !strings.Contains(screen, "ui = store.ui,") {
		t.Error("the page is not drawn from the store's values (ui = store.ui)")
	}
}

func TestManageDevicesConnectingHasNoTimerOfTheApps(t *testing.T) {
	store := manageDevicesConnectingKotlin(t, manageDevicesConnectingSource)
	for _, own := range []string{
		"CONNECTING_MILLIS",
		"clearConnecting",
		"postDelayed(",
		"addRetryCount > ui.addRetryCount",
		"connecting = true",
		"var connecting",
	} {
		if strings.Contains(store, own) {
			t.Errorf("the store keeps its own connecting time (%s)", own)
		}
	}
}
