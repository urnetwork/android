#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
#
# Deterministic tests of the device checks' runner pieces: the case list
# against DeviceChecksAcceptanceTest's, the per-device plan, the record reader
# and the verdict it combines with the instrumentation's own outcome, the
# aggregate rows the root matrix reads, the result verifiers, the restore of
# airplane mode and the Always-on check, the launch check the runner makes
# itself (its logcat and dumpsys readers, its verdicts, and the device's other
# checks not run after a launch crash), and the EXIT matrix itself. No device,
# build, network or account: adb is a fake and only named production functions
# of test-main.sh are loaded, never runner startup.
set -euo pipefail
umask 077
here="$(cd "$(dirname "$0")" && pwd)"
source "$here/test-main-lib.sh"
fail() { echo "FAIL: $*" >&2; exit 1; }
fixture="$(mktemp -d "${TMPDIR:-/tmp}/urnetwork-android-device-checks.test.XXXXXX")"
trap 'rm -rf "$fixture"' EXIT

# ---- the case list is the instrumentation's, in its order ----
kotlin_cases="$(sed -n '/^internal enum class DeviceCheckCase/,/^    ;$/p' \
  "$here/app/app/src/acceptanceShared/java/com/bringyour/network/acceptance/DeviceChecks.kt" | \
  sed -n 's/^    [A-Z_]*("\([a-z-]*\)"),$/\1/p')"
[ -n "$kotlin_cases" ] || fail "could not read DeviceCheckCase from DeviceChecks.kt"
[ "$(android_acceptance_device_check_cases)" = "$kotlin_cases" ] || \
  fail "the runner's device-check cases differ from DeviceCheckCase: $(android_acceptance_device_check_cases | tr '\n' ' ') vs $(printf '%s' "$kotlin_cases" | tr '\n' ' ')"
for case_name in $(android_acceptance_device_check_cases); do
  android_acceptance_is_device_check_case "$case_name" || fail "$case_name is not a device-check case"
done
# a build that cannot start fails before any case signs in
[ "$(android_acceptance_device_check_cases | sed -n '1p')" = launch ] || \
  fail "the launch is not the first device check: $(android_acceptance_device_check_cases | tr '\n' ' ')"
for case_name in email peer-to-peer usdc-quote always-on-vpn ''; do
  if android_acceptance_is_device_check_case "$case_name"; then
    fail "$case_name was taken for a device-check case"
  fi
done

# ---- one device-check cell per device: its first planned cell ----
plan="$fixture/plan.tsv"
check_plan="$fixture/check-plan.tsv"
printf '%s\n' \
  $'owned-avd\temulator-5554\tgithub' \
  $'owned-avd\temulator-5554\tplay' \
  $'physical-saga\tSAGASERIAL\tsolana_dapp' \
  $'owned-avd\temulator-5554\tfdroid' >"$plan"
android_acceptance_write_device_check_plan "$plan" "$check_plan" || fail "device-check plan failed"
[ "$(cat "$check_plan")" = $'owned-avd\temulator-5554\tgithub\nphysical-saga\tSAGASERIAL\tsolana_dapp' ] || \
  fail "the device-check plan is not the first planned cell of each device: $(cat "$check_plan")"
android_acceptance_is_device_check_cell "$check_plan" owned-avd emulator-5554 github || \
  fail "the AVD's first cell is not its device-check cell"
if android_acceptance_is_device_check_cell "$check_plan" owned-avd emulator-5554 play; then
  fail "a second flavor on the same device ran the device checks again"
fi
if android_acceptance_is_device_check_cell "$fixture/missing-plan.tsv" owned-avd emulator-5554 github; then
  fail "a missing plan named a device-check cell"
fi
printf 'owned-avd\temulator-5554\n' >"$fixture/bad-plan.tsv"
if android_acceptance_write_device_check_plan "$fixture/bad-plan.tsv" "$fixture/bad-check-plan.tsv"; then
  fail "a malformed plan produced a device-check plan"
fi

# ---- adb transport and the device's networks ----
[ "$(android_acceptance_adb_transport emulator-5554)" = emulator ] || fail "emulator transport"
[ "$(android_acceptance_adb_transport R5CR21BK5ZA)" = usb ] || fail "usb transport"
[ "$(android_acceptance_adb_transport 192.0.2.5:5555)" = network ] || fail "tcp transport"
[ "$(android_acceptance_adb_transport adb-R5CR21BK5ZA-x1._adb-tls-connect._tcp)" = network ] || \
  fail "mdns wireless transport"
cidrs="$(printf '%s\r\n' \
  '1: lo    inet 127.0.0.1/8 scope host lo\       valid_lft forever preferred_lft forever' \
  '30: wlan0    inet 192.0.2.23/24 brd 192.0.2.255 scope global wlan0\       valid_lft forever' \
  '31: tun0    inet 192.0.2.1/32 scope global tun0\       valid_lft forever' \
  '32: rmnet_data0@if2    inet 198.51.100.7/30 scope global rmnet_data0\       valid_lft forever' \
  | android_acceptance_device_ipv4_cidrs)"
[ "$cidrs" = $'192.0.2.23/24\n198.51.100.7/30' ] || fail "device networks were not read: $cidrs"

