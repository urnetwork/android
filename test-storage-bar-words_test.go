package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The storage bar over every tab (DESIGN-UI.md ST1, ST13) says what the sdk chose, by the names of its kinds and of its
// sentences. Neither has a list that the app is compiled against, so a name that this app doesn't know shows nothing:
// the offer of a plan's storage did, as its kind and its sentence came to the sdk alone. These hold the Kotlin, which
// can't run here, to every name in the sdk's source.
// The same holds for the pages under it: a button that isn't known is left out, and a storage in an enclave that waits for
// its person, or that one device alone can open, says nothing. And for Manage devices and a published name's sign-in,
// whose reasons the sdk names in the same way.
// Run: GOWORK=off go test -count=1 test-storage-bar-words_test.go
//
// URNETWORK_SDK_SOURCE names the sdk directory when it is not beside this repository; without one they are skipped.

const storageBarApp = "app/app/src/main/java/com/bringyour/network/ui/"

var storageBarComment = regexp.MustCompile(`(?m)(^|\s)//.*$`)

func storageBarRead(t *testing.T, path string) string {
	t.Helper()
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	return storageBarComment.ReplaceAllString(string(data), "")
}

func storageBarRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func storageBarKotlin(t *testing.T, rel string) string {
	t.Helper()
	return storageBarRead(t, filepath.Join(storageBarRoot(t), storageBarApp, rel))
}

func storageBarSdk(t *testing.T, name string) string {
	t.Helper()
	dir := os.Getenv("URNETWORK_SDK_SOURCE")
	if dir == "" {
		dir = filepath.Join(storageBarRoot(t), "..", "sdk")
	}
	if _, err := os.Stat(filepath.Join(dir, name)); os.IsNotExist(err) {
		t.Skipf("NOT TESTED: no sdk %s beside this repository (set URNETWORK_SDK_SOURCE)", name)
	}
	return storageBarRead(t, filepath.Join(dir, name))
}

// What stands between two texts of source, which has to have both.
func storageBarBetween(t *testing.T, source, begin, end string) string {
	t.Helper()
	_, after, found := strings.Cut(source, begin)
	body, _, ended := strings.Cut(after, end)
	if !found || !ended {
		t.Fatalf("the source no longer has %q before %q; update this test", begin, end)
	}
	return body
}

// The first group of each match, without the empty ones.
func storageBarNames(t *testing.T, source, pattern string) []string {
	t.Helper()
	names := []string{}
	for _, match := range regexp.MustCompile(pattern).FindAllStringSubmatch(source, -1) {
		if match[1] != "" {
			names = append(names, match[1])
		}
	}
	if len(names) == 0 {
		t.Fatalf("the sdk's source has no %s; update this test", pattern)
	}
	return names
}

// The kinds that a bar can have: the storage's own, without the one for no bar and the one that names where a bar comes
// from, and those that stand in for a sentence whose names aren't known.
func storageBarKinds(t *testing.T) []string {
	t.Helper()
	kinds := []string{}
	for _, kind := range storageBarNames(t, storageBarSdk(t, "sidecar_storage_bar.go"), `(?m)^\s*sidecarStorageBar\w+\s*=\s*"(\w+)"`) {
		if kind != "none" && kind != "provider" {
			kinds = append(kinds, kind)
		}
	}
	said := storageBarBetween(t, storageBarSdk(t, "sidecar_shell_rules.go"), "saidKindId() string {", "\n}")
	return append(kinds, storageBarNames(t, said, `return "(\w+)"`)...)
}

// Whether a when of Kotlin has a branch for name.
func storageBarHasBranch(when, name string) bool {
	return regexp.MustCompile(`(?m)^\s*(?:"\w+", )*"` + name + `"(?:, "\w+")* -> `).MatchString(when)
}

func TestStorageBarHasEachKindOfTheSdk(t *testing.T) {
	kinds := storageBarKinds(t)
	words := storageBarBetween(t, storageBarKotlin(t, "shell/ShellStatus.kt"), "fun shellBarWords(bar: ShellBar): String? {", "\n}")
	for _, kind := range kinds {
		if !storageBarHasBranch(words, kind) {
			t.Errorf("the sdk's bar can be %q, and shellBarWords has no sentence for it", kind)
		}
	}
}

