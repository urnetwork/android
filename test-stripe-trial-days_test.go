package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The free trial the Stripe flavors' plan cards promise (owner 2026-12-08:
// "Fix now, through the SDK"). The github, solana_dapp and ethos_dapp flavors
// sell Pro through Stripe, and their PlanViewModel printed FREE_TRIAL_DAYS, a
// 14 of the app's own, while Apple's direct download, reading the same server,
// promised none: for any account one of them was wrong. The server states the
// trial in GET /subscription/stripe/prices (yearly_trial_days) and the sdk
// reads it (Sdk.stripeYearlyTrialDays, 0 meaning no trial words); the Stripe
// flavors draw that, and the shared plan surfaces take the trial with no
// default, so no Stripe surface can fall back to 14. Play keeps its store's
// offers (FREE_TRIAL_DAYS is the Play flavor's assumption before Play
// answers).
//
// These read the Kotlin, which can't run here, with its comments blanked so
// prose can't satisfy a check. No Gradle runs here (owner rule: no app
// suites).
// Run: GOWORK=off go test -count=1 test-stripe-trial-days_test.go

const stripeTrialSourceRoot = "app/app/src"

// The Stripe flavors' source sets: each has its own PlanViewModel and
// SubscriptionOptions.
var stripeTrialFlavors = []string{"ungoogle", "solana_dapp", "ethos_dapp"}

func stripeTrialRead(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), stripeTrialSourceRoot, rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked, outside string literals. Line breaks
// are kept.
func stripeTrialCode(source string) string {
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

func stripeTrialKotlin(t *testing.T, rel string) string {
	t.Helper()
	return stripeTrialCode(stripeTrialRead(t, rel))
}

// Each Stripe flavor's trial is the server's, read through the sdk: no 14 of
// its own, 0 until the prices answer, and read again while it is not known.
func TestStripeFlavorsPrintTheServersTrial(t *testing.T) {
	for _, flavor := range stripeTrialFlavors {
		model := stripeTrialKotlin(t, flavor+"/java/com/bringyour/network/ui/shared/viewmodels/PlanViewModel.kt")
		for _, snippet := range []string{
			"var freeTrialDays by mutableStateOf(0)",
			`signedInApi.stripePrices("") { result, err ->`,
			"com.bringyour.sdk.Sdk.stripeYearlyTrialDays(if (err == null) result else null).toInt()",
			"fun yearlyTrialDays(preferTag: String?): Int = freeTrialDays",
			"refreshFreeTrialDays()\n    }\n}",
		} {
			if !strings.Contains(model, snippet) {
				t.Errorf("%s PlanViewModel: missing %q", flavor, snippet)
			}
		}
		if strings.Contains(model, "FREE_TRIAL_DAYS") {
			t.Errorf("%s PlanViewModel: still prints FREE_TRIAL_DAYS, a trial of the app's own", flavor)
		}

		options := stripeTrialKotlin(t, flavor+"/java/com/bringyour/network/ui/upgrade/SubscriptionOptions.kt")
		for _, snippet := range []string{
			"LaunchedEffect(Unit) {\n        planViewModel.refreshFreeTrialDays()\n    }",
			"freeTrialDays = planViewModel.freeTrialDays,",
		} {
			if !strings.Contains(options, snippet) {
				t.Errorf("%s SubscriptionOptions: missing %q", flavor, snippet)
			}
		}
	}
}

// The shared plan surfaces take the trial from their caller, with no default:
// a 14 there was what a Stripe surface that forgot to pass one printed.
func TestPlanSurfacesTakeTheTrialWithNoDefault(t *testing.T) {
	for _, rel := range []string{
		"main/java/com/bringyour/network/ui/upgrade/PlanPicker.kt",
		"main/java/com/bringyour/network/ui/upgrade/PlanCards.kt",
		"main/java/com/bringyour/network/ui/introduction/IntroductionOffer.kt",
		"cryptoPay/java/com/bringyour/network/ui/upgrade/NonPlayPlanSurface.kt",
	} {
		code := stripeTrialKotlin(t, rel)
		if strings.Contains(code, "FREE_TRIAL_DAYS") {
			t.Errorf("%s: still defaults the trial to FREE_TRIAL_DAYS", rel)
		}
		if !strings.Contains(code, "freeTrialDays: Int,") {
			t.Errorf("%s: missing the trial parameter %q", rel, "freeTrialDays: Int,")
		}
	}
}
