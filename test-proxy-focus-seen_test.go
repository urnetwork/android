package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The join notification's mark on the hotspot proxy devices screen clears by
// the controller's one rule (owner, 2026-12-08: "Fix now, through the SDK"):
// ProxyViewController keeps the focus for the showing in which the screen
// showed its device, and its Stop, as the screen hides, clears it. The view
// model kept its own rule (HotspotProxyFocusSeen) and cleared the focus
// itself as the screen hid or the device's sheet opened; Apple cleared it 4 s
// after it showed, and Windows and Linux at once.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-proxy-focus-seen_test.go

const proxyFocusSeenSourceRoot = "app/app/src/main/java/com/bringyour/network/ui/settings"

func proxyFocusSeenKotlin(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), proxyFocusSeenSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return proxyFocusSeenCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func proxyFocusSeenCode(source string) string {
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

func TestProxyFocusSeenIsTheControllers(t *testing.T) {
	model := proxyFocusSeenKotlin(t, "HotspotProxyViewModel.kt")
	if strings.Contains(model, "setFocusDeviceId(") {
		t.Error("the view model clears the focus itself (setFocusDeviceId)")
	}
	if strings.Contains(model, "focusSeen") {
		t.Error("the view model keeps its own rule for when the focus was seen")
	}
	at := strings.Index(model, "fun setVisible(visible: Boolean)")
	if at < 0 {
		t.Fatal("HotspotProxyViewModel no longer has setVisible; update this test")
	}
	setVisible := model[at:]
	if end := strings.Index(setVisible, "\n    }"); 0 <= end {
		setVisible = setVisible[:end]
	}
	// the stop that clears a seen focus is the visibility's
	if !strings.Contains(setVisible, "controllerOwner.setVisible(visible)") {
		t.Error("setVisible no longer starts and stops the controller with the screen")
	}
}

func TestProxyFocusSeenHasNoRuleOfTheApps(t *testing.T) {
	presentation := proxyFocusSeenKotlin(t, "HotspotProxyPresentation.kt")
	for _, own := range []string{"class HotspotProxyFocusSeen", "fun focusShown("} {
		if strings.Contains(presentation, own) {
			t.Errorf("HotspotProxyPresentation keeps the app's own focus rule (%s)", own)
		}
	}
}
