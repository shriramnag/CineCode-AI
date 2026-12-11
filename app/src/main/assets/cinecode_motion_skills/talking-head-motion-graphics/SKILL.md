---
name: talking-head-motion-graphics
description: Edit a talking-head video (Instagram/YouTube reel, short, course trailer, explainer) with word-synced motion graphics in a clean editorial "CineCode Editorial Motion style" look, built in Remotion — glowing glass screen cards, diamond step badges, paper split-screens, counters, payment toasts, checklists and CTAs that land exactly on the spoken word. Use this whenever someone hands over a cut talking-head clip and wants it made engaging or easier to understand with motion graphics, animated text or b-roll-style graphics; whenever they mention "CineCode style", "talking head", "motion graphics reel", "edit my reel", "course trailer", Hindi/Hinglish reels, or graphics that must hit with no delay; and for any follow-up change to an edit made this way — even if they never say "Remotion".
---

# Talking-head motion graphics (CineCode-AI Motion Studio)

> **CineCode-AI & MYRAA Default Rules (Shriram Nag):**
> - Vertical YouTube Shorts **9:16 (1080x1920)** is default; keep video frames clean **without burned-in subtitle overlays** unless explicitly requested.
> - Use Shriram cloned voice (`/data/user/0/ai.antigem/files/home/projects/user_voice/shriram_cloned_voice_sample.mp3`) when adding AI narration.
> - On 4GB RAM Android devices, `cinecodeMotionAutoEdit` (`talking_head` preset) compiles lightweight FFmpeg/cut-point edits immediately, or scaffolds this full template via `export_talking_head`.


Turn a creator's already-cut talking-head clip into a finished edit: their footage stays exactly as
they made it, and a layer of motion graphics explains what they are saying, timed to the word.

The look is a clean editorial one for CineCode-AI & MYRAA (by Shriram Nag): deep navy
and one blue accent, glowing indigo "screen" cards, an italic serif for the one word that matters,
off-white grid paper for split-screens, small UI objects (toasts, counters, toggles, search bars)
instead of sentences of text. The bundled kit is an original implementation of that language — use it
to visualise the creator's own lines; do not recreate another editor's actual frames.

## What is in this skill

| Path | What it is | Read / use it when |
|---|---|---|
| `assets/remotion-template/` | Ready Remotion project: the kit (`src/kit.tsx`, `src/kit16.tsx`), tokens, the cue helper, two runnable examples, `stills.mjs` | Copy it at the start of every job |
| `scripts/` | Transcription, word alignment, cut detection, patch tracking, sync check | Steps 1, 2 and 7 |
| `references/style-guide.md` | Colours, type, motion, layout maps for 9:16 and 16:9, balance, text rules | Before planning any scene |
| `references/timing-pipeline.md` | How to get a word-accurate transcript, including Hindi/Hinglish | Step 2 |
| `references/scene-patterns.md` | "They say X → show Y" catalogue + the code patterns behind it | Step 3–4 |
| `references/kit-reference.md` | Every component and helper with its props | While writing scenes |
| `references/render-verify.md` | Stills, chunked render, audio mux, sync proof, delivery | Steps 5–8 |

## Before any tool work

Say in one or two sentences what you understood (which clip, which format, what they already did,
what you will add), then start. Creators hand over footage they have already cut, graded and
sound-treated; knowing that you saw this prevents the two classic disasters — "improving" their
grade, and re-cutting their edit.

Ask only what you cannot find out yourself and that changes the work: brand or product names to show,
real numbers/prices, screenshots or links they want on screen, a handle for the CTA. Everything else
(fps, framing, transcript) you measure.

## Workflow

### 1 · Set up and measure the footage

```bash
cp -r <skill>/assets/remotion-template ./edit && cd edit && npm i --loglevel=error
bash <skill>/scripts/setup_models.sh          # once per machine, ~1.7 GB
ffprobe -v error -show_entries stream=codec_name,width,height,r_frame_rate,nb_frames -of default=nw=1 footage.mp4
```

- Set `FPS` in `src/kit.tsx` to the footage frame rate. The composition gets the footage's exact
  frame count and size. A wrong fps is the most common cause of drifting graphics.
- Put the footage in `public/` (hard-link or copy; the bundler does not follow symlinks).
- Make a contact sheet with a grid and **measure** on real frames: face box, where the neck ends,
  where hands gesture, bright objects (lamps, windows), any b-roll the creator inserted.
  `ffmpeg -ss T -i footage.mp4 -frames:v 1 -vf "scale=960:-1,drawgrid=w=96:h=54:t=1:c=red@0.45" g.png`
