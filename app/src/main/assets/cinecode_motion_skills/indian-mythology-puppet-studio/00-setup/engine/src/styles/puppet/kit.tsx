// Indian Mythology Puppet Studio - style kit. Only useCurrentFrame / interpolate / spring (no CSS animation, no timers).
// Look: backlit cloth screen, translucent perforated leather puppets (Tholu Bommalata), parallax layers, English subtitles.
// Everything is drawn in code (SVG): no photos, no downloads.
import React, { createContext, useContext } from "react";
import { AbsoluteFill, Img, interpolate, random, spring, staticFile, useCurrentFrame, useVideoConfig, Easing } from "remotion";
import { T } from "./tokens";

export const clamp = { extrapolateLeft: "clamp", extrapolateRight: "clamp" } as const;
export const useSec = () => { const f = useCurrentFrame(); const { fps } = useVideoConfig(); return { f, fps, s: f / fps, fr: (t: number) => Math.round(t * fps) }; };
export const ease = Easing.bezier(0.22, 1, 0.36, 1);
export const easeInOut = Easing.bezier(0.65, 0, 0.35, 1);
export const useProg = (t: number, dur: number, e = ease) => { const { s } = useSec(); return interpolate(s, [t, t + dur], [0, 1], { ...clamp, easing: e }); };
/** puppeteer time: seconds quantised to 15 fps so limbs move "on twos" */
export const usePs = () => { const { f, fps } = useSec(); return (Math.floor(f / 2) * 2) / fps; };

// ================= keyframes + camera (world px; z = screen px per world px) =================
export type K = { t: number; x: number; y: number; s?: number; r?: number; z?: number };
export const kf = (keys: K[], s: number, p: "x" | "y" | "s" | "r" | "z", def = 0) => {
  if (keys.length === 1) return keys[0][p] ?? def;
  return interpolate(s, keys.map((k) => k.t), keys.map((k) => k[p] ?? def), { ...clamp, easing: easeInOut });
};
const CamCtx = createContext({ x: 960, y: 540, z: 1 });
/** multiplane camera: glides over the world; layers wrapped in <Par d> move at d x camera speed (d=1 same as world, 0.3 = far away).
 *  Author every layer in world coordinates as if the camera rests at (960,540); depth only changes how fast it slides. */
export const WorldCam: React.FC<{ keys: K[]; children: React.ReactNode; maxBlur?: number }> = ({ keys, children, maxBlur = 2.5 }) => {
  const { s, fps } = useSec(); const dt = 1 / fps;
  const x = kf(keys, s, "x"), y = kf(keys, s, "y"), z = kf(keys, s, "z", 1), r = kf(keys, s, "r");
  const vx = (x - kf(keys, s - dt, "x")) * z, vy = (y - kf(keys, s - dt, "y")) * z, vz = Math.abs(z - kf(keys, s - dt, "z", 1)) * 1200;
  const blur = Math.min(maxBlur, Math.hypot(vx, vy, vz) / 40);
  return <CamCtx.Provider value={{ x, y, z }}><AbsoluteFill style={{ overflow: "hidden" }}>
    <div style={{ position: "absolute", left: 0, top: 0, transformOrigin: "0 0", transform: `translate(960px,540px) rotate(${r}deg) scale(${z}) translate(${-x}px, ${-y}px)`, filter: blur > 0.4 ? `blur(${blur.toFixed(2)}px)` : undefined }}>{children}</div>
  </AbsoluteFill></CamCtx.Provider>;
};
export const Par: React.FC<{ d: number; children: React.ReactNode }> = ({ d, children }) => {
  const c = useContext(CamCtx);
  return <div style={{ position: "absolute", left: 0, top: 0, transform: `translate(${(c.x - 960) * (1 - d)}px, ${(c.y - 540) * (1 - d)}px)` }}>{children}</div>;
};

