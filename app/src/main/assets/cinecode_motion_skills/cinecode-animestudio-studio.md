---
name: cinecode-animestudio-studio
description: Deterministic 2D/2.5D cartoon & anime animation engine (MIT, upstream denerFernandes/animeStudio) integrated for Android WebView & Desktop (Tauri v2) inside CineCode-AI & MYRAA. Use whenever user asks for animeStudio, toon.json characters, IK/physics cartoon rigs, scene.json animations, SVG-to-video export, or Desktop/Android anime studio builds.
---

Read the matching skill under `cinecode-animestudio-studio/`:
- Engine, CLI & video pipeline: `cinecode-animestudio-studio/animestudio/SKILL.md`
- Characters, IK rigs & SVG/PSD import: `cinecode-animestudio-studio/animestudio-characters/SKILL.md`
- Motion, clips & acting: `cinecode-animestudio-studio/animestudio-animation/SKILL.md`
- Sets, props, lighting & camera: `cinecode-animestudio-studio/animestudio-sets/SKILL.md`
- Script, dialogue & lip-sync: `cinecode-animestudio-studio/animestudio-script/SKILL.md`

Platform guide:
- **Android (4GB RAM phone):** Run these lightweight skills directly inside MYRAA, or open the static WebView bundle built by `.github/workflows/animestudio-crossplatform.yml` (`host/memory.ts` + `android_webview_bridge/web-svg-export.js` — zero Rust or `@resvg/resvg-js` required).
- **Desktop (Windows / macOS / Linux):** Full Tauri v2 source lives in `cinecode_animestudio/apps/desktop/`; build installers via GitHub Actions `animestudio-crossplatform.yml`.

Respect CineCode-AI defaults: clean visual frames without burned subtitles unless explicitly requested, Shriram's cloned voice (`KikiVoice.ai`) support, zero unapproved Termux package installs, and preserve upstream MIT License (`cinecode-animestudio-studio/LICENSE`).
