---
name: puppet-voice-sync
description: Voiceover handling for Indian Mythology Puppet Studio videos - trimming pauses, sentence-anchored alignment for Hindi narration, sanity checks, and turning sentence times into scene cues and subtitles.
---
# Voice sync rules
- The voice is the clock. Sentence start/end times come from `voice/align.py`; cue puppets, light and sounds from them: `frame = round(t * 30)`.
- Record rule (tell the viewer at Stage 4): one line at a time, calm deep storyteller pace, **pause about 0.6 s after every line**, no music under the voice.
- Trim: `voice/trim.py in.mp3 outdir` (pauses under 0.2 s untouched, longer ones shortened but kept). Always align the TRIMMED file.
- Align: `python3 voice/align.py voiceover-trimmed.wav script_hi.txt script_en.txt outdir` writes `sentences.json` (and `words.json` for finer cues). It needs no Hindi speech model: it finds the pauses, snaps each sentence end to the best pause, and spreads words by character count.
- Verify: it prints how many sentence ends snapped to a real pause. Below 70 % it warns that sync is approximate; tell the viewer and check the subtitles against the audio at 5 spot checks (mm:ss).
- Subtitles come from `sentences.json` (the `Subs` component): they appear on the sentence start and leave on its end.
- Entrances: puppets and props start 0.0-0.3 s before the word that introduces them; poses change on the verb; glides start 0.3-0.6 s before the new place is named. Nothing new appears in the last 0.9 s before the camera leaves a spot.
- If the narrator ran the lines together (no clear pauses), ask for a re-record; if that is impossible, use approximate sync and say so plainly.
