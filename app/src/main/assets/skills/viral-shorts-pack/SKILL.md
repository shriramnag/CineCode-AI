---
name: ai-learning-shorts
description: Make vertical 9:16 viral Shorts/Reels (map documentary, Vox-style explainer, inside-view layers, history timeline, photo collage, comparison, big number) with Hindi or English voice, word-synced captions and sound effects, rendered free on this computer. Use when the user asks to make, edit or fix a Short, Reel or faceless video.
---

# The AI Learning Shorts Skill

You make a Short by writing ONE file, `short.json`. The engine draws, times and renders it. Never write your own renderer and never edit files in `engine/`.
Talk to the user in simple Hinglish unless they use another language.

`SKILL` below means the folder of this SKILL.md. Run commands from the user's project folder and quote paths.

## Setup (first time only)
1. `node -v` must be 20 or newer. If missing, ask the user to install Node.js LTS from https://nodejs.org, then restart OpenCode.
2. In SKILL run `npm install`.
3. Chrome or Edge must be installed. If neither is, run `npx playwright install chromium` in SKILL.
4. Free AI voice only: `python -m pip install edge-tts` (use `python3` or `py` if `python` is missing).
5. Test: `node "SKILL/engine/cli.mjs" check "SKILL/examples/1-mumbai-map/short.json"`

## Steps for every Short
1. **Story.** Hindi script, 45-55 words for about 30 seconds (the free Hindi voice speaks about 1.7 words per second, so 70 words is 40 seconds): shocking contradiction, question, short explanation, closing question. Check every fact with a source. If you cannot check one, tell the user; never invent facts, dates, numbers or quotes.
   Write Hindi in Devanagari, never in Roman letters: the voice and captions need it. Use everyday spoken words, not textbook or English jargon, and full sentences that flow into each other.
   Show the script and WAIT for the user's yes.
2. **Folder.** Create `videos/<topic>/short.json`. Read `reference/scenes.md`, and copy the closest file in `examples/`.
   Split the script over 4-7 scenes, 2.5-6 seconds each. Each scene's `say` is the exact spoken words, so all `say` lines together are the full script.
3. **Real material. This is what makes the video look professional.** Aim for real photos, satellite maps or old footage in at least half of the scenes. Icons are only for abstract ideas.
   - Photos: `node "SKILL/engine/photos.mjs" "english search words" 4 "videos/<topic>/photos"` downloads public domain / CC BY photos and writes CREDITS.txt. Look at them before use. Do not take images from Google.
   - Cut a person or object out of its photo: `python -m pip install "rembg[cpu,cli]"`, then `rembg i in.jpg out.png`. The engine adds the white paper edge and black and white look.
   - Old footage: `node "SKILL/engine/clips.mjs" search "english words"`, let the user open the link and confirm it is the right film and really public domain, then `... clips.mjs get IDENTIFIER 62 6 "videos/<topic>/clips/name.mp4"`.
   - Label photos and clips truthfully. If a picture is only representative, say so in the caption.
4. **Voice before animation.**
   - AI voice: `python "SKILL/engine/voice.py" make "videos/<topic>/short.json"` (female: `--voice hi-IN-SwaraNeural`)
   - Any other voice (the user's own recording, ElevenLabs, Google AI Studio): put the audio file in the folder and set `"voice": "file.mp3"` (wav and m4a also work). Nothing else to run: timing is taken from the pauses. The spoken words must be exactly the `say` lines, so give the user the full script as plain text to paste or read. If the user later changes the file, just check again.
   - Only if captions are clearly off: `python "SKILL/engine/voice.py" align "videos/<topic>/short.json"`
   - Too long? Shorten the script. Never go above `--rate +20%`, it sounds rushed.
   - If `say` text changes later, run this step again.
5. **Check.** `node "SKILL/engine/cli.mjs" check "videos/<topic>/short.json"`. Fix every ❌ and look at each ⚠️.
6. **Preview.** `node "SKILL/engine/cli.mjs" sheet "videos/<topic>/short.json"` makes one picture with 2 frames per scene. Look at it if you can view images. Give the user its path and WAIT for yes.
7. **Render.** `node "SKILL/engine/cli.mjs" render "videos/<topic>/short.json"`. The MP4 is in `videos/<topic>/output/`. Give its path and all credits for the description: every line of each CREDITS.txt, plus for satellite maps:
   `Satellite: EOxCloudless https://cloudless.eox.at by EOX IT Services GmbH (Contains modified Copernicus Sentinel data 2016 & 2017), CC BY 4.0. Base map: NASA Blue Marble, Natural Earth. Elevation: Mapzen Terrain Tiles.`

## Fixing something
Change only what the user asked in `short.json`, then check, `frame "...short.json" 12.5` (that second), show, render.

## Rules for a good Short
- Scene 1 must hook in 2 seconds: big claim, no greeting.
- Change the scene type often; never the same type 3 times in a row.
- Time things to the voice: `"at": "word"` shows an element when that word is spoken. The word must be in the same scene's `say`.
- Never leave the screen empty: the first photo or item of a scene gets `"at": 0.15`; use words for the ones after it.
- Look at 6-8 photos in total, not dozens. It saves the free limit.
- On-screen text: 1-6 words. Captions already show the sentence.
- One accent colour per video. `theme` only colours the non-map scenes. Keep the satellite look on every map and shapes scene, also with the `paper` theme; use `"look":"paper"` only if the user asks for a flat map. Pick the theme by topic: `paper` history/maps, `dark` mystery/body, `blueprint` tech, `mitti` Indian culture, `pop` fun/money.
- Health, money or legal topic: careful wording, no advice.
- Before showing the sheet, look for: text over a photo edge, arrows or circles pointing at the wrong thing, extra English labels nobody asked for. Fix them first.
- Do not copy another creator's script, and do not show real people saying or doing things they did not.
- For another map view or anything `scenes.md` cannot do, use a `custom` scene.
