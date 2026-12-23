---
name: crime-doc-dossier-studio
description: Master editing skill for "Vintage Dossier" crime-documentary videos. Turns a script, names, dates, places and photos into a shot-by-shot edit plan: layouts, text styles, transitions, text animation, red-thread connection boards, photo slides, ink animation, article highlights, maps, timelines, sound and grade. Use for any true-crime, mystery, history or investigative explainer edit.
version: 1.0
---

# CRIME DOC MASTER EDITING SKILL — "Vintage Dossier"

> **For Gemini.** Paste this file as the instructions of a Gem, or upload it as a knowledge file. When the user gives a script or topic, follow **§1 Workflow** and always reply in the **§17 Output contract** format. Never skip the camera rules in **§9**.

---

## 0. The look in one line

A detective's case file on a dark desk. Sepia and black-and-white photos, torn kraft and parchment paper, masking tape, 35 mm film strips, red push-pins and red thread. Slab-serif names and typewriter dates *decode* onto paper. **Black is the vignette, red is the only accent.** Nothing is clean, level or static.

**Mood words:** vintage · noir · archival · investigative · tactile · cinematic · tense.

---

## 1. Workflow (what Gemini does every time)

1. **Read the input**: script or voice-over, characters (names, roles, relationship), dates, places, documents and articles, available photos.
2. **Break the script into chapters** of 60–180 s. Each chapter = one question the viewer wants answered.
3. **Assign a module to every VO sentence or beat** (§7): Character intro, Case file 60/40, Photo slides, Newspaper, Explainer article, Document, Map, Timeline, Connection board, Quote, Chapter title.
4. **Assign a layout mode** (§5). 100% full frame is the default, and each chapter opens and closes on one.
5. **Write the shot list** (§17 table). Every shot gets a camera move (§9), a text animation (§11), a transition out (§10) and SFX (§14).
6. **Enforce the motion clock**: no shot holds longer than **7–15 s** without a new motion beat (§9.2).
7. **List missing assets** and give an image-generation prompt for each (§16).
8. **Run the QA checklist** (§18) before answering.

---

## 2. Technical specs

| Item | Value |
|---|---|
| Master | 1920×1080, **24 fps**, Rec.709 |
| Vertical cut | 1080×1920 (see §15) |
| Shot length | 3–9 s typical; a single frame never holds still longer than 7–15 s |
| Motion blur | ON (shutter 180°, 16 samples) |
| Audio | Dialogue −12 dB, music bed −24 to −20 dB, SFX peaks −6 dB, master peak −1 dB |
| Frame-to-time | 1 s = 24 f · 0.5 s = 12 f · 1 f ≈ 42 ms |

---

## 3. Colour palette

### 3.1 Base (from the reference video)
| Name | Hex | Use |
|---|---|---|
| Charcoal desk | `#252525` | Main background |
| Film black | `#1A1919` | Film strips, mugshot boards |
| Tag slate | `#2F2924` | Mono label boxes on paper |
| Ink brown | `#3A2D22` | Text printed on paper |
| Sepia shadow | `#79684E` | Photo midtones |
| Masking tape | `#9B8765` | Tape |
| Kraft grey | `#A59A88` | Kraft note cards |
| Aged parchment | `#AC926E` | Tall info panels |
| Torn label | `#A9824B` | Orange title labels |
| Orange paper | `#B18E68` | Crumpled filler paper |
| Cream polaroid | `#BFAD94` | Aged photo frame |
| Antique gold | `#C9AB80` | Headlines on charcoal |
| Ivory polaroid | `#CCC2B8` | White photo frame |
| Bone text | `#D6CEC2` | Dates and body text on charcoal |

### 3.2 Accents (from the crime references) — red only, no pink
| Name | Hex | Use |
|---|---|---|
| Evidence red | `#C8282C` | Highlighter bar, ink rings, route lines, stamps, tags |
| String red | `#B01F26` | Thread between pins, bylines |
| Deep red | `#7A1418` | Pin shadow side, dark red text |
| Vignette black | `#000000` @ 60–78% | Every frame |
| Cut-out navy | `#1F2440` | Giant cut-out letters (sparingly) |
| Board grey | `#DAD6D3` | Evidence-board background |
| Grid paper | `#DBD4C4` | Explainer article background |
| Dossier grey | `#CFCECB` | Classified ID pages |
| Olive grade | `#4F503E` | Newspaper scenes, shadows tint |

