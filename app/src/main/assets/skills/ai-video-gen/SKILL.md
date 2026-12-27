---
name: ai-video-gen
description: |
  CineCode-AI free video clip generation & FFmpeg assembly guide.
  Uses ONLY free engines (`browser_mcp` Google Flow 360p or user-selected Kaggle Dual T4 GPU bridge)
  plus local FFmpeg assembly. Paid gateways (HeyGen, fal.ai, ElevenLabs, Azure, BFL, ComfyUI cloud, Kling, Pika)
  are intentionally excluded.
license: MIT-compatible CineCode-AI local guide
---

# CineCode-AI Free Video Clip Generation & Assembly

> **Strict Policy:** Never substitute `image-generator` static pictures for video clips, and never call paid APIs.

## 1. Approved Free Video Engines (Ask User If Unset)

Ask first if the active Video Generator Bridge mode is unset:
`[1] Google Flow  |  [2] Kaggle Dual T4 GPU`

1. **Google Flow (`browser_mcp`):**
   - Default resolution: `360p` (saves free credits).
   - Maintain character/costume/camera continuity across consecutive shots.
   - Clean frames: NO burned-in subtitles unless explicitly requested.
2. **Kaggle Dual T4 GPU Bridge (`~/.gemini/antigravity/skills/kaggle-video-bridge/SKILL.md`):**
   - Primary: `LTX-2.5 22B Distilled (INT8)` (`480p + 5s` sweet spot).
   - Fallback / Reference+Voice Clone: `MiniMax H3 Turbo (INT8)` (`pdmd` / `fused`).
   - Turn Kaggle Draft Session **OFF** when done to preserve free GPU quota.

## 2. Stop-on-Block Rule

If you encounter a login prompt, CAPTCHA / anti-bot gate, or quota exhaustion error:
- **STOP immediately** and report the exact blocker to the user.
- Do NOT bypass challenges and do NOT silently fall back to still images.

## 3. Lightweight Local FFmpeg Assembly (4 GB RAM Safe)

- Concatenate scene clips into YouTube Shorts `9:16` (`1080x1920`, `yuv420p`, `-movflags faststart`).
- Mix free Pixabay SFX from `assets/sfx/` (`assets_index.json`) aligned to cuts (`riser` crests at climax, `whoosh-cinematic` peaks on cut, `impact-bass-1` hits on reveal).
- Overlay `srn_dos_watermark_logo.png` only when requested and present on disk (ask user for path if missing).
- See sibling `ffmpeg/SKILL.md` and `ffmpeg/reference.md` for copy-safe FFmpeg recipes.
