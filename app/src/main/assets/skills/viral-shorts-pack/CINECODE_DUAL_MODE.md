# Viral Shorts Pack — CineCode-AI Dual-Mode Guide (`Offline/Free` + `Paid/Cloud`)

> मूल श्रेय: **The AI Learning** (`https://theailearning.in`, `@theailearning`) — पूरा लाइसेंस `CREDITS.txt` में सुरक्षित है।
> फ़ॉन्ट्स (`Mukta`, `Rozha One`, `Kalam`): `SIL Open Font License` (`assets/fonts/`).
> नक्शा (`assets/map/world.json`): `Natural Earth` (India POV संस्करण, Public Domain)।
> हल्का पैकेज: भारी डेमो `SAMPLES/*.mp4` (`18.11 MB`) और `assets/relief/*.jpg` (`5.41 MB`) `APK` से बाहर रखे गए हैं ताकि `4 GB RAM` फ़ोन स्मूथ रहे।

## दोनों मोड (`cinecode_viral_shorts/viral_shorts_adapter.py`)

1. **`offline_free` (100% मुफ़्त / लोकल Android व Termux):**
   - आवाज़: यूज़र की रिकॉर्डिंग (`KikiVoice` सैंपल), `Android HD Hindi TTS`, फ़्री `Gemini TTS` (यदि अपनी कुंजी हो), या वैकल्पिक `edge-tts`
   - विज़ुअल: `Natural Earth` India POV मैप + `Wikimedia Commons` (`photos.mjs`) + `archive.org` पब्लिक डोमेन क्लिप्स (`clips.mjs`) + प्रोसीजरल `SFX` (`sfx.mjs`) + `Flow` / `Kaggle T4`
   - रेंडरर: Android पर `FFmpeg`, डेस्कटॉप पर `node engine/cli.mjs`

2. **`paid_cloud` (केवल यूज़र की अपनी पेड/क्लाउड API कुंजी से — ऑप्ट-इन):**
   - आवाज़: `ELEVENLABS_API_KEY`, `OPENAI_API_KEY`, या `GOOGLE_TTS_API_KEY` (एनवायरनमेंट / `Settings` से; कोई हार्डकोडेड कुंजी नहीं)
   - विज़ुअल: `RUNWAY_API_KEY`, `KLING_API_KEY`, या `FAL_KEY`
   - **ऑटो-फ़ॉलबैक:** यदि कुंजी खाली हो या कोटा/नेटवर्क फेल हो, तो तुरंत बिना रुके **`offline_free`** पर स्विच हो जाता है!

## डिफ़ॉल्ट वीडियो नियम
- फ़ॉर्मैट: **`9:16` (`1080x1920`)** Shorts
- सबटाइटल: **`burn_subtitles = False` (बंद)** — फ़्रेम साफ़ रहते हैं; चाहें तो ऑप्ट-इन चालू करें।