// A button that isn't known is left out, and one whose screen isn't known does nothing.
func TestStorageBarHasEachButtonOfTheSdk(t *testing.T) {
	rules := storageBarSdk(t, "sidecar_shell_rules.go")
	acts := storageBarBetween(t, storageBarKotlin(t, "shell/ShellStatus.kt"), "fun shellBarAct(actionId: String): Int? = when (actionId) {", "\n}")
	for _, action := range storageBarNames(t, rules, `(?m)^\s*SidecarShellBarAction\w+\s*=\s*"(\w*)"`) {
		if !storageBarHasBranch(acts, action) {
			t.Errorf("the bar's button can be %q, and shellBarAct has no word for it", action)
		}
	}
	host := storageBarKotlin(t, "MainNavHost.kt")
	pages := storageBarBetween(t, host, "private fun shellPage(", "\n    }")
	for _, name := range storageBarNames(t, storageBarSdk(t, "sidecar_shell_view_controller.go"), `bar\.ScreenId = (\w+)`) {
		for _, screen := range storageBarNames(t, rules, `(?m)^\s*`+name+`\s*=\s*"(\w+)"`) {
			if !storageBarHasBranch(pages, screen) {
				t.Errorf("the bar's button opens %q, and shellPage has no page for it", screen)
			}
		}
	}
	// what a plan offers is in no list of moves: the page has to look for it, as it does from Storage
	bar := storageBarBetween(t, host, "ShellBarLine(shell.bar) { screenId ->", "\n                            }")
	if !strings.Contains(bar, `if (shell.bar?.kindId == "offer") navController.navigate(Route.StorageMove(com.bringyour.sdk.Sdk.SidecarStorageMovePlanPro))`) {
		t.Error("the button of an offer opens the move's page without what it is to look for")
	}
}

// The names that the sdk puts together itself: for a person on Pro, for who has no name, and where the storage comes from or
// goes to.
func storageBarComposed(source string) []string {
	names := []string{}
	for _, put := range []struct {
		call string
		ends []string
	}{
		{`\bword\("(\w+)"\)`, []string{"_pro"}},
		{`\bsay\("(\w+)", \w+, `, []string{"_unnamed", "_device", "_unnamed_device"}},
		{`\bsay\("(\w+)", \w+\)`, []string{"_urnetwork"}},
	} {
		for _, match := range regexp.MustCompile(put.call).FindAllStringSubmatch(source, -1) {
			for _, end := range put.ends {
				names = append(names, match[1]+end)
			}
		}
	}
	return names
}

// The sentences and the buttons that the sdk gives the storage's pages and the bar.
func TestStorageLinesHaveEachWordOfTheSdk(t *testing.T) {
	// what only a page in a browser gets
	browser := map[string]bool{"storage_home_offer_browser": true, "storage_move_blocked_reload": true, "storage_move_blocked_session": true,
		"storage_move_load": true, "storage_move_load_failed": true}
	lines := storageBarKotlin(t, "account/storage/StorageLines.kt")
	for _, file := range []string{"sidecar_storage_home.go", "sidecar_storage_move_words.go", "sidecar_storage_stays.go"} {
		source := storageBarSdk(t, file)
		for _, word := range append(storageBarNames(t, source, `"((?:account_compute|other_device|storage|takeout)_[a-z_]+)"`), storageBarComposed(source)...) {
			if !browser[word] && !strings.Contains(lines, `"`+word+`" to `) && !strings.Contains(lines, `"`+word+`" -> `) {
				t.Errorf("the sdk's %s says %s, which StorageLines.kt has no words for", file, word)
			}
		}
	}
}

// What the buttons of a move and of a plan's end do, and their words. Before, those that lead out of a restarted enclave,
// to a second device and to the full copies weren't drawn.
func TestStoragePagesHaveEachButtonOfTheSdk(t *testing.T) {
	lines := storageBarKotlin(t, "account/storage/StorageLines.kt")
	acts := storageBarBetween(t, lines, "private fun buttonAct(", "\n}")
	pressed := storageBarBetween(t, lines, "private val sdkActions = setOf(", "\n)")
	for _, name := range storageBarNames(t, storageBarSdk(t, "sidecar_storage_home.go"), `(?m)^\s*(SidecarStorageAction\w+)\s*=\s*"\w+"`) {
		known := regexp.MustCompile(`\bSdk\.` + name + `\b`)
		if !known.MatchString(acts) && !known.MatchString(pressed) {
			t.Errorf("a button of the storage's pages can be %s, and StorageLines.kt draws none", name)
		}
	}
	for _, word := range storageBarNames(t, storageBarSdk(t, "sidecar_storage_move_words.go"), `\.button\(\w+, "(\w+)"`) {
		if !strings.Contains(lines, `"`+word+`" to `) {
			t.Errorf("a button of the storage's pages says %s, which StorageLines.kt has no words for", word)
		}
	}
	links := storageBarBetween(t, storageBarKotlin(t, "MainNavHost.kt"), "private fun NavController.storageLinks(", "\n)\n\n")
	for _, name := range storageBarNames(t, storageBarBetween(t, lines, "internal class StorageMoveLinks(", "\n)"), `val (\w+): `) {
		if !strings.Contains(links, "\n    "+name+" = ") {
			t.Errorf("the page behind the storage's %q is opened by nothing", name)
		}
	}
}

