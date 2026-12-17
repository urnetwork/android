import assert from "node:assert/strict";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { goroutineSiteDiff, goroutinesByCreationSite, parseArgs, pprofTopArgs, sessionReport, stormPeakReport,
  streamPosition } from "./physical_storm_peak_report.mjs";

const MIB = 1024 * 1024;

// A synthetic debug=1 goroutine profile: records of counts by stack, deepest
// frame first, the goroutine's start (often connect.HandleError) last.
function goroutineProfile(records) {
  const total = records.reduce((sum, record) => sum + record.count, 0);
  return `goroutine profile: total ${total}\n` + records.map((record) => `${record.count} @ 0x1 0x2 0x3\n` +
    record.frames.map((frame, index) => `#\t0x${(index + 16).toString(16)}\t${frame}+0x2c\t/synthetic/file.go:${index + 1}`).join("\n") +
    "\n").join("\n");
}

test("goroutines count by creation site: the outermost frame that is not a wrapper", () => {
  const sites = goroutinesByCreationSite(goroutineProfile([
    { count: 3, frames: ["runtime.gopark", "github.com/urnetwork/connect.(*Transport).run.func1", "github.com/urnetwork/connect.HandleError"] },
    { count: 2, frames: ["runtime.gopark", "github.com/urnetwork/connect.(*Transport).run.func1", "github.com/urnetwork/connect.HandleError"] },
    { count: 1, frames: ["internal/poll.runtime_pollWait", "net.(*conn).Read", "github.com/urnetwork/connect.(*Window).read"] },
    { count: 4, frames: ["runtime.gopark", "sync.(*WaitGroup).Go.func1"] },
  ]));
  assert.equal(sites.total, 10);
  assert.deepEqual([...sites.sites], [
    ["github.com/urnetwork/connect.(*Transport).run.func1", 5],
    ["github.com/urnetwork/connect.(*Window).read", 1],
    ["runtime.gopark", 4],
  ]);
  assert.throws(() => goroutinesByCreationSite("not a profile"), /goroutine-profile-required/);
  assert.throws(() => goroutinesByCreationSite(goroutineProfile([{ count: 2, frames: ["a.b"] }]).replace("total 2", "total 3")),
    /goroutine-profile-count-mismatch/);
});

test("the site table leads with what grew from the baseline", () => {
  const baseline = { total: 4, sites: new Map([["a", 3], ["b", 1]]) };
  const peak = { total: 9, sites: new Map([["a", 4], ["c", 5]]) };
  assert.deepEqual(goroutineSiteDiff(baseline, peak), [
    { site: "c", baseline: 0, peak: 5, delta: 5 },
    { site: "a", baseline: 3, peak: 4, delta: 1 },
    { site: "b", baseline: 1, peak: 0, delta: -1 },
  ]);
});

test("pprof reads inuse_space from the profile alone, or against the baseline", () => {
  assert.deepEqual(pprofTopArgs("/r/peak-01.heap.pprof"),
    ["tool", "pprof", "-top", "-inuse_space", "-nodecount=30", "-symbolize=none", "/r/peak-01.heap.pprof"]);
  assert.deepEqual(pprofTopArgs("/r/peak-01.heap.pprof", "/r/baseline.heap.pprof", 10),
    ["tool", "pprof", "-top", "-inuse_space", "-nodecount=10", "-symbolize=none", "-diff_base=/r/baseline.heap.pprof", "/r/peak-01.heap.pprof"]);
  assert.throws(() => pprofTopArgs("peak.pprof"), /absolute-profile-paths-required/);
});

test("a brake transition falls in the stream phase of its time", () => {
  const rows = [{ timeUnixMs: 1000, phase: "storm-baseline" }, { timeUnixMs: 2000, phase: "storm-c-underlay" },
    { timeUnixMs: 3000, phase: "storm-d-reconnect" }];
  assert.deepEqual(streamPosition(rows, 2500), { seconds: 1.5, phase: "storm-c-underlay" });
  assert.deepEqual(streamPosition(rows, 500), { seconds: -0.5, phase: "storm-baseline" });
  assert.equal(streamPosition([], 2500).phase, "-");
});