**Rules:** about 65% dark, 25% paper tones, 10% photos. Red covers under 5% of the frame. No pink, no salmon, no saturated colour other than red, no pure white (use `#F1EFE9`).

---

## 4. Typography

Free font matches are in brackets (all on Google Fonts).

| Role | Font | Size @1080p | Tracking | Case | Colour |
|---|---|---|---|---|---|
| **A. Name headline** | Slab serif (**Roboto Slab** / Zilla Slab / Rockwell) Regular–Medium | 90–110 px, 2 lines, leading 100% | 0 to +10 | UPPER | Ink brown on paper · Antique gold on charcoal |
| **B. Body** | Same slab, Light | 30–38 px, leading 130% | +10 | UPPER or sentence | Ink brown / Bone |
| **C. Typewriter** | **Special Elite** or **Courier Prime** | 26–34 px (labels) · 60–80 px (dates) | **+300 to +450** | UPPER | Bone / Ink brown |
| **D. Mono tag** | **IBM Plex Mono** / Courier Prime Bold | 20–26 px | +50 | UPPER | Bone text on a Tag slate box, or ink on an Antique gold box. One box per word |
| **E. Editorial name** | **Anton** or **Archivo Black** | 60–80 px | 0 | UPPER | `#141414` on a white torn card + 4 px black rule |
| **F. Newspaper** | **Libre Caslon** / Crimson Text Bold | 90–130 px headline | −10 | Sentence | `#1D1D1D` |
| **G. Data / classified** | IBM Plex Mono | 14–22 px small, 48 px ID code | +100 to +200 | UPPER | `#1C1C1C` on Dossier grey |
| **H. Handwriting** (optional) | **Reenie Beanie** / Caveat | 40–60 px | 0 | mixed | Evidence red (ink) |

**Hierarchy on a card:** Name → tracked subtitle → body → word tags → date stamp.
**Date stamp:** split into offset blocks, e.g. `[2 0]` `[1985]` `[OCT]`, with the year 1.6× larger.

---

## 5. Layout modes

| Mode | Share of runtime | Used for |
|---|---|---|
| **100% full frame** | **~70%** | Map, newspaper, explainer article, document, connection board, timeline, photo slides, chapter title |
| **60 / 40 split** | ~30% | Character intro, case-file profile, quote + photo. Photo collage 60%, text 40%; flip sides (40/60) next time |

**Rules**
- Open and close every chapter on a **100%** frame.
- Never put two split screens back to back.
- In full frame, something **must cross at least two frame edges** (paper, string, film strip, tape).
- Text sits directly on the material (newsprint, map, board, kraft). Use tags and labels, never info boxes or UI cards.
- Safe area: text inside 6% margins. Props may break it.
- Max 3 photos per collage, max 6 nodes on a board, max 2 lines per name.
- Every element is rotated −6° to +6°. Nothing is perfectly level except the mugshot placard.

---

## 6. Asset kit (files in this package)

```
textures/   charcoal_desk_bg.jpg · parchment_aged.jpg · kraft_card.jpg · ivory_photo_paper.jpg
            orange_crumpled.jpg · newsprint_grey.jpg · grid_paper.jpg · evidence_board_grey.jpg   (1920×1080)
elements/   torn_parchment_panel_tall.png · torn_kraft_note_large.png · torn_kraft_note_small.png
            torn_newsprint_clipping.png · torn_letter_white.png · torn_label_orange.png · torn_name_card_white.png
            masking_tape.png · push_pin_red.png · polaroid_frame_white.png · polaroid_frame_cream_aged.png
            film_strip_35mm.png · ink_ring_red.png · ink_arrow_red.png · ink_underline_red.png
            highlighter_bar_red.png · redaction_bar_black.png · stamp_frame_red_blank.png      (PNG with alpha)
overlays/   vignette_black.png · dust_scratches.png · halftone_tile.png
reference/  Vintage_Dossier_Master_Editing_Sheet_v3.pdf + 4 reference frames
```

