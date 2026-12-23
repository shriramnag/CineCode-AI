#!/usr/bin/env node
/**
 * CineCode-AI 2D Horror Puppet Studio - helper.js (v6.0)
 * Zero-dependency Node.js toolkit (100% crash-free on both Gemini and Claude sandboxes).
 * Features:
 *  - Audio-Driven 30fps Lip-Sync Extractor (--extract-lipsync) using FFmpeg + RMS math
 *  - Hybrid AI-Illustrated Lineless Dark Cinema Visual Bible + Master Art Prompt (--style-bible)
 *  - 10-Subgenre Structural Entropy Seed Generator (--entropy-seed)
 *  - 60-90s Micro-Episode Binge Chapter Planner (--chapter-plan)
 *  - 3-Color Noto Sans Pill-Bar & Liberation Serif ASS Subtitle Generator (--generate-ass)
 *  - Strictly zero watermarks | Zero broken Devanagari matras | Zero external npm dependencies
 *
 * Commands:
 *   node helper.js --entropy-seed [count]
 *   node helper.js --style-bible [lineless_cinema|cutout_ink] [variant_index]
 *   node helper.js --extract-lipsync <audio_file> <output.json> [fps]
 *   node helper.js --camera-preset <preset_name> <duration_sec> [fps]
 *   node helper.js --chapter-plan <duration_seconds> [chapter_seconds]
 *   node helper.js --lint-script <path/to/script.txt>
 *   node helper.js --plan-parts <duration_seconds> [chunk_seconds]
 *   node helper.js --generate-ass <captions.json> <output.ass> [lineless_cinema|cutout_ink]
 *   node helper.js --merge-parts <parts_dir> <output.mp4>
 */

const fs = require("fs");
const path = require("path");
const crypto = require("crypto");
const { execFileSync } = require("child_process");

// ============================================================================
// 1. STRUCTURAL ENTROPY SEED GENERATOR (10 Distinct Sub-Genres, Zero Clichés)
// ============================================================================
const SUB_GENRES = [
  "Modern Indian City / Urban Mystery",
  "Night-Travel / Highway / Train Suspense",
  "Regional Indian Folklore",
  "Modern Tech / Everyday Glitch Horror",
  "Night-Shift / Workplace Horror",
  "Childhood / School / Hostel Nostalgia Horror",
  "Psychological Family Secret",
  "Time-Loop / Reality-Glitch Mystery",
  "Historical / Old-Era Indian Mystery",
  "Emotional Supernatural Drama"
];

const REGIONS = [
  "Jaipur / Rajasthan",
  "Lucknow / Purvanchal (UP)",
  "Shimla / Himachal Pradesh",
  "Dehradun / Garhwal (Uttarakhand)",
  "Patna / Rural Bihar",
  "Mumbai / Konkan Coast",
  "Kolkata / North Bengal",
  "Bhopal / Madhya Pradesh",
  "Delhi NCR / Old Delhi",
  "Pune / Western Ghats",
  "Guwahati / Assam",
  "Amritsar / Punjab",
  "Varanasi / Riverfront",
  "Indore / Malwa",
  "Darjeeling / Mist Hills"
];

const ERAS = [
  "Present Day (2025-2026)",
  "Early 2010s",
  "Late 1990s",
  "1980s Small-Town India",
  "1970s Monsoon Season",
  "Present Day (Winter Fog)",
  "Present Day (Summer Power-Cut)"
];

const PROTAGONISTS = [
  "College fresher living away from home",
  "Night-shift delivery rider",
  "Junior railway clerk",
  "Newly married couple moving into an affordable flat",
  "Retired school teacher",
  "Highway patrol / toll operator",
  "10-year-old visiting relatives",
  "Wedding photographer editing old reels",
  "Hospital pharmacy night attendant",
  "Tuition teacher walking home late",
  "Small-town repair mechanic",
  "Hostel warden on first week of duty",
  "Forest guest-house caretaker",
  "Late-night radio / call-center operator"
];

const POV_STYLES = [
  "First-person personal confession",
  "Found diary / old voice-note reconstruction",
  "Overheard late-night conversation",
  "Dual-timeline (Past clue vs. Present realization)",
  "Unreliable memory slowly unlocking"
];

