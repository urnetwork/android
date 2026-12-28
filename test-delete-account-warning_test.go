package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The delete-account dialog's warning about store subscriptions on Android
// (owner 2026-12-08: "Restore re-links + warn on delete"). A subscription
// keeps billing after its account is deleted, so before the confirmation the
// dialog draws the sdk's AccountDeletionViewController (sdk 49747186), opened
// on the device's api while the dialog shows and checked again when the app
// comes back from a store's page: the delete button waits while it checks, a
// failed check shows the general caution, and each subscription that will
// bill the network again shows when it renews, whether deleting the account
// cancels it (the App Store's never), and a Cancel subscription link to the
// page the controller gives (a Stripe billing portal is made on tap). Android
// deleted the account without a word about a subscription.
//
// The app is Kotlin that can't run here, so these read it, with its comments
// blanked so prose can't satisfy a check.
// Run: GOWORK=off go test -count=1 test-delete-account-warning_test.go

const deleteWarningSettingsRoot = "app/app/src/main/java/com/bringyour/network/ui/settings"

func deleteWarningFile(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

func deleteWarningRead(t *testing.T, name string) string {
	t.Helper()
	return deleteWarningCode(deleteWarningFile(t, filepath.Join(deleteWarningSettingsRoot, name)))
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func deleteWarningCode(source string) string {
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

// The text from `from` to the first `to` after it.
func deleteWarningBetween(t *testing.T, where, code, from, to string) string {
	t.Helper()
	start := strings.Index(code, from)
	if start < 0 {
		t.Fatalf("%s no longer has %q", where, from)
	}
	end := strings.Index(code[start+len(from):], to)
	if end < 0 {
		t.Fatalf("%s: no %q after %q", where, to, from)
	}
	return code[start : start+len(from)+end+len(to)]
}

func deleteWarningBefore(t *testing.T, where, code, first, second string) {
	t.Helper()
	i := strings.Index(code, first)
	j := strings.Index(code, second)
	if i < 0 || j < 0 || j < i {
		t.Errorf("%s: %q does not come before %q", where, first, second)
	}
}

// The view model opens the sdk's controller on the device's api while the
// dialog shows, draws its snapshots, read off the main thread, and asks it for
// each cancel page.
func TestDeleteAccountWarningIsTheControllers(t *testing.T) {
	model := deleteWarningRead(t, "SettingsViewModel.kt")
	for _, want := range []string{
		"val opened = api.openAccountDeletionViewController()",
		"accountDeletionReadings = openLiveReadings(",
		"accountDeletionSub = opened.addAccountDeletionListener { request() }",
		"if (accountDeletionVc === opened) {",
		"_deleteAccountWarning.value = warning",
		"start = { opened.start() },",
		"accountDeletionSub?.close()",
		"accountDeletionReadings?.close()",
		"accountDeletionVc?.close()",
	} {
		if !strings.Contains(model, want) {
			t.Errorf("the warning is not the controller's: %s", want)
		}
	}
	// every reading of the snapshot, the opening one too, is off the main
	// thread (factury crash/android A12): many calls over JNI
	readings := deleteWarningBetween(t, "SettingsViewModel.kt", model, "accountDeletionReadings = openLiveReadings(", "\n        )\n")
	if !strings.Contains(readings, "readContext = Dispatchers.Default,") || !strings.Contains(readings, "read = { DeleteAccountWarning.of(opened.snapshot) },") {
		t.Error("the warning's snapshot is not read off the main thread")
	}
	if strings.Count(model, "DeleteAccountWarning.of(") != 1 {
		t.Error("the warning's snapshot is read outside its readings")
	}

	// the dialog's show and hide open and close it
	show := deleteWarningBetween(t, "SettingsViewModel.kt", model, "val setShowDeleteAccountDialog: (Boolean) -> Unit = { show ->", "\n    }\n")
	deleteWarningBefore(t, "setShowDeleteAccountDialog", show, "openAccountDeletion()", "closeAccountDeletion()")

	// no sign-in to delete (the dialog is bound to the current one, DESIGN 7.5):
	// no dialog, so never one that checks for good, and the tap is answered
	open := deleteWarningBetween(t, "SettingsViewModel.kt", model, "private fun openAccountDeletion() {", "\n    }\n")
	refused := deleteWarningBetween(t, "openAccountDeletion", open,
		"if (device == null || signIn == null || api == null || !api.hasNetworkCredential()) {", "\n        }\n")
	if !strings.Contains(refused, "_showDeleteAccountDialog.value = false\n") || !strings.HasSuffix(refused, "            return\n        }\n") {
		t.Error("without a sign-in the dialog would wait for a check that never runs")
	}
	if !strings.Contains(refused, "Toast.makeText(context, R.string.api_error_sign_in_again, Toast.LENGTH_LONG).show()") {
		t.Error("without a sign-in Delete account does nothing and does not say why")
	}
	deleteWarningBefore(t, "openAccountDeletion", open, refused, "api.openAccountDeletionViewController()")

	// back from a store's page: checked again; the view model's end closes it
	start := deleteWarningBetween(t, "SettingsViewModel.kt", model, "override fun onStart(owner: LifecycleOwner) {", "\n    }\n")
	if !strings.Contains(start, "accountDeletionVc?.refresh()") {
		t.Error("the warning is not checked again when the app comes back from a store's page")
	}
	cleared := deleteWarningBetween(t, "SettingsViewModel.kt", model, "override fun onCleared() {", "\n    }\n")
	if !strings.Contains(cleared, "closeAccountDeletion()") {
		t.Error("the controller outlives the view model")
	}

	// the cancel page is the controller's: the store's, or a Stripe portal made on tap
	page := deleteWarningBetween(t, "SettingsViewModel.kt", model, "val openSubscriptionCancelPage:", "\n    }\n")
	for _, want := range []string{
		"vc.cancelPage(store) { url, errorId ->",
		"onPage(PortalPages.cancelPage(url, errorId))",
	} {
		if !strings.Contains(page, want) {
			t.Errorf("the cancel page is not the controller's: %s", want)
		}
	}
	for _, own := range []string{"stripeCreateCustomerPortal", "subscriptionDetails", "SubscriptionDetails"} {
		if strings.Contains(page, own) {
			t.Errorf("the cancel page makes its own request: %s", own)
		}
	}
}

// The snapshot as plain values, with this app's words for each store.
func TestDeleteAccountWarningIsTheSnapshot(t *testing.T) {
	warning := deleteWarningRead(t, "DeleteAccountWarning.kt")
	for _, want := range []string{
		"checking = snapshot.checking,",
		"checkFailed = snapshot.checkFailed,",
		"showWarning = snapshot.showWarning,",
		"(0 until list.len()).mapNotNull { i -> list.get(i) }",
		"store = subscription.store,",
		"periodEndTime = subscription.periodEndTime,",
		"deletionCancels = subscription.deletionCancels,",
		"Sdk.SubscriptionStoreApple -> R.string.delete_account_subscription_app_store",
		"Sdk.SubscriptionStoreGoogle -> R.string.delete_account_subscription_google_play",
		"else -> R.string.delete_account_subscription_stripe",
		"R.string.delete_account_subscription_cancelled",
		"R.string.delete_account_subscription_not_cancelled",
	} {
		if !strings.Contains(warning, want) {
			t.Errorf("DeleteAccountWarning does not read the snapshot: %s", want)
		}
	}
	// whether deleting cancels it is the sdk's word, never the store's
	effect := deleteWarningBetween(t, "DeleteAccountWarning.kt", warning, "val effectRes: Int", "\n        }\n")
	if !strings.Contains(effect, "if (deletionCancels)") || strings.Contains(effect, "store") {
		t.Error("what deleting does to a subscription is not the sdk's deletion_cancels")
	}
}

// The dialog draws the warning before the typed name, and each button that
// asks for the deletion waits while the sdk checks the subscriptions and this
// device the sign-ins at other companies, which it ends first (DESIGN 7.5).
func TestDeleteAccountDialogDrawsTheWarning(t *testing.T) {
	screen := deleteWarningRead(t, "SettingsScreen.kt")
	for _, want := range []string{
		"deleteAccountWarning = settingsViewModel.deleteAccountWarning.collectAsState().value,",
		"openSubscriptionCancelPage = settingsViewModel.openSubscriptionCancelPage,",
	} {
		if !strings.Contains(screen, want) {
			t.Errorf("the screen is not wired to the warning: %s", want)
		}
	}
	dialog := deleteWarningBetween(t, "SettingsScreen.kt", screen, "if (showDeleteAccountDialog) {", "@Preview")
	words := strings.Join(strings.Fields(dialog), " ")
	if !strings.Contains(words, "val deleteEnabled = deleteConfirmed && !isDeletingAccount && !deleteAccountWarning.checking && deleteAccountConnections.canDelete val ") {
		t.Error("the delete button does not wait while the subscriptions and the sign-ins are checked")
	}
	// the sdk's own answer, which is no while it reads the sign-ins
	connections := deleteWarningRead(t, "DeleteAccountConnections.kt")
	for _, want := range []string{
		"val canDelete: Boolean = false,",
		"val Reading = DeleteAccountConnections(Sdk.SidecarAccountSignInsReading)\n",
		"            snapshot.canDelete,\n",
	} {
		if !strings.Contains(connections, want) {
			t.Errorf("whether the sign-ins let the account be deleted is not the controller's: %s", want)
		}
	}
	asks := strings.Split(words, "onClick = { askForDeletion(")[1:]
	if len(asks) != 2 || strings.Count(words, "askForDeletion(") != 2 || strings.Count(words, " deleteAccount( ") != 1 {
		t.Errorf("the dialog asks for the deletion from %d buttons, not Delete account and its Delete anyway", len(asks))
	}
	for _, ask := range asks {
		button, _, _ := strings.Cut(ask, ") { buttonTextStyle ->")
		if !strings.Contains(button, " enabled = deleteEnabled, ") {
			t.Errorf("a delete button does not wait for the checks: askForDeletion(%s", button)
		}
	}
	deleteWarningBefore(t, "the delete dialog", dialog, "DeleteAccountSubscriptionWarning(", "if (requiresTypedName) {")

	draw := deleteWarningBetween(t, "SettingsScreen.kt", screen, "private fun DeleteAccountSubscriptionWarning(", "\n}\n")
	for _, want := range []string{
		"R.string.delete_account_subscriptions_checking",
		"R.string.delete_account_subscriptions_check_failed",
		"if (!warning.showWarning) {",
		"stringResource(id = subscription.lineRes, date)",
		"stringResource(id = subscription.effectRes)",
		"SubscriptionStateText.date(subscription.periodEndTime, locale, TimeZone.getDefault())",
		"openCancelPage(subscription.store) { page ->",
		"is PortalPage.Failed -> openFailedLine = page.line",
		"uriHandler.openUri(page.url)",
		"R.string.site_sub_cancel",
		"R.string.subscription_portal_open_failed",
		"stringResource(id = line)",
	} {
		if !strings.Contains(draw, want) {
			t.Errorf("the warning is not drawn: %s", want)
		}
	}
	deleteWarningBefore(t, "the warning", draw, "if (warning.checking) {", "if (warning.checkFailed) {")
}

// The words are the store's, in the generated catalog.
func TestDeleteAccountWarningStringsAreInTheCatalog(t *testing.T) {
	catalog := deleteWarningFile(t, "app/app/src/main/res/values/strings.xml")
	for _, key := range []string{
		"delete_account_subscriptions_checking",
		"delete_account_subscriptions_check_failed",
		"delete_account_subscription_app_store",
		"delete_account_subscription_google_play",
		"delete_account_subscription_stripe",
		"delete_account_subscription_not_cancelled",
		"delete_account_subscription_cancelled",
		"site_sub_cancel",
		"subscription_portal_open_failed",
	} {
		if !strings.Contains(catalog, `<string name="`+key+`">`) {
			t.Errorf("values/strings.xml has no %s", key)
		}
	}
}
