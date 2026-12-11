import React from "react";
import { AbsoluteFill, Easing, OffthreadVideo, interpolate, spring, staticFile, useCurrentFrame } from "remotion";
import { C, F } from "./style/tokens";

/* Core kit (designed on a 1080x1920 vertical canvas; the generic pieces are reused by kit16 for 16:9):
   glowing indigo screen cards, diamond step headers in the top band, sparkle bullets, toasts,
   split paper, comment CTA. Everything is driven by time in SECONDS (`at`, `out`, `r=[start,end]`).
   FPS must equal the footage frame rate — change it here (and in Root.tsx) for 30/24 fps footage. */
export const FPS = 25;
export const fr = (s: number) => Math.round(s * FPS);
export const useT = () => useCurrentFrame() / FPS;
export const clamp = { extrapolateLeft: "clamp", extrapolateRight: "clamp" } as const;
export const ease = (t: number, a: number, b: number, e = Easing.out(Easing.cubic)) => interpolate(t, [a, b], [0, 1], { ...clamp, easing: e });
export const inR = (t: number, r: [number, number]) => t >= r[0] && t < r[1];
export const pop = (f: number, at: number, damping = 13) => spring({ frame: f - fr(at), fps: FPS, config: { damping, stiffness: 170, mass: 0.7 } });

export const ACC = "#A9CBFF";
export const GLOW = "#5AB4FF";
export const SCREEN = "rgba(18,22,64,0.86)";
export const PURP = "#6B3CF2";
export const GREEN = "#3DD68C";
export const MONEY = "#1FA866";
export const AMBER = "#E9A23B";
export const GOLD = "#F4C77A";
export const NAVY_DEEP = "#0A1626";
export const PAPER = "#EFEDE9";
/* chest zone (vertical): everything on the chest is laid out in "design space" (cards from y=1090) and
   mapped below the neckline: top 1090 -> 1250, scaled 0.75 around the centre line.
   MEASURE the neckline on the real footage and adjust CARD_TOP / CS / BY — these values fit a
   speaker whose neck ends around y=1200 on a 1080x1920 frame. */
export const DESIGN_TOP = 1090, CARD_TOP = 1250, CS = 0.75, BY = 1482;
export const Chest: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <div style={{ position: "absolute", inset: 0, transform: `translateY(${CARD_TOP - DESIGN_TOP}px) scale(${CS})`, transformOrigin: `540px ${DESIGN_TOP}px` }}>{children}</div>
);
export const eyebrowCss: React.CSSProperties = { letterSpacing: "0.3em", textTransform: "uppercase" };

/* ---------- text ---------- */
export const Txt: React.FC<{ at: number; out?: number; text: string; serif?: boolean; size?: number; color?: string; weight?: number; extra?: React.CSSProperties }> = ({ at, out, text, serif, size, color = "#fff", weight, extra }) => {
  const t = useT();
  const p = ease(t, at - 0.04, at + 0.16);
  const o = out ? 1 - ease(t, out - 0.17, out) : 1;
  const onDark = color === "#fff" || color === ACC;
  return (
    <span style={{ display: "inline-block", opacity: p * o, filter: `blur(${(1 - p) * 14 + (1 - o) * 10}px)`, transform: `translateY(${(1 - p) * 14}px)`,
      fontFamily: serif ? F.serif : F.sans, fontStyle: serif ? "italic" : "normal", fontWeight: serif ? 400 : weight ?? 600, fontSize: size ?? (serif ? 84 : 48), color,
      letterSpacing: serif ? "-0.01em" : "-0.015em", lineHeight: 1.04, whiteSpace: "pre",
      textShadow: color === ACC ? "0 0 28px rgba(31,109,217,0.55), 0 4px 18px rgba(0,0,0,0.35)" : onDark ? "0 4px 24px rgba(0,0,0,0.45)" : "none", ...extra }}>{text}</span>
  );
};
export const Eyebrow: React.FC<{ at: number; out?: number; text: string; color?: string; size?: number }> = ({ at, out, text, color = "rgba(255,255,255,0.6)", size = 24 }) => (
  <Txt at={at} out={out} text={text} size={size} color={color} weight={600} extra={eyebrowCss} />
);
export const Row: React.FC<{ y: number; r: [number, number]; gap?: number; children: React.ReactNode; left?: number }> = ({ y, r, gap = 14, children, left }) => {
  const t = useT();
  if (t < r[0] - 0.1 || t > r[1] + 0.05) return null;
  return <div style={{ position: "absolute", left: left ?? 60, right: left != null ? undefined : 60, top: y, display: "flex", justifyContent: left != null ? "flex-start" : "center", alignItems: "baseline", columnGap: gap }}>{children}</div>;
};

