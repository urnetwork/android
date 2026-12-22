package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The post quantum identity screens draw the sdk's hash forms (owner,
// 2026-12-08: "Fix now, through the SDK"): PostQuantumIdentityViewController
// answers the device's own row (GetOwnIdentity) and the providers' rows
// (GetProviderIdentityRows), each with the canonical hash, DisplayHash and
// GroupedHash. The app grouped the hash itself (formatIdentityKeyHashForDisplay
// and ForShare), a copy of the rule every platform kept.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-pq-identity-display_test.go

const pqIdentityDisplaySourceRoot = "app/app/src/main/java/com/bringyour/network/ui"

func pqIdentityDisplayKotlin(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), pqIdentityDisplaySourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return pqIdentityDisplayCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func pqIdentityDisplayCode(source string) string {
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

func TestPqIdentityDisplayRowsAreTheSdks(t *testing.T) {
	model := pqIdentityDisplayKotlin(t, "shared/viewmodels/PostQuantumIdentityViewModel.kt")
	at := strings.Index(model, "private fun readIdentities(")
	if at < 0 {
		t.Fatal("PostQuantumIdentityViewModel no longer has readIdentities(); update this test")
	}
	update := model[at:]
	if end := strings.Index(update, "override fun onCleared()"); 0 <= end {
		update = update[:end]
	}
	for _, read := range []string{"vc.ownIdentity", "vc.providerIdentityRows", ".displayHash", ".groupedHash"} {
		if !strings.Contains(update, read) {
			t.Errorf("readIdentities() does not read the sdk's rows (%s)", read)
		}
	}
	// the getters the own row was put together from, and the providers'
	// list that has no display forms
	for _, own := range []string{"vc.publicIdentityKeyHash", "vc.publicIdentityKey\n", "vc.providerIdentities\n"} {
		if strings.Contains(update, own) {
			t.Errorf("readIdentities() still builds a row from %s", strings.TrimSpace(own))
		}
	}
}

func TestPqIdentityDisplayHasNoGroupingOfTheApps(t *testing.T) {
	model := pqIdentityDisplayKotlin(t, "shared/viewmodels/PostQuantumIdentityViewModel.kt")
	for _, own := range []string{"fun formatIdentityKeyHashForDisplay", "fun formatIdentityKeyHashForShare", ".chunked("} {
		if strings.Contains(model, own) {
			t.Errorf("PostQuantumIdentityViewModel keeps its own grouping of the hash (%s)", own)
		}
	}
	screens := []struct {
		name string
		form string
	}{
		{name: "account/ProviderIdentitiesScreen.kt", form: "row.displayHash"},
		{name: "account/PostQuantumIdentityPanel.kt", form: "ownIdentity.displayHash"},
		{name: "account/PostQuantumIdentityShareDialog.kt", form: "row.groupedHash"},
	}
	for _, screen := range screens {
		code := pqIdentityDisplayKotlin(t, screen.name)
		if !strings.Contains(code, screen.form) {
			t.Errorf("%s does not draw the sdk's form (%s)", screen.name, screen.form)
		}
		if strings.Contains(code, "formatIdentityKeyHash") {
			t.Errorf("%s still groups the hash with the app's own rule", screen.name)
		}
	}
}
