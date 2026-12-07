import { symlinkSync } from "node:fs";
import { delimiter, join } from "node:path";

// Retained shell bodies use bare node. Resolve it to this test's runtime,
// even when the runner supplied an absolute executable outside PATH.
export function fixtureNodeEnv(directory) {
  symlinkSync(process.execPath, join(directory, "node"));
  return { ...process.env, PATH: [directory, process.env.PATH].filter(Boolean).join(delimiter) };
}
