package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The app's log holds no wallet address, key or signature, and no link:
//   - the sign-in activity takes ur:// links, and names only their kind;
//   - the wallet screens log an error's text through walletLogText, which
//     leaves long runs of letters and digits out.
//
// These read the sources. WalletLogTextTest runs the function itself.
// Run: GOWORK=off go test -count=1 test-wallet-log-text_test.go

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

func TestLoginActivityLogsNoLinkText(t *testing.T) {
	// a link, a part of one, or an answer that holds a sign-in
	linkText := regexp.MustCompile(`\b(u|uri|bridgeUri|intent|address|signature|message|errorMessage|action|proof)\b|\$result\b`)
	quoted := regexp.MustCompile(`\$\{[^}]*\}|\$[A-Za-z_]+`)
	for _, flavor := range []string{"google", "ungoogle", "ethos_dapp", "solana_dapp"} {
		activity := walletLogRead(t, filepath.Join(walletLogRoot(t), "app/app/src", flavor, "java/com/bringyour/network/LoginActivity.kt"))
		calls := walletLogCalls(activity)
		if len(calls) == 0 {
			t.Fatalf("%s: no log call found", flavor)
		}
		for _, call := range calls {
			for _, value := range quoted.FindAllString(call, -1) {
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
