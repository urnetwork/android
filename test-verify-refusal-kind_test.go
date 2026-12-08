package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The verify step shows a translated line chosen by the sdk's kind,
// Sdk.verifyRefusalKindFor (owner 2026-12-08), never the server's English:
// a refused code reads verify_input_invalid, the session cap its own line, any
// other failure verify_error. The sign-in words rule showed the server's
// "Invalid code." here.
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
		`Sdk.verifyRefusalKindFor(err.message ?: err.toString(), false, "", ""),`,
		`Sdk.verifyRefusalKindFor("", true, result.error.code ?: "", result.error.message ?: ""),`,
	} {
		if !strings.Contains(verify, want) {
			t.Errorf("LoginVerify.kt has no %q", want)
		}
	}
	if strings.Contains(verify, "result.error.message, verifyErrMsg)") {
		t.Error("LoginVerify.kt still shows the server's words for a refused code")
	}
	refusal := verifyKindRead(t, "SignInRefusal.kt")
	for _, want := range []string{
		"Sdk.VerifyRefusalKindSessionLimit -> signInErrorMessage(context, Sdk.SessionErrorCodeLimitReached, null) ?: failed",
		"Sdk.VerifyRefusalKindCode -> codeRefused",
	} {
		if !strings.Contains(refusal, want) {
			t.Errorf("SignInRefusal.kt has no %q", want)
		}
	}
}
