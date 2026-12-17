import assert from "node:assert/strict";
import { spawn, spawnSync } from "node:child_process";
import { createHash, randomUUID } from "node:crypto";
import { EventEmitter, once } from "node:events";
import { chmodSync, existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, realpathSync, renameSync, rmSync, statSync, symlinkSync, writeFileSync, writeSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { createServer } from "node:net";
import test from "node:test";
import { setTimeout as sleep } from "node:timers/promises";
import { collectNativeInputs, hashNativeInputFile, nativeWriterArguments, nativeWriterSourceHashes, parseArgs, parseJsonStream,
  prepareNativeConsumer, retainNativeConsumer, requireNativeBeforeWriter, requireNativeConsumerLock, requireNativeWriterReceipt, requireVerifiedNativeInputs,
  validateNativeManifest, verifyNativeInputs } from "./physical_native_provenance.mjs";

import { prepareCredentialOwnership } from "./physical_credential_ownership.mjs";
import { runInstrumentationSession } from "./physical_collector_session.mjs";
import { parseArgs as writerArgs, runNativeWriter } from "./physical_native_writer.mjs";
import { fixtureCommandOwner, fixtureCommandDiagnostic, fixtureProcessIsLive, reapFixtureOrphanGroup, runFixtureCommand } from "./physical_test_command_owner.mjs";

const SDK = "github.com/urnetwork/sdk";
const CONNECT = "github.com/urnetwork/connect";
const GLOG = "github.com/golang/glog";
const MOBILE = "golang.org/x/mobile";
const WARP = "github.com/urnetwork/warp";
const sha = value => createHash("sha256").update(value).digest("hex");
const write = (path, data) => { mkdirSync(dirname(path), { recursive: true, mode: 0o700 }); writeFileSync(path, data, { mode: 0o600 }); };
const json = (path, value) => write(path, `${JSON.stringify(value)}\n`);
const rehash = manifest => {
  const { root, buildOwner, buildId, profileRate, inputs } = manifest;
  manifest.inputHash = sha(JSON.stringify({ root, buildOwner, buildId, profileRate, inputs }));
  return manifest;
};

function writerOwnership(before) {
  return { schemaVersion: 1, scope: "launched-process-group", nonce: "00000000-0000-4000-8000-000000000001", ownerPid: 42,
    buildId: before.buildId, buildOwner: before.buildOwner, inputHash: before.inputHash, ready: true,
    ownerClosed: true, ownerExitCode: 0, ownerSignal: null, groupJoined: true, complete: true,
    orphaned: false, escalated: false, failure: null };
}

function fixture(t, prefix = "native-source-contract-") {
  const root = realpathSync(mkdtempSync(join(tmpdir(), prefix)));
  const f = fixtureCommandOwner(t, root);
  const cwd = join(root, "sdk/build"); const privateDir = join(root, "private");
  mkdirSync(privateDir, { mode: 0o700 });
  const paths = { before: join(privateDir, "before.json"), after: join(privateDir, "after.json"), output: join(privateDir, "proof.json"),
    "writer-receipt": join(privateDir, "writer.json") };
  const main = { Path: `${SDK}/build`, Main: true, Dir: cwd, GoMod: join(cwd, "go.mod") };
  const local = (Path, name, target) => ({ Path, Version: "v0.0.1", Dir: join(root, name), GoMod: join(root, name, "go.mod"),
    Replace: { Path: target, Dir: join(root, name), GoMod: join(root, name, "go.mod") } });
  const modules = [main, local(SDK, "sdk", ".."), local(CONNECT, "connect", "../../connect"), local(GLOG, "glog", "../../glog"),
    { Path: MOBILE, Version: "v0.0.1", Dir: join(root, "mobile"), GoMod: join(root, "mobile/go.mod") }];
  for (const module of modules) {
    write(module.GoMod, `module ${module.Path}\n`);
    if (module.Path !== GLOG) write(join(module.Dir, "go.sum"), "fixture module checksum\n");
  }
  write(join(cwd, "Makefile"), "GOMOBILE_VERSION ?= v0.0.0-fixture\nCHECKSEC_VERSION ?= v3.1.0\n_build_android:\n export GOEXPERIMENT=greenteagc\n gomobile bind -target android/arm64,android/arm,android/amd64 -tags sdk_mobile_bind -androidapi 24\nbuild_ios:\n");
  for (const path of [join(cwd, "sdk-android-output-lock.sh"), join(cwd, "gomobile-bind-retry.sh"), join(root, "sdk/build-android.sh"),
    join(root, "android/app/app/build.gradle")]) write(path, "build contract fixture\n");
  const tools = join(root, "tools");
  for (const name of ["go", "gomobile", "gobind", "checksec", "compile", "link", "asm", "cgo"]) write(join(tools, name), `tool ${name}`);
  write(join(cwd, "main.go"), "package main\n");
  write(join(cwd, "cmd/mobileexports/main.go"), "package main\n");
  for (const [directory, name] of [["sdk", "sdk.go"], ["connect", "connect.go"], ["glog", "glog.go"], ["std", "std.go"]]) {
    write(join(root, directory, name), "package fixture\n");
  }
  write(join(root, "connect/res/policy.bin"), "fixture embedded bytes");
  write(join(root, "sdk/callback.h"), "/* fixture native header */");
  for (const name of ["bind/seq.go.support", "bind/java/Seq.java", "bind/java/seq_android.c.support", "bind/java/seq_android.go.support",
    "bind/java/seq_android.h", "bind/seq/ref.go", "bind/java/java.go"]) write(join(root, "mobile", name), "fixture bridge input\n");
  for (const abi of ["arm64", "arm", "amd64"]) write(join(root, `sdk/native_${abi}.go`), "package fixture\n");
  write(join(cwd, "android/.build-owner"), "fixture-owner\n");
  const hostMain = { Path: WARP, Main: true, Dir: join(root, "warp"), GoMod: join(root, "warp/go.mod") };
  const hostDependency = { Path: GLOG, Version: "v9.0.0", Dir: join(root, "warp-dep"), GoMod: join(root, "warp-dep/go.mod") };
  for (const module of [hostMain, hostDependency]) write(module.GoMod, "module " + module.Path + "\n");
  write(join(root, "warp/go.sum"), "fixture Warp checksum\n");
  write(join(root, "warp/warpctl/main.go"), "package main\n");
  write(join(root, "warp/warpctl/resource.txt"), "selected embedded Warp resource\n");
  write(join(root, "warp-dep/log.go"), "package glog\n");
  for (const hostOS of ["darwin", "linux"]) for (const hostArch of ["amd64", "arm64"]) {
    const path = join(root, "warp/warpctl/build", hostOS, hostArch, "warpctl");
    write(path, "fixture arm-local host executable"); chmodSync(path, 0o700);
  }
  const androidSdk = join(root, "android-sdk"); const ndk = join(androidSdk, "ndk/29.0.14206865");
  write(join(root, "android/app/app/build.gradle"), "android {\n ndkVersion = '29.0.14206865'\n}\n");
  write(join(ndk, "source.properties"), "Pkg.Revision = 29.0.14206865\n");
  const objcopy = join(ndk, "toolchains/llvm/prebuilt/fixture/bin/llvm-objcopy");
  write(objcopy, "fixture objcopy and strip"); chmodSync(objcopy, 0o700);
  symlinkSync("llvm-objcopy", join(dirname(objcopy), "llvm-strip"));
  const versionHome = join(root, "version-context");
  json(join(versionHome, "version.json"), { stagedVersion: "fixture-version", stagedVersionCode: 12340 });
  Object.assign(f, { hostOS: "darwin", hostArch: "arm64", hostMain, hostDependency, ndk, androidSdk, versionHome,
    root, cwd, privateDir, paths, modules, commands: [], now: 1000, workspace: "", dirty: true,
    options: { root, phase: "before", "build-owner": "fixture-owner", "build-id": "fixture-build", "profile-rate": "65536" } });
  // Synthetic metadata reports empty GOFLAGS; its CLI children must use that same
  // fixture policy, independently of compiler flags inherited by the test runner.
  f.dependencies = { now: () => f.now++, env: { GOFLAGS: "", PATH: tools, HOME: root, ANDROID_HOME: androidSdk, ANDROID_SDK_ROOT: androidSdk,
      ANDROID_NDK_HOME: ndk, ANDROID_NDK_ROOT: ndk, WARP_VERSION_HOME: versionHome }, toolPath: name => join(tools, name),
    invoke(command, args, settings) {
      f.commands.push({ command, args, cwd: settings.cwd, env: settings.env });
      const result = value => ({ status: 0, stdout: typeof value === "string" ? value : JSON.stringify(value), stderr: "" });
      if (command === join(root, "std/bin/go") && args[0] === "version") {
        assert.deepEqual(args.slice(0, 3), ["version", "-m", "-json"]);
        const name = ["gomobile", "gobind", "checksec"].find(name => args[3] === join(tools, name));
        assert.ok(name, "metadata must describe the exact resolved executable");
        const module = name === "checksec" ? "github.com/slimm609/checksec/v3" : MOBILE;
        return result(f.mobileInfo?.(name) ?? { GoVersion: "go1.fixture",
          Path: name === "checksec" ? module : module + "/cmd/" + name,
          Main: { Path: module, Version: name === "checksec" ? "v3.1.0" : "v0.0.0-fixture", Sum: "h1:fixture" } });
      }
      if (command === "git") {
        const repo = settings.cwd.startsWith(join(root, "sdk")) ? join(root, "sdk") : settings.cwd;
        if (args[1] === "--show-toplevel") return result(repo);
        if (args[1] === "HEAD") return result("1".repeat(40));
        if (args[0] === "status") return result(f.dirty ? " M selected.go\0" : "");
        if (args[0] === "diff") return result(f.dirty ? "fixture selected diff" : "");
        assert.fail("unexpected git operation");
      }
      if (command === join(root, "std/bin/go")) {
        assert.equal(settings.cwd, join(root, "warp/warpctl"));
        command = "go";
      }
      assert.equal(command, "go");
      assert.equal(settings.env.GOPROXY, "off"); assert.equal(settings.env.GOSUMDB, "off");
      assert.equal(settings.env.GOEXPERIMENT, "greenteagc");
      if (settings.cwd === join(root, "warp/warpctl")) {
        assert.equal(settings.env.GOWORK, "off");
        assert.equal(settings.env.GOOS, f.hostOS); assert.equal(settings.env.GOARCH, f.hostArch);
        if (args[0] === "env") return result({ GOMOD: hostMain.GoMod, GOWORK: "off", GOFLAGS: "",
          GOVERSION: "go1.fixture", GOROOT: join(root, "std"), GOTOOLDIR: tools, GOEXPERIMENT: "greenteagc",
          GOOS: f.hostOS, GOARCH: f.hostArch, CGO_ENABLED: "1", CC: "clang", CXX: "clang++",
          CGO_CFLAGS: "-O2 -g", CGO_CPPFLAGS: "", CGO_CXXFLAGS: "-O2 -g", CGO_LDFLAGS: "-O2 -g" });
        if (args[0] === "mod") return result({ Module: { Path: WARP }, Replace: null });
        assert.equal(args[0], "list"); assert.equal(args[1], "-mod=readonly");
        if (args.includes("-m")) return result([hostMain, hostDependency].map(row => JSON.stringify(row)).join("\n"));
        assert.ok(args.includes("-deps")); assert.equal(args.at(-1), ".");
        return result([
          { ImportPath: "runtime", Standard: true, Dir: join(root, "std"), GoFiles: ["std.go"] },
          { ImportPath: WARP + "/warpctl", Dir: settings.cwd, Module: hostMain, GoFiles: ["main.go"], EmbedFiles: ["resource.txt"] },
          { ImportPath: GLOG, Dir: hostDependency.Dir, Module: hostDependency, GoFiles: ["log.go"] },
        ].map(row => JSON.stringify(row)).join("\n"));
      }
      assert.equal(settings.cwd, cwd);
      if (args[0] === "env") return result({ GOMOD: join(cwd, "go.mod"), GOWORK: f.workspace, GOFLAGS: "",
        GOVERSION: "go1.fixture", GOROOT: join(root, "std"), GOTOOLDIR: tools, GOEXPERIMENT: "greenteagc", GOHOSTOS: f.hostOS, GOHOSTARCH: f.hostArch });
      if (args[0] === "work") return result({ Go: "1.fixture", Use: [{ DiskPath: "sdk/build" }], Replace: [] });
      if (args[0] === "mod") return result({ Module: { Path: `${SDK}/build` }, Replace: modules.filter(module => module.Replace).map(module =>
        ({ Old: { Path: module.Path }, New: { Path: module.Replace.Path } })) });
      assert.equal(args[0], "list"); assert.equal(args[1], "-mod=readonly");
      if (args.includes("-m")) return args.includes("all") ? result(modules.map(module => JSON.stringify(module)).join("\n")) : result(main);
      const encode = rows => result(rows.map(row => JSON.stringify(row)).join("\n"));
      if (!args.includes("-deps")) return encode([
        { ImportPath: `${SDK}/build`, Dir: cwd, Module: main, GoFiles: ["main.go"] },
        { ImportPath: `${SDK}/build/cmd/mobileexports`, Dir: join(cwd, "cmd/mobileexports"), Module: main, GoFiles: ["main.go"] },
      ]);
      assert.equal(settings.env.GOOS, "android"); assert.equal(settings.env.CGO_ENABLED, "1");
      assert.ok(args.includes("-tags=sdk_mobile_bind"));
      return encode([
        { ImportPath: "runtime", Standard: true, Dir: join(root, "std"), GoFiles: ["std.go"] },
        { ImportPath: SDK, Dir: modules[1].Dir, Module: modules[1], GoFiles: ["sdk.go", `native_${settings.env.GOARCH}.go`], HFiles: ["callback.h"] },
        { ImportPath: CONNECT, Dir: modules[2].Dir, Module: modules[2], GoFiles: ["connect.go"], EmbedFiles: ["res/policy.bin"] },
        { ImportPath: GLOG, Dir: modules[3].Dir, Module: modules[3], GoFiles: ["glog.go"] },
        { ImportPath: `${MOBILE}/bind/java`, Dir: join(root, "mobile/bind/java"), Module: modules[4], GoFiles: ["java.go"] },
        { ImportPath: `${MOBILE}/bind/seq`, Dir: join(root, "mobile/bind/seq"), Module: modules[4], GoFiles: ["ref.go"] },
      ]);
    },
  };
  f.capture = phase => collectNativeInputs({ ...f.options, phase }, f.dependencies);
  f.pair = () => { json(paths.before, f.capture("before")); json(paths.after, f.capture("after")); };
  f.writerReceipt = (changes = {}) => {
    const before = JSON.parse(readFileSync(paths.before));
    const stdout = join(privateDir, "writer.stdout"); const stderr = join(privateDir, "writer.stderr");
    write(stdout, "fixture writer output\n"); write(stderr, "");
    const receipt = { type: "physical-native-writer", schemaVersion: 1, state: "terminal", eligible: true,
      childStarted: true, childExitCode: 0, signal: null, interrupted: false,
      ownership: writerOwnership(before),
      root, buildId: before.buildId, buildOwner: before.buildOwner, profileRate: before.profileRate, inputHash: before.inputHash,
      before: paths.before, beforeSha256: hashNativeInputFile(paths.before).sha256,
      memoryProfile: "ios-memory-audit-v1", maxWorkers: 1, workingDirectory: join(root, "android/app"),
      arguments: nativeWriterArguments(before.buildId, before.profileRate, "ios-memory-audit-v1", 1),
      sourceHashes: nativeWriterSourceHashes(), startedAtUnixMs: before.capturedAtUnixMs + 1, completedAtUnixMs: before.capturedAtUnixMs + 2,
      stdout: hashNativeInputFile(stdout), stderr: hashNativeInputFile(stderr), ...changes };
    json(paths["writer-receipt"], receipt); return receipt;
  };
  return f;
}

test("native CLI requires complete explicit before/after/build context; metadata is bounded complete JSON", () => {
  for (const args of [[], ["capture"], ["capture", "--root", ""], ["check", "--proof", "proof"],
    ["verify", "--before", "b", "--after", "a", "--output", "o", "--unknown", "x"]]) assert.throws(() => parseArgs(args));
  assert.equal(parseArgs(["check", "--proof", "p", "--build-id", "fixture"]).mode, "check");
  const retained = ["retain-consumer", "--root", "r", "--proof", "p", "--writer-receipt", "w", "--binary-provenance", "b", "--output", "o"];
  assert.equal(parseArgs(retained).mode, "retain-consumer");
  for (let index = 1; index < retained.length; index += 2) {
    assert.throws(() => parseArgs(retained.filter((_, position) => position !== index && position !== index + 1)),
      /explicit-native-manifest-arguments-required/);
  }
  for (const extra of [["--unknown", "x"], ["--proof", "duplicate"]]) {
    assert.throws(() => parseArgs([...retained, ...extra]), /explicit-native-manifest-arguments-required/);
  }
  assert.deepEqual(parseJsonStream('{"brace":"}\\\"{"}\n {"n":1}'), [{ brace: '}"{' }, { n: 1 }]);
  for (const raw of ["", "{} tail", "{", "[]", "not json"]) assert.throws(() => parseJsonStream(raw));
});

test("native writer allowlists Android explicitly without permitting numeric or aliased profile overrides", () => {
  for (const profile of ["android", "ios-memory-audit-v1", "ios-memory-audit-v2", "ios-memory-audit-v3", "ios-memory-audit-v4",
    "ios-memory-audit-v5"]) {
    assert.deepEqual(nativeWriterArguments("fixture-build", 0, profile, 1), [":app:buildSdkAcceptance",
      "--no-daemon", "-Pkotlin.compiler.execution.strategy=in-process", "--max-workers", "1",
      "-PurnetworkAcceptanceBuildId=fixture-build", `-PurnetworkMemoryProfile=${profile}`, "-PurnetworkMemoryProfileRateBytes=0"]);
  }
  for (const profile of [undefined, null, "", "normalAndroid", "67108864", ["android"], "android -PurnetworkMemoryLimitBytes=1",
    "ios-memory-audit-v6"]) {
    assert.throws(() => nativeWriterArguments("fixture-build", 0, profile, 1), /explicit-native-writer-profile-required/);
  }
});

test("Android writer receipt binds its exact argument vector, build owner and attested sources", t => {
  const f = fixture(t);
  f.options["profile-rate"] = "0";
  json(f.paths.before, f.capture("before"));
  const before = JSON.parse(readFileSync(f.paths.before));
  const receipt = f.writerReceipt({ memoryProfile: "android",
    arguments: nativeWriterArguments(before.buildId, before.profileRate, "android", 1) });
  assert.equal(requireNativeWriterReceipt(f.paths, before).memoryProfile, "android");
  for (const changes of [
    { memoryProfile: "ios-memory-audit-v2" },
    { arguments: nativeWriterArguments(before.buildId, before.profileRate, "ios-memory-audit-v2", 1) },
    { arguments: [...receipt.arguments, "-PurnetworkMemoryLimitBytes=67108864"] },
    { sourceHashes: receipt.sourceHashes.map(row => ({ ...row, sha256: "0".repeat(64) })) },
    { buildOwner: "foreign-owner" },
    { buildId: "foreign-build" },
    { memoryProfile: "normalAndroid" },
  ]) {
    json(f.paths["writer-receipt"], { ...receipt, ...changes });
    assert.throws(() => requireNativeWriterReceipt(f.paths, before), /native-writer-(?:receipt-context-mismatch|receipt-required)/);
  }
});

test("native closure records all ABI Go/embed/native inputs and separate module/replacement/dirty hashes", t => {
  const f = fixture(t); const manifest = f.capture("before");
  assert.equal(validateNativeManifest(manifest), true);
  assert.equal(manifest.inputs.workingDirectory, f.cwd);
  assert.deepEqual(manifest.inputs.targets, ["arm64", "arm", "amd64"]);
  assert.equal(manifest.inputs.resolvedModuleGraph.length, 3);
  assert.ok(manifest.inputs.codeInputs.some(file => file.kind === "embed" && file.module === CONNECT));
  assert.ok(manifest.inputs.codeInputs.some(file => file.kind === "native" && file.module === SDK));
  assert.equal(manifest.inputs.moduleInputs.filter(file => file.kind === "go.mod").length, 5);
  assert.equal(manifest.inputs.bridgeInputs.length, 5, "generated binding support is independent of SDK GoFiles");
  assert.equal(manifest.inputs.moduleInputs.find(file => file.module === GLOG && file.kind === "go.sum").present, false);
  assert.equal(manifest.inputs.modules.find(module => module.path === SDK).replacement.path, "..");
  assert.equal(manifest.inputs.modules.find(module => module.path === `${SDK}/build`).main, true);
  assert.equal(manifest.inputs.repositories.length, 4);
  assert.ok(manifest.inputs.repositories.every(repo => repo.dirty && /^[a-f0-9]{64}$/.test(repo.dirtyInputHash)));
  assert.equal(manifest.inputs.workspace.mode, "none");
  assert.equal(JSON.stringify(manifest).includes("fixture selected diff"), false, "only hashes, never diff content");
  assert.equal(f.capture("after").inputHash, manifest.inputHash, "time and phase are not inputs");
});

test("MjXnWF: recomputing summary SHA cannot hide omitted Go/module/replacement/tool fields", t => {
  const f = fixture(t); const original = f.capture("before");
  const corruptions = [
    m => delete m.inputs.codeInputs, m => delete m.inputs.moduleInputs, m => delete m.inputs.workspace,
    m => delete m.inputs.resolvedModuleGraph, m => { m.inputs.resolvedModuleGraph[0].modules.pop(); },
    m => delete m.inputs.mainResolution.Replace, m => delete m.inputs.repositories[0].dirtyInputHash,
    m => delete m.inputs.modules[0].replacement, m => delete m.inputs.goEnvironment.GOWORK,
    m => { m.inputs.tools.pop(); }, m => { m.inputs.buildInputs.pop(); }, m => { m.inputs.bridgeInputs.pop(); },
    m => { m.inputs.buildInputs = m.inputs.buildInputs.filter(file => !file.path.endsWith("/physical_artifact_directory.mjs")); },
    m => { m.inputs.repositories = m.inputs.repositories.slice(1); },
    m => { m.inputs.moduleInputs = m.inputs.moduleInputs.filter(file => file.kind !== "go.sum"); },
    m => { m.inputs.moduleInputs = m.inputs.moduleInputs.filter(file => file.module !== CONNECT); },
    m => { m.inputs.codeInputs = m.inputs.codeInputs.filter(file => file.kind !== "embed"); },
    m => { m.inputs.packageSelections.pop(); }, m => { m.inputs.buildPackages.pop(); },
  ];
  for (const mutate of corruptions) {
    const manifest = structuredClone(original); mutate(manifest); rehash(manifest);
    assert.throws(() => validateNativeManifest(manifest), undefined, String(mutate));
  }
});

test("active/off workspace and explicit absent go.work.sum are recorded; resolution drift changes fingerprint", t => {
  const f = fixture(t); const none = f.capture("before").inputHash;
  f.workspace = "off"; assert.notEqual(f.capture("after").inputHash, none);
  f.workspace = join(f.root, "go.work"); write(f.workspace, "go 1.fixture\nuse ./sdk/build\n");
  const active = f.capture("before"); assert.equal(active.inputs.workspace.sum.present, false);
  write(`${f.workspace}.sum`, "fixture sum\n"); assert.notEqual(f.capture("after").inputHash, active.inputHash);
  const broken = structuredClone(active); delete broken.inputs.workspace.sum; rehash(broken);
  assert.throws(() => validateNativeManifest(broken), /workspace-inputs-missing/);
});

test("each native source/module/local replacement/embed/host build input drift rejects the before-after pair", t => {
  for (const name of ["sdk/sdk.go", "connect/connect.go", "glog/glog.go", "sdk/build/go.mod", "sdk/build/go.sum", "sdk/go.sum",
    "connect/go.mod", "connect/res/policy.bin", "sdk/build/cmd/mobileexports/main.go", "sdk/native_arm.go",
    "mobile/bind/seq.go.support", "mobile/bind/seq/ref.go"]) {
    const f = fixture(t); json(f.paths.before, f.capture("before"));
    const path = join(f.root, name); write(path, `${readFileSync(path, "utf8")}changed\n`);
    json(f.paths.after, f.capture("after"));
    assert.throws(() => verifyNativeInputs(f.paths, f.dependencies), /native-inputs-changed-across-build/, name);
    assert.equal(existsSync(f.paths.output), false);
  }
});

test("unselected tests and generated binary output do not masquerade as native source drift", t => {
  const f = fixture(t); const before = f.capture("before");
  write(join(f.root, "connect/new_test.go"), "package fixture\n");
  write(join(f.cwd, "android/URnetworkSdk.aar"), "fake binary, separately attested");
  assert.equal(f.capture("after").inputHash, before.inputHash);
});

test("verification binds private manifests, source state, build ID and published native owner; rechecks before launch", t => {
  const f = fixture(t); f.pair();
  const result = verifyNativeInputs(f.paths, f.dependencies);
  assert.equal(result.eligible, true); assert.equal(statSync(f.paths.output).mode & 0o777, 0o600);
  assert.deepEqual(requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies), {
    buildId: "fixture-build", buildOwner: "fixture-owner", inputHash: result.inputHash,
  });
  assert.throws(() => requireVerifiedNativeInputs(f.paths.output, "different-build", f.dependencies), /verified-native-input-proof-required/);
  write(join(f.cwd, "android/.build-owner"), "different-owner\n");
  assert.throws(() => requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies), /native-build-owner-mismatch/);
  write(join(f.cwd, "android/.build-owner"), "fixture-owner\n");
  write(join(f.root, "connect/connect.go"), "package changed\n");
  assert.throws(() => requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies), /native-inputs-changed-after-build/);
});

