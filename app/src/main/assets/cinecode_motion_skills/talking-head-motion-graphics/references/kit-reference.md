# Kit reference

All times are **seconds**. `at` = when it appears, `out`/`until` = when it is gone, `r=[start,end]` =
visible range. Positions are pixels on the composition (1080×1920 or 1920×1080).

## `src/words.ts`

`const w = cue(WORDS)` → `w(index, "word", lead=0.04)` returns the word's time minus one frame of
lead and throws if the word at that index is not the one named.

## `src/kit.tsx` — core (shared by both formats)

**Time helpers** `FPS`, `fr(s)` seconds→frames, `useT()` current time in seconds,
`ease(t, a, b, easing?)` 0→1 between a and b (clamped), `inR(t, [a,b])`, `pop(frame, at, damping?)`
spring 0→1, `clamp`.

**Colours** `ACC GLOW SCREEN PURP GREEN MONEY AMBER GOLD NAVY_DEEP PAPER` (+ `C`, `F` in
`style/tokens.ts`).

| Component | Props | Notes |
|---|---|---|
| `Txt` | `at, out?, text, serif?, size?, color?, weight?, extra?` | One word or short phrase, blur-rise in. Put several in a flex row to reveal a line word by word. |
| `Eyebrow` | `at, out?, text, color?, size?` | Uppercase tracked label. |
| `Row` | `y, r, gap?, left?` | Centred (or left-aligned) flex row for `Txt`s. |
| `Sparkle` | `x, y, s, at, until?, color?` | Four-point star that pops and slowly turns. Punctuation, not decoration: one per beat. |
| `Diamond` | `at, size?, ring?` + children | Numbered badge. |
| `PersonIcon` | `size, ring?` | Generic avatar — use instead of the speaker's face. |
| `Cursor` | `x, y, o, press?` | Animate x/y yourself; `press` shrinks it for the click frame(s). |
| `Check` / `XStamp` | `at, size?, bg?` | Green tick / red cross that pop. |
| `Pill` | `at, text, bg?, color?, size?, rot?, glow?` | Rounded label. |
| `PopAt` | `at, x, y, rot?, until?, damping?` + children | Pops any element centred at x,y. |
| `ScreenCard` | `r, x?=120, y, w?=840, h, noOut?` + children | The glowing glass card (vertical defaults). Children are positioned inside it. |
| `Header` | `r, n, eyebrow, y?=210` + title `Txt`s | Diamond + eyebrow + title in the top band. |
| `Stepper` | `r, steps: number[], y?=92` | Pill with one dot per step; pass the time each step starts. |
| `Bullet` + `B` | `at, out, y, x?` / `at, out, text, serif?` | "✦ short line" under the chest card (`y={BY}`). |
| `Toast` | `at, x, y, title, sub, blue?, until?, w?` | White notification. |
| `GrowBar` | `at, w, h?, color, dur?, track?` | Bar that fills. |
| `Split` | `r` + children | Paper panel dropping from the top (vertical). Pair with `ARoll splits`. |
| `FullPaper` | `r` + children | Full-screen paper moment. |
| `ARoll` | `src, punch: [a,b,scale][], splits?, reveals?, origin?` | Vertical footage. No shade, grade untouched. |
| `BottomGradient` | `hide?: [a,b][]` | Soft dark fade on the bottom third only (below the face) for legibility of chest graphics; hide during splits. Leave it out if the creator wants the footage completely untouched. |
| `CommentCTA` | `r, keyword, typeAt, typeDur?, y?, followAt?` | Comment bar that types the keyword, send, optional follow pill. |
| `AppTile` | `size?, bg, border?` + children | Generic rounded app square. |
| `Chest` | children | Wrapper that maps chest-zone design coordinates below the neckline. Constants `DESIGN_TOP, CARD_TOP, CS, BY`. |

## `src/kit16.tsx` — wide layer (1920×1080)

| Export | Props | Notes |
|---|---|---|
| `LX`, `RX` | — | Centres of the left/right side zones. |
| `Gate` | `r` + children | Mounts children only inside the range. Wrap every scene. |
| `Ico` | `n, s?, c?, w?, fill?` | Line icon. Names: cap briefcase home doc page cart clock calendar play camera pin megaphone shield mail box truck lock unlock chat infinity search bulb card bank phone rec sheet users user star moon refund globe check arrow down calc list gift rocket path dumbbell question spark heart trend. Add more as 24-grid stroke paths in the `P` map. |
| `Glass` | `r, x, y, w, h, from?: "L"\|"R"\|"B"\|"T", cut?, rad?, glow?` + children | Glass card that slides in from a side. `cut` = no fade-out (scene ends on a cut). `h`/`w` may be animated to grow with content. |
| `glass(rad?, glow?)` | → style object | The same look for an element inside a `Pop`. `glow` must be a hex colour. |
| `Pop` | `at, out?, damping?, rot?, style?` | Scale-spring wrapper for anything in normal flow. |
| `Rise` | `at, out?, d?, dx?, style?` | Fade + rise (or slide with `dx`). |
| `Tile` | `s?, bg?, border?, rad?` | Rounded square that holds an icon. |
| `sans(size, weight?, color?)`, `serif(size, color?)`, `eyebrow(size?, color?)` | → style objects | For static text inside cards. |
| `inr(n)`, `count(t, a, b, from, to)` | | Indian-format number; eased counter. |
| `Toast16` | `at, out?, title, sub, blue?, w?, time?` | Larger toast for wide. Position its parent. |
| `SidePaper` | `r, w?=880` + children | Paper panel from the right. Children in panel coordinates (880×1080). |
| `ARoll16` | `src, punch, shifts?: [a,b][], origin?` | Wide footage. `shifts` = the `SidePaper` ranges. `origin` = face centre in %. |
| `Dot`, `LiveBadge` | | Pulsing dot; red LIVE pill. |
| `Chip` | `at, out?, text, bg?, color?, size?, rot?, icon?, glow?` | Pill with optional icon. |
| `Dots` | `at, x, y, w, color?, vertical?, out?` | Dotted connector that draws itself. |

## Adding to the kit

New objects should be built from the same parts — a `glass()` or white rounded surface, `Ico`, `Txt`,
`Pop` — so they inherit the look. Keep them time-driven (`at`, `r`) and free of layout assumptions,
and position them from the scene.