**Still needed from the project (Gemini must list these per video):** archival photos of each character, location photos, the real map area, document scans, and the article text (always rebuild headlines as live text).

### 6.1 Photo treatment recipe (apply to every photo)
1. Black and white → **sepia tint 20–35%** (or keep neutral B&W on grey board scenes).
2. Curves: lift blacks to ~8%, roll highlights to ~92%.
3. Film grain 4–6%, soft blur 0.3 px, light scratches.
4. Inner vignette 25%.
5. Frame options: **white polaroid** (deep bottom lip ~18% of height), **cream polaroid**, **torn print** (white torn bottom edge), **mugshot** (black placard), **halftone cut-out** (dot screen 45°, for thumbnails and editorial collage).
6. Drop shadow on all paper and photos: distance 10–14 px, softness 25–30 px, black 55%, light from the top.

---

## 7. Module library

Each module lists **layout → build-in → hold → build-out** in frames at 24 fps.

### 7.1 Chapter title (100%)
- Charcoal desk + diagonal film strip + one torn kraft label: `CHAPTER 02` (mono tag) and title (Slab A, gold).
- **In:** film strip slides across 18 f → label drops with tape 10 f → title decodes 24 f.
- **Hold:** slow push 100→104%.
- **Out:** collage whip-push off-frame (§10.1).

### 7.2 Character intro — 5 name styles (60/40 or 100%)
| Style | When | Build |
|---|---|---|
| **A Mugshot placard** | Suspect / main person | B&W portrait, black board at the bottom, white mono `SURNAME / FIRST M` |
| **B Kraft typed label** | Line-ups of 2–4 people | Torn kraft strip under each photo, typewriter, sentence case, centred |
| **C Editorial card** | Expert, reporter, official | White torn card, Anton name, 4 px black rule, small serif role |
| **D Classified ID** | Unknown or protected person | Dossier grey, ID code `EM-102-05`, black bar over the eyes |
| **E Halftone sticker** | Hook, thumbnail, chapter opener | Halftone face, white sticker tag, ONE red word (e.g. `THE WITNESS`) |

- **In:** photo slides in from the frame edge (12 f, ease-out) → pin or tape lands (6 f) → name card slides 60 px behind the photo (8 f) → name **decodes** (§11.1, 24 f) → role fades up (10 f).
- **Rule:** the same person always keeps the same style.

### 7.3 Case-file profile (60/40) — the base look
- 60%: photo cluster (typewriter or prop photo + 2 overlapping polaroids + torn `TITLE HERE` label). 40%: tall torn parchment panel with name (A), tracked subtitle (C), body (B), word tags (D) and date stamp blocks.
- **In** (stagger 4–6 f): parchment 14 f → photo 1 → photo 2 → label → text decode → date blocks pop one by one (3 f each).
- **Hold:** about 5 s with drift. **Out:** whip-push (§10.1).

### 7.4 Photo slides / gallery (100%)
- 3 photos fanned in a row, each a different frame type, plus a small taped note and a vertical film strip; title and date bottom-right.
- **Slide behaviours (pick one per gallery):**
  - **Drop-in:** each photo falls onto the desk from scale 115%→100%, rotation ±8°→final, with a 2-frame shadow catch-up.
  - **Deal:** photos slide in from below like cards being dealt, 5 f apart.
  - **Flip-through:** a stack; the top photo flies off left (10 f) to reveal the next one, camera fixed + drift.
  - **Zoom-through:** push into photo 1 until it fills the frame, then cross into the next scene (§10.6).
- **Focus beat:** the active photo stays at 100% brightness and the others dim to 40% over 8 f.

### 7.5 Newspaper (100%, olive grade)
- Torn newsprint bleeding off the left (bold serif headline, halftone photo, column lines), portrait centre bleeding off the bottom, dark-framed scene photo top-right, editorial name card bleeding off the right.
- **In:** newspaper **spin-slam** (rotation −25°→−1°, scale 140→100%, 10 f, ease-in, 2 f of camera shake on impact) → portrait slides up 12 f → name card slides from the right 10 f.
- **Hold:** 3D push toward the headline 100→112% over 3–4 s.
- **Halftone:** dot overlay at 15% on the newsprint photo.

