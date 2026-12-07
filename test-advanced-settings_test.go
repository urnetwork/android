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
		"if (fixedIp) {",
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
		"R.string.advanced_speed_check",
		"R.string.advanced_speed_check_note",
		"onClick = test,",
		"enabled = speedCheck != null && !running,",
		"R.string.advanced_testing_providers else R.string.advanced_test_providers",
		"R.string.widget_provider",
		"R.string.advanced_latency",
		"R.string.advanced_speed",
		"if (speedCheck?.tested != true || rows.isEmpty()) {",
		"R.string.advanced_speed_check_empty",
		"val color = if (row.slow) Amber else TextPrimary",
		"R.string.dns_lookup_latency, it",
		"R.string.provide_share_speed_mbps, it",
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
		"WindowType.AUTO -> Sdk.WindowTypeAuto",
		"WindowType.QUALITY -> Sdk.WindowTypeQuality",
		"WindowType.SPEED -> Sdk.WindowTypeSpeed",
		"deviceManager.performanceProfile = localState.buildPerformanceProfile(",
		"windowType,",
		"fixedIpSize,",
		"allowDirect,",
		"postQuantumEncryption,",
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
	for _, key := range []string{"advanced", "close", "done", "none", "supporter", "site_app_providers", "widget_provider", "widget_provider_count", "excluded_exit_locations", "dns_lookup_latency", "provide_share_speed_mbps"} {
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
		"enabled = !state.uniqueIp,",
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
