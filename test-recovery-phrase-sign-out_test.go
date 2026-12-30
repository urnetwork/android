package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The server ends a recovery phrase as it makes the new one, and the answer is the only copy of it. A sign-out while
// Regenerate ran dropped that answer: the phrase that the person had written down was dead, and nobody had seen the new one
// (owner decision 8). The sign-in screens show it now, and Settings of the same network; another network's never does, nor do
// the sign-in screens once another network has signed in: they showed that one's person the phrase after their sign-out.
// That network counts from the sign-in itself: one whose client or device failed left its person on the sign-in screens, which
// showed them the phrase of the one before.
// SeedphraseActionsTest has the states. The app isn't built where this runs, so this reads the sources.
// Run: GOWORK=off go test -count=1 test-recovery-phrase-sign-out_test.go
func TestANewRecoveryPhraseOutlivesTheSignOut(t *testing.T) {
	_, test, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	for _, one := range []struct {
		file, what, want string
		times            int
	}{
		{"ui/settings/SeedphraseActions.kt", "the answer that comes after a sign-out", "if (asked != generation) { answeredSignedOut(networkId, answer) return@", 2},
		{"ui/settings/SeedphraseActions.kt", "the phrase that nobody saved before it", "fun reset() { _phrase.value?.let { leave(signedInNetworkId, it) } generation += 1", 1},
		{"ui/settings/SeedphraseActions.kt", "no network's but the one that signed in last", "val (last, others) = phrases.partition { it.networkId == signedInNetworkId } kept = others _left.value = last", 1},
		{"ui/settings/SeedphraseActions.kt", "a phrase that is left, sorted so", "sort(_left.value + kept + LeftSeedphrase(networkId, seedphrase))", 1},
		{"MainApplication.kt", "another network's sign-in, before anything of it can fail", "if (byJwt.isEmpty()) { loginStartupTracker.fail( attemptId, LoginStartupStage.NETWORK_SESSION_PERSISTENCE, LoginStartupFailure.NETWORK_SESSION_PERSISTENCE_FAILED, ) return false } // the server let this account in: the sign-in screens show no other's new // recovery phrase from here on, whatever of this sign-in still fails seedphraseActions.signedIn(PendingAccounts.networkIdOf(byJwt)) val persisted = runCatching { localState.byJwt = byJwt ", 1},
		{"MainApplication.kt", "no other place that takes a sign-in's token", "localState.byJwt = ", 1},
		{"MainApplication.kt", "a saved session", "// a saved session's, which didn't sign in now seedphraseActions.signedIn()", 1},
		{"ui/settings/SettingsViewModel.kt", "Settings of the same network", "fun refreshRecoveryPhraseOffer() { seedphraseActions.settingsOpened()", 1},
		{"ui/LoginNavHost.kt", "the sign-in screens alone", "leftSeedphrases.firstOrNull().takeIf { currentNetworkName.isNullOrEmpty() && !switching }", 1},
		{"ui/LoginNavHost.kt", "the new phrase over them", "if (phraseApplication != null && leftSeedphrase != null) { SeedphraseDisplayScreen( seedphrase = leftSeedphrase.seedphrase,", 1},
		{"MainApplication.kt", "whose phrase it is", "{ device?.api }, { deviceManager.jwtFlow.value?.networkId?.toString() }, )", 1},
		{"MainApplication.kt", "the person's sign-out and the server's", "seedphraseActions.reset()", 2},
	} {
		source, err := os.ReadFile(filepath.Join(filepath.Dir(test), "app/app/src/main/java/com/bringyour/network", one.file))
		if err != nil {
			t.Fatal(err)
		}
		if got := strings.Count(strings.Join(strings.Fields(string(source)), " "), one.want); got != one.times {
			t.Errorf("%s: %s: %d times, want %d: %s", one.file, one.what, got, one.times, one.want)
		}
	}
}
