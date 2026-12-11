# Timing pipeline — from audio to `words.json`

Goal: one timestamp per spoken word, good to about ±0.05 s on the words that trigger graphics.
Everything runs on CPU inside the workspace; no external transcription service is needed.

Why three tools instead of one: Whisper gives correct *text* for Hindi/Hinglish but no reliable word
times (and truncates long segments); Parakeet gives excellent word *times* but only understands
English; the aligner marries the two and you patch the rest by probing.

```
S=<skill>/scripts
ffmpeg -nostdin -y -v error -i footage.mp4 -ac 1 -ar 16000 a16.wav
```

## 1 · Segments (boundaries you can trust)

```
python3 $S/whisper_segments.py a16.wav hi segments.json 8
```

VAD splits the speech; each line is `[start-end] text`. Keep the **start/end times** — they are true
speech onsets and offsets. The text is often cut short; that is expected. `hi` covers Hindi and
Hinglish (output in Devanagari); use `en` etc. for other languages. The `8` caps segment length in
seconds — shorter segments align better.

## 2 · English anchors

```
python3 $S/parakeet_words.py a16.wav anchors.json
```

Prints `word@time` for everything it thinks it hears. On Hinglish the Hindi comes out as gibberish
("Yafirapic", "Pedia") but the English words are right and precisely timed, and gibberish that
sounds like the real word still locates it. For English-only speech this file is already nearly
the whole answer.

## 3 · Full text

```
python3 $S/whisper_slide.py a16.wav hi slide.json segments.json 2.5 1.25 > slide.log 2>&1 &
```

Overlapping 2.5 s windows, each transcribed in full. Roughly 2–3 s of compute per window on two
cores, so run it in the background (hop 0.5 for a 30–60 s reel, 1.25 beyond two minutes) and read
`slide.log` when it finishes. Stitch the overlapping windows into the complete script by reading —
you are the aligner here. Where a phrase is still unclear, ask the model directly:

```
python3 $S/whisper_spans.py a16.wav hi 3.8:6.4 5.6:8.9      # also try "en" on the same span
```

Numbers deserve suspicion: "teen" vs "13", "dedh lakh" vs "1.5 lakh". Compare the Whisper text with
the Parakeet gibberish and with the sense of the sentence before you put a number on screen.

## 4 · `segs.json`

Write the script as segments, in Roman script, one token per spoken word:

```json
[
 [0.10, 8.86, "Hello doston agar aap ek student ho aap ek employee ho ya phir aap ek housewife ho"],
 [8.97, 15.81, "taaki aap bhi digital product business ko part-time karke agle 30 days mein apni first online income earn kar sako", {"30#1": 12.08}],
 [15.91, 17.58, "aapko sirf ek PDF banana hai"]
]
```

- Use the VAD boundaries from step 1 as they are; do not merge neighbouring segments. Add extra
  boundaries at the creator's cuts (`cut_points.py`).
- Spell English words the way Parakeet prints them ("student", "landing", "page") so they match.
- Write numbers as digits when spoken as a number ("30", "2026") or as the spoken word ("pandrah") —
  either works, just keep one token per spoken word.
- The optional 4th item pins words to verified times: `"word#occurrence": seconds` (occurrence
  counts within that segment).

## 5 · Align

```
python3 $S/align_words.py segs.json anchors.json a16.wav words.json
```

Prints `index:word@time` for every word — keep that listing open while writing scenes; the indices
are what `w(i, "word")` refers to. Copy `words.json` into the project's `src/`.

How it places a word: spread over the segment's syllable peaks → warp onto matched Parakeet anchors
(time − 0.05 s) → pins win. So: words at or between close anchors are good; a run of ten Hindi words
with no English anchor can drift by 0.2–0.4 s.

## 6 · Verify the cue words (do not skip)

List the words that will trigger a graphic. For each one that is **not** an anchor and sits in a long
unanchored stretch, probe its onset with windows that *start* at successive times:

```
python3 $S/whisper_spans.py a16.wav hi 96.4:98.1 96.6:98.3 96.8:98.5 97.0:98.7
[ 96.40- 98.10] तक 20 लाख से ज्यादा      <- still hears the word before
[ 96.60- 98.30] 20 लाख से ज्यादा         <- starts on "20"
[ 96.80- 98.50] 20 लाख से
[ 97.00- 98.70] लाख से ज्यादा            <- "20" is gone  => "20" ≈ 96.7, "lakh" ≈ 96.95
```

The onset lies between the last window that still contains the previous word and the first window
that has lost the target word. Add it as a pin and re-run the aligner. Windows that *end* at a
candidate time tell you nothing (the decoder drops the tail).

Typical places that need pins: numbers, the last word of a segment, words after a long clause,
anything right after a cut. Twenty to forty probes for a four-minute video is normal and takes a
couple of minutes.

After re-aligning, a quick script that checks every `w(index, "word")` in the source against the new
`words.json` saves a failed render:

```python
import re, json
W = json.load(open("src/words.json"))
for f in ["src/SceneA.tsx"]:
    for m in re.finditer(r'\bw\((\d+),\s*"([^"]+)"', open(f).read()):
        if W[int(m[1])][0].lower() != m[2].lower(): print(f, m[1], m[2], "!=", W[int(m[1])][0])
```

Editing the *text* of a segment shifts every index after it — finalise the transcript before you
write scenes, or re-check with the snippet above.