/* ---------- little graphics ---------- */
export const Sparkle: React.FC<{ x: number; y: number; s: number; at: number; until?: number; color?: string }> = ({ x, y, s, at, until, color = C.sparkle }) => {
  const t = useT();
  if (t < at || (until && t > until)) return null;
  const p = ease(t, at, at + 0.35, Easing.out(Easing.back(2)));
  const o = until ? 1 - ease(t, until - 0.2, until) : 1;
  return (
    <svg style={{ position: "absolute", left: x - s / 2, top: y - s / 2, opacity: Math.min(1, p * 1.5) * o, transform: `scale(${p}) rotate(${(t - at) * 40}deg)`, filter: `drop-shadow(0 0 ${s / 5}px ${color})` }} width={s} height={s} viewBox="-50 -50 100 100">
      <path d="M0,-50 C6,-10 10,-6 50,0 C10,6 6,10 0,50 C-6,10 -10,6 -50,0 C-10,-6 -6,-10 0,-50Z" fill={color} />
    </svg>
  );
};
export const Diamond: React.FC<{ at: number; size?: number; children?: React.ReactNode; ring?: string }> = ({ at, size = 64, children, ring = "#0E1428" }) => {
  const f = useCurrentFrame();
  const s = spring({ frame: f - fr(at), fps: FPS, config: { damping: 14, stiffness: 170, mass: 0.7 }, durationInFrames: 9 });
  return (
    <div style={{ width: size, height: size, flex: "none", transform: `scale(${s}) rotate(45deg)`, opacity: Math.min(1, s * 2), borderRadius: size * 0.22,
      background: `linear-gradient(135deg, ${C.badgeLight}, ${C.badge})`, boxShadow: `0 0 0 ${size * 0.08}px ${ring}, 0 0 0 ${size * 0.1}px ${C.badge}, 0 0 30px rgba(91,192,235,0.55)`, display: "grid", placeItems: "center" }}>
      <div style={{ transform: "rotate(-45deg)", color: "#fff", fontFamily: F.sans, fontWeight: 800, fontSize: size * 0.42, lineHeight: 1 }}>{children}</div>
    </div>
  );
};
export const PersonIcon: React.FC<{ size: number; ring?: string }> = ({ size, ring = C.accent }) => (
  <div style={{ width: size, height: size, borderRadius: "50%", overflow: "hidden", flex: "none",
    background: `radial-gradient(circle at 35% 28%, #DCEBFF, ${C.soft} 60%, #7FA9D6)`, boxShadow: `0 0 0 ${Math.max(3, size * 0.035)}px #fff, 0 0 0 ${Math.max(5, size * 0.05)}px ${ring}` }}>
    <svg viewBox="0 0 100 100" width={size} height={size}><circle cx="50" cy="40" r="17" fill="#fff" /><path d="M18 92 C20 68 34 60 50 60 C66 60 80 68 82 92 Z" fill="#fff" /></svg>
  </div>
);
export const Cursor: React.FC<{ x: number; y: number; o: number; press?: boolean }> = ({ x, y, o, press }) => (
  <svg style={{ position: "absolute", left: x, top: y, opacity: o, transform: `scale(${press ? 0.86 : 1})`, filter: "drop-shadow(0 4px 8px rgba(0,0,0,0.35))", zIndex: 5 }} width="54" height="64" viewBox="0 0 18 22">
    <path d="M1 1 L1 17 L5.2 13.2 L8 20 L10.6 19 L7.9 12.4 L13.6 12.4 Z" fill="#fff" stroke="#000" strokeWidth="1.2" strokeLinejoin="round" />
  </svg>
);
export const Check: React.FC<{ at: number; size?: number; bg?: string }> = ({ at, size = 70, bg = GREEN }) => {
  const f = useCurrentFrame();
  const s = pop(f, at, 10);
  return (
    <div style={{ width: size, height: size, borderRadius: "50%", background: bg, display: "grid", placeItems: "center", transform: `scale(${s})`, opacity: Math.min(1, s * 2), boxShadow: `0 0 18px ${bg}88`, flex: "none" }}>
      <svg width={size * 0.5} height={size * 0.5} viewBox="0 0 20 20"><path d="M3.5 10.5 L8 15 L16.5 5.5" stroke="#fff" strokeWidth="3.2" fill="none" strokeLinecap="round" strokeLinejoin="round" /></svg>
    </div>
  );
};
export const XStamp: React.FC<{ at: number; size?: number }> = ({ at, size = 74 }) => {
  const f = useCurrentFrame();
  const s = pop(f, at, 10);
  return (
    <div style={{ width: size, height: size, borderRadius: "50%", background: C.red, display: "grid", placeItems: "center", transform: `scale(${s}) rotate(${(1 - s) * -30}deg)`, opacity: Math.min(1, s * 2), boxShadow: "0 0 18px rgba(221,74,82,0.6)", flex: "none" }}>
      <svg width={size * 0.45} height={size * 0.45} viewBox="0 0 20 20"><path d="M3 3 L17 17 M17 3 L3 17" stroke="#fff" strokeWidth="3.4" strokeLinecap="round" /></svg>
    </div>
  );
};
export const Pill: React.FC<{ at: number; text: string; bg?: string; color?: string; size?: number; rot?: number; glow?: boolean }> = ({ at, text, bg = C.accent, color = "#fff", size = 30, rot = 0, glow }) => {
  const f = useCurrentFrame();
  const s = pop(f, at, 11);
  return (
    <div style={{ display: "inline-block", padding: `${size * 0.42}px ${size * 0.9}px`, borderRadius: 999, background: bg, color, fontFamily: F.sans, fontWeight: 700, fontSize: size,
      transform: `scale(${s}) rotate(${rot}deg)`, opacity: Math.min(1, s * 2), boxShadow: glow ? `0 0 26px ${bg}aa, 0 14px 30px -12px rgba(0,0,0,0.5)` : "0 14px 30px -12px rgba(13,22,37,0.5)", whiteSpace: "nowrap" }}>{text}</div>
  );
};
/** pops in at `at` (scale spring) — wraps any element, absolutely positioned at center x,y */
export const PopAt: React.FC<{ at: number; x: number; y: number; rot?: number; until?: number; children: React.ReactNode; damping?: number }> = ({ at, x, y, rot = 0, until, children, damping = 12 }) => {
  const t = useT();
  const f = useCurrentFrame();
  if (t < at - 0.02 || (until != null && t > until)) return null;
  const s = pop(f, at, damping);
  const o = until != null ? 1 - ease(t, until - 0.18, until) : 1;
  return <div style={{ position: "absolute", left: x, top: y, transform: `translate(-50%,-50%) scale(${s}) rotate(${rot}deg)`, opacity: Math.min(1, s * 2) * o }}>{children}</div>;
};

