"use strict";

const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { execFileSync } = require("node:child_process");

const root = path.resolve(__dirname, "..");

function collectJsFiles(dir) {
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      if (entry.name === "node_modules" || entry.name === ".git") continue;
      out.push(...collectJsFiles(full));
    } else if (entry.name.endsWith(".js") || entry.name.endsWith(".mjs") || entry.name.endsWith(".cjs")) {
      out.push(full);
    }
  }
  return out;
}

function main() {
  // 1. Verify CineCode-AI branding & absence of bloated docs/design folders
  assert.equal(fs.existsSync(path.join(root, "docs")), false, "Bloat docs/ must stay omitted");
  assert.equal(fs.existsSync(path.join(root, "design")), false, "Bloat design/ must stay omitted");

  const pkg = JSON.parse(fs.readFileSync(path.join(root, "package.json"), "utf8"));
  assert.equal(pkg.name, "cinecode-ai-desktop");
  assert.equal(pkg.productName, "CineCode-AI");
  assert.equal(pkg.build.appId, "ai.cinecod.desktop");
  assert.ok(pkg.homepage.includes("shriramnag/CineCode-AI"), "Homepage must point to CineCode-AI");

  // 2. Verify syntax of every JS file under app/ and bin/
  const jsFiles = [
    ...collectJsFiles(path.join(root, "app")),
    ...collectJsFiles(path.join(root, "bin")),
  ];
  for (const f of jsFiles) {
    execFileSync(process.execPath, ["--check", f], { stdio: "pipe" });
  }

  // 3. Exercise core safety cost & command validation logic (zero external deps)
  const { cost, named, needsHand } = require("../app/controls/cost");
  assert.equal(named("Pay Now"), "pay");
  assert.equal(named("Delete Account"), "delete");
  assert.equal(named("भुगतान करें"), "pay");
  assert.equal(named("Order History"), null);
  assert.equal(
    cost({ action: "click", effect: "none" }, { item: { name: "Send Message" }, app: null }),
    "send"
  );
  assert.equal(needsHand({ action: "click" }, "pay", { name: "Pay" }), true);

  // 4. Run zero-dependency input-guard unit test suite
  execFileSync(process.execPath, ["--test", path.join(root, "test/input-guard.test.js")], {
    stdio: "inherit",
  });

  console.log(
    `[CineCode-AI Desktop Gate OK] Verified ${jsFiles.length} JS modules, branding, safety cost engine, and input-guard suite.`
  );
}

main();
