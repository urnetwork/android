package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// Split tunnel unification (owner 2026-12-21: "fully implement the unification
// plan for split tunnel across all apps"): the rules, their modes, the app
// sets and the two screens' logic are the sdk's (sdk SPLIT-TUNNEL.md,
// SplitTunnelEnforcement, SplitRulesViewController, AppSplitViewController);
// Android keeps its capabilities and the VpnService adapter. The sdk's own
// tests pin the derivation (sdk split_tunnel_test.go, Android's stored
// decisions migrating losslessly among them); these pin that Android applies
// the sdk's plan and keeps no rule logic of its own.
//
// TestSplitUnifyPackageChangeOfAPlannedAppRebuildsTheTunnel is the root-cause
// test of a bypass: Android resolves the builder's allowed packages to uids
// when the interface is established, and the package receiver rebuilt only the
// pinned-app lookup, so an included app reinstalled with a new uid ran outside
// an allowlist tunnel until something else rebuilt it.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-split-unify_test.go

const splitUnifySourceRoot = "app/app/src/main/java/com/bringyour/network"

func splitUnifyPath(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Join(filepath.Dir(source), splitUnifySourceRoot, name)
}

func splitUnifyKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(splitUnifyPath(t, name))
	if err != nil {
		t.Fatal(err)
	}
	return splitUnifyCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func splitUnifyCode(source string) string {
	var code strings.Builder
	inLineComment := false
	inBlockComment := false
	inString := false
	for i := 0; i < len(source); i++ {
		c := source[i]
		switch {
		case inLineComment:
			if c == '\n' {
				inLineComment = false
				code.WriteByte(c)
			}
		case inBlockComment:
			if c == '*' && i+1 < len(source) && source[i+1] == '/' {
				inBlockComment = false
				i++
			} else if c == '\n' {
				code.WriteByte(c)
			}
		case inString:
			if c == '\\' && i+1 < len(source) {
				code.WriteString("  ")
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
			} else {
				code.WriteByte(' ')
			}
		default:
			if strings.HasPrefix(source[i:], "//") {
				inLineComment = true
				i++
			} else if strings.HasPrefix(source[i:], "/*") {
				inBlockComment = true
				i++
			} else {
				if c == '"' {
					inString = true
				}
				code.WriteByte(c)
			}
		}
	}
	return code.String()
}

// From `start` to the next `end` after it, or to the end of the source.
func splitUnifySection(t *testing.T, source string, start string, end string) string {
	t.Helper()
	at := strings.Index(source, start)
	if at < 0 {
		t.Fatalf("cannot find %q; update this test", start)
	}
	section := source[at:]
	if stop := strings.Index(section[len(start):], end); 0 <= stop {
		section = section[:len(start)+stop]
	}
	return section
}

func TestSplitUnifyPackageChangeOfAPlannedAppRebuildsTheTunnel(t *testing.T) {
	service := splitUnifyKotlin(t, "MainService.kt")
	receiver := splitUnifySection(t, service, "private val packageChangeReceiver = object", "\n    }\n")
	// any app the plan names, not only the pinned ones
	if !strings.Contains(receiver, "!tunnelApps.namesPackage(changedPackage)") {
		t.Error("the package receiver does not ask whether the plan names the changed package")
	}
	// the installed apps are read again, and the answer rebuilds the pinned-app
	// lookup and the interface, so the builder resolves the uids again
	if !strings.Contains(receiver, "tunnelApps.refresh()") {
		t.Error("a change of a planned package does not read the installed apps again")
	}
	if !strings.Contains(service, "onRead = ::applyTunnelApps,") {
		t.Error("nothing follows the read of the installed apps")
	}
	follow := splitUnifySection(t, service, "private fun applyTunnelApps() {", "\n    }\n")
	if !strings.Contains(follow, "reconcilePfd()") {
		t.Error("a change of a planned package does not reconcile the tunnel")
	}
	if !strings.Contains(follow, "applyPinnedAppLookup()") {
		t.Error("a change of a pinned package does not rebuild the pinned-app lookup")
	}
	split := splitUnifyKotlin(t, "TunnelAppSplit.kt")
	names := splitUnifySection(t, split, "fun namesPackage(packageName: String): Boolean =", "\n\n")
	for _, set := range []string{"packageName in tunnelAppIds", "packageName in bypassAppIds", "packageName in pinnedAppIds"} {
		if !strings.Contains(names, set) {
			t.Errorf("namesPackage leaves out a set of the plan (%s)", set)
		}
	}
}