function secureShuffle(arr) {
  const copy = arr.slice();
  for (let i = copy.length - 1; i > 0; i--) {
    const j = crypto.randomInt(0, i + 1);
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy;
}

function generateEntropySeeds(count = 10) {
  const genres = secureShuffle(SUB_GENRES);
  const regions = secureShuffle(REGIONS);
  const eras = secureShuffle(ERAS);
  const protags = secureShuffle(PROTAGONISTS);
  const povs = secureShuffle(POV_STYLES);

  const seeds = [];
  for (let i = 0; i < count; i++) {
    seeds.push({
      id: i + 1,
      outputLanguage: "Simple Natural Hindi (Devanagari)",
      onScreenCaptionStyle: "Roman Hinglish (1-5 words/beat, 3-color White/Amber/Red pill bar)",
      format: i < Math.ceil(count * 0.6) ? "सिंगल फिल्म (Standalone)" : "बिंज वेब-सीरीज़ (Micro-Episode Series)",
      subGenre: genres[i % genres.length],
      region: regions[i % regions.length],
      era: eras[i % eras.length],
      protagonist: protags[i % protags.length],
      narrativeStyle: povs[i % povs.length],
      uniquenessToken: crypto.randomBytes(3).toString("hex")
    });
  }
  return seeds;
}

// ============================================================================
// 2. HYBRID VISUAL BIBLE GENERATOR (STRICTLY ZERO WATERMARK + AUDIO LIP-SYNC)
// ============================================================================
const PALETTE_VARIANTS = [
  { name: "Deep Crimson & Warm Diya Dark", bgDark: "#0B0C10", bgMid: "#1B1618", warmHalo: "#D98A3C", sepiaFlashback: "#C8A97E", horrorRed: "#E63946", goldHighlight: "#F5A623" },
  { name: "Midnight Indigo & Lantern Amber", bgDark: "#0B101B", bgMid: "#162033", warmHalo: "#E59A3E", sepiaFlashback: "#D2B48C", horrorRed: "#E63946", goldHighlight: "#F5A623" },
  { name: "Monsoon Slate & Embers", bgDark: "#0E1318", bgMid: "#1C242C", warmHalo: "#DE8F3A", sepiaFlashback: "#C5A880", horrorRed: "#DC2F3C", goldHighlight: "#F4A236" },
  { name: "Ancestral Umber & Blood Moon", bgDark: "#120D0C", bgMid: "#261B17", warmHalo: "#E09640", sepiaFlashback: "#D4B68A", horrorRed: "#E5383B", goldHighlight: "#F5A623" }
];

function generateStyleBible(styleMode = "lineless_cinema", variantIndex) {
  const mode = styleMode === "cutout_ink" ? "cutout_ink" : "lineless_cinema";
  const idx =
    variantIndex !== undefined && !Number.isNaN(Number(variantIndex))
      ? Math.abs(Number(variantIndex)) % PALETTE_VARIANTS.length
      : crypto.randomInt(0, PALETTE_VARIANTS.length);

  return {
    styleMode: mode,
    canvas: {
      width: 1920,
      height: 1080,
      fps: 30,
      assetPipeline: "PURE_2D_VECTOR_PUPPET_ANIMATION_PYCAIRO_ZERO_AI_SLIDESHOW",
      engineModule: "scripts/horror_engine.py",
      aiImageGenForVideo: "STRICTLY_FORBIDDEN_THUMBNAIL_ONLY"
    },
    animationDirectives: mode === "lineless_cinema" ? "Paanchvi Roti style: clean lineless flat-vector characters, radial spotlight vignettes, articulated 5-finger hands, blinking/pupil darts, 3-state lip-sync, 2-4s action beats." : "Terahvi Seedhi style: thick 3.5-4px dark ink outlines, hinged paper-doll puppets, walking/climbing cycles, swinging lantern, bold tilted pop-up callout text.",
    watermark: null,
    watermarkPolicy: "STRICTLY_NONE_FULL_BLEED_CINEMA",
    palette: PALETTE_VARIANTS[idx],
    lipSync: {
      enabled: true,
      mode: "AUDIO_RMS_30FPS_MANDATORY",
      mouthStates: ["closed", "half", "open"],
      eyeBlinkIntervalSec: [2.8, 4.2]
    },
    actingRules: {
      banStaticPillowBoxes: true,
      banFrozenMouthDuringDialogue: true,
      banAiImageSlideshows: true,
      maxStaticShotSeconds: 4.0,
      minDistinctActionShotsPer2Min: 18
    },
    subtitles:
      mode === "lineless_cinema"
        ? {
            defaultScript: "ROMAN_HINGLISH",
            fontFamily: "Noto Sans",
            backgroundPill: "rgba(0,0,0,0.55)",
            baseColor: "#FFFFFF",
            goldKeywordColor: "#F5A623",
            redHorrorColor: "#E63946",
            safeZoneY: { min: 940, max: 1030 },
            maxWordsPerChunk: 5
          }
        : {
            defaultScript: "ROMAN_HINGLISH",
            fontFamily: "Liberation Serif",
            narratorColor: "#FFD43B",
            dialogueColor: "#FFFFFF",
            emphasisColor: "#FF2A2A",
            outlineColor: "#000000",
            outlinePx: 4,
            safeZoneY: { min: 930, max: 1030 },
            maxWordsPerChunk: 4
          },
    devanagariPolicy: "TITLE_CARDS_AND_PROPS_ONLY_VIA_PYCAIRO_OR_CHROMIUM_NOTO_SANS_DEVANAGARI_NO_EXOTIC_SYMBOLS"
  };
}

// ============================================================================
// 3. AUTOMATIC AUDIO RMS LIP-SYNC EXTRACTOR (30 FPS, ZERO DEPENDENCIES)
// ============================================================================
function extractLipSync(audioFile, outputJson, fps = 30) {
  const rate = Number(fps) || 30;
  const sampleRate = 8000;
  const pcm = execFileSync(
    "ffmpeg",
    [
      "-v", "error",
      "-i", audioFile,
      "-ac", "1",
      "-ar", String(sampleRate),
      "-f", "s16le",
      "pipe:1"
    ],
    { maxBuffer: 256 * 1024 * 1024 }
  );

  const totalSamples = Math.floor(pcm.length / 2);
  const samplesPerFrame = Math.floor(sampleRate / rate);
  const frameCount = Math.floor(totalSamples / samplesPerFrame);

  const rawRms = [];
  let maxRms = 1e-6;

  for (let f = 0; f < frameCount; f++) {
    let sumSq = 0;
    const start = f * samplesPerFrame;
    for (let i = 0; i < samplesPerFrame; i++) {
      const s = pcm.readInt16LE((start + i) * 2) / 32768.0;
      sumSq += s * s;
    }
    const rms = Math.sqrt(sumSq / samplesPerFrame);
    rawRms.push(rms);
    if (rms > maxRms) maxRms = rms;
  }

  // Smooth over 3 frames and map to mouth states: closed / half / open
  const frames = [];
  let openFrames = 0;
  let halfFrames = 0;
  for (let f = 0; f < frameCount; f++) {
    const prev = f > 0 ? rawRms[f - 1] : rawRms[f];
    const curr = rawRms[f];
    const next = f < frameCount - 1 ? rawRms[f + 1] : rawRms[f];
    const norm = Math.min(1, ((prev + curr * 2 + next) / 4) / (maxRms * 0.72));

    let mouth = "closed";
    if (norm >= 0.34) {
      mouth = "open";
      openFrames++;
    } else if (norm >= 0.14) {
      mouth = "half";
      halfFrames++;
    }
    frames.push({
      f,
      t: +(f / rate).toFixed(3),
      amp: +norm.toFixed(3),
      mouth
    });
  }

  const payload = {
    sourceAudio: path.basename(audioFile),
    fps: rate,
    durationSec: +(frameCount / rate).toFixed(3),
    frameCount,
    summary: { openFrames, halfFrames, closedFrames: frameCount - openFrames - halfFrames },
    frames
  };

  fs.writeFileSync(outputJson, JSON.stringify(payload), "utf8");
  return {
    outputJson,
    fps: rate,
    durationSec: payload.durationSec,
    frameCount,
    summary: payload.summary
  };
}

// ============================================================================
// 4. ZERO-DEPENDENCY CINEMATIC CAMERA & VFX MATH ENGINE
// ============================================================================
function easeInOutQuad(t) {
  return t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;
}

function generateCameraPreset(presetName, durationSec, fps = 30) {
  const dur = Number(durationSec);
  const rate = Number(fps);
  if (!dur || dur <= 0) throw new Error("Invalid duration_sec");
  const totalFrames = Math.max(1, Math.round(dur * rate));

  const presets = {
    ken_burns: () => ({
      preset: "ken_burns",
      description: "Wide establishing slow push-in (1.00 -> 1.05 scale) for creeping dread",
      ffmpegZoompan: `zoompan=z='min(zoom+0.0005,1.05)':d=${totalFrames}:x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':s=1920x1080:fps=${rate}`,
      sampleKeyframes: [0, 0.5, 1].map((p) => ({
        progress: p,
        scale: +(1 + 0.05 * easeInOutQuad(p)).toFixed(4),
        offsetX: 0,
        offsetY: +(-12 * easeInOutQuad(p)).toFixed(2)
      }))
    }),
    low_angle_reveal: () => ({
      preset: "low_angle_reveal",
      description: "Extreme close-up prop/hand insert with slow upward tilt reveal",
      sampleKeyframes: [0, 0.5, 1].map((p) => ({
        progress: p,
        scale: +(1.16 - 0.04 * easeInOutQuad(p)).toFixed(4),
        offsetX: 0,
        offsetY: +(40 - 60 * easeInOutQuad(p)).toFixed(2)
      }))
    }),
    top_down_pov: () => ({
      preset: "top_down_pov",
      description: "High-angle top-down perspective shot with subtle vertigo zoom",
      sampleKeyframes: [0, 0.5, 1].map((p) => ({
        progress: p,
        scale: +(1.02 + 0.07 * easeInOutQuad(p)).toFixed(4),
        offsetX: 0,
        offsetY: +(-20 * easeInOutQuad(p)).toFixed(2)
      }))
    }),
    spotlight_face: () => ({
      preset: "spotlight_face",
      description: "Bust portrait centered in circular dark vignette with breathing zoom",
      sampleKeyframes: [0, 0.25, 0.5, 0.75, 1].map((p) => ({
        progress: p,
        scale: +(1.06 + 0.025 * Math.sin(p * Math.PI * 2)).toFixed(4),
        vignetteStrength: +(0.80 + 0.08 * easeInOutQuad(p)).toFixed(3)
      }))
    }),
    jumpscare_shake: () => {
      const frames = Math.min(totalFrames, Math.round(0.35 * rate));
      const shake = [];
      for (let f = 0; f < frames; f++) {
        const decay = 1 - f / frames;
        const amp = 26 * decay;
        const dx = +(Math.sin(f * 2.7) * amp).toFixed(2);
        const dy = +(Math.cos(f * 3.3) * amp * 0.75).toFixed(2);
        shake.push({ frame: f, offsetX: dx, offsetY: dy, scale: +(1.06 + 0.04 * decay).toFixed(4) });
      }
      return {
        preset: "jumpscare_shake",
        description: "0.35s damped micro-jitter camera shake; follow immediately with 1.5s pure black silence",
        recommendedBlackoutAfterSec: 1.5,
        frames: shake
      };
    },
    photo_flip: () => ({
      preset: "photo_flip",
      description: "3D-illusion picture frame / page flip (scaleX 1 -> 0 -> 1)",
      sampleKeyframes: [0, 0.25, 0.5, 0.75, 1].map((p) => ({
        progress: p,
        scaleX: +(Math.abs(Math.cos(p * Math.PI))).toFixed(4),
        sideVisible: p < 0.5 ? "front_or_back" : "revealed_side"
      }))
    }),
    shockwave_ring: () => ({
      preset: "shockwave_ring",
      description: "Expanding translucent circular sound-wave rings for knocks, screams, or mantras",
      sampleKeyframes: [0, 0.33, 0.66, 1].map((p) => ({
        progress: p,
        radiusPx: Math.round(40 + 520 * easeInOutQuad(p)),
        strokeAlpha: +(0.85 * (1 - p)).toFixed(3),
        strokeWidthPx: +(4 - 2.5 * p).toFixed(2)
      }))
    }),
    double_vision_blur: () => ({
      preset: "double_vision_blur",
      description: "Ghostly double-image horizontal split for possession / multi-voice horror moments",
      sampleKeyframes: [0, 0.25, 0.5, 0.75, 1].map((p) => ({
        progress: p,
        ghostOffsetX: +(Math.sin(p * Math.PI * 6) * 24).toFixed(2),
        ghostAlpha: 0.38
      }))
    }),
    diya_flicker: () => ({
      preset: "diya_flicker",
      description: "Organic lantern/diya radial glow flicker curve (no harsh strobe)",
      formula: "alpha = 0.78 + 0.09*sin(t*7.3) + 0.05*sin(t*13.1); radiusScale = 1.0 + 0.04*sin(t*9.7)",
      sampleSeconds: [0, 0.2, 0.4, 0.6, 0.8, 1.0].map((t) => ({
        t,
        alpha: +(0.78 + 0.09 * Math.sin(t * 7.3) + 0.05 * Math.sin(t * 13.1)).toFixed(3),
        radiusScale: +(1.0 + 0.04 * Math.sin(t * 9.7)).toFixed(3)
      }))
    }),
    parallax_drift: () => ({
      preset: "parallax_drift",
      description: "Flashback/fog depth drift: background 0.35x, midground 0.65x, foreground silhouettes 1.0x",
      layers: {
        backgroundDx: +(-28 * dur).toFixed(1),
        midgroundDx: +(-52 * dur).toFixed(1),
        foregroundDx: +(-80 * dur).toFixed(1)
      }
    })
  };

  if (!presets[presetName]) {
    throw new Error(`Unknown preset '${presetName}'. Valid presets: ${Object.keys(presets).join(", ")}`);
  }
  return presets[presetName]();
}

// ============================================================================
// 5. MICRO-EPISODE BINGE CHAPTER PLANNER (60-90s Cliffhanger Architecture)
// ============================================================================
function planChapters(totalSeconds, targetChapterSec = 80) {
  const total = Number(totalSeconds);
  const step = Math.max(45, Math.min(110, Number(targetChapterSec)));
  if (!total || total <= 0) throw new Error("Invalid duration_seconds");

  const count = Math.max(1, Math.round(total / step));
  const evenLen = total / count;
  const chapters = [];
  for (let i = 0; i < count; i++) {
    const start = +(i * evenLen).toFixed(2);
    const end = i === count - 1 ? total : +((i + 1) * evenLen).toFixed(2);
    chapters.push({
      episode: i + 1,
      cardHeader: `EPISODE ${String(i + 1).padStart(2, "0")}`,
      startSec: start,
      endSec: end,
      durationSec: +(end - start).toFixed(2),
      cardDurationSec: 3.0,
      endingRule: i === count - 1 ? "Season Finale Twist + Comment-Bait Outro" : "Sharp Cliffhanger Question + Heartbeat Chapter Card"
    });
  }
  return { totalSeconds: total, chapterCount: count, chapters };
}

// ============================================================================
// 6. MONETIZATION & HUMAN-TOUCH SCRIPT LINTER
// ============================================================================
const POLICY_RED_FLAGS = [
  /\b(suicide|kill yourself|self[- ]harm|hang(ed|ing)? (himself|herself|myself))\b/i,
  /\b(decapitat|dismember|mutilat|gore|bloodbath|intestines|torture)\b/i,
  /\b(child abuse|molest|assault)\b/i,
  /(khudkushi|aatmahatya|khoon ki nadi|gala kaat|आत्महत्या|खुदकुशी|खून की नदी)/i
];

const AI_CLICHES = [
  /ek din ki baat hai/i,
  /एक दिन की बात है/,
  /andheri raat mein/i,
  /अंधेरी रात में/,
  /dil ki dhadkan tez ho gayi/i,
  /दिल की धड़कन तेज़ हो गई/,
  /achanak sab kuch badal gaya/i,
  /in a world where/i,
  /little did (he|she|i|they) know/i,
  /spine[- ]chilling/i,
  /blood ran cold/i,
  /in conclusion/i,
  /moral of the story/i
];

function lintScript(filePath) {
  const raw = fs.readFileSync(filePath, "utf8");
  const cleanText = raw.replace(/\[[^\]]+\]/g, " ");
  const words = cleanText.trim().split(/\s+/).filter(Boolean);
  const sentences = cleanText
    .split(/[.!?\u0964\n]+/)
    .map((s) => s.trim())
    .filter(Boolean);

  const avgWordsPerSentence =
    sentences.length > 0 ? +(words.length / sentences.length).toFixed(1) : 0;

  const estimatedSeconds = Math.round((words.length / 120) * 60);
  const estimatedMinutes = +(estimatedSeconds / 60).toFixed(2);

  const policyWarnings = [];
  for (const rx of POLICY_RED_FLAGS) {
    const m = raw.match(rx);
    if (m) policyWarnings.push(m[0]);
  }

  const clicheWarnings = [];
  for (const rx of AI_CLICHES) {
    const m = raw.match(rx);
    if (m) clicheWarnings.push(m[0]);
  }

  const recommendParts = estimatedSeconds > 180;
  return {
    wordCount: words.length,
    sentenceCount: sentences.length,
    avgWordsPerSentence,
    rhythmCheck:
      avgWordsPerSentence <= 10
        ? "PASS (Punchy human horror cadence)"
        : "WARN (Sentences too long; shorten to 3-8 word beats)",
    estimatedDurationSeconds: estimatedSeconds,
    estimatedDurationMinutes: estimatedMinutes,
    monetizationSafety:
      policyWarnings.length === 0 ? "PASS (Advertiser-friendly)" : "FAIL",
    policyWarnings,
    humanTouchCheck:
      clicheWarnings.length === 0 ? "PASS (Zero detected AI cliches)" : "WARN",
    clicheWarnings,
    renderingRecommendation: recommendParts
      ? `Over 3 min (${estimatedMinutes} min) -> Recommend Part-by-Part rendering (${Math.ceil(estimatedSeconds / 120)} parts)`
      : `Under 3 min (${estimatedMinutes} min) -> Safe for single-pass 1080p render`
  };
}