# ---- a case's verdict: its record and the instrumentation's own outcome ----
record="$fixture/record.tsv"
clean_log="$fixture/clean.log"
failed_log="$fixture/failed.log"
printf 'INSTRUMENTATION_STATUS_CODE: -4\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n' >"$clean_log"
printf 'FAILURES!!!\nTests run: 1,  Failures: 1\n' >"$failed_log"
expect_outcome() {
  local expected="$1" record_text="$2" log_file="$3" status="$4" actual
  if [ "$record_text" = '<missing>' ]; then
    rm -f "$record"
  else
    printf '%s' "$record_text" >"$record"
  fi
  actual="$(android_acceptance_device_check_outcome "$record" local-routes "$log_file" "$status")" || \
    fail "the outcome could not be judged for: $record_text"
  case "$actual" in
    "$expected"*) ;;
    *) fail "expected outcome $expected for '$record_text' exit $status, got: $actual" ;;
  esac
}
expect_outcome $'PASS\tpassed: the lan peer answered' $'local-routes\tPASS\tpassed: the lan peer answered\n' "$clean_log" 0
expect_outcome $'SKIP\tskipped: capability: no lan peer' $'local-routes\tSKIP\tskipped: capability: no lan peer\n' "$clean_log" 0
expect_outcome $'FAIL\tfailed: the tunnel captured it' $'local-routes\tFAIL\tfailed: the tunnel captured it\n' "$failed_log" 0
# a crash, failure report or timeout after a PASS or SKIP record is a FAIL
expect_outcome $'FAIL\tthe instrumentation failed (exit 0) after the case recorded PASS' \
  $'local-routes\tPASS\tpassed\n' "$failed_log" 0
expect_outcome $'FAIL\tthe instrumentation failed (exit 124) after the case recorded SKIP' \
  $'local-routes\tSKIP\tskipped: capability\n' "$clean_log" 124
# no record, another case's record, two records or a bad status are a FAIL
expect_outcome $'FAIL\tthe case left no valid result record (instrumentation exit 0)' '<missing>' "$clean_log" 0
expect_outcome $'FAIL\tthe case left no valid result record' $'rapid-reconnect\tPASS\tpassed\n' "$clean_log" 0
expect_outcome $'FAIL\tthe case left no valid result record' \
  $'local-routes\tPASS\tpassed\nlocal-routes\tPASS\tpassed\n' "$clean_log" 0
expect_outcome $'FAIL\tthe case left no valid result record' $'local-routes\tPASSED\tpassed\n' "$clean_log" 0
expect_outcome $'FAIL\tthe case left no valid result record' $'local-routes\tPASS\t\n' "$clean_log" 0
ln -s "$clean_log" "$fixture/linked-record"
if android_acceptance_read_device_check_record "$fixture/linked-record" local-routes >/dev/null; then
  fail "a symlinked record was read"
fi
if android_acceptance_device_check_outcome "$record" local-routes "$clean_log" not-a-status >/dev/null; then
  fail "a malformed instrumentation status was judged"
fi

# ---- aggregate rows: FAIL over SKIP over PASS, per case over its device cells ----
results="$fixture/results.tsv"
printf '%s\n' \
  $'owned-avd\temulator-5554\tgithub\tairplane-mode\tPASS\tpassed: connected again' \
  $'physical-saga\tSAGASERIAL\tsolana_dapp\tairplane-mode\tSKIP\tskipped: capability: Wi-Fi stays on' \
  $'owned-avd\temulator-5554\tgithub\trapid-reconnect\tPASS\tpassed' \
  $'physical-saga\tSAGASERIAL\tsolana_dapp\trapid-reconnect\tPASS\tpassed' \
  $'owned-avd\temulator-5554\tgithub\tvpn-consent\tFAIL\tfailed: Cancel left a request' \
  $'physical-saga\tSAGASERIAL\tsolana_dapp\tvpn-consent\tPASS\tpassed' \
  $'owned-avd\temulator-5554\tgithub\temail\tPASS\tinstrumentation and cleanup completed' >"$results"
[ "$(android_acceptance_device_check_aggregate "$results" rapid-reconnect)" = \
  $'PASS\tpassed on 2 device cells: owned-avd/github, physical-saga/solana_dapp' ] || \
  fail "all-pass aggregate: $(android_acceptance_device_check_aggregate "$results" rapid-reconnect)"
[ "$(android_acceptance_device_check_aggregate "$results" airplane-mode)" = \
  $'SKIP\tpassed on owned-avd/github; skipped on physical-saga/solana_dapp: skipped: capability: Wi-Fi stays on' ] || \
  fail "skip aggregate: $(android_acceptance_device_check_aggregate "$results" airplane-mode)"
[ "$(android_acceptance_device_check_aggregate "$results" vpn-consent)" = \
  $'FAIL\tfailed on 1 of 2 device cells: owned-avd/github: failed: Cancel left a request' ] || \
  fail "fail aggregate: $(android_acceptance_device_check_aggregate "$results" vpn-consent)"
case "$(android_acceptance_device_check_aggregate "$results" always-on)" in
  FAIL$'\t'*) ;;
  *) fail "a case no device cell reported did not aggregate to FAIL" ;;
esac

# ---- the verifiers: every device-check cell, PASS or SKIP, exactly once ----
complete="$fixture/complete.tsv"
: >"$complete"
while IFS=$'\t' read -r device_id device_serial flavor; do
  for case_name in email phone instant password data-plane peer-to-peer usdc-quote; do
    printf '%s\t%s\t%s\t%s\tPASS\tcovered\n' "$device_id" "$device_serial" "$flavor" "$case_name" >>"$complete"
  done
done <"$plan"
while IFS=$'\t' read -r device_id device_serial flavor; do
  for case_name in $(android_acceptance_device_check_cases); do
    status=PASS
    [ "$case_name" != shared-address-space ] || status=SKIP
    printf '%s\t%s\t%s\t%s\t%s\tchecked\n' "$device_id" "$device_serial" "$flavor" "$case_name" "$status" >>"$complete"
  done
done <"$check_plan"
android_acceptance_verify_device_check_results "$check_plan" "$complete" || \
  fail "complete device-check results with a capability skip were rejected"
# the flavor verifier leaves device-check rows to their own verifier
android_acceptance_verify_device_flavor_results "$plan" "$complete" || \
  fail "device-check rows broke the device/flavor verifier"
grep -v $'\tairplane-mode\t' "$complete" >"$fixture/missing.tsv" || true
if android_acceptance_verify_device_check_results "$check_plan" "$fixture/missing.tsv"; then
  fail "a missing device-check row was accepted"
