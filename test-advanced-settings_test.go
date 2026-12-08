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

// The row is the last of the drawer's provider controls, after the post
// quantum switch, in both of the drawer's arrangements.
func TestAdvancedRowIsUnderTheDrawersControls(t *testing.T) {
	actions := advancedKotlin(t, "ui/connect/ConnectActions.kt")
	options := advancedFunction(t, actions, "internal fun ConnectOptions(")
	advancedContainsInOrder(t, "ConnectOptions", options,
		"advanced: @Composable () -> Unit = {},",
		"SingleChoiceSegmentedButtonRow(",
		"R.string.fixed_ip",
		"R.string.strong_anonymization",
		"R.string.post_quantum_encryption",
		"checked = postQuantumEncryption,",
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
		"fixedIp = fixedIpSize,",
		"isPro = currentPlan == Plan.Supporter,",
	)
	advancedContainsInOrder(t, "the stacked pane's options", screen,
		"advanced = {",
		"AdvancedSettingsRow(",
		"navController = navController,",
		"fixedIp = connectViewModel.fixedIpSize,",
		"isPro = isPro,",
	)
}

// The row: "Advanced", the summary's chips in its order, a chevron; a tap
// opens the editor. A chip's words are the localizations' for its kind, and
// a kind the app does not know shows none.
func TestAdvancedRowChips(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	row := advancedFunction(t, ui, "fun AdvancedSettingsRow(")
	advancedContainsInOrder(t, "AdvancedSettingsRow", row,
		"val chipTexts = viewModel.state?.chips.orEmpty().mapNotNull { advancedChipText(it) }",
		"HorizontalDivider(color = MainBorderBase)",
		".clickable { editorOpen = true }",
		"stringResource(id = R.string.advanced)",
		"FlowRow(",
		"chipTexts.forEach { text -> AdvancedChip(text) }",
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
		"else -> null",
	} {
		if !strings.Contains(chip, line) {
			t.Errorf("advancedChipText lost %q", line)
		}
	}
	// the chips are the sdk's summary, read whole: the app adds none of its own
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	read := advancedFunction(t, model, "private fun read(")
	advancedContainsInOrder(t, "the summary's read", read,
		"val summary = localState.advancedSummary",
		"for (i in 0 until (summary?.len() ?: 0L)) {",
		"val item = summary?.get(i) ?: continue",
		"kind = item.kind,",
		"chips = chips,",
	)
}

