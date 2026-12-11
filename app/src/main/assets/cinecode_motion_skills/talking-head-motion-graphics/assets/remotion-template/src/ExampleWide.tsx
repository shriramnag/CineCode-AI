import React from "react";
import { AbsoluteFill, Easing, useCurrentFrame } from "remotion";
import { C } from "./style/tokens";
import { ACC, GLOW, GREEN, GOLD, MONEY, NAVY_DEEP, useT, ease, pop, Txt, Sparkle, Check, Cursor } from "./kit";
import { Gate, Glass, Pop, Rise, Ico, Tile, sans, eyebrow, Toast16, Chip, SidePaper, SPLIT_DX, count, inr, glass } from "./kit16";
import { cue } from "./words";
import WORDS from "./words_example_wide.json";

/* 16:9 example (16 s). Shows the grammar of a wide edit:
   paired side cards (never one lonely card) -> paper split with a checklist -> counter + proof -> CTA.
   Every cue is w(index, "word") from the aligned transcript, so graphics land on the spoken word. */
export const WIDE_F = 400;
const w = cue(WORDS);
const SPLIT: [number, number] = [6.0, 10.9];

/** Stand-in for the footage so the example renders without a video.
 *  In a real edit replace it with:  <ARoll16 src="aroll.mp4" punch={[[cutA, cutB, 1.06]]} shifts={[SPLIT]} origin="48.7% 32%" /> */
const Placeholder16: React.FC = () => {
  const t = useT();
  const sh = ease(t, SPLIT[0], SPLIT[0] + 0.36, Easing.inOut(Easing.cubic)) - ease(t, SPLIT[1], SPLIT[1] + 0.34, Easing.inOut(Easing.cubic));
  return (
    <AbsoluteFill style={{ background: NAVY_DEEP }}>
      <div style={{ position: "absolute", inset: 0, transform: `translateX(${sh * SPLIT_DX}px)`, background: "radial-gradient(ellipse 60% 70% at 50% 40%, #1c2738, #0a0f18 75%)" }}>
        {/* face box (keep clear) + shoulders */}
        <div style={{ position: "absolute", left: 760, top: 90, width: 350, height: 470, borderRadius: "46% 46% 44% 44%", background: "#39465a" }} />
        <div style={{ position: "absolute", left: 480, top: 640, width: 910, height: 520, borderRadius: "220px 220px 0 0", background: "#2b3a52" }} />
        <div style={{ position: "absolute", left: 868, top: 540, width: 134, height: 130, background: "#333f52" }} />
      </div>
    </AbsoluteFill>
  );
};

const Persona: React.FC<{ at: number; out: number; x: number; y: number; icon: string; label: string }> = ({ at, out, x, y, icon, label }) => (
  <div style={{ position: "absolute", left: x, top: y, transform: "translate(-50%,-50%)" }}>
    <Pop at={at} out={out} damping={11}>
      <div style={{ display: "flex", flexDirection: "column", alignItems: "center", gap: 18 }}>
        <div style={{ width: 220, height: 220, ...glass(56), display: "grid", placeItems: "center" }}><Ico n={icon} s={120} w={1.4} /></div>
        <div style={{ ...sans(42, 700), textShadow: "0 4px 22px rgba(0,0,0,0.65)" }}>{label}</div>
      </div>
    </Pop>
  </div>
);

