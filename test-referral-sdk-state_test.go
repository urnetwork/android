package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The referral program is drawn from the sdk's ReferralCodeViewController
// (owner 2026-12-08: "Fix now, through the SDK"; the first slice of the
// owner's "everyone onto Referral"). The rules are the sdk's, tested there
// (sdk referral_snapshot_test.go): the code poll and its load state, the terms
// with their display defaults, the referral network lookup, and linking and
// unlinking with their outcomes. This app had its own copy of each:
//   - ReferralCodeViewModel polled GET /account/referral-code itself, kept its
//     own load state and its own defaults for the terms;
//   - SettingsViewModel looked up the referral network itself, and a failed
//     lookup read as no referral network, so the row offered Add referral
//     code (audit item 20);
//   - the update sheet called the api itself, enabled Update only at exactly
//     6 untrimmed characters, and showed the server's raw refusal.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-referral-sdk-state_test.go

const referralStateSourceRoot = "app/app/src/main/java/com/bringyour/network"

func referralStateRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func referralStateKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(referralStateRoot(t), referralStateSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return referralStateCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func referralStateCode(source string) string {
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
			if c == '\\' && i+1 < len(source) {
				code.WriteString("  ")
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
			} else {
				code.WriteByte(' ')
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

// The declaration that starts with `signature`, through its closing brace. A
// signature ending in "(" has its parameters skipped first, so a parameter's
// default `{}` is not taken for the body.
func referralStateBody(t *testing.T, where, code, signature string) string {
	t.Helper()
	at := strings.Index(code, signature)
	if at < 0 {
		t.Fatalf("%s no longer has %q; update this test", where, signature)
	}
	from := at + len(signature)
	if strings.HasSuffix(signature, "(") {
		depth := 1
		for depth > 0 && from < len(code) {
			switch code[from] {
			case '(':
				depth++
			case ')':
				depth--
			}
			from++
		}
	}
	open := strings.Index(code[from:], "{")
	if open < 0 {
		t.Fatalf("%s: %q has no body", where, signature)
	}
	depth := 0
	for i := from + open; i < len(code); i++ {
		switch code[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return code[at : i+1]
			}
		}
	}
	t.Fatalf("%s: %q is not closed", where, signature)
	return ""
}

func referralStateHas(t *testing.T, where, code string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if !strings.Contains(code, needle) {
			t.Errorf("%s does not have %q", where, needle)
		}
	}
}

func referralStateNone(t *testing.T, where, code string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if strings.Contains(code, needle) {
			t.Errorf("%s still has %q", where, needle)
		}
	}
}

func TestReferralStateIsTheSdkControllers(t *testing.T) {
	const where = "ReferralCodeViewModel"
	model := referralStateKotlin(t, "ui/shared/viewmodels/ReferralCodeViewModel.kt")
	// one controller on the signed-in device, closed on that device, started
	// and stopped with the foreground, drawn from its snapshot
	referralStateHas(t, where, model,
		"device.openReferralCodeViewController()",
		"openDevice.closeReferralCodeViewController(openVc)",
		"openVc.addSnapshotListener { request() }",
		"read = { readReferral(openVc.snapshot) },",
		"vc?.start()",
		"vc?.stop()",
		"vc?.retry()",
	)
	// its own poll, its own load rule and its own copy of the terms' defaults
	referralStateNone(t, where, model,
		"getNetworkReferralCode",
		"pollingInterval",
		"pollingJob",
		"delay(",
		"referralCodeLoadAfterFetch",
		"SectionLoad.retrying",
		"ReferralTerms.from",
	)
	read := referralStateBody(t, where, model, "private fun readReferral(")
	referralStateHas(t, where+".readReferral", read,
		"when (snapshot.loadState)",
		"Sdk.ReferralLoadLoaded -> SectionLoad.Loaded",
		"Sdk.ReferralLoadFailed -> SectionLoad.Failed",
		"referralNetworkState = snapshot.referralNetworkState",
		"referralNetworkUpdating = snapshot.referralNetworkUpdating",
	)
	show := referralStateBody(t, where, model, "private fun show(")
	referralStateHas(t, where+".show", show,
		"_codeLoad.value = reading.load",
		"_terms.value = reading.terms",
		"_referralNetworkState.value = reading.referralNetworkState",
		"_referralNetworkUpdating.value = reading.referralNetworkUpdating",
	)
}