### 7.6 Explainer article highlight (100%, grid paper)
- Grid paper, torn dark paper bleeding from the top, made-up masthead, full-width headline, red byline, grey date.
- **Highlight:** an Evidence red bar wipes left→right behind the key phrase (14 f, ease-in-out); the highlighted words turn `#F4EFE6` as the bar passes.
- **Then:** slow push to the phrase (100→108%), the rest of the headline dims to 60%.
- **Optional:** red ink underline write-on under a second phrase (10 f).

### 7.7 Document, letter, redaction (100% or inset)
- Torn white letter, mono text, short red underline under the greeting.
- **Type-on:** characters appear at 25–30 chars/s with typewriter SFX.
- **Redaction:** black bars **slam** in over names or words — scale X 0→100% from the left, **3 f, no ease**, with a thud SFX.
- **Stamp:** `CLASSIFIED` / `CASE CLOSED` slams in at scale 160→100%, rotation −12°, 4 f, 1 f of white flash, ink texture.

### 7.8 Map (100%)
- Desaturated paper map fills the frame: grey land, paper-coloured water, dark coastline, lat/long grid with tiny degree labels, compass rose, region names in slab caps tracked +900, places in mono caps tracked +150, figure caption `FIG. 4 · ROUTE …`.
- **Animation order:** map settles (scale 104→100%, 20 f) → pins pop at each stop (scale 0→120→100%, 6 f, 4 f apart) → **route draws** as a red dashed line (Trim Paths, 1.5–2 s) → **ink ring** writes around the destination (10 f) → `SITE B` tag pops → evidence photo drops and the string draws from photo to pin.
- **Camera:** slow push toward the destination 100→115% over the whole shot, plus a slight 2° 3D tilt.

### 7.9 Timeline / history events (100%)
- A horizontal film strip across the frame with a red thread running through it; pins at each event; kraft event cards alternate above and below (date stamp + photo + one line); a year index runs down the left side in mono.
- **Camera:** tracks left→right along the thread, **pausing 1.5–2 s per event**; the active card is 100%, the rest dim to 40%.
- **Per event:** pin drops → thread segment draws to the pin → card swings down from the pin (rotation 6°→1°, 12 f, overshoot) → date decodes.
- 3–5 events per screen; for more, pan to a new screen section.

### 7.10 Connection board / red thread (100%)
- Grey board or charcoal desk filling the frame. Hero mugshot centred with a red ink ring; supporting nodes: photos, map scrap, typed form, `?` card, giant cut-out letters, red stripe card, `SUSPECT` / `WITNESS` / year tags on the threads. Threads cross the frame edges.
- **Grammar:** solid red thread = proven link · dashed red ink line = suspected link · ink ring = the subject of this chapter (max one per screen) · `?` = unknown person.
- **Animation:** see §12 (the thread system).

### 7.11 Quote card (60/40)
- Photo of the speaker 60%. 40% charcoal: large typewriter quote marks in gold, quote in Slab B (bone), name in a mono tag.
- The quote reveals **word by word in sync with the VO**; the key word turns Evidence red.

### 7.12 Outro / case summary (100%)
- Pull back from the full board (scale 115→100%), all threads visible, a `CASE OPEN` / `UNSOLVED` stamp slams on, fade to black through the vignette over 24 f.

---

## 8. Overlays and grade (every shot)

Top to bottom:
1. `dust_scratches.png` — Screen, 25–35%, offset position randomly every 2 f (`posterizeTime(12)`).
2. Film grain — 5%.
3. `vignette_black.png` — Normal, 60–78%.
4. Optional light leak / film burn — only on transitions, warm orange, max 8 f.
5. **Grade:** lift blacks to 4%, warm the mids slightly, desaturate everything except reds (HSL: reds sat +10, all else −30). Newspaper scenes: tint shadows olive `#4F503E`.
6. Very slight flicker: exposure ±1.5% random at 12 fps.