fi
sed 's/\tvpn-consent\tPASS\t/\tvpn-consent\tFAIL\t/' "$complete" >"$fixture/failed.tsv"
if android_acceptance_verify_device_check_results "$check_plan" "$fixture/failed.tsv"; then
  fail "a failed device check was accepted"
fi
{ cat "$complete"; grep $'\trapid-reconnect\t' "$complete" | head -1; } >"$fixture/duplicate.tsv"
if android_acceptance_verify_device_check_results "$check_plan" "$fixture/duplicate.tsv"; then
  fail "a duplicate device-check row was accepted"
fi
{ cat "$complete"; printf 'owned-avd\temulator-5554\tplay\trapid-reconnect\tPASS\textra cell\n'; } >"$fixture/foreign.tsv"
if android_acceptance_verify_device_check_results "$check_plan" "$fixture/foreign.tsv"; then
  fail "a device check outside the device-check plan was accepted"
fi
sed 's/\tlocal-routes\tPASS\tchecked/\tlocal-routes\tSKIP\t/' "$complete" >"$fixture/no-reason.tsv"
if android_acceptance_verify_device_check_results "$check_plan" "$fixture/no-reason.tsv"; then
  fail "a skip without a reason was accepted"
fi

# ---- airplane mode restore and the Always-on check, through a fake adb ----
timeout() {
  shift
  "$@"
}
fake_airplane="$fixture/airplane"
fake_always_on="$fixture/always-on"
fake_adb_calls="$fixture/adb-calls"
fake_device_adb() {
  [ "$1" = -s ] || return 90
  shift 2
  printf '%s\n' "$*" >>"$fake_adb_calls"
  case "$*" in
    'shell settings get global airplane_mode_on') cat "$fake_airplane" ;;
    'shell cmd connectivity airplane-mode disable')
      [ "${FAKE_AIRPLANE_STUCK:-0}" -eq 1 ] || printf '0\n' >"$fake_airplane"
      ;;
    'shell settings get secure always_on_vpn_app') cat "$fake_always_on" ;;
    *) return 91 ;;
  esac
}
state="$fixture/device-checks-state"
printf '0\r\n' >"$fake_airplane"
android_acceptance_record_device_check_state fake_device_adb device-1 "$state" || fail "state not recorded"
[ "$(cat "$state")" = 'airplane_mode_on=0' ] || fail "the recorded state is wrong: $(cat "$state")"
printf '1\r\n' >"$fake_airplane"
android_acceptance_record_device_check_state fake_device_adb device-1 "$state" || fail "state not kept"
[ "$(cat "$state")" = 'airplane_mode_on=0' ] || fail "a later snapshot replaced the first"
android_acceptance_restore_device_check_airplane_mode fake_device_adb device-1 "$state" || \
  fail "airplane mode the checks left on was not turned off"
[ "$(tr -d '\r\n' <"$fake_airplane")" = 0 ] || fail "airplane mode is still on"
grep -qx 'shell cmd connectivity airplane-mode disable' "$fake_adb_calls" || fail "no disable was sent"
printf '1\n' >"$fake_airplane"
if FAKE_AIRPLANE_STUCK=1 android_acceptance_restore_device_check_airplane_mode fake_device_adb device-1 "$state"; then
  fail "airplane mode that stayed on was reported restored"
fi
printf 'airplane_mode_on=1\n' >"$fixture/was-on"
: >"$fake_adb_calls"
android_acceptance_restore_device_check_airplane_mode fake_device_adb device-1 "$fixture/was-on" || \
  fail "a device that was already in airplane mode was not left alone"
[ ! -s "$fake_adb_calls" ] || fail "the runner changed airplane mode a person had on"
printf 'garbage\n' >"$fake_airplane"
if android_acceptance_record_device_check_state fake_device_adb device-2 "$fixture/unreadable-state"; then
  fail "an unreadable airplane mode was recorded"
fi
printf 'null\n' >"$fake_always_on"
android_acceptance_verify_always_on_released fake_device_adb device-1 com.bringyour.network || \
  fail "a released Always-on was reported held"
printf 'com.example.othervpn\n' >"$fake_always_on"
android_acceptance_verify_always_on_released fake_device_adb device-1 com.bringyour.network || \
  fail "another app's Always-on was blamed on the acceptance app"
printf 'com.bringyour.network\r\n' >"$fake_always_on"
if android_acceptance_verify_always_on_released fake_device_adb device-1 com.bringyour.network; then
  fail "an Always-on still naming the app was reported released"
fi

# ---- the launch: crash lines of the app in logcat, read from the host ----
launch_dir="$fixture/launch"
mkdir -p "$launch_dir"
# The crash and main buffers of a launch whose Go library panics as it loads
# and aborts the process on its startup thread, before any screen, as 2026.12.5
# and 2026.12.6 did; in the runner's format (-v threadtime -v epoch), with
# synthetic pids and times.
launch_crash_logcat="$launch_dir/crash-logcat.txt"
printf '%s\n' \
  '--------- beginning of main' \
  '1765000010.020 14321 14321 I ingyour.network: Late-enabling -Xcheck:jni' \
  '1765000010.250 14321 14377 E Go      : panic: gojni flag redefined: log_dir' \
  '1765000010.250 14321 14377 E Go      : ' \
  '1765000010.251 14321 14377 E Go      : goroutine 1 [running]:' \
  '--------- beginning of crash' \
  '1765000010.260 14321 14377 F libc    : Fatal signal 6 (SIGABRT), code -1 (SI_QUEUE) in tid 14377 (app-startup), pid 14321 (ingyour.network)' \
  >"$launch_crash_logcat"
# the process ended before pidof saw it: libc's line names it as the app's
launch_evidence="$(android_acceptance_launch_crash_evidence "$launch_crash_logcat" com.bringyour.network 1765000010)" || \
  fail "the launch crash sample could not be judged"
