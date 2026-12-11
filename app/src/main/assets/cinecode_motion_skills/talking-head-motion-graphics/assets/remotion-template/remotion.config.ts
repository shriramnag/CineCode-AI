import { Config } from "@remotion/cli/config";

Config.setVideoImageFormat("jpeg");
Config.setOverwriteOutput(true);

// If a headless Chromium is already installed (cloud sandboxes usually have one), point Remotion at it
// instead of letting it download its own:  REMOTION_BROWSER=/path/to/headless_shell
if (process.env.REMOTION_BROWSER) Config.setBrowserExecutable(process.env.REMOTION_BROWSER);
