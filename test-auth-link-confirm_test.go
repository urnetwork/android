package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"sort"
	"strings"
	"testing"
)

// A sign-in that arrives from outside the app asks first (owner 2026-12-18:
// "Yes, add the confirm"). The sign-in activity takes ur:// links:
//   - an auth code link (ur://…?auth_code=, https://ur.io/c?auth_code=);
//   - a wallet bridge return (ur://bittensor-sign-message), which the app's
//     own waiting session proves (BittensorReturnAction.Proven) or does not
//     (BittensorReturnAction.Legacy).
//
// The sdk decides (SignInLinkPromptFor): a sign-in from a link asks "Sign in
// to <network>?" while signed out and the switch prompt while signed in to
// another network; only a return the app's own waiting session proved signs
// in at once. The Earnings wallet connect takes only a return its waiting
// session proved or refused. These read every flavor's LoginActivity, with
// its comments blanked so prose can't satisfy a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-auth-link-confirm_test.go

var authLinkFlavors = []string{"google", "ungoogle", "ethos_dapp", "solana_dapp"}

func authLinkRead(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), rel))
	if err != nil {
		t.Fatal(err)
	}
	return authLinkCode(string(data))
}

func authLinkActivity(t *testing.T, flavor string) string {
	t.Helper()
	return authLinkRead(t, filepath.Join("app/app/src", flavor, "java/com/bringyour/network/LoginActivity.kt"))
}

// The Kotlin with its comments blanked (line, block and doc comments outside
// string literals). Line breaks are kept.
func authLinkCode(source string) string {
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

// The "{...}" block that opens at the first "{" at or after `from`: its start
// and end (past the closing brace), or -1, -1.
func authLinkBlockAt(source string, from int) (int, int) {
	open := strings.Index(source[from:], "{")
	if open < 0 {
		return -1, -1
	}
	open += from
	depth := 0
	for i := open; i < len(source); i++ {
		switch source[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return open, i + 1
			}
		}
	}
	return -1, -1
}

// The block that opens after the first `marker`.
func authLinkBlock(t *testing.T, flavor string, source string, marker string) string {
	t.Helper()
	at := strings.Index(source, marker)
	if at < 0 {
		t.Fatalf("%s: no %q", flavor, marker)
	}
	start, end := authLinkBlockAt(source, at+len(marker))
	if start < 0 {
		t.Fatalf("%s: the block after %q does not close", flavor, marker)
	}
	return source[start:end]
}

var authLinkFun = regexp.MustCompile(`\bfun ([A-Za-z0-9_]+)\(`)

// The functions whose bodies call `callee(`: the innermost named function
// around each call.
func authLinkCallers(source string, callee string) []string {
	type span struct {
		name       string
		start, end int
	}
	var funs []span
	for _, m := range authLinkFun.FindAllStringSubmatchIndex(source, -1) {
		start, end := authLinkBlockAt(source, m[1])
		if start < 0 {
			continue
		}
		funs = append(funs, span{source[m[2]:m[3]], start, end})
	}
	callers := map[string]bool{}
	call := regexp.MustCompile(`(^|[^A-Za-z0-9_])` + regexp.QuoteMeta(callee) + `\(`)
	for _, m := range call.FindAllStringIndex(source, -1) {
		at := m[0]
		if strings.HasSuffix(source[:at+1], "fun ") || strings.HasSuffix(source[:at], "fun") {
			continue
		}
		inner := ""
		innerStart := -1
		for _, f := range funs {
			if f.start <= at && at < f.end && innerStart < f.start {
				inner, innerStart = f.name, f.start
			}
		}
		callers[inner] = true
	}
	names := make([]string, 0, len(callers))
	for name := range callers {
		names = append(names, name)
	}
	sort.Strings(names)
	return names
}

// The root cause: an auth code link's sign-in went straight to the client
// step (welcomeThenAuthClientAndFinish) while signed out. It goes to the sdk's
// prompt now, as a sign-in from outside the app.
func TestAuthCodeLinkAsksBeforeItSignsIn(t *testing.T) {
	for _, flavor := range authLinkFlavors {
		activity := authLinkActivity(t, flavor)
		codeLogin := authLinkBlock(t, flavor, activity, "request.api.authCodeLogin(args)")
		if strings.Contains(codeLogin, "welcomeThenAuthClientAndFinish(") {
			t.Errorf("%s: an auth code link signs in without asking", flavor)
		}
		if !strings.Contains(codeLogin, "signInFromLink(") || !strings.Contains(codeLogin, "startedByApp = false,") {
			t.Errorf("%s: an auth code link's sign-in does not go through signInFromLink as one from outside the app", flavor)
		}
	}
}

