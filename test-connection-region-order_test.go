package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The connection region picker's order is the sdk's (ConnectionRegionOrder:
// Other / Undisclosed first, then the regions by their names in the app's
// language, collated for it; sdk connection_region_order_test.go). Each app
// sorted its rows itself, this one by a plain compare (owner 2026-12-08: "Fix
// now, through the SDK"). This reads the Kotlin, which can't run here.
// Run: GOWORK=off go test -count=1 test-connection-region-order_test.go

func regionOrderRead(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network/ui/connection_region", rel))
	if err != nil {
		t.Fatal(err)
	}
	var lines []string
	for _, line := range strings.Split(string(data), "\n") {
		trimmed := strings.TrimSpace(line)
		if strings.HasPrefix(trimmed, "//") || strings.HasPrefix(trimmed, "*") || strings.HasPrefix(trimmed, "/*") {
			continue
		}
		lines = append(lines, line)
	}
	return strings.Join(strings.Fields(strings.Join(lines, "\n")), " ")
}

func TestConnectionRegionRowsAreInTheSdksOrder(t *testing.T) {
	model := regionOrderRead(t, "ConnectionRegion.kt")
	start := strings.Index(model, "fun options(): List<ConnectionRegionOption> {")
	if start < 0 {
		t.Fatal("ConnectionRegion.kt no longer has options()")
	}
	end := strings.Index(model[start:], "fun resolvers(")
	options := model[start : start+end]
	if !strings.Contains(options, "catalog.order(codes, codes.map { displayName(it) })") {
		t.Error("the picker rows no longer take the sdk's order")
	}
	if strings.Contains(options, "sorted") {
		t.Error("the picker rows still sort themselves: the order is the sdk's")
	}
	ui := regionOrderRead(t, "ConnectionRegionUi.kt")
	if !strings.Contains(ui, "Sdk.connectionRegionOrder(sdkCodes, sdkNames, Locale.getDefault().toLanguageTag())") {
		t.Error("the catalog no longer asks the sdk for the order")
	}
}
