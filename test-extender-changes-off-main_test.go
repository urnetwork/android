package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The changes of the space's extenders run off the main thread. The sdk's
// setSettings, setPrivateExtender, importShare and resetExtenders each stop
// the space's extender network and wait for all of it to end, so on the main
// thread one of them holds the input past its deadline. The form's source
// makes the calls, the form runs them through ExtenderChanges, and that runs
// its work on the IO dispatcher. ExtenderChangesTest holds each call and has
// the main thread go on.
//
// These read the Kotlin, which can't run here, without its comments.
//
// Run: GOWORK=off go test -count=1 test-extender-changes-off-main_test.go

const extenderChangesSources = "app/app/src/main/java/com/bringyour/network/ui/account"

var extenderChangesComments = regexp.MustCompile(`(?s)/\*.*?\*/|(?m)^\s*//[^\n]*$`)

// The code of one of the section's files, empty when there is none.
func extenderChangesKotlin(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), extenderChangesSources, name))
	if err != nil {
		return ""
	}
	return extenderChangesComments.ReplaceAllString(string(data), "")
}

// Splits the code at the block that opens with `start`: the block, and the
// code without it.
func extenderChangesBlock(code string, start string) (block string, rest string) {
	at := strings.Index(code, start)
	if at < 0 {
		return "", code
	}
	depth := 0
	for i := at + strings.Index(code[at:], "{"); i < len(code); i++ {
		switch code[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return code[at : i+1], code[:at] + code[i+1:]
			}
		}
	}
	return code[at:], code[:at]
}

func TestExtenderChangesCallTheSdkFromTheFormsSource(t *testing.T) {
	source, rest := extenderChangesBlock(extenderChangesKotlin(t, "ExtendersViewModel.kt"), "object : ExtenderFormSource {")
	// on the controller or the space; the view model's own functions of these
	// names are called on the form
	call := regexp.MustCompile(`\b(vc|it|space|controller)\??\.(setSettings|setPrivateExtender|importShare|resetExtenders)\(`)
	made := map[string]bool{}
	for _, match := range call.FindAllStringSubmatch(source, -1) {
		made[match[2]] = true
	}
	for _, name := range []string{"setSettings", "setPrivateExtender", "importShare", "resetExtenders"} {
		if !made[name] {
			t.Errorf("the form's source does not make the sdk's %s", name)
		}
	}
	for _, match := range call.FindAllString(rest, -1) {
		t.Errorf("ExtendersViewModel calls the sdk's %s...) outside the form's source, on the main thread", match)
	}
}

func TestExtenderChangesRunOffTheMainThread(t *testing.T) {
	form := extenderChangesKotlin(t, "ExtenderFormModel.kt")
	call := regexp.MustCompile(`source\.(saveSettings|savePrivateExtender|importShare|resetExtenders)\(`)
	held := regexp.MustCompile(`changes\.run\(ExtenderChange\.[A-Z_]+, \{ source\.(saveSettings|savePrivateExtender|importShare|resetExtenders)\([^{}]*\) \}\) \{`)
	if calls, runs := len(call.FindAllString(form, -1)), len(held.FindAllString(form, -1)); calls != 4 || runs != calls {
		t.Errorf("the form makes %d changes, %d of them through ExtenderChanges, want all 4", calls, runs)
	}
	changes := extenderChangesKotlin(t, "ExtenderChanges.kt")
	for _, want := range []string{
		"constructor() : this(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), Dispatchers.IO)",
		"withContext(dispatcher) { work() }",
	} {
		if !strings.Contains(changes, want) {
			t.Errorf("ExtenderChanges does not run its work off the main thread (%s)", want)
		}
	}
	if calls := strings.Count(changes, "work()"); calls != 1 {
		t.Errorf("ExtenderChanges calls its work in %d places, want 1", calls)
	}
}
