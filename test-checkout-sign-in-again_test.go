package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The plan purchase's payment sheet says to sign in again when the sheet was
// refused before it was sent, as the Windows and Linux apps and ur.io do
// (owner 2026-12-17, the follow-up of sdk 3a33d062).
//
// POST /subscription/stripe/payment-sheet answers an ephemeral key of the
// network's Stripe customer, so the sdk sends it with the network credential
// only (apiAdminRouteAccess). When the server rejects that credential at a
// renewal (a 401), the sdk drops it, and the sheet's start is refused before
// anything is sent: the sdk's kind of the call's error is not_sent
// (ApiErrorKindFor), and every retry is refused the same way until the person
// signs in again.
//
// The root cause on main: CheckoutRefusal worded a failed call by its own
// table of the sdk's kinds, which had only retry_shortly (busy), so not_sent
// read the screen's own line, "Your payment could not be completed.", which
// invites a retry that can never work. The fix words the call's kind through
// the line every screen shares (apiFailureCommonLineRes: busy, sign in again).
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-checkout-sign-in-again_test.go

func checkoutSignInAgainRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func checkoutSignInAgainRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(checkoutSignInAgainRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin at rel (from the repo root), its comments blanked and the
// contents of its string literals blanked (the quotes are kept), every run of
// white space one space.
func checkoutSignInAgainKotlin(t *testing.T, rel string) string {
	t.Helper()
	source := checkoutSignInAgainRead(t, rel)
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

func checkoutSignInAgainRequire(t *testing.T, rel string, code string, wants ...string) {
	t.Helper()
	for _, want := range wants {
		if !strings.Contains(code, strings.Join(strings.Fields(want), " ")) {
			t.Errorf("%s has no %q", rel, want)
		}
	}
}

const (
	checkoutSignInAgainRefusal = "app/app/src/main/java/com/bringyour/network/ui/upgrade/CheckoutRefusal.kt"
	checkoutSignInAgainRequest = "app/app/src/main/java/com/bringyour/network/ui/upgrade/StripeSheetRequest.kt"
	checkoutSignInAgainFailure = "app/app/src/main/java/com/bringyour/network/ui/shared/models/ApiFailure.kt"
)

// A payment sheet that got no answer reads the line every screen shares for
// the sdk's kind of the call's error: sign in again for not_sent, busy for
// retry_shortly, else that nothing was charged. CheckoutRefusal keeps no table of
// the kinds of its own, the copy that left not_sent out.
func TestPaymentSheetNotSentSaysSignInAgain(t *testing.T) {
	refusal := checkoutSignInAgainKotlin(t, checkoutSignInAgainRefusal)
	checkoutSignInAgainRequire(t, checkoutSignInAgainRefusal, refusal,
		`is StripeSheetFailure.NoAnswer -> text(startFailedLine(failure.errorKind), emptyArray())`,
		`fun startFailedLine(errorKind: String): Int = apiFailureCommonLineRes(ApiFailure(errorKind)) ?: startUnknownLine`,
		`val startUnknownLine: Int = R.string.site_payment_error_outcome_unknown`,
	)
	for _, own := range []string{"Sdk.ApiErrorKind", "R.string.api_error_busy", "R.string.api_error_sign_in_again"} {
		if strings.Contains(refusal, own) {
			t.Errorf("%s words the sdk's kinds itself (%s) instead of through apiFailureCommonLineRes", checkoutSignInAgainRefusal, own)
		}
	}

	shared := checkoutSignInAgainKotlin(t, checkoutSignInAgainFailure)
	checkoutSignInAgainRequire(t, checkoutSignInAgainFailure, shared,
		`get() = kind == Sdk.ApiErrorKindNotSent`,
		`failure.retryShortly -> R.string.api_error_busy`,
		`failure.notSent -> R.string.api_error_sign_in_again`,
	)
}

// The kind is the sdk's kind of the call's own error, never its text, and
// both purchase flavors (the ur.io pay page and Stripe's PaymentSheet) word a
// failed sheet through CheckoutRefusal.
func TestPaymentSheetFailureIsTheSdksKind(t *testing.T) {
	request := checkoutSignInAgainKotlin(t, checkoutSignInAgainRequest)
	checkoutSignInAgainRequire(t, checkoutSignInAgainRequest, request,
		`err != null -> callback(null, StripeSheetFailure.NoAnswer(Sdk.apiErrorKindFor(err)), PurchaseRefusal.PaymentError)`,
	)
	for _, rel := range []string{
		"app/app/src/stripeSheet/java/com/bringyour/network/ui/upgrade/PlanPurchasers.kt",
		"app/app/src/webPay/java/com/bringyour/network/ui/upgrade/PlanPurchasers.kt",
	} {
		checkoutSignInAgainRequire(t, rel, checkoutSignInAgainKotlin(t, rel),
			`StripeSheetRequest.request(api, plan, skipTrial, subscriptionBalanceViewModel.storefrontCountry) { result, failure, refusal ->`,
			`CheckoutRefusal.message(it, notCharged, context.resources.configuration.locales[0]) { id, args -> context.getString(id, *args) }`,
			`} ?: notCharged`,
		)
	}
}

// The line is the shared store key, so it reads in every language the app has.
func TestSignInAgainLineIsTheSharedStoreKey(t *testing.T) {
	const rel = "app/app/src/main/res/values/strings.xml"
	values := checkoutSignInAgainRead(t, rel)
	if !strings.Contains(values, `<string name="api_error_sign_in_again">`) {
		t.Errorf("%s has no api_error_sign_in_again", rel)
	}
}