// ================= screen, frame, light =================
/** the backlit cloth screen (screen space, under everything). lamp flickers like a real oil lamp */
export const Screen: React.FC<{ cx?: number; cy?: number; tint?: string }> = ({ cx = 50, cy = 46, tint }) => {
  const { f } = useSec();
  const fl = 1 + (random(`lamp${Math.floor(f / 3)}`) - 0.5) * 0.07 + Math.sin(f / 23) * 0.015;
  return <AbsoluteFill style={{ background: `radial-gradient(ellipse 78% 82% at ${cx}% ${cy}%, ${T.color.screenHi} 0%, ${T.color.screenMid} 48%, ${T.color.screenLo} 100%)`, filter: `brightness(${fl.toFixed(3)})` }}>
    <Img src={staticFile("cloth.jpg")} style={{ position: "absolute", inset: 0, width: "100%", height: "100%", mixBlendMode: "multiply", opacity: 0.55 }} />
    {tint ? <AbsoluteFill style={{ background: tint, mixBlendMode: "multiply" }} /> : null}
  </AbsoluteFill>;
};
/** proscenium: scalloped curtain valance top and bottom + soft vignette + cloth grain. Put after the world, before subtitles. */
export const Frame: React.FC<{ vignette?: number }> = ({ vignette = 0.6 }) => {
  const { f } = useSec();
  const scallop = (flip: boolean) => <svg width={1920} height={76} style={{ position: "absolute", left: 0, [flip ? "bottom" : "top"]: 0, transform: flip ? "scaleY(-1)" : undefined }}>
    <rect width={1920} height={38} fill={T.color.curtain} />
    {Array.from({ length: 24 }, (_, i) => <path key={i} d={`M${i * 80},38 Q${i * 80 + 40},96 ${i * 80 + 80},38 Z`} fill={T.color.curtain} />)}
    {Array.from({ length: 24 }, (_, i) => <path key={`g${i}`} d={`M${i * 80 + 6},38 Q${i * 80 + 40},88 ${i * 80 + 74},38`} fill="none" stroke={T.color.gold} strokeWidth={2.5} strokeDasharray="2 7" strokeLinecap="round" />)}
    <rect y={30} width={1920} height={5} fill={T.color.gold} opacity={0.8} />
  </svg>;
  return <AbsoluteFill style={{ pointerEvents: "none" }}>
    <AbsoluteFill style={{ background: `radial-gradient(ellipse 75% 70% at 50% 48%, rgba(0,0,0,0) 40%, rgba(24,8,4,${vignette}) 100%)` }} />
    <Img src={staticFile(`grain${f % 4}.png`)} style={{ position: "absolute", inset: 0, width: "100%", height: "100%", mixBlendMode: "overlay", opacity: 0.14 }} />
    {scallop(false)}{scallop(true)}
  </AbsoluteFill>;
};
/** golden light bloom (chapter change, divine moments, weapon strikes) */
export const GlowFlash: React.FC<{ t: number; dur?: number; color?: string }> = ({ t, dur = 0.6, color = "255,214,130" }) => {
  const { s } = useSec(); const o = interpolate(s, [t - dur * 0.35, t, t + dur], [0, 0.95, 0], clamp);
  return o > 0 ? <AbsoluteFill style={{ background: `radial-gradient(ellipse at 50% 50%, rgba(${color},${o}) 0%, rgba(${color},${o * 0.55}) 55%, rgba(${color},0) 100%)`, mixBlendMode: "screen" }} /> : null;
};
/** curtain close/open between chapters: closes by t, opens again by t+dur */
export const CurtainWipe: React.FC<{ t: number; dur?: number }> = ({ t, dur = 1.0 }) => {
  const { s } = useSec(); const c = interpolate(s, [t - dur / 2, t, t + dur / 2], [0, 1, 0], { ...clamp, easing: easeInOut });
  if (c <= 0) return null;
  const panel = (left: boolean) => <div style={{ position: "absolute", top: 0, bottom: 0, [left ? "left" : "right"]: 0, width: 960 * c + 2, background: `linear-gradient(${left ? 90 : 270}deg, #2c0709, ${T.color.curtain} 70%, #6d1a1c)`, boxShadow: "0 0 40px rgba(0,0,0,0.6)", borderRight: left ? `4px solid ${T.color.gold}` : undefined, borderLeft: left ? undefined : `4px solid ${T.color.gold}` }} />;
  return <AbsoluteFill>{panel(true)}{panel(false)}</AbsoluteFill>;
};
export const Shutter: React.FC<{ t: number }> = ({ t }) => { const { s } = useSec(); return s >= t - 0.07 && s < t + 0.03 ? <AbsoluteFill style={{ background: T.color.ink }} /> : null; };
/** impact shake for the whole frame (gada strike, thunder, earthquake) */
export const Shake: React.FC<{ at?: number[]; children: React.ReactNode }> = ({ at = [], children }) => {
  const { f, s } = useSec(); let dx = 0, dy = 0;
  for (const t of at) { const k = interpolate(s, [t, t + 0.5], [1, 0], clamp); if (s >= t && k > 0) { dx += Math.sin(f * 2.1) * 14 * k * k; dy += Math.cos(f * 2.7) * 10 * k * k; } }
  return <AbsoluteFill style={{ transform: `translate(${dx}px, ${dy}px)` }}>{children}</AbsoluteFill>;
};

// ================= text: titles, chapter cards, source tags, English subtitles =================
export type Sentence = { start: number; end: number; hi?: string; en: string };
/** English subtitles from sentences.json (Hindi shown only if showHi). Fades 0.12 s in/out. Place last. */
export const Subs: React.FC<{ sentences: Sentence[]; showHi?: boolean; bottom?: number }> = ({ sentences, showHi = false, bottom = 112 }) => {
  const { s } = useSec(); const cur = sentences.find((q) => s >= q.start && s < q.end + 0.05); if (!cur) return null;
  const o = Math.min(interpolate(s, [cur.start, cur.start + 0.12], [0, 1], clamp), interpolate(s, [cur.end - 0.08, cur.end + 0.05], [1, 0], clamp));
  return <div style={{ position: "absolute", left: 160, right: 160, bottom, textAlign: "center", opacity: o }}>
    {showHi && cur.hi ? <div style={{ fontFamily: T.font.hindi, fontWeight: 600, fontSize: 40, color: T.color.title, textShadow: "0 2px 6px #000, 0 0 3px #000", marginBottom: 6 }}>{cur.hi}</div> : null}
    <span style={{ fontFamily: T.font.sub, fontWeight: 600, fontSize: 44, lineHeight: 1.25, color: T.color.title, background: "rgba(24,8,4,0.72)", padding: "6px 22px", borderRadius: 6, boxDecorationBreak: "clone", WebkitBoxDecorationBreak: "clone", textShadow: "0 2px 4px #000" }}>{cur.en}</span>
  </div>;
};
/** ornate title: Hindi line (big) + English line; letters rise in with a soft glow. Position = centre in the CURRENT space. */
export const TitleCard: React.FC<{ hi: string; en?: string; t: number; x?: number; y?: number; size?: number; hold?: number }> = ({ hi, en, t, x = 960, y = 470, size = 150, hold = 3 }) => {
  const { s } = useSec(); const p = useProg(t, 0.9); const out = interpolate(s, [t + hold, t + hold + 0.6], [1, 0], clamp); if (p <= 0 || out <= 0) return null;
  return <div style={{ position: "absolute", left: x - 900, width: 1800, top: y - size, textAlign: "center", opacity: p * out, transform: `translateY(${(1 - p) * 40}px) scale(${0.94 + 0.06 * p})` }}>
    <div style={{ fontFamily: T.font.display, fontSize: size, color: T.color.ink, textShadow: `0 0 28px rgba(${T.color.glow},0.9), 0 2px 0 rgba(255,220,150,0.5)`, letterSpacing: "0.02em" }}>{hi}</div>
    {en ? <div style={{ fontFamily: T.font.caps, fontWeight: 700, fontSize: size * 0.27, letterSpacing: "0.28em", color: T.color.curtain, marginTop: 8 }}>{en.toUpperCase()}</div> : null}
    <svg width={520} height={30} style={{ marginTop: 14 }}><path d="M10,15 L230,15 M290,15 L510,15" stroke={T.color.curtain} strokeWidth={3} /><path d="M260,2 L274,15 L260,28 L246,15 Z" fill={T.color.curtain} /></svg>
  </div>;
};
/** small citation tag: "Valmiki Ramayana · Aranya Kanda 44" (research honesty, shown when the story leans on a text) */
export const SourceTag: React.FC<{ text: string; t: number; dur?: number; left?: number; top?: number }> = ({ text, t, dur = 3.5, left = 90, top = 104 }) => {
  const { s } = useSec(); const o = Math.min(interpolate(s, [t, t + 0.4], [0, 1], clamp), interpolate(s, [t + dur - 0.4, t + dur], [1, 0], clamp)); if (o <= 0) return null;
  return <div style={{ position: "absolute", left, top, opacity: o, fontFamily: T.font.caps, fontWeight: 700, fontSize: 24, letterSpacing: "0.14em", color: T.color.title, background: "rgba(24,8,4,0.8)", padding: "8px 18px", border: `2px solid ${T.color.gold}`, borderRadius: 4 }}>{text.toUpperCase()}</div>;
};

