# Stills, render, verification, delivery

## Stills first

```bash
node stills.mjs MyEdit sheet.jpg 1.7 2.6 4.1 5.2 7.2 8.5          # bundles, renders, tiles a contact sheet
NOBUNDLE=1 node stills.mjs MyEdit sheet2.jpg 11.3 12.6 14.9      # reuse the bundle if code is unchanged
```

- Up to nine times per sheet stays readable. Pick, per scene: just after it starts, when it is fully
  built, just before it ends; plus two or three consecutive frames around each split/transition.
- `REMOTION_BROWSER=/path/to/headless_shell` uses an installed Chromium instead of downloading one
  (cloud sandboxes usually ship one under a Playwright folder).
- Footage must be a real file in `public/` (copy or hard link; symlinks are not served).
- If a still throws `word N is "x", expected "y"`, the cue index is stale — fix it, don't remove the
  assertion.

Checklist for every sheet: face/neck clear · nothing overflowing its card · no empty card · both
sides balanced · counters not showing zero · text large enough · the right thing highlighted.

## Render in chunks, in the background

A 1080p frame takes roughly 0.25–0.3 s on two cores, so a four-minute video is ~30 min. Split it so
a fix only costs one chunk, and run it detached with a log and a done-marker:

```bash
mkdir -p out && for p in "1 0 1544" "2 1545 3089" "3 3090 4634" "4 4635 6177"; do set -- $p
  npx remotion render src/index.ts MyEdit out/p$1.mp4 --frames=$2-$3 \
    --color-space=bt709 --pixel-format=yuv420p --jpeg-quality=95 --crf=17 \
    --concurrency=2 --muted --log=error >> out/log.txt 2>&1
  echo "done $1 $?" >> out/log.txt
done; touch out/ALL_DONE
```

- `--muted`: the audio is added afterwards from the source, untouched.
- `--color-space=bt709` keeps HD footage's colours where they were.
- A 30–60 s reel can be rendered in one piece the same way.
- After a revision, re-render only the chunk(s) whose frames changed.

## Assemble with the original audio

```bash
printf "file p1.mp4\nfile p2.mp4\nfile p3.mp4\nfile p4.mp4\n" > out/list.txt
ffmpeg -nostdin -y -v error -f concat -safe 0 -i out/list.txt -c copy out/v.mp4
ffmpeg -nostdin -y -v error -i out/v.mp4 -i public/aroll.mp4 -map 0:v -map 1:a -c copy -movflags +faststart "out/Name - Edited.mp4"
```

Stream-copying the creator's audio means their voice enhancement survives bit-for-bit.

## Prove it

```bash
ffprobe -v error -show_entries stream=codec_name,nb_frames -of default=nw=1 "out/Name - Edited.mp4"   # frames == source
python3 <skill>/scripts/sync_check.py "out/Name - Edited.mp4" public/aroll.mp4 25 400:400:760:150 300 1250 2400 3600
ffmpeg -nostdin -v error -i "out/Name - Edited.mp4" -map 0:a -c copy -f md5 -     # must equal the source's
ffmpeg -nostdin -v error -i public/aroll.mp4 -map 0:a -c copy -f md5 -
```

- `sync_check.py` crop = a region without graphics (the face); choose frames outside punch-ins and
  splits. Expect `best offset 0` and an error of a few units. That one line shows both that the
  picture has not slipped and that the grade has not shifted.
- Then pull 12–15 frames from the finished file into a last contact sheet and look for anything the
  stills missed (transition frames, chunk boundaries).

Report what you checked and what you did not — e.g. "sync and audio verified; I reviewed frames,
not full playback, so please watch it once."

## Deliver

- Send the file itself; if the user named a folder, also put it there.
- CRF 17 at 1080p is ~8 Mbit/s (≈ 60 MB per minute). If a smaller file is needed:
  `ffmpeg -i in.mp4 -c:v libx264 -crf 20 -preset medium -pix_fmt yuv420p -color_primaries bt709 -color_trc bt709 -colorspace bt709 -c:a copy -movflags +faststart out.mp4`
- Hand-off note, in the user's own language and register: the file, a one-line list of the sections
  you built, then the decisions that were yours — punch-ins, any name or price you assumed, no sound
  effects added — and an invitation to send timestamped changes.
