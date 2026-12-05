#!/usr/bin/env node
// SPDX-License-Identifier: MPL-2.0
//
// The device checks' lan peer (DeviceChecksAcceptanceTest, android/test-main.sh):
// a tcp responder on the harness host that answers every connection with one
// banner line carrying this run's nonce and closes, so a device that reads the
// nonce proves its connection reached this host and no other. It serves
// nothing else and keeps no state; the nonce only identifies the run.
//
//   serve <ready-file> <log-file> <nonce>
//       listens on every address at an ephemeral port, writes the port to the
//       ready file, logs each connection's remote address, and exits on SIGTERM
//       or SIGINT, or after its lifetime bound.
//   host-address <device-cidr>...
//       prints the host's IPv4 address on a subnet the device is on, if any.
//   shared-address
//       prints the host's first IPv4 address in 100.64.0.0/10, if any.

import fs from "node:fs";
import net from "node:net";
import os from "node:os";
import { pathToFileURL } from "node:url";

// A protocol value: DeviceChecks.kt LAN_PEER_BANNER_PREFIX reads it.
export const BANNER_PREFIX = "URNETWORK-LAN-PEER ";

export function banner(nonce) {
  if (!/^[0-9a-f]{16,64}$/.test(nonce)) {
    throw new Error("the nonce must be 16-64 lowercase hex characters");
  }
  return `${BANNER_PREFIX}${nonce}\n`;
}

/** The 32-bit value of a dotted IPv4 literal, or null. */
export function ipv4Value(address) {
  const match = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(address);
  if (!match) return null;
  const octets = match.slice(1).map(Number);
  if (octets.some((octet) => octet > 255)) return null;
  return ((octets[0] << 24) >>> 0) + (octets[1] << 16) + (octets[2] << 8) + octets[3];
}

/** `a.b.c.d/n` as its network value and prefix length, or null. */
export function parseCidr(cidr) {
  const [address, length, extra] = String(cidr).split("/");
  if (extra !== undefined || length === undefined || !/^\d{1,2}$/.test(length)) return null;
  const value = ipv4Value(address);
  const prefixLength = Number(length);
  if (value === null || prefixLength > 32) return null;
  return { value, prefixLength };
}

export function inPrefix(address, value, prefixLength) {
  const addressValue = ipv4Value(address);
  if (addressValue === null) return false;
  if (prefixLength === 0) return true;
  const mask = (0xffffffff << (32 - prefixLength)) >>> 0;
  return ((addressValue & mask) >>> 0) === ((value & mask) >>> 0);
}

/**
 * The first host address that lies in a device network, for a phone whose
 * only path to the host is a shared subnet. A /32 or /31 device network has no
 * neighbor to share, and the host's own loopback is never a lan peer.
 */
export function chooseHostAddress(hostAddresses, deviceCidrs) {
  const networks = deviceCidrs.map(parseCidr).filter((network) => network && network.prefixLength < 31);
  for (const address of hostAddresses) {
    if (ipv4Value(address) === null || address.startsWith("127.")) continue;
    if (networks.some((network) => inPrefix(address, network.value, network.prefixLength))) {
      return address;
    }
  }
  return null;
}

const SHARED_ADDRESS_SPACE = parseCidr("100.64.0.0/10");

/** The host's first address in the shared address space (RFC 6598), or null. */
export function chooseSharedAddress(hostAddresses) {
  return hostAddresses.find((address) =>
    inPrefix(address, SHARED_ADDRESS_SPACE.value, SHARED_ADDRESS_SPACE.prefixLength)) ?? null;
}

function hostIpv4Addresses() {
  const addresses = [];
  for (const entries of Object.values(os.networkInterfaces())) {
    for (const entry of entries ?? []) {
      if (entry.family === "IPv4" || entry.family === 4) addresses.push(entry.address);
    }
  }
  return addresses;
}

// A responder the runner could not stop still exits: the longest acceptance
// run fits well inside this bound.
const SERVE_LIFETIME_MILLIS = 12 * 60 * 60 * 1000;

function serve(readyFile, logFile, nonce) {
  const line = banner(nonce);
  const log = fs.createWriteStream(logFile, { flags: "a", mode: 0o600 });
  const server = net.createServer((socket) => {
    log.write(`${new Date().toISOString()}\t${socket.remoteAddress}\t${socket.remotePort}\n`);
    socket.on("error", () => {});
    socket.end(line);
  });
  const stop = () => {
    server.close();
    log.end();
    process.exit(0);
  };
  process.on("SIGTERM", stop);
  process.on("SIGINT", stop);
  setTimeout(stop, SERVE_LIFETIME_MILLIS).unref();
  server.on("error", (error) => {
    process.stderr.write(`lan peer: ${error.message}\n`);
    process.exit(1);
  });
  server.listen({ port: 0, host: "0.0.0.0" }, () => {
    const { port } = server.address();
    fs.writeFileSync(`${readyFile}.tmp`, `${port}\n`, { mode: 0o600 });
    fs.renameSync(`${readyFile}.tmp`, readyFile);
  });
}

function main(argv) {
  const [command, ...args] = argv;
  switch (command) {
    case "serve":
      if (args.length !== 3) throw new Error("usage: serve <ready-file> <log-file> <nonce>");
      serve(args[0], args[1], args[2]);
      return;
    case "host-address": {
      const address = chooseHostAddress(hostIpv4Addresses(), args);
      if (address) process.stdout.write(`${address}\n`);
      return;
    }
    case "shared-address": {
      const address = chooseSharedAddress(hostIpv4Addresses());
      if (address) process.stdout.write(`${address}\n`);
      return;
    }
    default:
      throw new Error("usage: serve | host-address <cidr>... | shared-address");
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    main(process.argv.slice(2));
  } catch (error) {
    process.stderr.write(`${error.message}\n`);
    process.exit(2);
  }
}
