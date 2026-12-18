import test from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import fs from "node:fs";
import net from "node:net";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

import {
  BANNER_PREFIX,
  banner,
  chooseHostAddress,
  chooseSharedAddress,
  inPrefix,
  ipv4Value,
  parseCidr,
} from "./test-main-lan-peer.mjs";

const here = path.dirname(fileURLToPath(import.meta.url));

test("the banner names only a hex nonce", () => {
  assert.equal(banner("0123456789abcdef"), `${BANNER_PREFIX}0123456789abcdef\n`);
  for (const nonce of ["", "short", "0123456789ABCDEF", "0123456789abcdef\nx", "z".repeat(32)]) {
    assert.throws(() => banner(nonce));
  }
});

test("addresses and networks parse strictly", () => {
  assert.equal(ipv4Value("192.0.2.1"), 0xc0000201);
  assert.equal(ipv4Value("192.0.2.256"), null);
  assert.equal(ipv4Value("host.example"), null);
  assert.deepEqual(parseCidr("192.0.2.23/24"), { value: 0xc0000217, prefixLength: 24 });
  assert.equal(parseCidr("192.0.2.23"), null);
  assert.equal(parseCidr("192.0.2.23/33"), null);
  assert.equal(parseCidr("192.0.2.23/24/1"), null);
  assert.ok(inPrefix("100.127.255.254", ipv4Value("100.64.0.0"), 10));
  assert.ok(!inPrefix("100.128.0.1", ipv4Value("100.64.0.0"), 10));
  assert.ok(inPrefix("203.0.113.9", 0, 0));
});

test("a phone gets the host address on the subnet they share", () => {
  const host = ["127.0.0.1", "198.51.100.1", "192.0.2.89"];
  assert.equal(chooseHostAddress(host, ["192.0.2.23/24"]), "192.0.2.89");
  assert.equal(chooseHostAddress(host, ["10.40.1.5/16", "198.51.100.77/24"]), "198.51.100.1");
  // no shared subnet, a point-to-point or cellular /32, and loopback are no lan peer
  assert.equal(chooseHostAddress(host, ["203.0.113.5/24"]), null);
  assert.equal(chooseHostAddress(host, ["192.0.2.89/32"]), null);
  assert.equal(chooseHostAddress(["127.0.0.1"], ["127.0.0.5/8"]), null);
  assert.equal(chooseHostAddress(host, ["not-a-cidr"]), null);
});

test("the shared address space is found only inside 100.64.0.0/10", () => {
  assert.equal(chooseSharedAddress(["192.0.2.89", "100.100.1.2"]), "100.100.1.2");
  assert.equal(chooseSharedAddress(["100.63.255.1", "100.128.0.1"]), null);
});

test("serve answers each connection with the nonce until it is stopped", async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "lan-peer-test-"));
  const ready = path.join(dir, "ready");
  const log = path.join(dir, "log");
  const nonce = "00112233445566778899aabbccddeeff";
  const child = spawn(process.execPath, [path.join(here, "test-main-lan-peer.mjs"), "serve", ready, log, nonce], {
    stdio: "ignore",
  });
  try {
    const deadline = Date.now() + 10_000;
    while (!fs.existsSync(ready)) {
      if (Date.now() > deadline) throw new Error("the lan peer did not become ready");
      await new Promise((resolve) => setTimeout(resolve, 20));
    }
    const port = Number(fs.readFileSync(ready, "utf8").trim());
    assert.ok(port > 0);
    const received = await new Promise((resolve, reject) => {
      const socket = net.connect({ host: "127.0.0.1", port });
      let data = "";
      socket.on("data", (chunk) => { data += chunk; });
      socket.on("end", () => resolve(data));
      socket.on("error", reject);
    });
    assert.equal(received, `${BANNER_PREFIX}${nonce}\n`);
  } finally {
    const exited = new Promise((resolve) => child.on("exit", resolve));
    child.kill("SIGTERM");
    assert.equal(await exited, 0);
  }
  assert.match(fs.readFileSync(log, "utf8"), /\t127\.0\.0\.1\t\d+\n/);
  fs.rmSync(dir, { recursive: true, force: true });
});
