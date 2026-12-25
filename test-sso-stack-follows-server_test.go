package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The single sign-on stack follows the server (owner, 2026-12-25: "Yes, all
// apps follow the server"): it was a fixed list, so a provider with a security
// problem stayed on every sign-in screen until an app release. The app asks for
// the list only when the sign-in screen shows, never when it opens signed in,
// and the screen draws before the answer. That is the one request the screen
// makes by showing. Add a sign-in method asks nothing: it offers every provider
// the build runs, and the server refuses one that is off with words the sheet
// shows.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-sso-stack-follows-server_test.go

const ssoOpenSourceRoot = "app/app/src"

func ssoOpenRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func ssoOpenRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(ssoOpenRoot(t), ssoOpenSourceRoot, rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func ssoOpenCode(source string) string {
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

func ssoOpenKotlin(t *testing.T, rel string) string {
	t.Helper()
	return ssoOpenCode(ssoOpenRead(t, rel))
}

// The block that opens at the first "{" at or after from, through the "}"
// that closes it.
func ssoOpenBlock(t *testing.T, source string, from int, what string) string {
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

// A function, from its declaration through the "}" that closes its body.
func ssoOpenFunction(t *testing.T, source string, declaration string) string {
	t.Helper()
	at := strings.Index(source, declaration)
	if at < 0 {
		t.Fatalf("no %q", declaration)
	}
	parens := 0
	end := at
	for i := at + strings.Index(source[at:], "("); i < len(source); i++ {
		if source[i] == '(' {
			parens++
		} else if source[i] == ')' {
			parens--
			if parens == 0 {
				end = i
				break
			}
		}
	}
	body := ssoOpenBlock(t, source, end, declaration)
	return source[at : strings.Index(source[end:], body)+end+len(body)]
}

// The effects of a composable that run when it first composes, each with its
// keys and body: LaunchedEffect, DisposableEffect, the lifecycle effects,
// SideEffect and produceState.
var ssoOpenEffect = regexp.MustCompile(`\b(LaunchedEffect|DisposableEffect|LifecycleResumeEffect|LifecycleStartEffect|SideEffect|produceState)\b`)

type ssoOpenEffectBlock struct {
	line int
	name string
	body string
}

func ssoOpenEffects(t *testing.T, source string, what string) []ssoOpenEffectBlock {
	t.Helper()
	var effects []ssoOpenEffectBlock
	for _, at := range ssoOpenEffect.FindAllStringIndex(source, -1) {
		rest := source[at[1]:]
		trimmed := strings.TrimLeft(rest, " \t")
		from := at[1] + len(rest) - len(trimmed)
		if strings.HasPrefix(trimmed, "(") {
			parens := 0
			for i := from; i < len(source); i++ {
				if source[i] == '(' {
					parens++
				} else if source[i] == ')' {
					parens--
					if parens == 0 {
						from = i + 1
						break
					}
				}
			}
		} else if !strings.HasPrefix(trimmed, "{") {
			// an import, or the name in prose
			continue
		}
		effects = append(effects, ssoOpenEffectBlock{
			line: strings.Count(source[:at[0]], "\n") + 1,
			name: source[at[0]:at[1]],
			body: ssoOpenBlock(t, source, from, what),
		})
	}
	return effects
}

// An api call's marks: the sdk's Api, a value named api, a property read as
// .api, and the sign-in methods request by name.
var ssoOpenApi = regexp.MustCompile(`\bapi\b|\bApi\b|\bauthApi\b|\.api\b|getSignInMethods|requestSignInMethods`)

var ssoOpenFlavors = []string{"google", "ungoogle", "ethos_dapp", "solana_dapp"}

const ssoOpenStack = "main/java/com/bringyour/network/ui/login/SsoSignInStack.kt"
const ssoOpenSheet = "main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt"

// The stack is drawn from the sdk controller's snapshot at once. The one effect
// follows the controller, then starts it (which asks the server), and closes it
// when the surface goes or the network space changes.
func TestSsoStackDrawsThenAsksTheServer(t *testing.T) {
	code := ssoOpenKotlin(t, ssoOpenStack)
	remembered := ssoOpenFunction(t, code, "fun rememberSsoSignInStack(")
	for _, want := range []string{
		"networkSpace?.openSignInMethodsViewController(listToSdkStringList(ssoBuildSignInMethods(ssoOffered)))",
		"ssoSignInStack(controller.snapshot)",
		// an sdk object's equals is not identity
		"remember(SameObject(networkSpace), ssoOffered) {",
		"remember(SameObject(controller), ssoOffered) {",
		"DisposableEffect(SameObject(controller)) {",
	} {
		if !strings.Contains(remembered, want) {
			t.Errorf("rememberSsoSignInStack has no %q", want)
		}
	}
	effects := ssoOpenEffects(t, remembered, "rememberSsoSignInStack")
	if len(effects) != 1 {
		t.Fatalf("rememberSsoSignInStack runs %d effects", len(effects))
	}
	at := -1
	for _, step := range []string{
		"controller?.addSignInMethodsListener {",
		"controller?.start()",
		"onDispose {",
		"sub?.close()",
		"controller?.close()",
	} {
		next := strings.Index(effects[0].body, step)
		if next <= at {
			t.Errorf("the effect does not run %q in its turn: %s", step, effects[0].body)
		}
		at = next
	}
	// nothing asks before the first draw
	if count := strings.Count(code, ".start()"); count != 1 {
		t.Errorf("%s starts %d times", ssoOpenStack, count)
	}
}

// The request is the stack's alone, and only the sign-in screen shows that
// stack: an app that opens signed in asks nothing, in Add a sign-in method too.
func TestOnlyTheSignInScreenAsksForTheSignInMethods(t *testing.T) {
	root := filepath.Join(ssoOpenRoot(t), ssoOpenSourceRoot)
	entries, err := os.ReadDir(root)
	if err != nil {
		t.Fatal(err)
	}
	surfaces := map[string]bool{}
	for _, flavor := range ssoOpenFlavors {
		surfaces[flavor+"/java/com/bringyour/network/ui/login/LoginInitial.kt"] = true
	}
	read := 0
	for _, entry := range entries {
		// the app's source sets; the tests' are left to describe what they like
		if !entry.IsDir() || strings.HasPrefix(entry.Name(), "test") || strings.HasPrefix(entry.Name(), "androidTest") {
			continue
		}
		err := filepath.WalkDir(filepath.Join(root, entry.Name()), func(path string, d os.DirEntry, err error) error {
			if err != nil {
				return err
			}
			if d.IsDir() || !strings.HasSuffix(path, ".kt") {
				return nil
			}
			data, err := os.ReadFile(path)
			if err != nil {
				return err
			}
			read++
			rel, err := filepath.Rel(root, path)
			if err != nil {
				return err
			}
			rel = filepath.ToSlash(rel)
			if rel == ssoOpenStack {
				return nil
			}
			code := ssoOpenCode(string(data))
			for _, asks := range []string{"getSignInMethods", "SignInMethodsResult", "openSignInMethodsViewController"} {
				if strings.Contains(code, asks) {
					t.Errorf("%s asks for the sign-in methods (%s)", rel, asks)
				}
			}
			if strings.Contains(code, "rememberSsoSignInStack(") && !surfaces[rel] {
				t.Errorf("%s shows the stack that asks and is no sign-in screen", rel)
			}
			return nil
		})
		if err != nil {
			t.Fatal(err)
		}
	}
	if read < 100 {
		t.Fatalf("read only %d Kotlin files", read)
	}

	// the sheet's stack is the build's, from the sdk's default list
	sheet := ssoOpenFunction(t, ssoOpenKotlin(t, ssoOpenSheet), "fun AddAuthMethodSheet(")
	if !strings.Contains(sheet, "rememberSsoDefaultStack(") {
		t.Errorf("%s does not show the stack that asks nothing", ssoOpenSheet)
	}
	code := ssoOpenKotlin(t, ssoOpenStack)
	remembered := ssoOpenFunction(t, code, "fun rememberSsoDefaultStack(")
	if strings.Contains(remembered, "networkSpace") || len(ssoOpenEffects(t, remembered, "rememberSsoDefaultStack")) != 0 {
		t.Error("rememberSsoDefaultStack reaches for the server")
	}
	if !strings.Contains(code, "sdkStringListToList(Sdk.signInStack(null, listToSdkStringList(buildMethods)))") {
		t.Error("ssoDefaultStack is not the sdk's stack with no api list")
	}
}

// Opening the sign-in screen (every flavor's) or the Add a sign-in method
// sheet runs no other api call: no effect of theirs, or of what they draw,
// reaches the api, and the sign-in screen's view model starts without it. The
// api is called from a tap, and from a sign-in or add return handed to the
// screen.
func TestSignInScreensOpenWithoutAnotherApiCall(t *testing.T) {
	files := []string{
		ssoOpenStack,
		"main/java/com/bringyour/network/ui/login/SsoSignInButton.kt",
		"main/java/com/bringyour/network/ui/login/LoginStack.kt",
		"main/java/com/bringyour/network/ui/login/OnboardingCarousel.kt",
		"main/java/com/bringyour/network/ui/login/OnboardingCarouselSlide.kt",
		"main/java/com/bringyour/network/ui/login/NetworkServerSelector.kt",
		"main/java/com/bringyour/network/ui/connection_region/ConnectionRegionUi.kt",
		ssoOpenSheet,
		"main/java/com/bringyour/network/ui/settings/AddAuthMethods.kt",
	}
	for _, flavor := range ssoOpenFlavors {
		files = append(files,
			flavor+"/java/com/bringyour/network/ui/login/LoginInitial.kt",
			flavor+"/java/com/bringyour/network/ui/settings/GoogleAddAuthButton.kt",
		)
	}
	effects := 0
	for _, rel := range files {
		code := ssoOpenKotlin(t, rel)
		for _, effect := range ssoOpenEffects(t, code, rel) {
			effects++
			if marks := ssoOpenApi.FindAllString(effect.body, -1); len(marks) != 0 {
				t.Errorf("%s:%d %s reaches the api on opening (%s)", rel, effect.line, effect.name, strings.Join(marks, ", "))
			}
		}
	}
	// the screens' effects were read: the sign-in screen's spinner resets and
	// the sheet's return handlers
	if effects < 20 {
		t.Fatalf("read only %d effects", effects)
	}

	// both screens show their stack above
	for _, flavor := range ssoOpenFlavors {
		rel := flavor + "/java/com/bringyour/network/ui/login/LoginInitial.kt"
		if !strings.Contains(ssoOpenKotlin(t, rel), "val ssoStack = rememberSsoSignInStack()") {
			t.Errorf("%s does not show the stack", rel)
		}
	}
	if !strings.Contains(ssoOpenKotlin(t, ssoOpenSheet), "val ssoStack = rememberSsoDefaultStack(showSsoOptions)") {
		t.Errorf("%s does not show the stack", ssoOpenSheet)
	}

	// the sign-in screen's view model starts without the api
	for _, flavor := range ssoOpenFlavors {
		rel := flavor + "/java/com/bringyour/network/ui/login/LoginViewModel.kt"
		code := ssoOpenKotlin(t, rel)
		at := strings.Index(code, "init {")
		if at < 0 {
			continue
		}
		start := ssoOpenBlock(t, code, at, rel+" init")
		if marks := ssoOpenApi.FindAllString(start, -1); len(marks) != 0 {
			t.Errorf("%s starts with the api (%s)", rel, strings.Join(marks, ", "))
		}
	}
}
