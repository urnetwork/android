import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { diagnosticIdentity } from "./physical_diagnostic_identity.mjs";
import { fixtureNodeEnv } from "./physical_fixture_node.mjs";
import { runIoLoopFastBoundary } from "./physical_ioloop_boundary.mjs";
import { spawn, spawnSync } from "node:child_process";
import { EventEmitter, once } from "node:events";
import { appendFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import test from "node:test";
import { evaluateWorkloadCoverage, ownWorkloads, parseArgs, recordChild, requireCompletedWorkloads, requireLiveCollector,
  inspectWorkloadAttempt, retainRejectedWorkloadInvocation, requireRetainedWorkloadForeground, runCommand, workloadOwnerProcess } from "./physical_workload_receipt.mjs";

const script = new URL("./physical_workload_receipt.mjs", import.meta.url).pathname;
const closed = (pid = 500, exitCode = 0) => ({ closed: true, pid, exitCode, signal: null, interrupted: false });
const ownerProcessRow = (pid, change = {}) => ({ status: 0,
  stdout: `${pid} ${change.status ?? "S"} 700 ${change.foreground ?? 700} ${change.tty ?? "ttys-fixture"} Mon Sep 21 10:11:${change.seconds ?? "12"} 2026\n` });
const quoted = (value) => `'${value.replaceAll("'", "'\\''")}'`;
function retainedPty(args) {
  return process.platform === "darwin" ? ["/usr/bin/script", ["-q", "/dev/null", ...args]]
    : ["script", ["-q", "-e", "-c", args.map(quoted).join(" "), "/dev/null"]];
}
// A real PTY runs as a separate process while this test process samples it.
async function joinFixturePty(pty, args, env) {
  const child = spawn(pty, args, { env, stdio: ["ignore", "pipe", "pipe"], timeout: 10_000 });
  let stdout = "", stderr = "";
  child.stdout.setEncoding("utf8").on("data", chunk => { stdout += chunk; });
  child.stderr.setEncoding("utf8").on("data", chunk => { stderr += chunk; });
  const [status, signal] = await once(child, "close");
  return { status, signal, stdout, stderr };
}

function fixtureSample(start, end) {
  return { type: "sample", startTimeUnixMs: start, endTimeUnixMs: end, eligibility: { eligible: true }, telemetryErrors: [] };
}

function telemetry(path, label, end = 10_000, first = end - 2000) {
  const records = [{ type: "environment", label }];
  for (let start = first; start < end; start += 1000) records.push(fixtureSample(start, Math.min(start + 1000, end)));
  writeFileSync(path, records.map(JSON.stringify).join("\n") + "\n", { mode: 0o600 });
  return records;
}

function startFixtureCollector(path, label, wallNow = Date.now, schedule = setInterval) {
  let previousEnd = wallNow();
  telemetry(path, label, previousEnd);
  const timer = schedule(() => {
    const end = wallNow();
    if (end <= previousEnd) return;
    appendFileSync(path, JSON.stringify(fixtureSample(previousEnd, end)) + "\n");
    previousEnd = end;
  }, 1000);
  return () => clearInterval(timer);
}

function fixture(t) {
  const directory = mkdtempSync(join(tmpdir(), "physical-workload-test-"));
  t.after(() => rmSync(directory, { recursive: true, force: true }));
  const options = { serial: "fake-device", label: "cell-01", output: join(directory, "workloads.json"),
    children: ["pages", "fast-1"], "collector-pid": 900, telemetry: join(directory, "telemetry.ndjson"), command: ["fake-owner"] };
  telemetry(options.telemetry, options.label);
  let now = 10_000;
  let ownerPath;
  const calls = [];
  const f = { directory, options, calls, collectorLive: true, live: new Set(),
    hostProcess: (pid) => ownerProcessRow(pid),
    childRun: async () => closed(), ownerResult: closed(501),
    deps: { terminal: () => ({ inputTTY: true, outputTTY: true }), hostProcess: (pid) => f.hostProcess(pid),
      wallNow: () => ++now, isLive: (pid) => pid === 900 ? f.collectorLive : f.live.has(pid),
      adb: (args) => { calls.push(args); return { status: args.includes("pidof") ? 1 : 0, stdout: "", stderr: "" }; } },
    get ownerPath() { return ownerPath; },
    async child(name) { return recordChild({ ownerPath, name, command: ["fake-probe"] }, { ...f.deps, run: f.childRun }); },
    async cleanup(serial = options.serial) { return recordChild({ ownerPath, cleanup: true, serial }, f.deps); },
    async run(body = async () => { for (const name of options.children) await f.child(name); await f.cleanup(); }) {
      return ownWorkloads(options, { ...f.deps, run: async (_command, env) => {
        ownerPath = env.URNETWORK_PERF_WORKLOAD_OWNER; await body(); return f.ownerResult;
      } });
    },
    check() { return requireCompletedWorkloads(options.output, options.label, options.serial, f.deps); },
  };
  return f;
}

test("owner predeclares unique ordered children and requires explicit collector ownership", () => {
  const parsed = parseArgs(["owner", "--serial", "fake", "--label", "cell", "--output", "out", "--children", "pages,fast-1",
    "--collector-pid", "42", "--telemetry", "samples", "--", "sh", "workload.sh"]);
  assert.deepEqual(parsed.children, ["pages", "fast-1"]);
  assert.deepEqual(parsed.command, ["sh", "workload.sh"]);
  for (const args of [[], ["child", "--name", "pages"], ["cleanup", "--serial", "fake", "--", "true"],
    ["owner", "--label", "cell", "--output", "out", "--children", "pages", "--", "true"]]) assert.throws(() => parseArgs(args));
});

test("child deadline is explicit, bounded and cannot be confused with the workload's own options", () => {
  const parsed = parseArgs(["child", "--name", "fast-1", "--timeout-ms", "95000", "--", "node", "fast.mjs", "--timeout-ms", "90000"]);
  assert.equal(parsed["timeout-ms"], 95_000);
  assert.deepEqual(parsed.command, ["node", "fast.mjs", "--timeout-ms", "90000"]);
  for (const invalid of ["0", "-1", "NaN", "1.5", "2147483648"]) {
    assert.throws(() => parseArgs(["child", "--name", "fast-1", "--timeout-ms", invalid, "--", "true"]), /bounded-command-deadline-required/);
  }
});

test("invalid TTY, redirected, background or missing owner rejects before collector/artifacts/child spawn", async (t) => {
  for (const change of ["stdin", "stdout", "background", "no-terminal", "dead", "stopped"]) {
    const f = fixture(t);
    f.deps.terminal = () => ({ inputTTY: change !== "stdin", outputTTY: change !== "stdout" });
    f.deps.hostProcess = (pid) => change === "dead" ? { status: 1, stdout: "private-ps-diagnostic" } : ownerProcessRow(pid,
      change === "background" ? { foreground: 701 } : change === "no-terminal" ? { tty: "??" } :
        change === "stopped" ? { status: "T" } : {});
    f.deps.isLive = () => assert.fail("invalid owner precedes collector access");
    await assert.rejects(f.run(() => assert.fail("invalid owner must not launch any child")),
      /retained-workload-foreground-pty-required|workload-owner-not-(?:foreground|live)/);
    assert.deepEqual(readdirSync(f.directory), ["telemetry.ndjson"]);
    assert.equal(f.calls.length, 0);
  }
});

test("owner process proof is bounded and retains no raw terminal name, date or command", () => {
  const proof = workloadOwnerProcess(ownerProcessRow(123), 123);
  assert.deepEqual(Object.keys(proof).sort(), ["foregroundGroup", "identity", "processGroup"]);
  assert.equal(/^[a-f0-9]{64}$/.test(proof.identity), true);
  assert.equal(JSON.stringify(proof).includes("ttys-fixture"), false);
  assert.notEqual(workloadOwnerProcess(ownerProcessRow(123, { seconds: "13" }), 123).identity, proof.identity);
  assert.notEqual(workloadOwnerProcess(ownerProcessRow(123, { tty: "ttys-other" }), 123).identity, proof.identity);
  for (const result of [{ status: 0, stdout: "x".repeat(2049) }, { status: 0, stdout: "partial" },
    { ...ownerProcessRow(123), error: { code: "ETIMEDOUT" } }, { ...ownerProcessRow(123), signal: "SIGTERM" }]) {
    assert.throws(() => workloadOwnerProcess(result, 123), /workload-owner-not-live/);
  }
  assert.throws(() => workloadOwnerProcess(ownerProcessRow(123), 124), /workload-owner-not-live/);
  assert.throws(() => requireRetainedWorkloadForeground({ inputTTY: true, outputTTY: true, processGroup: 700, foregroundGroup: 701 }),
    /retained-workload-foreground-pty-required/);
});

test("dead, replaced or background owner cannot start another child or browser cleanup", async (t) => {
  for (const change of ["dead", "reused-pid", "background"]) {
    const f = fixture(t); let ran = 0;
    await assert.rejects(f.run(async () => {
      f.hostProcess = (pid) => change === "dead" ? { status: 1 } :
        ownerProcessRow(pid, change === "reused-pid" ? { seconds: "13" } : { foreground: 701 });
      f.childRun = () => { ran++; return closed(); };
      await f.child("pages");
    }), /workload-owner-(?:not-live|replaced|not-foreground)/);
    assert.equal(ran, 0); assert.equal(f.calls.length, 0);
    assert.equal(existsSync(f.options.output), false);
    await assert.rejects(f.cleanup(), /workload-owner-(?:not-live|replaced|not-foreground)/);
  }
});

test("owner loss during a child cannot publish child or terminal success", async (t) => {
  const f = fixture(t);
  f.childRun = async () => { f.hostProcess = () => ({ status: 1 }); return closed(); };
  await assert.rejects(f.run(), /workload-owner-not-live/);
  assert.equal(existsSync(f.options.output), false);
  assert.equal(readdirSync(f.directory).some(name => name.includes(".owner-")), true, "partial ownership evidence is retained");
  assert.equal(readdirSync(join(f.ownerPath, "..")).includes("pages.complete.json"), false);
});

test("empty or bare-Node foreground commands are rejected before an interactive process can start", async () => {
  await assert.rejects(runCommand(["node"]), /foreground-command-required/);
  await assert.rejects(runCommand(["", "workload.sh"]), /foreground-command-required/);
});

test("3HECGG root: a missing receipt helper fails in the shell before Node can enter its REPL", t => {
  const f = fixture(t);
  const result = spawnSync("sh", ["-c", ': "${RECEIPT:?workload receipt helper required}"; node "$RECEIPT"'],
    { encoding: "utf8", timeout: 3000, env: { ...fixtureNodeEnv(f.directory), RECEIPT: "" } });
  assert.notEqual(result.status, 0);
  assert.match(result.stderr, /workload receipt helper required/);
  assert.doesNotMatch(`${result.stdout}${result.stderr}`, /Welcome to Node/);
});

test("owner receipt is exclusive, private, device-bound and published only after children plus cleanup", async (t) => {
  const f = fixture(t);
  const receipt = await f.run();
  assert.deepEqual(receipt.childReceipts.map((r) => r.name), ["pages", "fast-1", "cleanup"]);
  assert.equal(receipt.failedChildCount, 0);
  assert.equal(statSync(f.options.output).mode & 0o777, 0o600);
  assert.deepEqual(f.check(), receipt);
  assert.equal(f.calls.length, 2);
  assert.deepEqual(f.calls[0], ["-s", "fake-device", "shell", "am", "force-stop", "com.android.chrome"]);
  assert.deepEqual(f.calls[1], ["-s", "fake-device", "shell", "pidof", "com.android.chrome"]);
  assert.throws(() => requireCompletedWorkloads(f.options.output, "different-cell", "fake-device", f.deps));
  assert.throws(() => requireCompletedWorkloads(f.options.output, f.options.label, "different-device", f.deps));
  await assert.rejects(f.run(), /output-already-exists/);
});

test("terminal receipts without a retained owner proof cannot authorize quiet", async (t) => {
  const f = fixture(t); const receipt = await f.run();
  for (const proof of [undefined, { ...receipt.retainedOwner, identity: "invalid" },
    { ...receipt.retainedOwner, foreground: { ...receipt.retainedOwner.foreground, outputTTY: false } }]) {
    writeFileSync(f.options.output, JSON.stringify({ ...receipt, retainedOwner: proof }), { mode: 0o600 });
    assert.throws(() => f.check(), /terminal-owner-receipt-required/);
  }
});

test("gShVxc: executor yield while child is held never creates a completion receipt", async (t) => {
  const f = fixture(t);
  let release;
  let entered;
  const active = new Promise((resolve) => { entered = resolve; });
  let calls = 0;
  f.childRun = async () => {
    if (calls++ === 0) { entered(); return new Promise((resolve) => { release = () => resolve(closed()); }); }
    return closed();
  };
  const result = f.run();
  await active;
  assert.equal(existsSync(f.options.output), false);
  assert.throws(() => f.check());
  assert.equal(f.calls.length, 0, "browser cleanup cannot race an unjoined child");
  release();
  await result;
  assert.equal(f.check().state, "complete");
});

test("missing child, skipped order, duplicate child and missing cleanup cannot qualify", async (t) => {
  for (const body of [async (f) => {}, async (f) => f.child("fast-1"),
    async (f) => { await f.child("pages"); await f.child("pages"); },
    async (f) => { await f.child("pages"); await f.child("fast-1"); }]) {
    const f = fixture(t);
    await assert.rejects(f.run(() => body(f)));
    assert.equal(existsSync(f.options.output), false);
  }
});

test("yielded, signalled, interrupted and shell-masked interruption results are rejected", async (t) => {
  for (const result of [{ sessionId: 17 }, { ...closed(), closed: false }, { ...closed(), signal: "SIGTERM" },
    { ...closed(), interrupted: true }, closed(500, 130)]) {
    const f = fixture(t); f.childRun = async () => result;
    await assert.rejects(f.run(), /child-not-joined-or-interrupted/);
    assert.equal(existsSync(f.options.output), false);
  }
  const f = fixture(t); f.ownerResult = { ...closed(501), interrupted: true };
  await assert.rejects(f.run(), /owner-not-joined-or-interrupted/);
});

test("a shell exit cannot conceal a live background process group", async (t) => {
  const f = fixture(t); f.live.add(-500);
  await assert.rejects(f.run(), /child-not-joined-or-interrupted/);
  assert.equal(existsSync(f.options.output), false);
});

test("normal probe failure is preserved while allowing joined diagnostic memory collection", async (t) => {
  const f = fixture(t); let count = 0;
  f.childRun = async () => closed(500, count++ === 0 ? 2 : 0);
  await f.run();
  assert.equal(f.check().failedChildCount, 1);
  assert.equal(f.check().childReceipts[0].exitCode, 2);
});

test("a deadline followed by exit zero retains failed child evidence and cannot qualify quiet", async (t) => {
  const f = fixture(t);
  f.childRun = async () => ({ ...closed(), timedOut: true });
  await assert.rejects(f.run(), /child-deadline-exceeded/);
  const failed = JSON.parse(readFileSync(join(f.ownerPath, "..", "pages.failed.json")));
  assert.equal(failed.result.exitCode, 0);
  assert.equal(failed.result.timedOut, true);
  assert.equal(failed.reason, "child-deadline-exceeded");
  assert.equal(existsSync(join(f.ownerPath, "..", "pages.complete.json")), false);
  assert.equal(existsSync(f.options.output), false);
  await assert.rejects(f.child("pages"), /child-failure-already-recorded/);
});

test("owner timeout or an unjoined killed child cannot publish terminal success", async (t) => {
  const f = fixture(t);
  f.ownerResult = { ...closed(501), timedOut: true };
  await assert.rejects(f.run(), /owner-deadline-exceeded/);
  assert.equal(JSON.parse(readFileSync(`${f.options.output}.failed.json`)).result.timedOut, true);
  assert.equal(existsSync(f.options.output), false);
  const g = fixture(t);
  g.childRun = async () => ({ ...closed(), closed: false, timedOut: true, joinTimedOut: true });
  await assert.rejects(g.run(), /child-deadline-exceeded/);
  const failed = JSON.parse(readFileSync(join(g.ownerPath, "..", "pages.failed.json")));
  assert.equal(failed.result.closed, false);
  assert.equal(failed.result.joined, false);
  assert.equal(failed.result.joinTimedOut, true);
});

test("8vdtZ8 root: malformed cleanup preserves four successful children and explicit private parser/owner failure", async (t) => {
  const f = fixture(t);
  f.options.children = ["wiki", "fast-1", "fast-2", "fast-3"];
  f.ownerResult = closed(501, 2);
  await assert.rejects(f.run(async () => {
    for (const name of f.options.children) await f.child(name);
    const args = ["cleanup", "--", "adb", "-s", "fake-device", "shell", "am", "force-stop", "com.android.chrome"];
    let rejected;
    try { parseArgs(args); } catch (error) { rejected = error; }
    assert.ok(rejected);
    assert.equal(retainRejectedWorkloadInvocation(args, rejected, { ...f.deps, ownerPath: f.ownerPath }), true);
  }), /owner-command-failed/);
  const ownerFailure = JSON.parse(readFileSync(`${f.options.output}.failed.json`, "utf8"));
  const cleanupFailure = JSON.parse(readFileSync(join(f.ownerPath, "..", "cleanup.failed.json"), "utf8"));
  assert.equal(ownerFailure.reason, "owner-command-failed");
  assert.equal(ownerFailure.result.exitCode, 2);
  assert.equal(ownerFailure.result.joined, true);
  assert.equal(cleanupFailure.reason, "explicit-owner-child-command-or-cleanup-required");
  assert.equal(cleanupFailure.stage, "arguments");
  assert.equal(existsSync(join(f.ownerPath, "..", "cleanup.started.json")), false);
  assert.equal(f.calls.length, 0, "bad cleanup cannot execute its arbitrary adb command");
  for (const name of f.options.children) assert.equal(JSON.parse(readFileSync(join(f.ownerPath, "..", `${name}.complete.json`))).exitCode, 0);
  for (const path of [`${f.options.output}.failed.json`, join(f.ownerPath, "..", "cleanup.failed.json")]) assert.equal(statSync(path).mode & 0o777, 0o600);
  assert.equal(existsSync(f.options.output), false);
  assert.throws(() => f.check(), /owner-failure-already-recorded/);
  await assert.rejects(f.run(), /owner-failure-already-recorded/);
  await assert.rejects(f.cleanup(), /child-failure-already-recorded/);
});

test("outer nonzero, signal, shell-masked signal, unjoined group and thrown errors always retain failure, never success", async (t) => {
  const cases = [closed(501, 7), closed(501, 130), { ...closed(501), exitCode: null, signal: "SIGTERM", interrupted: true },
    { ...closed(501), closed: false }, { ...closed(501), launchError: "missing-executable", pid: undefined }];
  for (const result of cases) {
    const f = fixture(t); f.ownerResult = result;
    await assert.rejects(f.run(async () => {}), /owner-command-failed|owner-not-joined-or-interrupted/);
    const failed = JSON.parse(readFileSync(`${f.options.output}.failed.json`));
    assert.equal(failed.state, "failed");
    assert.equal(failed.result.exitCode, result.exitCode);
    assert.equal(failed.result.signal, result.signal);
    assert.equal(failed.result.interrupted, result.interrupted);
    assert.equal(existsSync(f.options.output), false);
  }
  const f = fixture(t);
  await assert.rejects(f.run(() => { throw new Error("private-command-and-credentials"); }), /private-command/);
  const failure = readFileSync(`${f.options.output}.failed.json`, "utf8");
  assert.equal(JSON.parse(failure).reason, "evidence-unavailable");
  assert.doesNotMatch(failure, /private-command|credentials/);
});

test("child signal/spawn/owner-loss failures retain private per-child results and cannot be retried", async (t) => {
  for (const result of [{ ...closed(), exitCode: null, signal: "SIGKILL" }, closed(500, 130),
    { ...closed(), pid: undefined, exitCode: null, launchError: "missing-executable" }]) {
    const f = fixture(t); f.childRun = async () => result;
    await assert.rejects(f.run(), /child-not-joined-or-interrupted/);
    const failed = JSON.parse(readFileSync(join(f.ownerPath, "..", "pages.failed.json")));
    assert.equal(failed.state, "failed");
    assert.equal(failed.result.signal, result.signal);
    assert.equal(failed.result.exitCode, result.exitCode);
    assert.equal(failed.result.launchError, result.launchError ?? null);
    assert.equal(existsSync(join(f.ownerPath, "..", "pages.complete.json")), false);
    await assert.rejects(f.child("pages"), /child-failure-already-recorded/);
  }
});

test("lost terminal after an uncatchable owner exit is inspectable but never qualified or given an invented exit", async (t) => {
  const f = fixture(t);
  let release;
  let entered;
  const active = new Promise(resolve => { entered = resolve; });
  const run = f.run(async () => { entered(); await new Promise(resolve => { release = resolve; }); });
  await active;
  f.hostProcess = () => ({ status: 1 });
  const inspection = inspectWorkloadAttempt({ owner: f.ownerPath, output: f.options.output }, f.deps);
  assert.equal(inspection.classification, "INVALID_WORKLOAD_OWNER");
  assert.equal(inspection.reason, "missing-required-terminal-receipt");
  assert.equal(inspection.eligible, false);
  assert.equal(Object.hasOwn(inspection, "exitCode"), false);
  assert.equal(existsSync(f.options.output), false);
  assert.equal(existsSync(`${f.options.output}.failed.json`), false, "inspection must not synthesize a terminal receipt");
  release();
  await assert.rejects(run, /workload-owner-not-live/);
});

test("missing executable waits for close and preserves only a fixed launch error", async () => {
  const result = await runCommand(["/nonexistent-physical-workload-fixture/command"]);
  assert.equal(result.closed, true);
  assert.equal(result.launchError, "missing-executable");
  assert.equal(result.pid, undefined);
  assert.doesNotMatch(JSON.stringify(result), /nonexistent-physical/);
});

test("actual child watchdog escalates ignored SIGTERM and joins the killed process", { timeout: 5000 }, async () => {
  const started = performance.now();
  const result = await runCommand([process.execPath, "-e", 'process.on("SIGTERM",()=>{});setInterval(()=>{},1000)'],
    process.env, { timeoutMs: 500, killAfterMs: 100, joinAfterMs: 1000 });
  assert.ok(performance.now() - started < 3000);
  assert.equal(result.timedOut, true);
  assert.equal(result.closed, true);
  assert.equal(result.signal, "SIGKILL");
  assert.equal(result.joinTimedOut, false);
  assert.throws(() => process.kill(-result.pid, 0), { code: "ESRCH" });
});

test("actual child cannot mask watchdog timeout by handling SIGTERM with exit zero", { timeout: 5000 }, async () => {
  const result = await runCommand([process.execPath, "-e", 'process.on("SIGTERM",()=>process.exit(0));setInterval(()=>{},1000)'],
    process.env, { timeoutMs: 500, killAfterMs: 100, joinAfterMs: 1000 });
  assert.equal(result.closed, true);
  assert.equal(result.exitCode, 0);
  assert.equal(result.signal, null);
  assert.equal(result.timedOut, true);
  assert.throws(() => process.kill(-result.pid, 0), { code: "ESRCH" });
});

test("watchdog remains bounded when close never arrives and does not invent a terminal join", async () => {
  const timers = new Map(); const signals = [];
  const child = new EventEmitter(); child.pid = 4242; child.exitCode = null; child.signalCode = null;
  let unreferenced = false; child.unref = () => { unreferenced = true; };
  const result = runCommand(["fake-probe"], {}, { timeoutMs: 90, killAfterMs: 10, joinAfterMs: 50 }, {
    spawn: () => child, kill: (pid, signal) => signals.push([pid, signal]), isLive: () => true,
    setTimer: (callback, ms) => { timers.set(ms, callback); return ms; }, clearTimer: id => timers.delete(id),
  });
  timers.get(90)(); timers.get(10)(); timers.get(60)();
  const closed = await result;
  assert.equal(closed.closed, false);
  assert.equal(closed.joinTimedOut, true);
  assert.equal(closed.timedOut, true);
  assert.equal(unreferenced, true);
  assert.equal(timers.size, 0);
  assert.deepEqual(signals, [[-4242, "SIGTERM"], [-4242, "SIGKILL"]]);
  child.emit("close", 0, null);
  assert.equal(timers.size, 0, "late leader close cannot restart an abandoned group-join loop");
});

test("leader exit cannot cancel timeout escalation for an owned live descendant", async () => {
  const timers = new Map(); const signals = [];
  const child = new EventEmitter(); child.pid = 4242;
  let groupLive = true;
  const result = runCommand(["fake-probe"], {}, { timeoutMs: 90, killAfterMs: 10, joinAfterMs: 50 }, {
    spawn: () => child, kill: (pid, signal) => signals.push([pid, signal]), isLive: () => groupLive,
    setTimer: (callback, ms) => { timers.set(ms, callback); return ms; }, clearTimer: id => timers.delete(id),
  });
  timers.get(90)();
  child.emit("close", 0, null);
  assert.equal(timers.has(10), true, "SIGKILL escalation survives leader close");
  timers.get(10)(); groupLive = false; timers.get(25)();
  const closed = await result;
  assert.equal(closed.closed, true);
  assert.equal(closed.exitCode, 0);
  assert.equal(closed.timedOut, true);
  assert.equal(closed.joinTimedOut, false);
  assert.deepEqual(signals, [[-4242, "SIGTERM"], [-4242, "SIGKILL"]]);
  assert.equal(timers.size, 0);
});

test("offline cleanup argument preflight accepts only explicit serial, never touches adb or an owner", () => {
  for (const valid of [true, false]) {
    const args = valid ? ["cleanup", "--serial", "fake-device"] :
      ["cleanup", "--", "adb", "-s", "fake-device", "shell", "am", "force-stop", "com.android.chrome"];
    const result = spawnSync(process.execPath, [script, "validate", "--", ...args], { encoding: "utf8", timeout: 3000 });
    assert.equal(result.status, valid ? 0 : 2);
    if (valid) assert.deepEqual(JSON.parse(result.stdout), { type: "workload-arguments-preflight", valid: true, mode: "cleanup" });
    else assert.equal(result.stderr, "workload receipt failed: explicit-owner-child-command-or-cleanup-required\n");
    assert.doesNotMatch(result.stdout + result.stderr, /fake-device|com.android.chrome/);
  }
});

test("scripted owners reject wrong label/missing body before collector access or workload launch", async t => {
  for (const wrongLabel of [true, false]) {
    const f = fixture(t);
    const directory = join(f.directory, f.options.label);
    mkdirSync(directory, { mode: 0o700 });
    f.options.output = join(directory, "workloads.json");
    f.options.mode = wrongLabel ? "owner" : "owner-script";
    f.options.command = wrongLabel ? ["sh", join(f.directory, "previous-label", "traffic-workload.sh")] : [];
    f.deps.isLive = () => assert.fail("bad body precedes collector access");
    await assert.rejects(f.run(() => assert.fail("bad body cannot launch")), /passing-script-preflight-required/);
    const report = JSON.parse(readFileSync(`${f.options.output}.script-preflight.json`));
    assert.equal(report.classification, "INVALID_WORKLOAD_SCRIPT");
    assert.equal(report.reason, wrongLabel ? "workload-script-path-mismatch" : "workload-script-missing");
    assert.equal(f.ownerPath, undefined);
    assert.equal(existsSync(f.options.output), false);
  }
});

test("script preflight is rechecked after collector/owner setup before the body can spawn", async t => {
  const f = fixture(t);
  const directory = join(f.directory, f.options.label);
  mkdirSync(directory, { mode: 0o700 });
  f.options.output = join(directory, "workloads.json");
  f.options.mode = "owner-script";
  f.options.command = [];
  const path = join(directory, "traffic-workload.sh");
  const body = 'set -u\nnode "$RECEIPT" cleanup --serial "$SERIAL"\n';
  writeFileSync(path, body, { mode: 0o600 });
  const live = f.deps.isLive;
  f.deps.isLive = pid => { writeFileSync(path, `# changed after preflight\n${body}`); return live(pid); };
  await assert.rejects(f.run(() => assert.fail("changed script cannot spawn")), /workload-script-binding-changed/);
  assert.equal(JSON.parse(readFileSync(`${f.options.output}.failed.json`)).stage, "script-recheck");
  assert.equal(existsSync(f.options.output), false);
});

test("real redirected preflight producer round-trips to retained owner-script with the exact cleanup body", async t => {
  for (const outsideOutput of [false, true]) {
  const f = fixture(t);
  const directory = join(f.directory, f.options.label);
  mkdirSync(directory, { mode: 0o700 });
  f.options.output = outsideOutput ? join(f.directory, `${f.options.label}.workloads.json`) : join(directory, "workloads.json");
  writeFileSync(join(f.directory, "adb"), `#!${process.execPath}\n` +
    `const a=process.argv.slice(2);if(a[3]==='pidof')process.exitCode=1;\n`, { mode: 0o700 });
  writeFileSync(join(directory, "traffic-workload.sh"), 'set -u\n' +
    'printf derived >"$PRIVATE_DIR/derived.marker"\n' +
    'node "$RECEIPT" child --name pages -- node -e "process.exit(0)"\n' +
    'node "$RECEIPT" child --name fast-1 -- node -e "process.exit(0)"\n' +
    'node "$RECEIPT" cleanup --serial "$SERIAL" >"$PRIVATE_DIR/chrome-cleanup.stdout" 2>"$PRIVATE_DIR/chrome-cleanup.stderr"\n', { mode: 0o600 });
  const summaryPath = join(directory, "script-preflight.stdout.json");
  const env = fixtureNodeEnv(f.directory);
  const preflight = spawnSync("sh", ["-c", 'umask 077\nnode "$RECEIPT" script-preflight --label "$LABEL" --output "$OUTPUT" ' +
    '>"$PRIVATE_DIR/script-preflight.stdout.json" 2>"$PRIVATE_DIR/script-preflight.stderr" || exit 2\n'],
    { encoding: "utf8", timeout: 3000, env: { ...env, RECEIPT: script, LABEL: f.options.label,
      OUTPUT: f.options.output, PRIVATE_DIR: directory } });
  assert.equal(preflight.status, 0, preflight.stderr);
  assert.equal(preflight.stdout, "");
  const summary = JSON.parse(readFileSync(summaryPath));
  assert.equal(summary.classification, "WORKLOAD_SCRIPT_READY");
  assert.equal(summary.eligible, true);
  assert.equal(Object.hasOwn(summary, "schema"), false);
  assert.equal(Object.hasOwn(summary, "proof"), false);
  assert.equal(statSync(summaryPath).mode & 0o7777, 0o600);
  const reportPath = `${f.options.output}.script-preflight.json`;
  const privateReceipt = readFileSync(reportPath, "utf8");
  const report = JSON.parse(privateReceipt);
  assert.equal(report.schema, 1);
  assert.equal(report.type, "workload-script-preflight");
  assert.equal(report.eligible, true);
  assert.equal(report.classification, "WORKLOAD_SCRIPT_READY");
  assert.equal(report.reason, "exact-label-script-and-cleanup-verified");
  assert.equal(typeof report.proof.script.sha256, "string");
  assert.equal(statSync(reportPath).mode & 0o7777, 0o600);
  const [pty, args] = retainedPty([process.execPath, script, "owner-script", "--serial", f.options.serial, "--label", f.options.label,
    "--output", f.options.output, "--children", "pages,fast-1", "--collector-pid", `${process.pid}`, "--telemetry", f.options.telemetry]);
  const stopCollector = startFixtureCollector(f.options.telemetry, f.options.label);
  t.after(stopCollector);
  const result = await joinFixturePty(pty, args, { ...env,
    PRIVATE_DIR: "/wrong-label", RECEIPT: "/wrong-helper", SERIAL: "wrong-serial" });
  let cleanupFailure = "";
  if (result.status !== 0 && existsSync(`${f.options.output}.failed.json`)) {
    const { ownerId } = JSON.parse(readFileSync(`${f.options.output}.failed.json`));
    const path = join(`${f.options.output}.owner-${ownerId}`, "cleanup.failed.json");
    if (existsSync(path)) {
      const { stage, reason } = JSON.parse(readFileSync(path));
      cleanupFailure = `cleanup ${stage} ${reason}`;
    }
  }
  assert.equal(result.status, 0, `${result.stdout}${result.stderr}${cleanupFailure}`);
  assert.equal(readFileSync(join(directory, "derived.marker"), "utf8"), "derived");
  assert.equal(requireCompletedWorkloads(f.options.output, f.options.label, f.options.serial).childReceipts.length, 3);
  assert.equal(readFileSync(reportPath, "utf8"), privateReceipt, "owner consumes the original receipt without rewriting it");
  stopCollector();
  }
});

test("7V4Dk3 negative preflight publishes a receipt but must stop before owner launch", async t => {
  for (const guarded of [false, true]) {
    const f = fixture(t);
    const directory = join(f.directory, f.options.label);
    mkdirSync(directory, { mode: 0o700 });
    f.options.output = join(directory, "workloads.json");
    f.options.mode = "owner-script";
    f.options.command = [];
    // Correct built-in cleanup argv does not make arbitrary shell redirection
    // part of the fixed body contract. A receipt exists for failure as well.
    writeFileSync(join(directory, "traffic-workload.sh"), 'set -u\n' +
      'node "$RECEIPT" cleanup --serial "$SERIAL" >"$PRIVATE_DIR/cleanup.stdout" 2>"$PRIVATE_DIR/cleanup.stderr"\n', { mode: 0o600 });
    const preflight = spawnSync("sh", ["-c", 'umask 077\nnode "$RECEIPT" script-preflight --label "$LABEL" --output "$OUTPUT" ' +
      '>"$PRIVATE_DIR/script-preflight.stdout.json" 2>"$PRIVATE_DIR/script-preflight.stderr"' +
      (guarded ? ' || exit 2\n' : '\n') + 'printf attempted >"$PRIVATE_DIR/owner-attempt.marker"\n'],
      { encoding: "utf8", timeout: 3000, env: { ...fixtureNodeEnv(f.directory), RECEIPT: script, LABEL: f.options.label,
        OUTPUT: f.options.output, PRIVATE_DIR: directory } });
    assert.equal(preflight.status, guarded ? 2 : 0);
    assert.equal(existsSync(join(directory, "owner-attempt.marker")), !guarded);
    const reportPath = `${f.options.output}.script-preflight.json`;
    const original = readFileSync(reportPath, "utf8");
    const report = JSON.parse(original);
    assert.equal(report.schema, 1);
    assert.equal(report.eligible, false);
    assert.equal(report.reason, "exact-final-cleanup-serial-required");
    assert.equal(Object.hasOwn(report, "proof"), false);
    assert.equal(JSON.parse(readFileSync(join(directory, "script-preflight.stdout.json"))).eligible, false);
    f.deps.isLive = () => assert.fail("failed producer cannot reach collector validation");
    await assert.rejects(f.run(() => assert.fail("failed producer cannot launch workload")), /passing-script-preflight-required/);
    assert.equal(readFileSync(reportPath, "utf8"), original);
    assert.equal(f.ownerPath, undefined);
    assert.equal(existsSync(f.options.output), false);
  }
});

// Run a real cleanup receipt with a synthetic clock and a fake browser process.
// Six observed one-second intervals keep its original collector current. A
// stopped sampler must fail the same cleanup after the successful pidof check.
test("retained cleanup requires continuing samples from the original synthetic collector", async t => {
  for (const sampling of [false, true]) {
    const f = fixture(t);
    let now = 10_000, tick = () => {};
    f.deps.wallNow = () => now;
    const stop = startFixtureCollector(f.options.telemetry, f.options.label, f.deps.wallNow, (callback, ms) => {
      assert.equal(ms, 1000);
      tick = callback;
      return null;
    });
    t.after(stop);
    const inode = statSync(f.options.telemetry).ino;
    const adb = f.deps.adb;
    f.deps.adb = args => {
      const result = adb(args);
      if (args.includes("pidof")) {
        for (let i = 0; i < 6; i++) {
          now += 1000;
          if (sampling) tick();
        }
      }
      return result;
    };
    if (sampling) {
      await f.run();
      const complete = f.check();
      assert.deepEqual(complete.childReceipts.map(r => r.name), ["pages", "fast-1", "cleanup"]);
      assert.equal(complete.childReceipts.at(-1).browserStopped, true);
      assert.equal(complete.collector.inode, inode);
      assert.equal(complete.collector.firstSampleHostTimeUnixMs, 8000);
    } else {
      await assert.rejects(f.run(), /collector-fresh-sample-required/);
      const failed = JSON.parse(readFileSync(join(dirname(f.ownerPath), "cleanup.failed.json")));
      assert.equal(failed.stage, "child-postconditions");
      assert.equal(failed.reason, "collector-fresh-sample-required");
      assert.equal(existsSync(join(dirname(f.ownerPath), "cleanup.complete.json")), false);
      assert.equal(existsSync(f.options.output), false);
    }
    assert.equal(statSync(f.options.telemetry).ino, inode);
    assert.equal(f.calls.length, 2);
  }
});

test("cleanup must stop the correct browser and prove its process absent", async (t) => {
  for (const result of [{ status: 0, stdout: "123", stderr: "" }, { status: 1, stdout: "", stderr: "adb error" },
    { status: null, stdout: "", stderr: "", signal: "SIGTERM" }]) {
    const f = fixture(t);
    f.deps.adb = (args) => args.includes("pidof") ? result : { status: 0 };
    await assert.rejects(f.run(), /browser-cleanup-not-verified/);
    assert.equal(existsSync(f.options.output), false);
  }
  const f = fixture(t);
  await assert.rejects(f.run(async () => { await f.child("pages"); await f.child("fast-1"); await f.cleanup("wrong-device"); }),
    /matching-browser-cleanup-serial-required/);
});

test("gy8htp: no workload may start before a live collector has a fresh eligible sample", async (t) => {
  for (const mutate of [
    (f) => { f.collectorLive = false; },
    (f) => { writeFileSync(f.options.telemetry, ""); },
    (f) => { telemetry(f.options.telemetry, f.options.label, 4000); },
    (f) => { telemetry(f.options.telemetry, "wrong-label"); },
    (f) => { const r = telemetry(f.options.telemetry, f.options.label); r.at(-1).eligibility.eligible = false;
      writeFileSync(f.options.telemetry, r.map(JSON.stringify).join("\n") + "\n"); },
  ]) {
    const f = fixture(t); mutate(f); let ran = false;
    await assert.rejects(f.run(async () => { ran = true; }));
    assert.equal(ran, false);
    assert.equal(existsSync(f.options.output), false);
  }
});

test("collector death or restart during a child invalidates the owner", async (t) => {
  for (const change of [
    (f) => { f.collectorLive = false; },
    (f) => { telemetry(f.options.telemetry, f.options.label, 10_000, 9000); },
  ]) {
    const f = fixture(t); f.childRun = async () => { change(f); return closed(); };
    await assert.rejects(f.run());
    assert.equal(existsSync(f.options.output), false);
  }
});

test("active coverage rejects a late collector even when its five quiet minutes are perfect", (t) => {
  const f = fixture(t);
  const rows = telemetry(f.options.telemetry, f.options.label, 350_000, 50_000);
  assert.equal(evaluateWorkloadCoverage(rows, 50_000, 350_000, f.options.label).eligible, true);
  assert.equal(evaluateWorkloadCoverage(rows, 1000, 350_000, f.options.label).eligible, false);
  const gap = rows.filter((r) => r.type !== "sample" || r.startTimeUnixMs < 60_000 || r.startTimeUnixMs > 70_000);
  assert.equal(evaluateWorkloadCoverage(gap, 50_000, 350_000, f.options.label).eligible, false);
});

test("terminated collector cannot pass the final live check", async (t) => {
  const f = fixture(t); await f.run();
  f.collectorLive = false;
  assert.throws(() => f.check(), /collector-owner-not-live/);
});

test("real nonretained CLI rejects before command/collector access or artifact creation", (t) => {
  const f = fixture(t); const marker = join(f.directory, "must-not-start");
  const result = spawnSync(process.execPath, [script, "owner", "--serial", f.options.serial, "--label", f.options.label,
    "--output", f.options.output, "--children", "pages", "--collector-pid", "1", "--telemetry", "missing-telemetry",
    "--", process.execPath, "-e", `require('node:fs').writeFileSync(${JSON.stringify(marker)},'started')`],
  { encoding: "utf8", timeout: 3000 });
  assert.equal(result.status, 2); assert.equal(result.stdout, "");
  assert.equal(result.stderr, "workload receipt failed: retained-workload-foreground-pty-required\n");
  assert.equal(existsSync(marker), false);
  assert.deepEqual(readdirSync(f.directory), ["telemetry.ndjson"]);
});

for (const invalidCleanup of [false, true]) test(invalidCleanup
  ? "8vdtZ8 real retained PTY reproduces bad cleanup after four successful children and preserves failed terminals"
  : "real retained PTY CLI joins actual children and fake browser cleanup without adb/devices", async t => {
  const f = fixture(t);
  if (invalidCleanup) f.options.children = ["wiki", "fast-1", "fast-2", "fast-3"];
  writeFileSync(join(f.directory, "adb"), `#!${process.execPath}\n` +
    `const assert=require('node:assert/strict'),a=process.argv.slice(2);assert.deepEqual(a.slice(0,3),['-s','fake-device','shell']);` +
    `assert.equal(a.at(-1),'com.android.chrome');if(a[3]==='pidof')process.exitCode=1;else assert.equal(a[3],'am');\n`, { mode: 0o700 });
  const ownerScript = join(f.directory, "owner.mjs");
  const cleanupArgs = invalidCleanup ? ["cleanup", "--", "adb", "-s", "fake-device", "shell", "am", "force-stop", "com.android.chrome"]
    : ["cleanup", "--serial", "fake-device"];
  writeFileSync(ownerScript, `import {spawnSync} from 'node:child_process';\n` +
    `for(const name of ${JSON.stringify(f.options.children)}){const r=spawnSync(${JSON.stringify(process.execPath)},[${JSON.stringify(script)},'child','--name',name,'--',${JSON.stringify(process.execPath)},'-e','process.exit(0)'],{stdio:'inherit'});if(r.status!==0)process.exit(r.status??2);}\n` +
    `const r=spawnSync(${JSON.stringify(process.execPath)},[${JSON.stringify(script)},...${JSON.stringify(cleanupArgs)}],{stdio:'inherit'});process.exitCode=r.status??2;\n`);
  const [pty, args] = retainedPty([process.execPath, script, "owner", "--serial", f.options.serial, "--label", f.options.label,
    "--output", f.options.output, "--children", f.options.children.join(","), "--collector-pid", `${process.pid}`,
    "--telemetry", f.options.telemetry, "--", process.execPath, ownerScript]);
  t.after(startFixtureCollector(f.options.telemetry, f.options.label));
  const result = await joinFixturePty(pty, args, { ...process.env, PATH: `${f.directory}:${process.env.PATH}` });
  assert.equal(result.status, invalidCleanup ? 2 : 0, `${result.stdout}${result.stderr}`);
  if (invalidCleanup) {
    const failed = JSON.parse(readFileSync(`${f.options.output}.failed.json`));
    assert.equal(failed.reason, "owner-command-failed");
    assert.equal(failed.result.exitCode, 2);
    assert.equal(failed.result.joined, true);
    const ownerDirectory = `${f.options.output}.owner-${failed.ownerId}`;
    assert.equal(JSON.parse(readFileSync(join(ownerDirectory, "cleanup.failed.json"))).reason, "explicit-owner-child-command-or-cleanup-required");
    assert.equal(existsSync(join(ownerDirectory, "cleanup.started.json")), false);
    for (const name of f.options.children) assert.equal(JSON.parse(readFileSync(join(ownerDirectory, `${name}.complete.json`))).exitCode, 0);
    assert.equal(existsSync(f.options.output), false);
    return;
  }
  assert.doesNotMatch(`${result.stdout}${result.stderr}`, /workload receipt failed/);
  const receipt = requireCompletedWorkloads(f.options.output, f.options.label, f.options.serial);
  assert.equal(receipt.childReceipts.length, 3);
  assert.equal(receipt.retainedOwner.foreground.inputTTY, true);
  assert.equal(receipt.retainedOwner.foreground.outputTTY, true);
  assert.equal(receipt.retainedOwner.foreground.processGroup, receipt.retainedOwner.foreground.foregroundGroup);
  assert.ok(receipt.childReceipts.every((r) => r.wrapperPid !== process.pid));
});

test("real retained owner interruption never publishes a terminal success receipt", { timeout: 10_000 }, async (t) => {
  const f = fixture(t);
  t.after(startFixtureCollector(f.options.telemetry, f.options.label));
  const [pty, args] = retainedPty([process.execPath, script, "owner", "--serial", f.options.serial, "--label", f.options.label,
    "--output", f.options.output, "--children", "pages", "--collector-pid", `${process.pid}`,
    "--telemetry", f.options.telemetry, "--", process.execPath, "-e", "process.stdout.write('probe-ready\\n');setInterval(()=>{},1000)"]);
  const child = spawn(pty, args, { stdio: ["ignore", "pipe", "pipe"] });
  t.after(() => { if (child.exitCode === null && child.signalCode === null) child.kill("SIGTERM"); });
  const terminal = new Promise((resolve) => child.once("close", (code) => resolve(code)));
  let output = "";
  await Promise.race([terminal.then(() => assert.fail(`PTY owner exited before probe readiness: ${output}`)),
    new Promise((resolve) => child.stdout.on("data", (chunk) => { output += chunk; if (output.includes("probe-ready")) resolve(); }))]);
  const ownerDirectory = readdirSync(f.directory).find(name => name.startsWith("workloads.json.owner-"));
  const owner = JSON.parse(readFileSync(join(f.directory, ownerDirectory, "owner.json"), "utf8"));
  process.kill(owner.ownerPid, "SIGTERM");
  assert.equal(await terminal, 2);
  assert.equal(existsSync(f.options.output), false);
  assert.match(output, /owner-not-joined-or-interrupted/);
  const failed = JSON.parse(readFileSync(`${f.options.output}.failed.json`));
  assert.equal(failed.state, "failed");
  assert.equal(failed.result.signal, "SIGTERM");
  assert.equal(failed.result.interrupted, true);
});

// This composes the actual workload ownership/child executor with synthetic
// cold command/copy boundaries. The command transaction has its own fixture;
// no Android/JNI behavior is inferred from this host-only composition.
function ioLoopBoundaryFixture(t, f) {
  const directory = join(f.directory, "instrumentation");
  mkdirSync(directory, { mode: 0o700 });
  const ownerPath = join(directory, "owner.json");
  const owner = { ownerId: "22222222-2222-4222-8222-222222222222", launchId: "a".repeat(32),
    buildId: "fixture", serialHash: createHash("sha256").update(f.options.serial).digest("hex"),
    ioLoopDiagnostic: true, qualificationEligible: false };
  const ready = { ownerId: owner.ownerId, launchId: owner.launchId, buildId: owner.buildId, serialHash: owner.serialHash,
    ioLoopDiagnostic: true, qualificationEligible: false, targetSessionId: "11111111-1111-4111-8111-111111111111", targetPid: 1234 };
  writeFileSync(ownerPath, JSON.stringify(owner), { mode: 0o600 });
  writeFileSync(ownerPath + ".ready.json", JSON.stringify(ready), { mode: 0o600 });
  let host = 9007199254740993n, elapsed = 0n;
  const h = { calls: [], failEdge: null, mutate: null,
    dependencies: { childDependencies: { ...f.deps, run: (...args) => f.childRun(...args) },
      monotonicNanos: () => host++,
      command: async (options, dependencies) => {
        const edge = options.label.endsWith("-before") ? "before" : "after";
        h.calls.push(edge);
        if (h.failEdge === edge) throw Error("synthetic command unavailable");
        const wire = diagnosticIdentity(owner.ownerId, options.verb, options.label, options["command-id"]);
        const initial = { sessionId: owner.ownerId, pid: ready.targetPid, state: "ready", commandId: "0",
          elapsedMs: 1, connected: true, tunnelStarted: true, provideEnabled: false, transportMode: "h1" };
        const receipt = { schema: 2, type: "physical-diagnostic-command", eligible: true, qualificationEligible: false,
          verb: options.verb, label: options.label, commandId: options["command-id"], wire,
          initial, status: { ...initial, state: "complete", commandId: wire.commandId, phase: options.verb + "-" + wire.label, elapsedMs: 2 },
          clockBracket: { source: "host-hrtime-v1", beforeNs: dependencies.monotonicNanos().toString(), afterNs: dependencies.monotonicNanos().toString() } };
        writeFileSync(options.output, JSON.stringify(receipt), { mode: 0o600, flag: "wx" });
        return receipt;
      },
      copy: options => {
        const clock = { schema: 1, qualificationEligible: false, sessionId: ready.targetSessionId,
          buildId: owner.buildId, pid: ready.targetPid, origin_unix_ns: "1792000000000000000",
          wall_unix_ns: "1792000000000000001", elapsed_ns: (++elapsed).toString() };
        h.mutate?.(clock);
        writeFileSync(options.output, JSON.stringify(clock), { mode: 0o600, flag: "wx" });
      },
    },
    run: name => runIoLoopFastBoundary({ serial: f.options.serial, instrumentationOwner: ownerPath,
      ownerPath: f.ownerPath, name, timeoutMs: 95000, command: ["fake-fast", "--unchanged-arg"] }, h.dependencies),
  };
  return h;
}

test("native-loop Fast1 through Fast3 wrap actual ordered children with exactly six cold anchors", async (t) => {
  const f = fixture(t);
  f.options.children = ["fast-1", "fast-2", "fast-3"];
  const h = ioLoopBoundaryFixture(t, f), reports = [];
  f.childRun = async (command, _env, limits) => {
    assert.deepEqual(command, ["fake-fast", "--unchanged-arg"]);
    assert.equal(limits.timeoutMs, 95000);
    return closed();
  };
  await f.run(async () => {
    for (const name of f.options.children) reports.push(await h.run(name));
    await f.cleanup();
  });
  assert.deepEqual(h.calls, ["before", "after", "before", "after", "before", "after"]);
  for (const report of reports) {
    assert.equal(report.complete, true);
    assert.equal(report.qualificationEligible, false);
    assert.equal(report.exitCode, 0);
    assert.equal(report.clockSource, "same-process-host-hrtime-v1");
    assert.notEqual(report.before.device.sessionId, report.instrumentationOwnerId, "device receipt and host command namespaces are distinct");
    assert.ok(BigInt(report.before.host.afterNs) <= BigInt(report.child.startedHostMonotonicNs));
    assert.ok(BigInt(report.child.completedHostMonotonicNs) <= BigInt(report.after.host.beforeNs));
    assert.match(report.childSha256, /^[a-f0-9]{64}$/);
  }
  assert.equal(f.check().childReceipts.length, 4, "ordinary cleanup remains a separate owned child");
});

test("native-loop boundary failure or joined failed traffic remains failed without retry or overlapping post-anchor", async (t) => {
  for (const kind of ["before", "after", "unjoined-child", "nonzero-child", "wrong-device-clock"]) {
    const f = fixture(t); f.options.children = ["fast-1"];
    const h = ioLoopBoundaryFixture(t, f);
    if (kind === "before" || kind === "after") h.failEdge = kind;
    if (kind === "unjoined-child") f.childRun = async () => ({ ...closed(), closed: false });
    if (kind === "nonzero-child") f.childRun = async () => closed(500, 7);
    if (kind === "wrong-device-clock") h.mutate = clock => { clock.sessionId = "33333333-3333-4333-8333-333333333333"; };
    let report;
    await assert.rejects(f.run(async () => {
      report = await h.run("fast-1");
      assert.notEqual(report.exitCode, 0);
      throw Error("diagnostic-boundary-failed");
    }), /diagnostic-boundary-failed/);
    assert.equal(report.complete, kind === "nonzero-child", "completed nonzero traffic is not relabeled successful");
    assert.equal(report.exitCode, kind === "nonzero-child" ? 7 : 2);
    assert.equal(report.qualificationEligible, false);
    if (kind === "before" || kind === "unjoined-child" || kind === "wrong-device-clock") assert.deepEqual(h.calls, ["before"]);
    else assert.deepEqual(h.calls, ["before", "after"]);
    assert.equal(existsSync(join(dirname(f.ownerPath), "fast-1.ioloop.json")), true);
    await assert.rejects(h.run("fast-1"), /EEXIST/, "a failed attempt is never replayed into success");
  }
});


// Freshness uses the clock after the complete append-only prefix is read.
function clockRaceFixture(t, records = [fixtureSample(8000, 9000)]) {
  const dir = mkdtempSync(join(tmpdir(), 'collector-real-append-'));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  const path = join(dir, 'telemetry.ndjson');
  writeFileSync(path, [{ type: 'environment', label: 'cell' }, ...records].map(JSON.stringify).join('\n') + '\n', { mode: 0o600 });
  const info = statSync(path);
  return { dir, path, collector: { pid: 900, path, device: info.dev, inode: info.ino, firstSampleHostTimeUnixMs: records[0].startTimeUnixMs } };
}



test('collector clock race: a same-inode append after the initial clock is fresh at the read boundary', t => {
  const f = clockRaceFixture(t); let now = 10000; let appended = false;
  const dependencies = { wallNow: () => now, isLive: () => {
    if (!appended) { appendFileSync(f.path, JSON.stringify(fixtureSample(9000, 10001)) + '\n'); now = 10002; appended = true; }
    return true;
  } };
  assert.equal(requireLiveCollector(f.collector, 'cell', 8000, dependencies).inode, f.collector.inode);
  assert.equal(statSync(f.path).ino, f.collector.inode);
});
test('fixed clock observation preserves true future, stale, owner, coverage, restart and regression failures', t => {
  const cases = [
    { name: 'future', records: [fixtureSample(8000, 10003)], reason: /fresh-sample-required/ },
    { name: 'stale', records: [fixtureSample(2000, 3999)], reason: /fresh-sample-required/ },
    { name: 'read-stalls-past-freshness', records: [fixtureSample(8000, 9000)], clock: [10000, 14001], reason: /fresh-sample-required/ },
    { name: 'dead-owner', live: () => false, reason: /owner-not-live/ },
    { name: 'wrong-label', label: 'foreign', reason: /coverage-incomplete/ },
    { name: 'missing-coverage', start: 7000, reason: /coverage-incomplete/ },
    { name: 'restart', change: c => { c.firstSampleHostTimeUnixMs = 7000; }, reason: /restarted-or-truncated/ },
    { name: 'wrong-inode', change: c => { c.inode += 1; }, reason: /file-replaced/ },
    { name: 'clock-regression', clock: [10002, 10000], reason: /host-clock-regressed/ },
    { name: 'lost-owner-after-read', live: (() => { let n = 0; return () => ++n === 1; })(), reason: /owner-not-live/ },
  ];
  for (const c of cases) {
    const f = clockRaceFixture(t, c.records ?? [fixtureSample(8000, 10001)]); c.change?.(f.collector);
    const clock = [...(c.clock ?? [10000, 10002])];
    assert.throws(() => requireLiveCollector(f.collector, c.label ?? 'cell', c.start ?? 8000,
      { wallNow: () => clock.shift(), isLive: c.live ?? (() => true) }), c.reason, c.name);
  }
});



test('collector clock race: real recordChild postconditions retain a joined successful child after same-file append', async t => {
  const f = clockRaceFixture(t); let now = 10000; let post = false; let appended = false; let ownerPath;
  const closedChild = pid => ({ closed: true, pid, exitCode: 0, signal: null, interrupted: false });
  const dependencies = {
    terminal: () => ({ inputTTY: true, outputTTY: true }),
    hostProcess: pid => ({ status: 0, stdout: `${pid} S 700 700 ttys-fixture Mon Sep 21 10:11:12 2026\n` }),
    wallNow: () => now,
    isLive: pid => {
      if (pid === 900 && post && !appended) { appendFileSync(f.path, JSON.stringify(fixtureSample(9000, 10001)) + '\n'); now = 10002; appended = true; }
      return pid === 900;
    },
    adb: args => ({ status: args.includes('pidof') ? 1 : 0, stdout: '', stderr: '' }),
  };
  const receipt = await ownWorkloads({ serial: 'synthetic-device', label: 'cell', output: join(f.dir, 'workloads.json'),
    children: ['wiki'], 'collector-pid': 900, telemetry: f.path, command: ['synthetic-owner-never-spawned'] },
  { ...dependencies, run: async (_command, env) => {
    ownerPath = env.URNETWORK_PERF_WORKLOAD_OWNER;
    await recordChild({ ownerPath, name: 'wiki', command: ['synthetic-child-never-spawned'] },
      { ...dependencies, run: async () => { post = true; return closedChild(500); } });
    await recordChild({ ownerPath, cleanup: true, serial: 'synthetic-device' }, dependencies);
    return closedChild(501);
  } });
  assert.equal(receipt.state, 'complete');
  const child = JSON.parse(readFileSync(join(ownerPath, '..', 'wiki.complete.json'), 'utf8'));
  assert.equal(child.exitCode, 0);
});