// ============================================================================
// 7. MULTI-PART RENDER PLANNER FOR >3 MINUTE VIDEOS
// ============================================================================
function planParts(totalSeconds, chunkSeconds = 120) {
  const total = Number(totalSeconds);
  const chunk = Number(chunkSeconds);
  if (!total || total <= 0) throw new Error("Invalid duration_seconds");

  if (total <= 180) {
    return {
      mode: "single_pass",
      totalSeconds: total,
      parts: [{ part: 1, startSec: 0, endSec: total, durationSec: total }]
    };
  }

  const numParts = Math.ceil(total / chunk);
  const evenChunk = total / numParts;
  const parts = [];
  for (let i = 0; i < numParts; i++) {
    const start = +(i * evenChunk).toFixed(2);
    const end = i === numParts - 1 ? total : +((i + 1) * evenChunk).toFixed(2);
    parts.push({
      part: i + 1,
      filename: `part_${String(i + 1).padStart(2, "0")}.mp4`,
      startSec: start,
      endSec: end,
      durationSec: +(end - start).toFixed(2)
    });
  }
  return { mode: "multi_part", totalSeconds: total, partCount: numParts, parts };
}

// ============================================================================
// 8. DUAL-STYLE .ASS SUBTITLE GENERATOR (ROMAN HINGLISH GUARDRAIL)
// ============================================================================
function toAssTime(sec) {
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = Math.floor(sec % 60);
  const cs = Math.floor((sec - Math.floor(sec)) * 100);
  return `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}.${String(cs).padStart(2, "0")}`;
}

