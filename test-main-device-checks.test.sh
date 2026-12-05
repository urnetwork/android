#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
#
# Deterministic tests of the device checks' runner pieces: the case list
# against DeviceChecksAcceptanceTest's, the per-device plan, the record reader
# and the verdict it combines with the instrumentation's own outcome, the
# aggregate rows the root matrix reads, the result verifiers, the restore of
# airplane mode and the Always-on check, and the EXIT matrix itself. No device,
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
[ "$(awk -F '\t' 'END { print NR }' "$fixture/matrix-pass.tsv")" = 14 ] || \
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
