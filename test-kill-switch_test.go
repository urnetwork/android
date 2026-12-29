package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The kill switch on Android (owner, 2026-12-07): it is off by default and
// only the user turns it on, and the connect screen says "Kill switch is on"
// while it is on and the connection is disconnected.
//
// The kill switch is the sdk's route local off. The sdk keeps its default (on,
// so the kill switch off) and its tests pin it (sdk
// kill_switch_default_test.go), and the sdk decides the notice
// (ConnectViewController.getKillSwitchNoticeVisible, sdk
// connect_view_controller_kill_switch_test.go), which its connect pill stack
// shows (ConnectPillStackViewController, owner 2026-12-21). The app is Kotlin
// that can't run here, so these read it, with its comments blanked so prose
// can't satisfy a check:
//   - every value the app shows or starts from before the device answers is
//     the kill switch off, and the Settings toggle, the one control of it, is
//     the only code that turns it on;
//   - the app never turns on Android's Always-on VPN or its lockdown itself;
//   - the notice is the sdk's pill stack's, and the app decides nothing of it;
//   - it is the slow internet pill's square box, in the stack under the pill,
//     in the pill's spot alone, and not a button;
//   - its words are in the catalog.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-kill-switch_test.go

const killSwitchSourceRoot = "app/app/src/main/java/com/bringyour/network"

func killSwitchRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func killSwitchRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(killSwitchRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func killSwitchCode(source string) string {
	var code strings.Builder
	inLineComment := false
	inBlockComment := false
	inString := false
	inRawString := false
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
		case inRawString:
			code.WriteByte(c)
			if strings.HasPrefix(source[i:], `"""`) {
				code.WriteString(`""`)
				i += 2
				inRawString = false
			}
		case inString:
			code.WriteByte(c)
			if c == '\\' && i+1 < len(source) {
				code.WriteByte(source[i+1])
				i++
			} else if c == '"' || c == '\n' {
				inString = false
			}
		default:
			if strings.HasPrefix(source[i:], "//") {
				inLineComment = true
				i++
			} else if strings.HasPrefix(source[i:], "/*") {
				inBlockComment = true
				i++
			} else if strings.HasPrefix(source[i:], `"""`) {
				code.WriteString(`"""`)
				i += 2
				inRawString = true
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

// A file under the app's Kotlin root, comments blanked.
func killSwitchKotlin(t *testing.T, name string) string {
	t.Helper()
	return killSwitchCode(killSwitchRead(t, filepath.Join(killSwitchSourceRoot, name)))
}

// The index of the ")" that closes the "(" at open.
func killSwitchCloseParen(t *testing.T, source string, open int) int {
	t.Helper()
	parens := 0
	for i := open; i < len(source); i++ {
		if source[i] == '(' {
			parens++
		} else if source[i] == ')' {
			parens--
			if parens == 0 {
				return i
			}
		}
	}
	t.Fatalf("the parenthesis at %d does not close", open)
	return 0
}

// The index of the "}" that closes the "{" at open.
func killSwitchCloseBrace(t *testing.T, source string, open int) int {
	t.Helper()
	depth := 0
	for i := open; i < len(source); i++ {
		switch source[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return i
			}
		}
	}
	t.Fatalf("the brace at %d does not close", open)
	return 0
}

// A declaration, from start to the "}" closing the block it opens. A start
// that ends in "(" is a function's: its body opens after the parameters,
// whose default lambdas are skipped.
func killSwitchBlock(t *testing.T, source string, start string) string {
	t.Helper()
	at := strings.Index(source, start)
	if at < 0 {
		t.Fatalf("no %q", start)
	}
	from := at
	if strings.HasSuffix(start, "(") {
		from = killSwitchCloseParen(t, source, at+len(start)-1)
	}
	open := strings.Index(source[from:], "{")
	if open < 0 {
		t.Fatalf("%q opens no block", start)
	}
	return source[at : killSwitchCloseBrace(t, source, from+open)+1]
}

// A call, from start, which ends in "(", through its ")", and through its
// trailing lambda when one follows.
func killSwitchCall(t *testing.T, source string, start string) string {
	t.Helper()
	at := strings.Index(source, start)
	if at < 0 {
		t.Fatalf("no %q", start)
	}
	end := killSwitchCloseParen(t, source, at+len(start)-1)
	rest := source[end+1:]
	trimmed := strings.TrimLeft(rest, " \t")
	if strings.HasPrefix(trimmed, "{") {
		end = killSwitchCloseBrace(t, source, end+1+len(rest)-len(trimmed))
	}
	return source[at : end+1]
}

func killSwitchContainsAll(t *testing.T, what string, source string, lines ...string) {
	t.Helper()
	for _, line := range lines {
		if !strings.Contains(source, line) {
			t.Errorf("%s lost %q", what, line)
		}
	}
}

func killSwitchContainsNone(t *testing.T, what string, source string, lines ...string) {
	t.Helper()
	for _, line := range lines {
		if strings.Contains(source, line) {
			t.Errorf("%s has %q", what, line)
		}
	}
}

// Every Kotlin file the app ships, by path relative to the repo, comments
// blanked and @Preview functions removed: a preview draws a state, it sets
// nothing.
func killSwitchMainKotlin(t *testing.T) map[string]string {
	t.Helper()
	root := killSwitchRoot(t)
	files := map[string]string{}
	err := filepath.Walk(filepath.Join(root, "app/app/src/main"), func(path string, info os.FileInfo, err error) error {
		if err != nil {
			return err
		}
		if info.IsDir() && info.Name() == "build" {
			return filepath.SkipDir
		}
		if info.IsDir() || !strings.HasSuffix(path, ".kt") {
			return nil
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		rel, _ := filepath.Rel(root, path)
		code := killSwitchCode(string(data))
		for {
			at := strings.Index(code, "@Preview")
			if at < 0 {
				break
			}
			fun := strings.Index(code[at:], "fun ")
			if fun < 0 {
				t.Fatalf("%s: a @Preview with no function", rel)
			}
			preview := killSwitchBlock(t, code[at:], code[at:at+fun+len("fun ")])
			code = code[:at] + code[at+len(preview):]
		}
		files[rel] = code
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if len(files) < 300 {
		t.Fatalf("CONTROL FAILED: read %d Kotlin files", len(files))
	}
	return files
}

// The Settings toggle shows the kill switch off until the device answers, and
// while there is no device: route local true. It showed it on before.
func TestKillSwitchSettingsToggleDefaultsOff(t *testing.T) {
	settings := killSwitchKotlin(t, "ui/settings/SettingsViewModel.kt")
	killSwitchContainsAll(t, "SettingsViewModel", settings,
		"private val _routeLocal = MutableStateFlow(true)",
		"_routeLocal.value = device?.routeLocal ?: true",
	)
	killSwitchContainsNone(t, "SettingsViewModel", settings,
		"_routeLocal = MutableStateFlow(false)",
		"device?.routeLocal == true",
	)
	// the toggle shows the kill switch as !routeLocal
	screen := killSwitchKotlin(t, "ui/settings/SettingsScreen.kt")
	killSwitchContainsAll(t, "SettingsScreen", screen,
		"routeLocal = settingsViewModel.routeLocal.collectAsState().value,",
		"checked = !routeLocal,",
	)
}

// The device manager answers the kill switch off without a device, and a new
// device starts from the saved setting, whose default is the sdk's (off).
func TestKillSwitchDeviceManagerDefaultsOff(t *testing.T) {
	manager := killSwitchKotlin(t, "DeviceManager.kt")
	killSwitchContainsAll(t, "DeviceManager", manager,
		"get() = device?.routeLocal ?: true",
		"val routeLocal = localState.routeLocal",
		"newDevice.routeLocal = routeLocal",
	)
	// nothing seeds a new device with the kill switch on
	killSwitchContainsNone(t, "DeviceManager", manager,
		"newDevice.routeLocal = false",
		"device?.routeLocal ?: false",
	)
}

// The VPN service takes the kill switch from the device alone: on only when
// the device says route local off, and off with no device. Whether the
// service runs is the sdk's rule (Sdk.vpnServiceRequired, owner 2026-12-17
// "System stop always wins"), asked with the device's route local; the app
// keeps no copy of it.
func TestKillSwitchVpnServiceReadsTheDevice(t *testing.T) {
	service := killSwitchKotlin(t, "MainService.kt")
	killSwitchContainsAll(t, "MainService", service,
		"killSwitch = app.device?.routeLocal == false,",
	)
	app := killSwitchKotlin(t, "MainApplication.kt")
	killSwitchContainsAll(t, "MainApplication", app,
		"val routeLocal = device.routeLocal",
		"Sdk.vpnServiceRequired(provideEnabled, connectEnabled, routeLocal, vpnSystemStop.stopped)",
	)
	policy := killSwitchKotlin(t, "VpnServiceStartPolicy.kt")
	killSwitchContainsNone(t, "VpnServiceStartPolicy", policy,
		"provideEnabled || connectEnabled || !routeLocal",
	)
	flow := killSwitchKotlin(t, "VpnPacketFlowConfiguration.kt")
	killSwitchContainsAll(t, "VpnPacketFlowConfiguration", flow,
		"!killSwitch && !connectRequested && (offline || !connected) -> VpnPacketFlowMode.ESCAPE",
	)
	killSwitchContainsNone(t, "VpnPacketFlowConfiguration", flow,
		"    offline -> VpnPacketFlowMode.ESCAPE",
	)
}

// The Settings toggle is the only code that writes the kill switch from the
// app's own choice. The device manager's writes carry a value it was given or
// read (the setter, the saved setting seeding a new device, the device's
// change mirrored to the saved setting); nothing writes route local off or
// calls the sdk's setter by its Java name.
func TestKillSwitchOnlyTheUserTurnsItOn(t *testing.T) {
	allowed := map[string]bool{
		"DeviceManager.kt: asyncLocalState?.localState?.routeLocal = it":              true,
		"DeviceManager.kt: writableDeviceLocked()?.routeLocal = it":                   true,
		"DeviceManager.kt: newDevice.routeLocal = routeLocal":                         true,
		"DeviceManager.kt: localState.routeLocal = routeLocal":                        true,
		"SettingsViewModel.kt: deviceManager.device?.routeLocal = !currentRouteLocal": true,
	}
	write := regexp.MustCompile(`[\w?.()]*\.routeLocal\s*=[^=][^\n]*`)
	bareOff := regexp.MustCompile(`\brouteLocal\s*=\s*false\b`)
	seen := map[string]bool{}
	for path, code := range killSwitchMainKotlin(t) {
		name := filepath.Base(path)
		for _, match := range write.FindAllString(code, -1) {
			key := name + ": " + strings.TrimSpace(match)
			if !allowed[key] {
				t.Errorf("%s writes the kill switch: %s", path, strings.TrimSpace(match))
			}
			seen[key] = true
		}
		if bareOff.MatchString(code) {
			t.Errorf("%s sets route local false, the kill switch on", path)
		}
		if strings.Contains(code, "setRouteLocal(") {
			t.Errorf("%s calls setRouteLocal", path)
		}
	}
	for key := range allowed {
		if !seen[key] {
			t.Errorf("CONTROL FAILED: no %s", key)
		}
	}
}

// The app never turns on Android's Always-on VPN or its lockdown ("Block
// connections without VPN"): the auto-connect offer opens the system's VPN
// settings, where the user decides.
func TestKillSwitchAppNeverTurnsOnAlwaysOnOrLockdown(t *testing.T) {
	for path, code := range killSwitchMainKotlin(t) {
		killSwitchContainsNone(t, path, code,
			"setAlwaysOnVpnPackage",
			"always_on_vpn_lockdown",
			"always_on_vpn_app",
			"lockdownEnabled = true",
		)
	}
	offer := killSwitchKotlin(t, "ReengageInAppOwner.kt")
	killSwitchContainsAll(t, "ReengageInAppOwner", offer, "Settings.ACTION_VPN_SETTINGS")
}

// The notice is the sdk's: its pill stack controller reads the connect view
// controller's notices (KillSwitchNoticeVisible, SystemStopNoticeVisible) and
// shows them as pills. The connect view model opens that controller on the
// controller it presents, hands that controller the system stop as before,
// and keeps no notice flag of its own nor computes one from the kill switch.
func TestKillSwitchNoticeIsThePillStacks(t *testing.T) {
	sdk := killSwitchKotlin(t, "ui/connect/ConnectSdk.kt")
	killSwitchContainsAll(t, "ConnectSdk", sdk,
		"device.openConnectPillStackViewController((controller as SdkConnectController).controller)",
		"override fun setVpnSystemStopped(stopped: Boolean) = controller.setVpnSystemStopped(stopped)",
	)
	killSwitchContainsNone(t, "ConnectSdk", sdk,
		"killSwitchNoticeVisible", "systemStopNoticeVisible",
		"addKillSwitchNoticeListener", "addSystemStopNoticeListener",
	)

	model := killSwitchKotlin(t, "ui/connect/ConnectViewModel.kt")
	open := killSwitchBlock(t, model, "private fun openConnectViewController(")
	killSwitchContainsAll(t, "openConnectViewController", open,
		"vpnSystemStop?.let { vc.setVpnSystemStopped(it.stopped) }",
		"openPillStack(device, vc)",
	)
	killSwitchContainsAll(t, "ConnectViewModel", model,
		"stop.stoppedFlow.collect { connectVc?.setVpnSystemStopped(stop.stopped) }",
	)
	// the rule is the sdk's
	killSwitchContainsNone(t, "ConnectViewModel", model,
		"routeLocal", "killSwitchNoticeVisible", "systemStopNoticeVisible", "KillSwitchNotice",
	)
}

// On the connect screen the notice is a pill of the pill stack, which sits in
// the top end's column after the slow internet pill: the pill leaves the gap
// under it only while it is drawn, so the stack takes the pill's spot alone.
// The stack makes way for the referral toast as the pill does, and draws what
// the sdk says, with no condition of its own.
func TestKillSwitchNoticeStacksUnderTheSlowInternetPill(t *testing.T) {
	screen := killSwitchKotlin(t, "ui/connect/ConnectScreen.kt")
	killSwitchContainsAll(t, "ConnectScreen", screen,
		"val pillStack by connectViewModel.pillStack.collectAsState()",
	)
	pillAt := strings.Index(screen, "SlowInternetPill(")
	if pillAt < 0 {
		t.Fatal("no SlowInternetPill on the connect screen")
	}
	stackAt := strings.LastIndex(screen[:pillAt], "Column(")
	if stackAt < 0 {
		t.Fatal("the pill is in no stack")
	}
	stack := killSwitchCall(t, screen[stackAt:], "Column(")
	killSwitchContainsAll(t, "the top end's stack", stack,
		".align(Alignment.TopEnd)",
		".widthIn(max = connectPaneWidth)",
		"horizontalAlignment = Alignment.End,",
		"hidden = referralToastVisible,",
		"stackGap = PillStackGap,",
	)
	pill := strings.Index(stack, "SlowInternetPill(")
	notice := strings.Index(stack, "ConnectPillStack(")
	if pill < 0 || notice < 0 || notice < pill {
		t.Fatalf("the stack's order: pill at %d, pill stack at %d; want the pill stack after the pill", pill, notice)
	}
	stackCall := killSwitchCall(t, stack[notice:], "ConnectPillStack(")
	killSwitchContainsAll(t, "ConnectPillStack's call", stackCall,
		"stack = pillStack,",
		"hidden = referralToastVisible,",
		"modifier = Modifier.padding(end = KitSpace.l),",
	)
	killSwitchContainsNone(t, "ConnectPillStack's call", stackCall, "displayConnectStatus", "connectStatus")
	if strings.Count(screen, "ConnectPillStack(") != 1 || strings.Count(screen, "SlowInternetPill(") != 1 {
		t.Error("the connect screen draws the pill and the pill stack once each, in the column")
	}
	for _, gone := range []string{"KillSwitchNotice(", "SystemStopNotice("} {
		if strings.Contains(screen, gone) {
			t.Errorf("the connect screen still draws %s of its own", strings.TrimSuffix(gone, "("))
		}
	}

	// the gap goes with the pill: inside its AnimatedVisibility, before its box
	pillSource := killSwitchKotlin(t, "ui/connect/SlowInternetIndicator.kt")
	pillFun := killSwitchBlock(t, pillSource, "fun SlowInternetPill(")
	killSwitchContainsAll(t, "SlowInternetPill", pillFun,
		"stackGap: Dp = 0.dp,",
		".statusBarsPadding()",
		".padding(top = KitSpace.m, end = KitSpace.l),",
	)
	visibility := strings.Index(pillFun, "AnimatedVisibility(")
	gap := strings.Index(pillFun, ".padding(bottom = stackGap)")
	box := strings.Index(pillFun, ".background(NoticeBackground)")
	if visibility < 0 || gap < visibility || box < gap {
		t.Errorf("the pill's gap is not inside its AnimatedVisibility before its box: %d, %d, %d", visibility, gap, box)
	}
}

// The notice is the pill's box: the notice background (black in the dark
// theme, a raised surface in the light one), a 1 dp outline of the pill's 35% amber
// with no shape (square corners, as the pill's), at least 30 dp tall, the
// label in the pill's label style in amber on one line. No icon, no second
// line, and nothing opens from it. The pill stack draws its notice tone, the
// kill switch and the system stop (owner 2026-12-17, "System stop always
// wins") notices, in it (ConnectNoticePill), and fades it as the pill fades.
func TestKillSwitchNoticeIsTheSquarePillBox(t *testing.T) {
	source := killSwitchKotlin(t, "ui/connect/ConnectPillStack.kt")
	stack := killSwitchBlock(t, source, "internal fun ConnectPillStack(")
	killSwitchContainsAll(t, "ConnectPillStack", stack,
		"visible = pill.visible && !hidden,",
		"enter = fadeIn(tween(durationMillis = TUNNEL_FADE_IN_MILLIS)),",
		"exit = fadeOut(tween(durationMillis = TUNNEL_FADE_OUT_MILLIS)),",
		"Sdk.ConnectPillToneNotice -> ConnectNoticePill(drawn)",
	)
	killSwitchContainsAll(t, "connectPillStringId", killSwitchBlock(t, source, "internal fun connectPillStringId("),
		`"kill_switch_notice" -> R.string.kill_switch_notice`,
		`"system_stop_notice" -> R.string.system_stop_notice`,
	)
	body := killSwitchBlock(t, source, "private fun ConnectNoticePill(")
	killSwitchContainsAll(t, "ConnectNoticePill", body,
		".clearAndSetSemantics { contentDescription = description }",
		".background(NoticeBackground)",
		".border(1.dp, SlowInternetPillOutline)",
		".heightIn(min = 30.dp)",
		".padding(horizontal = KitSpace.s, vertical = KitSpace.xs),",
		"style = SlowInternetLabelStyle,",
		"color = Amber,",
		"maxLines = 1,",
		"overflow = TextOverflow.Ellipsis,",
	)
	killSwitchContainsNone(t, "ConnectNoticePill", body,
		"Shape", ".clip(", "shape =", "clickable", "onClick", "Icon(", "Button(",
	)
	if strings.Count(body, "Text(") != 1 {
		t.Errorf("ConnectNoticePill draws %d texts, want the one label", strings.Count(body, "Text("))
	}

	// the shared box is the pill's own, square there too
	pill := killSwitchKotlin(t, "ui/connect/SlowInternetIndicator.kt")
	killSwitchContainsAll(t, "SlowInternetIndicator", pill,
		"internal val SlowInternetPillOutline: Color get() = Amber.copy(alpha = 0.35f)",
		"internal val SlowInternetLabelStyle = KitType.detail.copy(fontWeight = KitType.strong)",
		".border(1.dp, SlowInternetPillOutline)",
	)
}

// "Kill switch is on" is in the catalog: English, and every language the app
// ships, from the localizations store.
func TestKillSwitchNoticeStringIsInTheCatalog(t *testing.T) {
	root := killSwitchRoot(t)
	english := killSwitchRead(t, "app/app/src/main/res/values/strings.xml")
	if !strings.Contains(english, `<string name="kill_switch_notice">Kill switch is on</string>`) {
		t.Fatal("values/strings.xml has no kill_switch_notice \"Kill switch is on\"")
	}
	directories, err := filepath.Glob(filepath.Join(root, "app/app/src/main/res/values-*/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	if len(directories) < 10 {
		t.Fatalf("CONTROL FAILED: %d translated catalogs", len(directories))
	}
	for _, path := range directories {
		data, err := os.ReadFile(path)
		if err != nil {
			t.Fatal(err)
		}
		if !strings.Contains(string(data), `<string name="kill_switch_notice">`) {
			rel, _ := filepath.Rel(root, path)
			t.Errorf("%s has no kill_switch_notice", rel)
		}
	}
}