test("public/tampered manifests, missing module input, failed metadata and unsupported flags fail closed without raw diagnostics", t => {
  const f = fixture(t); f.pair(); chmodSync(f.paths.before, 0o644);
  assert.throws(() => verifyNativeInputs(f.paths, f.dependencies), /private-native-manifest-required/);
  chmodSync(f.paths.before, 0o600); verifyNativeInputs(f.paths, f.dependencies);
  const after = JSON.parse(readFileSync(f.paths.after)); after.capturedAtUnixMs++; json(f.paths.after, after);
  assert.throws(() => requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies), /native-input-proof-replaced/);
  assert.throws(() => collectNativeInputs(f.options, { ...f.dependencies, env: { GOFLAGS: "-overlay=anything" } }), /unsupported-native-goflags/);
  assert.throws(() => collectNativeInputs(f.options, { ...f.dependencies, invoke: () => ({ status: 2, stdout: "", stderr: "private-value" }) }),
    /^Error: native-metadata-command-failed$/);
  rmSync(join(f.root, "connect/go.mod")); assert.throws(() => f.capture("before"));
});

test("real CLI rejects an incomplete private proof before any tool/device access and prints no private input", async t => {
  const f = fixture(t); json(f.paths.output, { privateValue: "do-not-output", eligible: true });
  const result = await runFixtureCommand(f, process.execPath, [new URL("./physical_native_provenance.mjs", import.meta.url).pathname,
    "check", "--proof", f.paths.output, "--build-id", "fixture-build"], { encoding: "utf8", timeout: 3000 });
  assert.equal(result.status, 2); assert.equal(result.stdout, "");
  assert.equal(result.stderr, "native input provenance failed: verified-native-input-proof-required\n");
});

test("CXAusf: consumer preparation always captures after then verifies proof inside the held output lock", t => {
  const f = fixture(t); json(f.paths.before, f.capture("before")); f.writerReceipt();
  const events = [];
  const result = prepareNativeConsumer({ ...f.paths, root: f.root }, { ...f.dependencies, consumerLock: root => {
    assert.equal(root, f.root);
    events.push({ after: existsSync(f.paths.after), proof: existsSync(f.paths.output) });
  } });
  assert.deepEqual(events, [{ after: false, proof: false }, { after: false, proof: false }, { after: true, proof: false }]);
  assert.equal(result.eligible, true); assert.equal(result.buildId, "fixture-build");
  const after = JSON.parse(readFileSync(f.paths.after)); const proof = JSON.parse(readFileSync(f.paths.output));
  assert.equal(after.phase, "after"); assert.equal(proof.afterSha256, sha(readFileSync(f.paths.after)));
  assert.equal(requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies).inputHash, result.inputHash);
  assert.equal(statSync(f.paths.after).mode & 0o777, 0o600); assert.equal(statSync(f.paths.output).mode & 0o777, 0o600);
});

test("consumer preparation rejects missing before, capture failure, source drift, stale owner and lost lock without a proof", t => {
  for (const kind of ["before", "capture", "source", "owner", "lock-start", "lock-before-after", "lock-before-proof"]) {
    const f = fixture(t); json(f.paths.before, f.capture("before")); f.writerReceipt();
    if (kind === "before") rmSync(f.paths.before);
    if (kind === "source") write(join(f.root, "connect/connect.go"), "package changed\n");
    if (kind === "owner") write(join(f.cwd, "android/.build-owner"), "different-owner\n");
    let checks = 0;
    const dependencies = { ...f.dependencies, consumerLock: () => {
      checks++;
      if (checks === ({ "lock-start": 1, "lock-before-after": 2, "lock-before-proof": 3 })[kind]) throw Error("fixture-lock-lost");
    } };
    if (kind === "capture") dependencies.invoke = () => ({ status: 2, stdout: "", stderr: "private-input-must-not-leak" });
    assert.throws(() => prepareNativeConsumer({ ...f.paths, root: f.root }, dependencies), undefined, kind);
    assert.equal(existsSync(f.paths.output), false, kind);
    if (["before", "capture", "lock-start", "lock-before-after"].includes(kind)) assert.equal(existsSync(f.paths.after), false, kind);
  }
});

test("consumer preparation never adopts existing after/proof files or another root/artifact directory", t => {
  for (const kind of ["after", "output", "same", "root", "directory"]) {
    const f = fixture(t); json(f.paths.before, f.capture("before")); f.writerReceipt();
    const options = { ...f.paths, root: f.root };
    if (["after", "output"].includes(kind)) write(f.paths[kind], "prior evidence\n");
    if (kind === "same") options.after = options.before;
    if (kind === "root") options.root = f.cwd;
    if (kind === "directory") options.after = join(f.root, "elsewhere.json");
    assert.throws(() => prepareNativeConsumer(options, { ...f.dependencies,
      consumerLock: () => assert.fail("invalid inputs reject before owner inspection") }));
    if (["after", "output"].includes(kind)) assert.equal(readFileSync(f.paths[kind], "utf8"), "prior evidence\n");
  }
});

test("native consumer cannot use inherited environment markers as a kernel-lock proof", t => {
  const f = fixture(t);
  for (const env of [{}, { URNETWORK_ANDROID_SDK_OUTPUT_LOCK_HELD: "1" }, {
    URNETWORK_ANDROID_SDK_OUTPUT_LOCK_HELD: "1", URNETWORK_ANDROID_SDK_OUTPUT_LOCK_ROLE: "physical-native-consumer",
    URNETWORK_ANDROID_SDK_OUTPUT_LOCK_FD: "10", URNETWORK_ANDROID_SDK_OUTPUT_LOCK_DIR: f.cwd,
    URNETWORK_ANDROID_SDK_OUTPUT_LOCK_PATH: join(f.cwd, ".android-output.lock"),
  }]) assert.throws(() => requireNativeConsumerLock(f.root, { lockEnv: env,
    lockInvoke: () => assert.fail("a missing/wrong descriptor must not query the lock") }), /^Error: native-consumer-lock-required$/);
});

test("real prepare-consumer CLI refuses a source-valid before manifest outside the kernel consumer lock", async t => {
  const f = fixture(t); json(f.paths.before, f.capture("before")); f.writerReceipt();
  const env = { ...process.env };
  for (const key of Object.keys(env)) if (key.startsWith("URNETWORK_ANDROID_SDK_OUTPUT_LOCK_")) delete env[key];
  const result = await runFixtureCommand(f, process.execPath, [new URL("./physical_native_provenance.mjs", import.meta.url).pathname,
    "prepare-consumer", "--root", f.root, "--before", f.paths.before, "--after", f.paths.after, "--output", f.paths.output,
    "--writer-receipt", f.paths["writer-receipt"]],
  { env, encoding: "utf8", timeout: 3000 });
  assert.equal(result.status, 2); assert.equal(result.stdout, "");
  assert.equal(result.stderr, "native input provenance failed: native-consumer-lock-required-no-consumer-spawn\n");
  assert.equal(existsSync(f.paths.after), false); assert.equal(existsSync(f.paths.output), false);
});

function prepareCommandFixture(f, inheritedEnv = process.env) {
  write(join(f.cwd, "sdk-android-output-lock.sh"), readFileSync(new URL("../../../sdk/build/sdk-android-output-lock.sh", import.meta.url), "utf8"));
  const table = new Map();
  const invoke = f.dependencies.invoke;
  f.dependencies.invoke = (command, args, settings) => {
    const result = invoke(command, args, settings);
    table.set(JSON.stringify([command, args, settings.cwd, command === "go" && args.includes("-deps") ||
      command === "go" && args.includes("all") ? settings.env.GOARCH : null]), result.stdout);
    return result;
  };
  const fakeCommand = join(f.root, "metadata-command.mjs"); const tablePath = join(f.root, "metadata.json");
  write(fakeCommand, `import fs from 'node:fs';const [command,...args]=process.argv.slice(2);\n` +
    (f.metadataPrelude ?? "") +
    `const key=JSON.stringify([command,args,process.cwd(),command==='go'&&(args.includes('-deps')||args.includes('all'))?process.env.GOARCH:null]);\n` +
    `const table=JSON.parse(fs.readFileSync(${JSON.stringify(tablePath)},'utf8'));if(!(key in table))process.exit(3);process.stdout.write(table[key]);\n`);
  for (const command of ["go", "git"]) {
    write(join(f.root, "tools", command), `#!/bin/sh\nexec ${JSON.stringify(process.execPath)} ${JSON.stringify(fakeCommand)} ${command} "$@"\n`);
    chmodSync(join(f.root, "tools", command), 0o700);
  }
  const pinnedGo = join(f.root, "std/bin/go");
  write(pinnedGo, `#!/bin/sh\nexec ${JSON.stringify(process.execPath)} ${JSON.stringify(fakeCommand)} ${JSON.stringify(pinnedGo)} "$@"\n`);
  chmodSync(pinnedGo, 0o700);
  for (const command of ["gomobile", "gobind", "checksec"]) chmodSync(join(f.root, "tools", command), 0o700);
  json(f.paths.before, f.capture("before")); json(tablePath, Object.fromEntries(table));
  const env = { ...inheritedEnv, ...f.dependencies.env, PATH: `${join(f.root, "tools")}:${inheritedEnv.PATH}` };
  for (const key of Object.keys(env)) if (key.startsWith("URNETWORK_ANDROID_SDK_OUTPUT_LOCK_")) delete env[key];
  return env;
}