func TestReferralTermsComeFromTheSnapshot(t *testing.T) {
	terms := referralStateKotlin(t, "ui/components/referral/ReferralTerms.kt")
	// the app's "keep a default for any value the server left at zero"
	referralStateNone(t, "ReferralTerms", terms,
		"fun from(",
		"positiveOr",
		"GetNetworkReferralCodeResult",
	)
	model := referralStateKotlin(t, "ui/shared/viewmodels/ReferralCodeViewModel.kt")
	read := referralStateBody(t, "ReferralCodeViewModel", model, "private fun readReferral(")
	referralStateHas(t, "ReferralCodeViewModel.readReferral", read,
		"maxReferrals = snapshot.maxReferrals.toInt()",
		"bonusGibPerDay = snapshot.bonusGibPerDay.toInt()",
		"referredBonusGibPerDay = snapshot.referredBonusGibPerDay.toInt()",
	)
	loads := referralStateKotlin(t, "ui/shared/models/SectionLoad.kt")
	referralStateNone(t, "SectionLoad", loads, "referralCodeLoadAfterFetch")
}

func TestReferralCelebrationsCountOnlyLoadedSnapshots(t *testing.T) {
	const where = "ReferralCodeViewModel"
	model := referralStateKotlin(t, "ui/shared/viewmodels/ReferralCodeViewModel.kt")
	celebrate := referralStateBody(t, where, model, "private fun celebrateLoaded(")
	referralStateHas(t, where+".celebrateLoaded", celebrate,
		"if (reading.load != SectionLoad.Loaded)",
		"maybeCelebrate(reading.totalReferrals)",
	)
	attach := referralStateBody(t, where, model, "private fun attach(")
	referralStateHas(t, where+".attach", attach, "celebrateLoaded(reading)")
	referralStateNone(t, where+".attach", attach, "maybeCelebrate(")
}