// ================= leather primitives =================
/** perforation pattern + glow filter; include once inside every <svg> that draws leather */
export const PerfDefs: React.FC = () => <defs>
  <pattern id="perf" width={12} height={12} patternUnits="userSpaceOnUse"><circle cx={6} cy={6} r={2.3} fill={`rgb(${T.color.glow})`} /></pattern>
  <pattern id="perfS" width={9} height={9} patternUnits="userSpaceOnUse" patternTransform="rotate(45)"><rect x={3} y={3} width={3} height={3} fill={`rgb(${T.color.glow})`} /></pattern>
  <pattern id="stripe" width={14} height={14} patternUnits="userSpaceOnUse" patternTransform="rotate(30)"><rect width={14} height={4} fill="rgba(20,6,2,0.38)" /></pattern>
</defs>;
/** one leather piece: translucent colour, dark outline, optional perforation (holes show the lamp) and woven stripe */
export const Leather: React.FC<{ d: string; fill: string; perf?: "dots" | "diamonds" | "none"; stripe?: boolean; op?: number; sw?: number; transform?: string }> = ({ d, fill, perf = "dots", stripe = false, op = 0.9, sw = T.shape.outline, transform }) =>
  <g transform={transform}>
    <path d={d} fill={fill} fillOpacity={op} stroke={T.color.ink} strokeWidth={sw} strokeLinejoin="round" />
    {stripe ? <path d={d} fill="url(#stripe)" /> : null}
    {perf !== "none" ? <path d={d} fill={perf === "dots" ? "url(#perf)" : "url(#perfS)"} opacity={0.6} /> : null}
    <path d={d} fill="none" stroke="rgba(255,225,160,0.35)" strokeWidth={1.5} transform="translate(1.5,1.5)" />
  </g>;
const usePop = (t: number) => { const { f, fr, fps } = useSec(); return f < fr(t) ? 0 : spring({ frame: f - fr(t), fps, config: T.motion.pop }); };

// ================= the puppet (jointed, profile view, facing right; face=-1 mirrors) =================
type V = [number, number, number, number, number, number, number, number]; // lean, armF1, armF2, armB1, armB2, legF, legB, head  (degrees, forward = +)
export const POSES = {
  idle: [0, 6, 16, -8, 12, 3, -3, 0], raise: [-4, 150, 18, 10, 16, 3, -3, -8], point: [2, 84, 4, 8, 16, 4, -4, 0], pray: [0, 38, 104, 34, 108, 2, -2, 0],
  draw: [-5, 86, -4, 28, 118, 8, -8, 0], leap: [-16, 150, 8, 128, 10, 52, -34, -6], fight: [8, 104, 36, 44, 78, 24, -14, 0], bow: [26, 40, 100, 36, 104, 4, -4, 22],
  fall: [-34, 120, 30, 100, 30, 30, -10, -22], walk: [2, 10, 14, -10, 14, 0, 0, 0], sit: [0, 20, 80, 10, 70, 88, 70, 0],
} as const satisfies Record<string, V>;
export type PoseName = keyof typeof POSES;
export type Head = "human" | "vanara" | "rakshasa" | "ravana";
export type Gear = "mukut" | "jata" | "feather" | "helmet" | "none";
export type Prop = "bow" | "mace" | "trishul" | "flute" | "chakra" | "sword" | "lotus" | "none";
const L = T.color.leather;
const FACE = "M-24,-40 C-24,-62 12,-66 26,-50 C30,-44 30,-38 29,-32 L40,-18 L30,-12 L32,-6 L29,0 L32,6 C30,16 22,22 12,24 L6,40 L-18,40 C-22,20 -26,-10 -24,-40 Z";
const FACE_V = "M-24,-40 C-24,-62 12,-66 24,-50 C30,-44 32,-36 36,-28 C48,-24 52,-12 46,-2 L40,4 C34,16 22,22 12,24 L6,40 L-18,40 C-22,20 -26,-10 -24,-40 Z";
const lerp = (a: number, b: number, p: number) => a + (b - a) * p;

