package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The usage bar's used data is the sdk's rule (Sdk.usedBalanceByteCount,
// never below 0; owner 2026-12-08: "Fix now, through the SDK"), the rule
// Windows, Linux and Apple now take too; this view model kept its own copy.
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-used-bytes_test.go
func TestUsedBytesAreTheSdksRule(t *testing.T) {
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source),
		"app/app/src/main/java/com/bringyour/network/ui/shared/viewmodels/SubscriptionBalanceViewModel.kt"))
	if err != nil {
		t.Fatal(err)
	}
	code := string(data)
	if !strings.Contains(code, "usedBalanceByteCount = Sdk.usedBalanceByteCount(result)") {
		t.Error("SubscriptionBalanceViewModel.kt: the used data is not the sdk's Sdk.usedBalanceByteCount")
	}
	if strings.Contains(code, "result.startBalanceByteCount - result.balanceByteCount") {
		t.Error("SubscriptionBalanceViewModel.kt: still subtracts the used data on its own")
	}
}
