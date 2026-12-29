package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// A move that waits for its enclave has Unlock from the sdk's move, and the enclave alone knows when it can be pressed.
// The enclave is read once a minute, so its last reading can be from before it started again, and Unlock stood off for up
// to a minute after it came (DESIGN-UI ST13). The page has it read when the button comes, and only then.
// Read from the source, since no Gradle runs here; StorageMoveTest presses the same page.
// Run: GOWORK=off go test -count=1 test-storage-move-enclave_test.go

var storageMoveEnclaveComment = regexp.MustCompile(`(?m)(^|\s)//.*$`)

// A source of the storage's pages without its comments, each run of space as one.
func storageMoveEnclaveRead(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network/ui/account/storage", name))
	if err != nil {
		t.Fatal(err)
	}
	return strings.Join(strings.Fields(storageMoveEnclaveComment.ReplaceAllString(string(data), "")), " ")
}

func TestStorageMoveReadsItsEnclaveWhenUnlockComes(t *testing.T) {
	for _, one := range []struct{ file, what, want string }{
		{"StorageMoveScreen.kt", "whether the move offers Unlock", `val unlocks = offered.any { it.unlocks }`},
		{"StorageMoveScreen.kt", "one reading for each time that Unlock comes", `LaunchedEffect(unlocks) { if (unlocks) enclaveActions.refresh() }`},
		{"StorageMoveScreen.kt", "what Unlock waits for", `if (it.unlocks) it.copy(enabled = it.enabled && enclave?.canUnlock == true) else it`},
		{"StorageMoveScreen.kt", "the page's own enclave", `StorageMoveFrame(ui, host, actions, onBack, links, enclave.shownEnclave(), enclave)`},
		{"StorageEnclave.kt", "the reading on its way to the sdk", `override fun refresh() { enclave.controller?.refresh() }`},
	} {
		if !strings.Contains(storageMoveEnclaveRead(t, one.file), one.want) {
			t.Errorf("%s doesn't have %s: %s", one.file, one.what, one.want)
		}
	}
}