const Days: React.FC = () => {
  const t = useT();
  const a = w(7, "agle"), n0 = w(8, "30"), out = 5.9;
  const n = Math.round(count(t, n0, n0 + 0.7, 1, 30));
  return (
    <>
      <Glass r={[a, out]} x={150} y={200} w={440} h={400} from="L">
        <div style={{ position: "absolute", left: 40, top: 34 }}><span style={eyebrow(24)}>Agle</span></div>
        <div style={{ position: "absolute", left: 40, top: 62, display: "flex", alignItems: "baseline", gap: 18 }}>
          <span style={{ ...sans(150, 800), fontVariantNumeric: "tabular-nums", opacity: t >= n0 ? 1 : 0.25 }}>{t >= n0 ? n : 1}</span>
          <Txt at={w(9, "days")} text="Days" serif size={76} color={ACC} />
        </div>
        <div style={{ position: "absolute", left: 40, top: 250, display: "grid", gridTemplateColumns: "repeat(10, 26px)", gap: 11 }}>
          {Array.from({ length: 30 }).map((_, k) => {
            const on = t >= n0 && k < n;
            return <div key={k} style={{ width: 26, height: 26, borderRadius: 8, background: on ? (k === 29 ? GREEN : GLOW) : "rgba(255,255,255,0.12)" }} />;
          })}
        </div>
      </Glass>
      {/* the counterweight on the other side */}
      <div style={{ position: "absolute", left: 1330, top: 340 }}><Toast16 at={w(11, "first")} out={out} title="First income" sub="Payment received" time="Day 30" w={460} /></div>
      <Sparkle x={1790} y={336} s={52} at={w(12, "income")} until={out} color={GOLD} />
    </>
  );
};

const STEPS: [number, string, string][] = [[w(16, "idea"), "bulb", "Idea"], [w(17, "page"), "page", "Landing page"], [w(18, "marketing"), "megaphone", "Marketing"]];
const Steps: React.FC = () => {
  const t = useT();
  return (
    <SidePaper r={SPLIT}>
      <div style={{ position: "absolute", left: 60, top: 60 }}><Rise at={w(13, "sirf")}><span style={eyebrow(24, "rgba(13,22,37,0.5)")}>Sirf</span></Rise></div>
      <div style={{ position: "absolute", left: 58, top: 96, display: "flex", columnGap: 18, alignItems: "baseline" }}>
        <Txt at={w(14, "teen")} text="3" size={96} weight={800} color={C.ink} />
        <Txt at={w(15, "steps")} text="steps" serif size={104} color={C.accent} />
      </div>
      {STEPS.map(([at, icon, label], k) => {
        const next = STEPS[k + 1]?.[0] ?? 1e9;
        if (t < at - 0.05)
          // ghost placeholder: the viewer sees "3 things are coming" and the panel never looks empty
          return <div key={k} style={{ position: "absolute", left: 50, top: 290 + k * 200, width: 790, height: 170, borderRadius: 30, border: "3px dashed rgba(13,22,37,0.13)", boxSizing: "border-box", opacity: ease(t, SPLIT[0] + 0.4 + k * 0.07, SPLIT[0] + 0.7 + k * 0.07) }} />;
        const p = ease(t, at - 0.02, at + 0.3, Easing.out(Easing.back(1.2)));
        const act = ease(t, at, at + 0.2) * (1 - ease(t, next - 0.05, next + 0.2));
        return (
          <div key={k} style={{ position: "absolute", left: 50, top: 290 + k * 200, width: 790, height: 170, borderRadius: 30, background: "#fff", border: `3px solid rgba(31,109,217,${act})`, boxShadow: "0 24px 44px -22px rgba(13,22,37,0.45)", boxSizing: "border-box", opacity: Math.min(1, p * 1.5), transform: `translateX(${(1 - p) * 90}px)`, display: "flex", alignItems: "center", gap: 30, padding: "0 30px" }}>
            <Tile s={110} bg={`${C.accent}22`} border={`2px solid ${C.accent}`}><Ico n={icon} s={64} c={C.accent} w={2} /></Tile>
            <span style={{ ...sans(56, 800, C.ink), flex: 1 }}>{label}</span>
            <Check at={at + 0.22} size={60} bg={MONEY} />
          </div>
        );
      })}
    </SidePaper>
  );
};

