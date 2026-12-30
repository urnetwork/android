package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// A message that waits for the agent is shown over the composer. A device from before the
// list of such messages (sdk, SidecarThreadSnapshot.Queued) sends their texts alone, and
// these are said too: beside the bot's own run and beside a session elsewhere.
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-bot-waiting-texts_test.go
func TestTheTextsOfAnOlderDeviceAreSaid(t *testing.T) {
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	bot := filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network/ui/bot")
	for name, wants := range map[string][]string{
		"run/BotThreadController.kt": {
			"waitingToGo = snapshot.steering?.values().orEmpty() + snapshot.followUp?.values().orEmpty(),",
		},
		"run/BotRunActs.kt": {
			"if (queued.isEmpty()) { for (text in texts) { Text(stringResource(R.string.bot_run_waiting_to_go, untrusted(text)),",
		},
		"run/BotRunPage.kt":                  {"BotQueuedMessages(thread.queued, thread.waitingToGo,"},
		"sessions/BotRemoteSessionScreen.kt": {"BotQueuedMessages(ui.queued, ui.waitingToGo,"},
	} {
		data, err := os.ReadFile(filepath.Join(bot, name))
		if err != nil {
			t.Fatal(err)
		}
		code := strings.Join(strings.Fields(string(data)), " ")
		for _, want := range wants {
			if !strings.Contains(code, want) {
				t.Errorf("%s leaves the texts of an older device unsaid: %s", name, want)
			}
		}
	}
}
