// Calibration sample: copy to 00-setup/engine/src/videos/<slug>/World.tsx, fix the import paths, register in Root.tsx.
import React from "react";
import { AbsoluteFill } from "remotion";
import { T } from "../../styles/puppet/tokens";
import { Cloud, Frame, GlowFlash, Ground, Halo, K, Mountains, Par, Puppet, Screen, Shake, SourceTag, Sparks, Subs, Sun, Temple, TitleCard, Tree, WorldCam, Sentence } from "../../styles/puppet/kit";
import sentences from "./sentences.json";

const L = T.color.leather;
// camera: rest on the hill, push toward the sun on the leap, pull back at the strike
const CAM: K[] = [{ t: 0, x: 960, y: 560, z: 1 }, { t: 4.8, x: 980, y: 560, z: 1.06 }, { t: 6.6, x: 1010, y: 360, z: 1.25 }, { t: 9.0, x: 1010, y: 340, z: 1.3 }, { t: 10.6, x: 960, y: 520, z: 0.95 }, { t: 14, x: 960, y: 540, z: 1.02 }];
// the little vanara: stands, crouches (bow), leaps up the screen, then falls
const HANU: K[] = [{ t: 0, x: 760, y: 850, s: 0.8 }, { t: 5.3, x: 760, y: 850, s: 0.8 }, { t: 6.9, x: 1010, y: 330, s: 0.55, r: -12 }, { t: 9.2, x: 1010, y: 330, s: 0.55, r: -12 }, { t: 10.1, x: 1060, y: 850, s: 0.8, r: 18 }, { t: 14, x: 1060, y: 850, s: 0.8, r: 0 }];

export const World: React.FC = () => <AbsoluteFill style={{ background: T.color.screenLo }}>
  <Screen tint="rgba(255,236,200,1)" />
  <Shake at={[9.6]}>
    <WorldCam keys={CAM}>
      <Par d={0.2}><Sun x={1010} y={380} r={170} /></Par>
      <Par d={0.4}><Mountains x={-300} y={840} w={3400} seed={5} /><Cloud x={420} y={230} s={1.3} /><Cloud x={1500} y={300} /></Par>
      <Par d={0.7}><Temple x={1650} y={850} s={0.75} /><Tree x={200} y={850} s={1.2} /></Par>
      <Par d={1}>
        <Halo x={1010} y={330} t={6.9} r={90} />
        <Puppet keys={HANU} t0={1.2} head="vanara" gear="none" skin={L.skinSaffron} cloth={L.saffron} cloth2={L.maroon} hop
          poseKeys={[{ t: 0, pose: "idle" }, { t: 4.9, pose: "bow" }, { t: 6.5, pose: "leap" }, { t: 9.4, pose: "fall" }, { t: 11.0, pose: "idle" }]} />
        <Sparks x={1010} y={330} t={9.6} />
      </Par>
      <Ground x={-400} y={840} w={4000} />
      <TitleCard hi="हनुमान और सूरज" en="Hanuman and the Sun" t={0.1} x={960} y={400} size={120} hold={2.6} />
    </WorldCam>
  </Shake>
  <GlowFlash t={9.6} color="255,236,190" />
  <Frame />
  <SourceTag text="Valmiki Ramayana · Kishkindha Kanda 66" t={3.2} dur={4} />
  <Subs sentences={sentences as Sentence[]} />
</AbsoluteFill>;
