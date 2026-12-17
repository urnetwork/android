package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The sign-in screen and Add a sign-in method open without an api call
// (owner, 2026-12-07: Microsoft and X are assumed on the api from the next
// release, and the app can't call the api when it opens). The single sign-on
// stack asked the api for the providers it completes (Api.GetSignInMethods,
// GET /auth/sign-in-methods) each time either screen appeared. The stack is
// now the sdk's SignInStack of its default list and the build's providers,
// which needs no request.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-sso-stack-no-request_test.go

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

// The stack is the sdk's default list and the build's providers: no request,
// no effect, no api.
func TestSsoStackMakesNoRequest(t *testing.T) {
	const rel = "main/java/com/bringyour/network/ui/login/SsoSignInStack.kt"
	code := ssoOpenKotlin(t, rel)
	for _, gone := range []string{
		"getSignInMethods",
		"requestSignInMethods",
		"import com.bringyour.sdk.Api",
		"LaunchedEffect",
		"suspendCancellableCoroutine",
		"networkSpace",
		"MainApplication",
		".api",
	} {
		if strings.Contains(code, gone) {
			t.Errorf("%s still has %q", rel, gone)
		}
	}
	stack := ssoOpenFunction(t, code, "fun ssoSignInStack(")
	if !strings.Contains(stack, "fun ssoSignInStack(buildMethods: List<String>)") {
		t.Errorf("ssoSignInStack takes an api list: %s", stack)
	}
	if !strings.Contains(stack, "Sdk.signInStack(null, listToSdkStringList(buildMethods))") {
		t.Errorf("ssoSignInStack is not the sdk's default list and the build's: %s", stack)
	}
	remembered := ssoOpenFunction(t, code, "fun rememberSsoSignInStack(")
	if !strings.Contains(remembered, "remember(ssoOffered) {") ||
		!strings.Contains(remembered, "ssoSignInStack(ssoBuildSignInMethods(ssoOffered))") {
		t.Errorf("rememberSsoSignInStack is not the remembered stack of the build's providers: %s", remembered)
	}
	if effects := ssoOpenEffects(t, remembered, "rememberSsoSignInStack"); len(effects) != 0 {
		t.Errorf("rememberSsoSignInStack runs %d effects", len(effects))
	}
}

// No source set of the app asks for the sign-in methods.
func TestNoScreenAsksForTheSignInMethods(t *testing.T) {
	root := filepath.Join(ssoOpenRoot(t), ssoOpenSourceRoot)
	entries, err := os.ReadDir(root)
	if err != nil {
		t.Fatal(err)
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
			code := ssoOpenCode(string(data))
			for _, gone := range []string{"getSignInMethods", "SignInMethodsResult"} {
				if strings.Contains(code, gone) {
					rel, _ := filepath.Rel(root, path)
					t.Errorf("%s calls %s", rel, gone)
				}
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
}

// Opening the sign-in screen (every flavor's) or the Add a sign-in method
// sheet runs no api call: no effect of theirs, or of what they draw, reaches
// the api, and the sign-in screen's view model starts without it. The api is
// called from a tap, and from a sign-in or add return handed to the screen.
func TestSignInScreensOpenWithoutAnApiCall(t *testing.T) {
	files := []string{
		"main/java/com/bringyour/network/ui/login/SsoSignInStack.kt",
		"main/java/com/bringyour/network/ui/login/SsoSignInButton.kt",
		"main/java/com/bringyour/network/ui/login/LoginStack.kt",
		"main/java/com/bringyour/network/ui/login/OnboardingCarousel.kt",
		"main/java/com/bringyour/network/ui/login/OnboardingCarouselSlide.kt",
		"main/java/com/bringyour/network/ui/login/NetworkServerSelector.kt",
		"main/java/com/bringyour/network/ui/connection_region/ConnectionRegionUi.kt",
		"main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt",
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

	// both screens show the stack above
	for _, flavor := range ssoOpenFlavors {
		rel := flavor + "/java/com/bringyour/network/ui/login/LoginInitial.kt"
		if !strings.Contains(ssoOpenKotlin(t, rel), "val ssoStack = rememberSsoSignInStack()") {
			t.Errorf("%s does not show the stack", rel)
		}
	}
	const sheet = "main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt"
	if !strings.Contains(ssoOpenKotlin(t, sheet), "val ssoStack = rememberSsoSignInStack(showSsoOptions)") {
		t.Errorf("%s does not show the stack", sheet)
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
