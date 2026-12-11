import React from "react";
import { AbsoluteFill, Easing, OffthreadVideo, interpolate, staticFile, useCurrentFrame } from "remotion";
import { C, F } from "./style/tokens";
import { ACC, GLOW, SCREEN, PURP, GREEN, NAVY_DEEP, PAPER, FPS, fr, useT, clamp, ease, pop } from "./kit";

/* 16:9 layer of the kit (1920x1080). Assumes a centred speaker — in the footage this was built on the
   face box was x 690-1150, y 50-620 with the neck ending near y=660 — so graphics live in the two
   side zones (centres LX / RX) and on the lower third (y > 720). MEASURE your footage and adjust. */
export const LX = 350, RX = 1570;

export const Gate: React.FC<{ r: [number, number]; children: React.ReactNode }> = ({ r, children }) => {
  const t = useT();
  if (t < r[0] || t >= r[1]) return null;
  return <>{children}</>;
};

/* ---------- line icons (24 grid) ---------- */
const P: Record<string, React.ReactNode> = {
  cap: <><path d="M2 9 L12 4 L22 9 L12 14 Z" /><path d="M6 11.2 V16 C6 17.6 9 19 12 19 C15 19 18 17.6 18 16 V11.2" /><path d="M22 9 V15" /></>,
  briefcase: <><path d="M3 8 H21 V19 H3 Z" /><path d="M9 8 V5 H15 V8" /><path d="M3 13 H21" /></>,
  home: <><path d="M3 11 L12 3.5 L21 11" /><path d="M5.5 9.5 V20 H18.5 V9.5" /><path d="M10 20 V14 H14 V20" /></>,
  doc: <><path d="M6 3 H14 L19 8 V21 H6 Z" /><path d="M14 3 V8 H19" /><path d="M9 13 H16" /><path d="M9 16.5 H16" /></>,
  page: <><path d="M3 4 H21 V20 H3 Z" /><path d="M3 8 H21" /><path d="M6 11.5 H13" /><path d="M6 14.5 H11" /><path d="M15 11 H18.5 V16 H15 Z" /></>,
  cart: <><path d="M3 4 H5.5 L8 15 H18 L20 7 H6.3" /><circle cx="9.5" cy="19" r="1.3" /><circle cx="16.5" cy="19" r="1.3" /></>,
  clock: <><circle cx="12" cy="12" r="9" /><path d="M12 7 V12 L15.5 14" /></>,
  calendar: <><path d="M4 6 H20 V20 H4 Z" /><path d="M4 10 H20" /><path d="M8 3.5 V7.5" /><path d="M16 3.5 V7.5" /></>,
  play: <><rect x="3" y="5" width="18" height="14" rx="3.5" /><path d="M10 9 L15 12 L10 15 Z" /></>,
  camera: <><rect x="4" y="4" width="16" height="16" rx="4.5" /><circle cx="12" cy="12" r="3.6" /><circle cx="16.6" cy="7.4" r="0.6" /></>,
  pin: <><path d="M12 21 C12 21 5 14.2 5 9.6 A7 7 0 0 1 19 9.6 C19 14.2 12 21 12 21 Z" /><circle cx="12" cy="9.6" r="2.5" /></>,
  megaphone: <><path d="M4 10 V14 H7 L15 18 V6 L7 10 Z" /><path d="M18 9.5 C19.2 10.8 19.2 13.2 18 14.5" /><path d="M8 14 L9.5 19 H12" /></>,
  shield: <><path d="M12 3 L20 6 V12 C20 16.5 16.5 20 12 21.5 C7.5 20 4 16.5 4 12 V6 Z" /></>,
  mail: <><path d="M3 6 H21 V18 H3 Z" /><path d="M3 7 L12 13.5 L21 7" /></>,
  box: <><path d="M3 8 L12 4 L21 8 V17 L12 21 L3 17 Z" /><path d="M3 8 L12 12 L21 8" /><path d="M12 12 V21" /></>,
  truck: <><path d="M2 7 H14 V17 H2 Z" /><path d="M14 10.5 H18.5 L22 14 V17 H14" /><circle cx="6.5" cy="18.4" r="1.7" /><circle cx="17.5" cy="18.4" r="1.7" /></>,
  lock: <><path d="M6 11 H18 V20 H6 Z" /><path d="M8.5 11 V8 A3.5 3.5 0 0 1 15.5 8 V11" /></>,
  unlock: <><path d="M6 11 H18 V20 H6 Z" /><path d="M8.5 11 V8 A3.5 3.5 0 0 1 15.2 6.6" /></>,
  chat: <><path d="M4 5 H20 V16 H11 L7 19.5 V16 H4 Z" /></>,
  infinity: <><path d="M7.5 15.5 C4.5 15.5 3 13.7 3 12 C3 10.3 4.5 8.5 7.5 8.5 C11 8.5 13 15.5 16.5 15.5 C19.5 15.5 21 13.7 21 12 C21 10.3 19.5 8.5 16.5 8.5 C13 8.5 11 15.5 7.5 15.5 Z" /></>,
  search: <><circle cx="10.5" cy="10.5" r="6" /><path d="M15 15 L20.5 20.5" /></>,
  bulb: <><path d="M9.5 18.5 H14.5" /><path d="M10.5 21 H13.5" /><path d="M8.6 15.4 C6.6 13.8 6 11.6 6 9.8 A6 6 0 0 1 18 9.8 C18 11.6 17.4 13.8 15.4 15.4 Z" /></>,
  card: <><path d="M3 6 H21 V18 H3 Z" /><path d="M3 10 H21" /><path d="M6 14.5 H10" /></>,
  bank: <><path d="M3 9 L12 4 L21 9 Z" /><path d="M5.5 9 V17" /><path d="M10 9 V17" /><path d="M14 9 V17" /><path d="M18.5 9 V17" /><path d="M3 20 H21" /><path d="M3.5 17 H20.5" /></>,
  phone: <><rect x="7" y="3" width="10" height="18" rx="2.2" /><path d="M11 18 H13" /><path d="M10 11 H14" /><path d="M12.4 9 L14.4 11 L12.4 13" /></>,
  rec: <><path d="M3 7 H15 V17 H3 Z" /><path d="M15 10.5 L21 7.5 V16.5 L15 13.5" /></>,
  sheet: <><path d="M4 4 H20 V20 H4 Z" /><path d="M4 9 H20" /><path d="M10 9 V20" /><path d="M4 14.5 H20" /></>,
  users: <><circle cx="9" cy="9" r="3.2" /><path d="M3 19.5 C3.4 15.8 6 14.5 9 14.5 C12 14.5 14.6 15.8 15 19.5" /><circle cx="17" cy="9.6" r="2.4" /><path d="M16.4 14.4 C19 14.4 20.7 15.8 21 18.6" /></>,
  user: <><circle cx="12" cy="8.5" r="3.6" /><path d="M5 20 C5.5 15.8 8.5 14.3 12 14.3 C15.5 14.3 18.5 15.8 19 20" /></>,
  star: <><path d="M12 3.2 L14.7 8.9 L20.8 9.6 L16.3 13.8 L17.5 20 L12 16.9 L6.5 20 L7.7 13.8 L3.2 9.6 L9.3 8.9 Z" /></>,
  moon: <><path d="M19.5 14.2 A8 8 0 1 1 9.8 4.5 A6.4 6.4 0 0 0 19.5 14.2 Z" /></>,
  refund: <><path d="M4.5 12 A7.5 7.5 0 1 0 7 6.5" /><path d="M4.2 4 V8.4 H8.6" /></>,
  globe: <><circle cx="12" cy="12" r="9" /><path d="M3 12 H21" /><path d="M12 3 C8.5 6.5 8.5 17.5 12 21 C15.5 17.5 15.5 6.5 12 3 Z" /></>,
  check: <><path d="M4.5 12.5 L10 18 L19.5 6.5" /></>,
  arrow: <><path d="M4 12 H19" /><path d="M13.5 6.5 L19 12 L13.5 17.5" /></>,
  down: <><path d="M5.5 9 L12 15.5 L18.5 9" /></>,
  calc: <><rect x="5" y="3" width="14" height="18" rx="2.5" /><path d="M8 7 H16" /><path d="M8.3 12 H8.4" /><path d="M12 12 H12.1" /><path d="M15.7 12 H15.8" /><path d="M8.3 16 H8.4" /><path d="M12 16 H12.1" /><path d="M15.7 16 H15.8" /></>,
  list: <><path d="M4 6.5 L5.6 8 L8.2 5" /><path d="M11 6.5 H20" /><path d="M4 12.5 L5.6 14 L8.2 11" /><path d="M11 12.5 H20" /><path d="M4 18.5 L5.6 20 L8.2 17" /><path d="M11 18.5 H20" /></>,
  gift: <><path d="M4 10 H20 V20 H4 Z" /><path d="M3 7 H21 V10 H3 Z" /><path d="M12 7 V20" /><path d="M12 7 C10 3 6.5 4 7.5 6 C8 7 10 7 12 7 C14 7 16 7 16.5 6 C17.5 4 14 3 12 7 Z" /></>,
  rocket: <><path d="M12 3 C15.5 5.5 16.5 10 15.5 14.5 H8.5 C7.5 10 8.5 5.5 12 3 Z" /><circle cx="12" cy="9.2" r="1.7" /><path d="M8.6 12.5 L5.5 16 L8.8 15.6" /><path d="M15.4 12.5 L18.5 16 L15.2 15.6" /><path d="M10.5 17.5 L12 21 L13.5 17.5" /></>,
  path: <><circle cx="5.5" cy="18.5" r="2" /><circle cx="18.5" cy="5.5" r="2" /><path d="M7.5 18.5 H14 A3.2 3.2 0 0 0 14 12 H10 A3.2 3.2 0 0 1 10 5.5 H16.5" /></>,
  dumbbell: <><path d="M3 9.5 V14.5" /><path d="M6 7 V17" /><path d="M6 12 H18" /><path d="M18 7 V17" /><path d="M21 9.5 V14.5" /></>,
  question: <><path d="M9 9.2 A3 3 0 1 1 13.4 11.8 C12.4 12.5 12 13.2 12 14.4" /><path d="M12 17.8 H12.05" /></>,
  spark: <><path d="M12 3 C12.7 9 15 11.3 21 12 C15 12.7 12.7 15 12 21 C11.3 15 9 12.7 3 12 C9 11.3 11.3 9 12 3 Z" /></>,
  heart: <><path d="M12 20 C4 14.5 3 10.5 4.5 7.5 C6 4.8 10 4.8 12 8 C14 4.8 18 4.8 19.5 7.5 C21 10.5 20 14.5 12 20 Z" /></>,
  trend: <><path d="M3 17 L9 11 L13 14.5 L21 6.5" /><path d="M15.5 6.5 H21 V12" /></>,
};
export const Ico: React.FC<{ n: string; s?: number; c?: string; w?: number; fill?: string; style?: React.CSSProperties }> = ({ n, s = 48, c = "#fff", w = 1.8, fill = "none", style }) => (
  <svg width={s} height={s} viewBox="0 0 24 24" fill={fill} stroke={c} strokeWidth={w} strokeLinecap="round" strokeLinejoin="round" style={{ flex: "none", display: "block", ...style }}>{P[n]}</svg>
);

