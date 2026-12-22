package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The leaderboard draws the sdk's controllers (owner 2026-12-08: "Fix now,
// through the SDK"; sdk points_leaderboard_own_flags_test.go and
// data_leaderboard_view_controller_test.go):
//   - the "show my network name" switch and the emoji tag go through the
//     points controller (SetPublic, SetEmojiTag), which holds a change until a
//     page asked after it lands and refreshes the rows itself. The app called
//     the api itself and kept its own edit clocks (ownFlagsEditedAt,
//     ownFlagsAppliedAt) to keep an older page from undoing a change.
//   - the switch is one value on every tab. The Protocol card kept a second
//     copy, read and set through its own client, which could disagree with the
//     Points tab's (audit item 21); now it draws the points controller's value
//     and sets it there, and reloads its board after a change.
//   - the Data tab's list is the DataLeaderboardViewController's, with its load
//     state: a failed read used to show as an empty list with no Try again.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-leaderboard-sdk-flags_test.go

const leaderboardFlagsSourceRoot = "app/app/src/main/java/com/bringyour/network"

func leaderboardFlagsRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func leaderboardFlagsKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(leaderboardFlagsRoot(t), leaderboardFlagsSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return leaderboardFlagsCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func leaderboardFlagsCode(source string) string {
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

// The declaration that starts with `signature`, through its closing brace. A
// signature ending in "(" has its parameters skipped first, so a parameter's
// default `{}` is not taken for the body.
func leaderboardFlagsBody(t *testing.T, where, code, signature string) string {
	t.Helper()
	at := strings.Index(code, signature)
	if at < 0 {
		t.Fatalf("%s no longer has %q; update this test", where, signature)
	}
	from := at + len(signature)
	if strings.HasSuffix(signature, "(") {
		depth := 1
		for depth > 0 && from < len(code) {
			switch code[from] {
			case '(':
				depth++
			case ')':
				depth--
			}
			from++
		}
	}
	open := strings.Index(code[from:], "{")
	if open < 0 {
		t.Fatalf("%s: %q has no body", where, signature)
	}
	depth := 0
	for i := from + open; i < len(code); i++ {
		switch code[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return code[at : i+1]
			}
		}
	}
	t.Fatalf("%s: %q is not closed", where, signature)
	return ""
}

func leaderboardFlagsHas(t *testing.T, where, code string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if !strings.Contains(code, needle) {
			t.Errorf("%s does not have %q", where, needle)
		}
	}
}

func leaderboardFlagsNone(t *testing.T, where, code string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if strings.Contains(code, needle) {
			t.Errorf("%s still has %q", where, needle)
		}
	}
}

func TestLeaderboardOwnFlagsAreThePointsControllers(t *testing.T) {
	const where = "PointsLeaderboardViewModel"
	model := leaderboardFlagsKotlin(t, "ui/leaderboard/PointsLeaderboardViewModel.kt")
	// the edit clocks, and the api calls they guarded
	leaderboardFlagsNone(t, where, model,
		"ownFlagsEditedAt",
		"ownFlagsAppliedAt",
		"setPointsLeaderboardPublic",
		"SetPointsLeaderboardPublicArgs",
		"SetEmojiTagArgs",
		"api.setEmojiTag",
	)
	set := leaderboardFlagsBody(t, where, model, "fun setPointsPublic(")
	leaderboardFlagsHas(t, where+".setPointsPublic", set, "openVc.setPublic(public)")
	save := leaderboardFlagsBody(t, where, model, "fun saveEmojiTag(")
	leaderboardFlagsHas(t, where+".saveEmojiTag", save, "openVc.setEmojiTag(tag)")
	toggle := leaderboardFlagsBody(t, where, model, "fun togglePointsPublic(")
	leaderboardFlagsHas(t, where+".togglePointsPublic", toggle, "setPointsPublic(!isPointsPublic)")
	// the controller refreshes the rows after a change itself
	for name, body := range map[string]string{"setPointsPublic": set, "saveEmojiTag": save, "togglePointsPublic": toggle} {
		leaderboardFlagsNone(t, where+"."+name, body, "refresh()", "isSettingPublic = ", "isSavingEmojiTag = ")
	}
	// the switch, the tag and their busy states, from the controller on every change
	read := leaderboardFlagsBody(t, where, model, "private fun readState(")
	leaderboardFlagsHas(t, where+".readState", read,
		"me = openVc.me?.let { PointsLeaderboardMeUi(it.row?.let(::toUi), it.pointsLeaderboardPublic) }",
		"isSettingPublic = openVc.isSettingPublic",
		"isSavingEmojiTag = openVc.isSavingEmojiTag",
	)
	show := leaderboardFlagsBody(t, where, model, "private fun showState(")
	leaderboardFlagsHas(t, where+".showState", show,
		"isPointsPublic = reading.me?.isPublic",
		"emojiTag = reading.me?.row?.emojiTag",
		"isSettingPublic = reading.isSettingPublic",
		"isSavingEmojiTag = reading.isSavingEmojiTag",
	)
}

