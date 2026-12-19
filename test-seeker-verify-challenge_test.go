package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The Seeker holder verify signs a challenge issued to the signed-in network
// with purpose "seeker" (server WalletAuthChallengePurposeSeeker), which the
// server takes once, instead of text the app wrote ("Verify Seeker Token
// Holder - <time>"), which any holder's signature could replay for any
// network.
//
// These read the Kotlin, which can't run here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-seeker-verify-challenge_test.go

func seekerVerifySource(t *testing.T, path string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	content, err := os.ReadFile(filepath.Join(filepath.Dir(source), "app/app/src/main/java/com/bringyour/network", path))
	if err != nil {
		t.Fatal(err)
	}
	return string(content)
}

func TestSeekerVerifySignsTheServersSeekerChallenge(t *testing.T) {
	settings := seekerVerifySource(t, "ui/settings/SettingsScreen.kt")
	if strings.Contains(settings, `"Verify Seeker Token Holder - `) {
		t.Fatal("the Seeker verify still signs text the app wrote")
	}
	if !strings.Contains(settings, "requestSeekerVerifyChallenge(") {
		t.Fatal("the Seeker verify does not ask for the server's challenge")
	}
	challenge := seekerVerifySource(t, "ui/wallet/SeekerVerifyChallenge.kt")
	for _, want := range []string{
		`const val SEEKER_VERIFY_CHALLENGE_PURPOSE = "seeker"`,
		"args.purpose = SEEKER_VERIFY_CHALLENGE_PURPOSE",
		`args.blockchain = "solana"`,
		"api.authWalletChallenge(args)",
	} {
		if !strings.Contains(challenge, want) {
			t.Fatalf("the Seeker challenge request lacks %q", want)
		}
	}
}
