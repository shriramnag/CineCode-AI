import React from "react";
import { Composition } from "remotion";
import { FPS } from "./kit";
import { ExampleWide, WIDE_F } from "./ExampleWide";
import { ExampleVertical, VERT_F } from "./ExampleVertical";
import "./style/tokens";

/* One <Composition> per edit. durationInFrames = footage frames (ffprobe nb_frames), fps = footage fps. */
export const RemotionRoot: React.FC = () => (
  <>
    <Composition id="ExampleWide" component={ExampleWide} durationInFrames={WIDE_F} fps={FPS} width={1920} height={1080} />
    <Composition id="ExampleVertical" component={ExampleVertical} durationInFrames={VERT_F} fps={FPS} width={1080} height={1920} />
  </>
);