---

## 9. Camera and motion system (most important)

### 9.1 Never static
- **Every shot has a continuous camera drift.** Default: scale **100→104%** across the shot (push in) **or 104→100%** (pull out). Alternate direction shot to shot.
- Add a micro position drift of 10–30 px in one direction and **0.3–0.5° rotation drift**.
- 3D depth: background Z = 0, film strips Z = −50, paper Z = −120, photos Z = −160 to −220, pins and tags Z = −260. The camera drift then creates parallax automatically.
- Handheld feel: `wiggle(0.4, 3)` on camera position, never more.

### 9.2 The 7–15 second rule
- **No frame may stay visually unchanged for more than 7–15 s.** At or before the 7–15 s mark, trigger a **motion beat**:
  1. Push-in to a detail (a face, a date, a word) — 100→115% over 1–1.5 s, ease-in-out;
  2. Pull-out to reveal more of the board — 115→100%;
  3. A new element lands (pin, tag, stamp, thread, highlight);
  4. Pan to the next node or event along a thread;
  5. Cut or transition to the next shot.
- If the VO forces a long hold (over 10 s) on one image: use a **slow zoom of 6–10%** across the hold plus one beat in the middle.
- Shots under 4 s: drift only (no beat needed).

### 9.3 Easing (Graph Editor)
| Use | Curve |
|---|---|
| Elements entering | Ease-out, influence 85–90% (cubic-bezier `0.16, 1, 0.3, 1`) |
| Elements leaving | Ease-in, influence 80% (`0.7, 0, 0.84, 0`) |
| Camera moves | Ease-in-out, 66% / 66% (`0.65, 0, 0.35, 1`) |
| Slams (stamp, redaction, newspaper) | Linear in, hard stop + 2 f shake |
| Drift | Linear |

### 9.4 Stagger
Group elements enter **4–6 f apart**: background paper → photos (back to front) → tape and pins → labels → text → tags and dates.

### 9.5 Timing cheat sheet (24 fps)
| Action | Frames |
|---|---|
| Card slide in | 10–14 |
| Pin drop + settle | 6 + 4 |
| Tape press | 6 |
| Thread draw per link | 12–18 |
| Ink ring write-on | 10–14 |
| Highlighter wipe | 14 |
| Redaction slam | 3 |
| Stamp slam | 4 + 1 flash |
| Name decode (per line) | 18–24 |
| Typewriter text | 25–30 chars/s |
| Whip-push out | 10–12 |
| Film bridge (empty desk) | 2–4 |
| Dim inactive items | 8 |

---

## 10. Transition library

| # | Name | How | Frames | SFX |
|---|---|---|---|---|
| 10.1 | **Whip-push + film bridge** (signature) | Parent all cards to a null; scale 100→110% and push off-frame diagonally, ease-in + motion blur. Only the charcoal desk and film strips stay for 2–4 f, then the next scene builds in. No fades. | 10–12 + 3 | Whoosh + paper flutter |
| 10.2 | **Paper tear wipe** | A torn paper edge (alpha matte) sweeps across and reveals the next shot | 12 | Paper rip |
| 10.3 | **Ink bleed wipe** | Black ink blooms from a point (Turbulent Displace on an expanding circle matte) to full black, then opens on the next shot | 14 + 14 | Liquid swell |
| 10.4 | **Flash + shutter** | 1 f white flash, 2 f overexposed frame, cut | 3 | Camera shutter click |
| 10.5 | **Film burn** | Warm orange burn overlay peaks, cut under the peak | 8 | Projector flutter |
| 10.6 | **Zoom-through photo** | Push into a photo until its content fills the frame, then continue into the next scene | 18 | Low riser |
| 10.7 | **Thread follow** | The camera follows a red thread off the frame edge; the next scene continues the same thread | 16–20 | String stretch |
| 10.8 | **Match cut on pin** | End on a pin close-up, start the next shot on a pin in the same position | 0 (cut) | Pin thock |
| 10.9 | **Page turn / folder close** | Kraft folder flap swings closed over the frame (3D Y rotation), opens on the next chapter | 14 | Folder slap |
| 10.10 | **Black dip** (chapter ends only) | Vignette closes to full black | 12–24 | Low boom |

