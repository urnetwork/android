package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// "Route locally" in the split rules activity is the sdk's offer (owner,
// 2026-12-08: "Fix now, through the SDK"): each BlockActionViewController row
// carries SafetyRule and OffersRouteLocal, and the row draws them. The app's
// own rule offered the route for a safety drop without checking that it was
// blocked, so with the kill switch off, the default, it offered to route
// locally traffic already routed locally.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-route-local-offer_test.go

const routeLocalOfferSourceRoot = "app/app/src/main/java/com/bringyour/network/ui/stats"

func routeLocalOfferKotlin(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), routeLocalOfferSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return routeLocalOfferCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func routeLocalOfferCode(source string) string {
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

// From `start` to the next `end` after it, or to the end of the source.
func routeLocalOfferSection(t *testing.T, source string, start string, end string) string {
	t.Helper()
	at := strings.Index(source, start)
	if at < 0 {
		t.Fatalf("cannot find %q; update this test", start)
	}
	section := source[at:]
	if stop := strings.Index(section[len(start):], end); 0 <= stop {
		section = section[:len(start)+stop]
	}
	return section
}

func TestRouteLocalOfferRowsReadTheSdksFields(t *testing.T) {
	model := routeLocalOfferKotlin(t, "BlockActionsViewModel.kt")
	read := routeLocalOfferSection(t, model, "private fun readBlockActions()", "private fun ")
	for _, field := range []string{"safetyRule = action.safetyRule", "offersRouteLocal = action.offersRouteLocal"} {
		if !strings.Contains(read, field) {
			t.Errorf("readBlockActions does not take the sdk row's field (%s)", field)
		}
	}
	// the methods the app derived the rule from
	for _, own := range []string{"isSecurity()", "routeLocalOverridable()"} {
		if strings.Contains(read, own) {
			t.Errorf("readBlockActions still derives the reading itself (%s)", own)
		}
	}
}

func TestRouteLocalOfferIsNoRuleOfTheApps(t *testing.T) {
	model := routeLocalOfferKotlin(t, "BlockActionsViewModel.kt")
	ui := routeLocalOfferSection(t, model, "data class BlockActionUi(", "\n}\n")
	// a constructor field, set from the sdk; not a getter over other fields
	if !regexp.MustCompile(`val offersRouteLocal: Boolean = false,`).MatchString(ui) {
		t.Error("BlockActionUi.offersRouteLocal is not a plain field the sdk sets")
	}
	if regexp.MustCompile(`val offersRouteLocal: Boolean\s*get\(\)`).MatchString(ui) {
		t.Error("BlockActionUi computes offersRouteLocal itself")
	}
	if strings.Contains(model, "routeLocalOverridable") {
		t.Error("BlockActionsViewModel keeps routeLocalOverridable, the input of the app's own rule")
	}
	screen := routeLocalOfferKotlin(t, "SplitRulesScreen.kt")
	if !strings.Contains(screen, "if (action.offersRouteLocal)") {
		t.Error("the editor target no longer follows the row's offer")
	}
}