/* ---------- screen card (glowing indigo glass screen) ---------- */
export const ScreenCard: React.FC<{ r: [number, number]; x?: number; y: number; w?: number; h: number; children?: React.ReactNode; noOut?: boolean }> = ({ r, x = 120, y, w = 840, h, children, noOut }) => {
  const t = useT();
  if (t < r[0] - 0.02 || t >= r[1]) return null;
  const p = ease(t, r[0], r[0] + 0.38, Easing.out(Easing.back(1.15)));
  const o = noOut ? 1 : 1 - ease(t, r[1] - 0.22, r[1]);
  return (
    <div style={{ position: "absolute", left: x, top: y, width: w, height: h, borderRadius: 30,
      transform: `translateY(${(1 - p) * 70}px) scale(${0.94 + 0.06 * p})`, opacity: Math.min(1, p * 1.4) * o, filter: `blur(${(1 - Math.min(1, p)) * 12 + (1 - o) * 10}px)` }}>
      <div style={{ position: "absolute", inset: 0, borderRadius: 30, overflow: "hidden", background: SCREEN, boxShadow: "0 40px 80px -30px rgba(0,0,0,0.7)" }}>
        <div style={{ position: "absolute", inset: 0, background: `radial-gradient(ellipse 45% 80% at 82% 105%, ${PURP}aa, transparent 70%)` }} />
        <div style={{ position: "absolute", inset: 0, background: `radial-gradient(ellipse 40% 60% at 10% 0%, ${GLOW}33, transparent 70%)` }} />
      </div>
      <div style={{ position: "absolute", inset: 0, borderRadius: 30, border: `3px solid ${GLOW}`, boxShadow: `0 0 22px ${GLOW}cc, inset 0 0 16px ${GLOW}55` }} />
      <div style={{ position: "absolute", inset: 0 }}>{children}</div>
    </div>
  );
};

