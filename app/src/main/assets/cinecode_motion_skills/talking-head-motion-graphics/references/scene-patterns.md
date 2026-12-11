# Scene patterns

Contents: 1 They say → you show · 2 Structure of a long edit · 3 Code patterns

## 1 · They say → you show

Pick the object a viewer already knows from their phone; it explains faster than words.

| What is said | Show |
|---|---|
| "If you are a student / employee / …" (audience list) | One icon tile + label per persona, each popping on its word; wide: left, right, lower-centre |
| "In the next 3 minutes…" / a duration | Ring that sweeps with the number inside |
| "in 30 days" | Calendar card: number counts 1→30 while a 30-dot grid fills, last dot green |
| "your first income / a sale / payment" | White toast "Payment received · +₹…" (+ gold ₹ coin) |
| "you earn daily / on autopilot" | Three toasts stacking with day labels |
| "just do A, then B, then C" | Numbered step cards in a row with dotted connectors, ticks on "that's it" |
| "how the system works" (cause → effect) | Paper split: 3 stage rows — illustration left, label right, connectors drawn as each stage is named |
| A number that should impress | Counter that lands on the word + small sparkline; follow with a "proof" card as counterweight |
| "I'm not going to push you to buy" | Fake "Buy now" button → red ✗ stamp, greys out |
| "first do X, then Y, then Z" (advice order) | Vertical list in a card that grows row by row, previous row gets a tick |
| "X followers / subscribers" | Profile card: generic avatar, skeleton handle lines, counter, Follow → Following press |
| "I also teach at / work with …" | Badge card: icon tile + name in text + role in serif + tick |
| "set it up only once" | Toggle flicking on + gold "1×" badge |
| "from anywhere in the world" | Rotating wire globe + pin dropping |
| "make it once, sell it again and again" | "1×" + one document on the left, "∞" + racing sales counter on the right |
| "no stock, no delivery, no …" | The object (boxes, truck) + red ✗ stamp + struck-through label; pair them left/right |
| "instantly / automatically" | Lock → unlock with a bar filling to 100 % |
| "Number 1: …, Number 2: …" (modules, chapters) | Persistent roadmap rail on one side (ghost rows → active → done) + a detail card on the other that changes per item |
| "find a product that is in demand" | Search bar typing, result rows, demand bars growing, "In demand" chip on the winner |
| "build a landing page" | Mini browser window assembling block by block, Buy button last |
| "manually or with AI" | Segmented toggle moving from one to the other; AI state gets a shimmer sweep + sparkle |
| "free" | Gold chip, rotated, stuck on the card corner |
| "accept UPI / bank / cards" | Three method tiles popping in order → green "Payment done" bar |
| "organic vs paid" | Two columns; the one being discussed lights up, the other dims; platforms as neutral icon + name rows |
| "live session / I show it live" | Card with red LIVE badge, content inside reacting (sold toasts) |
| "2–3 times a month" | Month grid with 2 solid + 1 lighter day marked |
| "doubts get solved" | Amber "?" bubbles that flip to green ticks |
| "what you get" (long list) | Paper checklist: 6 ghost rows, each row lands on its phrase with icon, title, 1–3 small chips for the details, green tick |
| "who it's for" | Glass card that grows one row per criterion, each with a tick |
| "who it's NOT for" | Red-glow card: the idea in big type → strike-through + ✗ stamp |
| "you do the work, I show the way" | Two rows: label left, owner chip right ("Mehnat → Aapki", "Raasta → Mera") |
| "zero risk / guarantee" | Shield with a percentage counting 100 → 0, turns green on "zero" |
| "watch N modules, mail within 7 days, full refund" | Card growing in three steps: numbered tiles ticking → amber "7 DIN" + mail flying in → green "100% Refund" bar; "No questions asked" chip |
| "click the button below / link in bio" | Big pill button on the lower third, bouncing chevrons, cursor travels and clicks, button turns green |
| "comment WORD" (reels) | Comment bar typing the keyword + send + follow pill |
| The creator inserted b-roll (phone, screen) | Leave it visible. Add a tracked highlight ring on the key figure and a clean callout card repeating it, joined by a dotted line |
| They refer to a real post, product or page | Use their screenshot in a phone or browser frame on a paper split, with a highlight box on the relevant part |

## 2 · Structure of a longer edit (trailer, 2–5 min)

Vary the three modes so the edit has rhythm:

1. **Full frame + paired side cards** — the default.
2. **Paper split** — for an explanation or a list that runs 10–30 s. Two or three per video.
3. **Persistent rail + changing detail** — for an enumerated middle section.

Open with what the video is (small tag: "Course trailer · Name"), close with one clear CTA. Reuse
the same object for the same meaning throughout (money is always the white toast; "done" is always
the green tick).

## 3 · Code patterns