// What is said of a storage in an enclave, and why it stayed closed.
func TestStorageEnclaveHasEachStateOfTheSdk(t *testing.T) {
	line := storageBarKotlin(t, "account/storage/StorageEnclave.kt")
	for _, name := range storageBarNames(t, storageBarSdk(t, "sidecar_storage_enclave_view_controller.go"), `(?m)^\s*(SidecarStorageEnclave\w+)\s*=\s*"\w+"`) {
		if !regexp.MustCompile(`\bSdk\.` + name + `\b[^\n]* -> (?:moveOut\n|(?:if \([^\n]*\) )?stringResource\(R\.string\.)`).MatchString(line) {
			t.Errorf("a storage in an enclave can be %s, and StorageEnclave.kt has no sentence for it", name)
		}
	}
	for _, place := range []string{"account/storage/StorageScreen.kt", "account/storage/StorageMoveScreen.kt", "bot/BotRunScreen.kt"} {
		if !strings.Contains(storageBarKotlin(t, place), "StorageEnclaveLine(") {
			t.Errorf("%s doesn't say that the storage's enclave waits", place)
		}
	}
}

// What is lost with this device alone.
func TestShellHasEachWarningOfTheSdk(t *testing.T) {
	words := storageBarBetween(t, storageBarKotlin(t, "shell/ShellStatus.kt"), "val (words, act) = when (warningId) {", "\n    }")
	// by its id, as the bar: what draws the shell has none of the sdk's names
	for _, warning := range storageBarNames(t, storageBarSdk(t, "sidecar_shell_rules.go"), `(?m)^\s*SidecarShellWarning\w+\s*=\s*"(\w*)"`) {
		if !storageBarHasBranch(words, warning) {
			t.Errorf("the shell can warn of %q, and ShellWarningLine has no sentence for it", warning)
		}
	}
}

// Each name of the sdk's file that matches names has a branch in a when of Kotlin, but fallback, whose words are its else.
func storageBarBranches(t *testing.T, when, file, names, fallback, says string) {
	t.Helper()
	for _, name := range storageBarNames(t, storageBarSdk(t, file), names) {
		if name != fallback && !regexp.MustCompile(`\bSdk\.`+name+`\b[^\n]* -> `).MatchString(when) {
			t.Errorf("the sdk can say %s, and %s", name, says)
		}
	}
}

// How this device's move to the network's storage stands (ST3). A device that keeps a storage of its own has a row that
// brings its files in, and no sentence that it can't (owner decision 1593).
func TestStoragePageHasEachStateOfTheSdk(t *testing.T) {
	const rules = "sidecar_storage_rules.go"
	page := storageBarKotlin(t, "account/storage/StorageScreen.kt")
	moving := storageBarBetween(t, page, "fun storageMovingLine(moving: StorageMoving): String = when (moving.stateId) {", "\n}")
	storageBarBranches(t, moving, rules, `(?m)^\s*(SidecarStorageMoving\w+)\s*=\s*"\w+"`, "SidecarStorageMovingNow", "storageMovingLine says only that the storage moves")
	for _, says := range []string{"storage_apart_keeps_own", "storage_apart_outside"} {
		if strings.Contains(page, says) {
			t.Errorf("Storage says %s, that this phone's own files can't come in, which its row does", says)
		}
	}
	apart := storageBarBetween(t, page, "val words = when (ui.apartId) {", "\n    }")
	for _, reason := range storageBarNames(t, storageBarSdk(t, rules), `(?m)^\s*(SidecarStorageApart\w+)\s*=\s*"\w+"`) {
		if reason != "SidecarStorageApartKeeps" && reason != "SidecarStorageApartOutside" && !strings.Contains(apart, "Sdk."+reason+" -> R.string.storage_apart_") {
			t.Errorf("the sdk can say %s, and Storage doesn't say why this phone is apart", reason)
		}
	}
}