test("current wrapper and real preparation helper complete the full barrier under a real fixture lock before the consumer", async t => {
  const f = fixture(t); const env = prepareCommandFixture(f); f.writerReceipt();
  const marker = join(f.privateDir, "consumer-started");
  const consumer = `const fs=require('node:fs');for(const file of process.argv.slice(1,3)){if(!fs.existsSync(file))process.exit(4)}fs.writeFileSync(process.argv[3],'assembled-after-proof',{mode:0o600});`;
  const result = await runFixtureCommand(f, "bash", [new URL("./physical_native_consumer.sh", import.meta.url).pathname,
    "--root", f.root, "--before", f.paths.before, "--after", f.paths.after, "--proof", f.paths.output,
    "--writer-receipt", f.paths["writer-receipt"],
    "--", process.execPath, "-e", consumer, f.paths.after, f.paths.output, marker],
  { cwd: f.root, env, encoding: "utf8", timeout: 20000 });
  assert.equal(result.status, 0, fixtureCommandDiagnostic(result));
  assert.equal(readFileSync(marker, "utf8"), "assembled-after-proof");
  assert.equal(requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies).buildOwner, "fixture-owner");
  assert.deepEqual(JSON.parse(result.stdout), { eligible: true, classification: "NATIVE_INPUTS_VERIFIED" });
});

test("native fixture failure diagnostics retain fate and output bounds without child text", () => {
  const secret = "private-fixture-output-and-path";
  const value = { closed: true, exitCode: null, signal: "SIGTERM", timedOut: true, interrupted: false,
    joinTimedOut: false, orphaned: false, launchError: null, groupJoined: true, error: { code: "ETIMEDOUT", message: secret },
    stdout: secret, stderr: secret, output: { stdout: { bytes: 4096, sha256: sha(secret), truncated: false },
      stderr: { bytes: 65537, sha256: sha(secret), truncated: true } } };
  const result = fixtureCommandDiagnostic(value);
  assert.equal(result.includes(secret), false);
  assert.deepEqual(JSON.parse(result), { type: "native-fixture-command", closed: true, exitCode: null,
    signal: "SIGTERM", timedOut: true, interrupted: false, joinTimedOut: false, orphaned: false, launchError: null,
    errorCode: "ETIMEDOUT", groupJoined: true, output: value.output });
  assert.ok(result.length < 1024);
});

test("timed-out real preparation metadata joins the locked helper group before fixture removal", { timeout: 20000 }, async t => {
  const f = fixture(t, "native-consumer-timeout-");
  const server = createServer();
  let peer, info, expire, escalate, deadlineFired = false, termObserved = false, barrierFailure = null;
  let resolveReady, resolvePeerClosed;
  const ready = new Promise(resolve => { resolveReady = resolve; });
  const peerClosed = new Promise(resolve => { resolvePeerClosed = resolve; });
  server.on("connection", socket => {
    if (peer) { barrierFailure = "duplicate-metadata-peer"; socket.destroy(); return; }
    peer = socket;
    let pending = "";
    socket.on("data", data => {
      pending += data;
      if (pending.length > 256) { barrierFailure = "unbounded-metadata-barrier"; socket.destroy(); return; }
      while (pending.includes("\n")) {
        const end = pending.indexOf("\n"), line = pending.slice(0, end); pending = pending.slice(end + 1);
        if (line === "term") { termObserved = true; escalate?.(); }
        else if (/^ready:[1-9][0-9]*:[1-9][0-9]*$/.test(line) && info === undefined) {
          const [, pid, parentPid] = line.split(":"); info = { pid: Number(pid), parentPid: Number(parentPid) };
          resolveReady(info);
        } else { barrierFailure = "unexpected-metadata-barrier"; socket.destroy(); }
      }
    });
    socket.on("error", () => {});
    socket.once("close", () => { resolveReady(null); resolvePeerClosed(); });
  });
  server.listen(0, "127.0.0.1"); await once(server, "listening");
  // This is the real first metadata child, reached only after prepare-consumer
  // verified its inherited kernel lock. The metadata child need not own the FD.
  f.metadataPrelude = `if(command==='go'&&args[0]==='env'){\n` +
    `const {connect}=await import('node:net');const socket=connect(${server.address().port},'127.0.0.1');\n` +
    `socket.on('error',()=>process.exit(6));socket.on('close',()=>process.exit(0));\n` +
    `process.on('SIGTERM',()=>socket.write('term\\n'));\n` +
    `socket.once('connect',()=>socket.write('ready:'+process.pid+':'+process.ppid+'\\n'));\n` +
    `await new Promise(()=>{});}\n`;
  const env = prepareCommandFixture(f); f.writerReceipt();
  const marker = join(f.privateDir, "consumer-started");
  const args = [new URL("./physical_native_consumer.sh", import.meta.url).pathname,
    "--root", f.root, "--before", f.paths.before, "--after", f.paths.after, "--proof", f.paths.output,
    "--writer-receipt", f.paths["writer-receipt"], "--", process.execPath, "-e",
    "require('node:fs').writeFileSync(process.argv[1],'consumer')", marker];
  const lockProbe = () => runFixtureCommand(f, "bash", ["-c",
    "source ./sdk-android-output-lock.sh; sdk_android_output_lock_acquire fixture-probe >/dev/null 2>&1"],
    { cwd: f.cwd, env, timeout: 5000 });
  let command, result, cleanup, removedWhileHeld = false, lockReacquiredBeforeRemove = false;
  try {
    command = runFixtureCommand(f, "bash", args, { cwd: f.root, env, timeout: 20000, expectedTimeout: true }, {
      setTimer(callback, delay) {
        if (delay === 1000) {
          const token = { armed: true };
          escalate = () => { if (token.armed) { token.armed = false; callback(); } };
          if (termObserved) escalate();
          return token;
        }
        if (delay !== 20000) return setTimeout(callback, delay);
        const fire = () => { if (!deadlineFired) { deadlineFired = true; callback(); } };
        const timer = setTimeout(fire, delay);
        expire = () => { clearTimeout(timer); fire(); };
        return timer;
      },
      clearTimer(timer) { if (timer && Object.hasOwn(timer, "armed")) timer.armed = false; else clearTimeout(timer); },
    });
    const initialized = await Promise.race([ready, command.then(() => null)]);
    assert.ok(initialized, "METADATA_HELPER_EXITED_BEFORE_REAL_LOCKED_WAIT");
    assert.equal(fixtureProcessIsLive(info.pid), true);
    assert.equal(fixtureProcessIsLive(info.parentPid), true);
    assert.equal((await lockProbe()).status, 75, "actual preparation helper must still exclude another lock owner");
    assert.equal(existsSync(marker), false);
    assert.equal(existsSync(f.paths.after), false); assert.equal(existsSync(f.paths.output), false);
    f.beforeRemove = async () => {
      const fate = f.commandOwners[0].result;
      assert.equal(fate.groupJoined, true);
      assert.equal(fixtureProcessIsLive(-fate.pid), false);
      assert.equal(fixtureProcessIsLive(info.pid), false);
      assert.equal(fixtureProcessIsLive(info.parentPid), false);
      await peerClosed;
      // The exact unsafe-cleanup counterfactual still joins every child before
      // reporting its typed cause; it cannot attempt a probe in deleted files.
      if (!removedWhileHeld) {
        assert.equal(existsSync(f.root), true);
        assert.equal((await lockProbe()).status, 0, "kernel lock must be reusable before fixture deletion");
        assert.equal(existsSync(marker), false);
        assert.equal(existsSync(f.paths.after), false); assert.equal(existsSync(f.paths.output), false);
        lockReacquiredBeforeRemove = true;
      }
    };
    cleanup = f.cleanup();
    removedWhileHeld = !existsSync(f.root);
    expire();
    result = await command;
    await cleanup;
  } finally {
    expire?.(); escalate?.();
    if (command) await command.catch(() => {});
    const heldOwner = f.commandOwners[0];
    if (heldOwner?.result?.pid && !heldOwner.joined) {
      heldOwner.joined = await reapFixtureOrphanGroup(heldOwner.result.pid, { killAfterMs: 1000, joinAfterMs: 5000 });
    }
    if (cleanup) await cleanup.catch(() => {});
    peer?.destroy();
    if (peer) await peerClosed;
    await new Promise(resolve => server.close(resolve));
  }
  assert.equal(barrierFailure, null);
  assert.equal(result.timedOut, true); assert.equal(result.error.code, "ETIMEDOUT");
  assert.equal(result.closed, true); assert.equal(result.joinTimedOut, false); assert.equal(result.groupJoined, true);
  assert.equal(fixtureProcessIsLive(-result.pid), false);
  assert.equal(termObserved, true, "held metadata ignores TERM and requires the existing escalation");
  if (removedWhileHeld) assert.fail("NATIVE_FIXTURE_CLEANUP_BEFORE_JOIN");
  assert.equal(lockReacquiredBeforeRemove, true);
  assert.equal(existsSync(f.root), false);
});

test("native fixture unjoined return seals hashes while late child output keeps draining", async t => {
  const child = new EventEmitter(); child.pid = 123456789; child.exitCode = null; child.signalCode = null;
  child.stdout = new EventEmitter(); child.stderr = new EventEmitter(); child.unref = () => {};
  const timers = new Map(); let next = 0;
  const f = { testContext: t, commandOwners: [] }; // No real process or filesystem owner in this control.
  const command = runFixtureCommand(f, "synthetic-native-command", [], { timeout: 20 }, {
    spawn: () => child, isLive: () => true, kill: () => {},
    setTimer(callback, delay) { const id = ++next; timers.set(id, { callback, delay }); return id; },
    clearTimer(id) { timers.delete(id); },
  });
  const failed = assert.rejects(command, /NATIVE_FIXTURE_GROUP_NOT_JOINED/);
  child.stdout.emit("data", Buffer.from("private-prefix"));
  [...timers.values()].find(timer => timer.delay === 20).callback();
  [...timers.values()].find(timer => timer.delay === 6000).callback();
  await failed;
  const receipt = f.commandOwners[0].result;
  assert.equal(receipt.closed, false); assert.equal(receipt.joinTimedOut, true); assert.equal(receipt.groupJoined, false);
  assert.equal(receipt.output.stdout.complete, false); assert.equal(receipt.output.stdout.sha256, null);
  assert.equal(receipt.output.stderr.complete, false); assert.equal(receipt.output.stderr.sha256, null);
  const sealed = JSON.stringify(receipt.output);
  assert.doesNotThrow(() => {
    child.stdout.emit("data", Buffer.from("late private stdout"));
    child.stderr.emit("data", Buffer.from("late private stderr"));
  }, "NATIVE_FIXTURE_LATE_OUTPUT_MUTATED_SEALED_HASH");
  assert.equal(JSON.stringify(receipt.output), sealed, "an unresolved prefix is never relabeled a complete stream");
  assert.equal(timers.size, 0);
});

test("native fixture reaps a held descendant after its leader closes all stdio", { timeout: 20000 }, async t => {
  const f = fixture(t, "native-helper-orphan-");
  const server = createServer();
  let peer, descendantPid, termObserved = false, escalate, barrierFailure = null;
  let resolveReady, resolveClosed;
  const ready = new Promise(resolve => { resolveReady = resolve; });
  const peerClosed = new Promise(resolve => { resolveClosed = resolve; });
  server.on("connection", socket => {
    if (peer) { barrierFailure = "duplicate-orphan-peer"; socket.destroy(); return; }
    peer = socket; let pending = "";
    socket.on("data", data => {
      pending += data;
      if (pending.length > 128) { barrierFailure = "unbounded-orphan-barrier"; socket.destroy(); return; }
      while (pending.includes("\n")) {
        const end = pending.indexOf("\n"), line = pending.slice(0, end); pending = pending.slice(end + 1);
        if (line === "term") { termObserved = true; escalate?.(); }
        else if (/^ready:[1-9][0-9]*$/.test(line) && descendantPid === undefined) {
          descendantPid = Number(line.slice(6)); resolveReady(true);
        } else { barrierFailure = "unexpected-orphan-barrier"; socket.destroy(); }
      }
    });
    socket.on("error", () => {});
    socket.once("close", () => { resolveReady(false); resolveClosed(); });
  });
  server.listen(0, "127.0.0.1"); await once(server, "listening");
  const held = join(f.root, "stdio-closed-child.mjs");
  write(held, `import {connect} from 'node:net';\n` +
    `const socket=connect(${server.address().port},'127.0.0.1');\n` +
    `process.on('SIGTERM',()=>socket.write('term\\n'));process.on('disconnect',()=>{});\n` +
    `socket.on('error',()=>process.exit(3));socket.on('close',()=>process.exit(0));\n` +
    `socket.once('connect',()=>{socket.write('ready:'+process.pid+'\\n');process.send('ready');});\n`);
  const parent = `const {spawn}=require('node:child_process');` +
    `const child=spawn(process.execPath,[${JSON.stringify(held)}],{stdio:['ignore','ignore','ignore','ipc']});` +
    `child.once('message',()=>process.exit(0));`;
  let command, result, failure;
  try {
    command = runFixtureCommand(f, process.execPath, ["-e", parent],
      { cwd: f.root, timeout: 20000, expectedOrphan: true }, {
        setTimer(callback, delay) {
          if (delay !== 1000) return setTimeout(callback, delay);
          const token = { armed: true };
          escalate = () => { if (token.armed) { token.armed = false; callback(); } };
          if (termObserved) escalate();
          return token;
        },
        clearTimer(timer) { if (timer && Object.hasOwn(timer, "armed")) timer.armed = false; else clearTimeout(timer); },
      });
    assert.equal(await Promise.race([ready, command.then(() => false)]), true, "ORPHAN_EXITED_BEFORE_READY");
    result = await command;
    await peerClosed;
  } catch (error) { failure = error; }
  finally {
    escalate?.();
    if (command) await command.catch(() => {});
    const owner = f.commandOwners[0];
    if (owner?.result?.pid && !owner.joined) {
      owner.joined = await reapFixtureOrphanGroup(owner.result.pid, { killAfterMs: 1000, joinAfterMs: 5000 });
    }
    peer?.destroy();
    if (peer) await peerClosed;
    await new Promise(resolve => server.close(resolve));
  }
  const owner = f.commandOwners[0];
  if (failure) {
    if (owner?.result?.orphaned && !owner.result.groupJoined && owner.joined && descendantPid &&
        termObserved && !fixtureProcessIsLive(-owner.result.pid) &&
        /NATIVE_FIXTURE_GROUP_NOT_JOINED/.test(failure.message)) assert.fail("NATIVE_FIXTURE_ORPHAN_NOT_JOINED");
    throw failure;
  }
  assert.equal(barrierFailure, null);
  assert.equal(result.status, 0, "original leader exit remains observable");
  assert.equal(result.signal, null); assert.equal(result.timedOut, false);
  assert.equal(result.orphaned, true); assert.equal(result.groupJoined, true); assert.equal(result.joinTimedOut, false);
  assert.equal(termObserved, true);
  assert.equal(fixtureProcessIsLive(descendantPid), false);
  assert.equal(fixtureProcessIsLive(-result.pid), false);
});

function writerFixture(t, prefix, configure) {
  const f = fixture(t, prefix); configure?.(f); const env = prepareCommandFixture(f);
  const gradle = join(f.root, "android/app/gradlew");
  const fake = join(f.root, "fake-gradle.mjs");
  write(fake, `if(process.argv[2]!==':app:buildSdkAcceptance'||process.env.URNETWORK_ANDROID_SDK_BUILD_OWNER!=='fixture-owner'||process.env.GOMAXPROCS!=='1')process.exit(44);\n` +
    `process.stdout.write(process.argv.slice(2).join('\\n')+'\\n');process.stderr.write('fixture stderr\\n');\n` +
    `if(process.env.WRITER_FIXTURE==='nonzero')process.exit(7);if(process.env.WRITER_FIXTURE==='held')setInterval(()=>{},100);\n`);
  write(gradle, `#!/bin/bash\nexec ${JSON.stringify(process.execPath)} ${JSON.stringify(fake)} "$@"\n`); chmodSync(gradle, 0o700);
  const args = [new URL("./physical_native_writer.sh", import.meta.url).pathname, "--root", f.root, "--before", f.paths.before,
    "--build-id", "fixture-build", "--profile-rate", "65536", "--memory-profile", "ios-memory-audit-v1", "--max-workers", "1",
    "--receipt", f.paths["writer-receipt"], "--stdout", join(f.privateDir, "writer.stdout"), "--stderr", join(f.privateDir, "writer.stderr")];
  return { ...f, env, args, gradle,
    run(kind = "success") { return runFixtureCommand(f, "zsh", ["-fc", 'exec bash "$@"', "writer-boundary", ...args],
      { cwd: f.root, env: { ...env, WRITER_FIXTURE: kind }, encoding: "utf8", timeout: 15000 }); } };
}