/* ---------- glass card (indigo screen with blue glow), slides in from a side ---------- */
export const Glass: React.FC<{ r: [number, number]; x: number; y: number; w: number; h: number; from?: "L" | "R" | "B" | "T"; cut?: boolean; rad?: number; children?: React.ReactNode; glow?: string }> = ({ r, x, y, w, h, from = "B", cut, rad = 30, children, glow = GLOW }) => {
  const t = useT();
  if (t < r[0] - 0.02 || t >= r[1]) return null;
  const p = ease(t, r[0], r[0] + 0.36, Easing.out(Easing.back(1.15)));
  const o = cut ? 1 : 1 - ease(t, r[1] - 0.2, r[1]);
  const d = (1 - p) * 70;
  const tr = from === "L" ? `translateX(${-d}px)` : from === "R" ? `translateX(${d}px)` : from === "T" ? `translateY(${-d}px)` : `translateY(${d}px)`;
  return (
    <div style={{ position: "absolute", left: x, top: y, width: w, height: h, borderRadius: rad, transform: `${tr} scale(${0.95 + 0.05 * p})`, opacity: Math.min(1, p * 1.5) * o, filter: `blur(${(1 - Math.min(1, p)) * 12 + (1 - o) * 10}px)` }}>
      <div style={{ position: "absolute", inset: 0, borderRadius: rad, overflow: "hidden", background: SCREEN, boxShadow: "0 40px 80px -30px rgba(0,0,0,0.75)" }}>
        <div style={{ position: "absolute", inset: 0, background: `radial-gradient(ellipse 50% 80% at 85% 108%, ${PURP}99, transparent 70%)` }} />
        <div style={{ position: "absolute", inset: 0, background: `radial-gradient(ellipse 45% 60% at 8% 0%, ${glow}30, transparent 70%)` }} />
      </div>
      <div style={{ position: "absolute", inset: 0, borderRadius: rad, border: `2.5px solid ${glow}`, boxShadow: `0 0 20px ${glow}bb, inset 0 0 14px ${glow}44` }} />
      <div style={{ position: "absolute", inset: 0 }}>{children}</div>
    </div>
  );
};