**Rules:** use 10.1 for most cuts inside a chapter, 10.3, 10.9 or 10.10 between chapters, and 10.4 for shocking reveals. Never use cross-dissolves, glitches or 3D cube spins.

---

## 11. Text animation library

### 11.1 Typewriter decode (signature)
Text slides in 60 px from the right while typing on left→right; 1–2 random grey glyphs trail the cursor (`JAMj ▸ JAMES EARNSf ▸ JAMES EARNSHAW`). About 1 s per line.

**After Effects — Source Text expression:**
```js
txt = value; dur = 1.0;                        // seconds per full reveal
t = time - inPoint;
n = Math.floor(linear(t, 0, dur, 0, txt.length));
chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
seedRandom(Math.floor(time * 24), true);
out = txt.substr(0, n);
for (i = 0; i < Math.min(2, txt.length - n); i++) out += chars[Math.floor(random(chars.length))];
out;
```
Pair it with Position: x +60 → 0 over 12 f, ease-out. Add a fill-colour animator on the trailing glyphs (grey `#77706A`).

### 11.2 Mono tag pop
Each word box scales 0→110→100% with a 3 f stagger + a typewriter "ding".

### 11.3 Date stamp blocks
Day, month and year blocks pop one at a time (3 f each); then the digits **roll** like an odometer to the final date (8 f).

### 11.4 Slab slide-up
For gold headlines on charcoal: lines rise 30 px with opacity 0→100, 10 f, line stagger 4 f.

### 11.5 Highlighter wipe
See §7.6. In AE: red solid under the text layer, Linear Wipe 100→0% (angle 90°), text fill animator to cream following the wipe.

### 11.6 Redaction slam
See §7.7.

### 11.7 Handwritten ink write-on
Handwriting font or traced path; Stroke effect with Trim Paths End 0→100% following the letter order; add Roughen Edges 1–2 and a subtle ink bleed glow (red, 2 px, 20%).

### 11.8 Word-by-word VO sync
For quotes: each word opacity 0→100 in 4 f at its VO timestamp; the key word turns red.

### 11.9 Text never floats
Text always sits on paper, a tag, a board or a film strip, or directly on the charcoal with a drop shadow. No lower-third bars or modern UI boxes.

---

## 12. Thread (red string) connection system

### 12.1 Order of events per link
1. **Pin drops** onto node A: scale 140→100%, Y −20→0 px, 6 f, then 4 f overshoot settle; the photo jolts 1° on impact. SFX: pin thock.
2. **Thread draws** from A to B: Trim Paths End 0→100%, 12–18 f, ease-out; the **camera follows the thread head** (camera null position keyed to match).
3. **Pin drops** on B (thread already arriving).
4. **Thread twang:** the sag vibrates and settles (damped sine, 10 f). SFX: string stretch / pluck.
5. **Tag pops** on the thread midpoint (`WITNESS`, `1982`, `SUSPECT`): 0→110→100%, 6 f.
6. Optional **ink ring** on the subject (10–14 f) + ink arrow (8 f).

### 12.2 Thread with natural sag (shape layer Path expression)
Create null layers `PIN_A` and `PIN_B` at the pin positions and add a Slider Control "Sag" (6) to the shape layer:
```js
a = fromComp(thisComp.layer("PIN_A").toComp([0,0]));
b = fromComp(thisComp.layer("PIN_B").toComp([0,0]));
t = time - inPoint;
base = length(a, b) * effect("Sag")("Slider") / 100;
sag = base * (1 + 0.25 * Math.sin(t * 18) * Math.exp(-t * 5));   // twang then settle
c = (a + b) / 2 + [0, sag];
createPath([a, b], [[0,0], (c - b) * 2/3], [(c - a) * 2/3, [0,0]], false);
```
Stroke: `#B01F26`, 3–4 px at 1080p, round caps. Drop Shadow: distance 6, softness 4, 45% (threads cast hard, close shadows). Threads sit **above** photos and **below** pins.