test("terra_proof_arm: zsh status is read-only, but Bash-owned writer atomically retains a joined success receipt", async t => {
  const old = spawnSync("zsh", ["-fc", "status=0"], { encoding: "utf8", timeout: 3000 });
  assert.notEqual(old.status, 0); assert.match(old.stderr, /read-only variable: status/);
  const f = writerFixture(t); const result = await f.run();
  assert.equal(result.status, 0, fixtureCommandDiagnostic(result));
  assert.deepEqual(JSON.parse(result.stdout), { eligible: true, classification: "NATIVE_WRITER_COMPLETE" });
  const receipt = requireNativeWriterReceipt(f.paths, JSON.parse(readFileSync(f.paths.before)));
  assert.equal(receipt.childStarted, true); assert.equal(receipt.childExitCode, 0); assert.equal(receipt.interrupted, false);
  assert.deepEqual(readFileSync(receipt.stdout.path, "utf8").trim().split("\n"), receipt.arguments);
  assert.equal(statSync(f.paths["writer-receipt"]).mode & 0o777, 0o600);
  assert.equal(readdirSync(f.privateDir).some(name => name.includes(".pending-")), false);
});

test("Bash-owned Android writer retains the selected profile through actual child arguments and receipt verification", async t => {
  const f = writerFixture(t);
  f.args[f.args.indexOf("--memory-profile") + 1] = "android";
  const result = await f.run();
  assert.equal(result.status, 0, fixtureCommandDiagnostic(result));
  const receipt = requireNativeWriterReceipt(f.paths, JSON.parse(readFileSync(f.paths.before)));
  assert.equal(receipt.memoryProfile, "android");
  assert.ok(receipt.arguments.includes("-PurnetworkMemoryProfile=android"));
  assert.deepEqual(readFileSync(receipt.stdout.path, "utf8").trim().split("\n"), receipt.arguments);
  assert.equal(receipt.sourceHashes.some(row => row.name === "physical_native_provenance.mjs"), true);
});

test("writer nonzero and spawn failure publish failed terminal receipts that cannot authorize consumption", async t => {
  for (const kind of ["nonzero", "spawn"]) {
    const f = writerFixture(t); if (kind === "spawn") rmSync(f.gradle);
    const result = await f.run(kind); assert.equal(result.status, 2, result.stderr);
    const receipt = JSON.parse(readFileSync(f.paths["writer-receipt"]));
    assert.equal(receipt.eligible, false); assert.equal(receipt.state, "terminal");
    assert.equal(receipt.childExitCode, kind === "nonzero" ? 7 : null);
    assert.equal(receipt.childStarted, kind !== "spawn");
    assert.equal(receipt.ownership.ownerClosed, true); assert.equal(receipt.ownership.groupJoined, true);
    assert.equal(receipt.ownership.complete, true);
    assert.throws(() => prepareNativeConsumer({ ...f.paths, root: f.root }, { ...f.dependencies,
      consumerLock: () => assert.fail("failed writer must not reach consumption") }), /successful-native-writer-receipt-required/);
  }
});

// Startup can include arbitrary valid metadata work. The fixture's own ready
// message follows its stdout flush; interruption is ordered after that barrier.
async function writerInterruptionAttempt(t, holdPreflight = false) {
  const server = createServer(); const nonce = randomUUID(); const peers = new Set();
  let writer; let writerClosed = false; let writerDone; let metadataPeer; let readySeen = false; let cleaned = false;
  let resolveReady; let resolveHeld;
  const ready = new Promise(resolve => { resolveReady = resolve; });
  const held = new Promise(resolve => { resolveHeld = resolve; });
  server.on("connection", peer => {
    peers.add(peer); let pending = "";
    peer.on("error", () => {});
    peer.on("data", data => {
      pending += data; assert(pending.length < 256);
      while (pending.includes("\n")) {
        const end = pending.indexOf("\n"), value = pending.slice(0, end); pending = pending.slice(end + 1);
        if (value === `metadata-held:${nonce}`) { assert.equal(metadataPeer, undefined); metadataPeer = peer; resolveHeld(true); }
        else if (value === `writer-ready:${nonce}`) { assert.equal(readySeen, false); readySeen = true; resolveReady(true); }
        else assert.fail("unexpected writer fixture barrier");
      }
    });
    peer.once("close", () => peers.delete(peer));
  });
  server.listen(0, "127.0.0.1"); await once(server, "listening");
  const cleanup = async () => {
    if (cleaned) return; cleaned = true;
    if (writer && !writerClosed) writer.kill("SIGTERM");
    for (const peer of peers) peer.destroy();
    if (writerDone) await writerDone;
    await new Promise(resolve => server.close(resolve));
  };
  t.after(cleanup);
  const port = server.address().port;
  const f = writerFixture(t, "native-writer-interruption-", fixture => {
    if (holdPreflight) fixture.metadataPrelude = `import {connect} from 'node:net';\n` +
      `let first=false;try{fs.closeSync(fs.openSync(${JSON.stringify(join(fixture.root, "metadata-claimed"))},'wx'));first=true;}catch(error){if(error.code!=='EEXIST')throw error;}\n` +
      `if(first)await new Promise((resolve,reject)=>{const peer=connect(${port},'127.0.0.1');let pending='',done=false;\n` +
      `peer.once('connect',()=>peer.write(${JSON.stringify(`metadata-held:${nonce}\n`)}));\n` +
      `peer.on('data',data=>{pending+=data;if(pending===${JSON.stringify(`release:${nonce}\n`)}){done=true;peer.end();resolve();}else if(pending.includes(${JSON.stringify("\n")}))reject(new Error('invalid fixture release'));});\n` +
      `peer.on('error',reject);peer.once('close',()=>{if(!done)reject(new Error('fixture barrier closed'));});});\n`;
  });
  if (holdPreflight) {
    const parsed = spawnSync(process.execPath, ["--check", join(f.root, "metadata-command.mjs")], { env: f.env, encoding: "utf8", timeout: 5000 });
    assert.equal(parsed.status, 0, parsed.stderr);
  }
  const fake = join(f.root, "fake-gradle.mjs");
  write(fake, `import {connect} from 'node:net';\n` + readFileSync(fake, "utf8") +
    `if(process.env.WRITER_FIXTURE==='held'){const peer=connect(${port},'127.0.0.1');\n` +
    `peer.once('connect',()=>process.stdout.write('',()=>peer.write(${JSON.stringify(`writer-ready:${nonce}\n`)})));peer.on('error',()=>process.exit(52));}\n`);
  f.beforeCleanup.push(cleanup);
  try {
    writer = spawn("zsh", ["-fc", 'exec bash "$@"', "writer-boundary", ...f.args],
      { cwd: f.root, env: { ...f.env, WRITER_FIXTURE: "held" }, stdio: ["ignore", "pipe", "pipe"] });
    writer.stdout.resume(); writer.stderr.resume();
    writerDone = new Promise(resolve => writer.once("close", value => { writerClosed = true; resolveReady(false); resolveHeld(false); resolve(value); }));
    const output = join(f.privateDir, "writer.stdout");
    if (holdPreflight) {
      assert.equal(await Promise.race([held, writerDone.then(() => false)]), true, "WRITER_EXITED_BEFORE_METADATA_BARRIER");
      assert.equal(readySeen, false);
      assert.equal(existsSync(output), false, "valid held preflight does not imply writer stdout exists");
      assert.equal(existsSync(f.paths["writer-receipt"]), false);
      metadataPeer.write(`release:${nonce}\n`);
    }
    assert.equal(await Promise.race([ready, writerDone.then(() => false)]), true, "WRITER_EXITED_BEFORE_GRADLE_READY");
    assert.ok(existsSync(output) && statSync(output).size > 0);
    assert.equal(existsSync(f.paths["writer-receipt"]), false);
    writer.kill("SIGTERM"); assert.equal(await writerDone, 2);
    const receipt = JSON.parse(readFileSync(f.paths["writer-receipt"]));
    assert.equal(receipt.childStarted, true); assert.equal(receipt.interrupted, true);
    assert.equal(receipt.signal, "SIGTERM"); assert.equal(receipt.eligible, false);
    assert.equal(receipt.ownership.groupJoined, true); assert.equal(receipt.ownership.ownerClosed, true);
    assert.equal(readdirSync(f.privateDir).some(name => name.includes(".pending-")), false);
    t.diagnostic(`explicit writer ready/interruption/join barriers passed; heldPreflight=${holdPreflight}`);
  } finally { await cleanup(); }
}

test("writer interruption cannot publish success or expose a terminal receipt before the child has joined", { timeout: 20000 }, async t => {
  await writerInterruptionAttempt(t);
});

test("writer interruption waits for explicitly released valid preflight before the Gradle-ready barrier", { timeout: 20000 }, async t => {
  await writerInterruptionAttempt(t, true);
});

// The real fake Gradle forks an independently held same-group child, then
// exits. A connected socket is the release/TERM/exit barrier, not a sleep or a
// negative liveness poll. Cleanup also joins the historical broken writer.
async function writerDescendantAttempt(t, interrupt, forceFixtureCleanup = false) {
  let inspectRemoval;
  const writerControl = forceFixtureCleanup ? undefined : process.env.URNETWORK_NATIVE_WRITER_CONTROL;
  const f = writerFixture(t, "native-writer-group-", owner => {
    owner.beforeRemove = () => inspectRemoval?.();
  });
  const server = createServer();
  const probe = randomUUID();
  let peer; let peerClosed = false; let termObserved = false; let writer; let writerClosed = false; let writerDone;
  let resolveReady; let resolvePeerClosed; let resolveObserved;
  const ready = new Promise(resolve => { resolveReady = resolve; });
  const peerDone = new Promise(resolve => { resolvePeerClosed = resolve; });
  const observed = new Promise(resolve => { resolveObserved = resolve; });
  let cleanupPromise;
  const cleanup = () => cleanupPromise ??= (async () => {
    // Stop accepting new descendants while releasing the exact held one.
    const listenerClosed = new Promise(resolve => server.close(resolve));
    if (writer && !writerClosed) writer.kill("SIGTERM");
    if (peer && !peerClosed) peer.end("release\n");
    if (writerDone) await writerDone;
    if (peer) await peerDone;
    await listenerClosed;
  })();
  let joinedBeforeRemoval;
  inspectRemoval = async () => {
    if (forceFixtureCleanup) {
      joinedBeforeRemoval = writerClosed && peerClosed;
      // Keep the test-only omission control safe before deleting its root.
      await cleanup();
    }
    if (!writerControl && writer) {
      const path = f.paths["writer-receipt"];
      assert.ok(existsSync(path), "NATIVE_FIXTURE_OWNER_RECEIPT_MISSING");
      const terminal = JSON.parse(readFileSync(path));
      assert.equal(terminal.ownership?.ownerClosed, true, "NATIVE_FIXTURE_OWNER_NOT_CLOSED");
      assert.equal(terminal.ownership?.groupJoined, true, "NATIVE_FIXTURE_OWNER_GROUP_NOT_JOINED");
    }
  };
  f.beforeCleanup.push(cleanup);
  server.on("connection", socket => {
    assert.equal(peer, undefined, "one exact held descendant"); peer = socket;
    let pending = "";
    socket.on("data", data => {
      pending += data;
      while (pending.includes("\n")) {
        const end = pending.indexOf("\n"); const value = pending.slice(0, end); pending = pending.slice(end + 1);
        if (value === "ready") resolveReady();
        else if (value === "term") termObserved = true;
        else if (value === `alive:${probe}`) resolveObserved(true);
        else assert.fail("unexpected descendant barrier");
      }
    });
    socket.on("error", () => {});
    socket.once("close", () => { peerClosed = true; resolveObserved(false); resolvePeerClosed(); });
  });
  server.listen(0, "127.0.0.1"); await once(server, "listening");
  if (cleanupPromise) return;
  const helper = join(f.root, "held-descendant.mjs");
  write(helper, `import {connect} from 'node:net';\n` +
    `const socket=connect(${server.address().port},'127.0.0.1');\n` +
    `process.on('SIGTERM',()=>socket.write('term\\n'));process.on('disconnect',()=>{});\n` +
    `socket.once('connect',()=>{socket.write('ready\\n');process.send('ready');});\n` +
    `let pending='';socket.on('data',data=>{pending+=data;while(pending.includes('\\n')){\n` +
    `const end=pending.indexOf('\\n');const value=pending.slice(0,end);pending=pending.slice(end+1);\n` +
    `if(value==='release')process.exit(0);else if(value===${JSON.stringify(`probe:${probe}`)})socket.write(${JSON.stringify(`alive:${probe}\n`)});else process.exit(4);}});\n` +
    `socket.on('error',()=>process.exit(3));socket.on('close',()=>process.exit(0));\n`);
  write(join(f.root, "fake-gradle.mjs"), `import {spawn} from 'node:child_process';\n` +
    `if(process.argv[2]!==':app:buildSdkAcceptance')process.exit(44);\n` +
    `process.on('SIGTERM',()=>process.exit(0));\n` +
    `const child=spawn(process.execPath,[${JSON.stringify(helper)}],{stdio:['ignore',1,2,'ipc']});\n` +
    `child.once('message',()=>{${interrupt ? "" : "process.exit(0);"}});\n`);
  let code; let descendantAliveAfterWriter; let receipt;
  try {
    // An explicit immutable one-file control imports the same current
    // provenance helper; its only omitted change is writer ownership.
    const entry = writerControl ?? new URL("./physical_native_writer.mjs", import.meta.url).pathname;
    writer = spawn(process.execPath, [entry, ...f.args.slice(1)], { cwd: f.root, env: f.env, stdio: ["ignore", "pipe", "pipe"] });
    writer.stdout.resume(); writer.stderr.resume();
    writerDone = new Promise(resolve => writer.once("close", value => { writerClosed = true; resolve(value); }));
    const descendantReady = await Promise.race([ready.then(() => true), writerDone.then(() => false)]);
    if (forceFixtureCleanup) {
      assert.equal(descendantReady, true, "WRITER_EXITED_BEFORE_DESCENDANT_READY");
      assert.equal(writerClosed, false, "WRITER_WAS_NOT_HELD_AT_CLEANUP");
      assert.equal(peerClosed, false, "DESCENDANT_WAS_NOT_HELD_AT_CLEANUP");
      await f.cleanup();
      assert.equal(joinedBeforeRemoval, true, "NATIVE_FIXTURE_REMOVAL_BEFORE_WRITER_JOIN");
      assert.equal(existsSync(f.root), false);
      return;
    }
    if (cleanupPromise) return;
    assert.equal(descendantReady, true, "WRITER_EXITED_BEFORE_DESCENDANT_READY");
    if (interrupt) writer.kill("SIGTERM");
    code = await writerDone;
    if (cleanupPromise) return;
    if (!peerClosed) peer.write(`probe:${probe}\n`);
    descendantAliveAfterWriter = await observed;
    if (cleanupPromise) return;
    receipt = JSON.parse(readFileSync(f.paths["writer-receipt"]));
  } finally { await cleanup(); }
  t.diagnostic(`writer exit=${code} eligible=${receipt.eligible} canceled=${interrupt} descendantAlive=${descendantAliveAfterWriter}`);
  const { ownerClosed, ownerSignal, groupJoined, escalated, failure } = receipt.ownership;
  const witness = JSON.stringify({ termObserved, ownerClosed, ownerSignal, groupJoined, escalated, failure });
  assert.equal(descendantAliveAfterWriter, false, "NATIVE_WRITER_DESCENDANT_NOT_JOINED");
  assert.equal(code, 2, "a canceled or orphaned build cannot qualify");
  assert.equal(receipt.eligible, false);
  assert.equal(groupJoined, true, witness);
  assert.equal(ownerClosed, true, witness);
  assert.equal(termObserved, true, witness);
  assert.equal(receipt.ownership.escalated, true, "the held descendant deliberately ignores TERM");
  if (interrupt) assert.equal(receipt.interrupted, true);
  else assert.equal(receipt.ownership.orphaned, true);
}

test("native writer joins a held descendant after successful Gradle leader exit", { timeout: 20000 }, async t => {
  await writerDescendantAttempt(t, false);
});

test("native writer cancellation escalates and joins a TERM-ignoring descendant", { timeout: 20000 }, async t => {
  await writerDescendantAttempt(t, true);
});

test("native fixture forced cleanup joins the held writer before removal", { timeout: 20000 }, async t => {
  await writerDescendantAttempt(t, true, true);
});

test("native writer cancellation before owner readiness cannot start Gradle", { timeout: 15000 }, async t => {
  const f = writerFixture(t); const signals = new EventEmitter();
  const receipt = await runNativeWriter(writerArgs(f.args.slice(1)), { ...f.dependencies, env: f.env, signals,
    spawn(command, args, options) {
      const child = spawn(command, args, options);
      signals.emit("SIGTERM"); // Before the owner can publish ready/start.
      return child;
    } });
  assert.equal(receipt.childStarted, false); assert.equal(receipt.interrupted, true); assert.equal(receipt.eligible, false);
  assert.equal(receipt.ownership.groupJoined, true); assert.equal(receipt.stdout.bytes, 0);
});

test("native writer IPC loss before start joins its anchor without Gradle", { timeout: 15000 }, async t => {
  const f = writerFixture(t);
  const receipt = await runNativeWriter(writerArgs(f.args.slice(1)), { ...f.dependencies, env: f.env,
    spawn(command, args, options) {
      const child = spawn(command, args, options);
      child.once("message", () => child.disconnect());
      return child;
    } });
  assert.equal(receipt.childStarted, false); assert.equal(receipt.eligible, false);
  assert.equal(receipt.ownership.groupJoined, true); assert.equal(receipt.stdout.bytes, 0);
  assert.notEqual(receipt.ownership.failure, null);
});

