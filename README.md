# android

## Getting Started with Development

- Install Android Studio
- Ensure you have a Java Runtime installed (`brew install java` on Mac).
- Install and configure Warp on your computer (https://github.com/bringyour/warp).
- Make sure `BRINGYOUR_HOME` is set in your .zshrc file.
- You will need to pull down Vault and have Vault access (https://github.com/bringyour/vault).
- Install gomobile (https://pkg.go.dev/golang.org/x/mobile/cmd/gomobile).
- Install NDK + CMake on Android Studio (https://developer.android.com/studio/projects/install-ndk). You can specify version 25.2.9519653 by clicking "Show Package Details" Settings -> Languages & Frameworks -> Android SDK -> SDK Tools.
- Pull down https://github.com/bringyour/bringyour. Inside of this repo, navigate to /bringyour/client and run `make`.

## Updating Gradle

`app/gradle/wrapper/gradle-wrapper.properties` pins the Gradle distribution: the
wrapper checks each download against `distributionSha256Sum` and refuses a zip
that does not match. A version bump changes `distributionUrl` and
`distributionSha256Sum` together.

1. Take the new version's "Binary-only (-bin) ZIP Checksum" from
   https://gradle.org/release-checksums/ and check it against
   `https://services.gradle.org/distributions/gradle-<version>-bin.zip.sha256`.
2. From `app/`, run the wrapper task with both values, or edit both lines by hand:

   ```bash
   ./gradlew wrapper --gradle-version <version> --gradle-distribution-sha256-sum <sha256>
   ```

3. Whatever made the change (the wrapper task, Android Studio's upgrade
   assistant or a hand edit), check that `distributionSha256Sum` is still in
   the file and holds the new version's checksum. A stale checksum fails every
   fresh download, and a missing one turns the check off.
   `GOWORK=off go test -count=1 test-gradle-wrapper_test.go` fails when the
   checksum is missing.

The wrapper task also rewrites `app/gradle/wrapper/gradle-wrapper.jar` and the
`gradlew` scripts with those of the Gradle version that runs the task. Check a
new jar's SHA-256 against that version's "Wrapper JAR Checksum" on the same
page. The jar committed now is Gradle's wrapper jar for 6.6 to 7.0.2
(`e996d452d2645e70c01c11143ca2d3742734a28da2bf61f25c82bdc288c9e637`), and it
checks `distributionSha256Sum` too.

## Debugging notes

### Acceptance-test profiles

`test-main.sh` keeps the full four-flavor and peer-to-peer acceptance run as
its default. For a faster local iteration, use one of the explicit partial
profiles:

```bash
./test-main.sh --profile=smoke --headless
./test-main.sh --profile=flavor --flavor=github --headless
```

Partial profiles cannot write the authoritative acceptance result matrix.
`--skip-build` reuses an APK pair only when its fingerprint matches the source
inputs, local Gradle properties, selected flavor, and SDK artifacts. Each run
writes compact events to `tests/__acceptance__/<run>/results.ndjson`; failed
events include a redacted log excerpt, a failure classification, a suggested
debugging-model tier, and an index of the complete on-disk artifacts.

P2P acceptance requires positive terminal success from both retained
instrumentation streams: the expected single test, `OK (1 test)`, and
`INSTRUMENTATION_CODE: -1`. An app's `finish/complete` status is not a substitute
for a lost ADB instrumentation stream. Artifact collection retries only
transport/ownership unavailability, at most three times with a fresh exact-device
ownership check; each attempt and its stderr remain in the artifact directory.
P2P capture has two phases: pre-finish snapshots retain the screenshot, activity,
processes, app status, Go logs and memory/diagnostic timelines. The live phase
does not read bulk logcat; `logcat-status.txt` explicitly records the deferral.
After both instrumentation children are joined, each quiescent, freshly owned
guest gets one bounded full logcat read in `<role>-after-quiescence/`, retaining
the most recent 12,000 lines. A failed full read preserves partial bytes and its
exact exit status and still fails the cell; it is not retried or substituted
for missing instrumentation success. The separate paths preserve the original
pre-finish app state.

Each started session gets a bounded graceful finish and 30 seconds for natural
instrumentation exit before an ownership-checked force-stop. The host records
`p2p-first-failure.json` before forced cleanup, so an ADB interruption cannot be
misreported as an app crash merely because later cleanup stopped the process.
Missing terminal receipts still fail the arm and require a fresh run. A dead
host ADB child does not prove the guest finished its logout/finalizers: without
positive terminal instrumentation, cleanup waits the same 30-second grace and
requires a freshly authorized, successful bounded app force-stop. Both guests
must be quiescent before API client release or ownership-marker deletion;
failed ownership/stop leaves those markers available to final cleanup.

Each P2P host join retains `<role>-instrumentation-exit.json` with its exact
shell wait status and join time (which is not the child's exit time). Owned-AVD
diagnostics additionally retain `guest-observation/<role>/before-workflow/` and,
on failed artifact collection or a lost/failed instrumentation child, one
best-effort `after-break/` observation. Both use the frozen launch PID, AVD and
instance token and a fresh ownership check. Each guest read has a 10-second
timeout with a one-second forced-exit grace and retains at most 64 KiB of
combined stdout/stderr: boot ID, uptime,
adbd PID and the last 256 log records filtered to explicit OS tags. Ownership
checks retain their existing three 15-second command limits. Every attempt
records its owner, host interval, exact read/capture statuses and truncation;
unavailable, invalid or partial evidence must not be treated as a complete
snapshot. These observations neither retry a workflow nor repair its verdict.

Reusing the peer emulator requires both exact live-child ownership and a fresh
bounded boot, shipping API/ABI, interactive-state, and network readiness pass
before package or credential changes. Ownership alone never qualifies a peer
whose previous readiness failed. Every pass retains its own
`peer-emulator/readiness-attempt.*/` receipts; the top-level `readiness.txt` and
`interactive.txt` show the latest attempt without erasing earlier failures.
An early peer-boot failure also retains its finite infrastructure cause and the
current small readiness receipts in the failed cell's `provider-readiness/`
directory; a previous flavor's successful receipt is never reused as evidence.

Package cleanup records a finite ownership/removal status even if ADB ownership
is lost before uninstall can begin. If instrumentation had succeeded,
`cleanup-failure.json` makes that infrastructure failure the primary result
cause; if the app test had already failed, cleanup stays a separate secondary
failure. Neither diagnostic changes a failed cell into a pass.

The deterministic interruption, ownership, terminal-receipt, and teardown
controls run without devices or network access:

```bash
GOMAXPROCS=2 bash test-main-p2p.test.sh
GOMAXPROCS=2 bash test-main-observation.test.sh
GOMAXPROCS=2 bash test-main-reporting.test.sh
GOMAXPROCS=2 bash test-main.test.sh
GOMAXPROCS=2 bash test-main-device-checks.test.sh
node --test test-main-lan-peer.test.mjs
```

### Device checks

The owner's Monday phone checks and the VPN start change's phone steps run as
acceptance cases (`DeviceChecksAcceptanceTest`), once per device, on its first
planned cell (the owned AVD's GitHub cell and the Saga's Solana cell), after
that cell's other cases, from a fresh install of the cell's APK pair. Each case
but the first is its own instrumentation (`-e deviceCheck <case>`) with the
data-plane account signed in through the UI:

- `launch`, first, and the runner's own (`android_acceptance_device_check_launch`
  in `test-main-lib.sh`): a crash as the app starts would end an
  instrumentation in the app's process before it could say why, so the runner
  judges the launch from outside it. The fresh install, started from its
  launcher entry (`am start -W`), shows its first screen within 60 s: the
  launcher's activity in front (the sign-in screen, signed out) with its
  Compose content, which the app sets only once its startup, the Go library's
  load among it, has ended. Its process (`pidof`) is still the same and alive
  5 s later, and `logcat -b crash -b main` holds no `FATAL EXCEPTION`,
  `Fatal signal` or Go `panic:`/`fatal error:` line of the app's process. A
  crash fails it at once with those lines in its detail, and then the other
  device checks are not run on that device: each is a FAIL naming the crash.
  It runs once whatever `--repeat` asks. Its evidence is in
  `device-checks/launch/` (`launch.log`, `logcat.txt`, the last
  `activities.txt` and `top.txt` dumps, `final.png`).
- `sign-in-device`: the sign-in itself, whose device is built off the main
  thread: ready with its device published, the connect screen follows, and no
  app-not-responding record. Every case's sign-in checks the first two.
- `rapid-reconnect`: Connect, then Disconnect and Connect at once three times
  within 20 s; it ends Connected with one VPN network and one tun interface,
  pages load through the tunnel, and after a Disconnect nothing is left.
- `stats-open`: connected with pages loading, the app's screen closed and
  opened again three times while the process stays with its VPN, so each time
  the connect screen's view model is new and asks its first reading off the
  main thread: the screen comes back with its stats tiles each time, the
  request holds, no app-not-responding record.
- `airplane-mode`: connected, airplane mode on for 10 s and off
  (`cmd connectivity airplane-mode` from the shell identity): the request holds,
  Connected again within 30 s, pages load, no app-not-responding record.
- `network-country`: disconnected, airplane mode on and off: every network
  country report the app makes meanwhile comes from its network country thread,
  never the main thread; a cellular network that is back has its country
  reported (a SKIP when it comes back on Wi-Fi); no app-not-responding record.
- `local-routes`: connected, the lan peer answers outside the tunnel while a
  public site goes through it.
- `shared-address-space`: connected, the tunnel's routes leave 100.64.0.0/10
  alone, and a destination there answers when the host has an address in it.
- `vpn-consent`: consent withdrawn as on a fresh install (`ACTIVATE_VPN` to
  default): the request appears and OK connects; Cancel leaves the app
  disconnected with Connect available and no request again.
- `quick-connect-consent`: the same fresh consent from the launcher shortcuts,
  whose requests QuickConnect answers as it does the Quick Settings tile's and
  the widgets': the shortcut's Connect opens the app with the request and OK
  connects; with the consent, its Disconnect and Connect act with no request;
  no app-not-responding record.
- `always-on`, `always-on-lockdown`: Always-on on in Settings (lockdown off,
  then on) and the app connects; signed out, the guard holds (the lan peer
  answers, a public site does not); signed in, it connects; Always-on off, the
  connection stays and Disconnect works. With lockdown, Android blocks traffic
  outside the VPN's routes, the guard's lan exclusions included, by design: the
  lan step is a SKIP ("capability: Android lockdown blocks excluded routes")
  and the public site staying blocked remains required.

The lan peer is `test-main-lan-peer.mjs`, a nonce banner served by this host:
the AVD reaches it at 10.0.2.2, a phone on a subnet it shares with the host. A
step a device or the harness cannot do (an API level, an OEM Settings, no lan
peer or 100.64.0.0/10 destination for it) is a SKIP with its reason in
`device-flavor-results.tsv`, never a pass. The checks alone:

```bash
./test-main.sh --profile=device-checks --headless
./test-main.sh --profile=device-checks --flavor=github --headless   # AVD only
```

### Apps outside the VPN

`AppsOutsideTheVpnTest` asks Android what another app may do while our VPN is
up: tie its connection to the Wi-Fi (`Network.bindSocket`,
`ConnectivityManager.bindProcessToNetwork`), the step wireless Android Auto needs
for the car's Wi-Fi. The other app is the test APK in its own user id, the
interface is the one `MainService` builds, and the rules are the sdk's. An app
inside the VPN is refused (`EPERM`); one that a rule leaves outside, or an
interface that is up only to provide, is not. It needs a device or an emulator
with Wi-Fi connected and the app signed out, and no account or server:

```bash
cd app
ANDROID_SERIAL=emulator-5570 ./gradlew :app:connectedGithubDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=com.bringyour.network.AppsOutsideTheVpnTest
```

The rules in every state of the service, without a device, are
`AndroidAutoOutsideVpnTest` here and `split_tunnel_android_auto_test.go` in the
sdk. The car's own part (Bluetooth, the car's Wi-Fi, the projection) needs a car
or a wireless dongle; the Desktop Head Unit connects over USB or adb.

### Window size tests

Screenshot tests draw the connect screen and the Account and Leaderboard
list-detail layouts in four windows: compact, medium and expanded width, and
compact height (`WindowSizes.kt`), in the navigation frame MainNavHost gives
them. They run on the JVM: Robolectric's native graphics draws them and
Roborazzi compares each with its PNG baseline in
`app/app/src/testPlayDebug/screenshots/`. The sources are in
`app/app/src/testPlayDebug/java/com/bringyour/network/screenshots/`. Both
libraries are `testPlayDebugImplementation` only, so no app build resolves
them, the F-Droid (github) build included.

`./gradlew :app:testPlayDebugUnitTest` verifies them with the other JVM tests.
A mismatch fails the test and writes `<name>_compare.png` under
`app/app/build/outputs/roborazzi/`. After an intended layout change, re-record
the baselines with one command, from `app/`:

```bash
./gradlew :app:testPlayDebugUnitTest -Pscreenshots=record --tests 'com.bringyour.network.screenshots.*'
```

`-Pscreenshots=compare` writes the comparisons without failing.

The tabletop job, `ConnectTabletopTest`, folds a Pixel Fold into tabletop and
checks that connect's canvas sits above the fold and its controls below it.
It runs on a Gradle Managed Device (`pixelFoldApi36`), which Gradle creates,
boots and shuts down; `test-main.sh` runs it once per acceptance run. To run it
on its own, from `app/`:

```bash
./gradlew :app:pixelFoldApi36GithubDebugAndroidTest \
    -Pandroid.experimental.androidTest.enableEmulatorControl=true \
    -Pandroid.experimental.testOptions.managedDevices.setupTimeoutMinutes=30 \
    -Pandroid.testInstrumentationRunnerArguments.class=com.bringyour.network.ui.connect.ConnectTabletopTest
```

The first run boots the device cold to save a snapshot, which can outlast
AGP's default setup limit on a busy machine; hence the 30 minutes. Gradle keeps
the device's AVD for the next run. `./gradlew cleanManagedDevices` deletes it.

On a foldable emulator you start yourself, start it with its gRPC console
behind a token (`emulator -avd <foldable AVD> -grpc 8570 -grpc-use-jwt`):
without one, AGP refuses emulator control and Espresso Device cannot fold it.
Then name that emulator, so no other device is used:

```bash
ANDROID_SERIAL=emulator-5570 ./gradlew :app:connectedPlayDebugAndroidTest \
    -Pandroid.experimental.androidTest.enableEmulatorControl=true \
    -Pandroid.testInstrumentationRunnerArguments.class=com.bringyour.network.ui.connect.ConnectTabletopTest
```

To take a screencap

```
adb -s XXX exec-out screencap -p > screen.png
```

### Generate a debug keystore

If you get an assemble error below, run the following command.

```
# android > Keystore file '$HOME/.android/debug.keystore' not found for signing config 'debug'.
cd ~/.android
keytool -genkey -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000
```