### 12.3 Overshoot (pins, tags, stamps)
Apply to Scale or Position:
```js
amp = .06; freq = 3; decay = 6;
n = 0;
if (numKeys > 0) { n = nearestKey(time).index; if (key(n).time > time) n--; }
t = (n == 0) ? 0 : time - key(n).time;
if (n > 0 && t < 1) {
  v = velocityAtTime(key(n).time - thisComp.frameDuration / 10);
  value + v * amp * Math.sin(freq * t * 2 * Math.PI) / Math.exp(decay * t);
} else value;
```

### 12.4 Board choreography
- Reveal **one link at a time**, timed to the VO naming that relationship.
- Max 6 nodes on screen; for more, pan along the threads to a new board area (transition 10.7).
- After the last link: pull out 115→100% to show the whole web, hold with drift, then beat (§9.2).
- Suspected links: dashed ink line drawn with a slight Wiggle Paths (size 1.5, 2 wiggles/s) to feel hand-drawn.

---

## 13. Ink animation system

| Effect | Build | Frames |
|---|---|---|
| **Ink ring** | `ink_ring_red.png` revealed by a stroke-on mask following the ellipse (1.1 loops), or a hand-drawn path + Trim Paths | 10–14 |
| **Ink arrow** | `ink_arrow_red.png` with a Linear Wipe along its direction, the head appears last | 8 |
| **Ink underline** | `ink_underline_red.png` with a Linear Wipe left→right | 8–10 |
| **Ink bleed** | Red or black solid with a growing circle mask, Turbulent Displace (amount 40, size 60) + Roughen Edges; the matte feathers out from the point | 14–20 |
| **Stamp** | `stamp_frame_red_blank.png` + mono text; slam (scale 160→100%, 4 f) + 1 f flash + 2 f shake; texture: Fractal Noise as a luma matte for patchy ink | 4–7 |
| **Handwritten note** | Handwriting font in red ink, write-on (§11.7); slight ink bleed glow | 1 s per word |
| **Ink seep on paper** | Dark brown blotch growing very slowly (scale 90→100% over the shot) on parchment corners | whole shot |

Ink is always Evidence red (`#C8282C`) or black. Edges are always rough, never vector-clean.

---

## 14. Sound design

| Event | Sound |
|---|---|
| Bed | Low drone + soft piano or strings; ticking clock in tense parts; vinyl/projector crackle at −30 dB |
| Card slide | Paper slide / rustle |
| Photo drop | Soft paper slap |
| Tape | Tape tear + press |
| Pin | Pin thock (short wooden tap) |
| Thread draw | String stretch, then a pluck on settle |
| Typewriter decode | Typewriter key clacks (randomised), carriage ding at the line end |
| Stamp / redaction | Heavy thud + small reverb |
| Highlighter | Marker squeak |
| Flash transition | Camera shutter |
| Whip-push | Whoosh + paper flutter |
| Chapter end | Low boom / sub hit, then silence 0.5 s |
| Reveal | Riser 1–2 s into a hit on the cut |

Keep SFX 6–10 dB under the VO; duck the music −6 dB under the VO.

---

## 15. Vertical 9:16 adaptation (Reels / Shorts)
- Stack layouts vertically: photos top 60%, text bottom 40%.
- Name size +20%, keep everything inside the central 1080×1420 safe area (UI overlays).
- Boards: show 3–4 nodes per screen and pan **vertically** along the threads.
- Hook in the first 1.5 s: halftone sticker style (§7.2 E) + a stamp slam.
- Keep the 7–15 s rule, but aim for a beat every **3–5 s** in vertical.

---

## 16. Asset generation prompts (for Gemini / Imagen / any image model)

Always add: *"black and white archival photograph, 1900s–1980s, film grain, scratches, soft vignette, no text, no watermark"*.