function receiptFixture(t) {
  const directory = mkdtempSync(join(tmpdir(), "storm-peak-report-test-"));
  t.after(() => rmSync(directory, { recursive: true, force: true }));
  const file = (name, text) => {
    const path = join(directory, name);
    writeFileSync(path, text, { mode: 0o600 });
    return path;
  };
  const classes = (objects, stacks, buckets) => ({ heap_objects: objects, heap_unused: 2 * MIB, heap_free: MIB, heap_released: 3 * MIB,
    heap_stacks: stacks, "os-stacks": 0, metadata_mspan_inuse: MIB, metadata_mspan_free: 0, metadata_mcache_inuse: 0,
    metadata_mcache_free: 0, metadata_other: 4 * MIB, profiling_buckets: buckets, other: MIB,
    total: objects + 2 * MIB + MIB + 3 * MIB + stacks + MIB + 4 * MIB + buckets + MIB });
  const capture = (label, kind, objects, stacks, goroutines, brake) => {
    const manifest = file(`${label}.json`, JSON.stringify({ type: "physical-storm-peak-capture", label, kind,
      before: { memoryClasses: classes(objects, stacks, 2 * MIB), ledger: { transferRootUsedBytes: 3 * MIB, dialLedgerUsedBytes: MIB / 2,
        platformTransportUsedCount: 5, localNat: { flows: kind === "peak" ? 4 : 0, tcpFlowRefusals: kind === "peak" ? 2 : 0 } }, memStats: { gcSystemBytes: 3 * MIB, goroutines: 100 }, memoryBrake: { state: brake } } }));
    return { label, kind, phase: kind === "peak" ? "storm-c-underlay" : "storm-peak-capture-baseline",
      trigger_go_runtime_bytes: kind === "peak" ? 41 * MIB : 0, before_go_runtime_bytes: 30 * MIB, after_go_runtime_bytes: 28 * MIB,
      brake_state: brake, manifest: { path: manifest }, heap_profile: { path: file(`${label}.heap.pprof`, "pprof") },
      goroutine_profile: { path: file(`${label}.goroutines.txt`, goroutineProfile(goroutines)) }, failures: [] };
  };
  const stream = file("stream.ndjson", [1000, 2000].map((time, index) =>
    JSON.stringify({ type: "storm-sample", timeUnixMs: time, phase: index ? "storm-c-underlay" : "storm-a-cold" })).join("\n") + "\n");
  const row = {
    cell: { memory_profile: "ios-memory-audit-v4", role: "device-a", underlay: "wifi", pair: 0 },
    state: "complete", app_works_every_step: true, peak_go_runtime_bytes: 48.3 * MIB, go_runtime_limit_bytes: 32 * MIB,
    over_limit_duration_ms: 60000, step_failures: [], storm_samples: stream,
    memory_brake: { enabled: true, state: "released", engage_count: 1, restore_step_count: 4, release_count: 1, engage_bytes: 42 * MIB,
      release_bytes: 38 * MIB, root_bytes: 8 * MIB, root_full_bytes: 8 * MIB, dropped_event_count: 0,
      events: [{ sequence: 1, transition: "engage", unix_millis: 2500, footprint_bytes: 42 * MIB, root_bytes: 4 * MIB, restore_step: 0 }] },
    peak_profile: { threshold_bytes: 40 * MIB, profile_rate_bytes: 65536, complete: true, failures: [],
      baseline: capture("baseline", "baseline", 20 * MIB, 4 * MIB, [{ count: 2, frames: ["x.idle"] }], "released"),
      peaks: [capture("peak-01", "peak", 24 * MIB, 7 * MIB, [{ count: 2, frames: ["x.idle"] }, { count: 3, frames: ["x.dial"] }], "engaged")] },
  };
  return { directory, row };
}

test("a session's report names the brake's transitions, the classes, the ledger, the goroutines and both pprof tops", (t) => {
  const { row } = receiptFixture(t);
  const calls = [];
  const report = sessionReport(row, 0, { pprof: (args) => { calls.push(args); return "synthetic pprof top"; } });
  assert.match(report, /## Session 1: ios-memory-audit-v4 device-a wifi repetition 0/);
  assert.match(report, /engaged 1, restore steps 4, released 1/);
  assert.match(report, /\| 1 \| engage \| 1\.50 \| storm-c-underlay \| 42\.00 \| 4\.00 \|/);
  assert.match(report, /\| heap_objects \| 20\.00 \| 24\.00 \(\+4\.00\) \|/);
  assert.match(report, /\| heap_stacks \| 4\.00 \| 7\.00 \(\+3\.00\) \|/);
  assert.match(report, /\| transferRootUsedBytes \| 3\.00 \| 3\.00 \|/);
  assert.match(report, /\| platformTransportUsedCount \| 5 \| 5 \|/);
  assert.match(report, /\| localNat\.flows \| 0 \| 4 \|/);
  assert.match(report, /\| localNat\.tcpFlowRefusals \| 0 \| 2 \|/);
  assert.match(report, /\| localNat\.parentRefusals \| - \| - \|/);
  assert.match(report, /\| x\.dial \| 0 \| 3 \| \+3 \|/);
  assert.equal(calls.length, 2);
  assert.equal(calls[0].at(-1), row.peak_profile.peaks[0].heap_profile.path);
  assert.equal(calls[1].at(-2), `-diff_base=${row.peak_profile.baseline.heap_profile.path}`);
  assert.equal((report.match(/synthetic pprof top/g) ?? []).length, 2);
});

test("a session without a peak capture says so, and the receipt must be the profiled storm's", (t) => {
  const { row } = receiptFixture(t);
  row.peak_profile.peaks = [];
  assert.match(sessionReport(row, 0, { pprof: () => assert.fail("no peak, no pprof") }), /never reached the threshold/);
  const receipt = { type: "scoped-hosted-h1-memsteady-storm-peak-profile-result", repetitions: 1, selected_role: "device-a",
    selected_underlay: "wifi", cells: [row], notes: ["synthetic note"], failures: [] };
  assert.match(stormPeakReport(receipt, { pprof: () => "" }), /# Profiled connect storm: 1 repetitions, device-a wifi/);
  assert.throws(() => stormPeakReport({ type: "scoped-hosted-h1-memsteady-storm-policy-arms-result" }), /storm-peak-profile-receipt-required/);
  assert.deepEqual(parseArgs(["--receipt", "/r/receipt.json", "--go", "/usr/bin/go"]), { receipt: "/r/receipt.json", go: "/usr/bin/go" });
  for (const args of [[], ["--receipt", "receipt.json"], ["--receipt", "/r", "--receipt", "/r"], ["--output", "/o"], ["--format", "md"]]) {
    assert.throws(() => parseArgs(args), /invalid-report-arguments|absolute-receipt-required/);
  }
});