const HeadShape: React.FC<{ head: Head; skin: string; gear: Gear; small?: boolean }> = ({ head, skin, gear, small }) => {
  const face = head === "vanara" ? FACE_V : FACE; const eye = head === "vanara" ? "M6,-30 Q16,-40 28,-31 Q16,-25 6,-30 Z" : "M2,-32 Q12,-42 24,-33 Q12,-27 2,-32 Z";
  return <g>
    {gear === "jata" ? <g><Leather d="M-24,-40 C-40,-20 -46,10 -40,60 L-30,60 C-30,20 -26,0 -20,-20 Z" fill={L.maroon} perf="none" stripe /><Leather d="M-26,-58 C-32,-92 8,-96 12,-62 C0,-54 -14,-52 -26,-58 Z" fill={L.maroon} perf="none" stripe />
      <path d="M2,-84 A16,16 0 1 1 -10,-72 A12,12 0 1 0 2,-84 Z" fill={L.cream} stroke={T.color.ink} strokeWidth={3} /></g> : null}
    {head === "rakshasa" || head === "ravana" ? <g><path d="M-8,-60 L-14,-96 L4,-64 Z M14,-56 L26,-88 L26,-52 Z" fill={L.cream} stroke={T.color.ink} strokeWidth={3} /></g> : null}
    <Leather d={face} fill={skin} perf="none" op={0.92} />
    {head === "vanara" ? <Leather d="M-14,-24 C-30,-30 -34,-8 -18,-4 Z" fill={L.cream} perf="none" sw={3} /> : null}
    <path d={eye} fill="#fff1c9" stroke={T.color.ink} strokeWidth={3} /><circle cx={16} cy={-32} r={4.4} fill={T.color.ink} />
    <path d="M0,-44 Q16,-54 30,-42" fill="none" stroke={T.color.ink} strokeWidth={4.5} strokeLinecap="round" />
    <path d={head === "vanara" ? "M32,2 Q40,8 44,2" : "M20,0 Q27,4 31,0"} fill="none" stroke={T.color.ink} strokeWidth={3} strokeLinecap="round" />
    {head === "rakshasa" || head === "ravana" ? <path d="M22,2 L25,12 L29,2 Z" fill="#fff1c9" stroke={T.color.ink} strokeWidth={2} /> : null}
    {!small && gear === "mukut" ? <g><Leather d="M-22,-56 L-17,-96 L-8,-74 L2,-110 L12,-74 L22,-96 L26,-56 Z" fill={L.ochre} stripe /><path d="M2,-110 L2,-124 M-4,-124 L8,-124" stroke={T.color.ink} strokeWidth={4} /><circle cx={2} cy={-72} r={6} fill={L.crimson} stroke={T.color.ink} strokeWidth={2.5} /></g> : null}
    {!small && gear === "helmet" ? <Leather d="M-26,-48 C-26,-92 22,-98 30,-56 L10,-52 Z" fill={L.ochre} stripe /> : null}
    {!small && gear === "feather" ? <g><Leather d="M-24,-52 L-20,-70 L22,-66 L26,-52 Z" fill={L.ochre} perf="none" /><path d="M-8,-68 C-30,-90 -20,-110 -26,-130" fill="none" stroke={T.color.ink} strokeWidth={4} /><Leather d="M-26,-124 C-44,-134 -44,-166 -26,-176 C-8,-166 -8,-134 -26,-124 Z" fill={L.teal} /><ellipse cx={-26} cy={-152} rx={7} ry={11} fill={L.indigo} stroke={T.color.ink} strokeWidth={2.5} /></g> : null}
    {!small && gear === "none" ? <Leather d="M-24,-44 C-26,-70 4,-76 22,-58 C10,-62 -6,-60 -24,-44 Z" fill={T.color.ink} perf="none" op={1} /> : null}
  </g>;
};
const PropShape: React.FC<{ prop: Prop }> = ({ prop }) => {
  if (prop === "bow") return <g transform="rotate(-8)"><path d="M0,-100 C60,-50 60,50 0,100" fill="none" stroke={T.color.ink} strokeWidth={9} strokeLinecap="round" /><path d="M0,-100 C60,-50 60,50 0,100" fill="none" stroke={L.ochre} strokeWidth={4} strokeLinecap="round" /><path d="M0,-100 L0,100" stroke={T.color.ink} strokeWidth={2} /></g>;
  if (prop === "mace") return <g><rect x={-5} y={-28} width={10} height={130} rx={4} fill={L.ochre} stroke={T.color.ink} strokeWidth={3} /><Leather d="M0,-92 C-34,-92 -38,-46 0,-34 C38,-46 34,-92 0,-92 Z" fill={L.crimson} /></g>;
  if (prop === "trishul") return <g><rect x={-3.5} y={-70} width={7} height={170} fill={L.ochre} stroke={T.color.ink} strokeWidth={3} /><Leather d="M-26,-96 L-26,-118 M0,-110 L0,-136 M26,-96 L26,-118 M-26,-70 C-26,-100 26,-100 26,-70" fill="none" perf="none" op={0} sw={7} /><path d="M-26,-70 C-26,-100 26,-100 26,-70 M-26,-96 L-26,-122 M0,-92 L0,-140 M26,-96 L26,-122" fill="none" stroke={L.cream} strokeWidth={4} /></g>;
  if (prop === "flute") return <g transform="rotate(-70)"><rect x={-4} y={-6} width={8} height={120} rx={4} fill={L.ochre} stroke={T.color.ink} strokeWidth={3} />{[20, 40, 60, 80].map((y) => <circle key={y} cx={0} cy={y} r={2.4} fill={T.color.ink} />)}</g>;
  if (prop === "chakra") return <g transform="translate(0,-20)"><Leather d="M0,-44 L10,-30 L28,-34 L28,-16 L44,-6 L32,8 L40,24 L22,26 L14,42 L0,32 L-14,42 L-22,26 L-40,24 L-32,8 L-44,-6 L-28,-16 L-28,-34 L-10,-30 Z" fill={L.ochre} stripe /><circle r={14} fill={L.crimson} stroke={T.color.ink} strokeWidth={3} /></g>;
  if (prop === "sword") return <g><rect x={-4} y={-6} width={8} height={26} fill={L.maroon} stroke={T.color.ink} strokeWidth={3} /><rect x={-16} y={-10} width={32} height={8} rx={3} fill={L.ochre} stroke={T.color.ink} strokeWidth={3} /><path d="M-6,-10 L0,-140 L6,-10 Z" fill={L.cream} stroke={T.color.ink} strokeWidth={3} /></g>;
  if (prop === "lotus") return <g transform="translate(0,-14)">{[-50, -25, 0, 25, 50].map((a) => <Leather key={a} d="M0,0 C-14,-18 -10,-42 0,-54 C10,-42 14,-18 0,0 Z" fill={L.crimson} perf="none" transform={`rotate(${a})`} sw={3} />)}</g>;
  return null;
};
/** Puppet: keys place the FEET (x,y) in world px, s = scale (1 = 420 px tall), r = lean/rotation of the whole puppet.
 *  pose / poseKeys: named poses blended over `blend` s; "walk" animates legs & arms. Extra arms: arms=4 (devi, vishnu). */
