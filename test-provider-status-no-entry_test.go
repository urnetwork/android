package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The provider statistics' demand area is the sdk's rule (owner, 2026-12-08:
// "Fix now, through the SDK"): Sdk.providerDemandViewFor, which
// ProviderStatusViewController.GetDemandView answers too, says loading,
// unavailable, empty or bars, whether the "Why?" follows and whether a retry
// is offered. Each app ran its own state machine over the controller's
// getters, and they disagreed on a poll with no status for this device: this
// app and Linux said unavailable, while Apple hid the chart and Windows the
// row.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-provider-status-no-entry_test.go

const providerStatusNoEntrySourceRoot = "app/app/src/main/java/com/bringyour/network/ui/stats"

func providerStatusNoEntryKotlin(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), providerStatusNoEntrySourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return providerStatusNoEntryCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func providerStatusNoEntryCode(source string) string {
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

func TestProviderStatusNoEntryAreaIsTheSdks(t *testing.T) {
	presentation := providerStatusNoEntryKotlin(t, "ProviderStatusPresentation.kt")
	at := strings.Index(presentation, "fun fromSdk(vc: ProviderStatusViewController)")
	if at < 0 {
		t.Fatal("ProviderStatusUi.fromSdk is gone; update this test")
	}
	if !strings.Contains(presentation[at:], "Sdk.providerDemandViewFor(loaded, lastFetchError.isNotEmpty(), status)") {
		t.Error("fromSdk does not take the demand area from the sdk's rule over its own read")
	}
	chart := providerStatusNoEntryKotlin(t, "ProviderDemandChart.kt")
	if !strings.Contains(chart, "val display = status.display") {
		t.Error("the demand chart does not draw the snapshot's sdk display")
	}
}

func TestProviderStatusNoEntryHasNoAreaRuleOfTheApps(t *testing.T) {
	presentation := providerStatusNoEntryKotlin(t, "ProviderStatusPresentation.kt")
	// the app's own state machine and its inputs
	for _, own := range []string{
		"fun providerStatusDisplay(status: ProviderStatusUi)",
		"!status.hasStatus",
		"!status.hasAppearances",
		"appearancesPerMinute.all {",
		"val hasStatus",
		"val hasAppearances",
	} {
		if strings.Contains(presentation, own) {
			t.Errorf("ProviderStatusPresentation keeps its own demand area rule (%s)", own)
		}
	}
}
