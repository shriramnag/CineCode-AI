#!/usr/bin/env node
const { main } = require("../app/headless/cli");

// CineCode-AI Desktop CLI entrypoint
main().then((code) => process.stdout.write("", () => process.exit(code)));
