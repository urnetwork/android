package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The search for a file says of how many repositories this phone has put the names away, and Search more beside it looks
// in those too (DESIGN-COMPUTE 39.5). The line alone, "3 repos not searched on this phone: Search more", names a button
// that isn't there. BotFileCardTest presses it; this holds the way from the button to the sdk, which no test of the
// screen goes, by the Kotlin's source, since that can't run here.
// Run: GOWORK=off go test -count=1 test-file-search-more_test.go

var fileSearchMoreComment = regexp.MustCompile(`(?m)(^|\s)//.*$`)

// A source of the file's screens without its comments, each run of space as one.
func fileSearchMoreRead(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network/ui/bot/files", name))
	if err != nil {
		t.Fatal(err)
	}
	return strings.Join(strings.Fields(fileSearchMoreComment.ReplaceAllString(string(data), "")), " ")
}

func TestFileSearchMoreIsAButton(t *testing.T) {
	for _, one := range []struct{ file, what, want string }{
		{"BotFiles.kt", "the line with its button, which waits while it is looked for",
			`if (0 < ui.awayCount) { block("away") { KitMessage( pluralStringResource(R.plurals.bot_file_repos_away_device, ui.awayCount, ui.awayCount), action = KitAction(stringResource(R.string.bot_file_search_more), enabled = ui.canSearchMore) { actions.searchMore() },`},
		{"BotFiles.kt", "the sdk's own line about it only once", `ui.coverage.filter { it != ui.awayLine }.forEach {`},
		{"BotFileScreen.kt", "the press on its way to the sdk", `override fun searchMore() = model.act { searchMore() }`},
		{"BotFileUi.kt", "how many the sdk says", `awayCount = awayCount.toInt(),`},
		{"BotFileUi.kt", "the sdk's line", `awayLine = awayLine,`},
		{"BotFileUi.kt", "whether it can be pressed", `canSearchMore = canSearchMore,`},
	} {
		if !strings.Contains(fileSearchMoreRead(t, one.file), one.want) {
			t.Errorf("%s doesn't have %s: %s", one.file, one.what, one.want)
		}
	}
}