// Why a choice about a change that isn't in the storage did nothing (ST20). A full device's reason was told as "That didn't
// work", which the person can only try again.
func TestUnsentChangesHaveEachErrorOfTheSdk(t *testing.T) {
	page := storageBarKotlin(t, "account/storage/UnsentScreen.kt")
	errors := storageBarBetween(t, page, "fun unsentError(id: String): Int = when (id) {", "\n}")
	storageBarBranches(t, errors, "sidecar_storage_conflicts.go", `(?m)^\s*(SidecarStorageConflictError\w+)\s*=\s*"\w+"`, "SidecarStorageConflictErrorFailed", "unsentError tells it as a failure")
	if !strings.Contains(errors, "Sdk.SidecarStorageConflictErrorNoRoom -> R.string.unsaved_queue_full") {
		t.Error("a device with no room for more changes doesn't say so")
	}
}

// How a device's full copy stands (ST17), and that the holder may only be locked, which is why no copy can take its place.
func TestFullCopiesHaveEachStateOfTheSdk(t *testing.T) {
	const file = "sidecar_storage_copies_view_controller.go"
	page := storageBarKotlin(t, "account/storage/StorageCopiesScreen.kt")
	states := storageBarBetween(t, page, "private fun copyState(row: StorageCopyRow): String? = when (row.stateId) {", "\n}")
	for _, name := range storageBarNames(t, storageBarSdk(t, file), `(?m)^\s*(SidecarStorageCopy\w+)\s*=\s*"\w+"`) {
		if strings.HasPrefix(name, "SidecarStorageCopyAction") || strings.HasPrefix(name, "SidecarStorageCopyGroup") {
			continue
		}
		if !regexp.MustCompile(`\bSdk\.` + name + `\b[^\n]* -> `).MatchString(states) {
			t.Errorf("a copy can be %s, and copyState has no words for it", name)
		}
	}
	if strings.Contains(storageBarSdk(t, file), `json:"holder_locked"`) && !strings.Contains(page, "if (ui.holderLocked) stringResource(R.string.storage_copy_holder_locked") {
		t.Error("the holder of the storage may only be locked, and Full copies doesn't say so")
	}
}

// Before, a removal that this device couldn't sign for the Team ended with nothing said.
func TestManageDevicesHasEachErrorOfTheSdk(t *testing.T) {
	store := storageBarKotlin(t, "account/ManageDevicesStore.kt")
	page := storageBarKotlin(t, "account/ManageDevicesScreen.kt")
	// a list in pages is never refused as too long
	names := storageBarNames(t, storageBarSdk(t, "manage_devices_view_controller.go"), `(?m)^\s*(ManageDevicesError\w+)\s*=\s*"\w+"`)
	for _, name := range names {
		if name == "ManageDevicesErrorListTooLong" {
			continue
		}
		getter := regexp.MustCompile(`val (\w+): Boolean get\(\) = errorId == Sdk\.` + name + `\b`).FindStringSubmatch(store)
		if getter == nil {
			t.Errorf("Manage devices can fail with %s, which ManageDevicesUi doesn't know", name)
		} else if !strings.Contains(page, "ui."+getter[1]) {
			t.Errorf("Manage devices can fail with %s, and its page says nothing", name)
		}
	}
}

// Why a published name's paths and invites aren't this person's to change (BR5).
func TestBridgeSignInHasEachReasonOfTheSdk(t *testing.T) {
	page := storageBarKotlin(t, "account/bridge/BridgeSignInScreen.kt")
	reasons := storageBarBetween(t, page, "fun bridgeRulesReason(id: String): Int = when (id) {", "\n}")
	storageBarBranches(t, reasons, "sidecar_bridge_sign_in_view_controller.go", `(?m)^\s*(SidecarBridgeRules\w+)\s*=\s*"\w+"`, "SidecarBridgeRulesDevice",
		"bridgeRulesReason says that only a configuration writer changes them")
	if !strings.Contains(page, "bridgeRulesReason(ui?.rulesReasonId.orEmpty())") {
		t.Error("the page doesn't ask why the paths and invites can't be changed")
	}
}