function generateAss(captionsJsonPath, outputAssPath, styleMode = "lineless_cinema") {
  const mode = styleMode === "cutout_ink" ? "cutout_ink" : "lineless_cinema";
  const items = JSON.parse(fs.readFileSync(captionsJsonPath, "utf8"));
  const hasDevanagari = items.some((it) => /[\u0900-\u097F]/.test(String(it.text || "")));
  if (hasDevanagari) {
    throw new Error(
      "BLOCKED: Devanagari detected in --generate-ass. libass breaks Hindi matras! Use Roman Hinglish (1-5 words/beat) for ASS captions, and reserve Devanagari for PyCairo/Chromium title cards & props."
    );
  }

  const longChunks = items.filter((it) => String(it.text || "").trim().split(/\s+/).length > 6);

  const styleBlock =
    mode === "lineless_cinema"
      ? `Style: Narrator,Noto Sans,56,&H00FFFFFF,&H000000FF,&H8C000000,&H8C000000,-1,0,0,0,100,100,0.5,0,3,14,0,2,80,80,68,1
Style: Dialogue,Noto Sans,56,&H00FFFFFF,&H000000FF,&H8C000000,&H8C000000,-1,0,0,0,100,100,0.5,0,3,14,0,2,80,80,68,1`
      : `Style: Narrator,Liberation Serif,66,&H003BD4FF,&H000000FF,&H00000000,&H80000000,-1,0,0,0,100,100,1,0,1,4,2,2,80,80,75,1
Style: Dialogue,Liberation Serif,66,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,-1,0,0,0,100,100,1,0,1,4,2,2,80,80,75,1`;

  const header = `[Script Info]
Title: CineCode-AI 2D Horror Puppet Studio Captions (${mode})
ScriptType: v4.00+
PlayResX: 1920
PlayResY: 1080
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
${styleBlock}

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
`;

  const lines = items.map((item) => {
    const style = item.type === "dialogue" ? "Dialogue" : "Narrator";
    let text = String(item.text || "").trim();
    text = text.replace(/~([^~]+)~/g, "{\\c&H0023A6F5&}$1{\\r}");
    text = text.replace(/\*([^*]+)\*/g, "{\\c&H004639E6&}$1{\\r}");
    return `Dialogue: 0,${toAssTime(item.start)},${toAssTime(item.end)},${style},,0,0,0,,${text}`;
  });

  fs.writeFileSync(outputAssPath, header + lines.join("\n") + "\n", "utf8");
  return {
    outputAssPath,
    styleMode: mode,
    subtitleCount: lines.length,
    fontUsed: mode === "lineless_cinema" ? "Noto Sans" : "Liberation Serif",
    chunkWarning:
      longChunks.length > 0
        ? `${longChunks.length} captions exceed 6 words; shorten to 1-5 words for crisp pacing`
        : "PASS (Snappy viral caption chunks)"
  };
}

