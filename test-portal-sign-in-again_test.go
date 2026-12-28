package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// Subscription pages say why they did not open, and say to sign in again when
// the network credential stops the Stripe billing portal (owner 2026-12-17).
//
// POST /stripe/customer-portal needs the network credential. When the server
// rejects it at a renewal (a 401), the sdk drops it, and the portal is refused
// before it is sent (not_sent) until the person signs in again.
//
// The root causes on main:
//   - Manage subscription on the dapp builds fetched the portal once, when the
//     device appeared, into stripePortalUrl, and the button did nothing while
//     that was null: a fetch that failed (not_sent among others) left a
//     button that did nothing, and a fetch that worked left a link that
//     expires minutes after it is made. Each dapp flavor kept its own copy.
//   - The delete dialog's Cancel subscription read every page the controller
//     could not make as "Couldn't open the subscription portal. Please try
//     again.", also the sdk's sign_in_again (sdk
//     AccountDeletionCancelPageErrorSignInAgain), which no retry fixes.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-portal-sign-in-again_test.go

func portalSignInAgainRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func portalSignInAgainRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(portalSignInAgainRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin at rel (from the repo root), its comments blanked and the
// contents of its string literals blanked (the quotes are kept), every run of
// white space one space.
func portalSignInAgainKotlin(t *testing.T, rel string) string {
	t.Helper()
	source := portalSignInAgainRead(t, rel)
	var code strings.Builder
	inLineComment := false
	blockDepth := 0
	inString := false
	for i := 0; i < len(source); i++ {
		c := source[i]
		switch {
		case inLineComment:
			if c == '\n' {
				inLineComment = false
				code.WriteByte(c)
			}
		case 0 < blockDepth:
			if c == '*' && i+1 < len(source) && source[i+1] == '/' {
				blockDepth--
				i++
			} else if c == '/' && i+1 < len(source) && source[i+1] == '*' {
				blockDepth++
				i++
			}
		case inString:
			if c == '\\' && i+1 < len(source) {
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
			}
		case c == '/' && i+1 < len(source) && source[i+1] == '/':
			inLineComment = true
			i++
		case c == '/' && i+1 < len(source) && source[i+1] == '*':
			blockDepth++
			i++
		case c == '"':
			inString = true
			code.WriteByte(c)
		default:
			code.WriteByte(c)
		}
	}
	return strings.Join(strings.Fields(code.String()), " ")
}

func portalSignInAgainRequire(t *testing.T, rel string, code string, wants ...string) {
	t.Helper()
	for _, want := range wants {
		if !strings.Contains(code, strings.Join(strings.Fields(want), " ")) {
			t.Errorf("%s has no %q", rel, want)
		}
	}
}

const (
	portalSignInAgainSettings = "app/app/src/main/java/com/bringyour/network/ui/settings/"
	portalSignInAgainPages    = portalSignInAgainSettings + "PortalPage.kt"
	portalSignInAgainModel    = portalSignInAgainSettings + "SettingsViewModel.kt"
	portalSignInAgainScreen   = portalSignInAgainSettings + "SettingsScreen.kt"
	portalSignInAgainButton   = "app/app/src/stripeSheet/java/com/bringyour/network/ui/settings/ManageSubscriptionButton.kt"
)

// The pages say why they did not open: a call's failure by the sdk's kind
// (busy, sign in again), the controller's sign_in_again as sign in again, else
// the portal's own line.
func TestPortalPagesSayWhyTheyDidNotOpen(t *testing.T) {
	pages := portalSignInAgainKotlin(t, portalSignInAgainPages)
	portalSignInAgainRequire(t, portalSignInAgainPages, pages,
		`failure != null -> PortalPage.Failed(apiFailureCommonLineRes(failure) ?: R.string.subscription_portal_open_failed)`,
		`!refused && !url.isNullOrEmpty() -> PortalPage.Opened(url)`,
		`errorId == Sdk.AccountDeletionCancelPageErrorNone && !url.isNullOrEmpty() -> PortalPage.Opened(url)`,
		`errorId == Sdk.AccountDeletionCancelPageErrorSignInAgain -> PortalPage.Failed(R.string.api_error_sign_in_again)`,
		`else -> PortalPage.Failed(R.string.subscription_portal_open_failed)`,
	)
}

// Manage subscription makes the portal on the tap, from the sdk's kind of the
// call's error; nothing fetches it ahead.
func TestManageSubscriptionMakesThePortalOnTheTap(t *testing.T) {
	model := portalSignInAgainKotlin(t, portalSignInAgainModel)
	portalSignInAgainRequire(t, portalSignInAgainModel, model,
		`val openStripePortal: (onPage: (PortalPage) -> Unit) -> Unit = { onPage ->`,
		`api.stripeCreateCustomerPortal(StripeCreateCustomerPortalArgs()) { result, err ->`,
		`val failure = ApiErrorClassifier.sdk.classify(err)`,
		`val page = PortalPages.customerPortal(result?.url, result?.error != null, failure)`,
		`viewModelScope.launch { onPage(page) }`,
	)
	for _, ahead := range []string{"fetchStripeCustomerPortalUrl", "stripePortalUrl", "isFetchingStripePortal"} {
		if strings.Contains(model, ahead) {
			t.Errorf("%s still fetches the portal ahead of the tap (%s)", portalSignInAgainModel, ahead)
		}
	}

	screen := portalSignInAgainKotlin(t, portalSignInAgainScreen)
	portalSignInAgainRequire(t, portalSignInAgainScreen, screen,
		`openStripePortal = settingsViewModel.openStripePortal,`,
		`SubscriptionManageLine(currentStore = currentStore, openStripePortal = openStripePortal)`,
	)
	for _, rel := range []string{
		"app/app/src/google/java/com/bringyour/network/ui/upgrade/PaymentMethodHooks.kt",
		"app/app/src/cryptoPay/java/com/bringyour/network/ui/upgrade/PaymentMethodHooks.kt",
	} {
		portalSignInAgainRequire(t, rel, portalSignInAgainKotlin(t, rel),
			`fun SubscriptionManageLine(currentStore: String?, openStripePortal: (onPage: (PortalPage) -> Unit) -> Unit) {`,
			`ManageSubscriptionButton(openStripePortal)`,
		)
	}
}

// One Manage subscription for both dapp flavors (src/stripeSheet), which opens
// the page or shows the line that says why it did not open.
func TestDappManageSubscriptionSaysWhyThePortalDidNotOpen(t *testing.T) {
	button := portalSignInAgainKotlin(t, portalSignInAgainButton)
	portalSignInAgainRequire(t, portalSignInAgainButton, button,
		`openStripePortal { page ->`,
		`is PortalPage.Opened -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page.url.toUri())) }`,
		`is PortalPage.Failed -> page.line`,
		`Toast.makeText(context, context.getString(line), Toast.LENGTH_LONG).show()`,
		`enabled = !opening,`,
	)
	for _, flavor := range []string{"solana_dapp", "ethos_dapp"} {
		rel := "app/app/src/" + flavor + "/java/com/bringyour/network/ui/settings/ManageSubscriptionButton.kt"
		if _, err := os.Stat(filepath.Join(portalSignInAgainRoot(t), rel)); err == nil {
			t.Errorf("%s keeps its own Manage subscription (%s)", flavor, rel)
		}
	}
}

// The delete dialog shows the controller's line for a page it could not make.
func TestDeleteDialogCancelPageSaysSignInAgain(t *testing.T) {
	model := portalSignInAgainKotlin(t, portalSignInAgainModel)
	portalSignInAgainRequire(t, portalSignInAgainModel, model,
		`val openSubscriptionCancelPage: (store: String, onPage: (PortalPage) -> Unit) -> Unit = { store, onPage ->`,
		`onPage(PortalPages.cancelPage(url, errorId))`,
	)
	screen := portalSignInAgainKotlin(t, portalSignInAgainScreen)
	portalSignInAgainRequire(t, portalSignInAgainScreen, screen,
		`is PortalPage.Failed -> openFailedLine = page.line`,
		`openFailedLine?.let { line -> Text( stringResource(id = line),`,
	)
}
