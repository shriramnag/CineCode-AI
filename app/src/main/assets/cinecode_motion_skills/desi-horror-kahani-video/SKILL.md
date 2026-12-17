---
name: desi-horror-kahani-video
description: Turn a Hindi/Hinglish horror story topic, script, or voiceover into a complete 2D animated horror kahani video (9:16 Shorts or 16:9 Long Video) with flat 2D desi characters, dark textured rooms, evil-swap scares, procedural drone/SFX, YouTube packaging & thumbnails, clean visual frames (no burned subtitles by default), and Shriram cloned / AI voice choices. Always use this skill when the user asks for a horror story, bhoot ki kahani, darawni kahani, horror script, or horror video.
---

# Desi Horror Kahani & Video Studio — CineCode-AI & MYRAA (by Shriram Nag)

This skill is the **default primary handler** whenever the user asks for a **horror story**, **भूत/डरावनी कहानी**, **horror script**, or **horror animated video**.

## CineCode-AI & MYRAA Rules (Shriram Nag Preferences)
1. **Language**: Communicate in **pure Hindi (Devanagari script / हिंदी लिपि)** when talking to Shriram unless the story itself asks for Hinglish/English dialogue.
2. **Clean Visual Frames by Default**: Leave `"captions": false` (or pass `--no-captions`) so visual frames remain **100% clean without subtitle boxes**, unless the user explicitly asks for glowing word-by-word captions (`"captions": true` / `--captions`). Caption lines in `story.json` are still used internally for voice timing alignment (`--align`)!
3. **Voiceover Priority**: When scripting/narrating, always offer:
   - **Shriram's cloned voice** (`/data/user/0/ai.antigem/files/home/projects/user_voice/shriram_cloned_voice_sample.mp3` via KikiVoice profile `"Shriram original voice"`), OR
   - User-recorded audio (`mp3`/`wav`/`m4a`), OR
   - AI character voice generation.
4. **Aspect Ratios & Topic Naming**: Support both **9:16 YouTube Shorts** (`--aspect 9:16`, `1080x1920`) and **16:9 YouTube Long Video** (`--aspect 16:9`, `1920x1080`), always passing `--title "<Topic>"` so the MP4 filename and container metadata carry the story topic cleanly.
5. **No Watermarks / Credits**: Never render any channel name, Telegram handle, or external credit inside the video.

---

## Mode A: Script, Story & YouTube Packaging First (`references/horror-script-master-prompt.md`)
When the user asks for a **new horror story topic or script** (or has not provided script + voiceover yet), read **`references/horror-script-master-prompt.md`** first and follow STEP 1 (ask Q1–Q7 one question per message for any blank choices) -> STEP 2 (Sections 1–5: Video specs, Script + Voiceover cues, YouTube Title/Description/Disclaimer/Tags/Hashtags, and Dual Thumbnail prompts).

---

## Mode B: Complete 2D Animated Horror Video Render (`scripts/hk_render.py`)
When script and voiceover are ready, read **`references/style-guide.md`** and **`references/story-json.md`** first, then build `story.json` carefully.

### Device Setup (4GB RAM Friendly)
```bash
SK=<path of this skill folder>      # folder containing this SKILL.md
python3 -c "import PIL, numpy"       # Pillow & NumPy required
ffmpeg -version | head -1           # FFmpeg required
mkdir -p ~/horror_project && cd ~/horror_project
```
Bundled fonts live in `assets/fonts/` (`Poppins-Bold.ttf`, `Poppins-Medium.ttf`, `Montserrat-VF.ttf`, `FreeSansBold.ttf`).

### Workflow
1. **Lines & Story Plan**: Split the script into breath-sized lines (`3–8` words) preserving exact spoken order. Map `cast` (`boy`, `girl`, `papa`, `mummy`, `dadi`, `bua`, `dadaji`, `baba`, `ghost_child`, `brahmarakshas`, `chudail`, `shadow`, `silhouette`) and shot grammar from `style-guide.md`. Include `swap` (`evil` eye swaps), `red_flash`, knocks, lightning, and `card` endings cleanly.
2. **Preview Shot Stills**:
   ```bash
   python3 $SK/scripts/hk_render.py story.json --preview --no-captions
   ```
   Inspect `preview*.jpg` to verify framing, character placement, moods, and background variety.
3. **Align Voice Timing**:
   ```bash
   python3 $SK/scripts/hk_render.py story.json --align
   ```
4. **Render Video** (resumable, `--workers 2` recommended on 4GB RAM phones):
   - Clean frames (default, 9:16 Shorts):
     ```bash
     python3 $SK/scripts/hk_render.py story.json --aspect 9:16 --no-captions --title "<Topic>" --workers 2 --max-seconds 540 --out "<Topic>_Horror_CineCode-AI.mp4"
     ```
   - Clean frames (16:9 Long Video):
     ```bash
     python3 $SK/scripts/hk_render.py story.json --aspect 16:9 --no-captions --title "<Topic>" --workers 2 --max-seconds 540 --out "<Topic>_Horror_CineCode-AI.mp4"
     ```
   - Add `--captions` ONLY when the user explicitly wants on-screen highlighted captions.
5. **Visual QA & Save**: Generate contact sheet with `ffmpeg` (`-vf "fps=1/4,scale=480:-1,tile=4x4"`), verify duration/sync, and save final output into `Downloads/CineCode-AI/`.

## Bundled Files
- `references/horror-script-master-prompt.md` — 12-category animated horror script, YouTube SEO & thumbnail generator prompt
- `references/style-guide.md` & `references/story-json.md` — visual shot grammar & full JSON specification
- `scripts/hk_render.py`, `hk_audio.py`, `hk_chars.py`, `hk_scenes.py`, `hk_draw.py` — offline 2D horror renderer & 48kHz audio/SFX synthesizer
- `examples/sample_story.json` — minimal reference story manifest