const Earned: React.FC = () => {
  const t = useT();
  const f = useCurrentFrame();
  const a = w(19, "abhi"), ce = w(22, "lakh") + 0.1, out = 13.4;
  // count UP TO the word: the number lands exactly when it is spoken
  const n = 2000000 * ease(t, a, ce, Easing.inOut(Easing.quad));
  return (
    <>
      <Glass r={[a, out]} x={104} y={230} w={540} h={300} from="L" glow={GREEN}>
        <div style={{ position: "absolute", left: 40, top: 36, display: "flex", alignItems: "center", gap: 12 }}><Ico n="trend" s={34} c={GREEN} w={2.4} /><span style={eyebrow(22)}>Abhi tak</span></div>
        <div style={{ position: "absolute", left: 36, top: 96, display: "flex", alignItems: "baseline" }}>
          <span style={{ ...sans(76, 800), fontVariantNumeric: "tabular-nums" }}>{`₹${inr(n)}`}</span>
          {t >= ce && <span style={{ ...sans(76, 800, GREEN), display: "inline-block", transform: `scale(${pop(f, ce, 9)})` }}>+</span>}
        </div>
        <div style={{ position: "absolute", left: 40, top: 200 }}><Txt at={w(23, "earn")} text="earned" serif size={62} color={ACC} /></div>
      </Glass>
      <Glass r={[w(24, "proof"), out]} x={1320} y={250} w={460} h={260} from="R">
        <div style={{ position: "absolute", left: 38, top: 40, display: "flex", alignItems: "center", gap: 16 }}><Check at={w(24, "proof") + 0.05} size={56} /><Txt at={w(24, "proof")} text="Proof" serif size={84} color={ACC} /></div>
        <div style={{ position: "absolute", left: 40, top: 160 }}><Chip at={w(24, "proof") + 0.2} text="Video 1 mein" bg="rgba(255,255,255,0.16)" size={30} icon="play" /></div>
      </Glass>
    </>
  );
};

const CTA: React.FC = () => {
  const t = useT();
  const f = useCurrentFrame();
  const en = w(25, "enroll"), bt = w(26, "button"), ck = w(28, "click");
  const clicked = t >= ck + 0.1, press = t >= ck && t < ck + 0.12;
  const cp = ease(t, bt, ck, Easing.inOut(Easing.cubic));
  return (
    <>
      <div style={{ position: "absolute", left: 0, right: 0, top: 792, display: "flex", justifyContent: "center" }}>
        <div style={{ transform: `scale(${t < en - 0.02 ? 0 : pop(f, en, 10) * (press ? 0.93 : 1)})` }}>
          <div style={{ display: "flex", alignItems: "center", gap: 22, padding: "0 64px", height: 132, borderRadius: 66, background: clicked ? `linear-gradient(120deg, ${MONEY}, #35D08A)` : `linear-gradient(120deg, ${C.accent}, #5AA4FF)`, border: "3px solid rgba(255,255,255,0.75)", boxShadow: `0 0 50px ${clicked ? MONEY : C.accent}` }}>
            {clicked && <Ico n="check" s={58} w={3.2} />}
            <span style={sans(64, 800)}>{clicked ? "Enrolled" : "Enroll Now"}</span>
            {!clicked && <Ico n="arrow" s={58} w={2.8} />}
          </div>
        </div>
      </div>
      {t >= bt - 0.02 && <Cursor x={1500 - cp * 330} y={1010 - cp * 130} o={Math.min(1, (t - bt + 0.02) * 6)} press={press} />}
      <Sparkle x={1262} y={792} s={70} at={ck + 0.06} color="#fff" />
    </>
  );
};

export const ExampleWide: React.FC = () => (
  <AbsoluteFill style={{ background: "#000" }}>
    <Placeholder16 />
    <Gate r={[0, 2.8]}>
      <Persona at={w(2, "student")} out={2.7} x={350} y={420} icon="cap" label="Student" />
      <Persona at={w(5, "employee")} out={2.7} x={1570} y={420} icon="briefcase" label="Employee" />
    </Gate>
    <Gate r={[2.7, 5.92]}><Days /></Gate>
    <Steps />
    <Gate r={[11.0, 13.42]}><Earned /></Gate>
    <Gate r={[13.5, 999]}><CTA /></Gate>
  </AbsoluteFill>
);