export const glass = (rad = 30, glow: string = GLOW): React.CSSProperties => ({
  borderRadius: rad, border: `2.5px solid ${glow}`, boxSizing: "border-box",
  background: `radial-gradient(ellipse 50% 80% at 85% 108%, ${PURP}99, transparent 70%), radial-gradient(ellipse 45% 60% at 8% 0%, ${glow}30, transparent 70%), ${SCREEN}`,
  boxShadow: `0 0 20px ${glow}bb, inset 0 0 14px ${glow}44, 0 34px 70px -28px rgba(0,0,0,0.75)`,
});

/** inline pop wrapper (scale spring) — for anything laid out in normal flow or absolutely via style */
export const Pop: React.FC<{ at: number; out?: number; damping?: number; rot?: number; style?: React.CSSProperties; children: React.ReactNode }> = ({ at, out, damping = 12, rot = 0, style, children }) => {
  const t = useT();
  const f = useCurrentFrame();
  const s = t < at - 0.02 ? 0 : pop(f, at, damping);
  const o = out != null ? 1 - ease(t, out - 0.18, out) : 1;
  return <div style={{ transform: `scale(${s}) rotate(${rot}deg)`, opacity: Math.min(1, s * 2) * o, ...style }}>{children}</div>;
};
/** fade + rise wrapper */
export const Rise: React.FC<{ at: number; out?: number; d?: number; dx?: number; style?: React.CSSProperties; children: React.ReactNode }> = ({ at, out, d = 26, dx = 0, style, children }) => {
  const t = useT();
  const p = ease(t, at - 0.03, at + 0.24);
  const o = out != null ? 1 - ease(t, out - 0.18, out) : 1;
  return <div style={{ transform: `translate(${(1 - p) * dx}px, ${(1 - p) * d}px)`, opacity: p * o, filter: `blur(${(1 - p) * 10 + (1 - o) * 8}px)`, ...style }}>{children}</div>;
};

