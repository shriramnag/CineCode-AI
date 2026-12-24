---
name: puppet-pipeline
description: Stage 7 build for an Indian Mythology Puppet Studio video (after the viewer says "start") - voice prep, sentence alignment, diorama/camera planning, Remotion build, sound mix, QA, chunked final render and delivery.
---
# Puppet pipeline (Stage 7). Run these steps in order. Paths are relative to the pack root.
Let `V=02-videos/<slug>`, `E=00-setup/engine`, `PUB=$E/public/<slug>`, `SRC=$E/src/videos/<slug>`.

## 1 Voice prep
- Several VO files: join in order (`ffmpeg` concat) into `$V/in/vo.wav`.
- `python3 00-setup/tools/voice/trim.py $V/in/vo.* $V/vo` writes `voiceover-trimmed.wav/.mp3`.

## 2 Alignment
- Put `script_hi.txt` and `script_en.txt` (from Stage 4) in `$V/vo/`.
- `python3 00-setup/tools/voice/align.py $V/vo/voiceover-trimmed.wav $V/vo/script_hi.txt $V/vo/script_en.txt $V/vo` writes `sentences.json` + `words.json`.
- Read the printed snap count (see puppet-voice-sync). Copy `sentences.json` to `$SRC/`.

## 3 Plan (write `$V/plan.md` before coding; keep it short)
1. Chapters (30-120 s) from the script headers. Each chapter = one **diorama**: a long strip of world (about 4000-6000 px wide, ground line at y 840) that the camera crosses.
2. Per chapter: list beats `sentence -> visual -> grammar # -> camera move -> sound`. Use the grammar bank (MASTER-PROMPT §3) and `02-videos/_ledger.md`: no grammar, entrance or camera move repeated in adjacent beats; avoid the layouts of the last video.
3. Layer the set: far (`Par d` 0.2: sun/moon, mountains), mid (0.4-0.7: clouds, temples, trees, rivers), action (d 1: puppets, props), then `Ground` in front. Author all layers in world coordinates as if the camera rests at (960, 540).
4. Cast sheet: every puppet gets head, gear, prop, skin, cloth colours (see puppet-creative-toolkit iconography). Poses change on sentence verbs through `poseKeys`.
5. Camera keys `{t,x,y,z,r}` per chapter: hold = two keys with the same values; every beat has a slow 3-6 % push. Chapter change: `CurtainWipe` (new diorama behind it) or `GlowFlash`.
6. Vary per video: screen `cx/cy/tint` (dawn, noon, dusk, night), backdrop set, camera path, order of mechanics.

## 4 Assets (none to download)
- Textures: `python3 00-setup/tools/make_textures.py $PUB --seed <new number>` (record the seed in the ledger); also keep `cloth.jpg` and `grain0-3.png` in `$E/public` (setup already makes them).
- Sound library is in `$E/public/sfx` (made by setup).
- There are no photos, maps or prints. If a character is missing from the kit, add a head/gear/prop variant to `kit.tsx` (leather style) rather than importing an image.

## 5 Build
- Copy `02-videos/_example-hanuman-sun/World.tsx` as the pattern (do NOT reuse its layout). Create `$SRC/Chapter01.tsx` and so on plus `$SRC/Video.tsx` that sequences chapters with `<Sequence from={round(start*30)} durationInFrames=...>` (use absolute seconds inside, or offset the keys). `Video.tsx` order: `Screen`, `Shake` > `WorldCam` > layers, `GlowFlash`/`CurtainWipe`, `Frame`, `SourceTag`s, `Subs`. Play `staticFile("<slug>/mix.wav")` once at the top level.
- Register in `$E/src/Root.tsx`: `<Composition id="<PascalSlug>" component={Video} width={1920} height={1080} fps={30} durationInFrames={Math.ceil(duration*30)} />`.
- Only `useCurrentFrame/interpolate/spring` (the kit's helpers). Hooks before any `return null`. `cd $E && npx tsc -p .` must pass.

### timeline.json schema (seconds; mix.py reads it)
```json
{ "fps": 30, "duration": <voice_len + 1.0>,
  "sfx": [ {"t":0,"name":"tanpura","gain":-24,"loop":true}, {"t":0,"name":"wind","gain":-34,"loop":true},
           {"t":6.13,"name":"bell","gain":-18}, {"t":9.6,"name":"mace","gain":-12} ] }
```
Loops are beds (fade in 1.5 s, duck under the voice). Put whooshes/flaps 0.03-0.08 s BEFORE the visual; impacts exactly on it.

## 6 Mix
`python3 00-setup/tools/mix.py $SRC/timeline.json $V/vo/voiceover-trimmed.wav $E/public/sfx $PUB/mix.wav`
Check loudness: `ffmpeg -i $PUB/mix.wav -af loudnorm=print_format=summary -f null -` and aim for -16..-18 LUFS.

## 7 QA (before the final render)
- Stills: `npx remotion still <Comp> /tmp/q.jpg --frame=N --scale=0.5` at 10-15 key moments (entrances, pose changes, camera peaks, title cards, subtitles). Look at them. Fix overlaps (puppet over title, hand hiding the face), clipped subtitles, empty screens, wrong colours or props.
- Optional draft scan: render one chapter at `--scale=0.25`, then `python3 00-setup/tools/contact_sheets.py draft.mp4 /tmp/qa --fps 4` and look.

## 8 Final render + delivery
`cd $E && bash ../tools/render_long.sh <Comp> ../../99-exports/<slug>.mp4 public/<slug>/mix.wav 60` (background for long videos; resumable). Then: contact sheet every 2 s of the final, look at it; ffprobe duration;
copy `voiceover-trimmed.mp3` to `99-exports/`; write `99-exports/<slug>-credits.txt` (text sources used, e.g. "Valmiki Ramayana, Kishkindha Kanda 66"; "All artwork and sound drawn and synthesized for this video"). Send the MP4. Update `STATUS.md` and `_ledger.md`.
