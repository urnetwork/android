package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// A new device starts with the settings as they are saved when it is
// configured. The app's setters save under deviceLock and reach a device that
// is there; the device's configuration holds the same lock, so what it reads
// there has every change made while the device was being created. It reads them
// before the device's auto save is on, which saves what the start sets.
//
// These read the Kotlin, which can't run here.
// Run: GOWORK=off go test -count=1 test-start-settings_test.go

const startSettingsSource = "app/app/src/main/java/com/bringyour/network/DeviceManager.kt"

// createConfiguredDevice, without its line comments.
func startSettingsFunction(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), startSettingsSource))
	if err != nil {
		t.Fatal(err)
	}
	text := regexp.MustCompile(`(?m)//.*$`).ReplaceAllString(string(data), "")
	start := strings.Index(text, "fun <T> createConfiguredDevice(")
	if start < 0 {
		t.Fatal("DeviceManager has no createConfiguredDevice")
	}
	end := strings.Index(text[start:], "\n    }\n")
	if end < 0 {
		t.Fatal("createConfiguredDevice does not end")
	}
	return text[start : start+end]
}

// The start reads the saved setting once, under the lock and before auto save,
// and hands it to the device after the device's own load.
func requireStartSetting(t *testing.T, setting string, property string) {
	t.Helper()
	function := startSettingsFunction(t)
	reads := regexp.MustCompile(`\blocalState\.`+property+`\b`).FindAllStringIndex(function, -1)
	if len(reads) != 1 {
		t.Fatalf("%s: the start reads it %d times, want once", setting, len(reads))
	}
	locked := strings.Index(function, "synchronized(deviceLock) {")
	configured := strings.Index(function, "configureLocked(newDevice) {")
	autoSave := strings.Index(function, "enableDeviceAutoSave(")
	if locked < 0 || configured < locked || autoSave < configured {
		t.Fatal("the configuration is not under deviceLock, with its auto save after")
	}
	if reads[0][0] < configured {
		t.Errorf("%s: read before the configuration's lock", setting)
	}
	if autoSave < reads[0][0] {
		t.Errorf("%s: read after the device's auto save is on", setting)
	}
	load := strings.Index(function, "newDevice.load()")
	set := strings.Index(function, "newDevice."+property+" = ")
	if load < 0 || set < load {
		t.Errorf("%s: not set on the device after its own load", setting)
	}
}

func TestStartReadsTheKillSwitchUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the kill switch", "routeLocal")
}

func TestStartReadsTheProvideControlModeUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the provide control mode", "provideControlMode")
}

func TestStartReadsTheProvideModeUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the provide mode", "provideMode")
}

func TestStartReadsTheProvideNetworkModeUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the provide network mode", "provideNetworkMode")
}

func TestStartReadsTheConnectLocationUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the connect location", "connectLocation")
}

func TestStartReadsTheDefaultLocationUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the default location", "defaultLocation")
}

func TestStartReadsTheForegroundSettingUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the foreground setting", "allowForeground")
}

func TestStartReadsTheOfflineSettingUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the VPN interface while offline", "vpnInterfaceWhileOffline")
}

func TestStartReadsTheRatingDialogUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the rating dialog", "canShowRatingDialog")
}

func TestStartReadsTheReferralPromptUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the referral prompt", "canRefer")
}

func TestStartReadsTheIntroFunnelUnderTheLock(t *testing.T) {
	requireStartSetting(t, "the intro funnel", "canPromptIntroFunnel")
}