export const Puppet: React.FC<{
  keys: K[]; t0: number; face?: 1 | -1; head?: Head; gear?: Gear; prop?: Prop; skin?: string; cloth?: string; cloth2?: string;
  pose?: PoseName; poseKeys?: { t: number; pose: PoseName }[]; blend?: number; arms?: 2 | 4; rod?: boolean; from?: [number, number]; heads?: number; hop?: boolean; children?: React.ReactNode;
}> = ({ keys, t0, face = 1, head = "human", gear = "mukut", prop = "none", skin = L.skinSaffron, cloth = L.crimson, cloth2 = L.indigo, pose = "idle", poseKeys, blend = 0.4, arms = 2, rod = true, from = [0, 520], heads = 1, hop = false, children }) => {
  const { f, fr, fps } = useSec(); const ps = usePs(); if (f < fr(t0)) return null;
  const p = spring({ frame: f - fr(t0), fps, config: T.motion.puppetIn });
  const pk = poseKeys && poseKeys.length ? poseKeys : [{ t: 0, pose }];
  let ci = 0; pk.forEach((k, i) => { if (ps >= k.t) ci = i; });
  const cur = pk[ci], prev = pk[Math.max(0, ci - 1)]; const q = ci === 0 ? 1 : easeInOut(Math.min(1, Math.max(0, (ps - cur.t) / blend)));
  const a = POSES[prev.pose], b = POSES[cur.pose]; const v = a.map((x, i) => lerp(x, b[i], q)) as V;
  const walkW = (cur.pose === "walk" ? q : 0) + (prev.pose === "walk" && ci > 0 ? 1 - q : 0); const wph = ps * 7;
  const idle = Math.sin(ps * 2.2) * 1.4, breathe = Math.sin(ps * 2.6) * 2;
  const lean = v[0] + idle + (hop ? Math.sin(wph) * 3 : 0), aF1 = v[1] + walkW * Math.sin(wph) * 26, aF2 = v[2], aB1 = v[3] - walkW * Math.sin(wph) * 26, aB2 = v[4];
  const lF = v[5] + walkW * Math.sin(wph) * 30, lB = v[6] - walkW * Math.sin(wph) * 30, hd = v[7] + Math.sin(ps * 1.7) * 1.5;
  const bob = walkW * Math.abs(Math.sin(wph)) * -9 + breathe * 0.4;
  const s0 = kf(keys, ps, "s", 1) * (0.6 + 0.4 * Math.min(1, p) + (p > 1 ? (p - 1) * 0.4 : 0));
  const x = kf(keys, ps, "x") + (1 - p) * from[0], y = kf(keys, ps, "y") + (1 - p) * from[1] + bob, r = kf(keys, ps, "r");
  const skinC = skin;
  const Arm: React.FC<{ a1: number; a2: number; back?: boolean; pr?: Prop; sh?: number }> = ({ a1, a2, back, pr = "none", sh = 0 }) =>
    <g transform={`translate(${back ? -4 : 4},${-278 + sh}) rotate(${-a1})`}>
      <Leather d="M-12,-4 L12,-4 L9,74 L-9,74 Z" fill={back ? L.skinBlue === skinC ? "#2c4f94" : skinC : skinC} perf="none" op={back ? 0.82 : 0.92} />
      <rect x={-10} y={50} width={20} height={9} fill={L.ochre} stroke={T.color.ink} strokeWidth={2.5} />
      <g transform={`translate(0,72) rotate(${-a2})`}><Leather d="M-10,-3 L10,-3 L7,66 L-7,66 Z" fill={skinC} perf="none" op={0.92} /><circle cy={72} r={10} fill={skinC} stroke={T.color.ink} strokeWidth={3} /><g transform="translate(0,72)"><PropShape prop={pr} /></g></g>
    </g>;
  const faces = heads > 1 ? [-1, 1, -2, 2, -3, 3, -4, 4, 0].slice(0, Math.min(9, heads - 1)) : [];
  return <div style={{ position: "absolute", left: x, top: y, width: 0, height: 0, transform: `rotate(${r}deg) scale(${s0 * face}, ${s0})`, transformOrigin: "0 0" }}>
    <svg width={520} height={760} viewBox="-260 -540 520 760" style={{ position: "absolute", left: -260, top: -540, overflow: "visible", filter: `drop-shadow(0 0 14px rgba(${T.color.glow},0.35))` }}>
      <PerfDefs />
      {rod ? <path d={`M-10,-170 L-10,${380 + 0}`} stroke={T.color.ink} strokeWidth={6} opacity={0.75} /> : null}
      <ellipse cx={0} cy={4} rx={60} ry={8} fill="rgba(24,8,4,0.28)" />
      <g transform={`rotate(${-lF}, 0, -170)`}><Leather d="M-20,-176 L20,-176 L15,-8 L30,-2 L30,8 L-12,8 Z" fill={cloth2} perf="none" stripe op={0.9} /></g>
      <g transform={`rotate(${-lB}, 0, -170)`}><Leather d="M-20,-176 L20,-176 L15,-8 L30,-2 L30,8 L-12,8 Z" fill={cloth2} perf="none" op={0.78} /></g>
      <g transform={`rotate(${-lean}, 0, -170)`}>
        {arms === 4 ? <Arm a1={aB1 + 40} a2={aB2} back sh={-8} /> : null}
        <Arm a1={aB1} a2={aB2} back />
        <Leather d="M-32,-166 L32,-166 L36,-286 L-36,-286 Z" fill={cloth} perf="dots" op={0.9} />
        <path d="M-24,-282 Q0,-230 26,-282" fill="none" stroke={L.ochre} strokeWidth={6} strokeDasharray="3 9" strokeLinecap="round" />
        <Leather d="M-34,-176 L34,-176 L44,-110 L-8,-92 L-40,-110 Z" fill={cloth2} stripe />
        <rect x={-30} y={-182} width={60} height={10} fill={L.ochre} stroke={T.color.ink} strokeWidth={3} />
        <g transform={`translate(2,-286) rotate(${-hd})`}>
          {faces.map((fx, i) => <g key={i} transform={`translate(${fx * 18},${-36 - Math.abs(fx) * 6}) rotate(${fx * 7}) scale(0.62)`}><HeadShape head={head} skin={skinC} gear="none" small /></g>)}
          <HeadShape head={head} skin={skinC} gear={gear} />
        </g>
        <Arm a1={aF1} a2={aF2} pr={prop} />
        {arms === 4 ? <Arm a1={aF1 + 60} a2={aF2 - 20} sh={-6} pr="chakra" /> : null}
      </g>
    </svg>
    {children}
  </div>;
};