test("native writer joins owner exit and IPC disconnect without a close event", { timeout: 15000 }, async t => {
  for (const first of ["exit", "disconnect"]) {
    const f = writerFixture(t); const child = new EventEmitter(); child.connected = true;
    let output; let receipt; let failure; let settled = false;
    const pending = runNativeWriter(writerArgs(f.args.slice(1)), { ...f.dependencies, env: f.env,
      spawn(command, args, options) { output = options.stdio[1]; return child; } })
      .then(value => { receipt = value; settled = true; }, error => { failure = error; settled = true; });
    const emit = event => {
      if (event === "exit") child.emit("exit", 0, null);
      else { child.connected = false; child.emit("disconnect"); }
    };
    try {
      emit(first);
      await new Promise(resolve => setImmediate(resolve)); // Drain continuations, not an elapsed-time oracle.
      assert.equal(settled, false, `owner joined after only ${first}`);
      assert.equal(existsSync(f.paths["writer-receipt"]), false);
      const marker = `output remains owned after ${first}\n`;
      writeSync(output, marker);
      emit(first === "exit" ? "disconnect" : "exit");
      await new Promise(resolve => setImmediate(resolve));
      assert.equal(settled, true, "OWNER_EXIT_AND_IPC_DISCONNECT_DID_NOT_JOIN");
      assert.equal(failure, undefined);
      assert.equal(receipt.ownership.ownerClosed, true); assert.equal(receipt.ownership.ownerExitCode, 0);
      assert.equal(receipt.ownership.ownerSignal, null); assert.equal(receipt.ownership.failure, "owner-channel-failed");
      // No real owner/group was launched: these events alone cannot prove group absence.
      assert.equal(receipt.ownership.ownerPid, null); assert.equal(receipt.ownership.groupJoined, false);
      assert.equal(receipt.eligible, false); assert.equal(receipt.childStarted, false);
      assert.equal(receipt.stdout.bytes, Buffer.byteLength(marker));
      child.emit("close", 9, "SIGKILL"); // A redundant late event cannot rewrite joined evidence.
      assert.equal(receipt.ownership.ownerExitCode, 0); assert.equal(receipt.ownership.ownerSignal, null);
    } finally {
      child.emit("close", 0, null); // Also releases the exact old close-only control after its semantic failure.
      await pending;
    }
  }
});

test("native writer requires explicit group absence after transient permission error", async t => {
  const cases = [
    { name: "transient", errors: ["EPERM", null, "ESRCH"], attempts: 3, elapsed: 50, joined: true, failure: null },
    { name: "absence-at-deadline", errors: ["EPERM"], errorAtDeadline: "ESRCH", attempts: 201, elapsed: 5000, joined: true, failure: null },
    { name: "persistent-denial", errors: ["EPERM"], attempts: 201, elapsed: 5000, joined: false, failure: "owner-group-unproved" },
    { name: "unexpected-error", errors: ["EINVAL"], attempts: 1, elapsed: 0, joined: false, failure: "owner-group-unproved" },
    { name: "persistent-live", errors: [null], attempts: 201, elapsed: 5000, joined: false, failure: "owner-group-not-joined" },
  ];
  for (const c of cases) {
    const f = writerFixture(t);
    const child = new EventEmitter();
    child.pid = 54321;
    child.connected = true;
    const sent = [];
    child.send = (message, callback) => { sent.push(message.action); callback?.(); return true; };
    let nonce, ownerExited = false, ipcClosed = false, now = 0;
    const observed = [];
    const pending = runNativeWriter(writerArgs(f.args.slice(1)), { ...f.dependencies, env: f.env, signals: new EventEmitter(),
      spawn(_command, args) { nonce = args[2]; return child; },
      groupJoinNow: () => now,
      groupJoinDelay: async ms => { now += ms; },
      probeGroup(pid, signal) {
        const code = (now === c.elapsed ? c.errorAtDeadline : undefined) ?? c.errors[Math.min(observed.length, c.errors.length - 1)];
        observed.push({ pid, signal, ownerExited, ipcClosed, published: existsSync(f.paths["writer-receipt"]) });
        if (code) throw Object.assign(new Error("synthetic group observation"), { code });
        return true;
      },
    });
    const report = (type, detail = {}) => child.emit("message", { nonce, ownerPid: child.pid, type, ...detail });
    report("ready");
    report("started");
    report("exited", { childExitCode: 0, signal: null });
    report("complete", { childStarted: true, childExitCode: 0, signal: null });
    ownerExited = true;
    child.emit("exit", 0, null);
    await Promise.resolve();
    const beforeIpcClose = observed.length;
    ipcClosed = true;
    child.connected = false;
    child.emit("disconnect");
    const receipt = await pending;
    const witness = JSON.stringify({ case: c.name, attempts: observed.length, elapsedMs: now, failure: receipt.ownership.failure });
    assert.equal(beforeIpcClose, 0, witness);
    assert.deepEqual(sent, ["start", "release"], witness);
    assert.equal(receipt.ownership.ownerClosed, true, witness);
    assert.equal(receipt.ownership.complete, true, witness);
    assert.equal(receipt.ownership.groupJoined, c.joined, witness);
    assert.equal(receipt.ownership.failure, c.failure, witness);
    assert.equal(receipt.eligible, c.joined, witness);
    assert.equal(observed.length, c.attempts, witness);
    assert.equal(now, c.elapsed, witness);
    for (const probe of observed) {
      assert.deepEqual(probe, { pid: -child.pid, signal: 0, ownerExited: true, ipcClosed: true, published: false }, witness);
    }
  }
});

test("native writer owner spawn refusal joins through close without an exit event", { timeout: 15000 }, async t => {
  const f = writerFixture(t); const child = new EventEmitter(); child.connected = false;
  let receipt; let failure; let settled = false;
  const pending = runNativeWriter(writerArgs(f.args.slice(1)), { ...f.dependencies, env: f.env,
    spawn() { return child; } })
    .then(value => { receipt = value; settled = true; }, error => { failure = error; settled = true; });
  try {
    child.emit("error", new Error("fixture owner spawn refused"));
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(settled, false); assert.equal(existsSync(f.paths["writer-receipt"]), false);
    child.emit("close", -2, null);
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(settled, true, "OWNER_SPAWN_REFUSAL_DID_NOT_JOIN");
    assert.equal(failure, undefined);
    assert.equal(receipt.ownership.ownerClosed, true); assert.equal(receipt.ownership.ownerExitCode, -2);
    assert.equal(receipt.ownership.ownerSignal, null); assert.equal(receipt.ownership.failure, "owner-spawn-failed");
    assert.equal(receipt.ownership.groupJoined, false); assert.equal(receipt.eligible, false);
    assert.equal(receipt.childStarted, false); assert.equal(receipt.childExitCode, null);
  } finally {
    child.emit("exit", -2, null); child.emit("disconnect"); child.emit("close", -2, null);
    await pending;
  }
});

// Hold the actual owner at the release message, or exercise its real SIGKILL.
async function writerAnchorAttempt(t, forceFixtureCleanup = false) {
  let inspectRemoval;
  const f = writerFixture(t, "native-writer-anchor-", owner => {
    if (forceFixtureCleanup) owner.beforeRemove = () => inspectRemoval?.();
  });
  let completed = false; let writerSettled = false; let resolveComplete;
  const complete = new Promise(resolve => { resolveComplete = resolve; });
  const signals = new EventEmitter();
  const writerDone = runNativeWriter(writerArgs(f.args.slice(1)), { ...f.dependencies, env: f.env, signals,
    spawn(command, args, options) {
      const child = spawn(command, args, options); const send = child.send.bind(child);
      child.send = (message, callback) => {
        if (message.action === "release") {
          completed = true;
          if (forceFixtureCleanup) resolveComplete();
          else child.kill("SIGKILL");
          callback?.(null); return true;
        }
        return send(message, callback);
      };
      return child;
    } }).finally(() => { writerSettled = true; });
  let cleanupPromise;
  const cleanup = () => cleanupPromise ??= (async () => {
    if (!writerSettled) signals.emit("SIGTERM");
    const receipt = await writerDone;
    if (receipt.ownership.ownerPid !== null) {
      assert.equal(receipt.ownership.ownerClosed, true, "NATIVE_FIXTURE_OWNER_NOT_CLOSED");
      assert.equal(receipt.ownership.groupJoined, true, "NATIVE_FIXTURE_OWNER_GROUP_NOT_JOINED");
    }
  })();
  let joinedBeforeRemoval;
  if (forceFixtureCleanup) inspectRemoval = async () => {
    joinedBeforeRemoval = writerSettled;
    // The omission control still releases and joins its real owner.
    await cleanup();
  };
  f.beforeCleanup.push(cleanup);
  try {
    if (forceFixtureCleanup) {
      const initialized = await Promise.race([complete.then(() => true), writerDone.then(() => false)]);
      assert.equal(initialized, true, "WRITER_EXITED_BEFORE_OWNER_COMPLETE");
      assert.equal(writerSettled, false, "ANCHOR_WAS_NOT_HELD_AT_CLEANUP");
      await f.cleanup();
      assert.equal(joinedBeforeRemoval, true, "NATIVE_FIXTURE_REMOVAL_BEFORE_ANCHOR_JOIN");
      assert.equal(existsSync(f.root), false);
    }
    const receipt = await writerDone;
    assert.equal(completed, true); assert.equal(receipt.childExitCode, 0);
    assert.equal(receipt.ownership.complete, true); assert.equal(receipt.ownership.groupJoined, true);
    assert.equal(receipt.eligible, false);
    if (forceFixtureCleanup) assert.equal(receipt.interrupted, true);
    else assert.equal(receipt.ownership.ownerSignal, "SIGKILL");
  } finally { await cleanup(); }
}

test("native writer complete IPC cannot qualify a subsequently killed anchor", { timeout: 15000 }, async t => {
  await writerAnchorAttempt(t);
});

test("native fixture forced cleanup joins the held IPC anchor before removal", { timeout: 15000 }, async t => {
  await writerAnchorAttempt(t, true);
});

test("actual consumer entry point refuses missing, nonzero and forged receipts before any assembly marker", async t => {
  const f = writerFixture(t); const result = await f.run(); assert.equal(result.status, 0, fixtureCommandDiagnostic(result));
  const receipt = JSON.parse(readFileSync(f.paths["writer-receipt"])); const marker = join(f.privateDir, "assembly-marker");
  const args = [new URL("./physical_native_consumer.sh", import.meta.url).pathname, "--root", f.root,
    "--before", f.paths.before, "--after", f.paths.after, "--proof", f.paths.output, "--writer-receipt", f.paths["writer-receipt"],
    "--", process.execPath, "-e", "require('node:fs').writeFileSync(process.argv[1],'consumer')", marker];
  for (const kind of ["missing", "nonzero", "forged", "arguments", "source", "artifact-helper", "before",
    "missing-join", "false-join", "unbound-join", "forced-anchor", "orphaned"]) {
    json(f.paths["writer-receipt"], receipt);
    if (kind === "missing") rmSync(f.paths["writer-receipt"]);
    else if (kind === "nonzero") json(f.paths["writer-receipt"], { ...receipt, childExitCode: 7 });
    else if (kind === "forged") json(f.paths["writer-receipt"], { eligible: true, childExitCode: 0 });
    else if (kind === "arguments") json(f.paths["writer-receipt"], { ...receipt, arguments: [":app:assembleGithubDebug"] });
    else if (kind === "source") json(f.paths["writer-receipt"], { ...receipt, sourceHashes: [] });
    else if (kind === "artifact-helper") json(f.paths["writer-receipt"], { ...receipt,
      sourceHashes: receipt.sourceHashes.filter(source => source.name !== "physical_artifact_directory.mjs") });
    else if (kind === "missing-join") json(f.paths["writer-receipt"], { ...receipt, ownership: undefined });
    else if (kind === "false-join") json(f.paths["writer-receipt"], { ...receipt, ownership: { ...receipt.ownership, groupJoined: false } });
    else if (kind === "unbound-join") json(f.paths["writer-receipt"], { ...receipt, ownership: { ...receipt.ownership, buildId: "other-build" } });
    else if (kind === "forced-anchor") json(f.paths["writer-receipt"], { ...receipt, ownership: { ...receipt.ownership, ownerSignal: "SIGKILL" } });
    else if (kind === "orphaned") json(f.paths["writer-receipt"], { ...receipt, ownership: { ...receipt.ownership, orphaned: true } });
    else json(f.paths["writer-receipt"], { ...receipt, beforeSha256: "0".repeat(64) });
    const rejected = await runFixtureCommand(f, "bash", args, { cwd: f.root, env: f.env, encoding: "utf8", timeout: 10000 });
    assert.equal(rejected.status, 2, kind); assert.equal(existsSync(marker), false, kind);
    assert.equal(existsSync(f.paths.after), false, kind); assert.equal(existsSync(f.paths.output), false, kind);
  }
  json(f.paths["writer-receipt"], receipt);
  const accepted = await runFixtureCommand(f, "bash", args, { cwd: f.root, env: f.env, encoding: "utf8", timeout: 10000 });
  assert.equal(accepted.status, 0, fixtureCommandDiagnostic(accepted)); assert.equal(readFileSync(marker, "utf8"), "consumer");
});

test("writer rejects missing explicit profile, stale before inputs and existing receipt before fake Gradle spawn", async t => {
  const f = writerFixture(t);
  const missing = await runFixtureCommand(f, "bash", f.args.filter((_, index) => index !== 9 && index !== 10),
    { cwd: f.root, env: f.env, encoding: "utf8", timeout: 3000 });
  assert.equal(missing.status, 2); assert.equal(existsSync(join(f.privateDir, "writer.stdout")), false);
  write(join(f.root, "connect/connect.go"), "package changed\n");
  const changed = await f.run(); assert.equal(changed.status, 2); assert.match(changed.stderr, /native-inputs-changed-before-writer/);
  assert.equal(existsSync(join(f.privateDir, "writer.stdout")), false);
  json(f.paths["writer-receipt"], { prior: true }); const existing = await f.run(); assert.equal(existing.status, 2);
  assert.deepEqual(JSON.parse(readFileSync(f.paths["writer-receipt"])), { prior: true });
});

// Execute the actual documented commands, not a test-only approximation. The
// fake native build and real kernel consumer lock remain inside this fixture.
function documentedNativeBlock(marker) {
  const doc = readFileSync(new URL("../../../tests/TEST-PERF.md", import.meta.url), "utf8");
  const blocks = [...doc.matchAll(/```sh\n([\s\S]*?)```/g)].map(match => match[1]);
  const selected = blocks.filter(block => block.startsWith(marker));
  assert.equal(selected.length, 1, `exactly one documented ${marker} block`);
  return selected[0];
}

