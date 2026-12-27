package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The verify step shows a translated line chosen by the sdk's kind,
// Sdk.verifyRefusalKindForError (owner 2026-12-08), never the server's
// English: a refused code reads verify_input_invalid, the session cap its own
// line, a code that was not checked why (account_too_many_tries for a 429,
// site_payment_error_network for no answer, api_error_busy for a 503: monitor
// alert 202, the lines ur.io's verify screen uses), any other failure
// verify_error. The sign-in words rule showed the server's "Invalid code."
// here, and the text form of the kind read a 429, no answer and a 503 all as
// verify_error.
// Run: GOWORK=off go test -count=1 test-verify-refusal-kind_test.go

func verifyKindRead(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, _ := runtime.Caller(0)
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network/ui/login", rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

func TestVerifyRefusalIsTheSdksKind(t *testing.T) {
	verify := verifyKindRead(t, "LoginVerify.kt")
	for _, want := range []string{
		"val verifyCodeErrMsg = stringResource(id = R.string.verify_input_invalid)",
		`Sdk.verifyRefusalKindForError(err, false, "", ""),`,
		`Sdk.verifyRefusalKindForError(null, true, result.error.code ?: "", result.error.message ?: ""),`,
	} {
		if !strings.Contains(verify, want) {
			t.Errorf("LoginVerify.kt has no %q", want)
		}
	}
	if strings.Contains(verify, "result.error.message, verifyErrMsg)") {
		t.Error("LoginVerify.kt still shows the server's words for a refused code")
	}
	if strings.Contains(verify, "Sdk.verifyRefusalKindFor(") {
		t.Error("LoginVerify.kt still reads the verify kind from the error's text")
	}
	refusal := verifyKindRead(t, "SignInRefusal.kt")
	for _, want := range []string{
		"Sdk.VerifyRefusalKindSessionLimit -> signInErrorMessage(context, Sdk.SessionErrorCodeLimitReached, null) ?: failed",
		"Sdk.VerifyRefusalKindCode -> codeRefused",
		"Sdk.VerifyRefusalKindTooManyTries -> context.getString(R.string.account_too_many_tries)",
		"Sdk.VerifyRefusalKindUnreachable -> context.getString(R.string.site_payment_error_network)",
		"Sdk.VerifyRefusalKindBusy -> context.getString(R.string.api_error_busy)",
	} {
		if !strings.Contains(refusal, want) {
			t.Errorf("SignInRefusal.kt has no %q", want)
		}
	}
	// each line the kinds use is in the app's strings
	_, source, _, _ := runtime.Caller(0)
	strings_, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src/main/res/values/strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	for _, name := range []string{"account_too_many_tries", "site_payment_error_network", "api_error_busy"} {
		if !strings.Contains(string(strings_), `<string name="`+name+`">`) {
			t.Errorf("strings.xml has no %s", name)
		}
	}
}

// An email or phone added to the account has the same code step, and its sheet
// words a failed verify by the same kind. It showed one generic line for a code
// that was not checked, and the server's English for a refused one.
func TestAddedSignInVerifyIsTheSdksKind(t *testing.T) {
	sheet := verifyKindRead(t, "../settings/AddAuthMethodSheet.kt")
	start := strings.Index(sheet, "override fun verifyCode(")
	if start < 0 {
		t.Fatal("AddAuthMethodSheet.kt has no verifyCode")
	}
	verify := sheet[start:]
	if end := strings.Index(verify, "nowMillis = "); 0 <= end {
		verify = verify[:end]
	}
	for _, want := range []string{
		"Sdk.verifyRefusalKindForError(",
		"signedInErrorMessage(context, refusalCode, null)",
		"verifyFailureMessage(context, refusalKind, verifyErrMsg, verifyCodeErrMsg)",
	} {
		if !strings.Contains(verify, want) {
			t.Errorf("AddAuthMethodSheet.kt verifyCode has no %q", want)
		}
	}
	for _, unwanted := range []string{"signInMethodFailure(", "refusalMessage"} {
		if strings.Contains(verify, unwanted) {
			t.Errorf("AddAuthMethodSheet.kt verifyCode still has %q", unwanted)
		}
	}
	if !strings.Contains(sheet, "val verifyCodeErrMsg = stringResource(id = R.string.verify_input_invalid)") {
		t.Error("AddAuthMethodSheet.kt has no line for a refused code")
	}
}