func TestSplitUnifyTheTunnelAppliesTheSdksPlan(t *testing.T) {
	service := splitUnifyKotlin(t, "MainService.kt")
	for _, call := range []string{
		"currentDevice.openSplitTunnelEnforcement()",
		"enforcement.setCapabilities(androidSplitTunnelCapabilities(Build.VERSION.SDK_INT))",
		"enforcement.setAdapter(object : SplitTunnelAdapter {",
		"boundDevice?.closeViewController(enforcement)",
	} {
		if !strings.Contains(service, call) {
			t.Errorf("MainService does not drive the sdk's enforcement (%s)", call)
		}
	}
	read := splitUnifySection(t, service, "private fun readTunnelApps(", "\n\n")
	tunnelApps := splitUnifySection(t, splitUnifyKotlin(t, "TunnelApps.kt"), "internal fun tunnelAppsOf(", "\n}\n")
	if !strings.Contains(read, "tunnelAppsOf(") || !strings.Contains(tunnelApps, "tunnelAppSplitForPlan(") {
		t.Error("the tunnel's app sets are not the sdk's plan")
	}
	// the derivation that moved into the sdk
	for _, own := range []string{"localOverrideAppIds", "device.pinnedAppIds", "defaultExcludedPackageNames", "neverTunneled"} {
		if strings.Contains(service, own) {
			t.Errorf("MainService still derives the app sets itself (%s)", own)
		}
	}
	lookup := splitUnifySection(t, service, "private fun applyPinnedAppLookup(", "\n    }\n")
	if !strings.Contains(lookup, "tunnelApps.apps?.pinnedByUid") || !strings.Contains(tunnelApps, "in sets.pinnedAppIds") {
		t.Error("the pinned-app lookup does not answer for the plan's pinned apps")
	}
	builder := splitUnifyKotlin(t, "VpnTunnelBuilder.kt")
	if strings.Contains(builder, "defaultExcludedPackageNames") {
		t.Error("the builder still bypasses hard-coded apps: they are the sdk's default rules now")
	}
}

func TestSplitUnifyAnAllowlistWithNoInstalledTunnelAppIsTheDenylist(t *testing.T) {
	split := splitUnifyKotlin(t, "TunnelAppSplit.kt")
	plan := splitUnifySection(t, split, "internal fun tunnelAppSplitForPlan(", "\n}\n")
	allowlist := splitUnifySection(t, plan, "SplitTunnelAppSets.APP_MODE_ALLOWLIST ->", "SplitTunnelAppSets.APP_MODE_DENYLIST ->")
	if !strings.Contains(allowlist, "if (split.first.isNotEmpty())") || !strings.Contains(allowlist, "denylistBypassAppIds()") {
		t.Error("an allowlist with no installed tunnel app is not built as the rules' denylist")
	}
	service := splitUnifyKotlin(t, "MainService.kt")
	denylist := splitUnifySection(t, service, "private fun denylistBypassAppIds(): Set<String> {", "\n    }\n")
	for _, call := range []string{"capabilities.appInclude = false", "Sdk.newSplitTunnelPlan(device.blockActionOverrides, capabilities)"} {
		if !strings.Contains(denylist, call) {
			t.Errorf("the fallback denylist is not the sdk's plan without include rules (%s)", call)
		}
	}
}

func TestSplitUnifyTheMigrationRunsBeforeTheDevice(t *testing.T) {
	manager := splitUnifyKotlin(t, "DeviceManager.kt")
	build := splitUnifySection(t, manager, "internal fun buildDevice(", "val newDevice = when (creation)")
	migrate := strings.Index(build, "localState.migrateSplitTunnelRules(androidSplitTunnelCapabilities(android.os.Build.VERSION.SDK_INT), null)")
	create := strings.Index(build, "createDeviceWithStoredKey(")
	if migrate < 0 || create < 0 || create < migrate {
		t.Error("the split tunnel rules are not migrated before the device is created")
	}
	if strings.Contains(manager, "editBlockActionOverrides") {
		t.Error("the app still edits the stored rules itself")
	}
}

