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
// main thread's reads doesn't see one behind SidecarShell, an interface.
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
	// what the sdk calls hands on what it read
	listener := shellSnapshotBlock(t, shellSnapshotKotlin(t, "SdkSidecarShell.kt"), "controller.addListener {")
	if !strings.Contains(listener, "changed(read())") {
		t.Errorf("the sdk's thread hands on no snapshot: %s", listener)
	}
	gate := shellSnapshotKotlin(t, "SidecarAppGate.kt")
	// neither what it posts to the main thread nor what runs there reads one
	for _, start := range []string{"opened = openShell {", "private fun publish("} {
		if block := shellSnapshotBlock(t, gate, start); strings.Contains(block, "read()") {
			t.Errorf("the main thread reads the shell's snapshot at a change: %s", block)
		}
	}
	// the one read left follows the Api in use, with what may run
	if count := strings.Count(gate, ".read()"); count != 1 {
		t.Errorf("the gate reads the shell's snapshot in %d places, want 1", count)
	}
}
