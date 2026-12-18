package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The sign-up form's optional referral code field follows the sdk's rule,
// ReferralCodeEntry (owner 2026-12-08: "Fix now, through the SDK"; sdk
// referral_code_entry_test.go). Each app kept its own copy of the field's
// rule, and the copies drifted: Windows sent the code with network create only
// once its own check had passed (audit item 19). This app kept its own
// normalize, check delay, stale-answer drop, verdict and create code
// (ReferralCodeField, ReferralCodeInputController). Now the entry decides them
// all, and network create sends the entry's CreateCode as is.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-referral-signup-code_test.go

const referralSignupSourceRoot = "app/app/src/main/java/com/bringyour/network"

func referralSignupRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func referralSignupKotlin(t *testing.T, name string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(referralSignupRoot(t), referralSignupSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return referralSignupCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func referralSignupCode(source string) string {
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
func referralSignupBody(t *testing.T, where, code, signature string) string {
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

// The declaration that starts with `signature`, through the blank line after
// it: an expression body, or a property with its getter.
func referralSignupDeclaration(t *testing.T, where, code, signature string) string {
	t.Helper()
	at := strings.Index(code, signature)
	if at < 0 {
		t.Fatalf("%s no longer has %q; update this test", where, signature)
	}
	declaration := code[at:]
	if end := strings.Index(declaration, "\n\n"); 0 <= end {
		declaration = declaration[:end]
	}
	return declaration
}

func referralSignupHas(t *testing.T, where, code string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if !strings.Contains(code, needle) {
			t.Errorf("%s does not have %q", where, needle)
		}
	}
}

func referralSignupNone(t *testing.T, where, code string, needles ...string) {
	t.Helper()
	for _, needle := range needles {
		if strings.Contains(code, needle) {
			t.Errorf("%s still has %q", where, needle)
		}
	}
}

func TestReferralSignupFieldIsTheSdkEntry(t *testing.T) {
	const where = "ReferralCodeInputController"
	controller := referralSignupKotlin(t, "ui/components/referral/ReferralCodeInputController.kt")
	referralSignupHas(t, where, controller,
		"Sdk.newReferralCodeEntry(api)",
		"entry.addListener",
		"entry.setCode(value.text)",
		"entry.checkNow()",
		"ReferralCodeVerdict.of(entry.snapshot?.verdict)",
		"entry.close()",
	)
	// its own normalize, check delay, stale-answer drop and online check
	referralSignupNone(t, where, controller,
		"normalize(",
		"uppercase(",
		"trim()",
		"delay(",
		"checkDelayMillis",
		"pendingCheck",
		"edit += 1",
		"verdictOf(",
		"shouldCheck(",
		"ValidateReferralCodeArgs",
		"validateReferralCode",
		"ReferralCodeChecker",
	)
}

func TestReferralSignupCreateCodeIsTheEntrys(t *testing.T) {
	const where = "ReferralCodeInputController"
	controller := referralSignupKotlin(t, "ui/components/referral/ReferralCodeInputController.kt")
	// read from the entry when create asks: a code typed just before Continue
	// goes along before its change reaches the main thread
	createCode := referralSignupDeclaration(t, where, controller, "val createCode: String")
	referralSignupHas(t, where+".createCode", createCode, "get() = entry.snapshot?.createCode")
	referralSignupNone(t, where+".createCode", createCode, "verdict", "Invalid", "Capped")

	field := referralSignupKotlin(t, "ui/components/referral/ReferralCodeField.kt")
	referralSignupNone(t, "ReferralCodeField.kt", field,
		"object ReferralCodeField",
		"fun normalize(",
		"fun shouldCheck(",
		"fun verdictOf(",
		"fun createCode(",
		"CHECK_DELAY_MILLIS",
	)
	// the sdk's verdicts, as the field draws them
	of := referralSignupBody(t, "ReferralCodeVerdict", field, "fun of(")
	referralSignupHas(t, "ReferralCodeVerdict.of", of,
		"Sdk.ReferralCodeVerdictChecking -> Checking",
		"Sdk.ReferralCodeVerdictValid -> Valid",
		"Sdk.ReferralCodeVerdictInvalid -> Invalid",
		"Sdk.ReferralCodeVerdictCapped -> Capped",
		"Sdk.ReferralCodeVerdictCheckFailed -> CheckFailed",
		"else -> Unchecked",
	)
}

func TestReferralSignupFormsSendTheEntrysCode(t *testing.T) {
	for _, c := range []struct {
		name  string
		sends []string
	}{
		{
			name:  "ui/login/LoginCreateNetworkViewModel.kt",
			sends: []string{"args.referralCode = referralInput.createCode\n"},
		},
		{
			// the instant sign-up's details carry the code to its create
			// (InstantSignUpFlow), which a resumed sign-up sends again
			name:  "ui/login/CreateNetworkInstantViewModel.kt",
			sends: []string{"referralCode = referralInput.createCode,\n", "args.referralCode = details.referralCode\n"},
		},
	} {
		name := c.name
		model := referralSignupKotlin(t, name)
		referralSignupHas(t, name, model,
			// one entry per create form, over the api with no session yet
			"ReferralCodeInputController(\n        viewModelScope,\n        networkSpaceManagerProvider.getNetworkSpace()?.api,\n    )",
			"referralInput.close()",
		)
		// network create sends the entry's code, always, as is
		referralSignupHas(t, name, model, c.sends...)
		referralSignupNone(t, name, model, "createCode?.", "apiReferralCodeChecker")
		cleared := referralSignupBody(t, name, model, "override fun onCleared(")
		referralSignupHas(t, name+".onCleared", cleared, "referralInput.close()")
	}
}

func TestReferralSignupCheckIsOnlyTheSdkEntrys(t *testing.T) {
	src := filepath.Join(referralSignupRoot(t), "app/app/src")
	found := 0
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
		if !strings.HasSuffix(path, ".kt") {
			return nil
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		found++
		// the entry's online check (POST /referral-code/validate)
		referralSignupNone(t, rel, referralSignupCode(string(data)), "ValidateReferralCodeArgs", ".validateReferralCode(args")
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if found == 0 {
		t.Fatal("no Kotlin found under app/app/src")
	}
}
