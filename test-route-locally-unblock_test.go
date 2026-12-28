package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// "Route locally" with the kill switch on makes the sdk's rule (owner,
// 2026-12-08: "User's choice wins"): the offer's editor creates the rule with
// Sdk.newRouteLocallyOverride, the hosts routed locally AND allowed, so a
// safety drop the kill switch blocked leaves from this device's address. The
// offer made a plain local rule, a route override alone, which connect keeps
// blocked under the kill switch. A row tap still makes a plain local rule.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-route-locally-unblock_test.go

const routeLocallyUnblockSourceRoot = "app/app/src/main/java/com/bringyour/network/ui/stats"

func routeLocallyUnblockKotlin(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), routeLocallyUnblockSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return routeLocallyUnblockCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func routeLocallyUnblockCode(source string) string {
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
func routeLocallyUnblockSection(t *testing.T, source string, start string, end string) string {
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

func TestRouteLocallyOfferOpensTheEditorAsTheOffer(t *testing.T) {
	screen := routeLocallyUnblockKotlin(t, "SplitRulesScreen.kt")
	target := routeLocallyUnblockSection(t, screen, "internal data class RuleEditorTarget(", ")")
	if !strings.Contains(target, "val mode: String = Sdk.SplitModeBypass") {
		t.Error("RuleEditorTarget does not carry the rule's mode, bypass for a new rule")
	}
	offer := routeLocallyUnblockSection(t, screen, "internal fun routeLocalEditorTarget(", "} else {")
	if !strings.Contains(offer, "mode = Sdk.SplitModeBypass") {
		t.Error("the Route locally offer does not open the editor on the sdk's bypass")
	}
	create := routeLocallyUnblockSection(t, screen, "onCreate = { hosts, mode ->", "}")
	if !strings.Contains(create, "blockActionsViewModel.createHostRule(hosts, mode)") {
		t.Error("Create does not pass the editor's mode on to the view model")
	}
}

// Since the split tunnel rules moved into the sdk (SplitRulesViewController),
// every bypass host rule is the sdk's canonical bypass, which carries the allow
// (sdk TestSplitTunnelKillSwitchLetsBypassHostOutAndBlockWins), so the offer and
// a row tap make the same rule, and the app shapes none.
func TestRouteLocallyRuleIsTheSdksRule(t *testing.T) {
	viewModel := routeLocallyUnblockKotlin(t, "BlockActionsViewModel.kt")
	create := routeLocallyUnblockSection(t, viewModel, "fun createHostRule(", "\n    fun ")
	if !strings.Contains(create, "edit(splitRulesVc) { it.createHostRule(listToSdkStringList(hosts), mode) }") {
		t.Error("createHostRule does not make the sdk's rule (SplitRulesViewController.CreateHostRule)")
	}
	for _, own := range []string{"BlockActionOverride()", "RouteOverride()", "BlockOverride()", ".blockOverride = ", ".routeOverride = ", ".local = ", "newRouteLocallyOverride"} {
		if strings.Contains(viewModel, own) {
			t.Errorf("the view model shapes a rule itself (%s)", own)
		}
	}
}