[ "$launch_evidence" = $'E Go: panic: gojni flag redefined: log_dir\nF libc: Fatal signal 6 (SIGABRT), code -1 (SI_QUEUE) in tid 14377 (app-startup), pid 14321 (ingyour.network)' ] || \
  fail "the Go panic and the SIGABRT were not judged a launch crash: '$launch_evidence'"
[ "$(android_acceptance_launch_crash_evidence "$launch_crash_logcat" com.bringyour.network 1765000010 14321)" = \
  "$launch_evidence" ] || fail "the pid pidof answered changed the crash lines"
[ -z "$(android_acceptance_launch_crash_evidence "$launch_crash_logcat" com.bringyour.network 1765000011)" ] || \
  fail "a crash logged before the launch was judged the launch's"

# a clean launch, beside other processes' crashes in the same buffers
launch_clean_logcat="$launch_dir/clean-logcat.txt"
printf '%s\n' \
  '--------- beginning of main' \
  '1765000010.020 14321 14321 I ingyour.network: Late-enabling -Xcheck:jni' \
  '1765000010.400 14321 14377 I GoLog   : synthetic sdk startup line' \
  '1765000010.900 14321 14377 I MainApplication: network country = ""' \
  '1765000011.300 14321 14321 I Choreographer: Skipped 31 frames!  The application may be doing too much work on its main thread.' \
  '1765000011.500 14321 14390 E MainApplication: [work]could not start WorkManager: synthetic' \
  '1765000012.000  9999  9999 E AndroidRuntime: FATAL EXCEPTION: main' \
  '1765000012.000  9999  9999 E AndroidRuntime: Process: com.example.other, PID: 9999' \
  '1765000012.000  9999  9999 E AndroidRuntime: java.lang.IllegalStateException: synthetic' \
  '1765000012.050  9998  9998 E AndroidRuntime: FATAL EXCEPTION: main' \
  '1765000012.050  9998  9998 E AndroidRuntime: Process: com.bringyour.network.test, PID: 9998' \
  '1765000012.050  9998  9998 E AndroidRuntime: java.lang.IllegalStateException: synthetic' \
  '1765000012.100  8888  8890 F libc    : Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0 in tid 8890 (worker), pid 8888 (example.otherapp)' \
  '1765000012.200  7777  7790 E Go      : panic: synthetic panic of another Go program' \
  >"$launch_clean_logcat"
for launch_pids in '' 14321; do
  # shellcheck disable=SC2086
  launch_evidence="$(android_acceptance_launch_crash_evidence \
    "$launch_clean_logcat" com.bringyour.network 1765000010 $launch_pids)" || \
    fail "the clean launch sample could not be judged"
  [ -z "$launch_evidence" ] || fail "a clean launch was judged a crash (pids '$launch_pids'): $launch_evidence"
done

# a Java crash of the app: its FATAL EXCEPTION and the exception it names
launch_fatal_logcat="$launch_dir/fatal-logcat.txt"
printf '%s\n' \
  '--------- beginning of crash' \
  '1765000011.000 14321 14321 E AndroidRuntime: FATAL EXCEPTION: main' \
  '1765000011.000 14321 14321 E AndroidRuntime: Process: com.bringyour.network, PID: 14321' \
  '1765000011.000 14321 14321 E AndroidRuntime: java.lang.UnsatisfiedLinkError: dlopen failed: library "libgojni.so" not found' \
  $'1765000011.000 14321 14321 E AndroidRuntime: \tat java.lang.Runtime.loadLibrary0(Runtime.java:1082)' \
  >"$launch_fatal_logcat"
launch_evidence="$(android_acceptance_launch_crash_evidence "$launch_fatal_logcat" com.bringyour.network 1765000010)"
[ "$launch_evidence" = \
  $'E AndroidRuntime: FATAL EXCEPTION: main\nE AndroidRuntime: java.lang.UnsatisfiedLinkError: dlopen failed: library "libgojni.so" not found' ] || \
  fail "the app's FATAL EXCEPTION was not read with its exception: '$launch_evidence'"
# a Go fatal error names no process: it is the app's by the pid pidof answered
printf '%s\n' '1765000011.000 14321 14400 E Go      : fatal error: concurrent map writes' \
  >"$launch_dir/fatal-error-logcat.txt"
[ "$(android_acceptance_launch_crash_evidence "$launch_dir/fatal-error-logcat.txt" com.bringyour.network 1765000010 14321)" = \
  'E Go: fatal error: concurrent map writes' ] || fail "the app's Go fatal error was not read"
[ -z "$(android_acceptance_launch_crash_evidence "$launch_dir/fatal-error-logcat.txt" com.bringyour.network 1765000010 15555)" ] || \
  fail "a Go fatal error of a process not the app's was judged the app's"
if android_acceptance_launch_crash_evidence "$launch_dir/missing.txt" com.bringyour.network 0 >/dev/null; then
  fail "a missing logcat capture was judged"
fi

# ---- the launch: its first screen in `dumpsys activity top` ----
# the launcher's activity before setContent (its window only), then with its content
launch_top_window="$launch_dir/top-window.txt"
launch_top_screen="$launch_dir/top-screen.txt"
printf '%s\n' \
  'TASK 10190:com.bringyour.network id=31 userId=0' \
  '  ACTIVITY com.bringyour.network/.LoginActivity 5d0a8ff pid=14321' \
  '    Local Activity 2a3b4c5 State:' \
  '      mResumed=true mStopped=false mFinished=false' \
  '    View Hierarchy:' \
  '      DecorView@1a2b3c[LoginActivity]' \
  '        android.widget.LinearLayout{8a9b0c1 V.E...... ........ 0,0-1080,2400}' \
  '          androidx.appcompat.widget.ContentFrameLayout{51a2b3c V.E...... ........ 0,0-1080,2400 #1020002 android:id/content}' \
  >"$launch_top_window"
{
  cat "$launch_top_window"
  printf '%s\n' \
    '            androidx.compose.ui.platform.ComposeView{4d5e6f7 V.E...... ........ 0,0-1080,2400}' \
    '              androidx.compose.ui.platform.AndroidComposeView{8e9f0a1 VFED..... .F....ID 0,0-1080,2400}' \
    '    Looper (main, tid 2) {f1e2d3c}'
} >"$launch_top_screen"
[ "$(android_acceptance_top_activity_content_pid "$(cat "$launch_top_screen")" \
  com.bringyour.network/.LoginActivity 14321)" = 14321 ] || fail "the sign-in screen with its content was not seen"