func TestSplitUnifyNoRuleLogicInTheApp(t *testing.T) {
	for _, name := range []string{"ui/stats/AppSplitRulePolicy.kt", "utils/SplitRuleHostInput.kt"} {
		if _, err := os.Stat(splitUnifyPath(t, name)); err == nil {
			t.Errorf("%s is back: its logic is the sdk's", name)
		}
	}
	model := splitUnifyKotlin(t, "ui/stats/BlockActionsViewModel.kt")
	for _, call := range []string{
		"device.openSplitRulesViewController()",
		"device.openAppSplitViewController()",
		"rulesVc.setCapabilities(capabilities)",
		"appVc.setCapabilities(capabilities)",
	} {
		if !strings.Contains(model, call) {
			t.Errorf("the view model does not draw the sdk's controllers (%s)", call)
		}
	}
	for _, own := range []string{"AppSplitMode", "AppRulePartition", "copyOverride", "rebuildOverrides", "toRouteOverride", "SplitRuleHostInput"} {
		if strings.Contains(model, own) {
			t.Errorf("the view model keeps rule logic of its own (%s)", own)
		}
	}
	screen := splitUnifyKotlin(t, "ui/stats/SplitRulesScreen.kt")
	if !strings.Contains(screen, "Sdk.validateSplitRuleHost(") {
		t.Error("typed hosts are not checked by the sdk")
	}
	// every host mode the sdk has, Use tunnel and Block/Allow among them
	titles := splitUnifySection(t, screen, "private fun splitModeTitle(mode: String): Int = when (mode) {", "\n}\n")
	for _, mode := range []string{"Sdk.SplitModeTunnel", "Sdk.SplitModePin", "Sdk.SplitModeBlock", "Sdk.SplitModeAllow"} {
		if !strings.Contains(titles, mode) {
			t.Errorf("the rule editor does not draw %s", mode)
		}
	}
	for _, call := range []string{"blockActionsViewModel.quickActionsFor(it)", "blockActionsViewModel.runQuickAction(it, kind)"} {
		if !strings.Contains(screen, call) {
			t.Errorf("an activity row's quick actions are not the sdk's (%s)", call)
		}
	}
	apps := splitUnifyKotlin(t, "ui/stats/AppSplitRulesScreen.kt")
	if !strings.Contains(apps, "blockActionsViewModel.setAppMode(target.packageName, mode)") {
		t.Error("an app's mode is not set through the sdk's controller")
	}
	if !strings.Contains(apps, "if (option !in target.modes)") {
		t.Error("the app dialog offers modes the sdk does not offer for the row")
	}
}

// Phase 1b (sdk 2436f889): the app rules controller lists no built-in default
// for an app that is not installed, once it has the launcher apps, so no
// platform filters the defaults itself. Android kept its own filter
// (AppSplitRowUi.shown) over the rows, the screen's list and the stats panel's
// counts: a second copy of the rule, which drifts from the sdk's.
func TestSplitUnifyAppRowsAreTheControllers(t *testing.T) {
	model := splitUnifyKotlin(t, "ui/stats/BlockActionsViewModel.kt")
	if strings.Contains(model, "val shown") || strings.Contains(model, "it.shown") {
		t.Error("the view model filters the controller's app rows itself")
	}
	for _, list := range []string{
		"appSplit.rows.filter { it.mode == Sdk.SplitModeInclude }",
		"appSplit.rows.filter { it.mode == Sdk.SplitModeBypass }",
	} {
		if !strings.Contains(model, list) {
			t.Errorf("the panel's app ids are not the controller's rows (%s)", list)
		}
	}
	screen := splitUnifyKotlin(t, "ui/stats/AppSplitRulesScreen.kt")
	if strings.Contains(screen, ".shown") || strings.Contains(screen, "shownRows") {
		t.Error("the app rules screen filters the controller's rows itself")
	}
	if !strings.Contains(screen, "apps = appSplit.rows,") {
		t.Error("the app rules screen does not list the controller's rows")
	}
}

// Phase 1b: a name a host bypass rule decides is answered by the device's own
// resolver, and the DNS lookups list's row for it has the sdk's source key
// bypass_vpn. Android drew no text for a key it did not know, so such a row
// named no source.
func TestSplitUnifyDnsLookupsDrawTheNativeSource(t *testing.T) {
	presets := splitUnifyKotlin(t, "ui/stats/DnsPresetsUi.kt")
	keys := splitUnifySection(t, presets, "fun dnsKeyResId(keyId: String): Int? = when (keyId) {", "\n}\n")
	if !strings.Contains(keys, "-> R.string.bypass_vpn") {
		t.Error("the DNS lookups list draws no text for the sdk's native source")
	}
	data, err := os.ReadFile(splitUnifyPath(t, "ui/stats/DnsPresetsUi.kt"))
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(data), "\"bypass_vpn\" -> R.string.bypass_vpn") {
		t.Error("the key bypass_vpn is not mapped to its string")
	}
	strings_, err := os.ReadFile(splitUnifyPath(t, "../../../../res/values/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(strings_), "<string name=\"bypass_vpn\">") {
		t.Error("strings.xml has no bypass_vpn (tag it android in localizations)")
	}
}
