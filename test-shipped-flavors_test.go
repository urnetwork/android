package main

import (
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"slices"
	"strings"
	"testing"
)

// The app has three flavors: github (the GitHub APK and F-Droid), play (Google
// Play) and solana_dapp (the Solana dApp Store). A fourth, for the Ethos
// phone, had its own copies of the sign-in, main and purchase screens, which
// every change had to repeat, and no build made it. It is removed.
//
// These read the build files and the sources: the three flavors keep what each
// ships with, each source set belongs to one of them, and nothing is left of
// the fourth.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-shipped-flavors_test.go

const shippedFlavorsBuildFile = "app/app/build.gradle"

// What each flavor ships with, and the source folders it compiles beside main.
var shippedFlavors = map[string]struct {
	distribution string
	abis         string
	sources      string
}{
	"github":      {"android_direct", "'armeabi-v7a', 'arm64-v8a'", "'src/ungoogle/java', 'src/webPay/java', 'src/cryptoPay/java'"},
	"play":        {"play", "'x86_64', 'armeabi-v7a', 'arm64-v8a'", "'src/google/java'"},
	"solana_dapp": {"solana_dapp", "'arm64-v8a'", "'src/solana_dapp/java', 'src/stripeSheet/java', 'src/cryptoPay/java'"},
}

func shippedFlavorsRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func shippedFlavorsRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(shippedFlavorsRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The text from start to end, both of which must be there.
func shippedFlavorsBetween(t *testing.T, source string, start string, end string) string {
	t.Helper()
	from := strings.Index(source, start)
	if from < 0 {
		t.Fatalf("missing: %s", start)
	}
	to := strings.Index(source[from+len(start):], end)
	if to < 0 {
		t.Fatalf("missing after %s: %s", start, end)
	}
	return source[from : from+len(start)+to]
}

// The names of the blocks in a list of the build file, sorted.
func shippedFlavorsBlocks(list string) []string {
	names := []string{}
	for _, match := range regexp.MustCompile(`(?m)^        (\w+) \{$`).FindAllStringSubmatch(list, -1) {
		names = append(names, match[1])
	}
	slices.Sort(names)
	return names
}

func TestTheAppHasThreeFlavors(t *testing.T) {
	gradle := shippedFlavorsRead(t, shippedFlavorsBuildFile)
	flavors := shippedFlavorsBetween(t, gradle, "\n    productFlavors {\n", "\n    }\n") + "\n"
	sets := shippedFlavorsBetween(t, gradle, "\n    sourceSets {\n", "\n    }\n") + "\n"
	keys := shippedFlavorsBetween(t, gradle, "\n    signingConfigs {\n", "\n    }\n") + "\n"
	if names, want := shippedFlavorsBlocks(flavors), []string{"github", "play", "solana_dapp"}; !slices.Equal(names, want) {
		t.Fatalf("the flavors are %v, not %v", names, want)
	}
	if names, want := shippedFlavorsBlocks(keys), []string{"debug", "github", "play", "solana_dapp"}; !slices.Equal(names, want) {
		t.Errorf("the keys are %v, not %v", names, want)
	}
	for name, want := range shippedFlavors {
		flavor := shippedFlavorsBetween(t, flavors, "\n        "+name+" {\n", "\n        }\n") + "\n"
		for _, line := range []string{
			"applicationId 'com.bringyour.network'",
			`"BRINGYOUR_BUNDLE_DISTRIBUTION", '"` + want.distribution + `"'`,
			"signingConfig = signingConfigs." + name + "\n",
		} {
			if strings.Count(flavor, line) != 1 {
				t.Errorf("%s has not one %s", name, strings.TrimSpace(line))
			}
		}
		if !strings.Contains(flavor, "abiFilters = ["+want.abis+"]") {
			t.Errorf("%s does not build for %s", name, want.abis)
		}
		set := shippedFlavorsBetween(t, sets, "\n        "+name+" {\n", "\n        }\n")
		if !strings.Contains(set, "srcDirs += ["+want.sources+"]") {
			t.Errorf("%s does not compile %s", name, want.sources)
		}
	}
}

// Each source folder and each dependency list belongs to a flavor the app has,
// to all of them, or to their tests.
func TestEverySourceSetBelongsToAFlavor(t *testing.T) {
	entries, err := os.ReadDir(filepath.Join(shippedFlavorsRoot(t), "app/app/src"))
	if err != nil {
		t.Fatal(err)
	}
	known := []string{
		"main", "debug", "github", "play", "solana_dapp",
		// compiled by the flavors that name them in sourceSets
		"google", "ungoogle", "webPay", "stripeSheet", "cryptoPay",
		"test", "testPlay", "testPlayDebug", "testCryptoPay",
		"androidTest", "androidTestGithub", "acceptanceShared",
	}
	for _, entry := range entries {
		if entry.IsDir() && !slices.Contains(known, entry.Name()) {
			t.Errorf("src/%s belongs to no flavor", entry.Name())
		}
	}
	gradle := shippedFlavorsRead(t, shippedFlavorsBuildFile)
	lists := regexp.MustCompile(`(?m)^(?:/\*build:google\*/)?\s*(\w*)[iI]mplementation\b`).FindAllStringSubmatch(gradle, -1)
	if len(lists) < 50 {
		t.Fatalf("read only %d dependencies", len(lists))
	}
	for _, list := range lists {
		if !slices.Contains([]string{"", "debug", "test", "androidTest", "testPlayDebug", "play", "solana_dapp"}, list[1]) {
			t.Errorf("%sImplementation belongs to no flavor", list[1])
		}
	}
}

// What only the removed flavor had: its name, its wallet's packages with the
// repository they came from, and the address it handed them.
var shippedFlavorsGone = regexp.MustCompile(`(?i:(?:^|[^a-z])ethos)|EthO[sS]|(?i:ethereumphone|web3j|jitpack)|BUNDLER_RPC_URL`)

func TestNothingIsLeftOfTheEthosFlavor(t *testing.T) {
	root := shippedFlavorsRoot(t)
	kinds := []string{".kt", ".java", ".xml", ".gradle", ".pro", ".properties", ".go", ".sh", ".mjs", ".md"}
	built := []string{".git", ".gradle", ".idea", ".kotlin", "build", "release", "binary_cache", "node_modules"}
	read := 0
	err := filepath.WalkDir(root, func(path string, entry os.DirEntry, err error) error {
		if err != nil {
			return err
		}
		if entry.IsDir() {
			if slices.Contains(built, entry.Name()) {
				return filepath.SkipDir
			}
			return nil
		}
		rel, _ := filepath.Rel(root, path)
		// a machine's own settings, and this file, which names what it looks for
		if !slices.Contains(kinds, filepath.Ext(path)) || entry.Name() == "local.properties" || rel == "test-shipped-flavors_test.go" {
			return nil
		}
		data, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		read++
		text := string(data)
		if rel == "test-main.test.sh" {
			// the acceptance run's own check that it refuses the target
			text = strings.Replace(text, `dropped_target="ethos""_dapp"`, "", 1)
		}
		for _, line := range strings.Split(text, "\n") {
			if shippedFlavorsGone.MatchString(line) {
				t.Errorf("%s: %s", rel, strings.TrimSpace(line))
			}
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if read < 1000 {
		t.Fatalf("read only %d files", read)
	}
}