[ "$(android_acceptance_top_activity_content_pid "$(cat "$launch_top_screen")" \
  com.bringyour.network/com.bringyour.network.LoginActivity '14100 14321')" = 14321 ] || \
  fail "the full component name did not match the dump's short one"
if android_acceptance_top_activity_content_pid "$(cat "$launch_top_window")" \
    com.bringyour.network/.LoginActivity 14321 >/dev/null; then
  fail "a window before setContent was taken for the first screen"
fi
if android_acceptance_top_activity_content_pid "$(cat "$launch_top_screen")" \
    com.bringyour.network/.LoginActivity 15555 >/dev/null; then
  fail "the screen of a process pidof does not show was taken for the first screen"
fi
if android_acceptance_top_activity_content_pid "$(cat "$launch_top_screen")" \
    com.bringyour.network/.MainActivity 14321 >/dev/null; then
  fail "another activity's screen was taken for the launcher's"
fi
{
  cat "$launch_top_window"
  printf '%s\n' \
    'TASK 10010:com.example.launcher id=2 userId=0' \
    '  ACTIVITY com.example.launcher/.Home 7e7e7e7 pid=900' \
    '            androidx.compose.ui.platform.ComposeView{1111111 V.E...... ........ 0,0-1080,2400}'
} >"$launch_dir/top-other.txt"
if android_acceptance_top_activity_content_pid "$(cat "$launch_dir/top-other.txt")" \
    com.bringyour.network/.LoginActivity '14321 900' >/dev/null; then
  fail "another task's Compose content was taken for the app's first screen"
fi

# ---- the launch: the record the runner writes reads back as a case's ----
android_acceptance_write_device_check_record "$launch_dir/record.tsv" launch FAIL \
  $'the app crashed\tas it launched:\nE Go: panic: x   y' || fail "the launch record was not written"
[ "$(android_acceptance_read_device_check_record "$launch_dir/record.tsv" launch)" = \
  $'FAIL\tthe app crashed as it launched: E Go: panic: x y' ] || \
  fail "the launch record does not read back: $(cat "$launch_dir/record.tsv")"
android_acceptance_write_device_check_record "$launch_dir/record.tsv" launch PASS \
  "$(printf 'x%.0s' $(seq 1 900))" || fail "a long launch record was not written"
[ "$(awk -F '\t' '{ print length($3) }' "$launch_dir/record.tsv")" = 600 ] || fail "the launch detail is not bounded"
android_acceptance_write_device_check_record "$launch_dir/record.tsv" launch PASS ' ' || \
  fail "an empty launch detail was refused"
[ "$(cat "$launch_dir/record.tsv")" = $'launch\tPASS\tno detail' ] || fail "an empty launch detail was written empty"
if android_acceptance_write_device_check_record "$launch_dir/record.tsv" launch PASSED ok; then
  fail "a launch record with an unknown status was written"
fi

# ---- the launch on a fake device ----
# pidof's answers in order, the last repeating ("none": no process,
# "unanswered": an adb that did not answer); logcat and the top dump by the
# number of pidof calls so far (logcat.<n>, top.<n>, else logcat and top)
fake_launch="$launch_dir/device"
fake_launch_adb() {
  local step answer
  [ "$1" = -s ] && [ "$2" = launch-device ] || return 90
  shift 2
  printf '%s\n' "$*" >>"$fake_launch/calls"
  step="$(cat "$fake_launch/step")"
  case "$*" in
    'shell date +%s') printf '1765000010\r\n' ;;
    'logcat -c') ;;
    'shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER com.bringyour.network')
      printf 'priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true\r\n'
      printf 'com.bringyour.network/.LoginActivity\r\n'
      ;;
    'shell am start -W -n com.bringyour.network/.LoginActivity') cat "$fake_launch/start" ;;
    'shell pidof com.bringyour.network; echo pidof-done')
      step=$((step + 1))
      printf '%s\n' "$step" >"$fake_launch/step"
      answer="$(sed -n "${step}p" "$fake_launch/pidof")"
      [ -n "$answer" ] || answer="$(sed -n '$p' "$fake_launch/pidof")"
      case "$answer" in
        none) printf 'pidof-done\r\n' ;;
        unanswered) return 1 ;;
        *) printf '%s\r\npidof-done\r\n' "$answer" ;;
      esac
      ;;
    'logcat -d -b crash -b main -v threadtime -v epoch')
      if [ -f "$fake_launch/logcat.$step" ]; then cat "$fake_launch/logcat.$step"; else cat "$fake_launch/logcat"; fi
      ;;
    'shell dumpsys activity activities')
      printf '  mResumedActivity: ActivityRecord{123 u0 com.bringyour.network/.LoginActivity t31}\r\n'
      ;;
    'shell dumpsys activity top')
      if [ -f "$fake_launch/top.$step" ]; then cat "$fake_launch/top.$step"; else cat "$fake_launch/top"; fi
      ;;
    'exec-out screencap -p') printf 'synthetic screenshot' ;;
    'shell am force-stop com.bringyour.network') : >"$fake_launch/stopped" ;;
    *) return 91 ;;
  esac
}
launch_device() {
  local pidof_answers="$1" logcat_source="$2" top_source="$3"
  rm -rf "$fake_launch"
  mkdir -p "$fake_launch"
  printf '0\n' >"$fake_launch/step"
  # shellcheck disable=SC2086
  printf '%s\n' $pidof_answers >"$fake_launch/pidof"
  cp "$logcat_source" "$fake_launch/logcat"
  cp "$top_source" "$fake_launch/top"
  printf '%s\r\n' 'Starting: Intent { cmp=com.bringyour.network/.LoginActivity }' 'Status: ok' \
    'LaunchState: COLD' 'Activity: com.bringyour.network/.LoginActivity' 'TotalTime: 812' 'Complete' \
    >"$fake_launch/start"
}
# the launch bounded at timeout_seconds, polled and settled at once; its record's STATUS<TAB>DETAIL
launch_verdict() {
  local out="$1" timeout_seconds="${2:-5}"
  android_acceptance_device_check_launch fake_launch_adb launch-device com.bringyour.network \
    "$out" "$timeout_seconds" 0 0 || fail "the launch check wrote no record in $out"
  android_acceptance_read_device_check_record "$out/result.tsv" launch || \
    fail "the launch record in $out does not read back: $(cat "$out/result.tsv" 2>/dev/null)"
}

