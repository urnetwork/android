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
// builds the performance profile with the sdk and hands it to the saved
// settings and to the live device, always both: which part of a profile is a
// change is the sdk's to say (LocalState.SetPerformanceProfile and
// DeviceLocal.SetPerformanceProfile leave an equal one alone). A comparison of
// the app's own in front of the two writes has to know every setting.
//
// These read the Kotlin, which can't run here.
// Run: GOWORK=off go test -count=1 test-performance-profile-writes_test.go

const profileWritesSourceRoot = "app/app/src/main/java/com/bringyour/network"

func profileWritesRead(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), profileWritesSourceRoot, name))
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

// What decides whether the device manager saves and applies a profile: its
// setter, and the comparison of the app's own the setter asks, when it has one.
func profileWritesDecision(t *testing.T) (setter string, comparison string) {
	t.Helper()
	manager := profileWritesRead(t, "DeviceManager.kt")
	property := manager[strings.Index(manager, "var performanceProfile: PerformanceProfile?"):]
	setter = profileWritesBlock(t, property, "set(it) = synchronized(deviceLock)")
	if regexp.MustCompile(`\bif\b|\bwhen\b|\?: return|takeIf|takeUnless`).MatchString(setter) {
		comparison = profileWritesRead(t, "PerformanceProfileSettings.kt")
	}
	return setter, comparison
}

// A profile that differs only in the sdk's property reaches the saved settings
// and the device: nothing decides about the writes, or what decides knows it.
func requireProfileSettingWritten(t *testing.T, setting string, property string) {
	t.Helper()
	setter, comparison := profileWritesDecision(t)
	if comparison != "" && !regexp.MustCompile(`\bprofile\.`+property+`\b`).MatchString(comparison) {
		t.Errorf("%s: a change of it alone is neither saved nor applied, the app's comparison does not know %s", setting, property)
	}
	for _, write := range []string{
		"asyncLocalState?.localState?.performanceProfile = it",
		"writableDeviceLocked()?.performanceProfile = it",
	} {
		if comparison == "" && !strings.Contains(setter, write) {
			t.Errorf("%s: the setter lost %q", setting, write)
		}
	}
}

func TestResidentialExitsOnlyIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "Residential exits only", "residentialOnly")
}

func TestUniqueIpIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "Unique IP", "uniqueIp")
}

func TestCarrierIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "the carrier", "carrierId")
}

func TestFixedIpBackupIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "Fixed IP's backup", "fixedIpBackup")
}

func TestMostProvidersInAutoIsSavedAndApplied(t *testing.T) {
	requireProfileSettingWritten(t, "the most providers in Auto", "autoWindowSizeLimit")
}

// Fixed IP in Auto is the profile's window size.
func TestFixedIpInAutoIsSavedAndApplied(t *testing.T) {
	_, comparison := profileWritesDecision(t)
	if regexp.MustCompile(`PerformanceWindowMode\.AUTO\) \{\s*return true`).MatchString(comparison) {
		t.Error("Fixed IP in Auto: a change of it alone is neither saved nor applied, two Auto profiles are equal to the app's comparison")
	}
	requireProfileSettingWritten(t, "Fixed IP in Auto", "windowSize")
}

// A new device starts with the saved options and the advanced settings as they
// are saved now, their own record, which may be newer than the profile as last
// built. Both are read under the lock the setter writes under, after the
// device's own load, so a change made while the device is created stands.
func TestANewDeviceStartsWithTheAdvancedSettingsAsSaved(t *testing.T) {
	manager := profileWritesRead(t, "DeviceManager.kt")
	built := regexp.MustCompile(`newDevice\.performanceProfile = localState\.performanceProfile\?\.let \{ saved ->\s*` +
		`localState\.buildPerformanceProfile\(\s*` +
		`saved\.windowType,\s*` +
		`Sdk\.isFixedIpPerformanceProfile\(saved\),\s*` +
		`saved\.allowDirect,\s*` +
		`saved\.postQuantumEncryption,\s*` +
		`\)\s*\}`).FindStringIndex(manager)
	if built == nil {
		t.Fatal("a new device's profile is not built with the advanced settings")
	}
	locked := strings.Index(manager, "configureLocked(newDevice) {")
	load := strings.Index(manager, "newDevice.load()")
	if locked < 0 || load < locked || built[0] < load {
		t.Error("a new device does not take the built profile under the lock, after its own load")
	}
	if strings.Contains(manager, "val performanceProfile = localState.performanceProfile") {
		t.Error("the start keeps a profile read before the device is created")
	}
}