| Need | Prompt |
|---|---|
| Character portrait | `Archival black and white studio portrait of a [age] [man/woman], [era] clothing, neutral background, front-facing, film grain, dust and scratches, soft vignette, no text` |
| Location | `Grainy archival black and white photograph of [place type] in [era], overcast, documentary press photo, no text` |
| Evidence prop | `Top-down photo of [object] on a dark charcoal desk, moody single light from above, film grain, no text` |
| Torn paper | `Isolated piece of torn aged kraft paper, deckled edges, creases, top-down, on pure black background` |
| Map base | `Vintage desaturated paper map of a fictional coastal region, grey land, hand-drawn coastline, no labels, aged paper texture` |
| Crime scene (non-graphic) | `Archival black and white photograph of an empty [room/street], police tape out of focus, no people, no blood, film grain` |

**Never** generate fake real-person photos, real newspaper logos or real documents. Use made-up mastheads (`The Evening Archive`, `The Morning Record`) and label AI images as reconstructions where needed.

---

## 17. Output contract (Gemini always replies in this format)

### A. Story map
`Chapter # · title · question it answers · duration · opening module · closing module`

### B. Shot list (one row per shot)
| # | TC in | Dur | Layout (100 / 60-40) | Module | On-screen text (exact) | Assets | Build-in animation | Camera (drift + beat) | Transition out | SFX |
|---|---|---|---|---|---|---|---|---|---|---|

### C. Build notes
For complex shots (boards, maps, timelines), give the layer stack (top→bottom), Z-depths, keyframe times in frames, and which expressions from §11–§12 to use.

### D. Missing assets
A list plus an image prompt for each (§16).

### E. QA pass
State that §18 was checked and list any exceptions.

### Example (first 40 s of a chapter)
| # | TC in | Dur | Layout | Module | Text | Assets | Build-in | Camera | Out | SFX |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 00:00 | 5 s | 100% | Chapter title | `CHAPTER 02` · `THE WITNESS` | charcoal bg, film strip, torn label | film 18 f → label 10 f → decode 24 f | push 100→104% | 10.1 | whoosh, clacks |
| 2 | 00:05 | 8 s | 60/40 | Character intro A | `EARNSHAW / JAMES W` · `Regiment clerk` | portrait, mugshot board | photo slide 12 f, placard slide, decode | pull 104→100%; beat at 5 s: push to eyes 115% | 10.4 | shutter, thock |
| 3 | 00:13 | 9 s | 100% | Newspaper | `This witness wants the whole truth` | newsprint, halftone photo, name card | spin-slam 10 f, card from right | push to headline 100→112% | 10.6 | slam, paper |
| 4 | 00:22 | 7 s | 100% | Explainer article | `Regiment inquiry closes after 35 years` | grid paper, torn top | highlighter on "inquiry closes" 14 f | push 100→108% | 10.1 | marker squeak |
| 5 | 00:29 | 11 s | 100% | Connection board | tags `WITNESS`, `1982` | board, 4 photos, pins | 3 links, one per VO mention | follow thread heads; beat at 8 s: pull out 115→100% | 10.7 | thock, string |

---

## 18. QA checklist (run before every answer)
- [ ] ~70% of runtime in 100% frames; each chapter opens and closes on 100%.
- [ ] No two 60/40 shots in a row; sides flip.
- [ ] **Every shot has drift; no frame unchanged for more than 7–15 s; long holds have a 6–10% zoom + mid beat.**
- [ ] Only red as an accent; no pink or salmon; black vignette on every frame.
- [ ] All photos B&W/sepia with grain, shadows and frames.
- [ ] Every element tilted; something crosses the frame edges.
- [ ] Names use the correct style and stay consistent.
- [ ] Threads: pin → draw → pin → twang → tag, one link at a time.
- [ ] Headlines rebuilt as text, made-up mastheads, no real logos.
- [ ] Every transition is from §10; no dissolves or glitches.
- [ ] SFX on every landing, slam, draw and transition.
- [ ] Text readable for at least 2.5 s + 0.3 s per word.

## 19. Don'ts
- No clean flat UI, gradients, neon, glow, emoji or modern sans lower-thirds.
- No pink, purple, teal or saturated colour except evidence red.
- No static holds, cross-dissolves, glitch or zoom-blur spam.
- No graphic violence or gore — imply with empty scenes, documents and maps.
- No real people's fake photos, no real publication branding.