// signInFromLink applies the sdk's decision: only sign_in signs in, the
// confirm actions show their prompt, and nothing else signs in.
func TestLinkSignInFollowsTheSdkPrompt(t *testing.T) {
	for _, flavor := range authLinkFlavors {
		activity := authLinkActivity(t, flavor)
		body := authLinkBlock(t, flavor, activity, "private fun signInFromLink(")
		if !strings.Contains(body, `Sdk.signInLinkPromptFor(storedByJwt ?: "", byJwt, startedByApp)`) {
			t.Errorf("%s: signInFromLink does not ask the sdk", flavor)
		}
		read := strings.Index(body, "localState.getByJwt { storedByJwt, _ -> decide(storedByJwt) }")
		if read < 0 || !strings.Contains(body, "decide(null)") {
			t.Errorf("%s: the stored sign-in is not read on the local state's thread", flavor)
		}
		decide := authLinkBlock(t, flavor, body, "val decide: (String?) -> Unit =")
		if !strings.HasPrefix(strings.TrimSpace(strings.TrimPrefix(decide, "{ storedByJwt ->")), "app.dispatchLoginContinuation(request) {") {
			t.Errorf("%s: the decision is not applied in the login's continuation", flavor)
		}
		for _, branch := range []struct {
			action string
			sets   string
		}{
			{"Sdk.SignInLinkActionConfirmSignIn ->", "promptLinkSignIn = true"},
			{"Sdk.SignInLinkActionConfirmSwitch ->", "promptAccountSwitch = true"},
			{"Sdk.SignInLinkActionSameNetwork ->", "setLinksAndStartMain("},
			{"else ->", "loginViewModel.setLoginError(invalidMessage)"},
		} {
			block := authLinkBlock(t, flavor, body, branch.action)
			if strings.Contains(block, "welcomeThenAuthClientAndFinish(") {
				t.Errorf("%s: %s signs in", flavor, branch.action)
			}
			if !strings.Contains(block, branch.sets) {
				t.Errorf("%s: %s does not %s", flavor, branch.action, branch.sets)
			}
		}
		if !strings.Contains(authLinkBlock(t, flavor, body, "Sdk.SignInLinkActionSignIn ->"), "welcomeThenAuthClientAndFinish(") {
			t.Errorf("%s: sign_in does not sign in", flavor)
		}
	}
}

// Only sign-ins matched to the app's own attempt reach the client step
// directly: the browser sign-ins (Apple, Google on the de-Googled build,
// Microsoft and X), each checked against its attempt's state and nonce, the
// sdk's sign_in, and the prompt's Sign in. A new path that signs in from a
// link goes through signInFromLink instead.
func TestOnlyMatchedOrConfirmedSignInsReachTheClientStep(t *testing.T) {
	allowed := map[string]bool{
		"acceptLinkSignIn":  true,
		"signInFromLink":    true,
		"appleOAuthLogin":   true,
		"browserOAuthLogin": true,
		"googleOAuthLogin":  true,
	}
	for _, flavor := range authLinkFlavors {
		callers := authLinkCallers(authLinkActivity(t, flavor), "welcomeThenAuthClientAndFinish")
		found := map[string]bool{}
		for _, caller := range callers {
			found[caller] = true
			if !allowed[caller] {
				t.Errorf("%s: %q signs in without the sdk's prompt or a matched attempt", flavor, caller)
			}
		}
		for _, caller := range []string{"acceptLinkSignIn", "signInFromLink"} {
			if !found[caller] {
				t.Errorf("%s: %s does not sign in", flavor, caller)
			}
		}
	}
}

// A wallet bridge return signs in at once only when its waiting session
// proved it; any other asks.
func TestWalletSignInReturnAsksUnlessItsSessionProvedIt(t *testing.T) {
	for _, flavor := range authLinkFlavors {
		activity := authLinkActivity(t, flavor)
		if !strings.Contains(activity, "bittensorSignMessageLogin(bridgeUri, startedByApp = action is BittensorReturnAction.Proven)") {
			t.Errorf("%s: the wallet return's sign-in does not say whether its session proved it", flavor)
		}
		body := authLinkBlock(t, flavor, activity, "private fun bittensorSignMessageLogin(uri: Uri, startedByApp: Boolean)")
		signIn := authLinkBlock(t, flavor, body, "if (networkJwt != null)")
		if strings.Contains(signIn, "welcomeThenAuthClientAndFinish(") || !strings.Contains(signIn, "startedByApp = startedByApp,") {
			t.Errorf("%s: the wallet sign-in does not go through signInFromLink", flavor)
		}
	}
}

