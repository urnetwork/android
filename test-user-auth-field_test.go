package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The login's email or phone field reads the sdk's one rule,
// Sdk.classifyUserAuth, on every app (owner, 2026-12-08: "Fix now, through
// the SDK"). Each flavor's LoginViewModel took Android's own email pattern
// (Patterns.EMAIL_ADDRESS) beside the sdk phone rule, and the create-network
// and reset screens took the platform phone pattern, which passes
// "(555) 123-4567", a format the login does not send. The four flavor copies
// of sign-in each held the rule.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-user-auth-field_test.go

const userAuthFieldSourceRoot = "app/app/src"

var userAuthFieldFlavors = []string{"google", "ungoogle", "solana_dapp", "ethos_dapp"}

func userAuthFieldRead(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), userAuthFieldSourceRoot, rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func userAuthFieldCode(source string) string {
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

func userAuthFieldKotlin(t *testing.T, rel string) string {
	t.Helper()
	return userAuthFieldCode(userAuthFieldRead(t, rel))
}

// The block that opens at the first "{" at or after from, through the "}"
// that closes it.
func userAuthFieldBlock(t *testing.T, source string, from int, what string) string {
	t.Helper()
	open := strings.Index(source[from:], "{")
	if open < 0 {
		t.Fatalf("%s has no body", what)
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
				return source[open : i+1]
			}
		}
	}
	t.Fatalf("%s does not close", what)
	return ""
}

// The body of the declaration that starts with `declaration`.
func userAuthFieldBody(t *testing.T, source string, declaration string) string {
	t.Helper()
	at := strings.Index(source, declaration)
	if at < 0 {
		t.Fatalf("no %q", declaration)
	}
	return userAuthFieldBlock(t, source, at, declaration)
}

// The app's own email or phone patterns, and the phone predicates used one by
// one to build its own rule.
var userAuthFieldOwnRule = regexp.MustCompile(`Patterns\.(EMAIL_ADDRESS|PHONE)|Sdk\.is(Valid|Invalid)UserAuthPhone`)

// Each flavor's field reads Sdk.classifyUserAuth when it changes, and keeps
// no rule of its own.
func TestUserAuthFieldReadsSdkClassification(t *testing.T) {
	for _, flavor := range userAuthFieldFlavors {
		rel := flavor + "/java/com/bringyour/network/ui/login/LoginViewModel.kt"
		code := userAuthFieldKotlin(t, rel)
		if own := userAuthFieldOwnRule.FindString(code); own != "" {
			t.Errorf("%s keeps its own rule: %s", rel, own)
		}
		setUserAuth := userAuthFieldBody(t, code, "val setUserAuth:")
		for _, want := range []string{
			"Sdk.classifyUserAuth(userAuth.text)",
			"canContinue = classification.canContinue",
			"continueShowsPhoneFormat = classification.continueShowsPhoneFormat",
		} {
			if !strings.Contains(setUserAuth, want) {
				t.Errorf("%s setUserAuth has no %q", rel, want)
			}
		}
	}
}

// Continue sends only what the sdk enables, and shows the format message for
// a phone number in another format instead of sending it.
func TestUserAuthFieldContinue(t *testing.T) {
	gate := regexp.MustCompile(`userAuthInProgress\s*->\s*\{\s*\}\s*!canContinue\s*->\s*\{\s*\}\s*continueShowsPhoneFormat\s*->\s*\{\s*phoneFormatNotice\s*=\s*true\s*\}\s*else\s*->`)
	for _, flavor := range userAuthFieldFlavors {
		rel := flavor + "/java/com/bringyour/network/ui/login/LoginViewModel.kt"
		code := userAuthFieldKotlin(t, rel)
		login := userAuthFieldBody(t, code, "val login: (")
		if !gate.MatchString(login) {
			t.Errorf("%s login does not gate on canContinue, then continueShowsPhoneFormat, before it sends", rel)
		}

		rel = flavor + "/java/com/bringyour/network/ui/login/LoginInitial.kt"
		code = userAuthFieldKotlin(t, rel)
		if strings.Contains(code, "isValidUserAuth") || strings.Contains(code, "isInvalidPhone") {
			t.Errorf("%s still derives Continue from isValidUserAuth / isInvalidPhone", rel)
		}
		if got := strings.Count(code, "!isLoginInProgress && canContinue"); got != 2 {
			t.Errorf("%s: Get started and the keyboard's Go read canContinue %d times, want 2", rel, got)
		}
		if !strings.Contains(code, "canContinue = loginViewModel.canContinue") {
			t.Errorf("%s does not pass the view model's canContinue", rel)
		}
	}
}

// The create-network and reset screens, and the verify headings, read the same
// rule: no platform email or phone pattern is left in sign-in.
func TestUserAuthFieldNoPlatformPatterns(t *testing.T) {
	cases := []struct {
		rel   string
		wants []string
	}{
		{
			rel: "main/java/com/bringyour/network/ui/login/LoginCreateNetwork.kt",
			wants: []string{
				"Sdk.classifyUserAuth(emailOrPhone.text).valid",
				"Sdk.classifyUserAuth(params.userAuth).kind == Sdk.UserAuthKindEmail",
			},
		},
		{
			rel:   "main/java/com/bringyour/network/ui/login/LoginPasswordReset.kt",
			wants: []string{"Sdk.classifyUserAuth(user.text).valid"},
		},
		{
			rel:   "main/java/com/bringyour/network/ui/login/LoginVerify.kt",
			wants: []string{"val isEmail = Sdk.classifyUserAuth(userAuth).kind == Sdk.UserAuthKindEmail"},
		},
		{
			rel:   "main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt",
			wants: []string{"val isEmail = Sdk.classifyUserAuth(flow.userAuth).kind == Sdk.UserAuthKindEmail"},
		},
	}
	for _, c := range cases {
		code := userAuthFieldKotlin(t, c.rel)
		if own := userAuthFieldOwnRule.FindString(code); own != "" {
			t.Errorf("%s keeps its own rule: %s", c.rel, own)
		}
		for _, want := range c.wants {
			if !strings.Contains(code, want) {
				t.Errorf("%s has no %q", c.rel, want)
			}
		}
	}
}
