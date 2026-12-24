---
name: indian-mythology-puppet-studio
description: Indian Mythology Tholu Bommalata backlit shadow-puppet studio (zero image downloads, Remotion kit + offline Python/FFmpeg SFX, textures, voice aligner & mixer) for CineCode-AI & @MahaPauranik.
---

# CineCode Mythology Puppet Studio (`@MahaPauranik`)

Read `CINECODE.md` and `MASTER-PROMPT.md` before starting any episode.

## Bundled Components
- `references/sub-skills/puppet-pipeline/SKILL.md` — build & render pipeline
- `references/sub-skills/puppet-script/SKILL.md` — scriptwriting rules (stages 1–5)
- `references/sub-skills/puppet-voice-sync/SKILL.md` — pause trimming & sentence timing
- `references/sub-skills/puppet-style/SKILL.md` — Tholu Bommalata palette, motion & sound rules
- `references/sub-skills/puppet-creative-toolkit/SKILL.md` — puppet components & iconography
- `00-setup/tools/` — lightweight CPU tools (`make_textures.py`, `make_sfx_puppet.py`, `mix.py`, `contact_sheets.py`, `voice/trim.py`, `voice/align.py`, `render_long.sh`)
- `00-setup/engine/` — React/Remotion shadow-puppet kit (`kit.tsx`, `tokens.ts`, `SelfTest.tsx`)
- `_example-hanuman-sun/` — calibration example (`preview.jpg`, `World.tsx`, `sentences.json`, `timeline.json`)

## CineCode-AI Defaults (Override Legacy Subtitle Default)
- Keep visual frames **clean (NO burned subtitles)** unless the user explicitly asks for captions.
- Support both `9:16` Shorts (`1080x1920`) and `16:9` Long Mythology videos (`1920x1080`).
- Use Shriram's cloned voice (`KikiVoice.ai` — `"Shriram original voice"`) with pure Devanagari Hindi narration and numbers written as words.
- On 4GB RAM Android/Termux phones, prefer the pure Python/FFmpeg audio & texture tools (`00-setup/tools/*.py`) directly without installing heavy Chromium/Remotion packages unless explicitly approved by the user.
