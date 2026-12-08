package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// Resend stays off for the sdk's hold after a code was sent again, the same on
// every app (owner 2026-12-08): Sdk.defaultVerifyResendSettings, 15 s. The
// app held it 30 s, the others 15 s.
// Run: GOWORK=off go test -count=1 test-resend-cooldown_test.go

func TestResendHoldIsTheSdks(t *testing.T) {
	_, source, _, _ := runtime.Caller(0)
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network/ui/login/LoginVerify.kt"))
	if err != nil {
		t.Fatal(err)
	}
	code := string(data)
	if !strings.Contains(code, "delay(Sdk.defaultVerifyResendSettings().resendHoldMillis)") {
		t.Error("LoginVerify.kt does not hold Resend for the sdk's time")
	}
	if strings.Contains(code, "delay(30000L)") {
		t.Error("LoginVerify.kt still holds Resend 30 s")
	}
}
