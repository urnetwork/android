package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"runtime"
	"slices"
	"strings"
	"testing"
)

// A log leaves the app as the sdk's masked zip (Sdk.exportUploadLogs), which has
// one writer, writeLogExport: Settings > Export Logs, and the feedback screen's
// Share logs and Save logs. No source takes a log file from the log folder itself.
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-log-export_test.go
func TestEveryLogLeavesTheAppAsTheMaskedZip(t *testing.T) {
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	root := filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network")
	nameCodes := map[string]string{}
	err := filepath.WalkDir(root, func(path string, entry fs.DirEntry, err error) error {
		if err != nil || filepath.Ext(path) != ".kt" {
			return err
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		name, err := filepath.Rel(root, path)
		nameCodes[filepath.ToSlash(name)] = string(data)
		return err
	})
	if err != nil {
		t.Fatal(err)
	}
	namesWith := func(text string) []string {
		names := []string{}
		for name, code := range nameCodes {
			if strings.Contains(code, text) {
				names = append(names, name)
			}
		}
		slices.Sort(names)
		return names
	}
	if names := namesWith(".log.INFO"); len(names) != 0 {
		t.Errorf("a log file is taken from the log folder in %q", names)
	}
	if names := namesWith("Sdk.exportUploadLogs("); !slices.Equal(names, []string{"ui/settings/LogExport.kt"}) {
		t.Errorf("the zip is written in %q", names)
	}
	if !strings.Contains(nameCodes["ui/components/LogFileButtons.kt"], "writeLogExport(context.cacheDir, ") {
		t.Error("LogFileButtons.kt: the buttons do not give the masked zip")
	}
	// the picker makes the file: it opens with the zip in hand, and a file that
	// cannot be written is a failure that is said
	for _, text := range []string{"saveLauncher.launch(zip.name)", "openOutputStream(uri) ?: throw "} {
		if !strings.Contains(nameCodes["ui/components/LogFileButtons.kt"], text) {
			t.Errorf("LogFileButtons.kt: no %q", text)
		}
	}
	if !strings.Contains(nameCodes["ui/feedback/FeedbackScreen.kt"], "LogFileButtons()") {
		t.Error("FeedbackScreen.kt: the log buttons are not LogFileButtons")
	}
}
