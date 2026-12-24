// Indian Mythology Puppet Studio - design tokens. A new theme = a new token object (swap colors/fonts, keep components).
import "@fontsource/cinzel/700.css";
import "@fontsource/lora/400.css";
import "@fontsource/lora/600.css";
import "@fontsource/yatra-one/400.css";
import "@fontsource/noto-serif-devanagari/600.css";
import "@fontsource/noto-serif-devanagari/700.css";

export const T = {
  color: {
    // backlit cloth screen (lamp behind the screen): centre -> edge
    screenHi: "#ffd98f",
    screenMid: "#e9983f",
    screenLo: "#74290f",
    ink: "#180b07", // leather outlines, silhouettes, curtain
    curtain: "#4a0f12", // proscenium valance
    gold: "#f2c15a",
    title: "#fff0cc",
    glow: "255,196,100", // light shining through leather holes
    // translucent coloured leather (Tholu Bommalata): saturated, dark outline
    leather: {
      crimson: "#b3261e", indigo: "#2a4a9a", saffron: "#ea8a24", green: "#2f8049", teal: "#1f8088",
      ochre: "#cc9b38", maroon: "#6d1c1c", violet: "#6b3a8a", cream: "#f0dba8",
      skinBlue: "#3f69bd", skinSaffron: "#e6a64e", skinGreen: "#418c58", skinRed: "#bb372c", skinWhite: "#efe0bd", skinDark: "#4a3a52",
    },
  },
  font: {
    display: "'Yatra One', 'Noto Serif Devanagari', Georgia, serif", // Hindi + Latin titles
    hindi: "'Noto Serif Devanagari', 'Yatra One', serif",
    caps: "'Cinzel', Georgia, serif", // chapter / source tags
    sub: "'Lora', Georgia, serif", // English subtitles
  },
  shape: { outline: 4 },
  motion: {
    puppetIn: { damping: 13, stiffness: 120, mass: 0.9 }, // rod-pushed entrance with a small overshoot
    pop: { damping: 10, stiffness: 200, mass: 0.6 },
    puppetFps: 15, // limbs move on twos (15 fps) = hand-puppeteered feel
    push: 0.05,
  },
};
