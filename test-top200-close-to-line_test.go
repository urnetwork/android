package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The Top 200 line on Android (owner, 2026-12-08: "Fix now, through the SDK"):
// one close-to-line rule (sdk SnTopCloseToLine: the borderline label, or an
// estimate within 20% of the line either way) and one Earnings tile (sdk
// SnTopTile: kind, action, close to the line), both decided in the sdk as it
// decodes GET /sn/top and /sn/top/me, with their tests in the sdk. Android
// kept the margin rule itself (closeMargin), warned on a claimed tile only for
// the borderline label, and put a row with both the claim prompt and fleets on
// its fleets. A claimed tile's warning that its spot is at risk is the sdk's
// too (SnTopTile.DemotionWarning: close to the line, or 20% or more below it;
// owner, 2026-12-08: "Show the warning"), where Android warned only close to
// the line.
//
// The app is Kotlin that can't run here, so these read it, with its comments
// blanked so prose can't satisfy a check.
// Run: GOWORK=off go test -count=1 test-top200-close-to-line_test.go

const top200SourceRoot = "app/app/src/main/java/com/bringyour/network/ui"

func top200Read(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), top200SourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return top200Code(string(data))
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func top200Code(source string) string {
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
	return code.String()
}

// The text from `from` to the first `to` after it.
func top200Between(t *testing.T, where, code, from, to string) string {
	t.Helper()
	start := strings.Index(code, from)
	if start < 0 {
		t.Fatalf("%s no longer has %q", where, from)
	}
	end := strings.Index(code[start:], to)
	if end < 0 {
		t.Fatalf("%s: no %q after %q", where, to, from)
	}
	return code[start : start+end+len(to)]
}

func TestTop200CloseToLineIsTheSdks(t *testing.T) {
	presentation := top200Read(t, "leaderboard/ProtocolLeaderboardPresentation.kt")
	prompt := top200Between(t, "ProtocolLeaderboardPresentation.kt", presentation, "fun protocolClaimPrompt(", "\n}")
	if !strings.Contains(prompt, "borderline = row.closeToLine,") {
		t.Error("the claim prompt's close-to-the-line line is not the sdk's")
	}
	for _, gone := range []string{"closeMargin", "Math.abs(row.margin)"} {
		if strings.Contains(presentation, gone) {
			t.Errorf("the app keeps its own close-to-the-line rule: %s", gone)
		}
	}
	client := top200Read(t, "leaderboard/SdkProtocolTopClient.kt")
	for _, want := range []string{
		"closeToLine = row.closeToLine,",
		"tile = result.tile?.let(::protocolTileOf),",
		"closeToLine = tile.closeToLine,",
	} {
		if !strings.Contains(client, want) {
			t.Errorf("SdkProtocolTopClient.kt does not carry the sdk's answer: %s", want)
		}
	}
}

func TestTop200TileIsTheSdks(t *testing.T) {
	state := top200Read(t, "wallet/Top200TileState.kt")
	tile := top200Between(t, "Top200TileState.kt", state, "fun top200TileState(answer: ProtocolTopMe?): Top200TileState {", "\n}")
	for _, want := range []string{
		"val tile = answer.tile ?: return Top200TileState.Hidden",
		"return when (tile.kind) {",
		"Sdk.SnTopTileKindClaimed -> Top200TileState.Claimed(",
		"bindingOpen = tile.action == Sdk.SnTopTileActionSign,",
		"nearLine = tile.demotionWarning,",
		"Sdk.SnTopTileKindClaim -> Top200TileState.Projected(",
		"bindingOpen = tile.action == Sdk.SnTopTileActionClaim,",
		"borderline = tile.closeToLine,",
		"Sdk.SnTopTileKindStarts -> row.start?.let { start ->",
	} {
		if !strings.Contains(tile, want) {
			t.Errorf("the tile does not draw the sdk's: %s", want)
		}
	}
	// no decision of the app's own: from the fleets, the label or the prompt
	for _, gone := range []string{"row.fleets.isNotEmpty()", "ProtocolLabel.BORDERLINE", "protocolClaimPrompt(", "bindingOpen == true"} {
		if strings.Contains(tile, gone) {
			t.Errorf("the tile decides for itself: %s", gone)
		}
	}
}

// A claimed tile warns that its spot is at risk when the sdk says so
// (SnTopTile.DemotionWarning), never on closeness alone: far below the line it
// warns too.
func TestTop200ClaimedWarningIsTheSdks(t *testing.T) {
	state := top200Read(t, "wallet/Top200TileState.kt")
	claimed := top200Between(t, "Top200TileState.kt", state, "Sdk.SnTopTileKindClaimed -> Top200TileState.Claimed(", "\n        )")
	if !strings.Contains(claimed, "nearLine = tile.demotionWarning,") {
		t.Error("the claimed tile's warning is not the sdk's demotion warning")
	}
	if strings.Contains(claimed, "tile.closeToLine") || strings.Contains(claimed, "margin <") {
		t.Error("the claimed tile decides its warning for itself")
	}
	client := top200Read(t, "leaderboard/SdkProtocolTopClient.kt")
	if !strings.Contains(client, "demotionWarning = tile.demotionWarning,") {
		t.Error("SdkProtocolTopClient.kt does not carry the sdk's demotion warning")
	}
}

// A claimed spot that hasn't started (SnTopTileKindStarts) has its tile on the
// Earnings page and its line on the Protocol tab's own card, ranked or not. The
// server ends the claim prompt once a binding is on record, so without them the
// app showed nothing of the spot until its first epoch.
func TestTop200SpotStartIsShown(t *testing.T) {
	for _, c := range []struct {
		file string
		want []string
	}{
		{"leaderboard/SdkProtocolTopClient.kt", []string{
			"start = row.startsText.orEmpty().ifEmpty { null }?.let { textId ->",
			"epoch = row.boundFromEpoch, startMillis = millisOf(row.boundFromTime)",
		}},
		{"wallet/EarningsScreen.kt", []string{"is Top200TileState.Starts -> {", "Top200StartsRow("}},
		{"wallet/Top200Tile.kt", []string{"ProtocolSpotStartLine(start = state.start, text = text)"}},
		{"leaderboard/ProtocolLeaderboardTab.kt", []string{
			"standing.start?.let { ProtocolSpotStartLine(start = it, text = text) }",
			"unranked.start?.let { ProtocolSpotStartLine(start = it, text = text) }",
		}},
	} {
		code := top200Read(t, c.file)
		for _, want := range c.want {
			if !strings.Contains(code, want) {
				t.Errorf("%s does not show the start of a claimed spot: %s", c.file, want)
			}
		}
	}
}
