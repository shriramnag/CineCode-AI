import React from "react";
import { AbsoluteFill, Easing, interpolate } from "remotion";
import { C, F } from "./style/tokens";
import { ACC, B, BottomGradient, Bullet, BY, Chest, CommentCTA, Eyebrow, GLOW, GREEN, Header, MONEY, NAVY_DEEP, PersonIcon, Pill, PopAt, PURP, ScreenCard, Sparkle, Split, Stepper, Toast, Txt, clamp, ease, inR, useT } from "./kit";
import { cue } from "./words";
import WORDS from "./words_example_vertical.json";

/* 9:16 example (12 s). Vertical grammar:
   top band (above the head) = stepper + diamond header · chest zone (below the neckline) = one screen card
   + one sparkle-bullet line · bottom 20 % stays EMPTY (platform UI) · a paper split drops from the top
   for the one idea that needs a real diagram · comment CTA at the end. */
export const VERT_F = 300;
const w = cue(WORDS);
const E1 = 4.0, SPLIT: [number, number] = [4.0, 7.8];
const CY = 1090; // card top in chest "design space" (Chest maps it below the neckline)

/** Stand-in for the footage. Real edit:
 *  <ARoll src="aroll.mp4" punch={[[cutA, cutB, 1.04]]} splits={[SPLIT]} origin="50% 64.5%" /> */
const PlaceholderV: React.FC = () => {
  const t = useT();
  const sp = inR(t, SPLIT) ? ease(t, SPLIT[0], SPLIT[0] + 0.24, Easing.inOut(Easing.cubic)) : 0;
  return (
    <AbsoluteFill style={{ background: NAVY_DEEP }}>
      <div style={{ position: "absolute", inset: 0, transform: `translateY(${sp * 420}px)`, background: "radial-gradient(ellipse 80% 55% at 50% 40%, #1c2738, #0a0f18 80%)" }}>
        <div style={{ position: "absolute", left: 330, top: 420, width: 420, height: 560, borderRadius: "46% 46% 44% 44%", background: "#39465a" }} />
        <div style={{ position: "absolute", left: 470, top: 960, width: 140, height: 250, background: "#333f52" }} />
        <div style={{ position: "absolute", left: 60, top: 1180, width: 960, height: 800, borderRadius: "260px 260px 0 0", background: "#2b3a52" }} />
      </div>
    </AbsoluteFill>
  );
};

const FindProblem: React.FC = () => {
  const t = useT();
  if (t >= E1) return null;
  const q = "problem jiske liye log pay karein";
  const n = Math.floor(interpolate(t, [w(3, "problem"), w(9, "karein")], [0, q.length], clamp));
  return (
    <>
      <Header r={[0.2, E1]} n={1} eyebrow="Step 1">
        <Txt at={w(3, "problem")} text="Problem" serif size={84} color={ACC} />
        <Txt at={w(4, "dhoondo")} text="dhoondo" size={52} weight={800} />
      </Header>
      <Chest>
        <ScreenCard r={[0.15, E1]} y={CY} h={290}>
          <div style={{ position: "absolute", left: 40, right: 40, top: 34, height: 74, borderRadius: 37, background: "rgba(255,255,255,0.95)", display: "flex", alignItems: "center", gap: 16, padding: "0 26px" }}>
            <svg width="34" height="34" viewBox="0 0 24 24"><circle cx="10.5" cy="10.5" r="6.5" fill="none" stroke={C.accent} strokeWidth="2.6" /><path d="M15.5 15.5 L21 21" stroke={C.accent} strokeWidth="2.6" strokeLinecap="round" /></svg>
            <div style={{ fontFamily: F.sans, fontWeight: 600, fontSize: 30, color: C.ink }}>{q.slice(0, n)}{Math.floor(t * 5) % 2 ? "|" : ""}</div>
          </div>
          {[0, 1, 2].map((k) => <PopAt key={k} at={w(7, "log") + k * 0.12} x={100 + k * 120} y={200}><PersonIcon size={96} ring={GLOW} /></PopAt>)}
          <PopAt at={w(8, "pay")} x={470} y={200}>
            <div style={{ width: 110, height: 110, borderRadius: "50%", background: MONEY, display: "grid", placeItems: "center", fontFamily: F.sans, fontWeight: 800, fontSize: 60, color: "#fff", boxShadow: `0 0 30px ${MONEY}aa` }}>₹</div>
          </PopAt>
          <PopAt at={w(9, "karein")} x={710} y={200} rot={-5}><Pill at={w(9, "karein")} text="✓ Ready to pay" size={28} bg={GREEN} color="#0E1428" glow /></PopAt>
        </ScreenCard>
        <Sparkle x={950} y={CY + 5} s={52} at={w(9, "karein") + 0.2} until={E1} />
      </Chest>
      <Bullet at={w(5, "jiske")} out={E1} y={BY}><B at={w(5, "jiske")} out={E1} text="Log" /><B at={w(8, "pay")} out={E1} text="pay karein" serif /></Bullet>
    </>
  );
};

