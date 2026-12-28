package main

import (
	"encoding/xml"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"sort"
	"strings"
	"testing"
)

// What another app can start on Android (security inbox 122, owner
// 2026-12-17: "Lock it down"). QuickConnectActivity, the trampoline behind the
// launcher shortcuts, the widgets' button and the notifications' taps,
// connects, disconnects and toggles with no UI. It was exported with its
// QUICK_CONNECT, QUICK_DISCONNECT and QUICK_TOGGLE actions, so any installed
// app could switch the VPN off (or on) with one startActivity. It is not
// exported now: only the app starts it, by its class. The launcher starts a
// static shortcut as the app, and the widgets and notifications hold the
// app's PendingIntents. Automation apps such as Tasker lose the toggle.
//
// The hotspot proxy's devices links, the one link another app is meant to
// open, move to HotspotProxyLinkActivity, exported and view only.
//
// These read the manifests the release builds merge (src/debug and the test
// sources are not shipped) and the Kotlin, with its comments blanked so prose
// can't satisfy a check:
//   - the trampoline is not exported and declares no filter;
//   - every exported component is one this file allows, each with the guard
//     that keeps another app from acting through it;
//   - the shortcuts, widgets and notifications still reach the trampoline by
//     its class, with actions it handles;
//   - the trampoline toggles only for its toggle actions, and the exported
//     link activity never acts on the connection.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-exported-components_test.go

const (
	exportedAndroidNamespace = "http://schemas.android.com/apk/res/android"
	exportedPackage          = "com.bringyour.network"
	exportedSourceRoot       = "app/app/src"
	exportedKotlinRoot       = "app/app/src/main/java/com/bringyour/network"
)

func exportedRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func exportedRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(exportedRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// An element of a manifest: its tag, its android: attributes and its children.
type exportedElement struct {
	tag      string
	attrs    map[string]string
	children []*exportedElement
}

func (e *exportedElement) android(name string) string {
	return e.attrs[name]
}

func (e *exportedElement) all(tag string) []*exportedElement {
	var found []*exportedElement
	for _, child := range e.children {
		if child.tag == tag {
			found = append(found, child)
		}
		found = append(found, child.all(tag)...)
	}
	return found
}

func exportedParse(t *testing.T, rel string) *exportedElement {
	t.Helper()
	decoder := xml.NewDecoder(strings.NewReader(exportedRead(t, rel)))
	root := &exportedElement{tag: "#document"}
	stack := []*exportedElement{root}
	for {
		token, err := decoder.Token()
		if err == io.EOF {
			break
		}
		if err != nil {
			t.Fatalf("%s: %v", rel, err)
		}
		switch token := token.(type) {
		case xml.StartElement:
			element := &exportedElement{tag: token.Name.Local, attrs: map[string]string{}}
			for _, attr := range token.Attr {
				if attr.Name.Space == exportedAndroidNamespace {
					element.attrs[attr.Name.Local] = attr.Value
				}
			}
			parent := stack[len(stack)-1]
			parent.children = append(parent.children, element)
			stack = append(stack, element)
		case xml.EndElement:
			stack = stack[:len(stack)-1]
		}
	}
	return root
}

// The manifests a release build merges: every source set's but the debug
// build type's and the tests'.
func exportedShippedManifests(t *testing.T) []string {
	t.Helper()
	matches, err := filepath.Glob(filepath.Join(exportedRoot(t), exportedSourceRoot, "*", "AndroidManifest.xml"))
	if err != nil {
		t.Fatal(err)
	}
	var manifests []string
	for _, match := range matches {
		sourceSet := filepath.Base(filepath.Dir(match))
		if sourceSet == "debug" || strings.HasPrefix(sourceSet, "androidTest") || strings.HasPrefix(sourceSet, "test") {
			continue
		}
		rel, err := filepath.Rel(exportedRoot(t), match)
		if err != nil {
			t.Fatal(err)
		}
		manifests = append(manifests, rel)
	}
	sort.Strings(manifests)
	if !exportedContains(manifests, filepath.Join(exportedSourceRoot, "main", "AndroidManifest.xml")) {
		t.Fatalf("no main manifest among %v", manifests)
	}
	return manifests
}

func exportedContains(values []string, value string) bool {
	for _, v := range values {
		if v == value {
			return true
		}
	}
	return false
}

var exportedComponentTags = []string{"activity", "activity-alias", "receiver", "service", "provider"}

// A component another app can start: exported="true", or no exported
// attribute and an intent filter (the platform's default before Android 12).
func exportedIsExported(component *exportedElement) bool {
	switch component.android("exported") {
	case "true":
		return true
	case "false":
		return false
	}
	return len(component.all("intent-filter")) > 0
}

func exportedActions(component *exportedElement) []string {
	var actions []string
	for _, filter := range component.all("intent-filter") {
		for _, action := range filter.all("action") {
			actions = append(actions, action.android("name"))
		}
	}
	return actions
}

// The component the main manifest declares under name, nil if none.
func exportedDeclared(t *testing.T, name string) *exportedElement {
	t.Helper()
	manifest := exportedParse(t, filepath.Join(exportedSourceRoot, "main", "AndroidManifest.xml"))
	for _, tag := range exportedComponentTags {
		for _, component := range manifest.all(tag) {
			if component.android("name") == name {
				return component
			}
		}
	}
	return nil
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func exportedCode(source string) string {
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

func exportedKotlin(t *testing.T, name string) string {
	t.Helper()
	return exportedCode(exportedRead(t, filepath.Join(exportedKotlinRoot, name)))
}

// The "{...}" block that opens at the first "{" after marker.
func exportedBlock(t *testing.T, source string, marker string) string {
	t.Helper()
	at := strings.Index(source, marker)
	if at < 0 {
		t.Fatalf("no %q", marker)
	}
	open := strings.Index(source[at+len(marker):], "{")
	if open < 0 {
		t.Fatalf("no block after %q", marker)
	}
	open += at + len(marker)
	depth := 0
	for i := open; i < len(source); i++ {
		switch source[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return source[open : i+1]
			}
		}
	}
	t.Fatalf("the block after %q does not close", marker)
	return ""
}

// The trampoline connects, disconnects and toggles: only the app starts it.
func TestQuickConnectTrampolineIsNotExported(t *testing.T) {
	trampoline := exportedDeclared(t, ".QuickConnectActivity")
	if trampoline == nil {
		t.Fatal("the manifest declares no QuickConnectActivity")
	}
	if exported := trampoline.android("exported"); exported != "false" {
		t.Errorf("QuickConnectActivity is exported=%q: any app can connect, disconnect or toggle the VPN through it", exported)
	}
	if filters := trampoline.all("intent-filter"); len(filters) != 0 {
		t.Errorf("QuickConnectActivity declares %d intent filters: the app starts it by its class, and a filter only invites implicit starts", len(filters))
	}
}

// What another app may start, and what keeps it from acting through it.
type exportedAllowance struct {
	// the actions its filters may name; empty for a component no filter names
	actions []string
	// the permission the caller must hold, "" for none
	permission string
	// why another app starting it cannot change the VPN, the account or the settings
	reason string
}

// The system's widget broadcasts only draw a widget again or forget one; a tap
// starts the app's activities by class, and never runs in the receiver
// (TestTheWidgetsRunNoClickInTheirReceivers).
const exportedWidgetReason = "the system's widget broadcasts only draw or forget a widget"

var exportedAllowed = map[string]exportedAllowance{
	".LoginActivity": {
		actions: []string{
			"android.intent.action.MAIN",
			"android.intent.action.VIEW",
			"android.service.quicksettings.action.QS_TILE_PREFERENCES",
		},
		reason: "the launcher entry; its links open screens, answer a sign-in the app started, or sign in with an auth code (an account switch asks first)",
	},
	".HotspotProxyLinkActivity": {
		actions: []string{"android.intent.action.VIEW"},
		reason:  "the hotspot proxy's devices links only open a screen",
	},
	".widgets.DashboardWidgetReceiver":     {actions: []string{"android.appwidget.action.APPWIDGET_UPDATE"}, reason: exportedWidgetReason},
	".widgets.ProviderGlobeWidgetReceiver": {actions: []string{"android.appwidget.action.APPWIDGET_UPDATE"}, reason: exportedWidgetReason},
	".widgets.ContractsWidgetReceiver":     {actions: []string{"android.appwidget.action.APPWIDGET_UPDATE"}, reason: exportedWidgetReason},
	".widgets.OverviewWidgetReceiver":      {actions: []string{"android.appwidget.action.APPWIDGET_UPDATE"}, reason: exportedWidgetReason},
	".widgets.CoverWidgetReceiver":         {actions: []string{"android.appwidget.action.APPWIDGET_UPDATE"}, reason: exportedWidgetReason},
	".MainService": {
		actions:    []string{"android.net.VpnService"},
		permission: "android.permission.BIND_VPN_SERVICE",
		reason:     "only the system binds the VPN service",
	},
	".QuickConnectTileService": {
		actions:    []string{"android.service.quicksettings.action.QS_TILE"},
		permission: "android.permission.BIND_QUICK_SETTINGS_TILE",
		reason:     "only the system binds the tile",
	},
	".sidecar.SidecarConnectRedirectActivity": {
		actions: []string{"android.intent.action.VIEW"},
		reason: "the browser hands back the link that ends a sign-in to another service by the app's own scheme (RFC 8252 section 7.1), so it must be exported; " +
			"it only answers the page that waits for that very address, whose state the sidecar compares, and any other link opens the app as the launcher does",
	},
	".autofill.BurnerAutofillService": {
		actions:    []string{"android.service.autofill.AutofillService"},
		permission: "android.permission.BIND_AUTOFILL_SERVICE",
		reason:     "only the system binds the autofill service, and only one that the person chose in its settings",
	},
	".credential.BurnerCredentialService": {
		actions:    []string{"android.service.credentials.CredentialProviderService"},
		permission: "android.permission.BIND_CREDENTIAL_PROVIDER_SERVICE",
		reason:     "only the system binds the credential provider, and only one that the person chose in its settings",
	},
	".StartReceiver": {
		actions: []string{
			"android.intent.action.LOCKED_BOOT_COMPLETED",
			"android.intent.action.BOOT_COMPLETED",
			"android.intent.action.MY_PACKAGE_REPLACED",
			"android.intent.action.MY_PACKAGE_UNSUSPENDED",
		},
		reason: "protected broadcasts only the system sends; it restores the user's own state",
	},
}

// Every exported component is one allowed above, with only its actions and
// its permission. A new exported component fails here until it is reviewed.
func TestOnlyTheAllowedComponentsAreExported(t *testing.T) {
	seen := map[string]bool{}
	for _, manifest := range exportedShippedManifests(t) {
		root := exportedParse(t, manifest)
		for _, tag := range exportedComponentTags {
			for _, component := range root.all(tag) {
				if !exportedIsExported(component) {
					continue
				}
				name := component.android("name")
				allowance, ok := exportedAllowed[name]
				if !ok {
					t.Errorf("%s: <%s %s> is exported and is not one another app may start (actions %v)", manifest, tag, name, exportedActions(component))
					continue
				}
				seen[name] = true
				for _, action := range exportedActions(component) {
					if !exportedContains(allowance.actions, action) {
						t.Errorf("%s: %s takes %s, beyond what it is allowed (%s)", manifest, name, action, allowance.reason)
					}
				}
				if permission := component.android("permission"); permission != allowance.permission {
					t.Errorf("%s: %s asks for permission %q, want %q (%s)", manifest, name, permission, allowance.permission, allowance.reason)
				}
			}
		}
	}
	for _, name := range []string{
		".LoginActivity", ".HotspotProxyLinkActivity", ".MainService", ".QuickConnectTileService",
		".sidecar.SidecarConnectRedirectActivity", ".autofill.BurnerAutofillService", ".credential.BurnerCredentialService",
	} {
		if !seen[name] {
			t.Errorf("%s is not exported: the system or other apps can no longer reach it", name)
		}
	}
}

// The link that ends a sign-in to another service comes back by the app's own
// scheme, or by the one ChatGPT's return has in every app, and by no other: a
// web address or "ur:" would hand it links that are not a sign-in's.
func TestTheConnectRedirectTakesOnlyTheAppsOwnSchemes(t *testing.T) {
	redirect := exportedDeclared(t, ".sidecar.SidecarConnectRedirectActivity")
	if redirect == nil {
		t.Fatal("the manifest declares no SidecarConnectRedirectActivity: a sign-in to another service cannot end")
	}
	filters := redirect.all("intent-filter")
	if len(filters) != 1 {
		t.Fatalf("SidecarConnectRedirectActivity has %d intent filters, want 1", len(filters))
	}
	schemes := []string{}
	for _, data := range filters[0].all("data") {
		if len(data.attrs) != 1 {
			t.Errorf("SidecarConnectRedirectActivity's data is %v, want a scheme alone", data.attrs)
		}
		schemes = append(schemes, data.android("scheme"))
	}
	if len(schemes) != 2 || schemes[0] != "${applicationId}" || schemes[1] != "network.ur" {
		t.Errorf("SidecarConnectRedirectActivity takes the schemes %q, want the app's own and network.ur only", schemes)
	}
	if page := exportedDeclared(t, ".sidecar.SidecarConnectActivity"); page == nil || page.android("exported") != "false" {
		t.Error("SidecarConnectActivity, which opens the sign-in's page, is not kept to the app")
	}
}

// What another app sends to the redirect answers a sign-in only while one
// waits for that very address, and does nothing else but open the app: no
// extra or action is read, and the VPN is not reached.
func TestTheConnectRedirectOnlyAnswersTheSignInThatWaits(t *testing.T) {
	code := exportedKotlin(t, "sidecar/SidecarConnectPages.kt")
	entry := strings.Join(strings.Fields(exportedBlock(t, code, "class SidecarConnectRedirectActivity : Activity()")), " ")
	const want = "{ override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState) " +
		"if (intent?.data?.let { SidecarConnectPages.cameBack(this, it) } != true) { " +
		"packageManager.getLaunchIntentForPackage(packageName)?.let(::startActivity) } finish() } }"
	if entry != want {
		t.Errorf("SidecarConnectRedirectActivity does more than hand its link on or open the app:\n%s", entry)
	}
	cameBack := strings.Join(strings.Fields(exportedBlock(t, code,
		"fun cameBack(context: Context, link: Uri, takeCloudLink: (String) -> Boolean = { cloudLinkOf(context, it) }): Boolean")), " ")
	last := 0
	for _, step := range []string{
		"val page = waiting?.takeIf { isRedirect(link, it.redirect) }",
		"if (page == null) {",
		"return taken }",
		"page.answer.complete(link.toString())",
	} {
		at := strings.Index(cameBack[last:], step)
		if at < 0 {
			t.Fatalf("cameBack lacks %q in its order: a link that no sign-in waits for could answer one", step)
		}
		last += at + len(step)
	}
	if !strings.Contains(strings.Join(strings.Fields(code), " "),
		"internal fun isRedirect(link: Uri, redirect: Uri): Boolean = link.scheme == redirect.scheme && link.authority == redirect.authority && link.path == redirect.path") {
		t.Error("isRedirect does not compare the link's scheme, authority and path with the sign-in's own")
	}
	for _, forbidden := range []string{
		"QuickConnect", "connectEnabled", "setConnectLocation", "getStringExtra(", "getBooleanExtra(", "getExtras(", ".extras",
	} {
		if strings.Contains(code, forbidden) {
			t.Errorf("SidecarConnectPages has %q: the exported entry must only end a sign-in", forbidden)
		}
	}
}

// Burner's two services are the system's to bind, and there only while the
// sidecar is open for the account: the manifest has them off, and the one
// switch follows the gate.
func TestBurnersSystemServicesAreOffUntilTheGateOpens(t *testing.T) {
	for _, name := range []string{".autofill.BurnerAutofillService", ".credential.BurnerCredentialService"} {
		service := exportedDeclared(t, name)
		if service == nil {
			t.Errorf("the manifest declares no %s", name)
			continue
		}
		if enabled := service.android("enabled"); enabled != "false" {
			t.Errorf("%s is enabled=%q in the manifest: a build whose gate stays closed offers it", name, enabled)
		}
	}
	code := strings.Join(strings.Fields(exportedKotlin(t, "autofill/AutofillServiceSwitch.kt")), " ")
	for _, step := range []string{
		"scope.launch { gate.open.collect { open -> setEnabled(open) } }",
		"setComponent(ComponentName(context, BurnerAutofillService::class.java), enabled)",
		"setComponent(ComponentName(context, BurnerCredentialService::class.java), enabled)",
		"val state = if (enabled) { PackageManager.COMPONENT_ENABLED_STATE_ENABLED } else { PackageManager.COMPONENT_ENABLED_STATE_DEFAULT }",
	} {
		if !strings.Contains(code, step) {
			t.Errorf("AutofillServiceSwitch lacks %q", step)
		}
	}
	if calls := strings.Count(code, "setEnabled("); calls != 2 {
		t.Errorf("AutofillServiceSwitch sets the services in %d places, not only as the gate changes", calls-1)
	}
}

// The exported link activity takes only the hotspot proxy's devices links.
func TestTheHotspotProxyLinkActivityTakesOnlyItsLinks(t *testing.T) {
	link := exportedDeclared(t, ".HotspotProxyLinkActivity")
	if link == nil {
		t.Fatal("the manifest declares no HotspotProxyLinkActivity: another app's hotspot proxy link has nowhere to go")
	}
	filters := link.all("intent-filter")
	if len(filters) != 1 {
		t.Fatalf("HotspotProxyLinkActivity has %d intent filters, want 1", len(filters))
	}
	var datas []string
	for _, data := range filters[0].all("data") {
		datas = append(datas, data.android("scheme")+"://"+data.android("host"))
	}
	if len(datas) != 1 || datas[0] != "urnetwork://hotspot-proxy" {
		t.Errorf("HotspotProxyLinkActivity takes %v, want urnetwork://hotspot-proxy only", datas)
	}
}

// The exported link activity opens a screen and never acts on the
// connection, whatever action or extra another app sends.
func TestTheExportedLinkActivityNeverActs(t *testing.T) {
	code := exportedKotlin(t, "HotspotProxyLinkActivity.kt")
	for _, forbidden := range []string{
		"QuickConnect.toggle(", "QuickConnect.setConnected(", "connectEnabled", "setConnectLocation",
		"EXTRA_ACTION", "getStringExtra(", "getBooleanExtra(", "getExtras(", ".extras",
	} {
		if strings.Contains(code, forbidden) {
			t.Errorf("HotspotProxyLinkActivity's code has %q: the exported entry must only open a screen", forbidden)
		}
	}
	deliver := exportedBlock(t, code, "fun deliver(app: MainApplication, link: String?)")
	for _, step := range []string{"Sdk.parseHotspotProxyDevicesLink(link) != null", "HotspotProxyLinks.deliver(link)", "app.widgetRoute.value = QuickConnectActivity.ROUTE_HOTSPOT_PROXY"} {
		if !strings.Contains(deliver, step) {
			t.Errorf("deliver lacks %q", step)
		}
	}
	open := exportedBlock(t, code, "private fun openLink(app: MainApplication)")
	if !strings.Contains(open, "ActivityStart.handOff(") || !strings.Contains(open, "QuickConnect.launchAppIntent(this)") {
		t.Error("openLink does not hand the user to the app through the guard")
	}
}

// The trampoline acts only for the actions the app sends: connect,
// disconnect, toggle. Any other request only opens the app.
func TestTheTrampolineTogglesOnlyForItsToggleActions(t *testing.T) {
	code := exportedKotlin(t, "QuickConnectActivity.kt")
	request := exportedBlock(t, code, "private fun handleRequest(app: MainApplication)")
	when := exportedBlock(t, request, "when (action)")
	branches := map[string]string{}
	for _, line := range strings.Split(strings.Trim(when, "{}"), "\n") {
		line = strings.TrimSpace(line)
		if line == "" {
			continue
		}
		arrow := strings.Index(line, "->")
		if arrow < 0 {
			t.Fatalf("a when branch without ->: %q", line)
		}
		branches[strings.TrimSpace(line[:arrow])] = strings.TrimSpace(line[arrow+2:])
	}
	if got := branches["else"]; got != "openApp()" {
		t.Errorf("a request the trampoline does not know runs %q, want openApp(): it must never toggle", got)
	}
	for condition, branch := range branches {
		if strings.Contains(branch, "QuickConnect.toggle(") && condition != "ACTION_TOGGLE, ACTION_UNLOCK_TOGGLE" {
			t.Errorf("the trampoline toggles for %q", condition)
		}
	}
	if !strings.Contains(branches["ACTION_CONNECT"], "connect = true") || !strings.Contains(branches["ACTION_DISCONNECT"], "connect = false") {
		t.Errorf("connect and disconnect branches changed: %v", branches)
	}
	view := exportedBlock(t, request, "if (action == Intent.ACTION_VIEW)")
	if strings.Contains(view, "QuickConnect.") && !strings.Contains(view, "QuickConnect.launchAppIntent") {
		t.Errorf("a link reaches the connection: %s", view)
	}
}

// Our own starts still resolve: the launcher shortcuts name the trampoline by
// package and class with actions it handles, and every source that sends it a
// request starts it by its class.
func TestOurQuickActionsStillReachTheTrampoline(t *testing.T) {
	if exportedDeclared(t, ".QuickConnectActivity") == nil {
		t.Fatal("the manifest declares no QuickConnectActivity")
	}
	gradle := exportedRead(t, "app/app/build.gradle")
	if !regexp.MustCompile(`applicationId "` + regexp.QuoteMeta(exportedPackage) + `"`).MatchString(gradle) {
		t.Fatalf("the default applicationId is not %s", exportedPackage)
	}
	if regexp.MustCompile(`applicationIdSuffix`).MatchString(gradle) {
		t.Error("a build adds an applicationId suffix: the static shortcuts' targetPackage would name another app")
	}
	for _, id := range regexp.MustCompile(`applicationId '([^']+)'`).FindAllStringSubmatch(gradle, -1) {
		if id[1] != exportedPackage {
			t.Errorf("a flavor's applicationId is %s: the static shortcuts name %s", id[1], exportedPackage)
		}
	}

	trampoline := exportedKotlin(t, "QuickConnectActivity.kt")
	constants := map[string]string{}
	for _, match := range regexp.MustCompile(`const val (ACTION_\w+) = "([^"]+)"`).FindAllStringSubmatch(trampoline, -1) {
		constants[match[2]] = match[1]
	}
	request := exportedBlock(t, trampoline, "private fun handleRequest(app: MainApplication)")

	shortcuts := exportedParse(t, filepath.Join(exportedSourceRoot, "main", "res", "xml", "shortcuts.xml"))
	intents := shortcuts.all("intent")
	if len(intents) != 2 {
		t.Fatalf("%d shortcut intents, want Connect and Disconnect", len(intents))
	}
	for _, intent := range intents {
		if got := intent.android("targetPackage"); got != exportedPackage {
			t.Errorf("a shortcut targets package %q, want %s", got, exportedPackage)
		}
		if got := intent.android("targetClass"); got != exportedPackage+".QuickConnectActivity" {
			t.Errorf("a shortcut targets class %q, want the trampoline", got)
		}
		action := intent.android("action")
		constant, ok := constants[action]
		if !ok {
			t.Errorf("a shortcut sends %q, which the trampoline does not define", action)
			continue
		}
		if !strings.Contains(request, constant+" ->") {
			t.Errorf("the trampoline does not handle the shortcut's %s", constant)
		}
	}

	// every source that sends the trampoline a request starts it by its class
	starts := 0
	err := filepath.Walk(filepath.Join(exportedRoot(t), exportedSourceRoot), func(path string, info os.FileInfo, err error) error {
		if err != nil {
			return err
		}
		if info.IsDir() || !strings.HasSuffix(path, ".kt") {
			return nil
		}
		rel, _ := filepath.Rel(exportedRoot(t), path)
		if strings.Contains(rel, "/src/test") || strings.HasSuffix(rel, "/QuickConnectActivity.kt") {
			return nil
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		code := exportedCode(string(data))
		requests := regexp.MustCompile(`QuickConnectActivity\.(ACTION_[A-Z_]+|ACTION_PARAMETER)`).FindAllString(code, -1)
		if len(requests) == 0 {
			return nil
		}
		if !strings.Contains(code, "QuickConnectActivity::class.java") {
			t.Errorf("%s sends the trampoline %v without naming its class", rel, requests)
		}
		if regexp.MustCompile(`Intent\(\s*QuickConnectActivity\.ACTION_\w+\s*\)`).MatchString(code) && !strings.Contains(code, "setClassName(") {
			t.Errorf("%s builds an implicit intent for the trampoline", rel)
		}
		starts++
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if starts == 0 {
		t.Error("no source starts the trampoline")
	}
	for _, literal := range []string{`"com.bringyour.network.action.QUICK_`} {
		err := filepath.Walk(filepath.Join(exportedRoot(t), exportedSourceRoot), func(path string, info os.FileInfo, err error) error {
			if err != nil || info.IsDir() || !strings.HasSuffix(path, ".kt") || strings.HasSuffix(path, "/QuickConnectActivity.kt") {
				return err
			}
			data, err := os.ReadFile(path)
			if err != nil {
				return err
			}
			if strings.Contains(exportedCode(string(data)), literal) {
				rel, _ := filepath.Rel(exportedRoot(t), path)
				t.Errorf("%s spells a quick action out instead of the trampoline's constant", rel)
			}
			return nil
		})
		if err != nil {
			t.Fatal(err)
		}
	}
}

// A widget tap starts one of the app's activities (actionStartActivity with
// its class). A Glance lambda click (clickable { }, onClick = { }) or a
// broadcast action runs in the widget's receiver, which is exported for the
// system's widget broadcasts: another app could send it the click.
func TestTheWidgetsRunNoClickInTheirReceivers(t *testing.T) {
	matches, err := filepath.Glob(filepath.Join(exportedRoot(t), exportedKotlinRoot, "widgets", "*.kt"))
	if err != nil {
		t.Fatal(err)
	}
	if len(matches) == 0 {
		t.Fatal("no widget sources")
	}
	lambda := regexp.MustCompile(`clickable\s*\{|clickable\(\s*\{|clickable\(\s*onClick\s*=\s*\{|onClick\s*=\s*\{|actionSendBroadcast|actionStartService|actionRunCallback`)
	for _, match := range matches {
		data, err := os.ReadFile(match)
		if err != nil {
			t.Fatal(err)
		}
		if found := lambda.FindString(exportedCode(string(data))); found != "" {
			t.Errorf("%s: %q runs a widget click outside the app's activities", filepath.Base(match), found)
		}
	}
}

// The boot receiver is exported for the system's broadcasts, which no other
// app may send. It acts only on those and restores the user's own state.
func TestTheStartReceiverActsOnlyOnTheSystemsBroadcasts(t *testing.T) {
	code := exportedKotlin(t, "StartReceiver.kt")
	receive := exportedBlock(t, code, "override fun onReceive(context: Context, intent: Intent)")
	when := exportedBlock(t, receive, "when (intent.action)")
	if strings.Contains(when, "else ->") {
		t.Error("StartReceiver acts on an action it does not name")
	}
	for _, action := range []string{"Intent.ACTION_LOCKED_BOOT_COMPLETED", "Intent.ACTION_BOOT_COMPLETED", "Intent.ACTION_MY_PACKAGE_REPLACED", "Intent.ACTION_MY_PACKAGE_UNSUSPENDED"} {
		if !strings.Contains(when, action) {
			t.Errorf("StartReceiver does not name %s", action)
		}
	}
	for _, forbidden := range []string{"QuickConnect.", "connectEnabled = true", "setConnected("} {
		if strings.Contains(receive, forbidden) {
			t.Errorf("StartReceiver has %q: a boot restores the user's state, it never decides one", forbidden)
		}
	}
}
