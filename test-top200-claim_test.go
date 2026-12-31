package main

import (
	"encoding/xml"
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"sort"
	"strings"
	"testing"
)

// The one-tap Top 200 spot and Convert to TAO on Android (apple/BTEASY.md). The
// sdk decides every state, text, button and moment (SnFleetClaimViewController,
// BittensorConvertViewController); the app keeps the spot's key, draws the
// snapshots, and calls the actions. What these rules protect:
//   - a second spot key loses the first one's spot, so the store says there is
//     no key only when there certainly is none, and an account deletion is the
//     one thing that removes it
//   - the claim belongs to the signed-in device, not to a screen
//   - the tile claims only while the sdk says its button may
//   - a conversion is confirmed only for the amount in the field
//   - every text id the sdk names has its words, with the arguments they take
//
// The app is Kotlin that can't run here, so these read it, with its comments
// blanked so prose can't satisfy a check. The rules that need no device run in
// the app's unit tests (SnFleetSeedFilesTest, DeviceSnapshotsTest,
// Top200ClaimTest, Top200WalletFlowTest, BittensorConvertTest).
// Run: GOWORK=off go test -count=1 test-top200-claim_test.go

const top200ClaimMain = "app/app/src/main/java/com/bringyour/network"

func top200ClaimRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// The file's Kotlin with its comments blanked.
func top200ClaimRead(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(top200ClaimRoot(t), name))
	if err != nil {
		t.Fatal(err)
	}
	return top200ClaimCode(string(data))
}

func top200ClaimWallet(t *testing.T, name string) string {
	t.Helper()
	return top200ClaimRead(t, filepath.Join(top200ClaimMain, "ui/wallet", name))
}

// Line, block and doc comments outside string literals are dropped; line breaks are kept.
func top200ClaimCode(source string) string {
	var code strings.Builder
	for i := 0; i < len(source); {
		rest := source[i:]
		switch {
		case strings.HasPrefix(rest, "//"):
			end := strings.IndexByte(rest, '\n')
			if end < 0 {
				end = len(rest)
			}
			i += end
		case strings.HasPrefix(rest, "/*"):
			end := strings.Index(rest, "*/")
			if end < 0 {
				end = len(rest) - 2
			}
			code.WriteString(strings.Repeat("\n", strings.Count(rest[:end], "\n")))
			i += end + 2
		case rest[0] == '"':
			end := 1
			for end < len(rest) && rest[end] != '"' && rest[end] != '\n' {
				if rest[end] == '\\' {
					end++
				}
				end++
			}
			end = min(end+1, len(rest))
			code.WriteString(rest[:end])
			i += end
		default:
			code.WriteByte(rest[0])
			i++
		}
	}
	return code.String()
}

// The text from start up to end, which comes after it.
func top200ClaimBetween(t *testing.T, code string, start string, end string) string {
	t.Helper()
	from := strings.Index(code, start)
	if from < 0 {
		t.Fatalf("missing: %s", start)
	}
	length := strings.Index(code[from+len(start):], end)
	if length < 0 {
		t.Fatalf("missing after %s: %q", start, end)
	}
	return code[from : from+len(start)+length]
}

func top200ClaimHas(t *testing.T, where string, code string, wants ...string) {
	t.Helper()
	for _, want := range wants {
		if !strings.Contains(code, want) {
			t.Errorf("%s has no: %s", where, want)
		}
	}
}

