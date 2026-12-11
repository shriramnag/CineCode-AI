// Contact sheet of stills — the cheap way to LOOK at an edit before rendering it.
//   node stills.mjs <CompId> <sheet.jpg> t1 t2 ...        (times in seconds)
// env: NOBUNDLE=1 reuse the last bundle (only when the code did not change)
//      PUBLIC_DIR=public   folder that holds the footage
//      REMOTION_BROWSER=/path/to/headless_shell   use an already-installed Chromium
import { bundle } from "@remotion/bundler";
import { renderStill, selectComposition } from "@remotion/renderer";
import { execSync } from "child_process";
import fs from "fs";
import os from "os";
import path from "path";
const [comp, sheet, ...ts] = process.argv.slice(2);
if (!comp || !sheet || !ts.length) { console.error("usage: node stills.mjs <CompId> <sheet.jpg> t1 t2 ..."); process.exit(1); }
const dir = fs.mkdtempSync(path.join(os.tmpdir(), "stills_"));
const outDir = path.join(os.tmpdir(), "mg_bundle");
let serveUrl = outDir;
if (process.env.NOBUNDLE !== "1") {
  fs.rmSync(outDir, { recursive: true, force: true });
  serveUrl = await bundle({ entryPoint: "src/index.ts", outDir, publicDir: process.env.PUBLIC_DIR || "public" });
}
const browserExecutable = process.env.REMOTION_BROWSER || undefined;
const composition = await selectComposition({ serveUrl, id: comp, browserExecutable });
let i = 0;
for (const t of ts) {
  const frame = Math.min(composition.durationInFrames - 1, Math.round(parseFloat(t) * composition.fps));
  const out = `${dir}/s_${String(i++).padStart(3, "0")}.png`;
  await renderStill({ composition, serveUrl, output: out, frame, scale: 0.5, browserExecutable });
  execSync(`ffmpeg -nostdin -y -v error -i ${out} -vf "drawtext=text='${t}':x=8:y=8:fontsize=26:fontcolor=yellow:box=1:boxcolor=black@0.6" ${out}.l.png && mv ${out}.l.png ${out}`);
}
const cols = ts.length <= 2 ? ts.length : ts.length <= 4 ? 2 : 3;
const rows = Math.ceil(ts.length / cols);
execSync(`ffmpeg -nostdin -y -v error -pattern_type glob -i '${dir}/s_*.png' -vf "tile=${cols}x${rows}" -q:v 3 ${sheet}`);
console.log("ok", sheet);
process.exit(0);