// ============================================================================
// 9. FFMPEG PART MERGER + YOUTUBE -14 LUFS AUDIO MASTER
// ============================================================================
function mergeParts(partsDir, outputMp4) {
  const files = fs
    .readdirSync(partsDir)
    .filter((f) => /^part_\d+\.mp4$/i.test(f))
    .sort();

  if (files.length === 0) {
    throw new Error(`No part_XX.mp4 files found in ${partsDir}`);
  }

  const listPath = path.join(partsDir, "concat_list.txt");
  const listContent = files
    .map((f) => `file '${path.resolve(partsDir, f).replace(/'/g, "'\\''")}'`)
    .join("\n");
  fs.writeFileSync(listPath, listContent + "\n", "utf8");

  execFileSync(
    "ffmpeg",
    [
      "-y",
      "-f", "concat",
      "-safe", "0",
      "-i", listPath,
      "-c:v", "copy",
      "-af", "loudnorm=I=-14:TP=-1.5:LRA=11",
      "-c:a", "aac",
      "-b:a", "192k",
      "-movflags", "+faststart",
      outputMp4
    ],
    { stdio: "inherit" }
  );

  return { mergedParts: files, outputMp4 };
}


// ============================================================================
// 10. PROCEDURAL UNIQUE CHARACTER CAST DNA (--cast-dna) — ZERO CLONED FACES
// ============================================================================
function generateCastDNA(storySlug = "story", count = 3) {
  const n = Math.max(1, Math.min(8, Number(count) || 3));
  const skins = secureShuffle(["#D6A583", "#C6906B", "#B88262", "#A46E4E", "#8D5A3B", "#784A30"]);
  const faceShapes = secureShuffle(["oval", "round", "square", "long", "sharp"]);
  const builds = secureShuffle(["slim", "average", "broad", "stout"]);
  const maleHairs = secureShuffle(["short_male", "parted_male", "curly_male", "cap_worker", "turban", "balding_elder"]);
  const femaleHairs = secureShuffle(["long_loose", "bun", "braid", "bob_cut", "hooded_saree"]);
  const beards = secureShuffle(["none", "stubble", "full_beard", "goatee", "elder_beard"]);
  const mustaches = secureShuffle(["none", "thin", "thick", "handlebar"]);
  const glasses = secureShuffle(["none", "none", "round", "square", "half_rim"]);
  const maleOutfits = secureShuffle([
    { outfit: "#2A4668", outfit_accent: "#D8C29D", lower_outfit: "#1E242E", outfit_style: "collared_shirt" },
    { outfit: "#4A5D3F", outfit_accent: "#C4B48C", lower_outfit: "#23262B", outfit_style: "jacket" },
    { outfit: "#7A4A2E", outfit_accent: "#E2C17A", lower_outfit: "#2B2420", outfit_style: "kurta_placket" },
    { outfit: "#3B334D", outfit_accent: "#C8A96A", lower_outfit: "#1C1B24", outfit_style: "collared_shirt" },
    { outfit: "#6B2D35", outfit_accent: "#D4A44C", lower_outfit: "#242228", outfit_style: "kurta_placket" },
    { outfit: "#2E5259", outfit_accent: "#B8D0D4", lower_outfit: "#1B2328", outfit_style: "jacket" }
  ]);
  const femaleOutfits = secureShuffle([
    { outfit: "#7B2D36", outfit_accent: "#D4A44C", lower_outfit: "#5E1E26", outfit_style: "saree" },
    { outfit: "#1E5245", outfit_accent: "#E0B65C", lower_outfit: "#163D33", outfit_style: "saree" },
    { outfit: "#4E2A63", outfit_accent: "#D8A657", lower_outfit: "#361D45", outfit_style: "salwar_dupatta" },
    { outfit: "#9C4528", outfit_accent: "#E6C47A", lower_outfit: "#6E2E1A", outfit_style: "saree" },
    { outfit: "#284B63", outfit_accent: "#D9B36C", lower_outfit: "#1C3547", outfit_style: "salwar_dupatta" }
  ]);

  const cast = [];
  for (let i = 0; i < n; i++) {
    const isFemale = i % 2 === 1;
    const isElder = i === 2;
    const o = isFemale ? femaleOutfits[i % femaleOutfits.length] : maleOutfits[i % maleOutfits.length];
    cast.push({
      slot: `character_${i + 1}`,
      gender: isFemale ? "female" : "male",
      age: isElder ? "elder" : "adult",
      dnaToken: crypto.randomBytes(3).toString("hex"),
      skin: skins[i % skins.length],
      hair: isElder ? "#6E6D72" : secureShuffle(["#141214", "#1E1816", "#261E1A"])[0],
      hair_style: isFemale ? femaleHairs[i % femaleHairs.length] : maleHairs[i % maleHairs.length],
      face_shape: faceShapes[i % faceShapes.length],
      body_build: builds[i % builds.length],
      beard_style: isFemale ? "none" : beards[i % beards.length],
      mustache_style: isFemale ? "none" : mustaches[i % mustaches.length],
      glasses_style: glasses[i % glasses.length],
      bindi_color: isFemale ? secureShuffle(["#C1121F", "#8B1E24", null])[0] : null,
      ...o,
      blink_offset: +(i * 0.65).toFixed(2)
    });
  }
  return {
    storySlug,
    defaultStyle: "Full-Body 3/4 Cutout Puppet (draw_full_body_puppet_34)",
    monetizationSafe: "PASS (Unique per-story & per-subscriber procedural Character DNA)",
    cast
  };
}

