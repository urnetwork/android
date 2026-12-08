package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The private extender saves through the sdk's one rule (owner, 2026-12-08:
// "Fix now, through the SDK"): ExtenderViewController.setPrivateExtender, or
// NetworkSpace.setPrivateExtender while no controller is open, which trims,
// clears the whole value for a blank address, and writes nothing when the
// value is unchanged. The view model handed every Save to the space manager
// (manager.updateNetworkSpace), and the manager makes a new space generation
// for any value set, so a Save with nothing changed rebuilt the space.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-private-extender-save_test.go

const privateExtenderSaveSource = "app/app/src/main/java/com/bringyour/network/ui/account/ExtendersViewModel.kt"

func privateExtenderSaveKotlin(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), privateExtenderSaveSource))
	if err != nil {
		t.Fatal(err)
	}
	return privateExtenderSaveCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func privateExtenderSaveCode(source string) string {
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

// From `start` to the next declaration after it.
func privateExtenderSaveSection(t *testing.T, source string, start string) string {
	t.Helper()
	at := strings.Index(source, start)
	if at < 0 {
		t.Fatalf("cannot find %q; update this test", start)
	}
	section := source[at:]
	for _, next := range []string{"\n    fun ", "\n    private fun ", "\n        override fun "} {
		if end := strings.Index(section[len(start):], next); 0 <= end {
			section = section[:len(start)+end]
		}
	}
	return section
}

func TestPrivateExtenderSaveIsTheSdks(t *testing.T) {
	model := privateExtenderSaveKotlin(t)
	save := privateExtenderSaveSection(t, model, "fun savePrivateExtender(ip: String, secret: String): Boolean")
	for _, call := range []string{"vc.setPrivateExtender(ip, secret)", "space.setPrivateExtender(ip, secret)"} {
		if !strings.Contains(save, call) {
			t.Errorf("savePrivateExtender does not save through the sdk (%s)", call)
		}
	}
	// the write that rebuilt the space for an unchanged form, and its own
	// reading of a cleared extender
	for _, own := range []string{"updateNetworkSpace", "NetExtender()", ".netExtender =", ".trim()"} {
		if strings.Contains(save, own) {
			t.Errorf("savePrivateExtender writes the value itself (%s)", own)
		}
	}
	if strings.Contains(model, "updateNetworkSpace") {
		t.Error("ExtendersViewModel still hands values to the space manager")
	}
}

func TestPrivateExtenderReadIsTheSdks(t *testing.T) {
	read := privateExtenderSaveSection(t, privateExtenderSaveKotlin(t), "override fun readPrivateExtender()")
	if !strings.Contains(read, "controllerOwner.controller?.privateExtender") || !strings.Contains(read, "networkSpace()?.privateExtender") {
		t.Error("readPrivateExtender does not read the sdk's private extender (the controller's, else the space's)")
	}
	if strings.Contains(read, ".netExtender") {
		t.Error("readPrivateExtender reads the space's raw value")
	}
}
