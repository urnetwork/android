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
		{"StorageMoveScreen.kt", "whether the move offers Unlock", `val unlocks = offered.any { it.unlocksEnclave }`},
		{"StorageMoveScreen.kt", "one reading for each time that Unlock comes", `LaunchedEffect(unlocks) { if (unlocks) enclaveActions.refresh() }`},
		{"StorageMoveScreen.kt", "what Unlock waits for", `it.unlocksEnclave -> it.copy(enabled = it.enabled && enclave?.unlocks == true)`},
		{"StorageMoveScreen.kt", "the page's own enclave", `enclave = viewModel.enclave.shown(), enclaveActions = rememberEnclaveActions(viewModel.enclave),`},
		{"StorageEnclave.kt", "the reading on its way to the sdk", `override fun refresh() { page.controller?.refresh() }`},
	} {
		if !strings.Contains(storageMoveEnclaveRead(t, one.file), one.want) {
			t.Errorf("%s doesn't have %s: %s", one.file, one.what, one.want)
		}
	}
}

// Move storage stands where the storage has to leave a computer: on the line of an enclave that soon can't hold it, over
// Storage and over a session, and in the Delete sheet of a cloud machine that holds it. No move stands there yet, so the
// move's page has to look for a device that can take it (DESIGN-UI ST13, ST15, D-UI-11). Opened for nothing, it said
// "Nothing to move". A move that runs already is shown all the same.
func TestMoveStorageOffersTheDevicesThatCanTakeIt(t *testing.T) {
	for _, one := range []struct{ file, what, want string }{
		{"StorageScreen.kt", "the enclave's line over Storage", `StorageEnclaveLine(enclave, enclaveActions, onMove = links.moveToDevice, onMachine = links.cloudMachine)`},
		{"../../MainNavHost.kt", "Storage's way to another device", `moveToDevice = { navController.navigate(Route.StorageMove(MOVE_TO_DEVICE)) },`},
		{"../../MainNavHost.kt", "the Delete sheet of a cloud machine", `navController.navigate(Route.CloudSetup(CloudEntry.of(kindId).name, key)) }, moveStorage = { navController.navigate(Route.StorageMove(MOVE_TO_DEVICE)) },`},
		{"../../bot/run/BotRunNavigation.kt", "the enclave's line over a session", `moveStorage = { navigate(Route.StorageMove(MOVE_TO_DEVICE)) },`},
		{"StorageMoveScreen.kt", "the search for a device", `MOVE_TO_DEVICE -> controller?.lookForDevice()`},
	} {
		if !strings.Contains(storageMoveEnclaveRead(t, one.file), one.want) {
			t.Errorf("%s doesn't have %s: %s", one.file, one.what, one.want)
		}
	}
}

// The end of a cloud machine's setup offers Move storage where the machine is to hold the storage. The machine is only named
// by then, and no move is recorded on this device, so the page said "Nothing to move" and nothing ever moved. The search for
// a device has the new machine among its places, and the yes to it moves the storage (the sdk's LookForDevice, DESIGN-UI CL8).
func TestTheSetupOfAMachineMovesTheStorageToIt(t *testing.T) {
	const file, want = "../../MainNavHost.kt", `machines = { key -> navController.navigate(Route.CloudMachines(key)) }, moveStorage = { navController.navigate(Route.StorageMove(MOVE_TO_DEVICE)) },`
	if !strings.Contains(storageMoveEnclaveRead(t, file), want) {
		t.Errorf("%s opens the move's page without the search for a device: %s", file, want)
	}
}