/* ---------- step header (top band, above the head) ---------- */
export const Header: React.FC<{ r: [number, number]; n: number | string; eyebrow: string; y?: number; children: React.ReactNode }> = ({ r, n, eyebrow, y = 210, children }) => {
  const t = useT();
  if (!inR(t, r)) return null;
  const o = 1 - ease(t, r[1] - 0.2, r[1]);
  return (
    <div style={{ position: "absolute", left: 0, right: 0, top: y, display: "flex", justifyContent: "center", alignItems: "center", gap: 30, opacity: o }}>
      <Diamond at={r[0]} size={76}>{n}</Diamond>
      <div style={{ display: "flex", flexDirection: "column", gap: 4 }}>
        <Eyebrow at={r[0] + 0.08} text={eyebrow} size={22} />
        <div style={{ display: "flex", alignItems: "baseline", columnGap: 14 }}>{children}</div>
      </div>
    </div>
  );
};
export const Stepper: React.FC<{ r: [number, number]; steps: number[]; y?: number }> = ({ r, steps, y = 92 }) => {
  const t = useT();
  const f = useCurrentFrame();
  if (!inR(t, r)) return null;
  const p = ease(t, r[0], r[0] + 0.35, Easing.out(Easing.back(1.2)));
  const o = 1 - ease(t, r[1] - 0.2, r[1]);
  const n = steps.length, dx = 80, w = (n - 1) * dx + 110;
  return (
    <div style={{ position: "absolute", left: 540 - w / 2, top: y, width: w, height: 72, borderRadius: 36, background: "rgba(22,26,34,0.75)", border: "2px solid rgba(255,255,255,0.10)",
      backdropFilter: "blur(14px)", opacity: Math.min(1, p * 1.4) * o, transform: `translateY(${(1 - p) * -30}px)`, boxShadow: "0 20px 40px -20px rgba(0,0,0,0.6)" }}>
      <div style={{ position: "absolute", left: 55, right: 55, top: 35, borderTop: "3px dotted rgba(255,255,255,0.3)" }} />
      {steps.map((at, k) => {
        const on = t >= at, done = k < n - 1 && t >= steps[k + 1];
        const s = on ? pop(f, at, 10) : 0;
        return (
          <div key={k} style={{ position: "absolute", left: 55 + k * dx - 16, top: 20, width: 32, height: 32, borderRadius: "50%", border: "3px solid rgba(255,255,255,0.45)" }}>
            <div style={{ position: "absolute", inset: -3, borderRadius: "50%", background: done ? C.badgeLight : "#fff", transform: `scale(${s})`, display: "grid", placeItems: "center",
              fontFamily: F.sans, fontWeight: 800, fontSize: 17, color: "#0E1428", boxShadow: on && !done ? "0 0 14px rgba(255,255,255,0.7)" : "none" }}>{k + 1}</div>
          </div>
        );
      })}
    </div>
  );
};

