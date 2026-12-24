# NOTICE — CineCode-AI Anime Studio Integration

This directory (`cinecode_animestudio/`) integrates the open-source **`animeStudio`** engine (v0.6.2, omitting the 156 MB `examples/` demo videos to keep mobile downloads fast and lightweight).

- **Upstream repository:** https://github.com/denerFernandes/animeStudio
- **License:** MIT License (`Copyright (c) 2026 Dener Fernandes`) — full license text preserved in [`LICENSE`](./LICENSE).
- **CineCode-AI additions:**
  - `android_webview_bridge/mobile-responsive.css` (touch-friendly Android WebView styling)
  - `android_webview_bridge/web-svg-export.js` (browser/WebView SVG → Canvas PNG/WebM exporter replacing native desktop `@resvg/resvg-js` on Android)
  - `README_CINECODE_HI.md` (Hindi documentation for Android + Desktop)
  - `.github/workflows/animestudio-crossplatform.yml` (cloud build workflow for Android WebView bundle + Windows/macOS/Linux Tauri v2 installers)
  - Bundled 5 lightweight AI skills under `app/src/main/assets/cinecode_motion_skills/cinecode-animestudio-studio/`
