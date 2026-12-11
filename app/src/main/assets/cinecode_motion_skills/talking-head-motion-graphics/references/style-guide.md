# Style guide

Contents: 1 Look · 2 Type · 3 Motion · 4 Layout 9:16 · 5 Layout 16:9 · 6 Balance · 7 Text · 8 The recurring kit · 9 Don'ts

## 1 · Look

Two surfaces, never mixed in one object:

- **Dark glass on footage.** Indigo screen `rgba(18,22,64,0.86)` with a 2.5–3 px blue border
  (`GLOW #5AB4FF`) that glows, a purple bloom bottom-right, a faint blue bloom top-left. White text.
  This is `ScreenCard` (vertical) / `Glass` (wide). It reads on any footage and hides whatever is
  behind it (a lamp, a hand).
- **Paper for explanations.** Off-white `#EFEDE9` with a faint 108 px grid and a soft vignette, ink
  text `#0D1625`, white rounded cards with soft shadows. Used for split-screens (`Split`,
  `SidePaper`) where a real diagram, checklist or screenshot needs room and contrast.

Colour is functional, not decorative:

| Token | Hex | Means |
|---|---|---|
| `C.accent` | `#1F6DD9` | the brand blue: buttons, key word on paper, active outline |
| `ACC` | `#A9CBFF` | the italic key word on dark |
| `GLOW` | `#5AB4FF` | card borders, active states, progress |
| `GREEN` / `MONEY` | `#3DD68C` / `#1FA866` | success, done, money in |
| `GOLD` / `AMBER` | `#F4C77A` / `#E9A23B` | premium, favourite, a number that matters, warnings |
| `C.red` | `#DD4A52` | "no", crossed out, live |

One accent per card. If green and gold and blue all shout in one card, nothing does.

## 2 · Type

- **Sans (Inter)** 700–800 for labels and numbers, 600 for body bits. Tabular numerals on counters.
- **Italic serif (EB Garamond)** for the one emphasised word of a line: "Ready to *earn*",
  "Problem *pakdo*". Serif is larger than the sans next to it (≈ 1.3–1.6×) because it is lighter.
- **Eyebrow**: 18–24 px, weight 700, letter-spacing 0.26–0.3em, uppercase, 60 % white. A category
  label above a title ("STEP 1", "THE SYSTEM"). Decorative — never the only carrier of meaning.
- Minimum sizes that survive a phone: vertical 1080 px wide → body ≥ 34, titles 48–96; wide
  1920 px → body ≥ 32, titles 54–100, chips ≥ 24.
- Mixed-language captions (Hinglish) are written in Roman script, the way the audience types.

## 3 · Motion

- **Pop** (scale spring, damping 9–13, stiffness 170, mass 0.7) for objects: tiles, badges, toasts,
  checks. Lower damping = more bounce = more important.
- **Blur-rise** (opacity + 14 px rise + blur 14→0 over ~0.2 s) for words (`Txt`, `Rise`).
- **Cards** slide ~70 px from their side with a back-ease, 0.36 s.
- **Start one frame before the word** (`cue()` does this). Never after.
- **Counters count up *to* the word**: start when the sentence starts, ease in-out, land exactly as
  the number is spoken. Never show `0` waiting; keep the number hidden until it moves.
- **Exits**: hard cut when the creator cuts; otherwise 0.18–0.22 s fade + blur. Nothing lingers after
  its sentence is over.
- **A-roll**: punch-in scale ≤ 1.06 (wide) / ≤ 1.04 (vertical), slow drift, switched only on the
  creator's cuts, origin on the face. During a split the A-roll slides aside in sync with the panel.

## 4 · Layout — vertical 1080 × 1920

```
   0 ┌──────────────────────────┐
     │  stepper pill   (y≈92)   │  top band: above the hair
     │  ◆ header row   (y≈210)  │
 300 ├──────────────────────────┤
     │                          │
     │        FACE              │  nothing here, ever
     │        chin / neck       │
1200 ├─── neckline (measure!) ──┤
     │  screen card (chest)     │  <Chest>: one card ≈ 630×220 after scaling
     │  ✦ one bullet line (BY)  │
1536 ├──────────────────────────┤
     │  keep empty: platform UI │  bottom 20 %
1920 └──────────────────────────┘
```