// The editor: the mock's sections in order, Fixed IP's backup only with
// Fixed IP on, then Reset to defaults and Done.
func TestAdvancedEditorSections(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	advancedContainsInOrder(t, "the editor", sheet,
		"viewModel.openSpeedCheck()",
		"onDispose { viewModel.closeSpeedCheck() }",
		"containerColor = SheetBackground,",
		"contentDescription = stringResource(id = R.string.close)",
		"stringResource(id = R.string.advanced)",
		"AdvancedProvidersSection(state, viewModel)",
		"AdvancedExitTypeSection(",
		"AdvancedSpeedCheckSection(",
		"speedCheck = viewModel.speedCheck,",
		"test = viewModel::testConnectedProviders,",
		"removeSlow = viewModel::removeSlowProviders,",
		"R.string.advanced_mobile_carrier",
		"R.string.advanced_carrier",
		"R.string.advanced_carrier_any",
		"if (viewModel.exitFilterStatus == Sdk.ExitFilterStatusCarrierUnsupported) {",
		"R.string.advanced_carrier_note",
		"R.string.advanced_excluded_locations",
		"R.string.excluded_exit_locations",
		"navController.navigate(Route.ExcludedExitLocations)",
		"R.string.advanced_excluded_locations_note",
		"R.string.advanced_fixed_ip_backup",
		"R.string.advanced_backup_exit",
		"?: stringResource(id = R.string.none),",
		"R.string.advanced_fixed_ip_backup_note",
		"viewModel.resetToDefaults()",
		"R.string.advanced_reset_defaults",
		"onClick = close,",
		"R.string.done",
	)
	providers := advancedFunction(t, ui, "private fun AdvancedProvidersSection(")
	advancedContainsInOrder(t, "the providers section", providers,
		"R.string.site_app_providers",
		"R.string.advanced_min_providers",
		"value = state.minProviders,",
		"canFewer = state.minProvidersLowerBound < state.minProviders,",
		"canMore = state.minProviders < state.minProvidersUpperBound,",
		"step = viewModel::stepMinProviders,",
		"R.string.advanced_max_providers",
		"value = state.maxProviders,",
		"canFewer = state.maxProvidersLowerBound < state.maxProviders,",
		"canMore = state.maxProviders < state.maxProvidersUpperBound,",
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
		"val running = speedCheck?.running == true",
		"val connected = speedCheck?.connected == true",
		"val rows = speedCheck?.rows.orEmpty()",
		"R.string.advanced_speed_check",
		"R.string.advanced_speed_check_note",
		"onClick = if (running) stop else test,",
		"enabled = running || (speedCheck != null && connected && rows.isNotEmpty()),",
		"R.string.advanced_speed_stop else R.string.advanced_test_providers",
		"if (speedCheck == null) {",
		"} else if (!connected) {",
		"R.string.advanced_speed_connect_first",
		"} else if (rows.isEmpty()) {",
		"R.string.conn_finding_providers",
		"} else {",
		"AdvancedSpeedRow(row, running)",
		"val canRemove = speedCheck?.hasSlowProviders == true && !running",
		"TextButton(onClick = removeSlow, enabled = canRemove) {",
		"R.string.advanced_remove_slow_providers",
	)
	// the carriers, with their providers
	carriers := advancedFunction(t, ui, "private fun AdvancedCarrierPicker(")
	advancedContainsInOrder(t, "the carrier picker", carriers,
		`val any = CarrierChoice(carrierId = "", carrierName = "", providerCount = 0)`,
		"for (carrier in listOf(any) + carriers) {",
		"selected = carrier.carrierId == carrierId,",
		"R.string.advanced_carrier_any",
		"id = R.plurals.widget_provider_count,",
		"count = carrier.providerCount,",
	)
	if !strings.Contains(sheet, "LaunchedEffect(selectedLocation) {\n            viewModel.loadCarriers(selectedLocation)") {
		t.Error("the carrier picker does not ask for the carriers of the connection's location")
	}
}

