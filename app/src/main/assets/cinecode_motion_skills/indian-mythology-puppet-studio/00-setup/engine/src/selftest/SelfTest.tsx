// Self-test (4 s): proves fonts, cloth texture, backlit screen, leather puppets, parallax camera glide, subtitles and curtain all render.
import React from "react";
import { AbsoluteFill } from "remotion";
import { T } from "../styles/puppet/tokens";
import { Chariot, Cloud, Frame, GlowFlash, Ground, Halo, K, Mountains, Par, Puppet, Screen, Shake, SourceTag, Subs, Sun, Temple, TitleCard, Tree, WorldCam } from "../styles/puppet/kit";

const CAM: K[] = [{ t: 0, x: 960, y: 540, z: 1 }, { t: 1.8, x: 980, y: 540, z: 1.06 }, { t: 2.6, x: 1500, y: 560, z: 0.95 }, { t: 4, x: 1520, y: 560, z: 1.02 }];
const SUBS = [{ start: 0.2, end: 2.0, en: "Self test: the puppet theatre is ready." }, { start: 2.2, end: 3.9, en: "Leather, light and a little magic." }];
export const SelfTest: React.FC = () => <AbsoluteFill style={{ background: T.color.screenLo }}>
  <Screen />
  <Shake at={[3.0]}>
    <WorldCam keys={CAM}>
      <Par d={0.3}><Sun x={1100} y={330} r={150} /><Mountains x={-300} y={760} w={3600} seed={2} /></Par>
      <Par d={0.6}><Cloud x={500} y={200} s={1.2} /><Cloud x={1900} y={260} /><Temple x={2100} y={800} s={0.9} /></Par>
      <Par d={1}>
        <Tree x={260} y={820} s={1.1} />
        <Halo x={780} y={640} t={0.8} r={120} />
        <Puppet keys={[{ t: 0, x: 780, y: 850, s: 1 }]} t0={0.3} prop="bow" skin={T.color.leather.skinBlue} cloth={T.color.leather.saffron} poseKeys={[{ t: 0, pose: "idle" }, { t: 1.2, pose: "draw" }]} />
        <Puppet keys={[{ t: 0, x: 1250, y: 850, s: 1.05 }]} t0={0.6} face={-1} head="ravana" heads={5} gear="mukut" prop="sword" skin={T.color.leather.skinDark} cloth={T.color.leather.maroon} poseKeys={[{ t: 0, pose: "walk" }, { t: 2, pose: "fight" }]} />
        <Chariot x={2000} y={850} s={1.1} spin={4} />
        <Puppet keys={[{ t: 0, x: 1620, y: 850 }]} t0={2.3} head="vanara" gear="none" prop="mace" skin={T.color.leather.skinSaffron} cloth={T.color.leather.green} pose="point" />
      </Par>
      <Ground x={-400} y={830} w={4400} />
      <TitleCard hi="पुतली रंगमंच" en="Puppet theatre" t={0.1} y={300} size={110} hold={2} x={960} />
    </WorldCam>
  </Shake>
  <GlowFlash t={2.3} />
  <Frame />
  <SourceTag text="Valmiki Ramayana · Self-test" t={0.4} dur={2.5} />
  <Subs sentences={SUBS} />
</AbsoluteFill>;
