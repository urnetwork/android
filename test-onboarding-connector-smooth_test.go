package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The onboarding's connector mark moves with the step bubbles' bar (owner
// 2026-12-18: "On the ios onboarding screen, the movement of the connector
// icon on the progress bar is messed up. it isn't a smooth movement."; the
// same design is fixed here).
//
// The root cause: after page 1 the host's overlay drew the mark over the
// pages, not the bar. The bar's slot only reported its bounds, and the host
// ran LaunchedEffect(state.inHeader, state.headerBounds, state.heroBounds)
// around a 520 ms tween: every bounds report cancelled the running tween and
// started a new one toward the latest bounds, so a moving bar was trailed by
// a mark that eased, stopped and eased again, and at rest any move of the bar
// was followed by a tween instead of the mark staying in it. Now the bar's
// slot draws the mark whenever it is not flying (IntroConnectorFlight.kt
// decides who draws it), and the host draws only the flight between page 1's
// route and the bar: one progress animated once per flight, placed at layout
// time between the two slots' latest bounds.
//
// These read the Kotlin, which can't run here, with its comments blanked so
// prose can't satisfy a check. The flight model's own rules are in
// IntroConnectorFlightTest (JVM).
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-onboarding-connector-smooth_test.go
//
// UR_ONBOARDING_CONNECTOR_SOURCE_ROOT runs the same checks against another
// copy of the android sources, such as a pre-fix export.

const onboardingConnectorDirectory = "app/app/src/main/java/com/bringyour/network/ui/introduction"

func onboardingConnectorRoot(t *testing.T) string {
	t.Helper()
	if alternate := os.Getenv("UR_ONBOARDING_CONNECTOR_SOURCE_ROOT"); alternate != "" {
		return alternate
	}
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// The Kotlin with its comments blanked, outside string literals, and every
// run of white space one space.
func onboardingConnectorKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(onboardingConnectorRoot(t), onboardingConnectorDirectory, name))
	if err != nil {
		t.Fatal(err)
	}
	source := string(data)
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

// The code of the declaration that starts with head, to the brace that
// closes the first brace after it.
func onboardingConnectorDeclaration(t *testing.T, code string, head string) string {
	t.Helper()
	start := strings.Index(code, head)
	if start < 0 {
		t.Fatalf("missing %q", head)
	}
	depth := 0
	for i := start; i < len(code); i++ {
		switch code[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return code[start : i+1]
			}
		}
	}
	t.Fatalf("unterminated %q", head)
	return ""
}

// Who draws the mark is one model: the route at rest on page 1, the header
// slot at rest after it, the host only during a flight. A move of a slot at
// rest starts nothing, leaving page 1 waits for the header slot's bounds, and
// a replaced flight's landing does not end the newer one.
func TestOnboardingConnectorFlightModel(t *testing.T) {
	path := filepath.Join(onboardingConnectorRoot(t), onboardingConnectorDirectory, "IntroConnectorFlight.kt")
	if _, err := os.Stat(path); err != nil {
		t.Fatalf("no flight model, so the host draws the mark at rest: %v", err)
	}
	model := onboardingConnectorKotlin(t, "IntroConnectorFlight.kt")
	holder := onboardingConnectorDeclaration(t, model, "val holder: IntroConnectorHolder")
	if !strings.Contains(holder, "flying -> IntroConnectorHolder.HOST inHeader -> IntroConnectorHolder.HEADER else -> IntroConnectorHolder.ROUTE") {
		t.Errorf("the holder is not host while flying, else the slot of the flow's page:\n%s", holder)
	}
	show := onboardingConnectorDeclaration(t, model, "fun show(")
	for _, want := range []string{
		"if (next == inHeader) { return this }",
		"if (next && !headerKnown) { return this }",
		"return IntroConnectorFlight( inHeader = next, flying = animate && routeKnown && headerKnown, flight = flight + 1, )",
	} {
		if !strings.Contains(show, want) {
			t.Errorf("show lacks %q:\n%s", want, show)
		}
	}
	if !strings.Contains(model, "fun land(landed: Int): IntroConnectorFlight = if (landed == flight) copy(flying = false) else this") {
		t.Errorf("a landing does not check that its flight is the latest")
	}
	if !strings.Contains(model, "fun introConnectorFlightBounds(route: Rect, header: Rect, progress: Float): Rect = lerp(route, header, progress)") {
		t.Errorf("the flight is not drawn between the two slots' bounds")
	}
}

// Each page's top bar draws the mark in its own slot whenever the slot holds
// it, so the mark is part of the bar; page 1's route draws it the same way.
// Before, the bar's slot drew nothing inside the host.
func TestOnboardingConnectorBarDrawsItsOwnMark(t *testing.T) {
	bar := onboardingConnectorDeclaration(t, onboardingConnectorKotlin(t, "IntroductionTopBar.kt"), "fun IntroductionTopBar(")
	if !strings.Contains(bar, ".introConnectorHeaderSlot(connector) ) { if (connector == null || connector.flight.holder == IntroConnectorHolder.HEADER) { IntroConnectorMark(") {
		t.Errorf("the top bar's slot does not draw the mark while it holds it:\n%s", bar)
	}

	traveller := onboardingConnectorKotlin(t, "IntroTraveller.kt")
	if !strings.Contains(traveller, ".introConnectorHero(connector) ) { if (connector == null || connector.flight.holder == IntroConnectorHolder.ROUTE) { IntroConnectorMark(") {
		t.Errorf("page 1's route does not draw the mark while it holds it")
	}
}

// The host draws the mark only while it flies, and a flight is one progress
// animated once: only a newer flight restarts it, never a bounds report. Its
// bounds are read at layout time from the slots' latest bounds. Before, the
// host drew the mark at rest too ("state.floating") and restarted its tween
// on every report of either slot's bounds.
func TestOnboardingConnectorHostDrawsOnlyTheFlight(t *testing.T) {
	connector := onboardingConnectorKotlin(t, "IntroConnector.kt")
	host := onboardingConnectorDeclaration(t, connector, "fun FloatingIntroConnector(")
	for _, unwanted := range []string{"floating", "state.headerBounds, ", "state.heroBounds, ", "rect.animateTo", "rect.snapTo"} {
		if strings.Contains(host, unwanted) {
			t.Errorf("the host still has %q:\n%s", unwanted, host)
		}
	}
	for _, want := range []string{
		"LaunchedEffect(state.inHeader, routeKnown, headerKnown) { val next = state.flight.show(",
		"LaunchedEffect(state.flight.flight) { val started = state.flight if (started.flying) { progress.animateTo(started.progress, tween(FLIGHT_MILLIS, easing = FastOutSlowInEasing)) state.flight = state.flight.land(started.flight) } else { progress.snapTo(started.progress) } }",
		"if (state.flight.holder == IntroConnectorHolder.HOST) { IntroConnectorMark( modifier = Modifier.layout { measurable, _ -> val bounds = introConnectorFlightBounds( route = state.heroBounds ?: Rect.Zero, header = state.headerBounds ?: Rect.Zero, progress = progress.value, )",
	} {
		if !strings.Contains(host, want) {
			t.Errorf("the host lacks %q:\n%s", want, host)
		}
	}
}
