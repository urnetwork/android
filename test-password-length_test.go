package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// A new password's length is the sdk's one rule, Sdk.passwordLongEnough: 12
// characters counted as Unicode code points (owner 2026-12-08). The app
// counted UTF-16 units (password.text.length >= 12), Windows and Linux UTF-8
// bytes, Apple grapheme clusters.
// Run: GOWORK=off go test -count=1 test-password-length_test.go

func TestPasswordLengthIsTheSdks(t *testing.T) {
	_, source, _, _ := runtime.Caller(0)
	for _, rel := range []string{
		"app/app/src/main/java/com/bringyour/network/ui/login/LoginCreateNetwork.kt",
		"app/app/src/main/java/com/bringyour/network/ui/settings/AddAuthMethodSheet.kt",
	} {
		data, err := os.ReadFile(filepath.Join(filepath.Dir(source), rel))
		if err != nil {
			t.Fatal(err)
		}
		code := string(data)
		if !strings.Contains(code, "Sdk.passwordLongEnough(password.text)") {
			t.Errorf("%s does not check the password with Sdk.passwordLongEnough", rel)
		}
		if strings.Contains(code, "password.text.length >= 12") {
			t.Errorf("%s still counts the password's UTF-16 units", rel)
		}
	}
}
