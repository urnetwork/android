package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The account points on Android (owner, 2026-12-08, through the coordinator:
// account points join the earnings work in the sdk, and Android moves onto
// the sdk's AccountPointsViewController itself): the controller reads the
// points (Refresh: the load, a reload and the retry), sums them by event and
// keeps a load state in which a failed reload keeps the points shown, with its
// tests in the sdk; the view model opens it on the device's api, draws its
// snapshots and makes no points request of its own. Android read and bucketed
// the points itself, then took the sums and the load rule from the sdk while
// still reading them itself.
//
// The app is Kotlin that can't run here, so these read it, with its comments
// blanked so prose can't satisfy a check.
// Run: GOWORK=off go test -count=1 test-account-points_test.go

const accountPointsSharedRoot = "app/app/src/main/java/com/bringyour/network/ui/shared"

func accountPointsRead(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), accountPointsSharedRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return accountPointsCode(string(data))
}

// The Kotlin with its comments blanked: line comments, block comments and doc
// comments, outside string literals. Line breaks are kept.
func accountPointsCode(source string) string {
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

// The text from `from` to the first `to` after it.
func accountPointsBetween(t *testing.T, where, code, from, to string) string {
	t.Helper()
	start := strings.Index(code, from)
	if start < 0 {
		t.Fatalf("%s no longer has %q", where, from)
	}
	end := strings.Index(code[start:], to)
	if end < 0 {
		t.Fatalf("%s: no %q after %q", where, to, from)
	}
	return code[start : start+end+len(to)]
}

func TestAccountPointsAreTheControllers(t *testing.T) {
	model := accountPointsRead(t, "viewmodels/AccountPointsViewModel.kt")
	for _, want := range []string{
		"val opened = api.openAccountPointsViewController()",
		"read = { readAccountPoints(opened.snapshot) },",
		"publish = { draw(it) },",
		"controllerSub = opened.addSnapshotListener { request() }",
		"controllerFor(api).refresh()",
		"net = snapshot.net,",
		"linkedAccount = snapshot.linkedAccount,",
		"loadState = snapshot.loadState,",
		"_totalAccountPoints.value = reading.net",
		"_referralPoints.value = reading.linkedAccount",
		"_pointsLoad.value = accountPointsSectionLoad(reading.loadState)",
		"c.getPaymentPoints(Sdk.parseId(id))",
	} {
		if !strings.Contains(model, want) {
			t.Errorf("the points are not the controller's: %s", want)
		}
	}
	for _, gone := range []string{"getAccountPoints", "Sdk.accountPointsSumsOf(", "Sdk.accountPointsLoadAfterRead(", "+= pointValue", "accountPointsLoadAfterFetch"} {
		if strings.Contains(model, gone) {
			t.Errorf("the view model reads or sums the points itself: %s", gone)
		}
	}
	load := accountPointsRead(t, "models/SectionLoad.kt")
	if !strings.Contains(load, "fun accountPointsSectionLoad(load: String): SectionLoad = when (load) {") {
		t.Error("the points section does not draw the sdk's load")
	}
}