test("physical documentation links the current PERF contract and existing cleanup anchors", () => {
  const doc = readFileSync(new URL("./PHYSICAL_LOWBAR.md", import.meta.url), "utf8");
  const contract = readFileSync(new URL("../../../tests/TEST-PERF.md", import.meta.url), "utf8");
  assert.doesNotMatch(doc, /RUN-PERF(?:\.md|'s|;)/);
  for (const [anchor, title] of [
    ["owned-credentials-after-normal-session-completion", "Owned credentials after normal session completion"],
    ["prospective-credential-setup-rollback", "Prospective credential setup rollback"],
  ]) {
    assert.ok(doc.includes(`../../../tests/TEST-PERF.md#${anchor}`), `current ${anchor} link`);
    assert.ok(contract.includes(`#### ${title}\n`), `current ${anchor} heading`);
  }
  for (const marker of ["# NATIVE-CONTEXT:", "# WRITER executor call:", "# CONSUMER executor call:"]) {
    assert.ok(documentedNativeBlock(marker).startsWith(marker));
  }
});

function documentedWriterFixture(t) {
  const f = writerFixture(t, "native zsh contract-");
  const originalBefore = f.paths.before;
  const label = "fixture-arm";
  for (const [key, suffix] of Object.entries({ before: "native-inputs-before", after: "native-inputs-after",
    output: "native-inputs-verified", "writer-receipt": "native-writer" })) {
    f.paths[key] = join(f.privateDir, `${label}.${suffix}.json`);
  }
  renameSync(originalBefore, f.paths.before);
  symlinkSync(new URL(".", import.meta.url).pathname, join(f.root, "android/app/scripts"));
  write(join(f.root, "arm-identifiers"), `${label}\nfixture-build\n`);
  const env = { ...f.env, ROOT: f.root, RUN_DIR: f.root, GOMAXPROCS: "1", NATIVE_PROFILE_RATE: "65536" };
  const restore = documentedNativeBlock("# NATIVE-CONTEXT:");
  const writer = documentedNativeBlock("# WRITER executor call:");
  const consumer = documentedNativeBlock("# CONSUMER executor call:");
  return { ...f, env, label, restore, writer, consumer,
    runBlock(block, extra = {}) { return runFixtureCommand(f, "zsh", ["-fc", `set -eu\n${restore}\n${block}`],
      { cwd: f.root, env: { ...env, ...extra }, encoding: "utf8", timeout: 20000 }); } };
}

test("xRWdea: outer zsh readarray fails before Bash writer exec, with no native child or receipt", async t => {
  const f = documentedWriterFixture(t);
  const old = await runFixtureCommand(f, "zsh", ["-fc", `set -eu\nreadarray -t arm < "$RUN_DIR/arm-identifiers"\n${f.writer}`],
    { cwd: f.root, env: f.env, encoding: "utf8", timeout: 3000 });
  assert.notEqual(old.status, 0); assert.match(old.stderr, /command not found: readarray/);
  assert.equal(existsSync(f.paths["writer-receipt"]), false);
  assert.equal(existsSync(join(f.privateDir, `${f.label}.native-writer.stdout`)), false);
});

test("exact documented scalar restore, writer and consumer run from separate default-zsh calls including spaced paths", async t => {
  const f = documentedWriterFixture(t);
  assert.doesNotMatch(`${f.restore}\n${f.writer}\n${f.consumer}`, /\b(?:readarray|mapfile|eval)\b|bash\s+-lc/);
  const built = await f.runBlock(f.writer); assert.equal(built.status, 0, fixtureCommandDiagnostic(built));
  const before = JSON.parse(readFileSync(f.paths.before));
  const receipt = requireNativeWriterReceipt(f.paths, before);
  assert.equal(receipt.buildId, "fixture-build"); assert.equal(receipt.profileRate, 65536);
  const marker = join(f.privateDir, "consumer-marker");
  const consumerScript = join(f.root, "consumer fixture.sh");
  write(consumerScript, `#!/bin/bash\nset -Eeuo pipefail\n` +
    `test -s ${JSON.stringify(f.paths.after)}\ntest -s ${JSON.stringify(f.paths.output)}\n` +
    `printf '%s' assembled-after-proof > ${JSON.stringify(marker)}\n`);
  // No variables from the first zsh invocation survive this separate process.
  const consumed = await f.runBlock(f.consumer, { NATIVE_CONSUMER_SCRIPT: consumerScript });
  assert.equal(consumed.status, 0, fixtureCommandDiagnostic(consumed));
  assert.equal(readFileSync(marker, "utf8"), "assembled-after-proof");
  assert.equal(requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies).buildOwner, "fixture-owner");
});

test("WhH7v8: documented writer and consumer accept intact canonical log bindings through a tmp-style ancestor alias", async t => {
  const f = documentedWriterFixture(t); const alias = join(f.root, "tmp-alias"); symlinkSync(f.root, alias);
  const built = await f.runBlock(f.writer, { RUN_DIR: alias }); assert.equal(built.status, 0, fixtureCommandDiagnostic(built));
  const receipt = JSON.parse(readFileSync(f.paths["writer-receipt"]));
  assert.equal(dirname(receipt.stdout.path), f.privateDir, "writer hashes retain canonical log paths");
  assert.notEqual(dirname(receipt.stdout.path), join(alias, "private"));
  const options = { before: join(alias, "private", `${f.label}.native-inputs-before.json`),
    "writer-receipt": join(alias, "private", `${f.label}.native-writer.json`) };
  const before = JSON.parse(readFileSync(f.paths.before)); const output = readFileSync(receipt.stdout.path);
  write(receipt.stdout.path, Buffer.concat([output, Buffer.from("changed\n")]));
  assert.throws(() => requireNativeWriterReceipt(options, before), /native-writer-log-binding-mismatch/);
  write(receipt.stdout.path, output); chmodSync(receipt.stdout.path, 0o644);
  assert.throws(() => requireNativeWriterReceipt(options, before), /native-writer-log-binding-mismatch/);
  chmodSync(receipt.stdout.path, 0o600);
  const preserved = `${receipt.stdout.path}.preserved`; renameSync(receipt.stdout.path, preserved); symlinkSync(preserved, receipt.stdout.path);
  assert.throws(() => requireNativeWriterReceipt(options, before), /native-writer-log-binding-mismatch/);
  rmSync(receipt.stdout.path); renameSync(preserved, receipt.stdout.path);
  const marker = join(f.privateDir, "consumer-marker"); const consumerScript = join(f.root, "alias-consumer.sh");
  write(consumerScript, `#!/bin/bash\nset -Eeuo pipefail\n` +
    `test -s ${JSON.stringify(f.paths.after)}\ntest -s ${JSON.stringify(f.paths.output)}\n` +
    `printf '%s' assembled-after-proof > ${JSON.stringify(marker)}\n`);
  const consumed = await f.runBlock(f.consumer, { RUN_DIR: alias, NATIVE_CONSUMER_SCRIPT: consumerScript });
  assert.equal(consumed.status, 0, fixtureCommandDiagnostic(consumed));
  assert.equal(readFileSync(marker, "utf8"), "assembled-after-proof");
  assert.equal(requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies).buildOwner, "fixture-owner");
});

test("documented scalar restore rejects missing, blank, incomplete and extra-line arm records before writer spawn", async t => {
  const f = documentedWriterFixture(t); const identifiers = join(f.root, "arm-identifiers");
  for (const record of [null, "", "fixture-arm\n", "fixture-arm\nfixture-build", "\nfixture-build\n", "fixture-arm\n\n",
    "fixture-arm\nfixture-build\nthird\n", "fixture-arm\nfixture-build\nthird", "fixture-arm\nfixture-build\n\n"]) {
    if (record === null) rmSync(identifiers); else write(identifiers, record);
    const rejected = await f.runBlock(f.writer);
    assert.equal(rejected.status, 2);
    assert.equal(rejected.stderr, "native launch failed: invalid-arm-context-no-spawn\n");
    assert.equal(existsSync(f.paths["writer-receipt"]), false);
    assert.equal(existsSync(join(f.privateDir, `${f.label}.native-writer.stdout`)), false);
    assert.equal(existsSync(f.paths.after), false); assert.equal(existsSync(f.paths.output), false);
  }
});


test("physical frozen arm capture refuses the missing arm-local Warp executable", t => {
  const f = fixture(t);
  const path = join(f.root, "warp/warpctl/build", f.hostOS, f.hostArch, "warpctl");
  rmSync(path);
  // A candidate/PATH tool is not an acceptable substitute for the control arm.
  write(join(f.root, "tools/warpctl"), "unattested candidate executable");
  assert.throws(() => f.capture("before"), /native-build-tool-unavailable/);
});

test("Warp host closure preserves each supported platform and an independent module graph", t => {
  for (const hostOS of ["darwin", "linux"]) for (const hostArch of ["amd64", "arm64"]) {
    const f = fixture(t); f.hostOS = hostOS; f.hostArch = hostArch;
    const value = f.capture("before");
    const host = value.inputs.hostTool;
    assert.equal(host.binary.path, join(f.root, "warp/warpctl/build", hostOS, hostArch, "warpctl"));
    assert.equal(host.goEnvironment.GOMOD, join(f.root, "warp/go.mod"));
    assert.equal(host.goEnvironment.GOOS, hostOS); assert.equal(host.goEnvironment.GOARCH, hostArch);
    assert.equal(host.modules.find(module => module.path === GLOG).version, "v9.0.0");
    assert.equal(value.inputs.modules.find(module => module.path === GLOG).version, "v0.0.1");
    assert.ok(host.codeInputs.some(file => file.kind === "embed"));
    assert.ok(host.codeInputs.some(file => file.module === "std"));
    assert.equal(host.repositories[0].directory, join(f.root, "warp"));
    assert.equal(validateNativeManifest(value), true);
  }
  const f = fixture(t); f.hostOS = "windows";
  assert.throws(() => f.capture("before"), /unsupported-native-host-platform/);
});

test("Warp and adjacent native inputs are rechecked before writer and consumer", t => {
  for (const relative of ["warp/warpctl/main.go", "warp/warpctl/resource.txt", "warp/go.mod", "warp/go.sum",
    "warp-dep/log.go", "warp-dep/go.mod", "warp/warpctl/build/darwin/arm64/warpctl",
    "sdk/build/gomobile-bind-retry.sh", "tools/checksec",
    "android-sdk/ndk/29.0.14206865/toolchains/llvm/prebuilt/fixture/bin/llvm-objcopy"]) {
    const f = fixture(t); json(f.paths.before, f.capture("before")); f.writerReceipt();
    const path = join(f.root, relative); write(path, readFileSync(path, "utf8") + "changed\n");
    assert.throws(() => requireNativeBeforeWriter({ ...f.options, before: f.paths.before }, f.dependencies),
      /native-inputs-changed-before-writer/, relative);
    assert.throws(() => prepareNativeConsumer({ ...f.paths, root: f.root },
      { ...f.dependencies, consumerLock: () => true }), /native-inputs-changed-across-build/, relative);
    assert.equal(existsSync(f.paths.output), false, "a mutated tool/source cannot publish consumer proof");
  }
});

test("version context binds actual optional files and refuses drift before either native pass", t => {
  const f = fixture(t); json(f.paths.before, f.capture("before")); f.writerReceipt();
  const original = JSON.parse(readFileSync(f.paths.before)).inputs.versionContext;
  assert.equal(original.versionHome, f.versionHome);
  assert.equal(original.versionMode, "version-file"); assert.equal(original.versionCodeMode, "version-file");
  assert.equal(original.files[1].present, false);
  assert.equal(JSON.stringify(original).includes("fixture-version"), false, "version values are not retained in evidence");
  json(join(f.versionHome, "version.json"), { stagedVersion: "changed", stagedVersionCode: 56780 });
  assert.throws(() => requireNativeBeforeWriter({ ...f.options, before: f.paths.before }, f.dependencies),
    /native-inputs-changed-before-writer/);
  assert.throws(() => prepareNativeConsumer({ ...f.paths, root: f.root }, { ...f.dependencies, consumerLock: () => true }),
    /native-inputs-changed-across-build/);
  assert.equal(existsSync(f.paths.output), false);
});

test("properties override and explicit clock fallback remain distinct version contexts", t => {
  const f = fixture(t);
  delete f.dependencies.env.WARP_VERSION_HOME;
  const absent = f.capture("before").inputs.versionContext;
  assert.equal(absent.versionHome, f.root); assert.equal(absent.versionMode, "clock-host-fallback");
  assert.equal(absent.versionCodeMode, "clock-fallback"); assert.equal(absent.files[2].present, false);
  write(join(f.root, "android/app/local.properties"),
    "warp.version = fixture\\\n  -property\nwarp.version_code: 12340\nsdk.dir=" + f.androidSdk + "\n");
  const override = f.capture("after").inputs.versionContext;
  assert.equal(override.versionMode, "property"); assert.equal(override.versionCodeMode, "property");
  assert.equal(override.usesWarp, false); assert.equal(override.files.length, 1);
  json(join(f.root, "warp.json"), { ignored: "must not be emitted" });
  assert.deepEqual(f.capture("after").inputs.versionContext, override);
  rmSync(join(f.root, "android/app/local.properties"));
  for (const [stagedVersion, expected] of [[undefined, "clock-host-fallback"], [null, "clock-host-fallback"],
    ["local", "clock-host-fallback"], ["", "version-file"], ["fixed", "version-file"]]) {
    json(join(f.root, "version.json"), { stagedVersion });
    const context = f.capture("after").inputs.versionContext;
    assert.equal(context.versionMode, expected, "match Warp nil/local/empty/nonempty semantics");
    assert.equal(context.versionCodeMode, "clock-fallback");
  }
});

test("NDK writer selection and consumer strip override have independent tool identities", t => {
  const f = fixture(t);
  write(join(f.root, "android/app/local.properties"), "sdk.dir=" + f.androidSdk + "\n");
  f.dependencies.env.ANDROID_HOME = join(f.root, "unselected-sdk");
  const other = join(f.root, "consumer-ndk");
  const strip = join(other, "toolchains/llvm/prebuilt/fixture/bin/llvm-strip");
  write(strip, "fixture separate strip"); chmodSync(strip, 0o700);
  f.options["strip-ndk"] = other;
  const value = f.capture("before");
  assert.equal(value.inputs.ndk.writerNdk, f.ndk); assert.equal(value.inputs.ndk.stripNdk, other);
  assert.equal(value.inputs.ndk.stripOverride, other);
  assert.equal(value.inputs.ndk.tools.find(tool => tool.name === "llvm-strip").invocationPath, strip);
  json(f.paths.before, value);
  assert.equal(requireNativeBeforeWriter({ ...f.options, before: f.paths.before }, f.dependencies).inputHash, value.inputHash);
  write(strip, "changed strip");
  assert.throws(() => requireNativeBeforeWriter({ ...f.options, before: f.paths.before }, f.dependencies),
    /native-inputs-changed-before-writer/);
});

test("NDK missing, ambiguous, or substituted postprocessing tools cannot be attested", t => {
  for (const kind of ["missing", "ambiguous", "version", "strip-symlink"]) {
    const f = fixture(t);
    const path = join(f.ndk, "toolchains/llvm/prebuilt/fixture/bin/llvm-objcopy");
    if (kind === "missing") rmSync(path);
    if (kind === "ambiguous") write(join(f.ndk, "another/llvm-objcopy"), "ambiguous first find result");
    if (kind === "version") write(join(f.ndk, "source.properties"), "Pkg.Revision=0.0.0\n");
    if (kind === "strip-symlink") {
      json(f.paths.before, f.capture("before"));
      const strip = join(dirname(path), "llvm-strip");
      rmSync(strip); const other = join(dirname(path), "other-tool");
      write(other, "changed strip target"); chmodSync(other, 0o700); symlinkSync("other-tool", strip);
      assert.throws(() => requireNativeBeforeWriter({ ...f.options, before: f.paths.before }, f.dependencies),
        /native-inputs-changed-before-writer/);
    } else assert.throws(() => f.capture("before"), /(?:one-selected-native-objcopy-and-strip-required|native-writer-ndk-version-mismatch)/);
  }
});

test("selected mobile tools require actual embedded frozen compiler and exact package/module pins", t => {
  const f = fixture(t); const original = f.capture("before");
  assert.equal(original.inputs.mobileTools.length, 3);
  for (const row of original.inputs.mobileTools) {
    assert.equal(row.sha256, original.inputs.tools.find(tool => tool.name === row.name).sha256);
    assert.equal(row.buildInfo.GoVersion, "go1.fixture");
  }
  for (const kind of ["stale", "missing", "package", "module", "version", "replacement"]) {
    f.mobileInfo = name => {
      const info = structuredClone(original.inputs.mobileTools.find(row => row.name === name).buildInfo);
      if (kind === "stale") info.GoVersion = "go1.old";
      if (kind === "missing") return {};
      if (kind === "package") info.Path = "not-the-executed-package";
      if (kind === "module") info.Main.Path = "another-module";
      if (kind === "version") info.Main.Version = "v0.0.0-wrong";
      if (kind === "replacement") info.Main.Replace = { Path: "/unattested/source" };
      return info;
    };
    assert.throws(() => f.capture("before"), /native-mobile-tool-build-metadata-mismatch/, kind);
  }
  delete f.mobileInfo;
  assert.equal(f.capture("after").inputHash, original.inputHash);
  const queries = f.commands.filter(call => call.args[0] === "version");
  assert.ok(queries.length > 3);
  for (const call of queries) {
    assert.equal(call.command, join(f.root, "std/bin/go"));
    assert.deepEqual(call.args.slice(0, 3), ["version", "-m", "-json"]);
    assert.ok(original.inputs.tools.some(tool => tool.path === call.args[3] &&
      ["gomobile", "gobind", "checksec"].includes(tool.name)));
  }
});


test("native capture CLI binds mobile compiler metadata to PATH order for every selected tool", async t => {
  for (const name of ["gomobile", "gobind", "checksec"]) {
    const f = fixture(t); const env = prepareCommandFixture(f);
    const selected = JSON.parse(readFileSync(f.paths.before, "utf8"));
    const selectedTools = join(f.root, "tools"); const ambientTools = join(f.root, "ambient-tools");
    const staleTool = join(ambientTools, name);
    write(staleTool, `stale fixture tool ${name}\n`); chmodSync(staleTool, 0o700);
    const staleInfo = structuredClone(selected.inputs.mobileTools.find(row => row.name === name).buildInfo);
    staleInfo.GoVersion = "go1.old";
    const tablePath = join(f.root, "metadata.json");
    const table = JSON.parse(readFileSync(tablePath, "utf8"));
    table[JSON.stringify([join(f.root, "std/bin/go"), ["version", "-m", "-json", staleTool], f.cwd, null])] =
      JSON.stringify(staleInfo);
    json(tablePath, table);

    const capture = (path, output) => runFixtureCommand(f, process.execPath, [
      new URL("./physical_native_provenance.mjs", import.meta.url).pathname, "capture",
      "--phase", "before", "--root", f.root, "--build-owner", "fixture-owner",
      "--build-id", "fixture-build", "--profile-rate", "65536", "--output", output,
    ], { cwd: f.root, env: { ...env, PATH: path }, encoding: "utf8", timeout: 20000 });

    // Only the compiler metadata differs; the exact package and module pins still match.
    const rejectedPath = join(f.privateDir, "stale-first.json");
    const rejected = await capture(`${ambientTools}:${selectedTools}:${process.env.PATH}`, rejectedPath);
    assert.equal(rejected.error, undefined, name);
    assert.equal(rejected.signal, null, name);
    assert.equal(rejected.status, 2, `${name}: ${rejected.stderr}`);
    assert.equal(rejected.stdout, "", name);
    assert.equal(rejected.stderr, "native input provenance failed: native-mobile-tool-build-metadata-mismatch\n", name);
    assert.equal(existsSync(rejectedPath), false, `${name}: refused inputs must not publish a manifest`);

    // Reorder the same paths without rebuilding, rewriting, or relaxing either tool's metadata.
    const acceptedPath = join(f.privateDir, "selected-first.json");
    const accepted = await capture(`${selectedTools}:${ambientTools}:${process.env.PATH}`, acceptedPath);
    assert.equal(accepted.error, undefined, name);
    assert.equal(accepted.signal, null, name);
    assert.equal(accepted.status, 0, `${name}: ${accepted.stderr}`);
    assert.equal(accepted.stderr, "", name);
    const manifest = JSON.parse(readFileSync(acceptedPath, "utf8"));
    assert.equal(manifest.inputHash, selected.inputHash, name);
    assert.equal(manifest.inputs.mobileTools.length, 3, name);
    for (const row of manifest.inputs.mobileTools) {
      const expected = selected.inputs.mobileTools.find(tool => tool.name === row.name);
      assert.equal(row.path, join(selectedTools, row.name), `${name}: ${row.name}`);
      assert.deepEqual(row, expected, `${name}: ${row.name}`);
    }
    assert.equal(hashNativeInputFile(staleTool).sha256, sha(`stale fixture tool ${name}\n`), name);
  }
});


