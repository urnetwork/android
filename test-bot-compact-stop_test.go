package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

const botCompactStopRoot = "app/app/src/main/java/com/bringyour/network/ui/bot/run"

// A run page source, its white space one space each.
func botCompactStopRead(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), botCompactStopRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return strings.Join(strings.Fields(string(data)), " ")
}

// The code from start to the first end after it.
func botCompactStopBetween(t *testing.T, name string, code string, start string, end string) string {
	t.Helper()
	_, after, found := strings.Cut(code, start)
	if !found {
		t.Fatalf("%s: no %q", name, start)
	}
	body, _, found := strings.Cut(after, end)
	if !found {
		t.Fatalf("%s: no %q after %q", name, end, start)
	}
	return body
}

// A summary takes as long as its model works, and the person can end it at any
// time (DESIGN-COMPUTE 7.4): on Compact's sheet, which says that the summary is
// being made, and in the composer once the sheet is away. The end they asked
// for is no failure to read, so the sheet closes before the stop is sent: the
// sdk's controller tells a compaction's end only on a sheet that still waits
// for it.
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-bot-compact-stop_test.go
func TestTheSummaryBeingMadeCanBeStopped(t *testing.T) {
	sheet := botCompactStopBetween(t, "BotRunSheets.kt", botCompactStopRead(t, "BotRunSheets.kt"), "internal fun BotCompactSheet(", "@Composable internal fun ")
	for _, want := range []string{
		"val busy = compact.state == Sdk.SidecarBotCompactCompacting",
		"if (busy) { KitButtonPair( secondary = { KitButton(KitAction(stringResource(R.string.bot_run_stop), danger = true, enabled = canStop, onClick = onStop),",
		"if (busy) { KitNote(stringResource(R.string.bot_run_compacting)) if (canStop && stopCharged) KitNote(stringResource(R.string.bot_run_stop_charged)) }",
	} {
		if !strings.Contains(sheet, want) {
			t.Errorf("Compact's sheet does not show the summary being made with its Stop: %s", want)
		}
	}

	page := botCompactStopRead(t, "BotRunConnected.kt")
	call := botCompactStopBetween(t, "BotRunConnected.kt", page, "BotCompactSheet( ui.compact, ", " ) }")
	for _, want := range []string{"canStop = ui.canStop,", "stopCharged = ui.model?.stopCharged == true,", "onStop = calls::stopCompact,"} {
		if !strings.Contains(call, want) {
			t.Errorf("Compact's sheet is not wired to the session's stop: %s", want)
		}
	}
	stop := botCompactStopBetween(t, "BotRunPages.kt", botCompactStopRead(t, "BotRunPages.kt"), "fun stopCompact() { ", " }")
	if stop != "closeCompact() stopTurn()" {
		t.Errorf("the stop is told as a failed summary, or not sent: %s", stop)
	}

	foot := botCompactStopBetween(t, "BotRunPage.kt", botCompactStopRead(t, "BotRunPage.kt"), "private fun BotRunFoot(", "@Composable private fun ")
	if !strings.Contains(foot, "if (ui?.canStop == true) add(KitAction(stringResource(R.string.bot_run_stop), danger = true, onClick = actions::stopTurn))") {
		t.Error("the composer has no Stop while the session is at work")
	}
}
