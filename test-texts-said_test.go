package main

import (
	"encoding/xml"
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"slices"
	"strings"
	"testing"
)

// Each text of the app's catalog is said somewhere in what ships. One that nothing names is a screen that lost its words,
// or a tag of the store that should have gone with the last place that said it: say it where the design wants it, or move
// android from `platforms` to `deprecated` in localizations/keys/<name>.yaml (DESIGN-UI ST13).
// The other way round, a name with no text, is a compile error here.
// Run: GOWORK=off go test -count=1 test-texts-said_test.go

// What Kotlin has besides code, strings first: "*/*" is no comment, and a string's template can name a text.
var textsSaidLexer = regexp.MustCompile(`"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])+'|/\*[\s\S]*?\*/|//[^\n]*`)

var textsSaidMarkupComment = regexp.MustCompile(`(?s)<!--.*?-->`)

var textsSaidNames = regexp.MustCompile(`\bR\.(?:string|plurals|array)\.(\w+)|@(?:string|plurals|array)/(\w+)`)

// A name put together while the app runs could be any text, and nothing here could tell which.
var textsSaidComposed = regexp.MustCompile(`\bgetIdentifier\s*\(|\bR\.(?:string|plurals|array)::class`)

// The code or the markup of a source without its comments.
func textsSaidStripped(name string, source string) string {
	if strings.HasSuffix(name, ".xml") {
		return textsSaidMarkupComment.ReplaceAllString(source, " ")
	}
	return textsSaidLexer.ReplaceAllStringFunc(source, func(found string) string {
		if strings.HasPrefix(found, "/") {
			return " "
		}
		return found
	})
}

// The names of the texts that a source says.
func textsSaidIn(name string, source string) []string {
	names := []string{}
	for _, found := range textsSaidNames.FindAllStringSubmatch(textsSaidStripped(name, source), -1) {
		names = append(names, found[1]+found[2])
	}
	return names
}

// The store's own test holds the tags of the sentences that the owner approved for the free trial's question on the phones,
// and no phone shows it yet. They wait for the sdk's TrialQuestionViewController here: nothing does once the app opens it.
func textsSaidWaiting(t *testing.T, root string) []string {
	t.Helper()
	store := filepath.Join(root, "..", "localizations")
	data, err := os.ReadFile(filepath.Join(store, "gen", "one-free-trial-strings.test.mjs"))
	if err != nil {
		t.Skipf("NOT TESTED: no store beside this repository: %v", err)
	}
	_, list, _ := strings.Cut(string(data), "const approved = {\n")
	list, _, _ = strings.Cut(list, "\n};")
	waiting := []string{}
	for _, found := range regexp.MustCompile(`(?m)^\t(\w+):`).FindAllStringSubmatch(list, -1) {
		waiting = append(waiting, found[1])
	}
	if len(waiting) == 0 {
		t.Fatal("the store's test of the free trial's sentences isn't read as it is written")
	}
	return waiting
}