test("selected Java properties honor escaped keys, Unicode, comments, duplicates and continuations", t => {
  const f = fixture(t);
  const selectedSdk = join(f.root, "selected-sdk#suffix");
  mkdirSync(selectedSdk, { mode: 0o700 });
  const escapedSdk = join(f.root, "selected-sdk").replaceAll("/", "\\u002f");
  write(join(f.root, "android/app/local.properties"),
    " # a comment ending in backslash does not continue\\\r\n" +
    "sdk.dir=" + escapedSdk + "\\\r\n#suffix\r\n" +
    "ndk.dir : " + f.ndk + "\r\n" +
    "warp\\.version=old\r\nwarp.version: selected\\\r\n#-property\r\n" +
    "warp.version_code=12340\r\nignored.private=value\\u0020not-retained\r\n");
  f.dependencies.env.ANDROID_HOME = join(f.root, "must-not-select-ambient-sdk");
  const value = f.capture("before");
  assert.equal(value.inputs.ndk.sdkRoot, selectedSdk, "a continued # is part of the selected SDK path");
  assert.equal(value.inputs.ndk.writerNdk, f.ndk);
  assert.equal(value.inputs.versionContext.versionMode, "property");
  assert.equal(value.inputs.versionContext.versionCodeMode, "property");
  assert.equal(JSON.stringify(value).includes("not-retained"), false);
  write(join(f.root, "android/app/local.properties"), "sdk.dir=\\uZZZZ\n");
  assert.throws(() => f.capture("before"), /native-properties-invalid/);
});

test("summary rehash cannot hide omitted host closure, runtime, tool identity or native helpers", t => {
  const f = fixture(t); const original = f.capture("before");
  for (const mutate of [
    m => delete m.inputs.hostTool, m => delete m.inputs.hostTool.binary,
    m => { m.inputs.hostTool.binary.path = join(f.root, "candidate/warpctl"); },
    m => { m.inputs.hostTool.modules.pop(); }, m => { m.inputs.hostTool.moduleInputs.pop(); },
    m => { m.inputs.hostTool.codeInputs.pop(); }, m => { m.inputs.hostTool.packageSelections.pop(); },
    m => { m.inputs.hostTool.resolvedModuleGraph.pop(); }, m => { m.inputs.hostTool.repositories = []; },
    m => { delete m.inputs.hostTool.goEnvironment.GOWORK; }, m => delete m.inputs.versionContext,
    m => { m.inputs.versionContext.files.pop(); }, m => delete m.inputs.ndk,
    m => { m.inputs.ndk.tools.pop(); }, m => delete m.inputs.mobileTools,
    m => { m.inputs.mobileTools[0].path = join(f.root, "unexecuted-tool"); },
    m => { m.inputs.mobileTools[0].sha256 = "0".repeat(64); },
    m => { m.inputs.tools = m.inputs.tools.filter(tool => tool.name !== "checksec"); },
    m => { m.inputs.buildInputs = m.inputs.buildInputs.filter(file => !file.path.endsWith("/gomobile-bind-retry.sh")); },
  ]) {
    const changed = structuredClone(original); mutate(changed); rehash(changed);
    assert.throws(() => validateNativeManifest(changed), undefined, String(mutate));
  }
});


// Synthetic binaries are sufficient here: Go's existing consumer tests own
// ZIP/JNI linkage. These cases exercise publication and every real proof reader.
function retainedArtifacts(f, paths, profile) {
  const before = JSON.parse(readFileSync(paths.before));
  const directory = dirname(paths.output);
  const files = {};
  for (const name of ["app.apk", "test.apk", "sdk.aar"]) {
    const path = join(directory, name);
    write(path, before.buildId + ":" + name);
    files[name] = { path, sha256: hashNativeInputFile(path).sha256 };
  }
  write(join(f.cwd, "android/URnetworkSdk.aar"), readFileSync(files["sdk.aar"].path));
  const pairPath = join(directory, "apk-pair.json");
  json(pairPath, { type: "physical-apk-pair", schemaVersion: 1, buildId: before.buildId, abi: "arm64-v8a",
    app: { ...files["app.apk"], packageName: "com.bringyour.network" },
    test: { ...files["test.apk"], packageName: "com.bringyour.network.test" } });
  const binaryPath = join(directory, "binary-provenance.json");
  json(binaryPath, { build_id: before.buildId, profile, profile_rate: before.profileRate, files,
    linkage: { "arm64-v8a": { aar_sha256: "a".repeat(64), apk_sha256: "b".repeat(64) },
      "armeabi-v7a": { aar_sha256: "c".repeat(64) }, x86_64: { aar_sha256: "d".repeat(64) } },
    apk_selection: { path: pairPath, sha256: hashNativeInputFile(pairPath).sha256 } });
  return { root: f.root, proof: paths.output, "writer-receipt": paths["writer-receipt"],
    "binary-provenance": binaryPath, output: join(directory, "retained-proof.json") };
}

function retainedGeneration(f, profile = "ios-memory-audit-v2", generation = "first", publish = true) {
  const directory = join(f.root, generation);
  mkdirSync(directory, { mode: 0o700 });
  const paths = { before: join(directory, "before.json"), after: join(directory, "after.json"),
    output: join(directory, "proof.json"), "writer-receipt": join(directory, "writer.json") };
  const buildId = "fixture-" + generation;
  const buildOwner = "owner-" + generation;
  write(join(f.cwd, "android/.build-owner"), buildOwner + "\n");
  const before = collectNativeInputs({ ...f.options, "profile-rate": "0", "build-id": buildId, "build-owner": buildOwner }, f.dependencies);
  json(paths.before, before);
  const stdout = join(directory, "writer.stdout"), stderr = join(directory, "writer.stderr");
  write(stdout, "fixture writer joined\n"); write(stderr, "");
  json(paths["writer-receipt"], { type: "physical-native-writer", schemaVersion: 1, state: "terminal", eligible: true,
    childStarted: true, childExitCode: 0, signal: null, interrupted: false, root: f.root, buildId, buildOwner,
    ownership: writerOwnership(before),
    profileRate: 0, inputHash: before.inputHash, before: paths.before, beforeSha256: hashNativeInputFile(paths.before).sha256,
    memoryProfile: profile, maxWorkers: 1, workingDirectory: join(f.root, "android/app"),
    arguments: nativeWriterArguments(buildId, 0, profile, 1), sourceHashes: nativeWriterSourceHashes(),
    startedAtUnixMs: before.capturedAtUnixMs + 1, completedAtUnixMs: before.capturedAtUnixMs + 2,
    stdout: hashNativeInputFile(stdout), stderr: hashNativeInputFile(stderr) });
  const dependencies = { ...f.dependencies, consumerLock: root => assert.equal(root, f.root) };
  prepareNativeConsumer({ ...paths, root: f.root }, dependencies);
  const options = retainedArtifacts(f, paths, profile);
  if (publish) retainNativeConsumer(options, dependencies);
  return { paths, options, dependencies, buildId, buildOwner, inputHash: before.inputHash, directory };
}

test("retained native proof survives subsequent different-profile and same-profile output owners", t => {
  for (const nextProfile of ["android", "ios-memory-audit-v2"]) {
    const f = fixture(t), first = retainedGeneration(f);
    const expected = { buildId: first.buildId, inputHash: first.inputHash, buildOwner: first.buildOwner };
    assert.deepEqual(requireVerifiedNativeInputs(first.paths.output, first.buildId, f.dependencies), expected);
    assert.deepEqual(requireVerifiedNativeInputs(first.options.output, first.buildId, f.dependencies), expected);
    const second = retainedGeneration(f, nextProfile, "second");
    assert.deepEqual(requireVerifiedNativeInputs(second.options.output, second.buildId, f.dependencies),
      { buildId: second.buildId, inputHash: second.inputHash, buildOwner: second.buildOwner });
    assert.throws(() => requireVerifiedNativeInputs(first.paths.output, first.buildId, f.dependencies),
      /^Error: native-build-owner-mismatch$/, "the original proof must retain its current-output owner contract");
    t.diagnostic("validated successor " + nextProfile + "; original owner refused; retained first generation pending");
    assert.deepEqual(requireVerifiedNativeInputs(first.options.output, first.buildId, f.dependencies), expected,
      "the retained first artifact generation must remain usable after the second writer");
    assert.equal(readFileSync(join(f.cwd, "android/.build-owner"), "utf8"), second.buildOwner + "\n");
  }
});

test("retained native publication refuses lost locks owners profiles and incomplete artifacts", t => {
  for (const kind of ["lock-first", "lock-middle", "lock-last", "owner-before", "owner-during", "source",
    "live-aar", "writer-failed", "profile", "linkage", "existing"]) {
    const f = fixture(t), g = retainedGeneration(f, "ios-memory-audit-v2", "first", false);
    const mutate = (path, update) => { const value = JSON.parse(readFileSync(path)); update(value); json(path, value); };
    if (kind === "owner-before") write(join(f.cwd, "android/.build-owner"), "another-owner\n");
    if (kind === "source") write(join(f.root, "sdk/sdk.go"), "package changed\n");
    if (kind === "live-aar") write(join(f.cwd, "android/URnetworkSdk.aar"), "foreign output");
    if (kind === "writer-failed") mutate(g.paths["writer-receipt"], row => { row.childExitCode = 7; });
    if (kind === "profile") mutate(g.options["binary-provenance"], row => { row.profile = "android"; });
    if (kind === "linkage") mutate(g.options["binary-provenance"], row => { delete row.linkage.x86_64; });
    if (kind === "existing") write(g.options.output, "prior evidence\n");
    let checks = 0;
    const dependencies = { ...f.dependencies, consumerLock: () => {
      checks++;
      if (checks === ({ "lock-first": 1, "lock-middle": 2, "lock-last": 3 })[kind]) throw Error("fixture-lock-lost");
      if (kind === "owner-during" && checks === 2) write(join(f.cwd, "android/.build-owner"), "another-owner\n");
    } };
    const reason = kind.startsWith("lock-") ? /fixture-lock-lost/ : kind.startsWith("owner-") ? /native-build-owner-mismatch/ :
      kind === "source" ? /native-inputs-changed-after-build/ : kind === "live-aar" ? /retained-native-aar-not-current-output/ :
      kind === "writer-failed" ? /successful-native-writer-receipt-required/ : kind === "existing" ? /fresh-retained-native-proof-required/ :
      /retained-native-artifact-context-mismatch/;
    assert.throws(() => retainNativeConsumer(g.options, dependencies), reason, kind);
    if (kind === "existing") assert.equal(readFileSync(g.options.output, "utf8"), "prior evidence\n");
    else assert.equal(existsSync(g.options.output), false, kind);
  }
});

test("retained native readers reject changed artifacts proof chain profile and current source", t => {
  for (const kind of ["app.apk", "test.apk", "sdk.aar", "artifact-mode", "artifact-link", "writer", "original",
    "before", "after", "source", "profile", "build", "retained-hash", "retained-version", "retagged-v1", "missing-seal", "foreign-directory"]) {
    const f = fixture(t), g = retainedGeneration(f);
    assert.equal(requireVerifiedNativeInputs(g.options.output, g.buildId, f.dependencies).buildOwner, g.buildOwner, kind);
    const mutate = (path, update) => { const value = JSON.parse(readFileSync(path)); update(value); json(path, value); };
    let path = g.options.output;
    if (kind.endsWith(".apk") || kind === "sdk.aar") write(join(g.directory, kind), "changed retained artifact");
    if (kind === "artifact-mode") chmodSync(join(g.directory, "app.apk"), 0o644);
    if (kind === "artifact-link") { rmSync(join(g.directory, "app.apk")); symlinkSync(join(g.directory, "test.apk"), join(g.directory, "app.apk")); }
    if (kind === "writer") mutate(g.paths["writer-receipt"], row => { row.childExitCode = 7; });
    if (kind === "original") mutate(g.paths.output, row => { row.verifiedAtUnixMs++; });
    if (kind === "before" || kind === "after") mutate(g.paths[kind], row => { row.capturedAtUnixMs += 1000; });
    if (kind === "source") write(join(f.root, "connect/connect.go"), "package changed\n");
    if (kind === "profile") mutate(g.options["binary-provenance"], row => { row.profile = "android"; });
    if (kind === "build") mutate(g.options["binary-provenance"], row => { row.build_id = "foreign-build"; });
    if (kind === "retained-hash") mutate(path, row => { row.retainedArtifacts.sourceProof.sha256 = "0".repeat(64); });
    if (kind === "retained-version") mutate(path, row => { row.retainedArtifacts.schemaVersion = 3; });
    if (kind === "retagged-v1") mutate(path, row => { row.retainedArtifacts.schemaVersion = 2; });
    if (kind === "missing-seal") rmSync(path);
    if (kind === "foreign-directory") { path = join(f.privateDir, "retained-proof.json"); write(path, readFileSync(g.options.output)); }
    const reasons = { "artifact-mode": /private-retained-native-artifact-required/, "artifact-link": /private-retained-native-artifact-required/,
      writer: /successful-native-writer-receipt-required/, original: /retained-native-proof-context-mismatch/,
      before: /native-inputs-changed-across-build/, after: /native-input-proof-replaced/,
      source: /native-inputs-changed-after-build/, profile: /retained-native-artifact-context-mismatch/,
      build: /retained-native-artifact-context-mismatch/, "retained-hash": /retained-native-proof-replaced/,
      "retained-version": /retained-native-proof-required/, "retagged-v1": /retained-native-proof-replaced/,
      "missing-seal": /private-native-manifest-required/,
      "foreign-directory": /artifact-path-outside-directory/ };
    assert.throws(() => requireVerifiedNativeInputs(path, g.buildId, f.dependencies),
      reasons[kind] ?? /retained-native-artifact-changed/, kind);
  }
});

test("retained native shell publishes only after a successful joined consumer under the original lock", async t => {
  for (const [kind, location] of [["success", "root"], ["success", "nested"], ["success", "sdk"],
    ["nonzero", "nested"], ["owner-changed", "nested"], ["lock-replaced", "nested"]]) {
    const f = fixture(t); f.options["profile-rate"] = "0";
    const env = prepareCommandFixture(f);
    const caller = location === "root" ? f.root : location === "sdk" ? f.cwd : join(f.root, "consumer working directory");
    mkdirSync(caller, { recursive: true, mode: 0o700 });
    f.writerReceipt({ memoryProfile: "ios-memory-audit-v2",
      arguments: nativeWriterArguments("fixture-build", 0, "ios-memory-audit-v2", 1) });
    const options = retainedArtifacts(f, f.paths, "ios-memory-audit-v2");
    const pending = options["binary-provenance"] + ".pending";
    renameSync(options["binary-provenance"], pending);
    const marker = join(f.privateDir, "consumer-joined");
    const consumer = "const fs=require('node:fs');const [proof,seal,pending,binary,marker,sidecar,kind,caller]=process.argv.slice(1);" +
      "if(!fs.existsSync(proof)||fs.existsSync(seal)||fs.existsSync(binary))process.exit(44);" +
      "if(process.cwd()!==caller)process.exit(45);" +
      "fs.writeFileSync(marker,JSON.stringify({state:'consumer-reached',cwd:process.cwd()}),{mode:0o600});" +
      "if(kind==='nonzero')process.exit(7);" +
      "if(kind==='owner-changed')fs.writeFileSync(sidecar,'another-owner\\n');" +
      "if(kind==='lock-replaced'){const lock=process.env.URNETWORK_ANDROID_SDK_OUTPUT_LOCK_PATH;" +
      "fs.renameSync(lock,lock+'.replaced');fs.writeFileSync(lock,'replacement',{mode:0o600,flag:'wx'});}" +
      "fs.renameSync(pending,binary);";
    const result = await runFixtureCommand(f, "bash", [new URL("./physical_native_consumer.sh", import.meta.url).pathname,
      "--root", f.root, "--before", f.paths.before, "--after", f.paths.after, "--proof", f.paths.output,
      "--writer-receipt", f.paths["writer-receipt"], "--retained-proof", options.output, "--",
      process.execPath, "-e", consumer, f.paths.output, options.output, pending, options["binary-provenance"], marker,
      join(f.cwd, "android/.build-owner"), kind, caller], { cwd: caller, env, encoding: "utf8", timeout: 60000 });
    assert.equal(existsSync(marker), true, result.stderr);
    assert.deepEqual(JSON.parse(readFileSync(marker, "utf8")), { state: "consumer-reached", cwd: caller }, result.stderr);
    t.diagnostic("validated consumer " + kind + " from " + location + " with unchanged cwd; post-join seal pending");
    assert.equal(result.status, kind === "success" ? 0 : kind === "nonzero" ? 7 : 2, result.stderr);
    assert.equal(existsSync(options.output), kind === "success", kind);
    if (kind === "success") {
      assert.equal(requireVerifiedNativeInputs(options.output, "fixture-build", f.dependencies).buildOwner, "fixture-owner");
      assert.equal(result.stdout.trim().split("\n").length, 2);
    } else if (kind === "owner-changed") assert.match(result.stderr, /native-build-owner-mismatch/);
    else if (kind === "lock-replaced") assert.match(result.stderr, /output-lock-lost-no-retained-proof/);
  }
});

