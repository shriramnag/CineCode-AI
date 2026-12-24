---
name: puppet-creative-toolkit
description: Catalogue of the Indian Mythology Puppet Studio Remotion components (kit.tsx) with props, iconography for the main characters, and layout and camera recipes for epic episodes. Use while planning and coding Stage 7.
---
# Components in `src/styles/puppet/kit.tsx` (import from "../../styles/puppet/kit"; colours from `T.color.leather` in tokens.ts)
Stage & camera
- `Screen cx cy tint`: backlit cloth screen (screen space, first). `Frame`: curtain valance + vignette + grain (after the world). `Shake at=[sec]`: impact shake. `GlowFlash t dur color`. `CurtainWipe t dur`. `Shutter t`.
- `WorldCam keys={K[]}`: camera over world px, `K={t,x,y,z,r}`; `Par d`: parallax layer (0.2 far, 1 action). `kf(keys,s,prop)`, `useSec()`, `useProg(t,dur)`, `usePs()` (15 fps puppet time).
Text
- `TitleCard hi en t x y size hold` · `SourceTag text t dur` · `Subs sentences showHi bottom` (sentences from sentences.json).
Puppet
- `Puppet keys t0 face head gear prop skin cloth cloth2 pose poseKeys blend arms rod from heads hop`: keys place the FEET (x,y), `s` scale (1 ≈ 420 px tall), `r` tilt. `face={-1}` mirrors. `from` = entrance offset (default rises from below).
  - head: `human | vanara | rakshasa | ravana` (+ `heads={3..9}` for extra faces); gear: `mukut | jata | feather | helmet | none`; prop: `bow | mace | trishul | flute | chakra | sword | lotus | none`; `arms={4}` for Vishnu/Devi.
  - poses: `idle raise point pray draw leap fight bow fall walk sit`. `poseKeys=[{t,pose}]` blend over `blend` seconds; `walk` animates legs/arms; `hop` bounces.
- `Halo x y r t` (prabhavali), `Sparks x y t n spread color`, `Flame x y s t`.
Scenery (all leather, world px): `Sun`, `Moon`, `Mountains x y w h color seed` (y = base line), `Temple x y s`, `Tree x y s`, `River x y w h`, `Cloud`, `Lotus`, `Deer` (golden deer; `run`), `Chariot spin color`, `Ground x y w` (put AFTER puppets; hides rods; feet y = ground y + 20).
`Leather d fill perf stripe` + `PerfDefs`: build any new silhouette in the same style.

# Iconography (respectful, recognisable, simple)
- Rama / Krishna: blue skin, mukut (Krishna: `gear="feather"`, `prop="flute"`); Rama `prop="bow"`. Lakshmana saffron skin + bow. Sita: saffron/cream skin, cloth green or yellow, `gear="mukut"`.
- Hanuman: `head="vanara"`, saffron skin, `prop="mace"`, `gear="none"`. Sugriva/Vali: vanara, other colours. Jambavan: vanara, dark.
- Ravana: `head="ravana" heads={5..9}`, dark skin, `gear="mukut"`, `arms={4}` when needed. Rakshasas: `head="rakshasa"`, dark/red skin, `prop="sword"`.
- Shiva: white/blue skin, `gear="jata"` (crescent moon built in), `prop="trishul"`, damaru sound. Parvati/Devi: `arms={4}`, red/green cloth, `prop="lotus"`. Vishnu: blue, `arms={4}`, `prop="chakra"`. Brahma: red/ochre. Indra: `gear="mukut"`, white skin, `prop="none"`; his vajra is a zig-zag leather shape (build with `Leather`) + thunder sound.
- Arjuna: `prop="bow"`, helmet or mukut; Bhima: `prop="mace"`; Karna: ochre skin + `gear="helmet"` (kavacha glow via Halo); Duryodhana: `prop="mace"`, maroon; Krishna on the `Chariot` with spin for Kurukshetra.
- Rishis: `gear="jata"`, cream skin, pale cloth, `prop="none"`, pose `pray`/`raise` (a curse = `raise` + Sparks + bell). Animals: `Deer`; birds and others: build a new leather shape.
- Never comic, never gory; gods stand tall in the frame, a halo for divine moments, bow pose for reverence.

# Recipes
- **Curse / boon**: sage puppet `raise` + `Sparks` + bell → target puppet `fall` (or glow) → camera push on the target.
- **Journey**: puppet `walk` crossing a long diorama while the camera pans and far layers slide slower; river and clouds drift; footstep sounds.
- **Battle**: two puppets facing, `fight` poses, camera pulls back; on each clash `Sparks` + `Shake` + clang; the end is a `GlowFlash`, never blood.
- **Divine appearance**: screen dims (`tint`), `GlowFlash`, `Halo`, conch/gong, puppet rises slowly on its rod.
- **Maya (illusion)**: the golden `Deer` bounding across the diorama with chime; a puppet turns to look; the deer leads the camera away.
- **Chapter change**: `CurtainWipe` closes, set and tint change behind it, opens with a bell; or a long pan to the next diorama.
- **Finale**: cast lined up in a tableau, `bow`/`pray` poses, a `Flame` (diya) grows, last bell, 1 s of quiet.
Framing tips: keep the speaking subject in the middle 50 % of the screen; subtitles live at the bottom, so keep feet and the ground line above y 880 on screen; at least 36 px between any title and a puppet.
