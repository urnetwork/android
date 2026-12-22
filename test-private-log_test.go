package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The app's log holds no wallet address, key or signature, no link, and
// nothing that names an account:
//   - the sign-in activity takes ur:// links, and names only their kind;
//   - the wallet screens log an error's text through walletLogText, which
//     leaves long runs of letters and digits out;
//   - sign-up, sign-in and purchases log a step and its result, never the
//     sign-in name, a token or the network id the store gets;
//   - a provider's refusal is logged by its code or its presence.
//
// These read the sources. WalletLogTextTest runs the function itself.
// Run: GOWORK=off go test -count=1 test-private-log_test.go

const walletLogMain = "app/app/src/main/java/com/bringyour/network"

func walletLogRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func walletLogRead(t *testing.T, path string) string {
	t.Helper()
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The text from open's parenthesis to the one that closes it. Parentheses in
// string literals pair up in the calls read here.
func walletLogCall(source string, open int) string {
	depth := 0
	for i := open; i < len(source); i++ {
		switch source[i] {
		case '(':
			depth++
		case ')':
			depth--
			if depth == 0 {
				return source[open : i+1]
			}
		}
	}
	return source[open:]
}

var walletLogStart = regexp.MustCompile(`\bLog\.[a-z]+\(`)

func walletLogCalls(source string) []string {
	calls := []string{}
	for _, at := range walletLogStart.FindAllStringIndex(source, -1) {
		calls = append(calls, walletLogCall(source, at[1]-1))
	}
	return calls
}

// A call without what it passes through walletLogText.
func walletLogUnguarded(call string) string {
	const guard = "walletLogText("
	for {
		at := strings.Index(call, guard)
		if at < 0 {
			return call
		}
		open := at + len(guard) - 1
		call = call[:at] + call[open+len(walletLogCall(call, open)):]
	}
}

var privateLogFlavors = []string{"google", "ungoogle", "ethos_dapp", "solana_dapp"}

// the values in a string: ${…} and $name
var privateLogValue = regexp.MustCompile(`\$\{[^}]*\}|\$[A-Za-z_]+`)

func TestLoginActivityLogsNoLinkText(t *testing.T) {
	// a link, a part of one, or an answer that holds a sign-in
	linkText := regexp.MustCompile(`\b(u|uri|bridgeUri|intent|address|signature|message|errorMessage|action|proof)\b|\$result\b`)
	for _, flavor := range privateLogFlavors {
		activity := walletLogRead(t, filepath.Join(walletLogRoot(t), "app/app/src", flavor, "java/com/bringyour/network/LoginActivity.kt"))
		calls := walletLogCalls(activity)
		if len(calls) == 0 {
			t.Fatalf("%s: no log call found", flavor)
		}
		for _, call := range calls {
			for _, value := range privateLogValue.FindAllString(call, -1) {
				// an error's own message is not a link's
				value = strings.ReplaceAll(value, "?.message", "")
				if linkText.MatchString(value) {
					t.Errorf("%s: the log gets a link's text: %s", flavor, call)
				}
			}
		}
	}
}

func TestWalletScreensLogErrorsWithoutAddresses(t *testing.T) {
	root := walletLogRoot(t)
	paths, err := filepath.Glob(filepath.Join(root, walletLogMain, "ui/wallet/*.kt"))
	if err != nil || len(paths) == 0 {
		t.Fatalf("no wallet sources: %v", err)
	}
	paths = append(paths,
		filepath.Join(root, walletLogMain, "ui/login/BittensorLogin.kt"),
		filepath.Join(root, walletLogMain, "ui/settings/BittensorAddSignIn.kt"),
	)
	freeText := regexp.MustCompile(`\.message\b|, it\)|\$\{?(it|e|err|error|address|coldkey\w*|hotkey\w*|signature|message|wallet|proof|claim|snapshot)\b`)
	found := 0
	for _, path := range paths {
		for _, call := range walletLogCalls(walletLogRead(t, path)) {
			found++
			if freeText.MatchString(walletLogUnguarded(call)) {
				t.Errorf("%s: a text goes to the log without walletLogText: %s", filepath.Base(path), call)
			}
		}
	}
	if found < 10 {
		t.Errorf("only %d log calls found", found)
	}
}

func TestWalletLogTextPatternCoversEveryKeyForm(t *testing.T) {
	source := walletLogRead(t, filepath.Join(walletLogRoot(t), walletLogMain, "ui/wallet/WalletLogText.kt"))
	match := regexp.MustCompile(`Regex\("([^"]+)"\)`).FindStringSubmatch(source)
	if match == nil {
		t.Fatal("no pattern found")
	}
	pattern := regexp.MustCompile(match[1])
	for name, key := range map[string]string{
		"a Bittensor address": "5GrwvaEF5zXb26Fz9rcQpDWS57CtERHpNehXCPcNoHGKutQY",
		"a Solana address":    strings.Repeat("1", 32),
		"a public key":        strings.Repeat("0f", 32),
		"an EVM address":      "0x" + strings.Repeat("ab", 20),
		"a signature":         "0x" + strings.Repeat("0f", 64),
	} {
		text := "invalid_challenge: another coldkey than " + key + "."
		if got := pattern.ReplaceAllString(text, "…"); got != "invalid_challenge: another coldkey than …." {
			t.Errorf("%s stays in the text: %q", name, got)
		}
	}
	for _, text := range []string{
		"challenge_expired: the network consent challenge expired",
		"wallet_error: 7d444840-9dc0-11d1-b245-5ffdce74fad2",
	} {
		if got := pattern.ReplaceAllString(text, "…"); got != text {
			t.Errorf("a plain text is changed: %q", got)
		}
	}
}

// The sign-in names, the tokens, and the network id Play gets as the
// purchase's account id: no log call in the app prints one.
func TestNoLogNamesAnAccount(t *testing.T) {
	account := regexp.MustCompile(`(?i)\b(networkId|userAuth|\w*email|phone\w*|obfuscatedAccountId|accountId|purchaseToken|originalJson|byJwt|idToken|authJwt|jwt|password|seedphrase|authCode)\b`)
	root := filepath.Join(walletLogRoot(t), "app/app/src")
	found := 0
	err := filepath.WalkDir(root, func(path string, entry os.DirEntry, err error) error {
		if err != nil {
			return err
		}
		rel, _ := filepath.Rel(root, path)
		if entry.IsDir() && strings.Contains(strings.ToLower(rel), "test") {
			return filepath.SkipDir
		}
		if entry.IsDir() || !strings.HasSuffix(path, ".kt") {
			return nil
		}
		for _, call := range walletLogCalls(walletLogRead(t, path)) {
			found++
			for _, value := range privateLogValue.FindAllString(call, -1) {
				// whether there is one says nothing of it
				if account.MatchString(value) && !strings.Contains(value, "= null}") {
					t.Errorf("%s: the log names an account: %s", rel, call)
				}
			}
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if found < 300 {
		t.Errorf("only %d log calls found", found)
	}
}

// A provider's own words can name an account.
func TestProviderRefusalIsLoggedWithoutItsText(t *testing.T) {
	root := walletLogRoot(t)
	for _, flavor := range privateLogFlavors {
		activity := walletLogRead(t, filepath.Join(root, "app/app/src", flavor, "java/com/bringyour/network/LoginActivity.kt"))
		refusals := 0
		for _, call := range walletLogCalls(activity) {
			if !strings.Contains(call, "OAuthLogin: ") {
				continue
			}
			refusals++
			for _, value := range privateLogValue.FindAllString(call, -1) {
				if !strings.HasSuffix(value, " != null}") {
					t.Errorf("%s: the log gets the provider's text: %s", flavor, call)
				}
			}
		}
		if refusals == 0 {
			t.Errorf("%s: no provider refusal is logged", flavor)
		}
	}
	utils := walletLogRead(t, filepath.Join(root, walletLogMain, "ui/login/LoginUtils.kt"))
	start := strings.Index(utils, "fun finishBrowserSignIn(")
	if start < 0 {
		t.Fatal("finishBrowserSignIn not found")
	}
	finish := utils[start:]
	finish = finish[:strings.Index(finish, "\n}\n")]
	if !strings.Contains(finish, `sign-in failed: $code")`) {
		t.Error("the browser sign-in's refusal is not logged by its code")
	}
	for _, line := range strings.Split(finish, "\n") {
		if strings.HasPrefix(strings.TrimSpace(line), "log(") && strings.Contains(line, "$message") {
			t.Errorf("the log gets the provider's text: %s", strings.TrimSpace(line))
		}
	}
}