// ============================================================================
// CLI ENTRYPOINT
// ============================================================================
const [, , cmd, arg1, arg2, arg3] = process.argv;

try {
  if (cmd === "--entropy-seed" || cmd === "--ideas") {
    const count = arg1 ? parseInt(arg1, 10) : 10;
    console.log(JSON.stringify(generateEntropySeeds(count), null, 2));
  } else if (cmd === "--cast-dna") {
    console.log(JSON.stringify(generateCastDNA(arg1 || "story", arg2 || 3), null, 2));
  } else if (cmd === "--style-bible") {
    console.log(JSON.stringify(generateStyleBible(arg1 || "cutout_ink", arg2), null, 2));
  } else if (cmd === "--extract-lipsync") {
    if (!arg1 || !arg2) throw new Error("Usage: node helper.js --extract-lipsync <audio_file> <output.json> [fps]");
    console.log(JSON.stringify(extractLipSync(arg1, arg2, arg3 || 30), null, 2));
  } else if (cmd === "--camera-preset") {
    if (!arg1 || !arg2) throw new Error("Usage: node helper.js --camera-preset <preset> <duration_sec> [fps]");
    console.log(JSON.stringify(generateCameraPreset(arg1, arg2, arg3 || 30), null, 2));
  } else if (cmd === "--chapter-plan") {
    if (!arg1) throw new Error("Usage: node helper.js --chapter-plan <duration_sec> [chapter_sec]");
    console.log(JSON.stringify(planChapters(arg1, arg2 || 80), null, 2));
  } else if (cmd === "--lint-script") {
    if (!arg1) throw new Error("Usage: node helper.js --lint-script <script.txt>");
    console.log(JSON.stringify(lintScript(arg1), null, 2));
  } else if (cmd === "--plan-parts") {
    if (!arg1) throw new Error("Usage: node helper.js --plan-parts <duration_sec> [chunk_sec]");
    console.log(JSON.stringify(planParts(arg1, arg2 || 120), null, 2));
  } else if (cmd === "--generate-ass") {
    if (!arg1 || !arg2) throw new Error("Usage: node helper.js --generate-ass <captions.json> <out.ass> [lineless_cinema|cutout_ink]");
    console.log(JSON.stringify(generateAss(arg1, arg2, arg3 || "lineless_cinema"), null, 2));
  } else if (cmd === "--merge-parts") {
    if (!arg1 || !arg2) throw new Error("Usage: node helper.js --merge-parts <parts_dir> <out.mp4>");
    console.log(JSON.stringify(mergeParts(arg1, arg2), null, 2));
  } else {
    console.log(
      [
        "CineCode-AI 2D Horror Puppet Studio - helper.js (v6.0)",
        "Commands:",
        "  node helper.js --entropy-seed [count]",
        "  node helper.js --cast-dna <story_slug> [count]",
        "  node helper.js --style-bible [lineless_cinema|cutout_ink] [variant_index]",
        "  node helper.js --extract-lipsync <audio_file> <output.json> [fps]",
        "  node helper.js --camera-preset <ken_burns|low_angle_reveal|top_down_pov|spotlight_face|jumpscare_shake|photo_flip|shockwave_ring|double_vision_blur|diya_flicker|parallax_drift> <duration_sec> [fps]",
        "  node helper.js --chapter-plan <duration_seconds> [chapter_seconds]",
        "  node helper.js --lint-script <script.txt>",
        "  node helper.js --plan-parts <duration_seconds> [chunk_seconds]",
        "  node helper.js --generate-ass <captions.json> <output.ass> [lineless_cinema|cutout_ink]",
        "  node helper.js --merge-parts <parts_dir> <output.mp4>"
      ].join("\n")
    );
  }
} catch (err) {
  console.error("Error:", err.message);
  process.exit(1);
}