/** round icon tile */
export const Tile: React.FC<{ s?: number; bg?: string; border?: string; rad?: number; children: React.ReactNode; style?: React.CSSProperties }> = ({ s = 96, bg = "rgba(255,255,255,0.08)", border = "1.5px solid rgba(255,255,255,0.16)", rad, children, style }) => (
  <div style={{ width: s, height: s, borderRadius: rad ?? s * 0.26, background: bg, border, display: "grid", placeItems: "center", flex: "none", ...style }}>{children}</div>
);
export const sans = (size: number, weight = 600, color = "#fff"): React.CSSProperties => ({ fontFamily: F.sans, fontSize: size, fontWeight: weight, color, letterSpacing: "-0.015em", lineHeight: 1.1, whiteSpace: "nowrap" });
export const serif = (size: number, color = ACC): React.CSSProperties => ({ fontFamily: F.serif, fontStyle: "italic", fontSize: size, fontWeight: 400, color, letterSpacing: "-0.01em", lineHeight: 1.02, whiteSpace: "nowrap" });
export const eyebrow = (size = 20, color = "rgba(255,255,255,0.62)"): React.CSSProperties => ({ fontFamily: F.sans, fontSize: size, fontWeight: 700, color, letterSpacing: "0.26em", textTransform: "uppercase", whiteSpace: "nowrap" });

