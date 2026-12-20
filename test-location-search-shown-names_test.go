package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"testing"
)

// The location searches find a country by the name the lists show (support
// inbox 10804, 10755). The lists name a country in the app's language
// (locationDisplayName, platformCountryName), while a search went to the
// server's English index alone: 香港 showed in the list and a search for it
// found nothing. The sdk matches the names when the app tells it its lookup
// (Sdk.setCountryNamer), which the app does at startup, with the lookup the
// lists use.
//
// No Gradle runs here: this reads the sources.
// Run: GOWORK=off go test -count=1 test-location-search-shown-names_test.go

func locationSearchShownNamesRead(t *testing.T, rel string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

const locationSearchShownNamesSource = "app/app/src/main/java/com/bringyour/network"

// The app tells the sdk the lookup its lists name a country with, at startup.
func TestLocationSearchMatchesTheNamesTheListsShow(t *testing.T) {
	application := locationSearchShownNamesRead(t, filepath.Join(locationSearchShownNamesSource, "MainApplication.kt"))
	startup := regexp.MustCompile(`(?s)private fun prepareSdkStartup\(\) \{.*?\n    \}\n`).FindString(application)
	if startup == "" {
		t.Fatal("MainApplication.kt has no prepareSdkStartup")
	}
	if !regexp.MustCompile(`\bSdk\.setCountryNamer\s*\{\s*countryCode\s*->\s*platformCountryName\(countryCode\)\s*\}`).MatchString(startup) {
		t.Fatal("startup does not tell the sdk the lists' country names (Sdk.setCountryNamer with platformCountryName): a search finds a country by its English name only")
	}
	if !regexp.MustCompile(`(?m)^import com\.bringyour\.network\.ui\.connection_region\.platformCountryName$`).MatchString(application) {
		t.Error("MainApplication.kt does not import the lists' lookup, platformCountryName")
	}

	// the lists name a country with the same lookup
	displayName := locationSearchShownNamesRead(t, filepath.Join(locationSearchShownNamesSource, "ui", "connect", "LocationDisplayName.kt"))
	if !regexp.MustCompile(`countryName = ::platformCountryName`).MatchString(displayName) {
		t.Error("locationDisplayName no longer names a country with platformCountryName: the sdk's lookup and the lists' must be one")
	}
}