// ================= scenery (world px, leather style) =================
const Sv: React.FC<{ x: number; y: number; w: number; h: number; vb: string; children: React.ReactNode; s?: number; op?: number }> = ({ x, y, w, h, vb, children, s = 1, op = 1 }) =>
  <svg width={w} height={h} viewBox={vb} style={{ position: "absolute", left: x, top: y, overflow: "visible", transform: `scale(${s})`, transformOrigin: "0 0", opacity: op }}><PerfDefs />{children}</svg>;
/** sun disc with rotating rays (centre x,y) */
export const Sun: React.FC<{ x: number; y: number; r?: number; color?: string }> = ({ x, y, r = 160, color = L.saffron }) => {
  const { f } = useSec(); const rays = Array.from({ length: 24 }, (_, i) => i * 15);
  return <Sv x={x - r * 1.6} y={y - r * 1.6} w={r * 3.2} h={r * 3.2} vb="-160 -160 320 320">
    <g transform={`rotate(${f * 0.12})`}>{rays.map((a) => <Leather key={a} d="M-9,-100 L0,-150 L9,-100 Z" fill={a % 30 ? L.ochre : color} perf="none" sw={3} transform={`rotate(${a})`} />)}</g>
    <Leather d="M0,-96 A96,96 0 1 1 -0.1,-96 Z" fill={color} />
    <circle r={58} fill="none" stroke={T.color.ink} strokeWidth={3} strokeDasharray="4 8" /><circle r={30} fill={L.crimson} fillOpacity={0.85} stroke={T.color.ink} strokeWidth={3} />
  </Sv>;
};
export const Moon: React.FC<{ x: number; y: number; r?: number }> = ({ x, y, r = 110 }) =>
  <Sv x={x - r} y={y - r} w={r * 2} h={r * 2} vb="-110 -110 220 220"><Leather d="M30,-96 A96,96 0 1 0 30,96 A74,74 0 1 1 30,-96 Z" fill={L.cream} /></Sv>;
/** layered ridge band: far mountains (low contrast) to near hills */
export const Mountains: React.FC<{ x: number; y: number; w: number; h?: number; color?: string; seed?: number; op?: number }> = ({ x, y, w, h = 320, color = L.violet, seed = 1, op = 0.75 }) => {
  const pts: string[] = []; const n = Math.ceil(w / 120);
  for (let i = 0; i <= n; i++) pts.push(`L${i * 120},${(-h * (0.45 + 0.55 * random(`m${seed}${i}`))).toFixed(0)}`);
  return <Sv x={x} y={y - h} w={w} h={h} vb={`0 ${-h} ${w} ${h}`} op={op}><Leather d={`M0,0 ${pts.join(" ")} L${w},0 Z`} fill={color} perf="diamonds" op={0.85} /></Sv>;
};
/** gopuram / temple tower silhouette with glowing windows */
export const Temple: React.FC<{ x: number; y: number; s?: number; color?: string }> = ({ x, y, s = 1, color = L.maroon }) =>
  <Sv x={x - 200 * s} y={y - 520 * s} w={400} h={520} vb="-200 -520 400 520" s={s}>
    {[0, 1, 2, 3, 4].map((i) => <Leather key={i} d={`M${-170 + i * 26},${-i * 70} L${170 - i * 26},${-i * 70} L${170 - i * 26 - 10},${-i * 70 - 70} L${-170 + i * 26 + 10},${-i * 70 - 70} Z`} fill={i % 2 ? color : L.crimson} perf="diamonds" stripe />)}
    {[0, 1, 2, 3, 4].map((i) => [-60, 0, 60].map((dx) => i < 4 ? <path key={`${i}${dx}`} d={`M${dx - 14},${-i * 70 - 12} L${dx - 14},${-i * 70 - 46} Q${dx},${-i * 70 - 60} ${dx + 14},${-i * 70 - 46} L${dx + 14},${-i * 70 - 12} Z`} fill={`rgb(${T.color.glow})`} stroke={T.color.ink} strokeWidth={3} /> : null))}
    <Leather d="M-34,-350 L34,-350 L20,-400 L-20,-400 Z" fill={L.ochre} perf="none" /><path d="M0,-400 L0,-470 M-12,-470 L12,-470" stroke={T.color.ink} strokeWidth={6} /><Leather d="M0,-520 L14,-470 L-14,-470 Z" fill={L.crimson} perf="none" sw={3} />
  </Sv>;
