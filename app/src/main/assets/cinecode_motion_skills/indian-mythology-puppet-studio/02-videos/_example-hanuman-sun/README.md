# Example: "Hanuman and the Sun" (calibration sample, 14 s) - Valmiki Ramayana, Kishkindha Kanda (Jambavan's telling)
Reference implementation of the locked puppet look. **Study it, do not copy its layout.**
- `World.tsx`: one continuous diorama: title → little vanara puppet on a hill under a rising sun (parallax) → leap (pose change + camera
  push toward the sun) → thunderbolt strike (flash + shake + sparks). Copy it into `00-setup/engine/src/videos/<slug>/` to render.
- `sentences.json`: Hindi line + English subtitle + times (what `voice/align.py` writes). `timeline.json`: sound design (mix.py reads it).
Notes: all art is drawn by code. There are no photos and nothing to download.