// A connect return no session waited for never reaches the Earnings screen,
// which would set it as the payout wallet.
func TestWalletConnectReturnWithoutWaitingSessionIsDropped(t *testing.T) {
	guard := `if (bridgeUri.getQueryParameter("purpose") == BITTENSOR_SIGN_PURPOSE_CONNECT && action == BittensorReturnAction.Legacy)`
	for _, flavor := range authLinkFlavors {
		activity := authLinkActivity(t, flavor)
		at := strings.Index(activity, guard)
		forward := strings.Index(activity, "forwardWalletConnectToMain(bridgeUri)")
		if at < 0 || forward < 0 || forward < at {
			t.Errorf("%s: a connect return no session waited for is forwarded to the Earnings screen", flavor)
			continue
		}
		block := authLinkBlock(t, flavor, activity[at:], guard)
		if !strings.Contains(block, "return") || strings.Contains(block, "forwardWalletConnectToMain(") {
			t.Errorf("%s: the connect return guard does not drop the return", flavor)
		}
		if strings.Count(activity, "forwardWalletConnectToMain(") != 2 {
			t.Errorf("%s: forwardWalletConnectToMain has another caller", flavor)
		}
	}
}

// The prompt: drawn while signed out, Sign in signs in only while the request
// is current, Cancel and back drop the link's sign-in.
func TestLinkSignInPromptIsDrawnAndAnswered(t *testing.T) {
	screen := authLinkRead(t, "app/app/src/main/java/com/bringyour/network/ui/login/SignInLinkScreen.kt")
	for _, want := range []string{
		"stringResource(id = R.string.sign_in_link_title, linkNetworkName)",
		"loginActivity.acceptLinkSignIn(request, targetJwt)",
		"loginActivity.declineLinkSignIn()",
		"BackHandler(onBack = onDecline)",
	} {
		if !strings.Contains(screen, want) {
			t.Errorf("SignInLinkScreen: missing %s", want)
		}
	}
	navHost := authLinkRead(t, "app/app/src/main/java/com/bringyour/network/ui/LoginNavHost.kt")
	if !regexp.MustCompile(`else if \(promptLinkSignIn && !linkNetworkName\.isNullOrEmpty\(\)\) \{\s*SignInLinkScreen\(`).MatchString(navHost) {
		t.Error("LoginNavHost does not draw SignInLinkScreen while the prompt waits")
	}
	strings_ := authLinkRead(t, "app/app/src/main/res/values/strings.xml")
	if !strings.Contains(strings_, `<string name="sign_in_link_title">Sign in to %1$s?</string>`) {
		t.Error("no sign_in_link_title string")
	}
	for _, flavor := range authLinkFlavors {
		activity := authLinkActivity(t, flavor)
		if !strings.Contains(activity, "promptLinkSignIn = promptLinkSignIn,") || !strings.Contains(activity, "linkNetworkName = linkNetworkName,") {
			t.Errorf("%s: the prompt's state does not reach LoginNavHost", flavor)
		}
		accept := authLinkBlock(t, flavor, activity, "fun acceptLinkSignIn(")
		current := strings.Index(accept, "app.isCurrentLoginRequest(request)")
		signIn := strings.Index(accept, "welcomeThenAuthClientAndFinish(")
		if current < 0 || signIn < 0 || signIn < current {
			t.Errorf("%s: Sign in does not check the request is still current first", flavor)
		}
		decline := authLinkBlock(t, flavor, activity, "fun declineLinkSignIn(")
		for _, want := range []string{"promptLinkSignIn = false", "targetJwt = null", "targetLoginRequest = null"} {
			if !strings.Contains(decline, want) {
				t.Errorf("%s: Cancel does not set %s", flavor, want)
			}
		}
		if strings.Contains(decline, "welcomeThenAuthClientAndFinish(") {
			t.Errorf("%s: Cancel signs in", flavor)
		}
	}
}