// Every Kotlin file of the app (each flavor's too, not the tests).
func referralStateAppSources(t *testing.T) map[string]string {
	t.Helper()
	sources := map[string]string{}
	src := filepath.Join(referralStateRoot(t), "app/app/src")
	err := filepath.WalkDir(src, func(path string, entry fs.DirEntry, err error) error {
		if err != nil {
			return err
		}
		rel, _ := filepath.Rel(src, path)
		if entry.IsDir() {
			// the unit tests and the instrumented tests
			if strings.HasPrefix(rel, "test") || strings.HasPrefix(rel, "androidTest") {
				return filepath.SkipDir
			}
			return nil
		}
		if strings.HasSuffix(path, ".kt") {
			data, err := os.ReadFile(path)
			if err != nil {
				return err
			}
			sources[rel] = referralStateCode(string(data))
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if len(sources) == 0 {
		t.Fatal("no Kotlin found under app/app/src")
	}
	return sources
}

func TestReferralApiCallsAreOnlyTheSdkControllers(t *testing.T) {
	// the referral program's api calls, which the controller makes
	for rel, code := range referralStateAppSources(t) {
		referralStateNone(t, rel, code,
			"getNetworkReferralCode",
			"getReferralNetwork",
			"setNetworkReferral(",
			"SetNetworkReferralArgs",
			"api?.unlinkReferralNetwork",
			"api.unlinkReferralNetwork",
		)
	}
	settings := referralStateKotlin(t, "ui/settings/SettingsViewModel.kt")
	referralStateNone(t, "SettingsViewModel", settings,
		"_referralNetwork",
		"fetchReferralNetwork",
		"ReferralNetwork?",
	)
}

func TestReferralNetworkRowDrawsTheSdkState(t *testing.T) {
	const where = "ReferralsScreen"
	screen := referralStateKotlin(t, "ui/referrals/ReferralsScreen.kt")
	action := referralStateBody(t, where, screen, "internal fun referralNetworkAction(")
	// a failed lookup is not "no referral network"
	referralStateHas(t, where+".referralNetworkAction", action,
		"Sdk.ReferralNetworkStateNone -> ReferralNetworkAction.AddCode",
		"Sdk.ReferralNetworkStateLinked -> ReferralNetworkAction.Update(networkName)",
		"Sdk.ReferralNetworkStateFailed -> ReferralNetworkAction.Failed",
		"else -> ReferralNetworkAction.Loading",
	)
	referralStateNone(t, where+".referralNetworkAction", action, "isNullOrBlank")
	content := referralStateBody(t, where, screen, "fun ReferralsScreenContent(")
	referralStateHas(t, where+"Content", content,
		"ReferralNetworkAction.Failed -> {",
		"SectionLoadError(onRetry = onRetryReferralNetwork)",
		"ReferralNetworkAction.Loading -> {",
		"CircularProgressIndicator(",
	)
	page := referralStateBody(t, where, screen, "fun ReferralsScreen(")
	referralStateHas(t, where, page,
		"referralCodeViewModel.refreshReferralNetwork()",
		"onRetryReferralNetwork = { referralCodeViewModel.refreshReferralNetwork() }",
		"referralNetworkAction(referralNetworkState, referralNetworkName)",
	)
	// the sdk reads the network again after a link or an unlink
	referralStateNone(t, where, page, "settingsViewModel")
}

func TestReferralNetworkSheetGateAndOutcomesAreTheSdks(t *testing.T) {
	const where = "UpdateReferralNetworkBottomSheet"
	sheet := referralStateKotlin(t, "ui/settings/updateReferralNetworkBottomSheet/UpdateReferralNetworkBottomSheet.kt")
	referralStateHas(t, where, sheet,
		"enabled = Sdk.referralCodeComplete(viewModel.referralCode.text) && !updating",
		"referralCodeViewModel.referralNetworkUpdating.collectAsState()",
		"referralCodeViewModel.refreshReferralNetwork()",
		"referralCodeViewModel.updateReferralNetwork(viewModel.referralCode.text)",
		"referralCodeViewModel.unlinkReferralNetwork",
		"outcome == Sdk.ReferralNetworkUpdateOutcomeLinked",
		"outcome == Sdk.ReferralNetworkUpdateOutcomeUnlinked",
	)
	// each outcome in the app's strings; no verdict is never an invalid code
	words := referralStateBody(t, where, sheet, "val outcomeMessage: (String) -> String =")
	referralStateHas(t, where+".outcomeMessage", words,
		"Sdk.ReferralNetworkUpdateOutcomeInvalid -> invalidCodeMessage",
		"Sdk.ReferralNetworkUpdateOutcomeCapped -> cappedCodeMessage",
		"else -> requestFailedMessage",
	)
	referralStateHas(t, where, sheet,
		"invalidCodeMessage = stringResource(id = R.string.invalid_referral_code)",
		"cappedCodeMessage = stringResource(id = R.string.referral_code_capped)",
		"requestFailedMessage = stringResource(id = R.string.something_went_wrong)",
	)
	// its own gate, and the server's raw refusal
	referralStateNone(t, where, sheet, "length == 6", "error.message", "isUpdatingReferralNetwork")
	model := referralStateKotlin(t, "ui/settings/updateReferralNetworkBottomSheet/UpdateReferralNetworkBottomSheetViewModel.kt")
	referralStateNone(t, "UpdateReferralNetworkBottomSheetViewModel", model,
		"deviceManager",
		"setNetworkReferral",
		"unlinkReferralNetwork",
		"_isUpdatingReferralNetwork",
	)
}
