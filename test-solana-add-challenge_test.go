package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// Add a sign-in method with a Solana wallet asks /auth/wallet-challenge for
// an add challenge (the sdk's BittensorWalletPurposeAdd) on the signed-in
// network's api. The server issues an add challenge only to the network whose
// credential asks for it, and /auth/add-auth takes no other challenge. The
// add path reused the sign-in helper, which asked with no purpose, so its
// challenge was a sign-in challenge. Sign-in and create-network still ask
// with no purpose.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-solana-add-challenge_test.go

const solAddSourceRoot = "app/app/src"

const solAddCall = "requestAndSignSolanaChallenge("

const solAddPurpose = "Sdk.BittensorWalletPurposeAdd"

var solAddFlavors = []string{"google", "ungoogle", "ethos_dapp", "solana_dapp"}

func solAddRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Join(filepath.Dir(source), solAddSourceRoot)
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func solAddCode(source string) string {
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

func solAddKotlin(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(solAddRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return solAddCode(string(data))
}

// The arguments between the "(" at open and the ")" that closes it, split at
// their top-level commas, each trimmed; a trailing comma adds none.
func solAddArgs(t *testing.T, code string, open int, what string) []string {
	t.Helper()
	depth := 0
	start := open + 1
	var args []string
	for i := open; i < len(code); i++ {
		switch code[i] {
		case '(', '[', '{':
			depth++
		case ')', ']', '}':
			depth--
			if depth == 0 {
				if last := strings.TrimSpace(code[start:i]); last != "" {
					args = append(args, last)
				}
				return args
			}
		case ',':
			if depth == 1 {
				args = append(args, strings.TrimSpace(code[start:i]))
				start = i + 1
			}
		}
	}
	t.Fatalf("%s: the call does not close", what)
	return nil
}

type solAddCallSite struct {
	rel  string
	line int
	at   int
	args []string
}

// Every call of the helper in the app's source sets (the tests' are left out),
// its declaration and imports excluded.
func solAddCallSites(t *testing.T) []solAddCallSite {
	t.Helper()
	root := solAddRoot(t)
	entries, err := os.ReadDir(root)
	if err != nil {
		t.Fatal(err)
	}
	var sites []solAddCallSite
	for _, entry := range entries {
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
			rel, err := filepath.Rel(root, path)
			if err != nil {
				return err
			}
			code := solAddKotlin(t, rel)
			for from := 0; ; {
				at := strings.Index(code[from:], solAddCall)
				if at < 0 {
					break
				}
				at += from
				from = at + len(solAddCall)
				if strings.HasSuffix(code[:at], "fun ") {
					continue
				}
				open := at + len(solAddCall) - 1
				sites = append(sites, solAddCallSite{
					rel:  rel,
					line: strings.Count(code[:at], "\n") + 1,
					at:   at,
					args: solAddArgs(t, code, open, rel),
				})
			}
			return nil
		})
		if err != nil {
			t.Fatal(err)
		}
	}
	return sites
}

func solAddIsSignIn(rel string) bool {
	return strings.HasSuffix(filepath.ToSlash(rel), "/ui/login/LoginInitial.kt")
}

// The helper asks with the purpose it is given, and none by default.
func TestSolanaChallengeHelperSendsItsPurpose(t *testing.T) {
	const rel = "main/java/com/bringyour/network/ui/login/SolanaWalletAuth.kt"
	code := solAddKotlin(t, rel)
	decl := strings.Index(code, "suspend fun "+solAddCall)
	if decl < 0 {
		t.Fatalf("%s declares no %s", rel, solAddCall)
	}
	params := solAddArgs(t, code, decl+len("suspend fun "+solAddCall)-1, rel)
	if len(params) != 3 || params[2] != `purpose: String = ""` {
		t.Fatalf("%s takes %q, not a purpose that defaults to none", rel, params)
	}
	body := code[decl:]
	set := strings.Index(body, "challengeArgs.purpose = purpose")
	ask := strings.Index(body, "api.authWalletChallenge(challengeArgs)")
	if set < 0 || ask < 0 || ask < set {
		t.Errorf("%s does not ask with the purpose it is given", rel)
	}
}

// Adding a Solana wallet asks for the add challenge on the signed-in api, and
// every sign-in screen still asks for a sign-in challenge.
func TestSolanaAddAsksForTheAddChallenge(t *testing.T) {
	sites := solAddCallSites(t)
	adds := 0
	signIns := map[string]int{}
	for _, site := range sites {
		if solAddIsSignIn(site.rel) {
			signIns[filepath.ToSlash(site.rel)]++
			if len(site.args) != 2 {
				t.Errorf("%s:%d: a sign-in asks with %q, not the sign-in challenge", site.rel, site.line, site.args)
			}
			continue
		}
		adds++
		if len(site.args) != 3 || site.args[2] != solAddPurpose {
			t.Errorf("%s:%d: an add asks with %q, not %s", site.rel, site.line, site.args, solAddPurpose)
		}
	}
	if adds == 0 {
		t.Fatal("no add path asks for a Solana challenge")
	}
	for _, flavor := range solAddFlavors {
		rel := flavor + "/java/com/bringyour/network/ui/login/LoginInitial.kt"
		if signIns[rel] == 0 {
			t.Errorf("%s asks for no Solana challenge", rel)
		}
	}

	// the add sheet's api is the signed-in network's (the space's api, the
	// device's, carrying the network's jwt)
	const sheet = "main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt"
	code := solAddKotlin(t, sheet)
	solana := strings.Index(code, "AddAuthWalletChain.SOLANA ->")
	if solana < 0 {
		t.Fatalf("%s has no Solana add", sheet)
	}
	call := strings.Index(code[solana:], solAddCall)
	if call < 0 {
		t.Fatalf("%s: the Solana add asks for no challenge", sheet)
	}
	if !strings.Contains(code[solana:solana+call], "val api = (context.applicationContext as? MainApplication)?.api") {
		t.Errorf("%s: the Solana add does not ask on the signed-in api", sheet)
	}
}

// The Bittensor add opens its sdk session with the add purpose, as the Solana add does.
func TestBittensorAddOpensTheAddPurpose(t *testing.T) {
	const rel = "main/java/com/bringyour/network/ui/settings/BittensorAddSignIn.kt"
	code := solAddKotlin(t, rel)
	if !strings.Contains(code, "flow.open(BittensorWallets.PURPOSE_ADD)") {
		t.Errorf("%s does not open the add purpose", rel)
	}
	data, err := os.ReadFile(filepath.Join(solAddRoot(t), "main/java/com/bringyour/network/ui/wallet/BittensorWalletProof.kt"))
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(data), `const val PURPOSE_ADD = "add"`) {
		t.Error(`BittensorWallets.PURPOSE_ADD is not the sdk's "add"`)
	}
}
