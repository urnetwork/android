package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The Play half of the owner's 2026-12-08 store decisions (factury
// support/pro-uncredited-1208), with the rules in the sdk:
//   - "Yes, bind via signed-in app": a Play purchase without an obfuscated
//     account id (the Play Store's own pages, a promo code) is bound to the
//     network whose signed-in app reports it and credited. The app had
//     acknowledged such a purchase on the old server's invalid and flagged it
//     answered, so it never reported it again. Which purchases are reported is
//     now the sdk's rule (Sdk.playPurchaseReportAction), with the sdk
//     generation recorded beside each terminal answer, and what an answer
//     means is the sdk's (Sdk.playPurchaseReportOutcome).
//   - "Yes, credit every paid one": the welcome offer is shown only while the
//     sdk says it can be redeemed (isRedeemable: active and not past its
//     expiry), never from the server's state alone.
// Run: GOWORK=off go test -count=1 test-store-purchase-gaps_test.go

func storeGapsRead(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, _ := runtime.Caller(0)
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src", rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

func TestPlayReportRulesAreTheSdks(t *testing.T) {
	reporter := storeGapsRead(t, "google/java/com/bringyour/network/PurchaseReporter.kt")
	for _, want := range []string{
		"PurchaseReportPolicy.actionOf(\n            Sdk.playPurchaseReportAction(\n" +
			"                purchase.purchaseState == Purchase.PurchaseState.PURCHASED,\n" +
			"                purchase.isAcknowledged,\n" +
			"                isLinkedToAccount(purchase),\n" +
			"                hasEntry(context, purchase.purchaseToken),\n" +
			"                reportedTerminalStatus(context, purchase.purchaseToken) ?: \"\",\n" +
			"                reportedTerminalGeneration(context, purchase.purchaseToken),\n",
		".putString(KEY_TERMINAL_PREFIX + purchaseToken, status)\n                .putInt(KEY_TERMINAL_GENERATION_PREFIX + purchaseToken, Sdk.PurchaseReportGeneration)",
		"prefs(context).getInt(KEY_TERMINAL_GENERATION_PREFIX + purchaseToken, 0)",
		"PurchaseReportPolicy.outcomeOf(Sdk.playPurchaseReportOutcome(status ?: \"\", linkedToAccount))",
	} {
		if !strings.Contains(reporter, want) {
			t.Errorf("PurchaseReporter.kt has no %q", want)
		}
	}
	policy := storeGapsRead(t, "google/java/com/bringyour/network/PurchaseReportPolicy.kt")
	for _, gone := range []string{
		"fun actionFor(",
		"fun outcomeFor(",
		"invalid && !linkedToAccount",
	} {
		if strings.Contains(policy, gone) {
			t.Errorf("PurchaseReportPolicy.kt still keeps its own copy of the sdk's rule: %q", gone)
		}
	}
	for _, want := range []string{
		"Sdk.PlayPurchaseReportActionReportAndAcknowledge -> Action.ReportAndAcknowledge",
		"Sdk.PlayPurchaseReportActionReport -> Action.Report",
		"Sdk.PurchaseReportOutcomeNotThisNetwork -> Outcome.NotThisNetwork",
	} {
		if !strings.Contains(policy, want) {
			t.Errorf("PurchaseReportPolicy.kt has no %q", want)
		}
	}
}

func TestWelcomeOfferShownOnlyWhileTheSdkRedeemsIt(t *testing.T) {
	presentation := storeGapsRead(t, "main/java/com/bringyour/network/ui/upgrade/PlanPresentation.kt")
	if !strings.Contains(presentation, "offer = offer?.takeIf { it.isRedeemable }?.let {") {
		t.Error("PlanPresentation.kt does not show the welcome offer by the sdk's redeemable rule")
	}
	if strings.Contains(presentation, "offer = offer?.takeIf { it.isActive }") {
		t.Error("PlanPresentation.kt still shows the welcome offer from the server's state alone")
	}
	for _, rel := range []string{
		"main/java/com/bringyour/network/ui/introduction/IntroductionInitial.kt",
		"main/java/com/bringyour/network/ui/MainNavHost.kt",
	} {
		source := storeGapsRead(t, rel)
		if !strings.Contains(source, "onboardingOffer.value?.isRedeemable == true") {
			t.Errorf("%s does not read the sdk's redeemable rule", rel)
		}
		if strings.Contains(source, "onboardingOffer.value?.isActive") {
			t.Errorf("%s still reads the server's state alone", rel)
		}
	}
}