/** stylised tree (ashoka / banyan): trunk + leaf clusters, sways */
export const Tree: React.FC<{ x: number; y: number; s?: number; color?: string; sway?: number }> = ({ x, y, s = 1, color = L.green, sway = 1 }) => {
  const ps = usePs(); const sw = Math.sin(ps * 1.2 + x) * 1.6 * sway;
  return <Sv x={x - 200 * s} y={y - 420 * s} w={400} h={420} vb="-200 -420 400 420" s={s}>
    <Leather d="M-18,0 C-14,-110 -26,-170 -8,-250 L10,-250 C26,-170 14,-110 20,0 Z" fill={L.maroon} perf="none" stripe />
    <g transform={`rotate(${sw}, 0, -240)`}>{[[-90, -300, 90], [80, -320, 95], [0, -380, 100], [-30, -290, 80], [110, -250, 60], [-120, -240, 58]].map(([cx, cy, r], i) => <Leather key={i} d={`M${cx - r},${cy} C${cx - r},${cy - r} ${cx + r},${cy - r} ${cx + r},${cy} C${cx + r},${cy + r * 0.7} ${cx - r},${cy + r * 0.7} ${cx - r},${cy} Z`} fill={i % 2 ? color : L.teal} op={0.85} />)}</g>
  </Sv>;
};
/** river: layered sine waves that drift */
export const River: React.FC<{ x: number; y: number; w: number; h?: number; color?: string }> = ({ x, y, w, h = 200, color = L.indigo }) => {
  const ps = usePs();
  return <Sv x={x} y={y} w={w} h={h} vb={`0 0 ${w} ${h}`}>{[0, 1, 2, 3].map((i) => { let d = `M0,${h}`; for (let px = 0; px <= w; px += 40) d += ` L${px},${(i * 38 + 10 + Math.sin(px / 70 + ps * (1.2 + i * 0.3) + i) * 12).toFixed(1)}`; return <Leather key={i} d={d + ` L${w},${h} Z`} fill={i % 2 ? color : L.teal} perf="dots" op={0.7 + i * 0.07} sw={3} />; })}</Sv>;
};
export const Cloud: React.FC<{ x: number; y: number; s?: number; color?: string }> = ({ x, y, s = 1, color = L.cream }) => {
  const ps = usePs();
  return <Sv x={x + Math.sin(ps * 0.3 + x) * 14} y={y} w={300} h={110} vb="-150 -80 300 110" s={s}><Leather d="M-130,0 C-150,-30 -110,-50 -85,-34 C-80,-76 -20,-80 -5,-44 C14,-70 70,-62 70,-30 C110,-44 150,-14 124,0 Z" fill={color} op={0.82} /></Sv>;
};
export const Lotus: React.FC<{ x: number; y: number; s?: number }> = ({ x, y, s = 1 }) =>
  <Sv x={x - 120 * s} y={y - 120 * s} w={240} h={140} vb="-120 -120 240 140" s={s}>{[-70, -40, 0, 40, 70].map((a) => <Leather key={a} d="M0,0 C-26,-30 -20,-80 0,-110 C20,-80 26,-30 0,0 Z" fill={Math.abs(a) > 50 ? L.crimson : "#e0568a"} perf="dots" transform={`rotate(${a})`} />)}</Sv>;