/* ---------- sparkle bullet ("✦ short line with one serif word") ---------- */
export const Bullet: React.FC<{ at: number; out: number; y: number; x?: number; children: React.ReactNode }> = ({ at, out, y, x = 236, children }) => {
  const t = useT();
  if (t < at - 0.05 || t > out) return null;
  return (
    <>
      <Sparkle x={x} y={y + 22} s={32} at={at} until={out} color={GLOW} />
      <div style={{ position: "absolute", left: x + 30, top: y, display: "flex", alignItems: "baseline", columnGap: 11 }}>{children}</div>
    </>
  );
};
export const B: React.FC<{ at: number; out: number; text: string; serif?: boolean; color?: string; weight?: number }> = ({ at, out, text, serif, color, weight }) => (
  <Txt at={at} out={out} text={text} serif={serif} size={serif ? 44 : 35} color={color ?? (serif ? ACC : "#fff")} weight={weight ?? 600} />
);

/* ---------- toast ---------- */
export const Toast: React.FC<{ at: number; x: number; y: number; title: string; sub: string; blue?: boolean; until?: number; w?: number }> = ({ at, x, y, title, sub, blue, until, w = 340 }) => (
  <PopAt at={at} x={x} y={y} until={until} damping={11}>
    <div style={{ width: w, height: 66, borderRadius: 18, background: "rgba(255,255,255,0.97)", boxShadow: "0 14px 30px -12px rgba(0,0,0,0.55)", display: "flex", alignItems: "center", gap: 14, padding: "0 16px", boxSizing: "border-box" }}>
      <div style={{ width: 40, height: 40, borderRadius: "50%", background: blue ? C.accent : MONEY, display: "grid", placeItems: "center", flex: "none" }}>
        <svg width="20" height="20" viewBox="0 0 20 20"><path d="M4 10.5 L8.2 14.5 L16 6" stroke="#fff" strokeWidth="3" fill="none" strokeLinecap="round" strokeLinejoin="round" /></svg>
      </div>
      <div style={{ flex: 1, fontFamily: F.sans, lineHeight: 1.15 }}>
        <div style={{ fontWeight: 700, fontSize: 22, color: C.ink }}>{title}</div>
        <div style={{ fontWeight: 600, fontSize: 19, color: blue ? C.accent : MONEY }}>{sub}</div>
      </div>
      <div style={{ fontFamily: F.sans, fontWeight: 500, fontSize: 16, color: "rgba(13,22,37,0.4)", alignSelf: "flex-start", marginTop: 12 }}>now</div>
    </div>
  </PopAt>
);

/* ---------- bars / meters ---------- */
export const GrowBar: React.FC<{ at: number; w: number; h?: number; color: string; dur?: number; track?: boolean }> = ({ at, w, h = 16, color, dur = 0.45, track = true }) => {
  const t = useT();
  const p = ease(t, at, at + dur, Easing.out(Easing.cubic));
  return (
    <div style={{ position: "relative", width: w, height: h, borderRadius: h / 2, background: track ? "rgba(255,255,255,0.08)" : "transparent" }}>
      <div style={{ position: "absolute", left: 0, top: 0, bottom: 0, width: `${p * 100}%`, borderRadius: h / 2, background: color, boxShadow: `0 0 12px ${color}88` }} />
    </div>
  );
};