test("retained native proof preserves actual credential and instrumentation reader context", async t => {
  const f = fixture(t), first = retainedGeneration(f);
  retainedGeneration(f, "android", "second");
  const verifyNativeInputs = (path, buildId) => requireVerifiedNativeInputs(path, buildId, f.dependencies);
  const options = { serial: "fixture-device", label: "fixture-cell", "build-id": first.buildId,
    "native-inputs": first.options.output, "artifact-dir": first.directory,
    ownership: join(first.directory, "credential-owner.json"), output: join(first.directory, "staging.json") };
  const credentials = prepareCredentialOwnership(options, { verifyNativeInputs, ownershipToken: () => "a".repeat(32) });
  assert.equal(credentials.nativeInputHash, first.inputHash);
  assert.equal(credentials.nativeBuildOwner, first.buildOwner);
  const am = { serial: options.serial, label: options.label, "build-id": first.buildId, "native-inputs": first.options.output,
    owner: join(first.directory, "am-owner.json"), stdout: join(first.directory, "am.stdout"), stderr: join(first.directory, "am.stderr") };
  const child = new EventEmitter(); child.pid = process.pid + 1; child.kill = () => assert.fail("successful fixture must join");
  let spawnCount = 0, commandLine;
  const dependencies = { verifyNativeInputs, signals: new EventEmitter(),
    foreground: () => ({ inputTTY: true, outputTTY: true, processGroup: 100, foregroundGroup: 100 }),
    hostProcess: pid => ({ status: 0, stdout: pid + " S Mon Sep 21 10:11:12 2026 " +
      (pid === process.pid ? "/node /fixture/supervisor.mjs" : commandLine) + "\n" }),
    spawn: (command, args) => {
      assert.equal(command, "adb"); spawnCount++; commandLine = "/fixture/adb " + args.join(" ");
      queueMicrotask(() => { child.emit("spawn"); queueMicrotask(() => child.emit("close", 0, null)); });
      return child;
    } };
  assert.equal(await runInstrumentationSession(am, dependencies), 0);
  const owner = JSON.parse(readFileSync(am.owner));
  assert.equal(owner.nativeInputHash, credentials.nativeInputHash);
  assert.equal(owner.nativeBuildOwner, credentials.nativeBuildOwner);
  assert.equal(JSON.parse(readFileSync(am.owner + ".terminal.json")).state, "complete");
  assert.equal(spawnCount, 1);
  write(join(first.directory, "sdk.aar"), "changed");
  assert.throws(() => prepareCredentialOwnership(options, { verifyNativeInputs }), /retained-native-artifact-changed/);
  await assert.rejects(runInstrumentationSession({ ...am, owner: join(first.directory, "refused.json"),
    stdout: join(first.directory, "refused.stdout"), stderr: join(first.directory, "refused.stderr") }, dependencies),
    /retained-native-artifact-changed-no-spawn/);
  assert.equal(spawnCount, 1);
});

test("synthetic native CLI fixture isolates poisoned ambient GOFLAGS without changing its before capture", async t => {
  const inheritedEnv = { ...process.env, GOFLAGS: "-mod=readonly -p=1" };
  const f = fixture(t); const env = prepareCommandFixture(f, inheritedEnv); f.writerReceipt();
  const before = JSON.parse(readFileSync(f.paths.before));
  const marker = join(f.privateDir, "consumer-started");
  const result = await runFixtureCommand(f, "bash", [new URL("./physical_native_consumer.sh", import.meta.url).pathname,
    "--root", f.root, "--before", f.paths.before, "--after", f.paths.after, "--proof", f.paths.output,
    "--writer-receipt", f.paths["writer-receipt"], "--", process.execPath, "-e",
    "require('node:fs').writeFileSync(process.argv[1],'consumed',{mode:0o600})", marker],
  { cwd: f.root, env, encoding: "utf8", timeout: 20000 });
  assert.equal(result.status, 0, fixtureCommandDiagnostic(result));
  assert.equal(readFileSync(marker, "utf8"), "consumed");
  assert.equal(f.dependencies.env.GOFLAGS, "");
  assert.equal(env.GOFLAGS, "");
  assert.equal(inheritedEnv.GOFLAGS, "-mod=readonly -p=1", "fixture isolation must not mutate its caller");
  const after = JSON.parse(readFileSync(f.paths.after));
  assert.equal(before.inputs.goEnvironment.GOFLAGS, "");
  assert.equal(after.inputs.goEnvironment.GOFLAGS, "");
  assert.equal(after.inputHash, before.inputHash);
  assert.equal(requireVerifiedNativeInputs(f.paths.output, "fixture-build", f.dependencies).inputHash, before.inputHash);
});

test("real native writer rejects explicit unsupported GOFLAGS before Gradle spawn", async t => {
  for (const flags of ["-mod=readonly -p=1", "-overlay=fixture-overlay.json"]) {
    const f = writerFixture(t);
    const marker = join(f.privateDir, "gradle-started");
    write(join(f.root, "fake-gradle.mjs"),
      "import fs from 'node:fs';fs.writeFileSync(" + JSON.stringify(marker) + ",'started',{mode:0o600});\n");
    const result = await runFixtureCommand(f, "bash", f.args, {
      cwd: f.root, env: { ...f.env, GOFLAGS: flags }, encoding: "utf8", timeout: 15000,
    });
    assert.equal(result.error, undefined, flags); assert.equal(result.signal, null, flags);
    assert.equal(result.status, 2, flags);
    assert.equal(result.stdout, "", flags);
    assert.equal(result.stderr, "native writer failed: unsupported-native-goflags\n", flags);
    assert.equal(existsSync(marker), false, flags);
    assert.equal(existsSync(f.paths["writer-receipt"]), false, flags);
    assert.equal(existsSync(join(f.privateDir, "writer.stdout")), false, flags);
    assert.equal(existsSync(join(f.privateDir, "writer.stderr")), false, flags);
  }
});


// New attempt scope tests use actual retained proof readers and synthetic
// Go/Git metadata. No ADB, real credentials, source builds or network executes.
function attemptRetainedReaderOptions(f, generation, name) {
  const directory = join(f.root, name);
  mkdirSync(directory, { mode: 0o700 });
  return { serial: "synthetic-device", label: "synthetic-same-cell", "build-id": generation.buildId,
    "native-inputs": generation.options.output, "native-input-dir": generation.directory,
    "artifact-dir": directory, ownership: join(directory, "credential-owner.json"), output: join(directory, "staging.json"),
    owner: join(directory, "am-owner.json"), stdout: join(directory, "am.stdout"), stderr: join(directory, "am.stderr") };
}

function attemptRetainedReaderDependencies(f) {
  const child = new EventEmitter();
  child.pid = process.pid + 1; child.kill = () => assert.fail("synthetic successful child must join");
  let commandLine = "", spawnCount = 0;
  return { verifyNativeInputs: (path, buildId) => requireVerifiedNativeInputs(path, buildId, f.dependencies),
    signals: new EventEmitter(), foreground: () => ({ inputTTY: true, outputTTY: true, processGroup: 100, foregroundGroup: 100 }),
    hostProcess: pid => ({ status: 0, stdout: pid + " S Mon Sep 21 10:11:12 2026 " +
      (pid === process.pid ? "/node /synthetic/supervisor.mjs" : commandLine) + "\n" }),
    spawn: (command, args) => {
      assert.equal(command, "adb"); spawnCount++; commandLine = "/synthetic/adb " + args.join(" ");
      queueMicrotask(() => { child.emit("spawn"); queueMicrotask(() => child.emit("close", 0, null)); });
      return child;
    }, get spawnCount() { return spawnCount; } };
}

test("attempt owner: actual retained native proof feeds distinct credential and AM output owners", async t => {
  const f = fixture(t), generation = retainedGeneration(f);
  retainedGeneration(f, "android", "second");
  const retainedPaths = [generation.options.output, generation.paths.output, generation.paths.before, generation.paths.after,
    generation.paths["writer-receipt"], join(generation.directory,"app.apk"), join(generation.directory,"test.apk")];
  const original = new Map(retainedPaths.map(path => [path,readFileSync(path)]));
  const earlier = [];
  for (const name of ["synthetic-run-a","synthetic-run-b"]) {
    const options = attemptRetainedReaderOptions(f,generation,name), dependencies = attemptRetainedReaderDependencies(f);
    const context = prepareCredentialOwnership(options,{ verifyNativeInputs:dependencies.verifyNativeInputs,
      ownershipToken:() => "a".repeat(32) });
    assert.equal(context.label,"synthetic-same-cell");
    assert.equal(context.nativeInputHash,generation.inputHash); assert.equal(context.nativeBuildOwner,generation.buildOwner);
    assert.equal(await runInstrumentationSession(options,dependencies),0);
    assert.equal(dependencies.spawnCount,1);
    const owner=JSON.parse(readFileSync(options.owner)), terminal=JSON.parse(readFileSync(options.owner+".terminal.json"));
    assert.equal(owner.nativeInputHash,context.nativeInputHash); assert.equal(owner.nativeBuildOwner,context.nativeBuildOwner);
    assert.equal(terminal.state,"complete");
    earlier.push([options.owner,readFileSync(options.owner)]);
  }
  for(const [path,bytes] of [...original,...earlier]) assert.deepEqual(readFileSync(path),bytes,"immutable source or earlier evidence changed");
});

test("attempt owner: separate retained input root preserves actual source writer APK and proof rejection", async t => {
  for(const kind of ["app.apk","writer","source","relocated-proof"]) {
    const f=fixture(t), generation=retainedGeneration(f), options=attemptRetainedReaderOptions(f,generation,"attempt");
    const dependencies=attemptRetainedReaderDependencies(f);
    if(kind==="app.apk") write(join(generation.directory,"app.apk"),"changed retained bytes");
    if(kind==="writer") {
      const row=JSON.parse(readFileSync(generation.paths["writer-receipt"])); row.childExitCode=7; json(generation.paths["writer-receipt"],row);
    }
    if(kind==="source") write(join(f.root,"connect/connect.go"),"package changed\n");
    if(kind==="relocated-proof") {
      const foreign=join(f.root,"foreign-proof"); mkdirSync(foreign,{mode:0o700});
      options["native-input-dir"]=foreign; options["native-inputs"]=join(foreign,"retained-proof.json");
      write(options["native-inputs"],readFileSync(generation.options.output));
    }
    const reason=kind==="app.apk"?/retained-native-artifact-changed/:kind==="writer"?/successful-native-writer-receipt-required/:
      kind==="source"?/native-inputs-changed-after-build/:/artifact-path-outside-directory/;
    assert.throws(()=>prepareCredentialOwnership(options,{verifyNativeInputs:dependencies.verifyNativeInputs}),reason,kind);
    await assert.rejects(runInstrumentationSession(options,dependencies),reason,kind);
    assert.equal(dependencies.spawnCount,0); assert.equal(existsSync(options.owner),false); assert.equal(existsSync(options.stdout),false);
  }
});

test("attempt owner: explicit input directory cannot broaden mutable output or foreign directory custody", async t => {
  for(const kind of ["missing-explicit-root","wrong-root","symlink-root","foreign-owner","output-escape"]) {
    const f=fixture(t), generation=retainedGeneration(f), options=attemptRetainedReaderOptions(f,generation,"attempt");
    const dependencies=attemptRetainedReaderDependencies(f);
    if(kind==="missing-explicit-root") delete options["native-input-dir"];
    if(kind==="wrong-root") options["native-input-dir"]=f.privateDir;
    if(kind==="symlink-root") {
      const alias=join(f.root,"native-alias"); symlinkSync(generation.directory,alias); options["native-input-dir"]=alias;
    }
    if(kind==="foreign-owner") dependencies.directory={lstat:path=>{
      const stat=statSync(path);
      return path===generation.directory?Object.create(stat,{uid:{value:process.getuid()+1}}):stat;
    }};
    if(kind==="output-escape") {
      options.stderr=join(generation.directory,"escaped.stderr");
      options.ownership=join(generation.directory,"escaped-credential-owner.json");
    }
    const reason=kind==="symlink-root"?/artifact-directory-untrusted-type/:
      kind==="foreign-owner"?/artifact-directory-owner-mismatch/:/artifact-path-outside-directory/;
    if(kind!=="foreign-owner") {
      assert.throws(()=>prepareCredentialOwnership(options,{verifyNativeInputs:dependencies.verifyNativeInputs}),reason,kind);
    }
    await assert.rejects(runInstrumentationSession(options,dependencies),reason,kind);
    assert.equal(dependencies.spawnCount,0); assert.equal(existsSync(options.owner),false);
  }
});

test("attempt owner: replacing the separate native directory during verification cannot authorize spawn", async t => {
  for(const reader of ["credentials","instrumentation"]) {
    const f=fixture(t), generation=retainedGeneration(f), options=attemptRetainedReaderOptions(f,generation,"attempt");
    const dependencies=attemptRetainedReaderDependencies(f);
    dependencies.verifyNativeInputs=(path,buildId)=>{
      const native=requireVerifiedNativeInputs(path,buildId,f.dependencies);
      renameSync(generation.directory,generation.directory+"-retained");
      mkdirSync(generation.directory,{mode:0o700});
      return native;
    };
    if(reader==="credentials") assert.throws(()=>prepareCredentialOwnership(options,dependencies),/artifact-directory-replaced/);
    else await assert.rejects(runInstrumentationSession(options,dependencies),/artifact-directory-replaced-no-spawn/);
    assert.equal(dependencies.spawnCount,0); assert.equal(existsSync(options.stdout),false);
  }
});

test("explicit Pixel native retention seals the actual private A observation", t => {
  for (const disagreement of [false, true]) {
    const f = fixture(t);
    const generation = retainedGeneration(f, "ios-memory-audit-v2", "pixel", false);
    const binaryPath = generation.options["binary-provenance"];
    const binary = JSON.parse(readFileSync(binaryPath));
    const pairPath = binary.apk_selection.path;
    const pair = JSON.parse(readFileSync(pairPath));
    const apkScope = "hosted-h1-memsteady-pixel-wifi2-v1";
    const observationPath = join(generation.directory, "apk-devices.json");
    const observed = { type: "physical-apk-devices", schemaVersion: 2, apkScope, buildId: generation.buildId,
      reservationSha256: "1".repeat(64), observedAtUnixMs: 1,
      devices: [{ serial: "SYNTHETICDEVICEA", abis: ["arm64-v8a"], versions: { app: null, test: null } }] };
    json(observationPath, observed);
    if (disagreement) observed.devices[0].versions.app = 1;
    json(pairPath, { ...pair, schemaVersion: 2, apkScope, selectionPolicy: "pixel-wifi-build-only", installQualified: false, observed });
    json(binaryPath, { ...binary, apk_scope: apkScope, apk_selection: { path: pairPath, sha256: hashNativeInputFile(pairPath).sha256 },
      apk_observed: { path: observationPath, sha256: hashNativeInputFile(observationPath).sha256 } });
    if (disagreement) {
      assert.throws(() => retainNativeConsumer(generation.options, generation.dependencies), /retained-native-apk-observation-mismatch/);
      assert.equal(existsSync(generation.options.output), false);
      continue;
    }
    retainNativeConsumer(generation.options, generation.dependencies);
    const proof = JSON.parse(readFileSync(generation.options.output));
    assert.equal(proof.retainedArtifacts.schemaVersion, 2);
    assert.equal(proof.retainedArtifacts.apkObservation.sha256, hashNativeInputFile(observationPath).sha256);
    assert.equal(requireVerifiedNativeInputs(generation.options.output, generation.buildId, generation.dependencies).buildId, generation.buildId);
    const missingObservation = structuredClone(proof);
    delete missingObservation.retainedArtifacts.apkObservation;
    json(generation.options.output, missingObservation);
    assert.throws(() => requireVerifiedNativeInputs(generation.options.output, generation.buildId, generation.dependencies),
      /retained-native-proof-replaced/);
    json(generation.options.output, proof);
    write(observationPath, "{}");
    assert.throws(() => requireVerifiedNativeInputs(generation.options.output, generation.buildId, generation.dependencies),
      /retained-native-apk-observation-mismatch/);
  }
});

test("legacy native APK retention rejects a scoped observation marker", t => {
  const f = fixture(t);
  const generation = retainedGeneration(f, "ios-memory-audit-v2", "mixed", false);
  const binaryPath = generation.options["binary-provenance"];
  const binary = JSON.parse(readFileSync(binaryPath));
  const pairPath = binary.apk_selection.path;
  const pair = JSON.parse(readFileSync(pairPath));
  pair.observed = { schemaVersion: 2 };
  json(pairPath, pair);
  binary.apk_selection.sha256 = hashNativeInputFile(pairPath).sha256;
  json(binaryPath, binary);
  assert.throws(() => retainNativeConsumer(generation.options, generation.dependencies), /retained-native-apk-selection-mismatch/);
  assert.equal(existsSync(generation.options.output), false);
});