# a healthy launch: the sign-in screen with its content, the same process alive after
launch_device 14321 "$launch_clean_logcat" "$launch_top_screen"
verdict="$(launch_verdict "$launch_dir/healthy")"
case "$verdict" in
  $'PASS\tits first screen (com.bringyour.network/.LoginActivity) showed its content '*' s after the launch, and process 14321 was alive 0 s later; '*) ;;
  *) fail "a healthy launch did not pass: $verdict" ;;
esac
[ ! -e "$launch_dir/healthy/crash.txt" ] || fail "a healthy launch left crash evidence"
if android_acceptance_launch_crash_reason "$launch_dir/healthy" >/dev/null; then
  fail "a healthy launch stopped the other device checks"
fi
[ "$(sed -n '1,2p' "$fake_launch/calls")" = $'shell date +%s\nlogcat -c' ] || \
  fail "logcat was not cleared before the launch: $(sed -n '1,2p' "$fake_launch/calls")"
grep -qx 'shell am start -W -n com.bringyour.network/.LoginActivity' "$fake_launch/calls" || \
  fail "the app was not started from its launcher entry"
[ -e "$fake_launch/stopped" ] || fail "the launch check left the app running"
for launch_evidence_file in launch.log logcat.txt activities.txt top.txt final.png; do
  [ -s "$launch_dir/healthy/$launch_evidence_file" ] || fail "the launch left no $launch_evidence_file"
done
# Samsung's API-28 wait answers timeout after showing the activity (android_acceptance_launch_smoke)
launch_device 14321 "$launch_clean_logcat" "$launch_top_screen"
sed 's/^Status: ok/Status: timeout/' "$fake_launch/start" >"$fake_launch/start.timeout"
mv "$fake_launch/start.timeout" "$fake_launch/start"
case "$(launch_verdict "$launch_dir/oem-timeout")" in
  PASS$'\t'*) ;;
  *) fail "an OEM wait timeout failed a launch that showed its first screen" ;;
esac

# 2026.12.5's launch: the panic and the SIGABRT before any screen fail it at
# its first poll, with the panic line, and stop the device's other checks
launch_device none "$launch_crash_logcat" "$launch_top_window"
verdict="$(launch_verdict "$launch_dir/crash")"
[ "$verdict" = $'FAIL\tthe app crashed as it launched: E Go: panic: gojni flag redefined: log_dir | F libc: Fatal signal 6 (SIGABRT), code -1 (SI_QUEUE) in tid 14377 (app-startup), pid 14321 (ingyour.network)' ] || \
  fail "the launch crash did not fail with its panic line: $verdict"
[ "$(grep -c '^shell pidof' "$fake_launch/calls")" = 1 ] || \
  fail "a crash in logcat did not fail the launch at its first poll"
[ "$(android_acceptance_launch_crash_reason "$launch_dir/crash")" = 'E Go: panic: gojni flag redefined: log_dir' ] || \
  fail "a launch crash did not stop the other device checks with its panic line"

# a crash just after the first screen showed, caught as the launch settles
launch_device '14321 none' "$launch_clean_logcat" "$launch_top_screen"
cp "$launch_fatal_logcat" "$fake_launch/logcat.2"
verdict="$(launch_verdict "$launch_dir/after-screen")"
[ "$verdict" = $'FAIL\tthe app crashed as it launched, after its first screen showed: E AndroidRuntime: FATAL EXCEPTION: main | E AndroidRuntime: java.lang.UnsatisfiedLinkError: dlopen failed: library "libgojni.so" not found' ] || \
  fail "a crash after the first screen did not fail the launch: $verdict"
android_acceptance_launch_crash_reason "$launch_dir/after-screen" >/dev/null || \
  fail "a crash after the first screen did not stop the other device checks"
# the process gone as the launch settles, with no crash line of it
launch_device '14321 none' "$launch_clean_logcat" "$launch_top_screen"
case "$(launch_verdict "$launch_dir/settle-ended")" in
  $'FAIL\tthe app\'s process 14321 ended '*' s after the launch, after its first screen showed; logcat (crash, main) holds no crash line of it') ;;
  *) fail "an app process that ended after its first screen did not fail the launch" ;;
esac
android_acceptance_launch_crash_reason "$launch_dir/settle-ended" >/dev/null || \
  fail "an app process that ended after its first screen did not stop the other device checks"

# the app's process ended with no crash line of it
launch_device '14321 none' "$launch_clean_logcat" "$launch_top_window"
verdict="$(launch_verdict "$launch_dir/ended")"
case "$verdict" in
  $'FAIL\tthe app\'s process 14321 ended '*' s after the launch, before its first screen; logcat (crash, main) holds no crash line of it') ;;
  *) fail "an app process that ended did not fail the launch: $verdict" ;;
