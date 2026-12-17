#!/usr/bin/env node
// The profiled connect storm's report (runner memsteady-storm-peak-profile):
// for every session, the memory brake's own transitions, each capture's Go
// memory classes and device ledger against the connected-idle baseline,
// goroutines by creation site against the baseline, and go tool pprof's
// inuse_space top for each peak capture, alone and diffed against the
// baseline. Reads only the receipt and the files it names; host-only.
import { spawnSync } from "node:child_process";
import { readFileSync, writeFileSync } from "node:fs";
import { isAbsolute } from "node:path";
import { pathToFileURL } from "node:url";

const MIB = 1024 * 1024;

// Frames that start goroutines for others: the creation site is the frame
// they run, not the wrapper.
const WRAPPER_FRAMES = [
  /^github\.com\/urnetwork\/connect\.HandleError(?:WithReturn)?$/,
  /^sync\.\(\*WaitGroup\)\.Go\.func\d+$/,
  /^golang\.org\/x\/sync\/errgroup\.\(\*Group\)\.Go\.func\d+$/,
  /^runtime\.goexit$/,
];

// The memory classes of MemoryClassesJsonForDiag, in the runtime's order.
export const MEMORY_CLASSES = ["heap_objects", "heap_unused", "heap_free", "heap_released", "heap_stacks", "os-stacks",
  "metadata_mspan_inuse", "metadata_mspan_free", "metadata_mcache_inuse", "metadata_mcache_free", "metadata_other",
  "profiling_buckets", "other", "total"];

// The ledger fields the app records (PhysicalLowbarSessionTest.stormPeakCapturer).
export const LEDGER_FIELDS = ["targetBytes", "totalBytes", "dnsBytes", "transferRootBudgetBytes", "transferRootUsedBytes",
  "dialLedgerBudgetBytes", "dialLedgerUsedBytes", "dialLedgerResponseBodyOverflowBytes", "clientTransferUsedBytes",
  "providerTransferUsedBytes", "natBudgetBytes", "natUsedBytes", "packQueueUsedBytes", "platformTransportBudgetBytes",
  "platformTransportUsedBytes", "platformTransportUsedCount", "platformTransportPendingH1Count"];

// The local route's nat the app records in the ledger (PhysicalLocalNatSample): its flows now and at most,
// the ledger's refusals, the flow caps' evictions and the drops while it was not admitted. Counts as counts.
export const LOCAL_NAT_FIELDS = ["flows", "udpFlows", "tcpFlows", "peakFlows", "udpFlowRefusals", "tcpFlowRefusals",
  "icmpFlowRefusals", "packetRefusals", "parentRefusals", "udpEvictions", "tcpEvictions", "unadmittedDrops"];

const mib = (value) => Number.isFinite(value) ? (value / MIB).toFixed(2) : "-";
const signedMib = (value) => Number.isFinite(value) ? `${value >= 0 ? "+" : ""}${(value / MIB).toFixed(2)}` : "-";