// Without Pro, turning on residential exits only or unique IP opens the
// app's upgrade screen (its feature gate entry); turning one off needs no Pro.
// The sdk's exit filter status explains an exit type it cannot meet.
func TestAdvancedExitTypeIsPro(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	exit := advancedFunction(t, ui, "private fun AdvancedExitTypeSection(")
	advancedContainsInOrder(t, "the exit type", exit,
		"title = stringResource(id = R.string.advanced_exit_type),",
		"badge = { AdvancedProBadge() },",
		"R.string.advanced_residential_only",
		"R.string.advanced_residential_only_note",
		"checked = state.residentialOnly,",
		"if (isPro || state.residentialOnly) {",
		"setResidentialOnly(!state.residentialOnly)",
		`upgrade("")`,
		"R.string.advanced_unique_ip",
		"R.string.advanced_unique_ip_note",
		"checked = state.uniqueIp,",
		"if (isPro || state.uniqueIp) {",
		"setUniqueIp(!state.uniqueIp)",
		"upgrade(Sdk.PaywallFeatureUniqueExit)",
		"when (exitFilterStatus) {",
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
	for _, line := range []string{"R.string.supporter", "color = ReferralGoldInk,", ".background(ProGold, RoundedCornerShape(8.dp))"} {
		if !strings.Contains(badge, line) {
			t.Errorf("the Pro badge lost %q", line)
		}
	}
}

// Fixed IP's backup: None, or a place or exit from the locations list; the sdk
// decides what can be one, and best available leaves none.
func TestAdvancedFixedIpBackup(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	if !strings.Contains(sheet, "viewModel.setFixedIpBackup(location?.takeIf { viewModel.canBeFixedIpBackup(it) })") {
		t.Error("the backup picker does not ask the sdk what can be Fixed IP's backup")
	}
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
	if !strings.Contains(model, "fun canBeFixedIpBackup(location: ConnectLocation): Boolean = Sdk.canBeFixedIpBackup(location)") {
		t.Error("the view model does not ask the sdk what can be Fixed IP's backup")
	}
}

// Every value is the sdk's: each change is a LocalState call, off the main
// thread, one at a time in order; a stepper step reads the stored count when
// it runs. The state is read again when the sdk's listener fires and when the
// device changes. The app keeps no count or bound of its own.
func TestAdvancedValuesAreTheSdks(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	for _, line := range []string{
		"private val sdkWork = Channel<() -> Unit>(Channel.UNLIMITED)",
		"viewModelScope.launch(Dispatchers.IO) {",
		"for (work in sdkWork) {",
		"deviceManager.asyncLocalState?.localState?.let(work)",
		"localState?.addAdvancedProviderSettingsChangeListener {",
		"reload()",
		"removeDeviceChangeListener = deviceManager.addDeviceChangeListener {",
		"viewModelScope.launch(Dispatchers.Main) {",
		"localState.setMinProviders(localState.minProviders + step)",
		"localState.setMaxProviders(localState.maxProviders + step)",
		"localState.setResidentialOnly(residentialOnly)",
		"localState.setUniqueIp(uniqueIp)",
		"localState.setCarrier(carrierId, carrierName)",
		"localState.setFixedIpBackup(location)",
		"localState.resetAdvancedToDefaults()",
		"minProviders = localState.minProviders.toInt(),",
		"maxProviders = localState.maxProviders.toInt(),",
		"minProvidersLowerBound = localState.minProvidersLowerBound.toInt(),",
		"minProvidersUpperBound = localState.minProvidersUpperBound.toInt(),",
		"maxProvidersLowerBound = localState.maxProvidersLowerBound.toInt(),",
		"maxProvidersUpperBound = localState.maxProvidersUpperBound.toInt(),",
		"residentialOnly = localState.residentialOnly,",
		"uniqueIp = localState.uniqueIp,",
		"carrierId = localState.carrierId,",
		"carrierName = localState.carrierName,",
		"fixedIpBackup = localState.fixedIpBackup,",
		"advancedSub?.close()",
		"exitFilterSub?.close()",
		"closeSpeedCheck()",
		"sdkWork.close()",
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

// The connection's profile is the sdk's: built from the drawer's options and
// the advanced provider settings, and again on every change of them; Fixed
// IP's switch reads the sdk's answer.
func TestAdvancedProfileIsTheSdks(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/ConnectViewModel.kt")
	update := model[strings.Index(model, "val updatePerformanceProfile: () -> Unit = {"):]
	update = update[:advancedBlockEnd(t, update, 0)+1]
	advancedContainsInOrder(t, "updatePerformanceProfile", update,
		"deviceManager.asyncLocalState?.localState?.let { localState ->",
		"deviceManager.performanceProfile = localState.buildPerformanceProfile(",
		"selectedWindowType.sdkWindowType,",
		"fixedIpSize,",
		"allowDirect,",
		"postQuantumEncryption,",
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
		"fixedIpSize = Sdk.isFixedIpPerformanceProfile(performanceProfile)",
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
	for _, key := range []string{"advanced", "close", "done", "none", "supporter", "site_app_providers", "widget_provider_count", "excluded_exit_locations", "dns_lookup_latency", "provide_share_speed_mbps"} {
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

// The sdk's milestone 2 (sdk b01066b9): the exit filter status from the device
// and its listener, the carriers from Api.FindProviderCarriers for the
// connection's location, and the speed check's view controller, held while
// the editor is open and read again on every signal. The speed shows in Mbps
// (bytes per second times 8 over a million); every rule (slow, what to remove)
// is the sdk's.
func TestAdvancedMilestoneTwo(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	for _, line := range []string{
		"var exitFilterStatus by mutableStateOf(Sdk.ExitFilterStatusNone)",
		"exitFilterSub = device?.addExitFilterStatusChangeListener { status ->",
		"val status = device.exitFilterStatus",
		"api.findProviderCarriers(Sdk.findProviderCarriersArgsForLocation(location)) { result, err ->",
		"carrierName = carrier.name,",
		"providerCount = carrier.providerCount.toInt(),",
		"if (request == carriersRequest) {",
		"val vc = device.openProviderSpeedCheckViewController() ?: return",
		"speedCheckSub = vc.addListener {",
		"reloadSpeedCheck(vc)",
		"vc.start()",
		"vc.stop()",
		"device?.closeViewController(vc)",
		"running = vc.running,",
		"tested = vc.tested,",
		"hasSlowProviders = vc.hasSlowProviders,",
		"latencyMillis = if (result.hasLatency) result.latencyMillis.roundToInt() else null,",
		"speedMbps = if (result.hasSpeed) (result.speedBytesPerSecond * 8 / 1e6).roundToInt() else null,",
		"slow = result.slow,",
		"sdkWork.trySend { vc.testConnectedProviders() }",
		"sdkWork.trySend { vc.removeSlowProviders() }",
	} {
		if !strings.Contains(model, line) {
			t.Errorf("AdvancedSettingsViewModel lost %q", line)
		}
	}
	// both drawer arrangements give the editor the connection's location
	actions := advancedKotlin(t, "ui/connect/ConnectActions.kt")
	screen := advancedKotlin(t, "ui/connect/ConnectScreen.kt")
	if !strings.Contains(actions, "selectedLocation = selectedLocation,\n                    )") ||
		!strings.Contains(screen, "selectedLocation = connectViewModel.selectedLocation,") {
		t.Error("the Advanced row does not get the connection's location")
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
// residential and carrier ones, and the Carrier and Fixed IP backup rows
// greyed out with a note while it is on, since the sdk ignores both then.
func TestAdvancedUniqueIp(t *testing.T) {
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	exit := advancedFunction(t, ui, "private fun AdvancedExitTypeSection(")
	advancedContainsInOrder(t, "the exit type's statuses", exit,
		"when (exitFilterStatus) {",
		"Sdk.ExitFilterStatusNoUniqueSupply ->",
		"AdvancedStatus(stringResource(id = R.string.advanced_no_unique_supply))",
		"Sdk.ExitFilterStatusUniqueRateLimited ->",
		"AdvancedStatus(stringResource(id = R.string.advanced_unique_rate_limited))",
	)
	sheet := advancedFunction(t, ui, "fun AdvancedSettingsSheet(")
	advancedContainsInOrder(t, "the carrier and the backup", sheet,
		"label = stringResource(id = R.string.advanced_carrier),",
		"enabled = !state.uniqueIp,",
		"if (state.uniqueIp) {",
		"AdvancedNote(stringResource(id = R.string.advanced_unused_with_unique_ip))",
		"} else if (viewModel.exitFilterStatus == Sdk.ExitFilterStatusCarrierUnsupported) {",
		"label = stringResource(id = R.string.advanced_backup_exit),",
		"enabled = fixedIp && !state.uniqueIp,",
		"if (state.uniqueIp) R.string.advanced_unused_with_unique_ip else R.string.advanced_fixed_ip_backup_note",
	)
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

// The speed check's live rows (owner, 2026-12-07: "we need to see a list of
// all the providers, and status updates in real time as the checks are
// running. there should be a remove icon next to each result to remove that
// provider, or use our normal swipe to reveal remove icon gesture on each
// result"). The sdk (sdk 7118bd0a) has a row for every connected provider from
// the start, in an order a test keeps, each with its state (waiting, testing
// its latency, testing its speed, done, no answer) and its latency and speed
// as they are measured; its listener fires on every change, and RemoveProvider
// drops a row at once. The editor shows the rows as soon as it opens, named as
// the provider list names a provider, each with its status until it is done
// and then its latency and speed, in the sdk's order; a row swipes to reveal
// the provider list's remove, and TalkBack offers it as the row's action.
// With no connection (the sdk's GetConnected, sdk b4eaf673) it says to connect
// first, and while a connection finds its providers it says so; both in place
// of the rows, with Test off.
func TestAdvancedSpeedCheckRows(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	advancedContainsInOrder(t, "the row states", model,
		"enum class ProviderSpeedRowState {",
		"WAITING,",
		"TESTING_LATENCY,",
		"TESTING_SPEED,",
		"DONE,",
		"NO_ANSWER,",
		"fun providerSpeedRowState(state: String?): ProviderSpeedRowState = when (state) {",
		"Sdk.ProviderSpeedStateTestingLatency -> ProviderSpeedRowState.TESTING_LATENCY",
		"Sdk.ProviderSpeedStateTestingSpeed -> ProviderSpeedRowState.TESTING_SPEED",
		"Sdk.ProviderSpeedStateDone -> ProviderSpeedRowState.DONE",
		"Sdk.ProviderSpeedStateNoAnswer -> ProviderSpeedRowState.NO_ANSWER",
		"else -> ProviderSpeedRowState.WAITING",
		"data class ProviderSpeedRow(",
		"val clientId: String,",
		"val place: String,",
		"val state: ProviderSpeedRowState,",
		"data class ProviderSpeedCheckState(",
		"val connected: Boolean,",
	)
	// not connected: the sdk's signal, read again on every change
	if !strings.Contains(model, "connected = vc.connected,") {
		t.Error("the speed check does not read the sdk's connected signal")
	}
	if strings.Contains(advancedKotlin(t, "ui/connect/AdvancedSettings.kt"), "advanced_speed_check_empty") {
		t.Error("the speed check still says to run a test before its rows show")
	}
	reload := advancedFunction(t, model, "private fun reloadSpeedCheck(")
	advancedContainsInOrder(t, "the rows' read", reload,
		"val results = vc.results",
		"for (i in 0 until (results?.len() ?: 0L)) {",
		"clientId = result.clientId?.idStr ?: continue,",
		"place = providerPlaceLabel(",
		"city = result.city.orEmpty(),",
		"region = result.region.orEmpty(),",
		"country = result.country.orEmpty(),",
		"state = providerSpeedRowState(result.state),",
		"latencyMillis = if (result.hasLatency) result.latencyMillis.roundToInt() else null,",
	)
	// the sdk's order, as it is: the rows never reorder
	for _, reorder := range []string{"sorted", "sortBy", "sortWith", "reversed", "shuffled", "groupBy"} {
		if strings.Contains(reload, reorder) {
			t.Errorf("the speed check reorders its rows (%s)", reorder)
		}
	}
	remove := advancedFunction(t, model, "fun removeSpeedCheckProvider(")
	if !strings.Contains(remove, "fun removeSpeedCheckProvider(clientId: String)") || !strings.Contains(remove, "sdkWork.trySend { vc.removeProvider(clientId) }") {
		t.Errorf("a row's remove is not the sdk's RemoveProvider: %s", remove)
	}

	// named as the provider list names a provider
	list := advancedKotlin(t, "ui/connect/providerlocations/ProviderLocationsScreen.kt")
	for _, line := range []string{
		"fun placeLabel(row: ProviderLocationRow): String =\n    providerPlaceLabel(city = row.city, region = row.region, country = row.country)",
		"fun providerPlaceLabel(city: String, region: String, country: String): String =\n    listOf(city, region, country)",
		"placeLabel(row).ifEmpty { stringResource(R.string.provider_location_unknown) }",
	} {
		if !strings.Contains(list, line) {
			t.Errorf("the provider list lost %q", line)
		}
	}

	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	speed := advancedFunction(t, ui, "private fun AdvancedSpeedCheckSection(")
	// the rows show from the start, not once a test has run
	if strings.Contains(speed, "tested") {
		t.Error("the speed check waits for a test before it shows its rows")
	}
	advancedContainsInOrder(t, "the speed check's rows", speed,
		"val removeLabel = stringResource(id = R.string.advanced_remove_provider)",
		"rows.forEach { row ->",
		"key(row.clientId) {",
		"SwipeToRevealRow(",
		"onAction = { removeProvider(row.clientId) },",
		"accessibilityLabel = removeLabel,",
		"mergeDescendants = true,",
		"containerColor = SheetCardBackground,",
		"AdvancedSpeedRow(row, running)",
	)
	if !strings.Contains(ui, "removeProvider = viewModel::removeSpeedCheckProvider,") {
		t.Error("the editor does not wire a row's remove")
	}
	row := advancedFunction(t, ui, "private fun AdvancedSpeedRow(")
	advancedContainsInOrder(t, "a speed check row", row,
		"val place = row.place.ifEmpty { stringResource(id = R.string.provider_location_unknown) }",
		"R.string.dns_lookup_latency, it",
		"R.string.provide_share_speed_mbps, it",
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
// line 1 in the primary text; "42 ms · 24 Mbps" on line 2 in the secondary
// text with tabular figures, a pending value a dash with its unit kept;
// faint before any measure with no test running; the warning color and Slow
// for a slow provider; No answer in its place for a provider that answered no
// ping. One indicator at the right edge in a 20dp box always reserved: a ring
// with the measure's progress while it is taken, the spinner while a running
// test has yet to take a value, and nothing otherwise. TalkBack reads the row
// as one item, the place and then the state or the values, in the existing
// strings. The per-measure rings and dashes are gone.
func TestAdvancedSpeedCheckRowLayout(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	for _, gone := range []string{"SpeedMeasure", "fun latencyMeasure(", "fun speedMeasure("} {
		if strings.Contains(model, gone) {
			t.Errorf("AdvancedSettingsViewModel.kt still has the per-measure %q", gone)
		}
	}
	// the indicator, one state at a time
	advancedContainsInOrder(t, "the row's indicator", model,
		"enum class SpeedMetric { LATENCY, SPEED }",
		"sealed interface SpeedRowIndicator {",
		"data class Measuring(val metric: SpeedMetric, val progress: Float) : SpeedRowIndicator",
		"data object Queued : SpeedRowIndicator",
		"data object None : SpeedRowIndicator",
		"fun speedRowIndicator(row: ProviderSpeedRow, running: Boolean): SpeedRowIndicator = when {",
		// testing its latency: the ring with the latency's progress
		"row.state == ProviderSpeedRowState.TESTING_LATENCY ->",
		"SpeedRowIndicator.Measuring(SpeedMetric.LATENCY, row.latencyProgress.coerceIn(0f, 1f))",
		// testing its speed: the ring with the speed's progress
		"row.state == ProviderSpeedRowState.TESTING_SPEED ->",
		"SpeedRowIndicator.Measuring(SpeedMetric.SPEED, row.speedProgress.coerceIn(0f, 1f))",
		// a running test, a value pending and no measure taken: the spinner
		"running && row.state == ProviderSpeedRowState.WAITING && (row.latencyMillis == null || row.speedMbps == null) ->",
		"SpeedRowIndicator.Queued",
		// done, no answer, idle: nothing
		"else -> SpeedRowIndicator.None",
	)
	// the values line's tone, one state at a time
	advancedContainsInOrder(t, "the values line's tone", model,
		"enum class SpeedLineTone { NORMAL, FAINT, WARNING }",
		"fun speedLineTone(row: ProviderSpeedRow, running: Boolean): SpeedLineTone = when {",
		"row.state == ProviderSpeedRowState.NO_ANSWER -> SpeedLineTone.WARNING",
		"row.state == ProviderSpeedRowState.DONE && row.slow -> SpeedLineTone.WARNING",
		"!running && row.latencyMillis == null && row.speedMbps == null &&",
		"row.state != ProviderSpeedRowState.TESTING_LATENCY && row.state != ProviderSpeedRowState.TESTING_SPEED ->",
		"SpeedLineTone.FAINT",
		"else -> SpeedLineTone.NORMAL",
	)
	if !strings.Contains(model, "latencyProgress = result.latencyProgress.toFloat(),") || !strings.Contains(model, "speedProgress = result.speedProgress.toFloat(),") {
		t.Error("the rows do not read the sdk's progress")
	}

	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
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
	row := advancedFunction(t, ui, "private fun AdvancedSpeedRow(")
	advancedContainsInOrder(t, "the row's values line", row,
		"val indicator = speedRowIndicator(row, running)",
		"val tone = speedLineTone(row, running)",
		"val latencyText = latencyValue ?: pendingValue(stringResource(id = R.string.dns_lookup_latency))",
		"val speedText = speedValue ?: pendingValue(stringResource(id = R.string.provide_share_speed_mbps))",
		// no answer replaces the line; slow appends Slow; else the two values
		"row.state == ProviderSpeedRowState.NO_ANSWER -> noAnswer",
		`row.state == ProviderSpeedRowState.DONE && row.slow -> "$latencyText · $speedText · $slow"`,
		`else -> "$latencyText · $speedText"`,
		"SpeedLineTone.WARNING -> Amber",
		"SpeedLineTone.FAINT -> TextFaint",
		"SpeedLineTone.NORMAL -> TextMuted",
	)
	advancedContainsInOrder(t, "the row's spoken words", row,
		"val latencyLabel = stringResource(id = R.string.advanced_latency)",
		"val speedLabel = stringResource(id = R.string.advanced_speed)",
		"val waiting = stringResource(id = R.string.advanced_speed_waiting)",
		"val testingLatency = stringResource(id = R.string.advanced_speed_testing_latency)",
		"val testingSpeed = stringResource(id = R.string.advanced_speed_testing_speed)",
		"add(place)",
		"is SpeedRowIndicator.Measuring -> {",
		"val testing = if (indicator.metric == SpeedMetric.LATENCY) testingLatency else testingSpeed",
		`add("$testing ${NumberFormat.getPercentInstance().format(indicator.progress.toDouble())}")`,
		"SpeedRowIndicator.Queued -> add(waiting)",
		"add(noAnswer)",
		`latencyValue?.let { add("$latencyLabel $it") }`,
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
		"Spacer(modifier = Modifier.width(12.dp))",
		"Box(modifier = Modifier.size(SpeedIndicatorBox), contentAlignment = Alignment.Center) {",
		"is SpeedRowIndicator.Measuring -> CircularProgressIndicator(",
		"progress = { indicator.progress },",
		"color = ButtonBlue,",
		"trackColor = TextMuted.copy(alpha = 0.24f),",
		"SpeedRowIndicator.Queued -> CircularProgressIndicator(",
		"color = ButtonBlue,",
		"trackColor = TextMuted.copy(alpha = 0.24f),",
		"SpeedRowIndicator.None -> {}",
	)
	// the queued spinner is indeterminate
	queuedAt := strings.Index(row, "SpeedRowIndicator.Queued -> CircularProgressIndicator(")
	if queuedAt < 0 {
		t.Fatal("the row has no queued spinner")
	}
	queuedEnd := strings.Index(row[queuedAt:], "SpeedRowIndicator.None -> {}")
	if queuedEnd < 0 {
		t.Fatal("the row's indicator has no empty state")
	}
	queued := row[queuedAt : queuedAt+queuedEnd]
	if strings.Contains(queued, "progress =") {
		t.Error("the queued spinner shows progress")
	}
	// the place is always the primary text: a slow row says so on its values line
	if strings.Contains(row, "if (row.slow) Amber else TextPrimary") {
		t.Error("the place still turns the warning color for a slow provider")
	}
	// nothing after the indicator but the swipe's remove
	section := advancedFunction(t, ui, "private fun AdvancedSpeedCheckSection(")
	if !strings.Contains(section, "SwipeToRevealRow(") || !strings.Contains(section, "AdvancedSpeedRow(row, running)") {
		t.Error("the rows lost their swipe-to-reveal remove")
	}
	if strings.Contains(section, "R.string.widget_provider") {
		t.Error("the rows still have the table's column headings")
	}
}

// The Fixed IP backup in every mode (owner, 2026-12-07): its section shows
// whether Fixed IP is on or not, its row greyed out and not tappable without
// Fixed IP, and still showing the backup or None, over the backup's note; a
// unique exit keeps its own note. No new strings.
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
		"value = state.fixedIpBackup?.let { locationDisplayName(it) }",
		"?: stringResource(id = R.string.none),",
		"onClick = { backupPickerOpen = true },",
		"enabled = fixedIp && !state.uniqueIp,",
		"if (state.uniqueIp) R.string.advanced_unused_with_unique_ip else R.string.advanced_fixed_ip_backup_note",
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
	if !strings.Contains(string(english), `<string name="advanced_fixed_ip_backup_note">Used only if the fixed exit goes offline. Works with Fixed IP on.</string>`) {
		t.Error("the backup's note changed")
	}
}

// Stop testing (owner, 2026-12-07: ""speed check" testing button needs to
// turn into a "stop testing" when testing is running. There needs to be a way
// to stop testing"): while a test runs (the sdk's GetRunning) the Test button
// reads Stop testing in the secondary style and stops the test (the sdk's
// StopTest); idle, it is the Test button as before, off without a connection
// or its providers. It keeps its place and size: one button, its width the
// card's and its height the buttons' least. TalkBack hears that a test runs
// as its state.
func TestAdvancedSpeedCheckStop(t *testing.T) {
	model := advancedKotlin(t, "ui/connect/AdvancedSettingsViewModel.kt")
	stop := advancedFunction(t, model, "fun stopSpeedCheck(")
	if !strings.Contains(stop, "val vc = speedCheckVc ?: return") || !strings.Contains(stop, "sdkWork.trySend { vc.stopTest() }") {
		t.Errorf("Stop testing is not the sdk's StopTest: %s", stop)
	}
	ui := advancedKotlin(t, "ui/connect/AdvancedSettings.kt")
	if !strings.Contains(ui, "stop = viewModel::stopSpeedCheck,") {
		t.Error("the editor does not wire Stop testing")
	}
	section := advancedFunction(t, ui, "private fun AdvancedSpeedCheckSection(")
	advancedContainsInOrder(t, "the test button", section,
		"val running = speedCheck?.running == true",
		"val testing = stringResource(id = R.string.advanced_testing_providers)",
		"URButton(",
		"onClick = if (running) stop else test,",
		"style = if (running) ButtonStyle.SECONDARY else ButtonStyle.OUTLINE,",
		// idle, a test needs a connection and its providers; running, Stop is always on
		"enabled = running || (speedCheck != null && connected && rows.isNotEmpty()),",
		".fillMaxWidth()",
		".semantics { if (running) stateDescription = testing },",
		"id = if (running) R.string.advanced_speed_stop else R.string.advanced_test_providers",
		"color = if (running) InkBlack else TextPrimary",
	)
	// one button: the same one in both states, so nothing jumps
	if strings.Count(section, "URButton(") != 1 {
		t.Error("the speed check has more than one test button")
	}
	// the secondary style keeps the outline's size: the same least height and a 1dp edge
	button := advancedKotlin(t, "ui/components/URButton.kt")
	for _, line := range []string{
		".border(1.dp, SecondaryButtonBorder, RoundedCornerShape(12.dp))",
		".border(1.dp, borderColor ?: ControlOutline, RoundedCornerShape(12.dp))",
		"Modifier.defaultMinSize(minHeight = 48.dp)",
	} {
		if !strings.Contains(button, line) {
			t.Errorf("URButton lost %q", line)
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