// Every Kotlin file of the app (each flavor's too, not the tests).
func leaderboardFlagsAppSources(t *testing.T) map[string]string {
	t.Helper()
	sources := map[string]string{}
	src := filepath.Join(leaderboardFlagsRoot(t), "app/app/src")
	err := filepath.WalkDir(src, func(path string, entry fs.DirEntry, err error) error {
		if err != nil {
			return err
		}
		rel, _ := filepath.Rel(src, path)
		if entry.IsDir() {
			// the unit tests and the instrumented tests
			if strings.HasPrefix(rel, "test") || strings.HasPrefix(rel, "androidTest") {
				return filepath.SkipDir
			}
			return nil
		}
		if strings.HasSuffix(path, ".kt") {
			data, err := os.ReadFile(path)
			if err != nil {
				return err
			}
			sources[rel] = leaderboardFlagsCode(string(data))
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if len(sources) == 0 {
		t.Fatal("no Kotlin found under app/app/src")
	}
	return sources
}

func TestLeaderboardOwnFlagsAreSetOnlyByThePointsController(t *testing.T) {
	for rel, code := range leaderboardFlagsAppSources(t) {
		leaderboardFlagsNone(t, rel, code,
			"setPointsLeaderboardPublic",
			"SetPointsLeaderboardPublicArgs",
			"SetEmojiTagArgs",
		)
	}
}

func TestLeaderboardProtocolCardHasNoSecondSwitch(t *testing.T) {
	model := leaderboardFlagsKotlin(t, "ui/leaderboard/ProtocolLeaderboardModel.kt")
	// its own read and change of the switch, and the client calls behind them
	leaderboardFlagsNone(t, "ProtocolLeaderboardModel", model,
		"fun namePublic(",
		"fun setNamePublic(",
		"loadNamePublic",
		"nameSequence",
		"opened.namePublic",
		"opened.setNamePublic",
	)
	shown := leaderboardFlagsBody(t, "ProtocolLeaderboardModel", model, "fun showNameSwitch(")
	leaderboardFlagsHas(t, "ProtocolLeaderboardModel.showNameSwitch", shown,
		"apply(state.copy(namePublic = namePublic, settingNamePublic = setting))",
	)
	changed := leaderboardFlagsBody(t, "ProtocolLeaderboardModel", model, "fun nameSwitchChanged(")
	// the board shows or hides the name after a change
	leaderboardFlagsHas(t, "ProtocolLeaderboardModel.nameSwitchChanged", changed, "actionFailed = true", "refresh()")

	client := leaderboardFlagsKotlin(t, "ui/leaderboard/SdkProtocolTopClient.kt")
	leaderboardFlagsNone(t, "SdkProtocolTopClient", client,
		"namePublic",
		"NamePublic",
		"getNetworkLeaderboardRanking",
	)
	viewModel := leaderboardFlagsKotlin(t, "ui/leaderboard/ProtocolLeaderboardViewModel.kt")
	leaderboardFlagsNone(t, "ProtocolLeaderboardViewModel", viewModel, "fun setNamePublic(")
}

func TestLeaderboardProtocolCardDrawsThePointsSwitch(t *testing.T) {
	const where = "ProtocolLeaderboardTab"
	tab := leaderboardFlagsKotlin(t, "ui/leaderboard/ProtocolLeaderboardTab.kt")
	// the shared view model's switch, given to the card on every change
	leaderboardFlagsHas(t, where, tab,
		"pointsViewModel: PointsLeaderboardViewModel = hiltViewModel(),",
		"val pointsNamePublic = pointsViewModel.me?.isPublic",
		"val pointsSettingPublic = pointsViewModel.isSettingPublic",
		"LaunchedEffect(pointsNamePublic, pointsSettingPublic) {",
		"viewModel.showNameSwitch(pointsNamePublic, pointsSettingPublic)",
	)
	// both the card in the list and the card beside it set it there
	if n := strings.Count(tab, "onNamePublic = { setNamePublicThroughPoints(pointsViewModel, viewModel, it) },"); n != 2 {
		t.Errorf("%s sets the switch through the points view model in %d places, want 2", where, n)
	}
	set := leaderboardFlagsBody(t, where, tab, "private fun setNamePublicThroughPoints(")
	leaderboardFlagsHas(t, where+".setNamePublicThroughPoints", set,
		"points.setPointsPublic(public)",
		"protocol.nameSwitchChanged(failed = error != null)",
	)
	leaderboardFlagsNone(t, where, tab, "viewModel::setNamePublic")
}

func TestLeaderboardDataTabIsTheSdkControllers(t *testing.T) {
	const where = "LeaderboardViewModel"
	model := leaderboardFlagsKotlin(t, "ui/leaderboard/LeaderboardViewModel.kt")
	leaderboardFlagsHas(t, where, model,
		"device.openDataLeaderboardViewController()",
		"device.closeDataLeaderboardViewController(vc)",
		"vc.addDataLeaderboardListener",
		"vc.start()",
	)
	read := leaderboardFlagsBody(t, where, model, "private fun readList(")
	leaderboardFlagsHas(t, where+".readList", read,
		"val load = vc.load",
		"val isRefreshing = vc.isRefreshing",
		"val list = vc.earners",
	)
	show := leaderboardFlagsBody(t, where, model, "private fun showList(")
	leaderboardFlagsHas(t, where+".showList", show,
		"listLoad = reading.load",
		"isRefreshingList = reading.isRefreshing",
		"_leaderboardEntries.value = reading.earners",
	)
	retry := leaderboardFlagsBody(t, where, model, "fun retryList(")
	leaderboardFlagsHas(t, where+".retryList", retry, "listVc?.refresh()")
	// the re-read after the visibility switch is the controller's too
	toggle := leaderboardFlagsBody(t, where, model, "suspend fun toggleNetworkRankingVisibility(")
	leaderboardFlagsHas(t, where+".toggleNetworkRankingVisibility", toggle, "listVc?.refresh()")
	// its own read of the list, and the failure nothing read
	leaderboardFlagsNone(t, where, model, "getLeaderboard(", "GetLeaderboardArgs", "errorOccurred")

	screen := leaderboardFlagsKotlin(t, "ui/leaderboard/LeaderboardScreen.kt")
	leaderboardFlagsHas(t, "LeaderboardScreen", screen,
		"val listFailed = leaderboardViewModel.listLoad == Sdk.DataLeaderboardLoadFailed",
		"val listLoading = leaderboardViewModel.listLoad == Sdk.DataLeaderboardLoadLoading",
		"SectionLoadError(\n                                                onRetry = leaderboardViewModel::retryList,",
		"isRefreshing = leaderboardViewModel.isLoading || leaderboardViewModel.isRefreshingList,",
	)
}
