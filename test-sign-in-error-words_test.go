package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// Every sign-in path chooses its words by the sdk's one rule,
// Sdk.signInErrorText (owner, 2026-12-08: "Fix now, through the SDK"): the
// server's words for a refusal, else the screen's own line, never the call's
// own error. Only single sign-on had the rule (signInRefusalMessage). The
// discovery, password, code, recovery phrase, wallet, create network, verify
// and instant account paths showed err.message as Go wrote it offline ("Post
// ...: dial tcp ..."), a refusal by HTTP status's raw body ("400 Bad Request:
// invalid_request"), and a bare code as it came; in every flavor copy.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-sign-in-error-words_test.go

const signInWordsSourceRoot = "app/app/src"

var signInWordsFlavors = []string{"google", "ungoogle", "solana_dapp", "ethos_dapp"}

func signInWordsRead(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), signInWordsSourceRoot, rel))
	if err != nil {
		t.Fatal(err)
	}
	return signInWordsCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func signInWordsCode(source string) string {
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

// The helpers take the words from the sdk's rule.
func TestSignInErrorWordsHelpersAreTheSdks(t *testing.T) {
	const rel = "main/java/com/bringyour/network/ui/login/SignInRefusal.kt"
	code := signInWordsRead(t, rel)
	for _, want := range []string{
		"internal fun signInFailureWords(context: Context, err: Exception?, code: String?, message: String?): String? =",
		"?: Sdk.signInErrorText(err?.let { it.message ?: it.toString() } ?: \"\", message ?: \"\").ifEmpty { null }",
		"signInFailureWords(context, err, code, message) ?: fallback",
	} {
		if !strings.Contains(code, want) {
			t.Errorf("%s has no %q", rel, want)
		}
	}
}

// No flavor shows a call's own error or a refusal's raw message.
func TestSignInErrorWordsEveryFlavor(t *testing.T) {
	for _, flavor := range signInWordsFlavors {
		for _, rel := range []string{
			flavor + "/java/com/bringyour/network/ui/login/LoginViewModel.kt",
			flavor + "/java/com/bringyour/network/LoginActivity.kt",
		} {
			code := signInWordsRead(t, rel)
			for _, raw := range []string{
				"setLoginError(err.message)",
				"onError(err.message",
				"signInErrorMessage(ctx, result.error.code, result.error.message)",
				"signInErrorMessage(this@LoginActivity, resultError.code, resultError.message)",
			} {
				if strings.Contains(code, raw) {
					t.Errorf("%s still shows the raw error: %s", rel, raw)
				}
			}
			if !strings.Contains(code, "signInFailureMessage(") {
				t.Errorf("%s does not choose its words through signInFailureMessage", rel)
			}
		}
	}
}

// The shared screens choose their words through the same rule.
func TestSignInErrorWordsSharedScreens(t *testing.T) {
	const base = "main/java/com/bringyour/network/"
	cases := []struct {
		rel   string
		wants []string
		raws  []string
	}{
		{
			rel: "ui/login/LoginVerify.kt",
			// the verify step words the sdk's kind (test-verify-refusal-kind_test.go)
			wants: []string{
				"verifyFailureMessage(",
				"Sdk.verifyRefusalKindForError(",
			},
			raws: []string{"verifyError = err.message"},
		},
		{
			rel:   "ui/login/LoginCreateNetwork.kt",
			wants: []string{"is CreateNetworkLine.CallFailed -> signInFailureMessage(context, line.error, null, null, generic)"},
			raws:  []string{"createNetworkError = err.message", "line.error.message"},
		},
		{
			rel: "ui/login/CreateNetworkInstant.kt",
			wants: []string{
				"is InstantSignUpLine.CallFailed -> signInFailureMessage(context, line.error, null, null, ",
				"is InstantSignUpLine.Refused -> signInFailureMessage(context, null, line.code, line.message, ",
			},
			raws: []string{"_error.value = err.message", "line.error.message"},
		},
		{
			rel: "ui/login/AuthCodeLoginSheet.kt",
			wants: []string{
				"signInFailureMessage(context, line.error, null, null, context.getString(R.string.auth_code_error))",
				"signInFailureMessage(context, null, line.code, line.message, context.getString(R.string.auth_code_error))",
			},
			raws: []string{"authCodeLoginError = error.message", "onErr(error.message)", "line.error.message"},
		},
		{
			rel:   "ui/login/BittensorLogin.kt",
			wants: []string{"errorMessage = signInFailureWords(application, err, result?.error?.code, result?.error?.message),"},
			raws:  []string{"errorMessage = err?.message"},
		},
		{
			// the password step's failed call is worded where its error is
			// read (MainApplication), never shown as the call's text
			rel:   "ui/login/LoginPassword.kt",
			wants: []string{"loginError = completion.message ?: loginErrMsg"},
			raws:  []string{"signInErrorLine("},
		},
		{
			rel:   "ui/login/LoginPasswordReset.kt",
			wants: []string{"passwordResetError = signInFailureMessage(context, err, null, null, passwordResetErrorMsg)"},
			raws:  []string{"passwordResetError = err.message", "signInErrorLine("},
		},
		{
			rel:   "ui/login/LoginPasswordResetAfterSend.kt",
			wants: []string{"passwordResetError = signInFailureMessage(context, err, null, null, passwordResetErrorMsg)"},
			raws:  []string{"passwordResetError = err.message", "signInErrorLine("},
		},
		{
			rel:   "MainApplication.kt",
			wants: []string{"com.bringyour.network.ui.login.signInFailureWords("},
			raws:  []string{"com.bringyour.network.ui.login.signInErrorMessage("},
		},
	}
	for _, c := range cases {
		code := signInWordsRead(t, base+c.rel)
		for _, want := range c.wants {
			if !strings.Contains(code, want) {
				t.Errorf("%s has no %q", c.rel, want)
			}
		}
		for _, raw := range c.raws {
			if strings.Contains(code, raw) {
				t.Errorf("%s still shows the raw error: %s", c.rel, raw)
			}
		}
	}
}

// Support inbox 10236 (monitor alert 229): the api refused a password sign-in
// with its attempt limit, a 429 with Retry-After shared by the email step, the
// password step and the reset, and every sign-in screen showed "Something
// went wrong. Try again.", since a failed call had no words of its own. A
// failed call is worded by the sdk's kind of its error
// (Sdk.signInFailureKindForError): too many tries for a 429, could not connect
// for no answer, busy for a 503, in the verify step's lines; the password
// step's failed call is worded where its error is read, never by its text.
func TestSignInFailureWordsReadTheSdksSignInKind(t *testing.T) {
	refusal := signInWordsRead(t, "main/java/com/bringyour/network/ui/login/SignInRefusal.kt")
	for _, want := range []string{
		"?: signInCallFailureLine(context, err)",
		"err?.let { signInFailureKindLineRes(Sdk.signInFailureKindForError(it)) }?.let { context.getString(it) }",
		"Sdk.SignInFailureKindTooManyTries -> R.string.account_too_many_tries",
		"Sdk.SignInFailureKindUnreachable -> R.string.site_payment_error_network",
		"Sdk.SignInFailureKindBusy -> R.string.api_error_busy",
	} {
		if !strings.Contains(refusal, want) {
			t.Errorf("SignInRefusal.kt has no %q", want)
		}
	}
	application := signInWordsRead(t, "main/java/com/bringyour/network/MainApplication.kt")
	start := strings.Index(application, "currentApi.authLoginWithPassword(args) { result, error ->")
	if start < 0 {
		t.Fatal("MainApplication.kt has no password sign-in call")
	}
	password := application[start:]
	if end := strings.Index(password, "mappedResponse.fold("); 0 < end {
		password = password[:end]
	}
	if strings.Contains(password, "mappedResult to error?.message") {
		t.Errorf("the password step hands the call's own text to its screen")
	}
	for _, want := range []string{
		"mappedResult to error?.let {",
		"com.bringyour.network.ui.login.signInFailureMessage(",
		"getString(R.string.login_error),",
	} {
		if !strings.Contains(password, want) {
			t.Errorf("the password step's failed call has no %q", want)
		}
	}
}