export const inr = (n: number) => Math.round(n).toLocaleString("en-IN");
export const count = (t: number, a: number, b: number, from: number, to: number) => interpolate(t, [a, b], [from, to], { ...clamp, easing: Easing.out(Easing.cubic) });

/* ---------- white toast (payment received) ---------- */
export const Toast16: React.FC<{ at: number; out?: number; title: string; sub: string; blue?: boolean; w?: number; style?: React.CSSProperties; time?: string }> = ({ at, out, title, sub, blue, w = 440, style, time = "now" }) => (
  <Pop at={at} out={out} damping={11} style={style}>
    <div style={{ width: w, height: 96, borderRadius: 24, background: "rgba(255,255,255,0.97)", boxShadow: "0 18px 36px -14px rgba(0,0,0,0.6)", display: "flex", alignItems: "center", gap: 16, padding: "0 20px", boxSizing: "border-box" }}>
      <div style={{ width: 56, height: 56, borderRadius: "50%", background: blue ? C.accent : "#1FA866", display: "grid", placeItems: "center", flex: "none" }}>
        <Ico n="check" s={32} w={3} />
      </div>
      <div style={{ flex: 1, lineHeight: 1.15 }}>
        <div style={sans(29, 700, C.ink)}>{title}</div>
        <div style={{ ...sans(26, 700, blue ? C.accent : "#1FA866"), marginTop: 3 }}>{sub}</div>
      </div>
      <div style={{ ...sans(19, 600, "rgba(13,22,37,0.42)"), alignSelf: "flex-start", marginTop: 17 }}>{time}</div>
    </div>
  </Pop>
);

/* ---------- paper side panel (16:9 split): slides in from the right, A-roll shifts left by SPLIT_DX ---------- */
export const SPLIT_W = 880, SPLIT_DX = -420;
export const SidePaper: React.FC<{ r: [number, number]; w?: number; children: React.ReactNode }> = ({ r, w = SPLIT_W, children }) => {
  const t = useT();
  if (t < r[0] - 0.02 || t >= r[1] + 0.36) return null;
  const p = ease(t, r[0], r[0] + 0.36, Easing.inOut(Easing.cubic)) - ease(t, r[1], r[1] + 0.34, Easing.inOut(Easing.cubic));
  return (
    <div style={{ position: "absolute", left: 1920 - w * p, top: 0, width: w, height: 1080, overflow: "hidden", boxShadow: "-30px 0 60px -20px rgba(0,0,0,0.65)", borderRadius: "44px 0 0 44px", background: PAPER }}>
      <div style={{ position: "absolute", inset: 0, backgroundImage: `linear-gradient(${C.grid} 2px,transparent 2px),linear-gradient(90deg,${C.grid} 2px,transparent 2px)`, backgroundSize: "110px 108px" }} />
      <div style={{ position: "absolute", inset: 0, background: "radial-gradient(ellipse at center, transparent 55%, rgba(13,22,37,0.09) 100%)" }} />
      <div style={{ position: "absolute", inset: 0 }}>{children}</div>
    </div>
  );
};

/* ---------- A-roll: the creator's cut, grade and audio stay untouched. Punch-ins go on their own cut points; side shift for splits.
   origin = the face centre in % of the frame (measure it), so a punch-in zooms towards the face. ---------- */
