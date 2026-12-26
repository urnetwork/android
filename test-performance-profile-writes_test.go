package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// Each advanced connection setting is saved and applied on its own. The app
// hands the drawer's options to the sdk, which builds the performance profile
// with the advanced settings and saves it in one step
// (LocalState.SaveConnectOptionsPerformanceProfile), and has the live device
// apply the profile as saved, always both: which part of a profile is a change
// is the sdk's to say. A comparison of the app's own in front of the two has to
// know every setting.
//
// These read the Kotlin, which can't run here.
// Run: GOWORK=off go test -count=1 test-performance-profile-writes_test.go

const profileWritesSourceRoot = "app/app/src/main/java/com/bringyour/network"

func profileWritesRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Join(filepath.Dir(source), profileWritesSourceRoot)
}

func profileWritesRead(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(profileWritesRoot(t), name))
	if err != nil {
		t.Fatal(err)
	}
	// no line comment satisfies a check
	return regexp.MustCompile(`(?m)//.*$`).ReplaceAllString(string(data), "")
}

// The block that opens after start, through the "}" that closes it.
func profileWritesBlock(t *testing.T, source string, start string) string {
	t.Helper()
	at := strings.Index(source, start)
	if at < 0 {
		t.Fatalf("no %q", start)
	}
	depth := 0
	for i := at; i < len(source); i++ {
		switch source[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return source[at : i+1]
			}
		}
	}
	t.Fatalf("the block after %q does not close", start)
	return ""
}

// What saves and applies the options: the device manager's one writer.
func profileWritesWriter(t *testing.T) string {
	t.Helper()
	manager := profileWritesRead(t, "DeviceManager.kt")
	writer := profileWritesBlock(t, manager, "fun saveConnectOptions(") +
		profileWritesBlock(t, manager[strings.Index(manager, "private fun saveConnectOptionsLocked("):], "private fun saveConnectOptionsLocked(")
	return regexp.MustCompile(`\s+`).ReplaceAllString(writer, " ")
}

// A change of the setting alone reaches the saved profile and the device: the
// sdk builds and saves it, the device applies it, and nothing of the app's
// decides about either.
func requireProfileSettingWritten(t *testing.T, setting string) {
	t.Helper()
	writer := profileWritesWriter(t)
	for _, step := range []string{
		"localState.saveConnectOptionsPerformanceProfile(windowType, fixedIp, allowDirect)",
		"if (device != null) { runCatching { device.loadPerformanceProfile() }",
	} {
		if !strings.Contains(writer, step) {
			t.Errorf("%s: the writer lost %q", setting, step)
		}
	}
	if decides := regexp.MustCompile(`\bwhen\b|takeIf|takeUnless|if \((?:[^d]|d[^e])`).FindString(writer); decides != "" {
		t.Errorf("%s: the writer decides for itself (%s)", setting, decides)
	}
	if _, err := os.Stat(filepath.Join(profileWritesRoot(t), "PerformanceProfileSettings.kt")); !os.IsNotExist(err) {
		t.Errorf("%s: the app compares profiles itself: %v", setting, err)
	}
}

func TestResidentialExitsOnlyIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "Residential exits only")
}

func TestUniqueIpIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "Unique IP")
}

func TestCarrierIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "the carrier")
}

func TestFixedIpBackupIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "Fixed IP's backup")
}

func TestMostProvidersInAutoIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "the most providers in Auto")
}

func TestFixedIpInAutoIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "Fixed IP in Auto")
}

// The device shares the app's local state and saves what is set on it. It is
// given no profile the app built, which could be older than what is saved, and
// what it applies is not saved again, but for a device with no store to load
// from.
func TestTheDeviceAppliesTheSavedProfile(t *testing.T) {
	manager := profileWritesRead(t, "DeviceManager.kt")
	if sets := regexp.MustCompile(`\w*[dD]evice\w*\??\.performanceProfile = `).FindAllString(manager, -1); len(sets) != 1 {
		t.Errorf("DeviceManager sets a profile on a device %d times, want once, for a device without a store: %q", len(sets), sets)
	}
	if !strings.Contains(profileWritesWriter(t), "device.loadPerformanceProfile() }.onFailure {") {
		t.Error("the built profile is not only the answer to a failed load")
	}
	for _, gone := range []string{"localState.performanceProfile = ", "localState?.performanceProfile = ", "addPerformanceProfileChangeListener", "buildPerformanceProfile("} {
		if strings.Contains(manager, gone) {
			t.Errorf("DeviceManager still has %q", gone)
		}
	}
	model := profileWritesRead(t, "ui/connect/ConnectViewModel.kt")
	if !strings.Contains(model, "deviceManager.saveConnectOptions(selectedWindowType.sdkWindowType, fixedIpSize, allowDirect)") {
		t.Error("the drawer's options are not written with DeviceManager.saveConnectOptions")
	}
}

// A new device starts with the saved options and the advanced settings as they
// are saved now, their own record, which may be newer than the profile as last
// built. Both are read under the lock the writer holds, after the device's own
// load, so a change made while the device is created stands.
func TestANewDeviceStartsWithTheAdvancedSettingsAsSaved(t *testing.T) {
	manager := profileWritesRead(t, "DeviceManager.kt")
	written := regexp.MustCompile(`localState\.performanceProfile\?\.let \{ saved ->\s*` +
		`saveConnectOptionsLocked\(\s*` +
		`localState,\s*` +
		`newDevice,\s*` +
		`saved\.windowType,\s*` +
		`Sdk\.isFixedIpPerformanceProfile\(saved\),\s*` +
		`saved\.allowDirect,\s*` +
		`\)\s*\}`).FindStringIndex(manager)
	if written == nil {
		t.Fatal("a new device's profile is not written with the advanced settings")
	}
	locked := strings.Index(manager, "configureLocked(newDevice) {")
	load := strings.Index(manager, "newDevice.load()")
	if locked < 0 || load < locked || written[0] < load {
		t.Error("a new device does not take the profile under the lock, after its own load")
	}
}
