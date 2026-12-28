package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The connect screen's pill stack on Android (owner, 2026-12-21: "the pill
// stack should likely have its own view controller"; design mmm
// design/pro-quality-speed-pill.html). The sdk decides the stack
// (ConnectPillStackViewController, sdk connect_pill_stack_view_controller.go
// and its tests): which pills show, in which order, with which words, tag,
// icons and accessibility label, and the mode pill's switch with its toast.
// The app only draws it (CODESTYLE, SDK). The app is Kotlin that can't run
// here, so these read it, with its comments blanked so prose can't satisfy a
// check:
//   - the adapter reads every field of the sdk's snapshot, and opens and
//     closes the controller on the device;
//   - the view model opens it on the controller it presents, tells it
//     Android's platform and the plan, keeps the presented controller's
//     latest version, and closes it before the connect view controller;
//   - a tap on the mode pill applies the window type the sdk returns through
//     the drawer's setter, which stays the profile's one writer;
//   - the stack draws each visible pill by its tone and decides nothing;
//   - the toast is a live region at the foot of every arrangement;
//   - every key the stack looks up is the catalog's string of that name.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-connect-pill-stack_test.go

const pillStackSourceRoot = "app/app/src/main/java/com/bringyour/network"

func pillStackRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func pillStackRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(pillStackRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func pillStackCode(source string) string {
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
func pillStackKotlin(t *testing.T, name string) string {
	t.Helper()
	return pillStackCode(pillStackRead(t, filepath.Join(pillStackSourceRoot, name)))
}

// The index of the closer that matches the opener at open.
func pillStackClose(t *testing.T, source string, open int, opener byte, closer byte) int {
	t.Helper()
	depth := 0
	for i := open; i < len(source); i++ {
		switch source[i] {
		case opener:
			depth++
		case closer:
			depth--
			if depth == 0 {
				return i
			}
		}
	}
	t.Fatalf("the %c at %d does not close", opener, open)
	return 0
}

// A declaration, from start to the "}" closing the block it opens. A start
// that ends in "(" is a function's: its body opens after the parameters.
func pillStackBlock(t *testing.T, source string, start string) string {
	t.Helper()
	at := strings.Index(source, start)
	if at < 0 {
		t.Fatalf("no %q", start)
	}
	from := at
	if strings.HasSuffix(start, "(") {
		from = pillStackClose(t, source, at+len(start)-1, '(', ')')
	}
	open := strings.Index(source[from:], "{")
	if open < 0 {
		t.Fatalf("%q opens no block", start)
	}
	return source[at : pillStackClose(t, source, from+open, '{', '}')+1]
}

func pillStackContainsAll(t *testing.T, what string, source string, lines ...string) {
	t.Helper()
	for _, line := range lines {
		if !strings.Contains(source, line) {
			t.Errorf("%s lost %q", what, line)
		}
	}
}

func pillStackContainsNone(t *testing.T, what string, source string, lines ...string) {
	t.Helper()
	for _, line := range lines {
		if strings.Contains(source, line) {
			t.Errorf("%s has %q", what, line)
		}
	}
}

// Each of lines in source, in this order.
func pillStackContainsInOrder(t *testing.T, what string, source string, lines ...string) {
	t.Helper()
	at := 0
	for _, line := range lines {
		i := strings.Index(source[at:], line)
		if i < 0 {
			t.Errorf("%s lost %q, or has it out of order", what, line)
			return
		}
		at += i + len(line)
	}
}

// The adapter opens and closes the sdk's controller on the device, forwards
// its calls, and reads every field of its snapshot and pills as plain data.
func TestPillStackAdapterReadsTheSdk(t *testing.T) {
	sdk := pillStackKotlin(t, "ui/connect/ConnectSdk.kt")
	pillStackContainsAll(t, "SdkConnectDevice", pillStackBlock(t, sdk, "internal class SdkConnectDevice("),
		"SdkConnectPillStack(device.openConnectPillStackViewController((controller as SdkConnectController).controller))",
		"device.closeConnectPillStackViewController((pillStack as SdkConnectPillStack).controller)",
	)
	pillStackContainsAll(t, "SdkConnectPillStack", pillStackBlock(t, sdk, "internal class SdkConnectPillStack("),
		"override val snapshot: ConnectPillStackUi get() = connectPillStackUi(controller.snapshot)",
		"override fun addListener(listener: () -> Unit): Sub = controller.addListener { listener() }",
		"override fun setPlatform(platform: String) = controller.setPlatform(platform)",
		"override fun setAccountPro(pro: Boolean) = controller.setAccountPro(pro)",
		"override fun toggleMode(): String = controller.toggleMode().orEmpty()",
	)
	read := pillStackBlock(t, sdk, "internal fun connectPillStackUi(")
	pillStackContainsAll(t, "connectPillStackUi", read,
		"kind = pill.kind.orEmpty(),",
		"visible = pill.visible,",
		"labelKey = pill.labelKey.orEmpty(),",
		"tagKey = pill.tagKey.orEmpty(),",
		"iconId = pill.iconId.orEmpty(),",
		"trailingIconId = pill.trailingIconId.orEmpty(),",
		"accessibilityLabelKey = pill.accessibilityLabelKey.orEmpty(),",
		"tappable = pill.tappable,",
		"tone = pill.tone.orEmpty(),",
		"version = snapshot.version,",
		"toastKey = snapshot.toastKey.orEmpty(),",
		"toastId = snapshot.toastId,",
	)
	// every pill in order, the hidden ones too: the stack keeps each in place
	pillStackContainsNone(t, "connectPillStackUi", read, "filter", "if (pill.visible", "if (!pill.visible")
}

// The view model opens the stack on the controller it presents and closes it
// on the command queue before that controller, tells it Android's platform and
// the plan, and draws the presented controller's readings alone, made off the
// main thread (~35 calls over JNI a reading; factury crash/android A12). A
// controller closed in the background leaves its pills until the next one's
// first reading; another device's never show.
func TestPillStackFollowsThePresentedController(t *testing.T) {
	model := pillStackKotlin(t, "ui/connect/ConnectViewModel.kt")
	pillStackContainsInOrder(t, "openConnectViewController", pillStackBlock(t, model, "private fun openConnectViewController("),
		"connectVc = vc",
		"vpnSystemStop?.let { vc.setVpnSystemStopped(it.stopped) }",
		"openPillStack(device, vc)",
		"vc.start()",
	)
	pillStackContainsInOrder(t, "openPillStack", pillStackBlock(t, model, "private fun openPillStack("),
		"val stack = device.openConnectPillStackViewController(vc)",
		"if (stack == null) {",
		"_pillStack.value = ConnectPillStackUi.None",
		"pillStackVc = stack",
		"val readings = ConflatedSnapshot(",
		"readContext = readContext,",
		"read = { stack.snapshot },",
		"publish = { if (pillStackVc === stack) _pillStack.value = it },",
		"pillStackReadings = readings",
		"subs.add(stack.addListener { readings.request() })",
		"stack.setPlatform(Sdk.SplitPlatformAndroid)",
		"stack.setAccountPro(accountPro)",
		"readings.request()",
	)
	if n := strings.Count(model, "stack.snapshot"); n != 1 {
		t.Errorf("the stack's snapshot is read in %d places, want the reading alone", n)
	}
	pillStackContainsAll(t, "setAccountPro", pillStackBlock(t, model, "val setAccountPro: (Boolean) -> Unit = {"),
		"accountPro = pro",
		"pillStackVc?.setAccountPro(pro)",
	)
	closing := pillStackBlock(t, model, "private fun closeConnectViewController(")
	pillStackContainsInOrder(t, "closeConnectViewController", closing,
		"val closingPillStack = if (connectVc === vc) pillStackVc else null",
		"connectCommands.afterCommands {",
		"closingSubs.forEach { sub -> sub.close() }",
		"closingPillStack?.let { device.closeConnectPillStackViewController(it) }",
		"vc.stop()",
		"device.closeViewController(vc)",
	)
	pillStackContainsAll(t, "closeConnectViewController", closing,
		"pillStackVc = null",
		"pillStackReadings?.close()",
	)
	pillStackContainsNone(t, "closeConnectViewController", closing, "_pillStack.value")
	pillStackContainsAll(t, "setupDevice", pillStackBlock(t, model, "private fun setupDevice("),
		"_pillStack.value = ConnectPillStackUi.None",
	)

	// the screen tells it the plan the screens show (JwtManager.isPro)
	screen := pillStackKotlin(t, "ui/connect/ConnectScreen.kt")
	pillStackContainsAll(t, "ConnectScreen", screen,
		"LaunchedEffect(isPro) {",
		"connectViewModel.setAccountPro(isPro)",
	)
}

// A tap on the mode pill asks the sdk for the window type and applies it
// through the drawer's own setter, as a choice there would be: the drawer's
// profile build stays the one place the profile is written.
func TestPillStackToggleGoesThroughTheDrawer(t *testing.T) {
	model := pillStackKotlin(t, "ui/connect/ConnectViewModel.kt")
	pillStackContainsAll(t, "toggleConnectMode", pillStackBlock(t, model, "val toggleConnectMode: () -> Unit = {"),
		"val windowType = pillStackVc?.toggleMode().orEmpty()",
		"WindowType.entries.firstOrNull { it.sdkWindowType == windowType }?.let { setSelectedWindowType(it) }",
	)
	if n := strings.Count(model, "deviceManager.performanceProfile ="); n != 1 {
		t.Errorf("the view model writes the profile in %d places, want the drawer's one", n)
	}
	screen := pillStackKotlin(t, "ui/connect/ConnectScreen.kt")
	pillStackContainsAll(t, "ConnectScreen", screen, "toggleMode = connectViewModel.toggleConnectMode,")
}

// The stack draws each pill of the snapshot that is visible, in list order, by
// its tone, and decides nothing of its own: no plan, mode, connection status,
// post-quantum or kill switch is read where it draws. The mode pill is one
// button at least 44 dp tall; every pill has square corners.
func TestPillStackDrawsTheSnapshot(t *testing.T) {
	source := pillStackKotlin(t, "ui/connect/ConnectPillStack.kt")
	stack := pillStackBlock(t, source, "internal fun ConnectPillStack(")
	pillStackContainsAll(t, "ConnectPillStack", stack,
		"stack.pills.forEach { pill ->",
		"visible = pill.visible && !hidden,",
		"Box(modifier = Modifier.padding(bottom = PillStackGap)) {",
		"Sdk.ConnectPillToneControl -> ConnectModePill(drawn, toggleMode)",
		"Sdk.ConnectPillToneStatus -> ConnectStatusPill(drawn)",
		"Sdk.ConnectPillToneNotice -> ConnectNoticePill(drawn)",
	)
	pillStackContainsAll(t, "the stack's gap", source, "internal val PillStackGap = 6.dp")
	for _, rule := range []string{
		"isPro", "accountPro", "windowType", "WindowType", "connectStatus", "ConnectStatus",
		"postQuantumEncryption", "routeLocal", "killSwitch", "displayConnectStatus",
	} {
		if regexp.MustCompile(`\b` + rule + `\b`).MatchString(source) {
			t.Errorf("the pill stack reads %s: the sdk decides what it shows", rule)
		}
	}

	mode := pillStackBlock(t, source, "private fun ConnectModePill(")
	pillStackContainsAll(t, "ConnectModePill", mode,
		".background(MainTintedBackgroundBase)",
		".border(1.dp, hairline)",
		".clickable(enabled = pill.tappable, role = Role.Button, onClick = toggleMode)",
		".clearAndSetSemantics { contentDescription = description }",
		".heightIn(min = 44.dp)",
		".padding(horizontal = 12.dp),",
		"horizontalArrangement = Arrangement.spacedBy(8.dp),",
		"val description = connectPillString(pill.accessibilityLabelKey)",
		"ConnectPillIcon(iconId = pill.iconId, color = iconColor, size = 18.dp)",
		"style = ConnectPillLabelStyle,",
		"style = ConnectPillTagStyle,",
		".padding(start = 8.dp),",
		"ConnectPillIcon(iconId = pill.trailingIconId, color = muted, size = 14.dp)",
		"Sdk.ConnectPillIconQuality -> Pink",
		"Sdk.ConnectPillIconSpeed -> StatusGreen",
	)
	// the semantics the button keeps are left of the clear: the click's
	clickAt := strings.Index(mode, ".clickable(")
	clearAt := strings.Index(mode, ".clearAndSetSemantics")
	if clickAt < 0 || clearAt < clickAt {
		t.Errorf("the mode pill's click (%d) is not before its semantics' clear (%d)", clickAt, clearAt)
	}

	status := pillStackBlock(t, source, "private fun ConnectStatusPill(")
	pillStackContainsAll(t, "ConnectStatusPill", status,
		".clearAndSetSemantics { contentDescription = description }",
		".background(MainTintedBackgroundBase)",
		".border(1.dp, MainBorderBase)",
		".heightIn(min = 32.dp)",
		".padding(horizontal = 12.dp),",
		"horizontalArrangement = Arrangement.spacedBy(6.dp),",
		"ConnectPillIcon(iconId = pill.iconId, color = muted, size = 14.dp)",
		"style = ConnectPillStatusStyle,",
		"color = muted,",
	)
	pillStackContainsNone(t, "ConnectStatusPill", status, "clickable", "onClick")

	for name, pill := range map[string]string{"ConnectModePill": mode, "ConnectStatusPill": status} {
		pillStackContainsNone(t, name, pill, "Shape", ".clip(", "shape =")
	}
	pillStackContainsAll(t, "the styles", source,
		"private val ConnectPillLabelStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)",
		"private val ConnectPillTagStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)",
		"private val ConnectPillStatusStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal)",
		"private val ConnectPillToastStyle = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)",
	)
	// an icon for each of the sdk's ids
	pillStackContainsAll(t, "connectPillIcon", pillStackBlock(t, source, "internal fun connectPillIcon("),
		"Sdk.ConnectPillIconQuality -> QualityIconPaths",
		"Sdk.ConnectPillIconSpeed -> SpeedIconPaths",
		"Sdk.ConnectPillIconSwap -> SwapIconPaths",
		"Sdk.ConnectPillIconPostQuantum -> PostQuantumIconPaths",
	)
}

// The toast shows while the snapshot names one, at the foot of the connect
// screen in every arrangement, and TalkBack announces it: a polite live region
// that stays in place while its words come and go.
func TestPillStackToastIsALiveRegion(t *testing.T) {
	source := pillStackKotlin(t, "ui/connect/ConnectPillStack.kt")
	toast := pillStackBlock(t, source, "internal fun ConnectPillToast(")
	pillStackContainsAll(t, "ConnectPillToast", toast,
		"val visible = stack.toastKey.isNotEmpty()",
		".semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },",
		"visible = visible,",
		".padding(horizontal = 20.dp, vertical = 12.dp)",
		".background(inverse.tintedBackground, RoundedCornerShape(14.dp))",
		".padding(horizontal = 14.dp, vertical = 12.dp),",
		"style = ConnectPillToastStyle,",
		"color = inverse.textPrimary,",
		"val inverse = if (URTheme.colors.isDark) LightURColors else DarkURColors",
	)
	// the live region is outside the visibility, so it is there to announce
	region := strings.Index(toast, "liveRegion")
	visibility := strings.Index(toast, "AnimatedVisibility(")
	if region < 0 || visibility < region {
		t.Errorf("the toast's live region (%d) is not around its visibility (%d)", region, visibility)
	}

	screen := pillStackKotlin(t, "ui/connect/ConnectScreen.kt")
	if n := strings.Count(screen, "ConnectPillToast("); n != 3 {
		t.Errorf("the connect screen draws the toast %d times, want once in each of its 3 arrangements", n)
	}
	if n := strings.Count(screen, "modifier = Modifier.align(Alignment.BottomCenter),"); n < 3 {
		t.Errorf("the toast sits at the foot in %d arrangements, want 3", n)
	}
}

// Every key the stack looks up is the catalog's string of the same name, in
// English and every language the app ships, and the stack looks up every key
// the sdk names on Android.
func TestPillStackStringsAreTheCatalogs(t *testing.T) {
	source := pillStackKotlin(t, "ui/connect/ConnectPillStack.kt")
	ids := pillStackBlock(t, source, "internal fun connectPillStringId(")
	pairs := regexp.MustCompile(`"(\w+)" -> R\.string\.(\w+)`).FindAllStringSubmatch(ids, -1)
	keys := map[string]bool{}
	for _, pair := range pairs {
		if pair[1] != pair[2] {
			t.Errorf("the key %s reads R.string.%s", pair[1], pair[2])
		}
		keys[pair[1]] = true
	}
	// the sdk's keys on Android (connect_pill_stack_view_controller.go): the
	// system stop names Android there, so the outside-app words are not looked up
	for _, key := range []string{
		"connect_pill_quality", "connect_pill_speed", "window_type_auto",
		"connect_pill_auto_accessibility", "connect_pill_speed_accessibility",
		"connect_pill_post_quantum", "connect_pill_toast_speed", "connect_pill_toast_auto",
		"kill_switch_notice", "system_stop_notice",
	} {
		if !keys[key] {
			t.Errorf("the stack does not look up %s", key)
		}
	}
	if len(keys) != 10 {
		t.Errorf("the stack looks up %d keys, want the sdk's 10", len(keys))
	}

	root := pillStackRoot(t)
	catalogs, err := filepath.Glob(filepath.Join(root, "app/app/src/main/res/values*/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	if len(catalogs) < 10 {
		t.Fatalf("CONTROL FAILED: %d catalogs", len(catalogs))
	}
	for _, path := range catalogs {
		data, err := os.ReadFile(path)
		if err != nil {
			t.Fatal(err)
		}
		rel, _ := filepath.Rel(root, path)
		for key := range keys {
			if !strings.Contains(string(data), `<string name="`+key+`">`) {
				t.Errorf("%s has no %s", rel, key)
			}
		}
	}
}