export const ARoll16: React.FC<{ src: string; punch: [number, number, number][]; shifts?: [number, number][]; origin?: string }> = ({ src, punch, shifts = [], origin = "48.7% 32%" }) => {
  const t = useT();
  const pk = punch.find(([a, b]) => t >= a && t < b);
  const scale = pk ? pk[2] + (t - pk[0]) * 0.0025 : 1.0;
  let sh = 0;
  for (const s of shifts) sh += ease(t, s[0], s[0] + 0.36, Easing.inOut(Easing.cubic)) - ease(t, s[1], s[1] + 0.34, Easing.inOut(Easing.cubic));
  return (
    <AbsoluteFill style={{ background: NAVY_DEEP }}>
      <div style={{ position: "absolute", inset: 0, transform: `translateX(${sh * SPLIT_DX}px) scale(${scale})`, transformOrigin: origin }}>
        <OffthreadVideo src={staticFile(src)} style={{ width: "100%", height: "100%", objectFit: "cover" }} />
      </div>
    </AbsoluteFill>
  );
};

/* ---------- small shared pieces ---------- */
export const Dot: React.FC<{ c: string; s?: number; pulse?: boolean }> = ({ c, s = 14, pulse }) => {
  const t = useT();
  const k = pulse ? 0.55 + 0.45 * Math.abs(Math.sin(t * Math.PI * 1.6)) : 1;
  return <div style={{ width: s, height: s, borderRadius: "50%", background: c, opacity: k, boxShadow: `0 0 ${s}px ${c}`, flex: "none" }} />;
};
export const LiveBadge: React.FC<{ at: number; size?: number }> = ({ at, size = 26 }) => (
  <Pop at={at} damping={10}>
    <div style={{ display: "inline-flex", alignItems: "center", gap: size * 0.4, padding: `${size * 0.3}px ${size * 0.7}px`, borderRadius: 999, background: "#E5343D", boxShadow: "0 0 24px rgba(229,52,61,0.7)" }}>
      <Dot c="#fff" s={size * 0.48} pulse />
      <span style={{ ...sans(size, 800), letterSpacing: "0.08em" }}>LIVE</span>
    </div>
  </Pop>
);
export const Chip: React.FC<{ at: number; out?: number; text: string; bg?: string; color?: string; size?: number; rot?: number; icon?: string; border?: string; glow?: boolean; style?: React.CSSProperties }> = ({ at, out, text, bg = C.accent, color = "#fff", size = 26, rot = 0, icon, border, glow, style }) => (
  <Pop at={at} out={out} damping={11} rot={rot} style={style}>
    <div style={{ display: "inline-flex", alignItems: "center", gap: size * 0.4, padding: `${size * 0.38}px ${size * 0.8}px`, borderRadius: 999, background: bg, border, boxShadow: glow ? `0 0 24px ${bg}aa, 0 12px 26px -12px rgba(0,0,0,0.55)` : "0 12px 26px -12px rgba(0,0,0,0.5)" }}>
      {icon && <Ico n={icon} s={size * 1.05} c={color} w={2.1} />}
      <span style={sans(size, 700, color)}>{text}</span>
    </div>
  </Pop>
);
/** dotted connector that draws from left to right */
export const Dots: React.FC<{ at: number; x: number; y: number; w: number; color?: string; vertical?: boolean; out?: number }> = ({ at, x, y, w, color = "rgba(255,255,255,0.55)", vertical, out }) => {
  const t = useT();
  const p = ease(t, at, at + 0.3);
  const o = out != null ? 1 - ease(t, out - 0.18, out) : 1;
  if (p <= 0) return null;
  return vertical
    ? <div style={{ position: "absolute", left: x, top: y, height: w * p, borderLeft: `4px dotted ${color}`, opacity: o }} />
    : <div style={{ position: "absolute", left: x, top: y, width: w * p, borderTop: `4px dotted ${color}`, opacity: o }} />;
};
export { FPS, fr, GREEN };