const LandingSplit: React.FC = () => {
  const t = useT();
  if (!inR(t, SPLIT)) return null;
  const lp = w(11, "landing"), ai = w(14, "AI");
  const bp = ease(t, SPLIT[0] + 0.3, SPLIT[0] + 0.75, Easing.out(Easing.back(1.1)));
  return (
    <Split r={SPLIT}>
      <div style={{ position: "absolute", top: 34, left: 0, right: 0, textAlign: "center" }}><Eyebrow at={SPLIT[0] + 0.15} text="Step 2" color="rgba(13,22,37,0.55)" /></div>
      <div style={{ position: "absolute", top: 80, left: 0, right: 0, display: "flex", justifyContent: "center", alignItems: "baseline", gap: 22 }}>
        <Txt at={lp} text="Landing" serif size={96} color={C.accent} />
        <Txt at={w(12, "page")} text="page" size={60} color={C.ink} weight={800} />
      </div>
      <div style={{ position: "absolute", left: 110, right: 110, top: 230, height: 500, borderRadius: 28, background: "#fff", boxShadow: "0 40px 80px -34px rgba(13,22,37,0.6)", overflow: "hidden", opacity: Math.min(1, bp * 1.4), transform: `translateY(${(1 - bp) * 80}px)` }}>
        <div style={{ height: 52, background: "#EEF1F5", display: "flex", alignItems: "center", gap: 10, padding: "0 20px" }}>
          {["#FF6159", "#FFBD2E", "#28C941"].map((c) => <div key={c} style={{ width: 16, height: 16, borderRadius: 8, background: c }} />)}
        </div>
        <div style={{ display: "flex", flexDirection: "column", gap: 18, padding: "46px 50px" }}>
          {[520, 400, 460].map((wd, k) => <div key={k} style={{ width: wd * ease(t, lp + 0.3 + k * 0.12, lp + 0.65 + k * 0.12), height: k === 0 ? 34 : 16, borderRadius: 8, background: k === 0 ? C.ink : "#D5DAE3" }} />)}
          <div style={{ marginTop: 20, alignSelf: "flex-start", padding: "18px 38px", borderRadius: 18, background: C.accent, color: "#fff", fontFamily: F.sans, fontWeight: 800, fontSize: 34, transform: `scale(${ease(t, w(13, "banao"), w(13, "banao") + 0.3, Easing.out(Easing.back(1.8)))})` }}>Buy now</div>
        </div>
      </div>
      <PopAt at={ai} x={880} y={260} rot={8}>
        <div style={{ padding: "16px 26px", borderRadius: 22, background: `linear-gradient(140deg, ${GLOW}, ${PURP})`, color: "#fff", fontFamily: F.sans, fontWeight: 800, fontSize: 32, boxShadow: `0 0 34px ${GLOW}aa` }}>✦ AI se</div>
      </PopAt>
      <div style={{ position: "absolute", left: 0, right: 0, top: 770, textAlign: "center" }}><Txt at={w(16, "easily")} text="easily" serif size={84} color={C.accent} /></div>
    </Split>
  );
};

const FirstSale: React.FC = () => {
  const t = useT();
  if (t < SPLIT[1]) return null;
  return (
    <>
      <Header r={[SPLIT[1] + 0.1, 999]} n="✓" eyebrow="Result">
        <Txt at={w(17, "pehli")} text="Pehli" size={52} weight={800} />
        <Txt at={w(18, "sale")} text="sale" serif size={84} color={ACC} />
      </Header>
      <Chest><Toast at={w(18, "sale")} x={540} y={CY + 10} title="Payment received" sub="+ ₹299" w={420} until={w(21, "comment")} /></Chest>
      <CommentCTA r={[w(21, "comment"), 999]} keyword="GUIDE" typeAt={w(23, "GUIDE")} y={1150} followAt={11.2} />
    </>
  );
};

export const ExampleVertical: React.FC = () => (
  <AbsoluteFill style={{ background: "#000" }}>
    <PlaceholderV />
    <BottomGradient hide={[SPLIT]} />
    <Stepper r={[0.1, SPLIT[0]]} steps={[0.2, 999]} />
    <FindProblem />
    <LandingSplit />
    <FirstSale />
  </AbsoluteFill>
);