/* ---------- paper split ---------- */
export const PaperBG: React.FC<{ range: [number, number]; children: React.ReactNode }> = ({ range, children }) => {
  const t = useT();
  const s = interpolate(t, range, [1, 1.05], clamp);
  return (
    <AbsoluteFill style={{ background: PAPER }}>
      <AbsoluteFill style={{ backgroundImage: `linear-gradient(${C.grid} 2px,transparent 2px),linear-gradient(90deg,${C.grid} 2px,transparent 2px)`, backgroundSize: "108px 108px" }} />
      <AbsoluteFill style={{ background: "radial-gradient(ellipse at center, transparent 55%, rgba(13,22,37,0.10) 100%)" }} />
      <AbsoluteFill style={{ transform: `scale(${s})` }}>{children}</AbsoluteFill>
    </AbsoluteFill>
  );
};
export const Split: React.FC<{ r: [number, number]; children: React.ReactNode }> = ({ r, children }) => {
  const t = useT();
  if (!inR(t, r)) return null;
  const drop = ease(t, r[0], r[0] + 0.24, Easing.inOut(Easing.cubic));
  return (
    <div style={{ position: "absolute", left: 0, right: 0, top: 0, height: 900, transform: `translateY(${(drop - 1) * 900}px)`, overflow: "hidden", boxShadow: "0 30px 60px -20px rgba(0,0,0,0.6)", borderRadius: "0 0 44px 44px" }}>
      <PaperBG range={r}>{children}</PaperBG>
    </div>
  );
};
export const FullPaper: React.FC<{ r: [number, number]; children: React.ReactNode }> = ({ r, children }) => {
  const t = useT();
  if (!inR(t, r)) return null;
  return <PaperBG range={r}>{children}</PaperBG>;
};

/* ---------- A-roll: user's cut + grade untouched (no shade), punch-ins, split drop, blur reveals ---------- */
export const ARoll: React.FC<{ src: string; punch: [number, number, number][]; splits?: [number, number][]; reveals?: number[]; origin?: string }> = ({ src, punch, splits = [], reveals = [], origin = "50% 64.5%" }) => {
  const t = useT();
  const pk = punch.find(([a, b]) => t >= a && t < b);
  let scale = pk ? pk[2] + (t - pk[0]) * 0.005 : 1.0;
  let split = 0;
  for (const sp of splits) if (inR(t, sp)) split = ease(t, sp[0], sp[0] + 0.24, Easing.inOut(Easing.cubic));
  if (split > 0) scale = 1.0;
  let blur = 0;
  for (const r0 of [...reveals, ...splits.map((s) => s[0]), ...splits.map((s) => s[1])]) if (t >= r0 && t < r0 + 0.24) blur = Math.max(blur, 22 * (1 - ease(t, r0, r0 + 0.22, Easing.out(Easing.quad))));
  return (
    <AbsoluteFill style={{ background: NAVY_DEEP }}>
      <div style={{ position: "absolute", inset: 0, transform: `translateY(${split * 420}px) scale(${scale})`, transformOrigin: origin, filter: blur > 0.3 ? `blur(${blur}px)` : undefined }}>
        <OffthreadVideo src={staticFile(src)} style={{ width: "100%", height: "100%", objectFit: "cover" }} />
      </div>
    </AbsoluteFill>
  );
};
/** Bottom gradient — bottom only (face + grade above stay untouched); hidden during splits / full paper */
export const BottomGradient: React.FC<{ hide?: [number, number][] }> = ({ hide = [] }) => {
  const t = useT();
  let o = 1;
  for (const h of hide) if (t >= h[0] - 0.01 && t < h[1]) o = 1 - ease(t, h[0], h[0] + 0.24);
  if (o <= 0) return null;
  return <AbsoluteFill style={{ opacity: o, background: "linear-gradient(180deg, rgba(6,10,20,0) 52%, rgba(6,10,20,0.55) 70%, rgba(10,22,38,0.92) 100%)" }} />;
};

