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
// until the sheet closed.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-manage-devices-connecting_test.go

const manageDevicesConnectingSource = "app/app/src/main/java/com/bringyour/network/ui/account/ManageDevicesStore.kt"

func manageDevicesConnectingKotlin(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), manageDevicesConnectingSource))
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
	store := manageDevicesConnectingKotlin(t)
	if !strings.Contains(store, "connectingThisDevice = snapshot.connectingThisDevice") {
		t.Error("the store does not take the snapshot's connectingThisDevice")
	}
	at := strings.Index(store, "val connecting: Boolean")
	if at < 0 {
		t.Fatal("the store's connecting is not read from the snapshot (val connecting: Boolean)")
	}
	getter := store[at:]
	if end := strings.Index(getter, "\n\n"); 0 <= end {
		getter = getter[:end]
	}
	if !strings.Contains(getter, "ui.connectingThisDevice") {
		t.Error("connecting does not read the sdk's field (ui.connectingThisDevice)")
	}
}

func TestManageDevicesConnectingHasNoTimerOfTheApps(t *testing.T) {
	store := manageDevicesConnectingKotlin(t)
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