- `python3 <skill>/scripts/cut_points.py footage.mp4` → the creator's own cuts. Check a few by eye.

Every layout decision later depends on these measurements; guessing them is how graphics end up on
a chin.

### 2 · Word-accurate transcript

Follow `references/timing-pipeline.md`. The output is `words.json` = `[["word", seconds], …]`, copied
into `src/`. Probe and pin the cue words that sit in long stretches with no anchor — a graphic that
arrives 0.3 s late is the thing viewers (and the creator) notice first.

### 3 · Plan the edit

Read `references/style-guide.md`, then write a section map before any code: for each sentence or
beat, the time range, what is said, and **one** visual idea that explains it (see
`references/scene-patterns.md`). Aim for something new on screen every 2–4 seconds, but let a
strong graphic breathe; a second or two of clean footage between scenes is fine.

Plan with these constraints, because they are what creators send edits back for:

- **Nothing on the face, chin or neck.** Vertical: top band above the head + chest zone below the
  neckline. Wide: the two side zones + lower third. Use the measured boxes, with margin.
- **Vertical: keep the bottom ~20 % empty** — the platform's caption and buttons sit there.
- **Balance every frame.** A single card on one side makes the frame tip over. Pair it with a
  counterweight of similar visual mass on the other side (card + toast, counter + proof, tile + tile),
  or centre it on the lower third. If one side of the footage is bright (a lamp), cover it with a
  card or lay a soft dark gradient + blur behind the graphic so text never sits on a hot spot.
- **Few words, more objects.** Labels of one to three words; never a sentence. If it cannot be read
  in the time it is on screen, it should have been a graphic.
- **Their footage is finished.** No colour overlays, vignettes or LUTs on the A-roll; audio is muxed
  back bit-for-bit. Punch-ins (≤ 1.06 wide, ≤ 1.04 vertical) only start and end on *their* cuts.
- **Generic person icon, never the speaker's real face**, in avatars and UI mock-ups.
- **No brand logos.** Name platforms in text with a neutral icon.
- **Use what they actually said and gave you.** Their real prompt text, their screenshot, their
  numbers. If you must invent a placeholder (a price on a toast), keep it plausible and tell them.

### 4 · Build

One file per ~60 s of scenes plus a small composition file; register it in `src/Root.tsx`.
`ExampleWide.tsx` and `ExampleVertical.tsx` show the full grammar in ~150 lines each — read the one
that matches the format first.

```tsx
import WORDS from "./words.json";
const w = cue(WORDS);                       // src/words.ts
<Glass r={[w(42, "income"), 15.8]} x={150} y={200} w={440} h={400} from="L">…</Glass>
```

- Every cue is `w(index, "word")`. The helper asserts the word and subtracts one frame of lead, so a
  re-alignment can never silently move a cue, and springs peak on the word instead of after it.
- End a scene on the creator's cut with a hard cut (`cut` prop); mid-take, fade it.
- Wrap each scene in `<Gate r={[a, b]}>` so nothing off-screen is rendered.
- Call hooks (`useT`, `useCurrentFrame`) at the top of a component, before any early `return null`.
- `npx tsc --noEmit -p .` after every file.

### 5 · Look before you render

`node stills.mjs <CompId> sheet.jpg 1.7 2.6 4.1 …` renders a contact sheet at the times you pass.
Do this for every scene (start, middle, end) and for each transition, and actually inspect them for:
anything touching the face/neck, text overflowing a card, a card that sits empty waiting for content
(add ghost placeholders or grow the card), one-sided frames, `₹0`-style counters showing before
they start, labels too small for a phone.

Fix, re-shoot the sheet, then render. Stills cost seconds; a wrong full render costs most of an hour.

### 6–8 · Render, prove, deliver

Follow `references/render-verify.md`: render in frame-range chunks in the background, concatenate,
mux the **original** audio stream, then prove it — frame count equal to the source, `sync_check.py`
reporting offset 0 with single-digit error on untouched frames, identical audio MD5 — and scan one
last contact sheet of the finished file.

In the hand-off, lead with the file, then say plainly: what you changed beyond graphics (punch-ins),
every name/number/price you assumed, and anything you could not verify. Invite timestamped notes;
revisions are normal, and with stills they are cheap.

## Revisions

Feedback usually arrives as a screenshot plus a short line. Find the scene by time, fix the cause
rather than the one frame (if a card is too close to the chin in one scene, re-check every scene
that uses the same zone), re-shoot stills, and re-render only the affected chunk.
