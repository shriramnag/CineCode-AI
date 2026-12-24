import { Config } from "@remotion/cli/config";
import fs from "node:fs";
import path from "node:path";
Config.setEntryPoint("./src/index.ts");
// auto-detect a pre-installed headless Chromium (cloud); otherwise Remotion downloads its own
const find = (dir: string, depth = 0): string | null => {
  try {
    for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
      const p = path.join(dir, e.name);
      if (e.isFile() && e.name === "chrome-headless-shell") return p;
      if (e.isDirectory() && depth < 3) { const r = find(p, depth + 1); if (r) return r; }
    }
  } catch { /* unreadable entry: skip */ }
  return null;
};
const found = fs.existsSync("/opt/pw-browsers") ? find("/opt/pw-browsers") : null;
if (found) Config.setBrowserExecutable(found);
Config.setVideoImageFormat("jpeg"); Config.setJpegQuality(92);