/** The function of one debug=1 frame line, without its offset. */
function frameFunction(line) {
  const fields = line.replace(/^#\s+/, "").split(/\t+/).map((field) => field.trim()).filter(Boolean);
  const name = fields.length >= 2 ? fields[1] : fields[0] ?? "";
  return name.replace(/\+0x[0-9a-f]+$/, "");
}

/**
 * The goroutine profile at debug=1 as counts by creation site: each record's
 * outermost frame that is not a wrapper (connect.HandleError and the like).
 */
export function goroutinesByCreationSite(text) {
  if (typeof text !== "string" || !text.startsWith("goroutine profile: total ")) throw new Error("goroutine-profile-required");
  const total = Number(text.slice("goroutine profile: total ".length).split("\n")[0]);
  const sites = new Map();
  let counted = 0;
  for (const record of text.split(/\n\s*\n/)) {
    const lines = record.split("\n").filter((line) => line.trim() !== "");
    const header = lines.findIndex((line) => /^\d+ @/.test(line));
    if (header < 0) continue;
    const count = Number(lines[header].split(" ")[0]);
    const frames = lines.slice(header + 1).filter((line) => /^#\s+0x/.test(line)).map(frameFunction);
    while (frames.length > 1 && WRAPPER_FRAMES.some((pattern) => pattern.test(frames.at(-1)))) frames.pop();
    const site = frames.at(-1) ?? "(no frames)";
    sites.set(site, (sites.get(site) ?? 0) + count);
    counted += count;
  }
  if (!Number.isInteger(total) || counted !== total) throw new Error("goroutine-profile-count-mismatch");
  return { total, sites };
}

/** Sites by their change from the baseline, largest growth first. */
export function goroutineSiteDiff(baseline, peak) {
  const names = new Set([...baseline.sites.keys(), ...peak.sites.keys()]);
  return [...names].map((site) => ({ site, baseline: baseline.sites.get(site) ?? 0, peak: peak.sites.get(site) ?? 0 }))
    .map((row) => ({ ...row, delta: row.peak - row.baseline }))
    .sort((left, right) => right.delta - left.delta || right.peak - left.peak || left.site.localeCompare(right.site));
}

/** go tool pprof's inuse_space top, of one profile or of its change from a base. */
export function pprofTopArgs(profile, base, nodeCount = 30) {
  if (!isAbsolute(profile) || base !== undefined && !isAbsolute(base)) throw new Error("absolute-profile-paths-required");
  return ["tool", "pprof", "-top", "-inuse_space", `-nodecount=${nodeCount}`, "-symbolize=none",
    ...(base === undefined ? [] : [`-diff_base=${base}`]), profile];
}

function runGo(goBinary) {
  return (args) => {
    const result = spawnSync(goBinary, args, { encoding: "utf8", maxBuffer: 16 * MIB, timeout: 120_000 });
    if (result.status !== 0) return `go ${args.slice(0, 2).join(" ")} failed: ${(result.stderr ?? "").trim().split("\n").at(-1)}`;
    return result.stdout.trim();
  };
}

function table(headers, rows) {
  return [`| ${headers.join(" | ")} |`, `| ${headers.map(() => "---").join(" | ")} |`,
    ...rows.map((row) => `| ${row.join(" | ")} |`)].join("\n");
}

const readJson = (path) => JSON.parse(readFileSync(path, "utf8"));

/** Go's runtime total as goRuntimeBytes counts it: total less released. */
function runtimeOf(classes) {
  return Number.isFinite(classes?.total) && Number.isFinite(classes?.heap_released) ? classes.total - classes.heap_released : NaN;
}

/** The storm stream's rows (one JSON object a line), oldest first. */
export function stormRows(text) {
  return text.split("\n").filter((line) => line.trim().startsWith("{")).map((line) => JSON.parse(line))
    .filter((row) => row.type === "storm-sample");
}

/** Where a wall-clock time falls in the stream: seconds from its first row, and the phase label then. */
export function streamPosition(rows, unixMs) {
  if (!rows.length || !Number.isFinite(unixMs)) return { seconds: NaN, phase: "-" };
  let at = rows[0];
  for (const row of rows) {
    if (row.timeUnixMs > unixMs) break;
    at = row;
  }
  return { seconds: (unixMs - rows[0].timeUnixMs) / 1000, phase: at.phase };
}

/** The report of one session row of the receipt. */
export function sessionReport(row, index, dependencies = {}) {
  const pprof = dependencies.pprof ?? runGo(dependencies.go ?? "go");
  const read = dependencies.read ?? ((path) => readFileSync(path, "utf8"));
  const lines = [];
  const cell = row.cell ?? {};
  lines.push(`## Session ${index + 1}: ${cell.memory_profile} ${cell.role} ${cell.underlay} repetition ${cell.pair}`);
  lines.push("");
  lines.push(`state ${row.state}; works every step ${row.app_works_every_step}; peak goRuntimeBytes ${mib(row.peak_go_runtime_bytes)} MiB; ` +
    `over the ${mib(row.go_runtime_limit_bytes)} MiB gate ${((row.over_limit_duration_ms ?? 0) / 1000).toFixed(1)} s`);
  for (const failure of row.step_failures ?? []) lines.push(`- step failure: ${failure}`);
  lines.push("");

  const brake = row.memory_brake;
  lines.push("### Memory brake (the sdk's own record)");
  lines.push("");
  if (!brake || brake.enabled !== true) {
    lines.push("no brake reported");
  } else {
    lines.push(`state ${brake.state}; engaged ${brake.engage_count}, restore steps ${brake.restore_step_count}, ` +
      `released ${brake.release_count}; engage at ${mib(brake.engage_bytes)} MiB, release at ${mib(brake.release_bytes)} MiB; ` +
      `root ${mib(brake.root_bytes)} of ${mib(brake.root_full_bytes)} MiB` +
      (brake.dropped_event_count > 0 ? `; ${brake.dropped_event_count} earliest transitions not kept` : ""));
    lines.push("");
    let rows = [];
    try { rows = row.storm_samples ? stormRows(read(row.storm_samples)) : []; } catch { rows = []; }
    lines.push(table(["#", "transition", "t from stream start (s)", "storm phase", "footprint MiB", "root MiB", "step"],
      (brake.events ?? []).map((event) => {
        const position = streamPosition(rows, event.unix_millis);
        return [event.sequence, event.transition, Number.isFinite(position.seconds) ? position.seconds.toFixed(2) : "-",
          position.phase, mib(event.footprint_bytes), mib(event.root_bytes), event.restore_step || ""];
      })));
  }
  lines.push("");

  const profile = row.peak_profile;
  if (!profile) {
    lines.push("no peak profile in this session");
    return lines.join("\n");
  }
  const captures = [profile.baseline, ...(profile.peaks ?? [])].filter(Boolean);
  const manifests = new Map(captures.map((capture) => [capture.label, JSON.parse(read(capture.manifest.path))]));
  lines.push(`### Captures (threshold ${mib(profile.threshold_bytes)} MiB, heap profile rate ${profile.profile_rate_bytes}, ` +
    `complete ${profile.complete})`);
  lines.push("");
  for (const failure of profile.failures ?? []) lines.push(`- profile failure: ${failure}`);
  lines.push(table(["capture", "phase", "trigger MiB", "before MiB", "after MiB", "brake", "profiling buckets MiB", "failures"],
    captures.map((capture) => {
      const manifest = manifests.get(capture.label);
      return [capture.label, capture.phase, capture.kind === "peak" ? mib(capture.trigger_go_runtime_bytes) : "-",
        mib(capture.before_go_runtime_bytes), mib(capture.after_go_runtime_bytes), capture.brake_state || "-",
        mib(manifest?.before?.memoryClasses?.profiling_buckets), (capture.failures ?? []).length];
    })));
  lines.push("");
  if (!profile.baseline || !profile.peaks?.length) {
    lines.push(profile.baseline ? "no peak capture: the stream never reached the threshold" : "no baseline capture");
    return lines.join("\n");
  }
  const baseline = manifests.get("baseline");
  const peaks = profile.peaks.map((capture) => ({ capture, manifest: manifests.get(capture.label) }));

  lines.push("### Go memory classes at each capture's trigger (MiB; change from the connected-idle baseline)");
  lines.push("");
  const classRows = [...MEMORY_CLASSES, "goRuntimeBytes"].map((name) => {
    const value = (manifest) => name === "goRuntimeBytes" ? runtimeOf(manifest?.before?.memoryClasses) : manifest?.before?.memoryClasses?.[name];
    return [name, mib(value(baseline)), ...peaks.map(({ manifest }) => `${mib(value(manifest))} (${signedMib(value(manifest) - value(baseline))})`)];
  });
  lines.push(table(["class", "baseline", ...peaks.map(({ capture }) => capture.label)], classRows));
  lines.push("");

  lines.push("### Device ledger and allocator (MiB, counts as counts)");
  lines.push("");
  const ledgerRows = LEDGER_FIELDS.map((name) => {
    const value = (manifest) => manifest?.before?.ledger?.[name];
    const show = (number) => name.endsWith("Count") ? (number ?? "-") : mib(number);
    return [name, show(value(baseline)), ...peaks.map(({ manifest }) => show(value(manifest)))];
  });
  for (const name of ["gcSystemBytes", "otherSystemBytes", "mspanInuseBytes", "stackInuseBytes", "heapLiveBytes", "heapGoalBytes"]) {
    ledgerRows.push([name, mib(baseline?.before?.memStats?.[name]), ...peaks.map(({ manifest }) => mib(manifest?.before?.memStats?.[name]))]);
  }
  ledgerRows.push(["goroutines", baseline?.before?.memStats?.goroutines ?? "-",
    ...peaks.map(({ manifest }) => manifest?.before?.memStats?.goroutines ?? "-")]);
  for (const name of LOCAL_NAT_FIELDS) {
    const value = (manifest) => manifest?.before?.ledger?.localNat?.[name] ?? "-";
    ledgerRows.push([`localNat.${name}`, value(baseline), ...peaks.map(({ manifest }) => value(manifest))]);
  }
  lines.push(table(["field", "baseline", ...peaks.map(({ capture }) => capture.label)], ledgerRows));
  lines.push("");

  const baselineSites = goroutinesByCreationSite(read(profile.baseline.goroutine_profile.path));
  for (const { capture } of peaks) {
    const sites = goroutinesByCreationSite(read(capture.goroutine_profile.path));
    lines.push(`### Goroutines by creation site: ${capture.label} (${sites.total}) against the baseline (${baselineSites.total})`);
    lines.push("");
    lines.push(table(["creation site", "baseline", capture.label, "change"],
      goroutineSiteDiff(baselineSites, sites).slice(0, dependencies.siteCount ?? 25)
        .map((site) => [site.site, site.baseline, site.peak, `${site.delta >= 0 ? "+" : ""}${site.delta}`])));
    lines.push("");
    lines.push(`### go tool pprof -top -inuse_space: ${capture.label}`);
    lines.push("");
    lines.push("```");
    lines.push(pprof(pprofTopArgs(capture.heap_profile.path)));
    lines.push("```");
    lines.push("");
    lines.push(`### go tool pprof -top -inuse_space -diff_base baseline: ${capture.label}`);
    lines.push("");
    lines.push("```");
    lines.push(pprof(pprofTopArgs(capture.heap_profile.path, profile.baseline.heap_profile.path)));
    lines.push("```");
    lines.push("");
  }
  return lines.join("\n");
}

/** The whole receipt's report. */
export function stormPeakReport(receipt, dependencies = {}) {
  if (receipt?.type !== "scoped-hosted-h1-memsteady-storm-peak-profile-result") throw new Error("storm-peak-profile-receipt-required");
  const lines = [`# Profiled connect storm: ${receipt.repetitions} repetitions, ${receipt.selected_role} ${receipt.selected_underlay}`, "",
    `state ${receipt.state}; collection complete ${receipt.collection_complete}; profiles complete ${receipt.profiles_complete}; ` +
    `cleanup ${receipt.cleanup_passed}; threshold ${mib(receipt.threshold_bytes)} MiB; heap profile rate ${receipt.profile_rate_bytes}`, ""];
  for (const note of receipt.notes ?? []) lines.push(`- ${note}`);
  for (const failure of receipt.failures ?? []) lines.push(`- receipt failure: ${failure}`);
  lines.push("");
  (receipt.cells ?? []).forEach((row, index) => {
    lines.push(sessionReport(row, index, dependencies));
    lines.push("");
  });
  return lines.join("\n");
}

export function parseArgs(argv) {
  const options = {};
  for (let index = 0; index < argv.length; index += 2) {
    const key = argv[index]?.replace(/^--/, "");
    if (!["receipt", "go", "output"].includes(key) || !argv[index + 1] || Object.hasOwn(options, key)) throw new Error("invalid-report-arguments");
    options[key] = argv[index + 1];
  }
  if (!options.receipt || !isAbsolute(options.receipt) || options.output !== undefined && !isAbsolute(options.output)) {
    throw new Error("absolute-receipt-required");
  }
  return options;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const options = parseArgs(process.argv.slice(2));
    const report = stormPeakReport(readJson(options.receipt), { go: options.go });
    if (options.output) writeFileSync(options.output, `${report}\n`, { mode: 0o600, flag: "wx" });
    else process.stdout.write(`${report}\n`);
  } catch (error) {
    process.stderr.write(`storm peak report failed: ${error.message}\n`);
    process.exitCode = 2;
  }
}
