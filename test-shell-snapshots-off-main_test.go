package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// A change of the sdk's shell is read on the sdk's thread. The snapshot holds
// lists, and an sdk list is walked with a call for each item, so the main
// thread gets the values instead (factury crash/android A12). The test of the
// main thread's reads allows the shell's, which a sign-in's change needs at once.
//
// It reads the Kotlin, which can't run here, without its comments.
//
// Run: GOWORK=off go test -count=1 test-shell-snapshots-off-main_test.go

const shellSnapshotSources = "app/app/src/main/java/com/bringyour/network/sidecar"

var shellSnapshotComments = regexp.MustCompile(`(?s)/\*.*?\*/|(?m)^\s*//[^\n]*$`)

// The code of one of the shell's files.
func shellSnapshotKotlin(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), shellSnapshotSources, name))
	if err != nil {
		t.Fatal(err)
	}
	return shellSnapshotComments.ReplaceAllString(string(data), "")
}

// The block that opens at `start`, which the file has once.
func shellSnapshotBlock(t *testing.T, code string, start string) string {
	t.Helper()
	if count := strings.Count(code, start); count != 1 {
		t.Fatalf("%q is there %d times, want once", start, count)
	}
	at := strings.Index(code, start)
	depth := 0
	for i := at + strings.Index(code[at:], "{"); i < len(code); i++ {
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
	t.Fatalf("%q has no end", start)
	return ""
}

func TestShellSnapshotsAreReadOnTheSdksThread(t *testing.T) {
	// what the sdk calls tells the gate on the sdk's thread
	listener := shellSnapshotBlock(t, shellSnapshotKotlin(t, "SdkSidecarShell.kt"), "controller.addListener {")
	if !strings.Contains(listener, "changed()") || strings.Contains(listener, "post") {
		t.Errorf("the sdk's thread doesn't tell of a change itself: %s", listener)
	}
	gate := shellSnapshotKotlin(t, "SidecarAppGate.kt")
	// and the gate reads it there, before it posts what it read
	told := shellSnapshotBlock(t, gate, "opened = openShell {")
	posted := shellSnapshotBlock(t, told, "post {")
	if read := strings.Index(told, "own.read()"); read < 0 || strings.Index(told, posted) < read {
		t.Errorf("the gate posts a change before it read it: %s", told)
	}
	// neither what it posts to the main thread nor what runs there reads one
	for _, block := range []string{posted, shellSnapshotBlock(t, gate, "private fun show(")} {
		if strings.Contains(block, "read()") {
			t.Errorf("the main thread reads the shell's snapshot at a change: %s", block)
		}
	}
	// the other read follows the Api in use, with what may run
	if count := strings.Count(gate, ".read()"); count != 2 {
		t.Errorf("the gate reads the shell's snapshot in %d places, want 2", count)
	}
}