esac
case "$(android_acceptance_launch_crash_reason "$launch_dir/ended")" in
  'process 14321 of the app ended '*) ;;
  *) fail "an app process that ended did not stop the other device checks" ;;
esac

# no first screen within the bound: a failure, but no crash, so the other checks run
launch_device 14321 "$launch_clean_logcat" "$launch_top_window"
verdict="$(launch_verdict "$launch_dir/no-screen" 1)"
[ "$verdict" = $'FAIL\tits first screen (com.bringyour.network/.LoginActivity with its content) did not show within 1 s of the launch: in front: yes; content: not seen; the app\'s process: 14321' ] || \
  fail "a launch with no first screen did not fail as one: $verdict"
if android_acceptance_launch_crash_reason "$launch_dir/no-screen" >/dev/null; then
  fail "a launch with no first screen stopped the other device checks"
fi

# an adb that did not answer pidof is not a process that ended
launch_device '14321 unanswered 14321' "$launch_clean_logcat" "$launch_top_window"
cp "$launch_top_screen" "$fake_launch/top.3"
case "$(launch_verdict "$launch_dir/unanswered")" in
  PASS$'\t'*) ;;
  *) fail "an unanswered pidof was read as the app's process ending" ;;
esac

# an am start that started nothing fails the launch with its error, unpolled
launch_device 14321 "$launch_clean_logcat" "$launch_top_screen"
printf '%s\r\n' 'Starting: Intent { cmp=com.bringyour.network/.LoginActivity }' 'Error type 3' \
  'Error: Activity class {com.bringyour.network/com.bringyour.network.LoginActivity} does not exist.' \
  >"$fake_launch/start"
verdict="$(launch_verdict "$launch_dir/not-started")"
[ "$verdict" = $'FAIL\tam start did not start com.bringyour.network/.LoginActivity (exit 0): Error type 3' ] || \
  fail "an am start error did not fail the launch: $verdict"
if grep -q '^shell pidof' "$fake_launch/calls"; then
  fail "the launch was polled after am start started nothing"
fi

# ---- the runner: the launch first, and no other case after a launch crash ----
# run_android_device_checks itself, on the fake device: the real launch check
# and its instrumentations, around stubs for what the cell owns (ownership,
# install, credentials, result events, client release, airplane restore)
run_device_checks_on_fake() {
  local results="$1" events="$2"
  (
    set +e
    eval "$(sed -n '/^run_android_device_checks()/,/^}/p' "$here/test-main.sh")"
    eval "$(sed -n '/^record_device_cases()/,/^}/p' "$here/test-main.sh")"
    # shellcheck disable=SC2034
    {
      adb=fake_runner_adb; run_dir="$launch_dir/run"; smoke_only=0; repeat_count=1
      device_results="$results"; client_cleanup_failed=0; credentials=synthetic
      target_apk=app.apk; test_apk=test.apk; android_acceptance_timeout_executable=timeout
      device_check_scope=com.bringyour.network.acceptance.DeviceChecksAcceptanceTest
      device_check_timeout_seconds=60; device_check_launch_timeout_seconds=1; device_check_launch_settle_seconds=0
    }
    authorize_selected_device() { :; }
    android_acceptance_record_device_check_state() { :; }
    uninstall_acceptance_packages() { :; }
    android_acceptance_cell_install_mode() { printf 'fresh\n'; }
    android_acceptance_install_cell_apks() { :; }
    install_private_file_on() { :; }
    write_target_diagnostic() { :; }
    # shellcheck disable=SC2034  # run_android_device_checks' own local
    device_check_peer_args() { device_check_args=(-e adbTransport usb); }
    run_after_selected_device_interactive() { shift 5; "$@"; }
    record_acceptance_result() { printf '%s %s %s\n' "$3" "$4" "${10}" >>"$events"; }
    pull_android_acceptance_active_clients() { :; }
    release_active_clients() { :; }
    android_acceptance_restore_device_check_airplane_mode() { :; }
    fake_runner_adb() {
      local name
      [ "$1" = -s ] && [ "$2" = launch-device ] || return 90
      case "${*:3}" in
        'shell pm grant com.bringyour.network android.permission.POST_NOTIFICATIONS'|\
        'shell appops set com.bringyour.network ACTIVATE_VPN allow'|\
        'shell run-as com.bringyour.network rm -f files/acceptance/device-checks/'*'.result'|\
        'shell run-as com.bringyour.network rm -f files/acceptance/active-client-ids'|\
        'logcat -d') ;;
        'shell am instrument '*)
          name="${*:3}"
          name="${name#*-e deviceCheck }"
          printf '%s\n' "${name%% *}" >>"$fake_launch/instrumented"
          printf 'INSTRUMENTATION_STATUS_CODE: -1\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n'
          ;;
        'exec-out run-as com.bringyour.network cat files/acceptance/device-checks/'*'.result')
          name="${*: -1}"
          name="${name##*/}"
          printf '%s\tPASS\tpassed: synthetic\n' "${name%.result}"
          ;;
        'exec-out run-as com.bringyour.network tar -C files/acceptance/device-checks -cf - screenshots') return 1 ;;
        *) fake_launch_adb "$@" ;;
      esac
    }
    run_android_device_checks "$launch_dir/run/out" owned-avd launch-device github build-1 inputs-1 avd
  ) >"$launch_dir/runner.log" 2>&1
}
device_check_count="$(android_acceptance_device_check_cases | wc -l | tr -d ' ')"

# the launch crash: launch FAILs with its panic line, every other case is a
# FAIL naming it, and no instrumentation starts the app again
launch_device none "$launch_crash_logcat" "$launch_top_window"
: >"$launch_dir/results-crash.tsv"
if run_device_checks_on_fake "$launch_dir/results-crash.tsv" "$launch_dir/events-crash"; then
  fail "a launch crash did not fail the device checks: $(cat "$launch_dir/runner.log")"