/** diya / yagna flame: flickering leaf shape with glow */
export const Flame: React.FC<{ x: number; y: number; s?: number; t?: number }> = ({ x, y, s = 1, t = 0 }) => {
  const { f, s: sec } = useSec(); if (sec < t) return null; const fl = 1 + Math.sin(f * 1.7) * 0.09 + Math.sin(f * 2.9) * 0.06; const pop = Math.min(1, (sec - t) * 4);
  return <Sv x={x - 90 * s} y={y - 200 * s} w={180} h={210} vb="-90 -200 180 210" s={s}>
    <ellipse cy={-90} rx={80} ry={110} fill={`rgba(${T.color.glow},0.35)`} style={{ filter: "blur(18px)" }} />
    <g transform={`scale(${pop},${pop * fl})`}><Leather d="M0,0 C-44,0 -48,-70 -12,-120 C-14,-80 4,-70 10,-100 C40,-70 46,0 0,0 Z" fill={L.crimson} perf="none" /><path d="M0,-4 C-20,-4 -20,-40 -4,-62 C4,-44 20,-30 0,-4 Z" fill={L.ochre} stroke={T.color.ink} strokeWidth={3} /></g>
    <Leather d="M-50,0 C-50,22 50,22 50,0 Z" fill={L.ochre} perf="none" />
  </Sv>;
};
/** the golden deer (maya mriga) - spotted, perforated, legs trot */
export const Deer: React.FC<{ x: number; y: number; s?: number; face?: 1 | -1; run?: boolean }> = ({ x, y, s = 1, face = 1, run = false }) => {
  const ps = usePs(); const ph = run ? ps * 9 : ps * 1.5; const leg = (o: number, k: number) => Math.sin(ph + o) * (run ? 26 : 5) * k;
  return <Sv x={x - 160 * s} y={y - 250 * s} w={320} h={260} vb="-160 -250 320 260" s={s}><g transform={`scale(${face},1)`}>
    {[[-60, 0], [-40, 2.2], [50, 3.1], [66, 1]].map(([lx, o], i) => <Leather key={i} d="M-9,-80 L9,-80 L5,-6 L12,0 L-6,0 Z" fill={L.ochre} perf="none" transform={`translate(${lx},0) rotate(${-leg(o, 1)}, 0, -80)`} sw={3} />)}
    <Leather d="M-84,-100 C-70,-130 60,-134 84,-104 C90,-84 70,-72 40,-74 C0,-70 -60,-70 -84,-100 Z" fill={L.saffron} perf="dots" stripe />
    <Leather d="M60,-112 C80,-150 86,-190 96,-206 L112,-198 C108,-176 104,-150 100,-100 Z" fill={L.saffron} perf="none" />
    <Leather d="M92,-206 C100,-224 132,-220 142,-204 L150,-198 L136,-190 C124,-184 108,-186 96,-190 Z" fill={L.ochre} perf="none" />
    <path d="M104,-214 L96,-248 L110,-232 L122,-256 L124,-222" fill="none" stroke={L.cream} strokeWidth={5} strokeLinecap="round" /><circle cx={118} cy={-204} r={4} fill={T.color.ink} />
  </g></Sv>;
};
/** chariot with spinning spoked wheel (Kurukshetra, Surya, Ravana's Pushpak): pass flag colour */
export const Chariot: React.FC<{ x: number; y: number; s?: number; spin?: number; color?: string }> = ({ x, y, s = 1, spin = 0, color = L.crimson }) => {
  const { f } = useSec(); const rot = f * spin;
  return <Sv x={x - 200 * s} y={y - 300 * s} w={400} h={320} vb="-200 -300 400 320" s={s}>
    <Leather d="M-150,-90 L150,-90 L130,-170 C100,-210 -100,-210 -130,-170 Z" fill={color} stripe /><path d="M-130,-170 C-100,-210 100,-210 130,-170" fill="none" stroke={L.ochre} strokeWidth={8} strokeDasharray="4 10" strokeLinecap="round" />
    <path d="M110,-170 L110,-290" stroke={T.color.ink} strokeWidth={6} /><Leather d="M110,-290 L170,-266 L110,-242 Z" fill={L.saffron} perf="none" sw={3} />
    <g transform={`translate(0,-46) rotate(${rot})`}><circle r={78} fill={L.ochre} fillOpacity={0.85} stroke={T.color.ink} strokeWidth={5} /><circle r={62} fill="none" stroke={T.color.ink} strokeWidth={3} strokeDasharray="3 9" />{Array.from({ length: 12 }, (_, i) => <path key={i} d="M0,0 L0,-74" stroke={T.color.ink} strokeWidth={5} transform={`rotate(${i * 30})`} />)}<circle r={14} fill={L.crimson} stroke={T.color.ink} strokeWidth={4} /></g>
  </Sv>;
};
/** foreground stage floor (put AFTER puppets): dark leather band with scalloped top, hides rods */
export const Ground: React.FC<{ x: number; y: number; w: number; h?: number }> = ({ x, y, w, h = 400 }) => {
  const n = Math.ceil(w / 70);
  return <Sv x={x} y={y} w={w} h={h} vb={`0 0 ${w} ${h}`}><path d={`M0,24 ${Array.from({ length: n }, (_, i) => `Q${i * 70 + 35},-12 ${i * 70 + 70},24`).join(" ")} L${w},${h} L0,${h} Z`} fill={T.color.ink} /><path d={`M0,34 L${w},34`} stroke={L.ochre} strokeWidth={4} strokeDasharray="3 12" strokeLinecap="round" /></Sv>;
};
/** speech-less emphasis: divine halo behind a puppet (prabhavali) */
export const Halo: React.FC<{ x: number; y: number; r?: number; t: number; color?: string }> = ({ x, y, r = 150, t, color = L.ochre }) => {
  const pop = usePop(t); const { f } = useSec(); if (pop <= 0) return null;
  return <Sv x={x - r - 40} y={y - r - 40} w={r * 2 + 80} h={r * 2 + 80} vb={`${-r - 40} ${-r - 40} ${r * 2 + 80} ${r * 2 + 80}`} s={pop}>
    <circle r={r + 20} fill={`rgba(${T.color.glow},0.35)`} style={{ filter: "blur(16px)" }} />
    <g transform={`rotate(${f * 0.2})`}>{Array.from({ length: 28 }, (_, i) => <path key={i} d={`M-6,${-r} L0,${-r - 30} L6,${-r} Z`} fill={color} stroke={T.color.ink} strokeWidth={2.5} transform={`rotate(${i * (360 / 28)})`} />)}</g>
    <circle r={r} fill="none" stroke={T.color.ink} strokeWidth={5} /><circle r={r - 14} fill="none" stroke={color} strokeWidth={6} strokeDasharray="2 12" strokeLinecap="round" />
  </Sv>;
};
/** rising sparks / petals (divine moments, battle): n particles around x,y from time t */
export const Sparks: React.FC<{ x: number; y: number; t: number; n?: number; spread?: number; color?: string }> = ({ x, y, t, n = 22, spread = 260, color = "255,210,120" }) => {
  const { s } = useSec(); const u = s - t; if (u < 0 || u > 2.2) return null;
  return <svg width={1} height={1} style={{ position: "absolute", left: x, top: y, overflow: "visible" }}>{Array.from({ length: n }, (_, i) => { const a = random(`sa${i}`) * Math.PI * 2, v = 0.4 + random(`sv${i}`); const px = Math.cos(a) * spread * v * Math.min(1, u * 1.6), py = Math.sin(a) * spread * v * Math.min(1, u * 1.6) - u * 60; return <circle key={i} cx={px} cy={py} r={3 + random(`sr${i}`) * 5} fill={`rgba(${color},${Math.max(0, 1 - u / 2.2)})`} />; })}</svg>;
};