// The app's Kotlin files that hold needle, every flavor's, tests aside.
func top200ClaimFilesWith(t *testing.T, needle string) []string {
	t.Helper()
	root := filepath.Join(top200ClaimRoot(t), "app/app/src")
	names := []string{}
	err := filepath.WalkDir(root, func(path string, entry fs.DirEntry, err error) error {
		if err != nil {
			return err
		}
		relative, _ := filepath.Rel(root, path)
		if entry.IsDir() {
			if strings.HasPrefix(relative, "test") || strings.HasPrefix(relative, "androidTest") {
				return filepath.SkipDir
			}
			return nil
		}
		if !strings.HasSuffix(path, ".kt") {
			return nil
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		if strings.Contains(top200ClaimCode(string(data)), needle) {
			names = append(names, filepath.Base(path))
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	return names
}

func TestTop200ClaimKeyIsAnItemOfItsOwn(t *testing.T) {
	store := top200ClaimWallet(t, "AndroidSnFleetClaimStore.kt")
	top200ClaimHas(t, "the store", store,
		// never backed up, and in no directory or alias of the payout key's
		`File(appContext.noBackupFilesDir, DIRECTORY)`,
		`DIRECTORY = "sn-fleet-hotkey"`,
		`KEY_ALIAS_PREFIX = "network.ur.sn-fleet-hotkey."`,
		`ANDROID_KEY_STORE = "AndroidKeyStore"`,
		`out.fd.sync()`,
		`Files.move(partial.toPath(), target)`,
		// the phrase as its own store answers whoever is signed in: that store keeps it under its owner, not the network
		`owner = networkId?.let { PayoutKeyOwner.active(appContext, it) },`,
		`store = AndroidBittensorLocalKeyStore.shared(appContext),`,
	)
	if strings.Contains(store, "keyPhrase(networkId)") {
		t.Error("the spot asks for the payout key by the network alone, under which none is kept")
	}
	payoutKey := top200ClaimWallet(t, "AndroidBittensorLocalKeyStore.kt")
	for _, name := range []string{"sn-fleet-hotkey", "network.ur.sn-fleet-hotkey."} {
		if strings.Contains(payoutKey, name) {
			t.Errorf("the payout key's store uses %s too", name)
		}
	}
	// no key is one answer, behind a file known not to exist, on a device that has secure storage
	if count := strings.Count(store, `""`); count != 2 {
		// the other is the empty separator of the file name's hash
		t.Errorf("the store has %d empty strings", count)
	}
	top200ClaimHas(t, "the store", store,
		`!storageUnlocked() -> Sdk.BittensorLocalKeyStoreUnavailable`,
		`Files.notExists(target) -> if (sealer.available()) "" else Sdk.BittensorLocalKeyStoreAbsent`,
	)
	for _, leak := range []string{"Log.", "println(", "SharedPreferences", "REPLACE_EXISTING", "printStackTrace", "e.message"} {
		if strings.Contains(store, leak) {
			t.Errorf("the store has %s", leak)
		}
	}
	if names := top200ClaimFilesWith(t, "HotkeySeed"); len(names) != 1 || names[0] != "AndroidSnFleetClaimStore.kt" {
		t.Errorf("the seed is handled outside its store: %v", names)
	}
}

func TestTop200ClaimKeyGoesWithTheAccountAlone(t *testing.T) {
	forget := top200ClaimBetween(t, top200ClaimWallet(t, "BittensorKeySignOut.kt"), "fun forgetSpot(", "\n}\n")
	top200ClaimHas(t, "the account deletion", forget, "AndroidSnFleetClaimStore.shared(context).forgetNetwork(networkId)")
	names := top200ClaimFilesWith(t, "AndroidSnFleetClaimStore.shared(")
	sort.Strings(names)
	if strings.Join(names, " ") != "BittensorKeySignOut.kt Top200Claims.kt" {
		t.Errorf("the store is used in %v", names)
	}
	claims := top200ClaimWallet(t, "Top200Claims.kt")
	if strings.Contains(claims, "forgetNetwork") {
		t.Error("the claim removes its key by itself")
	}
}

func TestTop200ClaimBelongsToTheDevice(t *testing.T) {
	if names := top200ClaimFilesWith(t, "newSnFleetClaimViewController"); len(names) != 1 || names[0] != "Top200Claims.kt" {
		t.Fatalf("the controller is opened in %v", names)
	}
	claims := top200ClaimWallet(t, "Top200Claims.kt")
	holder := top200ClaimBetween(t, claims, "@Singleton\nclass Top200Claims", "@HiltViewModel")
	top200ClaimHas(t, "the holder", holder,
		"deviceManager.addDeviceChangeListener { device ->",
		"claims.setDevice(device)",
		"setScreenVisible(shown.isNotEmpty())",
	)
	application := top200ClaimRead(t, filepath.Join(top200ClaimMain, "MainApplication.kt"))
	top200ClaimHas(t, "the startup", top200ClaimBetween(t, application, "private fun initializeApplicationState(", "\n    }\n"), "top200Claims.start()")
	top200ClaimHas(t, "the return to the front", top200ClaimBetween(t, application, "override fun onStart(owner: LifecycleOwner) {", "\n            }\n"), "top200Claims.foregrounded()")
	top200ClaimHas(t, "the sign-out", top200ClaimBetween(t, application, "private fun logoutInternal() {", "\n    }\n"), "top200Claims.signedOut()")
	signedOut := top200ClaimBetween(t, holder, "fun signedOut() {", "\n    }\n")
	// the claim ends before its notification is taken back, or a late snapshot posts it again
	if closed, withdrawn := strings.Index(signedOut, "claims.setDevice(null)"), strings.Index(signedOut, "it.withdraw()"); closed < 0 || withdrawn < closed {
		t.Error("the sign-out takes the notification back before the claim ends")
	}
}

func TestTop200ClaimNotification(t *testing.T) {
	reminder := top200ClaimWallet(t, "Top200ClaimReminder.kt")
	top200ClaimHas(t, "the notification", reminder,
		`WORK_KEY = "network.ur.top200-claim"`,
		"Sdk.SnFleetClaimReminderTitleId",
		"Sdk.SnFleetClaimReminderBodyId",
		"QuickConnectActivity.ROUTE_TOP200_CLAIM",
		".privateOnLockScreen(context, CHANNEL_ID)",
	)
	top200ClaimHas(t, "the worker", top200ClaimRead(t, filepath.Join(top200ClaimMain, "LocalNotificationScheduler.kt")),
		"Top200ReminderNotice.KIND -> Top200ReminderNotice.deliver(applicationContext, inputData)")
	// asked once the sdk has a moment, and in one place
	ask := top200ClaimBetween(t, reminder, "fun Top200ReminderPermissionEffect(", "\n}\n")
	top200ClaimHas(t, "the permission", ask,
		"val hasMoment = claim.remindKnown && 0 < claim.remindAtMillis",
		"if (hasMoment && !television &&",
		"permission.launch(Manifest.permission.POST_NOTIFICATIONS)",
	)
	if count := strings.Count(reminder, ".launch(Manifest"); count != 1 {
		t.Errorf("the permission is asked for in %d places", count)
	}
	host := top200ClaimRead(t, filepath.Join(top200ClaimMain, "ui/MainNavHost.kt"))
	route := top200ClaimBetween(t, host, "QuickConnectActivity.ROUTE_TOP200_CLAIM) {", "return@LaunchedEffect")
	top200ClaimHas(t, "the notification's tap", route, "navController.navigate(Route.Top200Claim)")
}

func TestTop200TileClaimsOnlyWhereTheSdkSaysSo(t *testing.T) {
	earnings := top200ClaimWallet(t, "EarningsScreen.kt")
	claim := top200ClaimBetween(t, earnings, "onClaimSpot = {", "\n        },\n")
	top200ClaimHas(t, "the tile's tap", claim, "if (top200Claim.tileTaps) {\n                top200ClaimViewModel.tap()\n            }", "openSpot()")
	if count := strings.Count(earnings, "top200ClaimViewModel.tap()"); count != 1 {
		t.Errorf("Earnings claims in %d places", count)
	}
	// what it does and costs is above the button whenever a tap claims
	tile := top200ClaimBetween(t, top200ClaimWallet(t, "Top200Tile.kt"), "fun Top200Tile(", "fun Top200BoundRow(")
	texts, button := strings.Index(tile, "if (claim.tileTaps) {\n                    Top200ClaimTexts(claim = claim)"), strings.Index(tile, "onClick = onClaimSpot")
	if texts < 0 || button < texts {
		t.Error("the claim's texts are not above its button")
	}
	if strings.Contains(tile, "ur.io") || strings.Contains(tile, "ACTION_VIEW") {
		t.Error("the tile still sends the claim to the site")
	}
	top200ClaimHas(t, "a claimed tile", top200ClaimWallet(t, "Top200Tile.kt"), "TileLink(text = stringResource(id = R.string.top200_claim_open), onClick = onOpenSpot)")
	top200ClaimHas(t, "Earnings", earnings, "top200ClaimViewModel.setShown(Top200Surface.EARNINGS_TILE, tileShowsSpot)")
}

func TestTop200ScreenAsksBeforeADeviceLeaves(t *testing.T) {
	screen := top200ClaimWallet(t, "Top200ClaimScreen.kt")
	top200ClaimHas(t, "the screen", screen,
		"onLeave = { confirmingLeave = true },",
		"claimViewModel.setShown(Top200Surface.SCREEN, true)",
		"claimViewModel.setShown(Top200Surface.SCREEN, false)",
		"dateMillis = claim.deviceDateMillis,",
	)
	if count := strings.Count(screen, "actions.leave()"); count != 1 {
		t.Errorf("the device leaves from %d places", count)
	}
	confirm := top200ClaimBetween(t, screen, "onConfirm = {", "\n        },\n")
	top200ClaimHas(t, "the dialog", confirm, "actions.leave()")
}

func TestTop200WalletSignsOnlyTheClaimsMessage(t *testing.T) {
	wallet := top200ClaimWallet(t, "Top200Wallet.kt")
	session := top200ClaimBetween(t, wallet, "fun startBittensorFleetSession(", "\n}\n")
	top200ClaimHas(t, "the session", session, "Sdk.BittensorWalletPurposeFleet,", "session.setFleetAuthorization(message, coldkeySs58, System.currentTimeMillis())")
	for _, wrong := range []string{"setChallenge(", "setNetworkConsentChallenge", "authWalletChallenge"} {
		if strings.Contains(session, wrong) {
			t.Errorf("the spot's session has %s", wrong)
		}
	}
	// every flavor hands the wallet page's return to the Top 200 screen before a login takes it
	for _, flavor := range []string{"google", "ungoogle", "solana_dapp"} {
		login := top200ClaimRead(t, filepath.Join("app/app/src", flavor, "java/com/bringyour/network/LoginActivity.kt"))
		returns := top200ClaimBetween(t, login, "val action = bittensorReturnAction(", "bittensorSignMessageLogin(bridgeUri")
		judged := strings.Index(returns, "val top200Return = top200WalletReturn(action)\n")
		guarded := strings.Index(returns, "if (top200Return != null && app.device != null) {")
		forwarded := strings.Index(returns, "forwardTop200WalletReturn(this, top200Return, MainActivity::class.java)\n                        return")
		signIn := strings.Index(returns, "val bridgeUri = when (action) {")
		if judged < 0 || guarded < judged || forwarded < guarded || signIn < forwarded {
			t.Errorf("%s: a return for the spot can reach the login", flavor)
		}
	}
}

func TestConvertConfirmsOnlyTheAmountInTheField(t *testing.T) {
	model := top200ClaimWallet(t, "BittensorConvertViewModel.kt")
	confirm := top200ClaimBetween(t, model, "fun confirm() {", "\n    }\n")
	top200ClaimHas(t, "the confirm", confirm, "if (amountField.matches(convert.value)) {\n            sdkConvert?.confirm()")
	if names := top200ClaimFilesWith(t, "newBittensorConvertViewController"); len(names) != 1 || names[0] != "BittensorConvertViewModel.kt" {
		t.Errorf("the controller is opened in %v", names)
	}
	top200ClaimHas(t, "the end of the screen", top200ClaimBetween(t, model, "override fun onCleared() {", "\n    }\n"), "removeDeviceChangeListener()", "converts.setDevice(null)")
	screen := top200ClaimWallet(t, "BittensorConvertScreen.kt")
	top200ClaimHas(t, "the button", screen, "enabled = convert.actionEnabled && (!confirms || field.matches(convert)),")
	// the keyboard's Done sends nothing
	if strings.Contains(screen, "onDone = actions") || strings.Contains(screen, "onSend") || strings.Contains(screen, "onGo") {
		t.Error("the keyboard confirms")
	}
	// the note of a conversion on its way is on disk when the store returns
	write := top200ClaimBetween(t, top200ClaimWallet(t, "AndroidBittensorLocalKeyStore.kt"), "override fun writeNote(", "\n    }\n")
	top200ClaimHas(t, "the note", write, "if (editor.commit()) {", "unsavedNotes.add(key)")
	if strings.Contains(write, "apply()") {
		t.Error("the note is written later")
	}
	// one that never reached the disk is not read back as saved: nothing is sent on it
	read := top200ClaimBetween(t, top200ClaimWallet(t, "AndroidBittensorLocalKeyStore.kt"), "override fun readNote(", "\n    }\n")
	top200ClaimHas(t, "the note's read", read,
		"if (name == PENDING_CONVERT_NOTE) {",
		"if (key in unsavedNotes && notes.edit().commit()) {",
		"if (key in unsavedNotes) Sdk.BittensorLocalKeyStoreUnavailable else",
	)
	link := top200ClaimBetween(t, top200ClaimWallet(t, "SnConsentTile.kt"), "if (key != null && key.offersConvert) {", "\n        }\n")
	top200ClaimHas(t, "the payout card's link", link, "R.string.bittensor_convert_action", "onClick = keyActions.convert,")
}

// The ids the sdk names for the two screens, by the sdk's interface.
var top200ClaimTextIds = strings.Fields(`
	earnings_top200_claiming_soon earnings_top200_claiming_soon_body earnings_top200_see_board
	claim_your_spot leaderboard_protocol_claim_warning bittensor_key_set_up bittensor_choose_wallet
	bittensor_manual_copy_command bittensor_key_failure_keychain bittensor_error_message_mismatch
	continue_txt try_again
	top200_claim_owner_title top200_claim_owner_body
	top200_claim_no_payout_title top200_claim_no_payout_body
	top200_claim_not_yet_title top200_claim_not_yet_body
	top200_claim_ready_body top200_claim_ready_cost top200_claim_ready_cost_wallet
	top200_claim_again_title top200_claim_again_body
	top200_claim_new_key_title top200_claim_new_key_body
	top200_claim_wallet_sign_title top200_claim_wallet_sign_body
	top200_claim_wallet_register_title top200_claim_wallet_register_body
	top200_claim_window_title top200_claim_window_body
	top200_claim_cost_title top200_claim_cost_body
	top200_claim_top_up_title top200_claim_top_up_body
	top200_claim_convert_all_title top200_claim_convert_all_body top200_claim_convert_all_confirm
	top200_claim_needs_device_title top200_claim_needs_device_update top200_claim_needs_device_online
	top200_claim_needs_device_stopped
	top200_claim_converting_title top200_claim_converting_body
	top200_claim_funds_title top200_claim_funds_body
	top200_claim_registering_title top200_claim_registering_body
	top200_claim_choosing_title top200_claim_choosing_body
	top200_claim_publishing_title top200_claim_publishing_body
	top200_claim_devices_title top200_claim_devices_body
	top200_claim_done_title top200_claim_done_body top200_claim_done_renew
	top200_claim_elsewhere_title top200_claim_elsewhere_body
	top200_claim_failed_title top200_claim_error_no_store top200_claim_error_server top200_claim_error_chain
	top200_claim_error_refused top200_claim_error_list top200_claim_error_top_up top200_claim_error_closed
	top200_claim_error_old_key
	top200_claim_device_joining top200_claim_device_in top200_claim_device_left top200_claim_device_left_now
	top200_claim_device_stopped top200_claim_leave_failed top200_claim_leave top200_claim_rejoin
`)

var bittensorConvertTextIds = strings.Fields(`
	bittensor_convert_title bittensor_convert_body bittensor_convert_confirm
	bittensor_convert_sending_title bittensor_convert_sending_body
	bittensor_convert_waiting_title bittensor_convert_waiting_body
	bittensor_convert_done_title bittensor_convert_done_body
	bittensor_convert_failed_title bittensor_convert_unknown_title bittensor_convert_unknown_body
	bittensor_convert_fee_in_alpha bittensor_convert_remainder
	bittensor_convert_error_update bittensor_convert_error_nothing bittensor_convert_error_too_little
	bittensor_convert_error_amount_low bittensor_convert_error_amount_high bittensor_convert_error_amount
	bittensor_convert_error_impact bittensor_convert_error_price bittensor_convert_error_pending
	bittensor_convert_error_refused bittensor_convert_error_expired bittensor_convert_error_failed
	bittensor_convert_error_chain
	bittensor_key_no_longer_here bittensor_key_deleted_body bittensor_key_failure_keychain
	continue_txt try_again done
`)

// A text id's words: its resource, and how many arguments the app passes.
type top200ClaimWord struct {
	resource  string
	arguments int
}

var top200ClaimWordPattern = regexp.MustCompile(`(?s)"([a-z0-9_]+)" -> SnapshotWords\.(Line|Counted)\(\s*R\.(string|plurals)\.([a-z0-9_]+)(.*?)\n    ("|else)`)

func top200ClaimWords(t *testing.T, file string, function string) map[string]top200ClaimWord {
	t.Helper()
	table := top200ClaimBetween(t, top200ClaimWallet(t, file), function, "\n}\n")
	words := map[string]top200ClaimWord{}
	for len(table) > 0 {
		match := top200ClaimWordPattern.FindStringSubmatchIndex(table)
		if match == nil {
			break
		}
		part := func(i int) string { return table[match[2*i]:match[2*i+1]] }
		word := top200ClaimWord{resource: part(4)}
		if list := strings.Index(part(5), "listOf("); 0 <= list {
			word.arguments = 1 + strings.Count(strings.TrimSuffix(strings.TrimSpace(part(5)[list:]), ","), ", ")
		}
		if part(2) == "Counted" {
			word.arguments = 1
		}
		if (part(2) == "Counted") != (part(3) == "plurals") {
			t.Errorf("%s is a count of no plural, or a plural of no count", part(1))
		}
		words[part(1)] = word
		// the closing quote or else begins the next one
		table = table[match[2*6]:]
	}
	return words
}

func TestEveryTextIdHasItsWords(t *testing.T) {
	for _, screen := range []struct {
		file     string
		function string
		ids      []string
	}{
		{"Top200Claim.kt", "fun top200ClaimWords(", top200ClaimTextIds},
		{"BittensorConvert.kt", "fun bittensorConvertWords(", bittensorConvertTextIds},
	} {
		words := top200ClaimWords(t, screen.file, screen.function)
		if len(words) != len(screen.ids) {
			t.Errorf("%s has words for %d ids, of %d", screen.file, len(words), len(screen.ids))
		}
		for _, id := range screen.ids {
			if word, ok := words[id]; !ok {
				t.Errorf("%s has no words for %s", screen.file, id)
			} else if word.resource != id {
				t.Errorf("%s: %s says %s", screen.file, id, word.resource)
			}
		}
	}
}

// Every text the two screens use is in the catalog, and takes as many
// arguments as the app passes. Fails until the texts are in this repo.
func TestEveryTextIsInTheCatalog(t *testing.T) {
	data, err := os.ReadFile(filepath.Join(top200ClaimRoot(t), "app/app/src/main/res/values/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	var catalog struct {
		Strings []struct {
			Name string `xml:"name,attr"`
			Text string `xml:",innerxml"`
		} `xml:"string"`
		Plurals []struct {
			Name string `xml:"name,attr"`
			Text string `xml:",innerxml"`
		} `xml:"plurals"`
	}
	if err := xml.Unmarshal(data, &catalog); err != nil {
		t.Fatal(err)
	}
	texts := map[string]string{}
	for _, entry := range catalog.Strings {
		texts["string."+entry.Name] = entry.Text
	}
	for _, entry := range catalog.Plurals {
		texts["plurals."+entry.Name] = entry.Text
	}
	if len(texts) < 1500 {
		t.Fatalf("CONTROL FAILED: the catalog has %d texts", len(texts))
	}

	missing := map[string]bool{}
	lookup := regexp.MustCompile(`R\.((?:string|plurals)\.[a-z0-9_]+)`)
	for _, file := range []string{
		"Top200Claim.kt", "Top200ClaimScreen.kt", "Top200ClaimReminder.kt", "Top200Tile.kt",
		"BittensorConvert.kt", "BittensorConvertScreen.kt", "SnConsentTile.kt",
	} {
		for _, match := range lookup.FindAllStringSubmatch(top200ClaimWallet(t, file), -1) {
			if _, ok := texts[match[1]]; !ok {
				missing[match[1]] = true
			}
		}
	}
	names := []string{}
	for name := range missing {
		names = append(names, name)
	}
	sort.Strings(names)
	if 0 < len(names) {
		t.Errorf("values/strings.xml has none of these %d: %s", len(names), strings.Join(names, " "))
	}

	argument := regexp.MustCompile(`%(\d+)\$[sd]`)
	for _, table := range []map[string]top200ClaimWord{
		top200ClaimWords(t, "Top200Claim.kt", "fun top200ClaimWords("),
		top200ClaimWords(t, "BittensorConvert.kt", "fun bittensorConvertWords("),
	} {
		for id, word := range table {
			text, ok := texts["string."+id]
			if !ok {
				if text, ok = texts["plurals."+id]; !ok {
					continue
				}
			}
			takes := map[string]bool{}
			for _, match := range argument.FindAllStringSubmatch(text, -1) {
				takes[match[1]] = true
			}
			if len(takes) != word.arguments {
				t.Errorf("%s takes %d arguments, the app passes %d", id, len(takes), word.arguments)
			}
		}
	}
}

// The screens' words are the catalog's: no text in the code but the skeletons'
// samples and the previews' amounts.
func TestTheScreensHaveNoWordsOfTheirOwn(t *testing.T) {
	literal := regexp.MustCompile(`\bText\(\s*"`)
	for _, file := range []string{"Top200ClaimScreen.kt", "BittensorConvertScreen.kt", "Top200Tile.kt", "Top200ClaimReminder.kt"} {
		if literal.MatchString(top200ClaimWallet(t, file)) {
			t.Errorf("%s has words of its own", file)
		}
	}
	// the funds disclaimer once a screen, the snapshot's own
	for file, want := range map[string]string{
		"Top200ClaimScreen.kt":      "BittensorFundsDisclaimerText(disclaimer = claim.fundsDisclaimer, boxed = true)",
		"BittensorConvertScreen.kt": "BittensorFundsDisclaimerText(disclaimer = convert.fundsDisclaimer, boxed = true)",
	} {
		code := top200ClaimWallet(t, file)
		if strings.Count(code, "BittensorFundsDisclaimerText(") != 1 || !strings.Contains(code, want) {
			t.Errorf("%s does not show the snapshot's disclaimer once", file)
		}
	}
}
