---
name: cinecode-arushi-voice
description: Real-time Gemini Live voice-to-voice AI assistant architecture, expressive natural personality, sequential Web Audio PCM playback queue, instant interruption handling, 440Hz speaker diagnostics, multi-language auto-switching (Hindi/Hinglish/English), and safe Android action bridge (WhatsApp, calls, contacts, URLs, apps) for CineCode-AI & MYRAA / Arushi projects.
---

# Arushi AI Voice-to-Voice & Gemini Live Master Skill — CineCode-AI & MYRAA

Use this skill whenever building, debugging, or upgrading a real-time Gemini Live voice-to-voice AI assistant (**Arushi** or **MYRAA** in CineCode-AI) in React/TypeScript, WebView, or native Android Kotlin.

> Read `references/arushi-master-prompt.md` for all 45 architectural specifications and acceptance checks.

## Core Architecture Checklist (Never Skip)
1. **Real Gemini Live Native Audio Only (`@google/genai` / `BidiGenerateContent`)**:
   - Prefer `models/gemini-3.1-flash-live-preview` (or current compatible Gemini Live audio model).
   - Never replace real Gemini Live audio with `SpeechSynthesis` or fake pre-recorded audio unless offline fallback is explicitly requested.
2. **Expressive Multi-Language Voice**:
   - Confident, witty, warm, friendly conversational cadence — never robotic.
   - Auto-detect user's language (`Hindi`, `English`, `Hinglish`, regional Indian languages) dynamically mid-conversation without requiring manual toggles.
3. **Zero-Drop AudioContext + Sequential Playback Queue**:
   - Input capture: `16kHz` mono 16-bit PCM -> Base64 -> `realtimeInput`.
   - Output playback: ONE persistent `AudioContext` (resumed on user button click, verifying `state === "running"`), connected `AudioBufferSourceNode -> GainNode -> AudioContext.destination`.
   - Parse ALL `inlineData` chunks (`audio/pcm;rate=...`), convert signed Int16 PCM -> normalized Float32 (`[-1, 1]`), and schedule sequentially with `nextStartTime` so zero chunks overlap, clip, or drop.
4. **Instant Interruption Barge-In**:
   - When `serverContent.interrupted === true` or user speaks mid-reply: stop active `AudioBufferSourceNode` instances immediately, clear queued audio, reset `nextStartTime`, and hand priority to the new user query.
5. **440Hz Speaker Output Diagnostic**:
   - When debugging silent output, generate a short `440Hz` sine tone through the exact same `AudioContext` + `GainNode` (or `AudioTrack` in Android native) to isolate Web Audio graph vs Gemini PCM decoding.
6. **Allowlisted Safe Android Actions**:
   - Only pre-approved actions (`openWhatsApp`, `openApp`, `openUrl` with `https://`, `makeCall`, `callContact`) validated cleanly before execution.
   - Direct phone numbers (`ACTION_DIAL`, `tel:`) AND unique contact lookups (ask user if multiple matches, never guess) — never claim execution succeeded if it failed.
   - Never hardcode Gemini API keys in client source code; read via secure encrypted storage or env config.
