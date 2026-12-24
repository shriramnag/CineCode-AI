---
name: puppet-style
description: The locked Indian Mythology Puppet Studio look, motion, camera and sound rules (tokens, timings, bans). Use whenever designing or reviewing any frame of a puppet-theatre video.
---
# Style rules (locked after calibration)
Source of truth: MASTER-PROMPT §3 Style Bible + `00-setup/engine/src/styles/puppet/tokens.ts`.
Must feel the same in every video:
1. One backlit cloth screen per video: warm lamp glow (centre bright, edges dark), visible cotton weave, gentle lamp flicker.
2. Translucent leather everywhere: saturated colour at ~90 % opacity, thick dark outline, perforation holes that let the lamp shine through, woven stripes on cloth.
3. Puppets are jointed and profile-view; they move "on twos" (15 fps limbs), enter pushed up on a rod with a small overshoot, never morph or lip-sync.
4. A multiplane camera glides across one long diorama per chapter (far layers slide slower: `Par`); chapters change with the curtain or a golden light bloom.
5. Text is only: Hindi+English title cards, a small source tag (kanda/parva), and English subtitles (+ optional Hindi line).

Bans: photographs, stock footage, 3D, realistic faces, gradients or neon outside the lamp glow, modern UI, emojis, hard-cut slideshows, gore (battles are clashing silhouettes, sparks and light),
jokes at the expense of deities, copying another channel's character designs, graphics or music.

Motion numbers: puppet entrance spring {13,120,.9}; pop spring {10,200,.6}; pose blend 0.4 s; walk cycle 7 rad/s; camera glide 0.8-1.6 s ease-in-out (0.65,0,0.35,1), 3-6 % push per beat;
shake 0.5 s decay; glow flash 0.6 s; curtain 1.0 s; title in 0.9 s, hold 2.5-3 s; subtitle fade 0.12 s.

Palette: screen `#ffd98f → #e9983f → #74290f`; ink `#180b07`; curtain `#4a0f12`; gold `#f2c15a`; leather colours in `tokens.ts` (crimson, indigo, saffron, green, teal, ochre, maroon, violet, cream) and skin tones (blue, saffron, green, red, white, dark).

Sound: tanpura bed -24 dB (loops, ducks 4 dB under voice); wind -34; fire -28; bell -18; gong -14; conch -18; damaru -16; dholak -15; clack (puppet lands) -16; step -22; whoosh -16; flap -17;
twang -14; clang -13; mace -12; glow -20; chime -20; thunder -14. Voice is the loudest element; final mix about -16 to -18 LUFS, true peak below -1 dBTP.