fi
[ "$(cut -f4,5 "$launch_dir/results-crash.tsv" | sed -n '1p')" = $'launch\tFAIL' ] || \
  fail "the launch was not the first device check run: $(cat "$launch_dir/results-crash.tsv")"
grep -Fq $'\tlaunch\tFAIL\tthe app crashed as it launched: E Go: panic: gojni flag redefined: log_dir | F libc: Fatal signal 6' \
  "$launch_dir/results-crash.tsv" || fail "the launch row lacks the panic line: $(cat "$launch_dir/results-crash.tsv")"
[ "$(grep -Fc $'\tFAIL\tnot run: the app crashed as it launched on this device (E Go: panic: gojni flag redefined: log_dir)' \
  "$launch_dir/results-crash.tsv")" = $((device_check_count - 1)) ] || \
  fail "the other device checks were not each a FAIL naming the launch crash: $(cat "$launch_dir/results-crash.tsv")"
[ ! -e "$fake_launch/instrumented" ] || fail "an instrumentation started the app that crashed as it launched"
[ "$(cat "$launch_dir/events-crash")" = 'device-check-launch failed android_acceptance_device_check_launch' ] || \
  fail "the launch's result event is wrong: $(cat "$launch_dir/events-crash")"

# a healthy launch: every case runs after it, in order
launch_device 14321 "$launch_clean_logcat" "$launch_top_screen"
: >"$launch_dir/results-healthy.tsv"
run_device_checks_on_fake "$launch_dir/results-healthy.tsv" "$launch_dir/events-healthy" || \
  fail "a healthy launch and passing cases failed the device checks: $(cat "$launch_dir/runner.log")"
[ "$(cut -f4 "$launch_dir/results-healthy.tsv")" = "$(android_acceptance_device_check_cases)" ] || \
  fail "the device checks did not run in their order: $(cut -f4 "$launch_dir/results-healthy.tsv" | tr '\n' ' ')"
[ "$(cut -f5 "$launch_dir/results-healthy.tsv" | sort -u)" = PASS ] || \
  fail "a healthy run did not pass every device check: $(cat "$launch_dir/results-healthy.tsv")"
[ "$(cat "$fake_launch/instrumented")" = "$(android_acceptance_device_check_cases | sed '1d')" ] || \
  fail "the instrumentations were not every case but the launch: $(tr '\n' ' ' <"$fake_launch/instrumented")"

# a launch that failed without a crash leaves the other cases to run
launch_device 14321 "$launch_clean_logcat" "$launch_top_window"
: >"$launch_dir/results-no-screen.tsv"
if run_device_checks_on_fake "$launch_dir/results-no-screen.tsv" "$launch_dir/events-no-screen"; then
  fail "a launch with no first screen did not fail the device checks"
fi
[ "$(grep -c $'\tPASS\t' "$launch_dir/results-no-screen.tsv")" = $((device_check_count - 1)) ] || \
  fail "a launch failure without a crash stopped the other device checks: $(cat "$launch_dir/results-no-screen.tsv")"

# ---- the EXIT matrix: device-check rows aggregate per case ----
for helper in cleanup record_device_cases; do
  # shellcheck disable=SC2294
  eval "$(sed -n "/^$helper()/,/^}/p" "$here/test-main.sh")"
done
run_exit_matrix() {
  local exit_code="$1" matrix="$2"
  # the production cleanup reads these
  # shellcheck disable=SC2034
  (
    set +e
    provider_session_pid=; provider_session_out=; client_session_pid=; client_session_out=
    private_staging=; private_staging_serial=; peer_serial=; peer_emulator_pid=; emulator_pid=
    started_emulator=0; keep_emulator=0; credentials=; lan_peer_pid=
    artifacts="$fixture/artifacts"
    device_records="$fixture/no-device-records"
    device_cleanup_records="$fixture/no-device-cleanup-records"
    device_plan="$plan"
    device_check_plan="$check_plan"
    device_results="$complete"
    result_matrix="$matrix"
    run_dir="$fixture/run"
    execution_mode=canonical; smoke_only=0; profile=full; run_peer_to_peer=1; run_device_checks=1
    remove_android_acceptance_run_dir() { :; }
    adb() { exit 90; }
    authorize_selected_device() { exit 92; }
    release_active_clients() { exit 93; }
    (exit "$exit_code")
    cleanup
  ) >"$fixture/cleanup.out" 2>&1
}
mkdir -p "$fixture/artifacts"
run_exit_matrix 0 "$fixture/matrix-pass.tsv" || fail "a complete run did not exit zero: $(cat "$fixture/cleanup.out")"
[ "$(awk -F '\t' 'END { print NR }' "$fixture/matrix-pass.tsv")" = 19 ] || \
  fail "the matrix does not hold every Android case: $(cat "$fixture/matrix-pass.tsv")"
grep -Eq $'^android\tshared-address-space\tSKIP\t(passed on |skipped on )' \
  "$fixture/matrix-pass.tsv" || fail "a capability skip did not reach the matrix as SKIP: $(cat "$fixture/matrix-pass.tsv")"
grep -q $'^android\trapid-reconnect\tPASS\tpassed on 2 device cells' "$fixture/matrix-pass.tsv" || \
  fail "a passing device check did not reach the matrix"
grep -q $'^android\temail\tPASS\t' "$fixture/matrix-pass.tsv" || fail "the auth rows changed"
cp "$fixture/failed.tsv" "$complete.failed"
(
  complete="$complete.failed"
  run_exit_matrix 0 "$fixture/matrix-fail.tsv"
) && fail "a failed device check did not fail the run: $(cat "$fixture/cleanup.out")"
awk -F '\t' 'NF != 4 || $3 != "FAIL" { bad = 1 } END { exit bad }' "$fixture/matrix-fail.tsv" || \
  fail "a failed run wrote a matrix row other than FAIL: $(cat "$fixture/matrix-fail.tsv")"

echo "android device-check runner tests passed"