func TestEveryTextIsSaid(t *testing.T) {
	_, self, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	root := filepath.Dir(self)
	sources := filepath.Join(root, "app/app/src")
	waiting := textsSaidWaiting(t, root)

	data, err := os.ReadFile(filepath.Join(sources, "main/res/values/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	var catalog struct {
		Texts []struct {
			XMLName xml.Name
			Name    string `xml:"name,attr"`
		} `xml:",any"`
	}
	if err := xml.Unmarshal(data, &catalog); err != nil {
		t.Fatal(err)
	}
	if len(catalog.Texts) < 1000 {
		t.Fatalf("the catalog has %d texts: it isn't read as it is written", len(catalog.Texts))
	}

	said, tested := map[string]bool{}, map[string]bool{}
	err = filepath.WalkDir(sources, func(path string, entry fs.DirEntry, err error) error {
		if err != nil || entry.IsDir() {
			return err
		}
		if !slices.Contains([]string{".kt", ".java", ".xml"}, filepath.Ext(path)) || entry.Name() == "strings.xml" {
			return nil
		}
		source, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		relative, err := filepath.Rel(sources, path)
		if err != nil {
			return err
		}
		// a text that only a test names is on no screen
		set, _, _ := strings.Cut(filepath.ToSlash(relative), "/")
		into := said
		if strings.HasPrefix(set, "test") || strings.HasPrefix(set, "androidTest") || set == "acceptanceShared" {
			into = tested
		} else if found := textsSaidComposed.FindString(textsSaidStripped(path, string(source))); found != "" {
			t.Errorf("%s looks a resource up by a name it makes (%s): name each text, as R.string has it", relative, found)
		}
		for _, name := range textsSaidIn(path, string(source)) {
			into[name] = true
		}
		if strings.Contains(string(source), "TrialQuestionViewController") {
			waiting = nil
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}

	for _, text := range catalog.Texts {
		if said[text.Name] {
			continue
		}
		if slices.Contains(waiting, text.Name) {
			t.Logf("%s waits for the free trial's question", text.Name)
			continue
		}
		by := "nothing"
		if tested[text.Name] {
			by = "only a test"
		}
		t.Errorf("%s says %s", by, text.Name)
	}
}

func TestTextsSaidScannerRules(t *testing.T) {
	for _, one := range []struct{ what, name, source, want string }{
		{"calls and maps", "A.kt", "stringResource(R.string.a, x)\nmapOf(Sdk.B to R.plurals.b)\nR.array.c", "a b c"},
		{"a whole package", "A.kt", "com.bringyour.network.R.string.a", "a"},
		{"another R", "A.kt", "OtherR.string.a; R.drawable.b", ""},
		{"comments", "A.kt", "// R.string.a\n/* R.string.b\n * R.string.c */ R.string.d", "d"},
		{"no comment in a string", "A.kt", `pick("*/*", "https://x"); R.string.a; pick("/*"); R.string.b`, "a b"},
		{"a string's template", "A.kt", `"${stringResource(R.string.a)} · x" + """${text(R.string.b)}"""`, "a b"},
		{"a quote as a character", "A.kt", `'"'; R.string.a // "`, "a"},
		{"markup", "a.xml", `<!-- @string/a --><x android:label="@string/b" y="@plurals/c"/>`, "b c"},
	} {
		if got := strings.Join(textsSaidIn(one.name, one.source), " "); got != one.want {
			t.Errorf("%s: %q, want %q", one.what, got, one.want)
		}
	}
}

// The texts that nothing said until 2026-12-29, where the design has them (DESIGN-UI ST13).
func TestTextsSaidInTheirPlace(t *testing.T) {
	_, self, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the source")
	}
	sources := filepath.Join(filepath.Dir(self), "app/app/src/main/java/com/bringyour/network/ui")
	for _, place := range []struct{ what, file, code string }{
		{
			"an export that doesn't say when it was made has no day",
			"account/setup/RestoreScreen.kt",
			`if (0 < export.timeMillis) line("made") { stringResource(R.string.storage_restore_made, storageDay(export.timeMillis)) } line("erased") { stringResource(if (0 < export.timeMillis) R.string.storage_restore_erased else R.string.storage_import_erased) }`,
		},
		{
			"a phone that can't build Go apps says so",
			"bot/goapps/GoAppWords.kt",
			`read.errorId == Sdk.SidecarViewNotBuilt -> stringResource(R.string.go_app_not_here)`,
		},
		{
			"and what a tap came to",
			"bot/goapps/GoAppWords.kt",
			`Sdk.SidecarViewNotBuilt -> stringResource(R.string.go_app_not_here) else -> kitFacts(`,
		},
		{
			"and a new one",
			"bot/goapps/GoAppNew.kt",
			`Sdk.SidecarViewNotBuilt -> stringResource(R.string.go_app_not_here)`,
		},
		{
			"and the log",
			"bot/goapps/GoAppLogScreen.kt",
			`if (log?.read?.errorId == Sdk.SidecarViewNotBuilt) stringResource(R.string.go_app_not_here)`,
		},
		{
			"who claimed the name",
			"account/name/NamePage.kt",
			`if (ui.handle.isEmpty()) stringResource(R.string.name_claimed_with_x) else stringResource(R.string.name_claimed_with_x_handle, pageName(ui.handle))`,
		},
		{
			"what was used since a day",
			"bot/balance/BalanceScreen.kt",
			`if (bar.sinceDay.isNotEmpty()) { val locale = planLocale() KitRow( stringResource(R.string.compute_used_since, balanceDay(bar.sinceDay, locale)),`,
		},
		{
			"and that day is the sdk's",
			"bot/balance/ComputeBarHost.kt",
			`sinceDay = snapshot.periodStartDay,`,
		},
		{
			"a text that no code holds",
			"account/ShareExtendersScreen.kt",
			`if (isTooLarge) { Text(stringResource(id = R.string.share_extenders_too_large))`,
		},
	} {
		source, err := os.ReadFile(filepath.Join(sources, place.file))
		if err != nil {
			t.Error(err)
			continue
		}
		if code := strings.Join(strings.Fields(textsSaidStripped(place.file, string(source))), " "); !strings.Contains(code, place.code) {
			t.Errorf("%s: %s has no %s", place.what, place.file, place.code)
		}
	}
}
