package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The yes to "Skip the trial and pay now" (owner 2026-12-29: after a free trial that the
// server refused, the button first says what is charged today) counts for one start, one
// price and one offer. It ends when the screen closes, when the price, the offer or the
// account changes, and with a start that fails.
//
// These read the Kotlin, which can't run here (no Gradle), without its comment lines.
// Run: GOWORK=off go test -count=1 test-pay-now-yes_test.go

const payNowYesPackage = "java/com/bringyour/network/ui/upgrade/"

// The Kotlin source, without its comment lines, every run of white space one space.
func payNowYesKotlin(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src", rel))
	if err != nil {
		t.Fatal(err)
	}
	lines := []string{}
	for _, line := range strings.Split(string(data), "\n") {
		line = strings.TrimSpace(line)
		if !strings.HasPrefix(line, "//") && !strings.HasPrefix(line, "/*") && !strings.HasPrefix(line, "*") {
			lines = append(lines, line)
		}
	}
	return strings.Join(strings.Fields(strings.Join(lines, "\n")), " ")
}

func payNowYesRequire(t *testing.T, what string, code string, want string) {
	t.Helper()
	if want = strings.Join(strings.Fields(want), " "); strings.Count(code, want) != 1 {
		t.Errorf("%s: %d of %q, want 1", what, strings.Count(code, want), want)
	}
}

func TestPayNowYesIsForOnePriceAndOneStart(t *testing.T) {
	question := payNowYesKotlin(t, "cryptoPay/"+payNowYesPackage+"PayNowQuestion.kt")
	// kept by the screen alone, so it goes with it
	payNowYesRequire(t, "the question", question, "var asked by remember { mutableStateOf<PayNowQuestion?>(null) }")
	// the plan screens' own price, composed anew when the tier or the offer changes
	payNowYesRequire(t, "the price by now", question, `
		val priceTier by subscriptionBalanceViewModel.priceTier.collectAsState()
		val onboardingOffer by subscriptionBalanceViewModel.onboardingOffer.collectAsState()
		val shown = rememberPlanPresentation(planViewModel, priceTier, onboardingOffer)`)
	// the question is gone, or a new one, before anything starts
	payNowYesRequire(t, "the pay button", question, `
		onPay = {
			val now = payNowQuestion(planViewModel, shown)
			val agreed = now != null && question.yesCountsFor(now)
			asked = if (agreed) null else now
			if (agreed) purchaser.payNow(shown)
		},`)
	payNowYesRequire(t, "yesCountsFor", question, `
		fun yesCountsFor(now: PayNowQuestion): Boolean =
			presentation.firstChargeAmount(PlanType.YEARLY) == now.presentation.firstChargeAmount(PlanType.YEARLY) &&
				presentation.yearlyAmount == now.presentation.yearlyAmount && firstYear == now.firstYear`)
	payNowYesRequire(t, "the sdk's rule", question, `
		planViewModel.api?.stripePayNowQuestion(
			presentation.firstChargeAmount(PlanType.YEARLY),
			presentation.yearlyAmount,
		)?.let { PayNowQuestion(presentation, it.firstYear, it.retryTimeUnixMillis) }`)
	// the only other start without the trial is the button's, when there is nothing to ask
	payNowYesRequire(t, "the button", question, `
		val question = payNowQuestion(planViewModel, presentation)
		asked = question
		if (question == null) purchaser.payNow(presentation)`)
	if starts := strings.Count(question, "purchaser.payNow("); starts != 2 {
		t.Errorf("%d starts without the trial, want 2", starts)
	}
	for _, sourceSet := range []string{"stripeSheet/", "webPay/"} {
		payNowYesRequire(t, sourceSet, payNowYesKotlin(t, sourceSet+payNowYesPackage+"PlanPurchasers.kt"),
			"return rememberPurchaserThatAsks(planViewModel, subscriptionBalanceViewModel, purchaser)")
	}
}