- `Chest` maps a card designed at y=1090 to sit below the neckline (top 1250, scale 0.75). Measure
  where the neck really ends and change `CARD_TOP` / `CS` / `BY` in `kit.tsx` if the speaker is
  framed differently. Creators check this first: "below where the neck ends", not "roughly under
  the chin".
- Punch-in origin for vertical is the neckline (`50% 64.5%`) so the face does not grow into the
  top band.
- A **paper split** drops from the top (900 px) and the A-roll slides down 420 px: the speaker stays
  visible under the panel. Use it once or twice per reel for the idea that needs a real picture.
- CTA: comment bar at y≈1150 (+ follow pill under it), still above the empty bottom band.

## 5 · Layout — wide 1920 × 1080

```
 ┌───────────────┬───────────────┬───────────────┐
 │  LEFT ZONE    │     FACE      │  RIGHT ZONE   │  side zones ≈ 550 px wide,
 │  x 70–640     │  x 690–1150   │  x 1280–1850  │  y 80–640
 │  centre LX    │  y 50–620     │  centre RX    │
 ├───────────────┴── neck ≈660 ──┴───────────────┤
 │        LOWER THIRD  y 760–1040                │  flows, name plates, CTA button
 └───────────────────────────────────────────────┘
```

- Numbers above are for a centred speaker; measure yours. With a 1.06 punch-in the face grows
  ~15 px each way — leave that margin.
- Side cards 400–560 px wide. Text straight on footage only where the background is dark and
  plain; otherwise put it in a card.
- **Paper side panel** (`SidePaper`, 880 px, from the right) with the A-roll shifted left 420 px
  (`ARoll16 shifts`). For diagrams and checklists that run 10–30 s. Start and end it on cuts when
  you can.
- Hands gesture into the lower side zones; a card will cover them. That is acceptable, a hand
  half-poking out from under a card edge is not — move the card.

## 6 · Balance

Judge each still as a poster:

- One element on the left with an empty right side looks unfinished. Give it a partner of similar
  visual weight (not necessarily similar size: a bright white toast balances a larger dark card).
- Pairs appear in the order they are spoken (left on the first phrase, right on the second) — the
  frame is briefly one-sided, then resolves. That is fine for under a second, not for three.
- A three-item group in wide format works as a triangle: left, right, lower-centre on the chest.
- If the footage itself is lopsided (a bright lamp on one side), treat the bright object as weight:
  cover it with a card, or put a temporary dark gradient + blur behind the graphics on that side.
  This local backing is the one exception to "do not touch the footage" — it sits behind a graphic,
  comes and goes with it, and never tints the speaker.
- A persistent element (a roadmap rail) needs a persistent partner (the detail card of the
  current step).

## 7 · Text

- Short bits, not sentences: "Part-time", "30 Days", "Stock ✗", "100% Refund".
- Show the *thing* and let the voice carry the sentence: a toggle flipping for "set it up once",
  a struck-through word for "you don't need…", a counter for a number.
- Do not subtitle. If the creator wants captions as well, that is a separate, plain layer.
- Never reveal a list item before it is spoken; show ghost placeholders (dashed outlines, numbered)
  so the viewer feels the count without reading ahead.

## 8 · The recurring kit

The recognisable objects, to be reused across an edit so it feels like one system:

diamond number badge · stepper pill · step header (diamond + eyebrow + title) · glowing screen card
· sparkle bullet line · white toast ("Payment received · +₹299 · now") · counter with tabular
numerals · progress ring / bar · toggle switch · search bar that types · mini browser window ·
paper split with a diagram · glass checklist / roadmap rail with ghost rows · icon tiles and chips ·
green check and red ✗ stamps · strike-through · LIVE badge · cursor click · comment-keyword CTA ·
follow pill · enrol button · four-point sparkle as punctuation.

## 9 · Don'ts

- No element on the face, chin or neck; no text over a bright patch of footage.
- No shade, tint, LUT or vignette on the A-roll. No change to the audio.
- No real logos or brand marks; no photo of the speaker's face inside a graphic.
- No paragraph text, no full-sentence captions inside cards.
- No empty card waiting several seconds for its content.
- No mid-take zoom changes. No graphic outliving its sentence.
- No invented facts presented as theirs — placeholder numbers are flagged in the hand-off.
