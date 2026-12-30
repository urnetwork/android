package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"sort"
	"strings"
	"testing"
)

// The connect drawer's Advanced row and its editor on Android (owner,
// 2026-12-07: "All the mocks look good. Go ahead and fully implement on all
// apps"; Drawer.dc.html and AdvancedEditor.dc.html).
//
// The advanced provider settings are the sdk's (sdk
// advanced_provider_settings.go: LocalState's getters and setters, their
// bounds and clamping, the summary that decides the chips, the change
// listener, BuildPerformanceProfile and IsFixedIpPerformanceProfile). The app
// holds no rule of its own: it shows what the sdk reads and sends each change
// to it. These read the Kotlin, which can't run here, with its comments
// blanked so prose can't satisfy a check:
//   - the row sits under the drawer's provider controls and shows a chip per
//     summary item in the sdk's order, with the localizations' words;
//   - the editor has the mock's sections in order, Fixed IP's backup only
//     with Fixed IP on, Reset to defaults and Done; without Pro, turning on
//     an exit type opens the app's upgrade screen;
//   - every value goes through the sdk, off the main thread and in order;
//   - the connection's profile is the sdk's, built again on every change;
//   - every string it shows is in every locale's catalog.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-advanced-settings_test.go

const advancedSourceRoot = "app/app/src/main/java/com/bringyour/network"

func advancedRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func advancedRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(advancedRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked, outside string literals. Line breaks
// are kept.
func advancedCode(source string) string {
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

func advancedKotlin(t *testing.T, name string) string {
	t.Helper()
	return advancedCode(advancedRead(t, filepath.Join(advancedSourceRoot, name)))
}

// The index of the "}" that closes the first "{" at or after from.
func advancedBlockEnd(t *testing.T, source string, from int) int {
	t.Helper()
	open := strings.Index(source[from:], "{")
	if open < 0 {
		t.Fatalf("no block after %d", from)
	}
	depth := 0
	for i := from + open; i < len(source); i++ {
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
	t.Fatalf("the block after %d does not close", from)
	return 0
}

// A function, from its declaration to the "}" that closes its body, past its
// parameters (whose default lambdas are skipped).
func advancedFunction(t *testing.T, source string, declaration string) string {
	t.Helper()
	at := strings.Index(source, declaration)
	if at < 0 {
		t.Fatalf("no %q", declaration)
	}
	parens := 0
	end := at + len(declaration) - 1
	for i := end; i < len(source); i++ {
		if source[i] == '(' {
			parens++
		} else if source[i] == ')' {
			parens--
			if parens == 0 {
				end = i
				break
			}
		}
	}
	return source[at : advancedBlockEnd(t, source, end)+1]
}

// Whether source has name as a whole name: not inside a longer identifier
// (loadCarriers is not in reloadCarriers).
func advancedHasName(source string, name string) bool {
	pattern := regexp.QuoteMeta(name)
	if regexp.MustCompile(`^\w`).MatchString(name) {
		pattern = `(^|[^\w])` + pattern
	}
	if regexp.MustCompile(`\w$`).MatchString(name) {
		pattern += `($|[^\w])`
	}
	return regexp.MustCompile(pattern).MatchString(source)
}

func advancedContainsInOrder(t *testing.T, what string, source string, lines ...string) {
	t.Helper()
	last := 0
	for _, line := range lines {
		at := strings.Index(source[last:], line)
		if at < 0 {
			if strings.Contains(source, line) {
				t.Errorf("%s has %q out of order", what, line)
			} else {
				t.Errorf("%s lost %q", what, line)
			}
			continue
		}
		last += at + len(line)
	}
}

// The row is the last of the drawer's provider controls, after strong
// anonymization, in both of the drawer's arrangements.
func TestAdvancedRowIsUnderTheDrawersControls(t *testing.T) {
	actions := advancedKotlin(t, "ui/connect/ConnectActions.kt")
	options := advancedFunction(t, actions, "internal fun ConnectOptions(")
	advancedContainsInOrder(t, "ConnectOptions", options,
		"advanced: @Composable () -> Unit = {},",
		"URSegmented(",
		"R.string.fixed_ip",
		"R.string.strong_anonymization",
		"advanced()",
	)
	screen := advancedKotlin(t, "ui/connect/ConnectScreen.kt")
	for name, source := range map[string]string{"ConnectActions.kt": actions, "ConnectScreen.kt": screen} {
		calls := strings.Count(source, "ConnectOptions(") - strings.Count(source, "fun ConnectOptions(")
		if calls != strings.Count(source, "AdvancedSettingsRow(") {
			t.Errorf("%s draws the options without the Advanced row", name)
		}
	}
	advancedContainsInOrder(t, "the drawer's options", actions,
		"advanced = {",
		"AdvancedSettingsRow(",
		"navController = navController,",
		"isPro = currentPlan == Plan.Supporter,",
	)
	advancedContainsInOrder(t, "the stacked pane's options", screen,
		"advanced = {",
		"AdvancedSettingsRow(",
		"navController = navController,",
		"isPro = isPro,",
	)
}

// The row: "Advanced", the summary's chips in its order, a chevron; a tap
// opens the editor. A chip's words are the localizations' for its kind, and
// a kind the app does not know shows none. The chips are the panel
// snapshot's (the sdk's AdvancedSettingsViewController), which the row holds
// open.
func TestAdvancedRowChips(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	row := advancedFunction(t, ui, "fun AdvancedSettingsRow(")
	advancedContainsInOrder(t, "AdvancedSettingsRow", row,
		"viewModel.openPanel()",
		"onDispose { viewModel.closePanel() }",
		"val chipTexts = viewModel.snapshot?.chips.orEmpty().mapNotNull { advancedChipText(it) }",
		"HorizontalDivider(color = MainBorderBase)",
		".clickable { editorOpen = true }",
		"stringResource(id = R.string.advanced)",
		"FlowRow(",
		"chipTexts.forEach { text -> AdvancedChip(text) }",
		"if (viewModel.snapshot?.exitFilterStatus == Sdk.ExitFilterStatusNoLocationSupply) {",
		"AdvancedStatus(stringResource(id = R.string.advanced_no_location_supply))",
		"Icons.AutoMirrored.Filled.KeyboardArrowRight",
		"if (editorOpen) {",
		"AdvancedSettingsSheet(",
	)
	chip := advancedFunction(t, ui, "private fun advancedChipText(")
	for _, line := range []string{
		"Sdk.AdvancedSummaryKindProviders ->",
		"if (chip.minProviders == chip.maxProviders) {",
		"pluralStringResource(id = R.plurals.widget_provider_count, count = chip.minProviders, chip.minProviders)",
		"stringResource(id = R.string.advanced_chip_providers, chip.minProviders, chip.maxProviders)",
		"Sdk.AdvancedSummaryKindResidentialOnly -> stringResource(id = R.string.advanced_chip_residential_only)",
		"Sdk.AdvancedSummaryKindUniqueIp -> stringResource(id = R.string.advanced_unique_ip)",
		"Sdk.AdvancedSummaryKindCarrier -> stringResource(id = R.string.advanced_chip_carrier, chip.carrierName)",
		"pluralStringResource(id = R.plurals.advanced_chip_excluded_locations, count = chip.count, chip.count)",
		"Sdk.AdvancedSummaryKindFixedIpBackup -> stringResource(id = R.string.advanced_fixed_ip_backup)",
		"Sdk.AdvancedSummaryKindNearbyLocationsOff -> stringResource(id = R.string.advanced_chip_nearby_locations_off)",
		"Sdk.AdvancedSummaryKindPostQuantumOff -> stringResource(id = R.string.advanced_chip_post_quantum_off)",
		"else -> null",
	} {
		if !strings.Contains(chip, line) {
			t.Errorf("advancedChipText lost %q", line)
		}
	}
	// the chips are the sdk's summary, read whole: the app adds none of its own
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	read := advancedFunction(t, model, "fun advancedSummaryChips(")
	advancedContainsInOrder(t, "the summary's read", read,
		"for (i in 0 until (summary?.len() ?: 0L)) {",
		"val item = summary?.get(i) ?: continue",
		"kind = item.kind,",
		"return chips",
	)
	// the row's chips are the panel's, which the row holds open
}

// The editor: the mock's sections in order, then Reset to defaults and Done,
// all drawn from the panel's snapshot (the sdk's AdvancedSettingsViewController,
// open while the editor shows).
func TestAdvancedEditorSections(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	advancedContainsInOrder(t, "the editor", sheet,
		"val snapshot = viewModel.snapshot",
		"containerColor = SheetBackground,",
		"contentDescription = stringResource(id = R.string.close)",
		"stringResource(id = R.string.advanced)",
		"if (snapshot != null) {",
		"AdvancedProvidersSection(snapshot, viewModel)",
		"AdvancedExitTypeSection(",
		"AdvancedSpeedCheckSection(",
		"snapshot = snapshot,",
		"test = viewModel::testConnectedProviders,",
		"stop = viewModel::stopTest,",
		"removeSlow = viewModel::removeSlowProviders,",
		"removeProvider = viewModel::removeProvider,",
		"R.string.advanced_mobile_carrier",
		"R.string.advanced_carrier",
		"value = snapshot.carrierName.ifEmpty { stringResource(id = R.string.advanced_carrier_any) },",
		"} else if (snapshot.exitFilterStatus == Sdk.ExitFilterStatusCarrierUnsupported) {",
		"R.string.advanced_carrier_note",
		"R.string.advanced_excluded_locations",
		"val excluded = snapshot.chips",
		".firstOrNull { it.kind == Sdk.AdvancedSummaryKindExcludedLocations }?.count ?: 0",
		"R.string.excluded_exit_locations",
		"navController.navigate(Route.ExcludedExitLocations)",
		"R.string.advanced_excluded_locations_note",
		"R.string.advanced_fixed_ip_backup",
		"R.string.advanced_backup_exit",
		"?: stringResource(id = R.string.none),",
		"R.string.advanced_fixed_ip_backup_note",
		"viewModel.resetToDefaults()",
		"R.string.advanced_reset_defaults",
		"KitButton(KitAction(stringResource(id = R.string.done), onClick = close), KitWeight.Primary)",
		"if (carrierPickerOpen && snapshot != null) {",
		"DisposableEffect(viewModel) {",
		"viewModel.setCarriersWanted(true)",
		"onDispose { viewModel.setCarriersWanted(false) }",
		"AdvancedCarrierPicker(",
		"choose = { carrierId, carrierName ->",
		"viewModel.setCarrier(carrierId, carrierName)",
		"reload = viewModel::reloadCarriers,",
	)
	providers := advancedFunction(t, ui, "private fun AdvancedProvidersSection(")
	advancedContainsInOrder(t, "the providers section", providers,
		"R.string.site_app_providers",
		"R.string.advanced_min_providers",
		"value = snapshot.minProviders.toInt(),",
		"canFewer = snapshot.minProvidersLowerBound < snapshot.minProviders,",
		"canMore = snapshot.minProviders < snapshot.minProvidersUpperBound,",
		"step = viewModel::stepMinProviders,",
		"R.string.advanced_max_providers",
		"value = snapshot.maxProviders.toInt(),",
		"canFewer = snapshot.maxProvidersLowerBound < snapshot.maxProviders,",
		"canMore = snapshot.maxProviders < snapshot.maxProvidersUpperBound,",
		"step = viewModel::stepMaxProviders,",
		"R.string.advanced_providers_note",
	)
	stepper := advancedFunction(t, ui, "private fun AdvancedStepperRow(")
	advancedContainsInOrder(t, "the stepper", stepper,
		"IconButton(onClick = { step(-1) }, enabled = canFewer) {",
		"R.string.advanced_fewer",
		"value.toString()",
		"IconButton(onClick = { step(1) }, enabled = canMore) {",
		"R.string.advanced_more",
	)
	speed := advancedFunction(t, ui, "private fun AdvancedSpeedCheckSection(")
	advancedContainsInOrder(t, "the speed check", speed,
		"val button = snapshot.speedButton",
		"val stopping = button == Sdk.ProviderSpeedButtonStop",
		"val rows = snapshot.speedRows",
		"R.string.advanced_speed_check",
		"R.string.advanced_speed_check_note",
		"onClick = if (stopping) stop else test,",
		"enabled = button != Sdk.ProviderSpeedButtonDisabled,",
		"R.string.advanced_speed_stop else R.string.advanced_test_providers",
		"if (!snapshot.speedConnected) {",
		"R.string.advanced_speed_connect_first",
		"} else if (rows.isEmpty()) {",
		"R.string.conn_finding_providers",
		"} else {",
		"AdvancedSpeedCheckRow(row)",
		"val canRemove = snapshot.speedHasSlowProviders",
		"TextButton(onClick = removeSlow, enabled = canRemove) {",
		"R.string.advanced_remove_slow_legacy_providers",
	)
	if strings.Contains(ui, "R.string.advanced_remove_slow_providers") {
		t.Error("the editor still reads Remove slow providers")
	}
	// the carriers: Any, then the snapshot's, each with its providers and
	// marked when it is the one chosen; a spinner while they are asked for,
	// and the shared error with Try again when the ask failed
	carriers := advancedFunction(t, ui, "private fun AdvancedCarrierPicker(")
	advancedContainsInOrder(t, "the carrier picker", carriers,
		"R.string.advanced_carrier_any",
		"selected = snapshot.carrierId.isEmpty(),",
		`choose = { choose("", "") },`,
		"for (carrier in snapshot.carriers) {",
		"providerCount = carrier.providerCount.toInt(),",
		"selected = carrier.selected,",
		"choose = { choose(carrier.carrierId, carrier.name) },",
		"if (snapshot.carriersLoading) {",
		"R.string.loading",
		"} else if (snapshot.carriersFailed) {",
		"R.string.load_failed",
		"TextButton(onClick = reload) {",
		"R.string.try_again",
	)
	choice := advancedFunction(t, ui, "private fun AdvancedCarrierChoice(")
	advancedContainsInOrder(t, "a carrier choice", choice,
		"selected = selected,",
		"if (providerCount != null) {",
		"id = R.plurals.widget_provider_count,",
		"count = providerCount,",
	)
	// the panel asks for the carriers of the connect location: the editor none
	if advancedHasName(ui, "loadCarriers") || strings.Contains(ui, "LaunchedEffect(selectedLocation)") {
		t.Error("the editor still asks for the carriers itself")
	}
}

// Without Pro, turning on residential exits only or unique IP opens the
// app's upgrade screen (its feature gate entry); turning one off needs no Pro.
// The snapshot's exit filter status explains an exit type the sdk cannot meet.
func TestAdvancedExitTypeIsPro(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	exit := advancedFunction(t, ui, "private fun AdvancedExitTypeSection(")
	advancedContainsInOrder(t, "the exit type", exit,
		"title = stringResource(id = R.string.advanced_exit_type),",
		"badge = { AdvancedProBadge() },",
		"R.string.advanced_residential_only",
		"R.string.advanced_residential_only_note",
		"checked = snapshot.residentialOnly,",
		"if (isPro || snapshot.residentialOnly) {",
		"setResidentialOnly(!snapshot.residentialOnly)",
		`upgrade("")`,
		"R.string.advanced_unique_ip",
		"R.string.advanced_unique_ip_note",
		"checked = snapshot.uniqueIp,",
		"if (isPro || snapshot.uniqueIp) {",
		"setUniqueIp(!snapshot.uniqueIp)",
		"upgrade(Sdk.PaywallFeatureUniqueExit)",
		"when (snapshot.exitFilterStatus) {",
		"Sdk.ExitFilterStatusUpgradeRequired -> {",
		"AdvancedStatus(stringResource(id = R.string.advanced_residential_requires_pro))",
		`TextButton(onClick = { upgrade("") }) {`,
		"R.string.get_pro",
		"Sdk.ExitFilterStatusNoResidentialSupply ->",
		"AdvancedStatus(stringResource(id = R.string.advanced_no_residential_supply))",
	)
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	if !strings.Contains(sheet, "navController.navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, feature)") {
		t.Error("the exit type's upgrade is not the app's feature gate upgrade")
	}
	badge := advancedFunction(t, ui, "private fun AdvancedProBadge(")
	for _, line := range []string{"R.string.supporter", "color = ReferralGoldInk,", ".background(ProGold, KitShape.small)"} {
		if !strings.Contains(badge, line) {
			t.Errorf("the Pro badge lost %q", line)
		}
	}
}

// Fixed IP's backup: None, or a place or exit from the locations list; the
// sdk decides what can be one (a location that cannot be one, best available,
// changes nothing).
func TestAdvancedFixedIpBackup(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	advancedContainsInOrder(t, "the backup's choice", sheet,
		"AdvancedBackupPicker(",
		"backup = snapshot.fixedIpBackup,",
		"choose = { location ->",
		"viewModel.setFixedIpBackup(location)",
		"backupPickerOpen = false",
	)
	picker := advancedFunction(t, ui, "private fun AdvancedBackupPicker(")
	advancedContainsInOrder(t, "the backup picker", picker,
		"R.string.advanced_backup_exit",
		"label = stringResource(id = R.string.none),",
		"onClick = { choose(null) },",
		"BrowseLocations(",
		"selectedLocation = backup,",
		"connect = choose,",
	)
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	if !strings.Contains(advancedFunction(t, model, "fun setFixedIpBackup("), "controller?.setFixedIpBackup(location)") {
		t.Error("Fixed IP's backup is not the panel's to set")
	}
	for name, source := range map[string]string{"AdvancedSettings.kt": ui, "AdvancedSettingsViewModel.kt": model} {
		if strings.Contains(source, "canBeFixedIpBackup") {
			t.Errorf("%s decides itself what can be Fixed IP's backup", name)
		}
	}
}

// Every value is the panel's (the sdk's AdvancedSettingsViewController): each
// change is its action, which returns at once and runs on its goroutine in
// the order made, a stepper step counting from the count when it runs; each
// snapshot reaches the main thread from its listener, and only the current
// controller's. The app keeps no count or bound of its own.
func TestAdvancedValuesAreTheSdks(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	actions := map[string]string{
		"fun stepMinProviders(step: Int)":                              "controller?.stepMinProviders(step.toLong())",
		"fun stepMaxProviders(step: Int)":                              "controller?.stepMaxProviders(step.toLong())",
		"fun setResidentialOnly(residentialOnly: Boolean)":             "controller?.setResidentialOnly(residentialOnly)",
		"fun setUniqueIp(uniqueIp: Boolean)":                           "controller?.setUniqueIp(uniqueIp)",
		"fun requestNewAddress()":                                      "controller?.requestNewAddress()",
		"fun setCarrier(carrierId: String, carrierName: String)":       "controller?.setCarrier(carrierId, carrierName)",
		"fun setFixedIpBackup(location: ConnectLocation?)":             "controller?.setFixedIpBackup(location)",
		"fun setUseNearbyLocations(useNearbyLocations: Boolean)":       "controller?.setUseNearbyLocations(useNearbyLocations)",
		"fun setPostQuantumEncryption(postQuantumEncryption: Boolean)": "controller?.setPostQuantumEncryption(postQuantumEncryption)",
		"fun resetToDefaults()":                                        "controller?.resetToDefaults()",
		"fun reloadCarriers()":                                         "controller?.reloadCarriers()",
		"fun testConnectedProviders()":                                 "controller?.testConnectedProviders()",
		"fun stopTest()":                                               "controller?.stopTest()",
		"fun removeSlowProviders()":                                    "controller?.removeSlowProviders()",
		"fun removeProvider(clientId: String)":                         "controller?.removeProvider(clientId)",
	}
	for declaration, call := range actions {
		body := advancedFunction(t, model, declaration)
		if !strings.Contains(body, call) {
			t.Errorf("%s is not the panel's action: %s", declaration, body)
		}
	}
	for _, line := range []string{
		"val vc = device.openAdvancedSettingsViewController() ?: return",
		"readings = openLiveReadings(",
		"read = { readAdvancedSettings(vc) },",
		"if (controller === vc && reading != null) {",
		"snapshot = reading",
		"controllerSub = vc.addListener { request() }",
		"viewModelScope.launch(Dispatchers.Main) {",
		"removeDeviceChangeListener = deviceManager.addDeviceChangeListener {",
		"if (0 < holders && deviceManager.device !== controllerDevice) {",
		"controllerSub?.close()",
		"readings?.close()",
		"vc.stop()",
		"device?.closeViewController(vc)",
	} {
		if !strings.Contains(model, line) {
			t.Errorf("AdvancedSettingsViewModel lost %q", line)
		}
	}
	// no number of the app's own: the counts and bounds are the sdk's
	if m := regexp.MustCompile(`(?m)^[^\n]*[^\w.](2|3|4|10)\b[^\n]*$`).FindString(model); m != "" {
		t.Errorf("AdvancedSettingsViewModel holds a number of its own: %s", strings.TrimSpace(m))
	}
	// the screens change nothing but through the view model
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	if strings.Contains(ui, "localState") || strings.Contains(ui, "LocalState") {
		t.Error("the Advanced screens reach the sdk's local state directly")
	}
}

// Nearby locations is a switch of the editor in every mode, before post quantum
// encryption: the sdk's value, on by default, and the sdk's action. The app
// keeps no value or default of its own.
func TestAdvancedNearbyLocationsIsTheEditorsSwitch(t *testing.T) {
	sheet := advancedFunction(t, advancedKotlin(t, "ui/connect/AdvancedSettings.kt"), "fun AdvancedSettingsSheet(")
	advancedContainsInOrder(t, "the editor", sheet,
		"R.string.advanced_fixed_ip_backup",
		"AdvancedSection {",
		"AdvancedSwitchRow(",
		"title = stringResource(id = R.string.use_nearby_locations),",
		"note = stringResource(id = R.string.use_nearby_locations_note),",
		"checked = snapshot.useNearbyLocations,",
		"toggle = { viewModel.setUseNearbyLocations(!snapshot.useNearbyLocations) },",
		"if (snapshot.exitFilterStatus == Sdk.ExitFilterStatusNoLocationSupply) {",
		"AdvancedStatus(stringResource(id = R.string.advanced_no_location_supply))",
		"if (snapshot.postQuantumEncryptionAvailable) {",
	)
	reading := advancedKotlin(t, "ui/connect/AdvancedSettingsReading.kt")
	if !strings.Contains(reading, "useNearbyLocations = snapshot.useNearbyLocations,") {
		t.Error("the panel's reading lost nearby locations")
	}
	english := advancedRead(t, "app/app/src/main/res/values/strings.xml")
	for _, line := range []string{
		`<string name="use_nearby_locations">Use nearby locations</string>`,
		`<string name="advanced_chip_nearby_locations_off">Nearby locations off</string>`,
		`<string name="advanced_no_location_supply">No provider is available here right now.</string>`,
		`<string name="use_nearby_locations_note">If no provider is available in the place you chose, connect through one in the same region or country.</string>`,
	} {
		if !strings.Contains(english, line) {
			t.Errorf("the English texts lost %s", line)
		}
	}
	for _, name := range []string{"ConnectViewModel.kt", "ConnectActions.kt", "ConnectScreen.kt"} {
		if advancedHasName(advancedKotlin(t, "ui/connect/"+name), "useNearbyLocations") {
			t.Errorf("%s keeps nearby locations of its own", name)
		}
	}
}

// Post quantum encryption is the editor's last row, a switch alone in its card
// wherever the panel has it, and no longer one of the drawer's. The notice's
// Turn off post-quantum writes the same setting, and the page keeps no state of
// it: the change reaches the profile through the advanced settings' listener.
func TestAdvancedPostQuantumIsTheEditorsSwitch(t *testing.T) {
	sheet := advancedFunction(t, advancedKotlin(t, "ui/connect/AdvancedSettings.kt"), "fun AdvancedSettingsSheet(")
	advancedContainsInOrder(t, "the editor", sheet,
		"R.string.advanced_fixed_ip_backup",
		"if (snapshot.postQuantumEncryptionAvailable) {",
		"AdvancedSection {",
		"title = stringResource(id = R.string.post_quantum_encryption),",
		"checked = snapshot.postQuantumEncryption,",
		"toggle = { viewModel.setPostQuantumEncryption(!snapshot.postQuantumEncryption) },",
		"viewModel.resetToDefaults()",
	)
	reading := advancedKotlin(t, "ui/connect/AdvancedSettingsReading.kt")
	for _, line := range []string{
		"postQuantumEncryption = snapshot.postQuantumEncryption,",
		"postQuantumEncryptionAvailable = snapshot.postQuantumEncryptionAvailable,",
	} {
		if !strings.Contains(reading, line) {
			t.Errorf("the panel's reading lost %q", line)
		}
	}

	actions := advancedKotlin(t, "ui/connect/ConnectActions.kt")
	if strings.Contains(actions, "R.string.post_quantum_encryption") || advancedHasName(actions, "togglePostQuantumEncryption") {
		t.Error("the drawer still draws the post quantum switch")
	}
	model := advancedKotlin(t, "ui/connect/ConnectViewModel.kt")
	for _, gone := range []string{"togglePostQuantumEncryption", "postQuantumEncryption"} {
		if advancedHasName(model, gone) {
			t.Errorf("ConnectViewModel keeps its own %s", gone)
		}
	}
	start := strings.Index(model, "val turnOffPostQuantum: () -> Unit = {")
	if start < 0 {
		t.Fatal("ConnectViewModel has no turnOffPostQuantum")
	}
	turnOff := model[start:]
	turnOff = turnOff[:advancedBlockEnd(t, turnOff, 0)+1]
	if !strings.Contains(turnOff, "localState.setPostQuantumEncryption(false)") {
		t.Errorf("turnOffPostQuantum is not the sdk's setting: %s", turnOff)
	}
	screen := advancedKotlin(t, "ui/connect/ConnectScreen.kt")
	if got := strings.Count(screen, "turnOffPostQuantum = connectViewModel.turnOffPostQuantum,"); got != 2 {
		t.Errorf("the notice's Turn off post-quantum is wired %d times, want 2", got)
	}
}

// The connection's profile is the sdk's: built from the drawer's options and
// the advanced provider settings, and again on every change of them; Fixed
// IP's switch reads the sdk's answer.
func TestAdvancedProfileIsTheSdks(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/ConnectViewModel.kt")
	update := model[strings.Index(model, "val updatePerformanceProfile: () -> Unit = {"):]
	update = update[:advancedBlockEnd(t, update, 0)+1]
	advancedContainsInOrder(t, "updatePerformanceProfile", update,
		"deviceManager.saveConnectOptions(selectedWindowType.sdkWindowType, fixedIpSize, allowDirect)",
	)
	advancedContainsInOrder(t, "WindowType", model[strings.Index(model, "enum class WindowType("):],
		"val sdkWindowType: String",
		"AUTO -> Sdk.WindowTypeAuto",
		"QUALITY -> Sdk.WindowTypeQuality",
		"SPEED -> Sdk.WindowTypeSpeed",
	)
	for _, gone := range []string{`\bWindowSizeSettings\b`, `\bwindowSizeMin\b`, `\bwindowSizeMax\b`, `(^|[^\w])PerformanceProfile\(\)`} {
		if regexp.MustCompile(gone).MatchString(model) {
			t.Errorf("ConnectViewModel still builds the profile itself (%s)", gone)
		}
	}
	for _, line := range []string{
		// the sdk's fixed IP rule, passed in so the unit tests run without the
		// native library (isFixedIpProfile)
		"isFixedIpProfile = { Sdk.isFixedIpPerformanceProfile(it) },",
		"fixedIpSize = isFixedIpProfile(performanceProfile)",
		"advancedSub = localState?.addAdvancedProviderSettingsChangeListener {",
		"updatePerformanceProfile()",
		"followAdvancedProviderSettings()",
		"advancedSub?.close()",
	} {
		if !strings.Contains(model, line) {
			t.Errorf("ConnectViewModel lost %q", line)
		}
	}
	follow := advancedFunction(t, model, "private fun followAdvancedProviderSettings(")
	if !strings.Contains(follow, "viewModelScope.launch(Dispatchers.Main) {") {
		t.Error("the profile is rebuilt off the main thread, where the drawer's options live")
	}
}

// Every string the row and the editor show is in every locale's catalog, and
// every advanced string the catalog carries is one the app shows.
func TestAdvancedStringsAreInTheCatalogs(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	used := map[string]bool{}
	for _, m := range regexp.MustCompile(`R\.(string|plurals)\.(\w+)`).FindAllStringSubmatch(ui, -1) {
		used[m[2]] = true
	}
	for _, key := range []string{"advanced", "close", "done", "none", "supporter", "site_app_providers", "widget_provider_count", "excluded_exit_locations", "dns_lookup_latency", "provide_share_speed_mbps", "advanced_speed_at_least"} {
		if !used[key] {
			t.Errorf("the Advanced screens no longer use the shared key %s", key)
		}
	}
	res := filepath.Join(advancedRoot(t), "app/app/src/main/res")
	catalogs, err := filepath.Glob(filepath.Join(res, "values*", "strings.xml"))
	if err != nil || len(catalogs) < 20 {
		t.Fatalf("found %d catalogs (%v)", len(catalogs), err)
	}
	keys := []string{}
	for key := range used {
		keys = append(keys, key)
	}
	sort.Strings(keys)
	for _, catalog := range catalogs {
		data, err := os.ReadFile(catalog)
		if err != nil {
			t.Fatal(err)
		}
		locale := filepath.Base(filepath.Dir(catalog))
		for _, key := range keys {
			pattern := `<(string|plurals) name="` + key + `">`
			if !regexp.MustCompile(pattern).Match(data) {
				t.Errorf("%s has no %s", locale, key)
			}
		}
		if locale == "values" {
			for _, m := range regexp.MustCompile(`<(?:string|plurals) name="(advanced_\w+)">`).FindAllStringSubmatch(string(data), -1) {
				if !used[m[1]] {
					t.Errorf("the catalog carries %s, which the app does not show", m[1])
				}
			}
		}
	}
}

// A removed provider's row is the sdk's to drop (support inbox 10222): the
// provider list trims nothing of its own.
func TestAdvancedRemovedProviderIsTheSdks(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/providerlocations/ProviderLocationsViewModel.kt")
	remove := advancedFunction(t, model, "fun removeProvider(")
	if strings.Contains(remove, "_providerLocations.value =") || !strings.Contains(remove, "vc?.removeProvider(clientId)") {
		t.Errorf("removeProvider trims the rows itself: %s", remove)
	}
}

// Unique IP (sdk e51de52c): its two statuses, which the sdk puts ahead of the
// residential and carrier ones; while it is on, the panel greys the Carrier
// and Fixed IP backup rows with Unique IP's reason (the sdk ignores both
// then), and the note under each says so.
func TestAdvancedUniqueIp(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	exit := advancedFunction(t, ui, "private fun AdvancedExitTypeSection(")
	advancedContainsInOrder(t, "the exit type's statuses", exit,
		"when (snapshot.exitFilterStatus) {",
		"Sdk.ExitFilterStatusNoUniqueSupply ->",
		"AdvancedStatus(stringResource(id = R.string.advanced_no_unique_supply))",
		"Sdk.ExitFilterStatusUniqueRateLimited ->",
		"AdvancedStatus(stringResource(id = R.string.advanced_unique_rate_limited))",
	)
	reason := advancedFunction(t, ui, "private fun advancedRowReasonText(")
	if !strings.Contains(reason, "Sdk.AdvancedRowReasonUniqueIp -> stringResource(id = R.string.advanced_unused_with_unique_ip)") {
		t.Error("Unique IP's reason does not read its note")
	}
	row := advancedFunction(t, ui, "private fun AdvancedLinkRow(")
	for _, line := range []string{
		"enabled: Boolean = true,",
		".clickable(enabled = enabled, onClick = onClick)",
		".alpha(if (enabled) 1f else ADVANCED_DISABLED_ALPHA),",
	} {
		if !strings.Contains(row, line) {
			t.Errorf("AdvancedLinkRow lost %q", line)
		}
	}
	if !strings.Contains(ui, "private const val ADVANCED_DISABLED_ALPHA = 0.38f") {
		t.Error("the greyed rows are not at Material's disabled alpha")
	}
}

// Unique IP's New address (owner, 2026-12-25: "Yes, in all four apps"), as
// ur.io has it for a hosted proxy: under the switch and only while it is on.
// The panel says when it can be pressed and which note it has; the app has a
// line for every note, amber for the three that refuse, and keeps the longest
// note's room, so nothing under it moves. TalkBack says a note as it comes.
func TestAdvancedNewAddress(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	advancedContainsInOrder(t, "the exit type's New address", advancedFunction(t, ui, "private fun AdvancedExitTypeSection("),
		"upgrade(Sdk.PaywallFeatureUniqueExit)",
		"if (snapshot.uniqueIp) {",
		"AdvancedNewAddress(snapshot, requestNewAddress)",
		"when (snapshot.exitFilterStatus) {",
	)
	if !strings.Contains(ui, "requestNewAddress = viewModel::requestNewAddress,") {
		t.Error("the editor does not wire New address")
	}
	button := advancedFunction(t, ui, "private fun AdvancedNewAddress(")
	advancedContainsInOrder(t, "New address", button,
		"URButton(",
		"onClick = requestNewAddress,",
		"style = ButtonStyle.SECONDARY,",
		"enabled = snapshot.newAddressEnabled,",
		"R.string.advanced_new_address)",
		"AdvancedNewAddressNotes.forEach { note ->",
		".alpha(0f)",
		".clearAndSetSemantics {},",
		"advancedNewAddressText(snapshot.newAddressNote).orEmpty(),",
		"color = if (isAdvancedNewAddressRefusal(snapshot.newAddressNote)) Amber else TextMuted,",
		"liveRegion = LiveRegionMode.Polite",
	)
	text := advancedFunction(t, ui, "private fun advancedNewAddressText(")
	room := ui[strings.Index(ui, "private val AdvancedNewAddressNotes = listOf("):]
	room = room[:strings.Index(room, "\n)")]
	for note, key := range map[string]string{
		"NotConnected": "not_connected",
		"Changing":     "changing",
		"Changed":      "changed",
		"RateLimited":  "rate_limited",
		"NoSupply":     "no_supply",
		"Unconfirmed":  "unconfirmed",
		"Failed":       "failed",
	} {
		if !strings.Contains(text, "Sdk.AdvancedNewAddressNote"+note+" -> stringResource(id = R.string.advanced_new_address_"+key+")") {
			t.Errorf("New address has no line for %s", note)
		}
		if !strings.Contains(room, "Sdk.AdvancedNewAddressNote"+note+",") {
			t.Errorf("New address keeps no room for %s", note)
		}
	}
	reading := advancedKotlin(t, "ui/connect/AdvancedSettingsReading.kt")
	for _, line := range []string{"newAddressEnabled = snapshot.newAddressEnabled,", "newAddressNote = snapshot.newAddressNote,"} {
		if !strings.Contains(reading, line) {
			t.Errorf("the reading lost %q", line)
		}
	}
}

// The speed check's live rows (owner, 2026-12-07: "we need to see a list of
// all the providers, and status updates in real time as the checks are
// running. there should be a remove icon next to each result to remove that
// provider, or use our normal swipe to reveal remove icon gesture on each
// result"). The panel's snapshot (sdk AdvancedSettingsViewController) has a
// row for every connected provider from the start, in an order a test keeps,
// each with its place (joined as the provider list joins it), its state, its
// latency and speed as they are measured, and whether RemoveProvider applies;
// RemoveProvider drops a row at once. The editor shows the rows as soon as it
// opens, in the snapshot's order; a row the sdk can remove swipes to reveal
// the provider list's remove, and TalkBack offers it as the row's action.
// With no connection it says to connect first, and while a connection finds
// its providers it says so; both in place of the rows.
func TestAdvancedSpeedCheckRows(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	if strings.Contains(ui, "advanced_speed_check_empty") {
		t.Error("the speed check still says to run a test before its rows show")
	}
	speed := advancedFunction(t, ui, "private fun AdvancedSpeedCheckSection(")
	// the rows show from the start, not once a test has run
	if strings.Contains(speed, "tested") {
		t.Error("the speed check waits for a test before it shows its rows")
	}
	advancedContainsInOrder(t, "the speed check's rows", speed,
		"val rows = snapshot.speedRows",
		"val removeLabel = stringResource(id = R.string.advanced_remove_provider)",
		"rows.forEach { row ->",
		"val clientId = row.clientId",
		"key(clientId) {",
		"if (row.removable) {",
		"SwipeToRevealRow(",
		"onAction = { removeProvider(clientId) },",
		"accessibilityLabel = removeLabel,",
		"mergeDescendants = true,",
		"containerColor = SheetCardBackground,",
		"AdvancedSpeedCheckRow(row)",
	)
	// the snapshot's order, as it is: the rows never reorder
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	if !strings.Contains(model, "fun advancedSpeedRows(rows: AdvancedSpeedRowList?): List<AdvancedSpeedRow> =\n    (0 until (rows?.len() ?: 0L)).mapNotNull { rows?.get(it) }") {
		t.Error("the rows are not the snapshot's, whole and in its order")
	}
	for _, reorder := range []string{"sorted", "sortBy", "sortWith", "reversed", "shuffled", "groupBy"} {
		if strings.Contains(speed, reorder) || strings.Contains(model, reorder) {
			t.Errorf("the speed check reorders its rows (%s)", reorder)
		}
	}
	if !strings.Contains(ui, "removeProvider = viewModel::removeProvider,") {
		t.Error("the editor does not wire a row's remove")
	}
	row := advancedFunction(t, ui, "private fun AdvancedSpeedCheckRow(")
	advancedContainsInOrder(t, "a speed check row", row,
		"val place = row.place.ifEmpty { stringResource(id = R.string.provider_location_unknown) }",
		"R.string.dns_lookup_latency, row.latencyMillis.toInt()",
		// a test that could measure no more says so: the provider may be faster
		"!row.hasSpeed -> null",
		"row.speedAtLeast -> stringResource(id = R.string.advanced_speed_at_least, row.speedMbps.toInt())",
		"else -> stringResource(id = R.string.provide_share_speed_mbps, row.speedMbps.toInt())",
		"R.string.advanced_speed_no_answer",
		".heightIn(min = 48.dp)",
	)

	// the provider list's swipe row, on the card's surface
	swipe := advancedKotlin(t, "ui/components/SwipeToRevealRow.kt")
	for _, line := range []string{"containerColor: Color = PageBackground,", ".background(containerColor)"} {
		if !strings.Contains(swipe, line) {
			t.Errorf("SwipeToRevealRow lost %q", line)
		}
	}
	if strings.Contains(swipe, ".background(PageBackground)") {
		t.Error("SwipeToRevealRow slides on the page whatever surface it sits on")
	}

	// the strings, in English
	english, err := os.ReadFile(filepath.Join(advancedRoot(t), "app/app/src/main/res/values/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	for _, line := range []string{
		`<string name="advanced_speed_waiting">Waiting</string>`,
		`<string name="advanced_speed_testing_latency">Testing latency…</string>`,
		`<string name="advanced_speed_testing_speed">Testing speed…</string>`,
		`<string name="advanced_speed_no_answer">No answer</string>`,
		`<string name="advanced_remove_provider">Remove provider</string>`,
		`<string name="advanced_remove_slow_legacy_providers">Remove slow and legacy providers</string>`,
		`<string name="advanced_speed_not_supported">Speed test not supported</string>`,
		`<string name="advanced_speed_connect_first">Connect to test your providers.</string>`,
		`<string name="conn_finding_providers">Finding providers…</string>`,
	} {
		if !strings.Contains(string(english), line) {
			t.Errorf("strings.xml has no %s", line)
		}
	}
}

// The speed check's row (owner, 2026-12-07: "the latency and speed should be
// combined into a single component with a single progress spinner. when any
// meausrement is in progress, show the spinner for that measurement. when
// there is no active measurement and a pending value, show the indefinite
// spinner. the spinner should be aligned to the right side of the row. i
// want a clean and thoughtful complete layout for both values"). The place on
// line 1 in the primary text; "42 ms · 24 Mbps" on line 2 in tabular figures,
// a pending value a dash with its unit kept, in the row's tone; Slow for a
// slow provider, and No answer in its place for a provider that answered no
// ping. The indicator and the tone are the sdk's (the snapshot's Indicator,
// IndicatorProgress and Tone): at the right edge in a 20dp box always
// reserved, the ring with its progress, the indeterminate spinner, a dash for
// a row the running test does not measure, or nothing. TalkBack reads the row
// as one item, the place and then the state or the values, in the existing
// strings.
func TestAdvancedSpeedCheckRowLayout(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	// no indicator or tone rule of the app's own
	for _, gone := range []string{"SpeedMeasure", "fun latencyMeasure(", "fun speedMeasure(", "speedRowIndicator", "speedLineTone", "SpeedRowIndicator", "SpeedLineTone", "SpeedMetric"} {
		for name, source := range map[string]string{"AdvancedSettingsViewModel.kt": model, "AdvancedSettings.kt": ui} {
			if strings.Contains(source, gone) {
				t.Errorf("%s still decides a row's drawing itself (%q)", name, gone)
			}
		}
	}
	for _, gone := range []string{"AdvancedSpeedMeasureCell", "SpeedIndicatorSize", "AdvancedTableHeading", "AdvancedTableCell"} {
		if strings.Contains(ui, gone) {
			t.Errorf("AdvancedSettings.kt still has %q", gone)
		}
	}
	if !strings.Contains(ui, "private val SpeedIndicatorBox = 20.dp") {
		t.Error("the row's indicator box is not 20dp")
	}
	if !strings.Contains(ui, `private fun pendingValue(format: String): String = format.replace(Regex("%(\\d+\\$)?d"), "—")`) {
		t.Error("a pending value is not a dash with its unit kept")
	}
	row := advancedFunction(t, ui, "private fun AdvancedSpeedCheckRow(")
	advancedContainsInOrder(t, "the row's values line", row,
		"val noAnswer = row.state == Sdk.ProviderSpeedStateNoAnswer",
		"val progress = row.indicatorProgress.toFloat()",
		"val latencyText = latencyValue ?: pendingValue(stringResource(id = R.string.dns_lookup_latency))",
		// a legacy provider's speed: not supported (owner, 2026-12-09: "show
		// them as speed test not supported"), its latency kept
		"val notSupported = stringResource(id = R.string.advanced_speed_not_supported)",
		"row.legacy -> notSupported",
		"else -> speedValue ?: pendingValue(stringResource(id = R.string.provide_share_speed_mbps))",
		// no answer replaces the line; slow appends Slow; else the two values
		"noAnswer -> noAnswerText",
		`row.slow -> "$latencyText · $speedText · $slow"`,
		`else -> "$latencyText · $speedText"`,
		"val lineColor = when (row.tone) {",
		"Sdk.ProviderSpeedToneWarning -> Amber",
		"Sdk.ProviderSpeedToneFaint -> TextFaint",
		"else -> TextMuted",
	)
	advancedContainsInOrder(t, "the row's spoken words", row,
		"val latencyLabel = stringResource(id = R.string.advanced_latency)",
		"val speedLabel = stringResource(id = R.string.advanced_speed)",
		"val waiting = stringResource(id = R.string.advanced_speed_waiting)",
		"val testingLatency = stringResource(id = R.string.advanced_speed_testing_latency)",
		"val testingSpeed = stringResource(id = R.string.advanced_speed_testing_speed)",
		"add(place)",
		"when (row.indicator) {",
		"Sdk.ProviderSpeedIndicatorRing -> {",
		"val testing = if (row.state == Sdk.ProviderSpeedStateTestingSpeed) testingSpeed else testingLatency",
		`add("$testing ${NumberFormat.getPercentInstance().format(progress.toDouble())}")`,
		"Sdk.ProviderSpeedIndicatorSpinner -> add(waiting)",
		"add(noAnswerText)",
		`latencyValue?.let { add("$latencyLabel $it") }`,
		"if (row.legacy) {",
		"add(notSupported)",
		`speedValue?.let { add("$speedLabel $it") }`,
		"add(slow)",
		`}.joinToString(", ")`,
	)
	advancedContainsInOrder(t, "the row's layout", row,
		".heightIn(min = 48.dp)",
		".clearAndSetSemantics { contentDescription = description },",
		"Column(modifier = Modifier.weight(1f)) {",
		// line 1: the place, one line, ellipsized
		"place,",
		"style = MaterialTheme.typography.bodyMedium,",
		"color = TextPrimary,",
		"maxLines = 1,",
		"overflow = TextOverflow.Ellipsis,",
		// line 2: the values, tabular figures
		"line,",
		`style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),`,
		"color = lineColor,",
		"maxLines = 1,",
		"overflow = TextOverflow.Ellipsis,",
		// the indicator at the right edge, its box always there
		"Spacer(modifier = Modifier.width(KitSpace.m))",
		"Box(modifier = Modifier.size(SpeedIndicatorBox), contentAlignment = Alignment.Center) {",
		"when (row.indicator) {",
		"Sdk.ProviderSpeedIndicatorRing -> CircularProgressIndicator(",
		"progress = { progress },",
		"color = ButtonBlue,",
		"trackColor = TextMuted.copy(alpha = 0.24f),",
		"Sdk.ProviderSpeedIndicatorSpinner -> CircularProgressIndicator(",
		"color = ButtonBlue,",
		"trackColor = TextMuted.copy(alpha = 0.24f),",
		"Sdk.ProviderSpeedIndicatorDash -> Text(",
		"color = TextFaint,",
	)
	// the spinner is indeterminate
	spinnerAt := strings.Index(row, "Sdk.ProviderSpeedIndicatorSpinner -> CircularProgressIndicator(")
	dashAt := strings.Index(row, "Sdk.ProviderSpeedIndicatorDash -> Text(")
	if spinnerAt < 0 || dashAt < spinnerAt {
		t.Fatal("the row has no spinner before its dash")
	}
	if strings.Contains(row[spinnerAt:dashAt], "progress =") {
		t.Error("the spinner shows progress")
	}
	// the place is always the primary text: a slow row says so on its values line
	if strings.Contains(row, "if (row.slow) Amber else TextPrimary") {
		t.Error("the place still turns the warning color for a slow provider")
	}
	section := advancedFunction(t, ui, "private fun AdvancedSpeedCheckSection(")
	if !strings.Contains(section, "SwipeToRevealRow(") || !strings.Contains(section, "AdvancedSpeedCheckRow(row)") {
		t.Error("the rows lost their swipe-to-reveal remove")
	}
	if strings.Contains(section, "R.string.widget_provider") {
		t.Error("the rows still have the table's column headings")
	}
}

// The Fixed IP backup in every mode (owner, 2026-12-07): its section shows
// whether Fixed IP is on or not, its row greyed out and not tappable unless
// the panel says it picks, and still showing the backup or None, over the
// reason it is greyed or, picking, the backup's own note.
func TestAdvancedFixedIpBackupAlwaysShows(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	if strings.Contains(sheet, "if (fixedIp) {") {
		t.Error("the Fixed IP backup still shows only with Fixed IP on")
	}
	at := strings.Index(sheet, "AdvancedSection(title = stringResource(id = R.string.advanced_fixed_ip_backup)) {")
	if at < 0 {
		t.Fatal("the editor has no Fixed IP backup section")
	}
	// the section stands at the sheet's level, under no condition of its own
	before := sheet[:at]
	lineStart := strings.LastIndex(before, "\n") + 1
	if indent := before[lineStart:]; indent != strings.Repeat(" ", 16) {
		t.Errorf("the Fixed IP backup section sits under a condition (indent %q)", indent)
	}
	advancedContainsInOrder(t, "the Fixed IP backup", sheet[at:],
		"label = stringResource(id = R.string.advanced_backup_exit),",
		"value = snapshot.fixedIpBackup?.let { locationDisplayName(it) }",
		"?: stringResource(id = R.string.none),",
		"onClick = { backupPickerOpen = true },",
		"enabled = snapshot.fixedIpBackupEnabled,",
		"advancedRowReasonText(snapshot.fixedIpBackupReason)",
		"?: stringResource(id = R.string.advanced_fixed_ip_backup_note)",
	)
	// a disabled row greys out and takes no tap
	row := advancedFunction(t, ui, "private fun AdvancedLinkRow(")
	for _, line := range []string{".clickable(enabled = enabled, onClick = onClick)", ".alpha(if (enabled) 1f else ADVANCED_DISABLED_ALPHA),"} {
		if !strings.Contains(row, line) {
			t.Errorf("AdvancedLinkRow lost %q", line)
		}
	}
	english, err := os.ReadFile(filepath.Join(advancedRoot(t), "app/app/src/main/res/values/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	for _, line := range []string{
		`<string name="advanced_fixed_ip_backup_note">Used only if the fixed exit goes offline. Works with Fixed IP on.</string>`,
		`<string name="advanced_works_with_fixed_ip_on">Works with Fixed IP on.</string>`,
		`<string name="advanced_unused_with_unique_ip">Not used while Unique IP is on.</string>`,
	} {
		if !strings.Contains(string(english), line) {
			t.Errorf("strings.xml has no %s", line)
		}
	}
}

// Stop testing (owner, 2026-12-07: ""speed check" testing button needs to
// turn into a "stop testing" when testing is running. There needs to be a way
// to stop testing"): the snapshot's button says which: Stop while a test runs,
// in the secondary style, which stops the test (the panel's StopTest); Test
// otherwise, as before; or off without a connection or its providers. It keeps
// its place and size: one button, its width the card's and its height the
// buttons' least. TalkBack hears that a test runs as its state.
func TestAdvancedSpeedCheckStop(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	stop := advancedFunction(t, model, "fun stopTest(")
	if !strings.Contains(stop, "controller?.stopTest()") {
		t.Errorf("Stop testing is not the panel's StopTest: %s", stop)
	}
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	if !strings.Contains(ui, "stop = viewModel::stopTest,") {
		t.Error("the editor does not wire Stop testing")
	}
	section := advancedFunction(t, ui, "private fun AdvancedSpeedCheckSection(")
	advancedContainsInOrder(t, "the test button", section,
		"val button = snapshot.speedButton",
		"val stopping = button == Sdk.ProviderSpeedButtonStop",
		"val testing = stringResource(id = R.string.advanced_testing_providers)",
		"URButton(",
		"onClick = if (stopping) stop else test,",
		// one outline in both states since the design guide (2026-12-28): the
		// words and what a screen reader hears say which it is
		"style = ButtonStyle.SECONDARY,",
		"enabled = button != Sdk.ProviderSpeedButtonDisabled,",
		".fillMaxWidth()",
		".semantics { if (stopping) stateDescription = testing },",
		"id = if (stopping) R.string.advanced_speed_stop else R.string.advanced_test_providers",
		"color = TextPrimary",
	)
	// one button: the same one in both states, so nothing jumps
	if strings.Count(section, "URButton(") != 1 {
		t.Error("the speed check has more than one test button")
	}
	// the secondary style: at least 48 dp high, with a 1 dp edge and corners of 12
	button := advancedKotlin(t, "ui/components/URButton.kt")
	for _, line := range []string{
		"border = if (filled) null else BorderStroke(KitSpace.hairline, borderColor ?: ControlOutline),",
		".defaultMinSize(minHeight = KitSpace.target)",
		"shape = KitShape.group,",
	} {
		if !strings.Contains(button, line) {
			t.Errorf("URButton lost %q", line)
		}
	}
	tokens := advancedKotlin(t, "ui/kit/KitTokens.kt")
	for _, line := range []string{"val hairline = 1.dp", "val m = 12.dp", "val target = 48.dp", "val group = RoundedCornerShape(12.dp)", "val small = RoundedCornerShape(8.dp)"} {
		if !strings.Contains(tokens, line) {
			t.Errorf("the kit's sizes lost %q", line)
		}
	}
	english, err := os.ReadFile(filepath.Join(advancedRoot(t), "app/app/src/main/res/values/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(english), `<string name="advanced_speed_stop">Stop testing</string>`) {
		t.Error("strings.xml has no advanced_speed_stop")
	}
}

// Fixed IP applies in every mode the sdk says it does (owner, 2026-12-08:
// "Allow it in Auto"; sdk CanUseFixedIp: Auto, Web and Streaming): the
// drawer's switch is on whenever the sdk says so, and a change of mode turns
// Fixed IP off only in a mode the sdk says it does not apply in. The app
// checks no mode of its own. This is until the sdk's Advanced settings view
// controller owns the switch.
func TestAdvancedFixedIpInEveryModeTheSdkAllows(t *testing.T) {
	actions := advancedKotlin(t, "ui/connect/ConnectActions.kt")
	options := advancedFunction(t, actions, "internal fun ConnectOptions(")
	if !strings.Contains(options, "enabled = Sdk.canUseFixedIp(selectedWindowType.sdkWindowType)") {
		t.Error("the Fixed IP switch is not enabled by the sdk's CanUseFixedIp")
	}
	model := advancedKotlin(t, "ui/connect/ConnectViewModel.kt")
	setMode := model[strings.Index(model, "val setSelectedWindowType: (WindowType) -> Unit = {"):]
	setMode = setMode[:advancedBlockEnd(t, setMode, 0)+1]
	advancedContainsInOrder(t, "setSelectedWindowType", setMode,
		"selectedWindowType = it",
		"if (fixedIpSize && !Sdk.canUseFixedIp(it.sdkWindowType)) {",
		"setFixedIpSize(false)",
		"updatePerformanceProfile()",
	)
	// no mode of the app's own decides Fixed IP
	for name, code := range map[string]string{"ConnectOptions": options, "setSelectedWindowType": setMode} {
		if regexp.MustCompile(`WindowType\.(AUTO|QUALITY|SPEED)\b|WindowType(Auto|Quality|Speed)\b`).MatchString(code) {
			t.Errorf("%s decides Fixed IP by a mode of its own", name)
		}
	}
}

// The editor is the sdk's Advanced panel (the owner's standard, connect
// CODESTYLE "## SDK"; sdk AdvancedSettingsViewController, 9f44b02a and
// later). The app opens it as the editor shows and closes it as the editor
// goes away; it draws only its snapshot and calls only its actions. The app's
// own copies of its rules are gone:
//   - the settings' and bounds' reads of the local state;
//   - the exit filter status's and the speed check's subscriptions;
//   - the carrier asks and their request counter;
//   - the speed rows' indicator, tone, Mbps and place;
//   - what can be Fixed IP's backup.
//
// The drawer row's chips are the panel's too (TestAdvancedChipsAreThePanels).
func TestAdvancedEditorReadsOnlyTheController(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	for _, gone := range []string{
		"fun speedRowIndicator(", "fun speedLineTone(", "fun providerSpeedRowState(",
		"fun loadCarriers(", "carriersRequest", "findProviderCarriers",
		"fun openSpeedCheck(", "fun closeSpeedCheck(", "ProviderSpeedCheckViewController",
		"addExitFilterStatusChangeListener", "exitFilterStatus",
		"canBeFixedIpBackup",
		"data class AdvancedSettingsState(", "data class ProviderSpeedRow(", "data class ProviderSpeedCheckState(", "data class CarrierChoice(",
		"enum class ProviderSpeedRowState", "sealed interface SpeedRowIndicator", "enum class SpeedLineTone",
		"minProvidersLowerBound", "minProvidersUpperBound", "maxProvidersLowerBound", "maxProvidersUpperBound", "sdkWork",
		"* 8 / 1e6", "roundToInt", "providerPlaceLabel",
	} {
		if advancedHasName(model, gone) {
			t.Errorf("AdvancedSettingsViewModel.kt keeps its own %q", gone)
		}
	}
	for _, gone := range []string{
		"speedRowIndicator", "speedLineTone", "SpeedRowIndicator", "SpeedLineTone", "ProviderSpeedRowState",
		"CarrierChoice", "ProviderSpeedCheckState", "loadCarriers", "canBeFixedIpBackup",
		"* 8 / 1e6", "roundToInt", "providerPlaceLabel",
	} {
		if advancedHasName(ui, gone) {
			t.Errorf("AdvancedSettings.kt keeps its own %q", gone)
		}
	}

	// the editor reads the panel's snapshot, and nothing else of the view model
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	allowed := map[string]bool{
		"snapshot": true, "setCarriersWanted": true,
		"stepMinProviders": true, "stepMaxProviders": true, "setResidentialOnly": true, "setUniqueIp": true, "requestNewAddress": true,
		"setCarrier": true, "setFixedIpBackup": true, "setUseNearbyLocations": true, "setPostQuantumEncryption": true,
		"resetToDefaults": true, "reloadCarriers": true,
		"testConnectedProviders": true, "stopTest": true, "removeSlowProviders": true, "removeProvider": true,
	}
	for _, m := range regexp.MustCompile(`viewModel(?:\.|::)(\w+)`).FindAllStringSubmatch(sheet, -1) {
		if !allowed[m[1]] {
			t.Errorf("the editor reads the view model's %s, not the panel", m[1])
		}
	}
	// the row holds the panel open; the editor draws it
	if !strings.Contains(sheet, "val snapshot = viewModel.snapshot") || strings.Contains(sheet, "openPanel") || strings.Contains(sheet, "closePanel") {
		t.Error("the editor does not draw the panel the row holds")
	}

	// the panel opens with the row and closes as the last row goes
	advancedContainsInOrder(t, "the panel's lifecycle", model,
		"fun openPanel() {",
		"holders += 1",
		"openController()",
		"fun closePanel() {",
		"if (holders == 0) {",
		"closeController()",
		"private fun openController() {",
		"val vc = device.openAdvancedSettingsViewController() ?: return",
		"readings = openLiveReadings(",
		"read = { readAdvancedSettings(vc) },",
		"snapshot = reading",
		"controllerSub = vc.addListener { request() }",
		"vc.start()",
		"private fun closeController() {",
		"controllerSub?.close()",
		"readings?.close()",
		"snapshot = null",
		"vc.stop()",
		"device?.closeViewController(vc)",
	)

	// no read of the local state at all: the row's chips are the panel's too
	if m := regexp.MustCompile(`(?i)localState\??\.(\w+)`).FindStringSubmatch(model); m != nil {
		t.Errorf("AdvancedSettingsViewModel reads the local state's %s", m[1])
	}

	// the panel asks for the connect location's carriers: the drawer passes the editor no location
	for _, rel := range []string{"ui/connect/ConnectActions.kt", "ui/connect/ConnectScreen.kt"} {
		source := advancedKotlin(t, rel)
		at := strings.Index(source, "AdvancedSettingsRow(")
		if at < 0 {
			t.Fatalf("%s has no Advanced row", rel)
		}
		end := strings.Index(source[at:], ")")
		if strings.Contains(source[at:at+end], "selectedLocation") {
			t.Errorf("%s still gives the Advanced row the connection's location", rel)
		}
	}
	row := advancedFunction(t, ui, "fun AdvancedSettingsRow(")
	if strings.Contains(row, "selectedLocation") {
		t.Error("the Advanced row still takes the connection's location")
	}
}

// The editor draws the panel's readout as soon as the panel opens, before its
// first event, so it never waits for one; the sdk's first readout carries the
// local state's settings. The opening reading (GetSnapshot right after the
// controller starts) is requested as the panel opens and read off the main
// thread (openLiveReadings, which requests it after start); the listener's
// reports each ask for one more, and every reading is drawn as it is: the app
// gates none on Loaded.
func TestAdvancedEditorDrawsTheFirstSnapshotAtOnce(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	open := advancedFunction(t, model, "private fun openController(")
	advancedContainsInOrder(t, "openController", open,
		"val vc = device.openAdvancedSettingsViewController() ?: return",
		"readings = openLiveReadings(",
		"read = { readAdvancedSettings(vc) },",
		"snapshot = reading",
		"controllerSub = vc.addListener { request() }",
		"vc.start()",
	)
	live := advancedFunction(t, advancedKotlin(t, "ConflatedSnapshot.kt"), "internal fun <T> openLiveReadings(")
	advancedContainsInOrder(t, "openLiveReadings", live,
		"subscribe { snapshot.request() }",
		"start()",
		"snapshot.request()",
	)
	if strings.Contains(model, "it.loaded") || strings.Contains(model, ".loaded") {
		t.Error("the editor waits for a loaded snapshot before it draws")
	}
}

// The drawer row's chips are the panel snapshot's (sdk 654649d9: a panel
// kept open asks nothing of the network, and its first readout carries the
// stored chips): the row holds the panel open while it shows, and nothing
// reads the local state's summary any more. The carrier picker wants the
// carriers while it shows (SetCarriersWanted), the panel's only network ask;
// a panel opened again on a new device keeps that wish.
func TestAdvancedChipsAreThePanels(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	for _, gone := range []string{"advancedSummary", "LocalState", "localState", "addAdvancedProviderSettingsChangeListener", "chipReads", "readChips", "followChips"} {
		if advancedHasName(model, gone) {
			t.Errorf("AdvancedSettingsViewModel still reads the local state (%s)", gone)
		}
	}
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	row := advancedFunction(t, ui, "fun AdvancedSettingsRow(")
	advancedContainsInOrder(t, "the row's panel", row,
		"DisposableEffect(viewModel) {",
		"viewModel.openPanel()",
		"onDispose { viewModel.closePanel() }",
		"val chipTexts = viewModel.snapshot?.chips.orEmpty().mapNotNull { advancedChipText(it) }",
	)
	advancedContainsInOrder(t, "the panel's holders", model,
		"fun openPanel() {",
		"holders += 1",
		"openController()",
		"fun closePanel() {",
		"holders = maxOf(0, holders - 1)",
		"if (holders == 0) {",
		"closeController()",
		"fun setCarriersWanted(wanted: Boolean) {",
		"carriersWanted = wanted",
		"controller?.setCarriersWanted(wanted)",
		"private fun openController() {",
		"vc.start()",
		"if (carriersWanted) {",
		"vc.setCarriersWanted(true)",
	)
}

// The Carrier and Fixed IP backup rows pick, or grey out with a note, as the
// panel says (sdk 654649d9: CarrierEnabled and CarrierReason,
// FixedIpBackupEnabled and FixedIpBackupReason). Each reason reads its own
// note: Unique IP's "Not used while Unique IP is on." (which the sdk puts
// first) and Fixed IP off's "Works with Fixed IP on." (the backup row's
// only). The app's own rules are gone: no row reads Unique IP or the drawer's
// Fixed IP switch to decide whether it picks.
func TestAdvancedRowsFollowTheSnapshotsReasons(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	advancedContainsInOrder(t, "the carrier row", sheet,
		"label = stringResource(id = R.string.advanced_carrier),",
		"enabled = snapshot.carrierEnabled,",
		"val carrierReason = advancedRowReasonText(snapshot.carrierReason)",
		"if (carrierReason != null) {",
		"AdvancedNote(carrierReason)",
		"} else if (snapshot.exitFilterStatus == Sdk.ExitFilterStatusCarrierUnsupported) {",
	)
	advancedContainsInOrder(t, "the backup row", sheet,
		"label = stringResource(id = R.string.advanced_backup_exit),",
		"enabled = snapshot.fixedIpBackupEnabled,",
		"advancedRowReasonText(snapshot.fixedIpBackupReason)",
	)
	if !strings.Contains(ui, "private fun advancedRowReasonText(") {
		t.Fatal("the editor has no note for a greyed row's reason")
	}
	reason := advancedFunction(t, ui, "private fun advancedRowReasonText(")
	advancedContainsInOrder(t, "the reasons' notes", reason,
		"when (reason) {",
		"Sdk.AdvancedRowReasonUniqueIp -> stringResource(id = R.string.advanced_unused_with_unique_ip)",
		"Sdk.AdvancedRowReasonFixedIpOff -> stringResource(id = R.string.advanced_works_with_fixed_ip_on)",
		"else -> null",
	)
	// no rule of the app's own: Unique IP only on its switch, no Fixed IP gate
	exitAt := strings.Index(ui, "private fun AdvancedExitTypeSection(")
	exitEnd := exitAt + len(advancedFunction(t, ui, "private fun AdvancedExitTypeSection("))
	outside := ui[:exitAt] + ui[exitEnd:]
	if strings.Contains(outside, "snapshot.uniqueIp") {
		t.Error("a row still decides by Unique IP itself")
	}
	if strings.Contains(ui, "fixedIpBackupAvailable") || advancedHasName(ui, "fixedIp") {
		t.Error("the backup row still decides by Fixed IP itself")
	}
	for _, rel := range []string{"ui/connect/ConnectActions.kt", "ui/connect/ConnectScreen.kt"} {
		source := advancedKotlin(t, rel)
		at := strings.Index(source, "AdvancedSettingsRow(")
		if at < 0 {
			t.Fatalf("%s has no Advanced row", rel)
		}
		end := strings.Index(source[at:], ")")
		if strings.Contains(source[at:at+end], "fixedIp") {
			t.Errorf("%s still gives the Advanced row the Fixed IP switch", rel)
		}
	}
}

// The panel is read off the main thread, as the stats screens' readings are
// (factury crash/android A12; android 48becf2ec, 64017915d). Each reading
// takes every value and list off the gomobile snapshot
// (readAdvancedSettings, AdvancedSettingsReading.kt), on Dispatchers.Default
// through openLiveReadings, and the main thread publishes it. The screens draw
// the reading. Before, they drew the gomobile snapshot, so every value, list
// item and row field was a call over JNI on the main thread at each redraw,
// and the speed check redraws at each of its reports.
func TestAdvancedPanelIsReadOffTheMainThread(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")

	if !strings.Contains(model, "private fun openController(") {
		t.Fatal("AdvancedSettingsViewModel has no openController")
	}
	open := advancedFunction(t, model, "private fun openController(")
	advancedContainsInOrder(t, "the panel's readings", open,
		"readings = openLiveReadings(",
		"scope = viewModelScope,",
		"readContext = Dispatchers.Default,",
		"read = { readAdvancedSettings(vc) },",
		"publish = { reading ->",
		"if (controller === vc && reading != null) {",
		"snapshot = reading",
		"subscribe = { request ->",
		"controllerSub = vc.addListener { request() }",
		"start = {",
		"vc.start()",
	)
	if !strings.Contains(advancedFunction(t, model, "private fun closeController("), "readings?.close()") {
		t.Error("closing the panel leaves its readings open")
	}
	if !strings.Contains(model, "var snapshot by mutableStateOf<AdvancedSettingsReading?>(null)") {
		t.Error("the view model does not publish the panel's reading")
	}
	// the view model reads no value of the snapshot on the main thread
	for _, onMain := range []string{"vc.snapshot", "snapshot = next", "AdvancedSettingsSnapshot"} {
		if strings.Contains(model, onMain) {
			t.Errorf("AdvancedSettingsViewModel reads the panel's snapshot on the main thread (%s)", onMain)
		}
	}

	// the reading takes every list off the gomobile objects, and copies
	reading := advancedKotlin(t, "ui/connect/AdvancedSettingsReading.kt")
	read := advancedFunction(t, reading, "internal fun readAdvancedSettings(")
	advancedContainsInOrder(t, "readAdvancedSettings", read,
		"val snapshot = vc.snapshot ?: return null",
		"chips = advancedSummaryChips(snapshot.chips),",
		"carriers = advancedCarriers(snapshot.carriers).map { carrier ->",
		"speedRows = advancedSpeedRows(snapshot.speedRows).map { row ->",
		"clientId = row.clientId?.idStr.orEmpty(),",
	)
	for _, rule := range []string{"roundToInt", "* 8 / 1e6", "providerPlaceLabel", "canBeFixedIpBackup", "localState", "LocalState"} {
		if strings.Contains(reading, rule) {
			t.Errorf("AdvancedSettingsReading.kt holds a rule of its own: %s", rule)
		}
	}

	// the screens draw the reading: no gomobile snapshot, list or row
	for _, gomobile := range []string{"AdvancedSettingsSnapshot", "advancedSummaryChips(", "advancedCarriers(", "advancedSpeedRows(", ".idStr", "import com.bringyour.sdk.AdvancedSpeedRow", "import com.bringyour.sdk.AdvancedCarrier"} {
		if strings.Contains(ui, gomobile) {
			t.Errorf("AdvancedSettings.kt draws the gomobile %s", gomobile)
		}
	}
	for _, typed := range []string{
		"private fun AdvancedSpeedCheckRow(row: AdvancedSpeedRowReading)",
		"snapshot: AdvancedSettingsReading,",
	} {
		if !strings.Contains(ui, typed) {
			t.Errorf("AdvancedSettings.kt lost %q", typed)
		}
	}
}