### Counter that lands on the word
```tsx
const cs = w(322, "maine"), ce = w(329, "lakh") + 0.1;        // sentence start → number spoken
const n = 2000000 * ease(t, cs, ce, Easing.inOut(Easing.quad));
<div style={{ opacity: ease(t, cs - 0.05, cs + 0.15) }}>      {/* hidden until it moves: no "₹0" */}
  <span style={{ ...sans(76, 800), fontVariantNumeric: "tabular-nums" }}>{`₹${inr(n)}`}</span>
  {t >= plus && <span style={{ transform: `scale(${pop(f, plus, 9)})` }}>+</span>}
</div>
```

### Card that grows with its content (never an empty card)
```tsx
<Glass r={[a, out]} x={1300} y={190} w={520}
  h={164 + 136 * ease(t, r2 - 0.22, r2 + 0.1) + 136 * ease(t, r3 - 0.22, r3 + 0.1)} from="R">
```

### Ghost placeholders (the count is visible, the content is not)
```tsx
{ROWS.map((r, k) => t < r.at
  ? <div key={k} style={{ ...box(k), border: "3px dashed rgba(13,22,37,0.13)" }} />   // numbered skeleton
  : <Row key={k} {...r} />)}
```

### Phases inside one card (same card, changing content)
```tsx
const Phase: React.FC<{ r: [number, number]; cutIn?: boolean; cutOut?: boolean; children: React.ReactNode }> = ({ r, cutIn, cutOut, children }) => {
  const t = useT();
  if (t < r[0] - 0.02 || t >= r[1]) return null;
  const o = (cutIn ? 1 : ease(t, r[0], r[0] + 0.18)) * (cutOut ? 1 : 1 - ease(t, r[1] - 0.18, r[1]));
  return <div style={{ position: "absolute", inset: 0, opacity: o, filter: o < 0.98 ? `blur(${(1 - o) * 8}px)` : undefined }}>{children}</div>;
};
```
Use `cutIn`/`cutOut` when the phase boundary is one of the creator's cuts.

### Roadmap rail (active → done)
```tsx
const next = M[k + 1]?.n ?? 1e9;
const hi = ease(t, m.n, m.n + 0.2) * (1 - ease(t, next - 0.05, next + 0.15));   // highlight only while active
<div style={{ background: `rgba(90,180,255,${0.17 * hi})`, border: `2px solid rgba(90,180,255,${0.8 * hi})` }}>
  <Diamond at={m.n} size={50}>{k + 1}</Diamond>
  <Txt at={m.t} text={m.label} />                         {/* title appears when the NAME is spoken */}
  {t >= next && <Check at={next} size={42} />}
</div>
```
The number appears on "Number three", the title only when the title is spoken — they can be seconds
apart.

### Strike-through
```tsx
const p = ease(t, at, at + 0.22);
<div style={{ position: "relative", display: "inline-block" }}>
  <span style={{ ...sans(50, 800), opacity: 1 - p * 0.45 }}>Stock</span>
  <div style={{ position: "absolute", left: -8, top: "52%", height: 6, borderRadius: 3, width: `calc(${p * 100}% + ${16 * p}px)`, background: C.red }} />
</div>
```

### Typed text and a click
```tsx
const typed = Math.round(Q.length * ease(t, q0, q1, Easing.linear));
<span>{Q.slice(0, typed)}{typed < Q.length && Math.floor(t * 5) % 2 === 0 ? "|" : ""}</span>

const cp = ease(t, moveStart, clickAt, Easing.inOut(Easing.cubic));
const press = t >= clickAt && t < clickAt + 0.12;
<Cursor x={x0 + cp * dx} y={y0 + cp * dy} o={1} press={press} />      // target scales 0.93 while pressed
```

### Tracked highlight on b-roll
```bash
python3 scripts/track_template.py footage.mp4 101.92 7.2 758 352 148 54 src/track.json
```
```tsx
const k = Math.max(0, Math.min(TRACK.length - 1, frame - Math.round(101.92 * FPS)));
const [px, py] = TRACK[k];
<div style={{ position: "absolute", left: px - 14, top: py - 12, width: 164, height: 50, borderRadius: 14,
  border: `4px solid ${GLOW}`, boxShadow: `0 0 18px ${GLOW}` }} />
<svg width={1920} height={1080} style={{ position: "absolute" }}>
  <line x1={px + 150} y1={py + 13} x2={cardX} y2={cardY} stroke={GLOW} strokeWidth={4} strokeDasharray="4 10" />
</svg>
```

### Punch-ins on the creator's cuts only
```tsx
const PUNCH: [number, number, number][] = [[24.56, 33.88, 1.06], [40.4, 46.44, 1.06]];   // from cut_points.py
<ARoll16 src="aroll.mp4" punch={PUNCH} shifts={[[63.0, 76.2]]} origin="48.7% 32%" />
```
Alternate punched / unpunched takes; never punch the creator's b-roll; say in the hand-off that you
added them.

### Scene skeleton
```tsx
export const SceneB: React.FC = () => (
  <>
    <Gate r={[77.2, 82.02]}><OnceForever /></Gate>      {/* a little before the first cue … the cut */}
    <Gate r={[83.6, 90.08]}><NoStockNoDelivery /></Gate>
  </>
);
```
