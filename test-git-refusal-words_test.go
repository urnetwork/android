package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// Every refusal of Git and sign-ins, and everybody who can set a run's deadline, has words
// of its own: one without them read "Something went wrong", or the time stood there alone.
// The ids are the sdk's, beside this repository or in URNETWORK_SDK_SOURCE. No Gradle runs here (owner rule: no
// app suites).
// Run: GOWORK=off go test -count=1 test-git-refusal-words_test.go

func gitRefusalRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func gitRefusalRead(t *testing.T, path string) string {
	t.Helper()
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The sdk's ids with this name, without those that need no words here.
func gitRefusalIds(t *testing.T, file, name string, silent ...string) []string {
	t.Helper()
	dir := os.Getenv("URNETWORK_SDK_SOURCE")
	if dir == "" {
		dir = filepath.Join(gitRefusalRoot(t), "..", "sdk")
	}
	path := filepath.Join(dir, file)
	if _, err := os.Stat(path); os.IsNotExist(err) {
		t.Skipf("NOT TESTED: no sdk %s beside this repository (set URNETWORK_SDK_SOURCE)", file)
	}
	ids := []string{}
	for _, found := range regexp.MustCompile(`(?m)^\t(`+name+`\w+) += "`).FindAllStringSubmatch(gitRefusalRead(t, path), -1) {
		if !strings.Contains(" "+strings.Join(silent, " ")+" ", " "+strings.TrimPrefix(found[1], name)+" ") {
			ids = append(ids, found[1])
		}
	}
	return ids
}

// Each id has a row, whose words no other id has.
func gitRefusalRows(t *testing.T, source, row string, ids []string) {
	t.Helper()
	said := map[string]string{}
	for _, id := range ids {
		found := regexp.MustCompile(strings.ReplaceAll(row, "ID", id)).FindStringSubmatch(source)
		if found == nil {
			t.Errorf("%s has no words", id)
		} else if other := said[found[1]]; other != "" {
			t.Errorf("%s says %s, as %s does", id, found[1], other)
		} else {
			said[found[1]] = id
		}
	}
}

func TestGitRefusalsHaveWords(t *testing.T) {
	// HostChanged names its host, Failed is the failure itself, and only ur.io is told OwnNever
	ids := gitRefusalIds(t, "sidecar_git_snapshot.go", "SidecarGitRefused", "None", "HostChanged", "Failed", "OwnNever")
	if len(ids) < 26 {
		t.Fatalf("the sdk's refusals weren't found: %v", ids)
	}
	source := gitRefusalRead(t, filepath.Join(gitRefusalRoot(t), "app/app/src/main/java/com/bringyour/network/ui/bot/git/GitWords.kt"))
	if !strings.Contains(source, `R.string.git_refused_host_changed`) {
		t.Error("a host whose key changed isn't named")
	}
	gitRefusalRows(t, source, `Sdk\.ID -> R\.string\.(\w+)`, ids)
}

func TestDeadlineSourcesHaveWords(t *testing.T) {
	ids := gitRefusalIds(t, "sidecar_run_deadline_view_controller.go", "SidecarRunDue", "None")
	if len(ids) < 6 {
		t.Fatalf("the sdk's sources of a deadline weren't found: %v", ids)
	}
	source := gitRefusalRead(t, filepath.Join(gitRefusalRoot(t), "app/app/src/main/java/com/bringyour/network/ui/bot/run/BotRunCards.kt"))
	gitRefusalRows(t, source, `Sdk\.ID -> R\.string\.(\w+)`, ids)
}