/* ---------- CTA: comment keyword + follow ---------- */
export const CommentCTA: React.FC<{ r: [number, number]; keyword: string; typeAt: number; typeDur?: number; y?: number; followAt?: number }> = ({ r, keyword, typeAt, typeDur = 0.45, y = 1150, followAt }) => {
  const t = useT();
  const f = useCurrentFrame();
  if (!inR(t, r)) return null;
  const p = ease(t, r[0], r[0] + 0.36, Easing.out(Easing.back(1.2)));
  const n = Math.floor(interpolate(t, [typeAt, typeAt + typeDur], [0, keyword.length], clamp));
  const send = typeAt + typeDur + 0.12;
  const caret = t < send && Math.floor(t * 4) % 2 === 0;
  const sp = t >= send && t < send + 0.12 ? 0.88 : 1;
  const followed = followAt != null && t >= followAt + 0.25;
  return (
    <>
      <div style={{ position: "absolute", left: 110, right: 110, top: y, height: 150, borderRadius: 34, background: "rgba(255,255,255,0.97)", boxShadow: "0 30px 60px -24px rgba(0,0,0,0.6)",
        display: "flex", alignItems: "center", gap: 22, padding: "0 30px", opacity: Math.min(1, p * 1.4), transform: `translateY(${(1 - p) * 60}px)`, filter: `blur(${(1 - Math.min(1, p)) * 10}px)` }}>
        <PersonIcon size={80} />
        <div style={{ flex: 1, height: 80, borderRadius: 40, background: "#EEF1F5", display: "flex", alignItems: "center", padding: "0 32px", fontFamily: F.sans, fontSize: 34,
          fontWeight: n > 0 ? 800 : 500, color: n > 0 ? C.ink : "rgba(13,22,37,0.4)" }}>
          {n > 0 ? keyword.slice(0, n) : "Add a comment…"}{caret && n > 0 ? "|" : ""}
        </div>
        <div style={{ width: 72, height: 72, borderRadius: "50%", background: C.accent, display: "grid", placeItems: "center", transform: `scale(${sp})`, boxShadow: `0 0 20px ${C.accent}88` }}>
          <svg width="30" height="30" viewBox="0 0 24 24"><path d="M3 11.5 L21 3 L13.5 21 L11 13 Z" fill="#fff" /></svg>
        </div>
      </div>
      {t >= send && <Sparkle x={930} y={y + 4} s={56} at={send + 0.03} />}
      {followAt != null && t >= followAt - 0.05 && (
        <div style={{ position: "absolute", left: 0, right: 0, top: y + 200, display: "flex", justifyContent: "center", transform: `scale(${pop(f, followAt - 0.05, 11) * (t >= followAt + 0.2 && t < followAt + 0.32 ? 0.92 : 1)})` }}>
          <div style={{ padding: "16px 44px", borderRadius: 999, background: followed ? "#2A3550" : C.accent, color: "#fff", fontFamily: F.sans, fontWeight: 700, fontSize: 32, boxShadow: followed ? "none" : `0 0 24px ${C.accent}99` }}>
            {followed ? "✓  Following" : "+  Follow"}
          </div>
        </div>
      )}
    </>
  );
};

/* ---------- generic app tiles ---------- */
export const AppTile: React.FC<{ size?: number; bg: string; children: React.ReactNode; border?: string }> = ({ size = 64, bg, children, border }) => (
  <div style={{ width: size, height: size, borderRadius: size * 0.24, background: bg, display: "grid", placeItems: "center", border, boxShadow: "0 10px 22px -10px rgba(0,0,0,0.6)", fontFamily: F.sans, fontWeight: 800, flex: "none" }}>{children}</div>
);
