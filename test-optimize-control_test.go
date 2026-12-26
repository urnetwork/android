package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The connect screen's Optimize line (owner, 2026-12-26): "a subtle
// "optimize" button under "connected to N providers"", with "a spinner to
// show the overall progress". One tap tests the connected providers and
// replaces the slow ones; after a location change the sdk does it by itself.
//
// Every rule is the sdk's (OptimizeViewController): when the line shows, when
// it can be tapped, the progress, the result and how long it stays. The app
// draws the snapshot. The composables need a device, so these read them, with
// their comments blanked so prose can't satisfy a check:
//   - the line sits right under the status line in every arrangement, and its
//     place is always kept: the graphic is sized to the room the status
//     leaves, so it does not move when the line comes, goes or changes;
//   - it is a button only while the sdk lets it be tapped, and draws the
//     speed check's ring;
//   - the app has no rule or timer of its own;
//   - the words are in every catalog.
//
// What it reads and what a screen reader is told is OptimizeLineReadingTest's.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-optimize-control_test.go

const optimizeUi = "app/app/src/main/java/com/bringyour/network/ui/connect"

func optimizeRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

var (
	optimizeBlockComment = regexp.MustCompile(`(?s)/\*.*?\*/`)
	optimizeLineComment  = regexp.MustCompile(`(?m)(^|\s)//.*$`)
)

// A Kotlin source with its comments gone and every run of white space one space.
func optimizeKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(optimizeRoot(t), optimizeUi, name))
	if err != nil {
		t.Fatal(err)
	}
	code := optimizeBlockComment.ReplaceAllString(string(data), " ")
	code = optimizeLineComment.ReplaceAllString(code, " ")
	return strings.Join(strings.Fields(code), " ")
}

func optimizeHas(t *testing.T, what string, code string, parts ...string) {
	t.Helper()
	rest := code
	for _, part := range parts {
		i := strings.Index(rest, part)
		if i < 0 {
			t.Errorf("%s: missing %q, or out of order", what, part)
			return
		}
		rest = rest[i+len(part):]
	}
}

func TestOptimizeLineKeepsItsPlaceUnderTheStatus(t *testing.T) {
	screen := optimizeKotlin(t, "ConnectScreen.kt")
	optimizeHas(t, "the status", screen,
		"val connectStatusIndicator: @Composable () -> Unit = { Column(horizontalAlignment = Alignment.CenterHorizontally) { ConnectStatusIndicator(",
		"OptimizeLineHost( viewModel = optimizeViewModel, covered = !connectStatusTellsOfProviders(")
	// the drawer, the side by side panes and the stacked ones draw that status
	for part, want := range map[string]int{
		"status = connectStatusIndicator,": 1,
		"below = connectStatusIndicator,":  1,
		"connectStatusIndicator()":         1,
		"OptimizeLineHost(":                1,
	} {
		if got := strings.Count(screen, part); got != want {
			t.Errorf("ConnectScreen has %q %d times, want %d", part, got, want)
		}
	}

	line := optimizeKotlin(t, "OptimizeLine.kt")
	optimizeHas(t, "the line's box", line,
		"private val OptimizeLineHeight = 48.dp",
		"internal fun OptimizeLine(",
		"Box( modifier = Modifier .fillMaxWidth() .heightIn(min = OptimizeLineHeight),",
		"OptimizeTextKeys.forEach { key -> OptimizeRow(",
		".alpha(0f)",
		"if (line != null && words != null) {")

	// the status line opens the provider details by the same rule
	optimizeHas(t, "the status line", optimizeKotlin(t, "ConnectStatusIndicator.kt"),
		"internal fun connectStatusTellsOfProviders(",
		"val showProviderLocations = onShowProviderLocations?.takeIf { connectStatusTellsOfProviders(")
}

func TestOptimizeLineOnlyDraws(t *testing.T) {
	line := optimizeKotlin(t, "OptimizeLine.kt")
	// one clickable in every state: a remote's or a keyboard's focus stays on
	// the line when the tap starts the run. Outside of it, so in place of what
	// it says of itself, a screen reader is told of a button only while the
	// line is one, and in every state of the focus, which the clickable's own
	// would have said
	optimizeHas(t, "the button", line,
		"val tap = { if (canTap) { tapped = true onOptimize() } }",
		".clearAndSetSemantics { contentDescription = spoken focused = focusedNow if (canTap) { role = Role.Button onClick { tap() true } } }",
		".focusRing(OptimizeShape)",
		".pointerHoverIcon(if (canTap) PointerIcon.Hand else PointerIcon.Default)",
		".clickable( interactionSource = interactionSource, indication = if (canTap) LocalIndication.current else null, onClick = tap, )")
	if strings.Count(line, ".clickable(") != 1 || strings.Contains(line, "else { Modifier }") {
		t.Error("the line changes its modifiers with its state: the focus is lost when it stops being a button")
	}
	optimizeHas(t, "the ring", line,
		"CircularProgressIndicator( progress = { shown },", "color = ButtonBlue, strokeWidth = 2.dp, trackColor = TextMuted.copy(alpha = 0.24f),")
	optimizeHas(t, "the controller is open while the line shows", line,
		"LifecycleStartEffect(viewModel) { viewModel.open() onStopOrDispose { viewModel.close() } }")
	for _, name := range []string{"OptimizeLine.kt", "OptimizeLineReading.kt", "OptimizeViewModel.kt"} {
		code := optimizeKotlin(t, name)
		for _, rule := range []string{"delay(", "Timer", "removeSlowProviders", "testConnectedProviders", "windowCurrentSize"} {
			if strings.Contains(code, rule) {
				t.Errorf("%s has %q: the sdk decides", name, rule)
			}
		}
	}
}

// The keys are written in localizations and generated into the catalogs.
func TestOptimizeWordsAreInTheCatalogs(t *testing.T) {
	line := optimizeKotlin(t, "OptimizeLine.kt")
	catalogs, err := filepath.Glob(filepath.Join(optimizeRoot(t), "app/app/src/main/res/values*/strings.xml"))
	if err != nil || len(catalogs) < 20 {
		t.Fatalf("found %d catalogs (%v)", len(catalogs), err)
	}
	for key, kind := range map[string]string{
		"connect_optimize": "string", "connect_optimizing": "string", "connect_optimize_removed": "plurals",
		"connect_optimize_none": "string", "connect_optimize_failed": "string", "connect_optimize_hint": "string",
	} {
		if !regexp.MustCompile(`R\.` + kind + `\.` + key + `\b`).MatchString(line) {
			t.Errorf("the app does not show %s", key)
		}
		var missing []string
		for _, catalog := range catalogs {
			data, err := os.ReadFile(catalog)
			if err != nil {
				t.Fatal(err)
			}
			if !strings.Contains(string(data), `<`+kind+` name="`+key+`">`) {
				missing = append(missing, filepath.Base(filepath.Dir(catalog)))
			}
		}
		if 0 < len(missing) {
			t.Errorf("%s is missing in %d catalogs: %s", key, len(missing), strings.Join(missing, " "))
		}
	}
}
