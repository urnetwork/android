package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// The identity key panel names its key plainly (owner, 2026-12-09: "Rename to
// "Identity key" now"). The panel and its share dialog show a fingerprint of
// this device's identity key, a classical Ed25519 key, but they were titled
// "Post Quantum Provider Identity", in every language, and the shared
// identicon went out as post_quantum_identity.png. These read the generated
// catalogs and the Kotlin, which can't run here, with its comments blanked:
//   - post_quantum_identity reads "Identity key", and no catalog's says
//     post-quantum;
//   - the share dialog sends the identicon as identity_key.png, and no Kotlin
//     literal names a post_quantum_identity file.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-identity-key-title_test.go

const identityKeyTitleResRoot = "app/app/src/main/res"

// "quantum" in the catalogs' languages, as their post-quantum strings spell it
var identityKeyTitleQuantum = regexp.MustCompile(`(?i)quant|kvant|kwant|kuant|cuánt|quânt|κβαντ|квант|كموم|کوانتوم|קוונט|क्वांटम|量子|양자|ควอนตัม|lượng tử`)

var identityKeyTitleString = regexp.MustCompile(`<string name="post_quantum_identity">([^<]*)</string>`)

func identityKeyTitleRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

// The Kotlin with its comments blanked and its string literals kept.
func identityKeyTitleCode(source string) string {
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
				code.WriteByte(c)
				code.WriteByte(source[i+1])
				i++
			} else {
				if c == '"' || c == '\n' {
					inString = false
				}
				code.WriteByte(c)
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

func TestIdentityKeyTitleInEveryCatalog(t *testing.T) {
	catalogs, err := filepath.Glob(filepath.Join(identityKeyTitleRoot(t), identityKeyTitleResRoot, "values*", "strings.xml"))
	if err != nil {
		t.Fatal(err)
	}
	if len(catalogs) < 2 {
		t.Fatalf("found %d string catalogs", len(catalogs))
	}
	for _, catalog := range catalogs {
		data, err := os.ReadFile(catalog)
		if err != nil {
			t.Fatal(err)
		}
		dir := filepath.Base(filepath.Dir(catalog))
		match := identityKeyTitleString.FindSubmatch(data)
		if match == nil {
			t.Errorf("%s has no post_quantum_identity", dir)
			continue
		}
		title := string(match[1])
		if identityKeyTitleQuantum.MatchString(title) {
			t.Errorf("%s: the identity key title says post-quantum: %s", dir, title)
		}
		if dir == "values" && title != "Identity key" {
			t.Errorf("values: the identity key title is %q", title)
		}
	}
}

func TestIdentityKeyTitleShareFile(t *testing.T) {
	root := filepath.Join(identityKeyTitleRoot(t), "app/app/src/main/java")
	dialog, err := os.ReadFile(filepath.Join(root, "com/bringyour/network/ui/account/PostQuantumIdentityShareDialog.kt"))
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(identityKeyTitleCode(string(dialog)), `File(shareDir, "identity_key.png")`) {
		t.Error(`the share dialog does not send the identicon as identity_key.png`)
	}
	err = filepath.WalkDir(root, func(path string, entry fs.DirEntry, err error) error {
		if err != nil || entry.IsDir() || !strings.HasSuffix(path, ".kt") {
			return err
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		if strings.Contains(identityKeyTitleCode(string(data)), `"post_quantum_identity.png"`) {
			rel, _ := filepath.Rel(root, path)
			t.Errorf("%s names a post_quantum_identity file", rel)
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
}
