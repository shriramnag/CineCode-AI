---
name: mahapauranik-flow-studio
description: "@MahaPauranik 3D Mythological CGI Studio powered by Google Flow (Omni 1.1 Flash 360p credit-saver), hybrid KikiVoice.ai narration + dialogue lip-sync, auto-retry, checkpoint/resume, minimal-cut FFmpeg editing, and deity mantra/BGM mapping."
---

# `@MahaPauranik` 3D Google Flow Studio (`mahapauranik-flow-studio`)

यह प्लगइन और स्किल भारतीय पौराणिक कथाओं (`@MahaPauranik`) के लिए **शुरुआत से अंत तक सिनेमाई वीडियो निर्माण** करता है — `4GB RAM / 64GB` मोबाइल और कम `Google Flow` क्रेडिट खर्च को ध्यान में रखकर।

## ७ मूल मास्टर संदर्भ (`references/`)
1. `references/01-topic-finder.md` — `10` अनसुने व भव्य पौराणिक विषय खोजने का मास्टर प्रॉम्प्ट।
2. `references/02-hindi-script-master.md` — `7`-भाग भावनात्मक, शुद्ध देवनागरी, ह्यूमन-टच हिंदी स्क्रिप्ट राइटर (संख्याएँ शब्दों में)।
3. `references/03-3d-cgi-10s-beats-master.md` — `Unreal Engine 5` 3D CGI, फिक्स रंग-कोड (`#26292C`, `#C59B43`, `#E6B85C`, `#FF6B1A`, `#E6DDD0`, `#2C333B`, `#1C2621`) और कंसिस्टेंसी बाइबिल।
4. `references/04-bgm-mantra-sfx-master.md` — देवता के अनुसार शुद्ध मंत्र और `5` म्यूज़िकल मूड्स + `AI` म्यूज़िक प्रॉम्प्ट।
5. `references/05-all-in-one-production-master.md` — एक साथ पूरा प्रोडक्शन पैकेज।
6. `references/06-character-sheet-master.md` — `16:9` तीन-पैनल (`Front / Back / Chest-Up`) भारतीय पौराणिक कैरेक्टर रेफरेंस शीट जनरेटर।
7. `references/07-tts-emotion-tags-master.md` — `CineCode-AI / KikiVoice.ai` के लिए भावनात्मक व डिलीवरी `TTS` टैगिंग फ़ॉर्मेटर।

## अनिवार्य `Google Flow` एजेंट नियम
1. **हमेशा `360p` क्रेडिट-सेवर लॉक:** डिफ़ॉल्ट मॉडल `Omni 1.1 Flash`, रिज़ॉल्यूशन `360p`, क्लिप लंबाई `10s` (`7` क्रेडिट/क्लिप — `720p` से आधे से भी कम)। हर बैच से पहले `dry_run=true` और `max_credits` सीमा जांचें।
2. **अवधि चुनने के प्रीसेट:**
   - `short_60s` (`9:16`, `6` क्लिप, `42` क्रेडिट)
   - `5m` (`16:9`, `30` क्लिप, `210` क्रेडिट)
   - `10m` (`16:9`, `60` क्लिप, `420` क्रेडिट)
   - `15m` (`16:9`, `90` क्लिप, `630` क्रेडिट)
   - `20m` (`16:9`, `120` क्लिप, `840` क्रेडिट)
   - `30m` (`16:9`, `180` क्लिप, `1,260` क्रेडिट)
3. **साफ़ व बिना वॉटरमार्क फ़्रेम:** हर प्रॉम्प्ट में `clean frame, zero visible corner watermark, zero subtitles, zero random text, zero UI overlays, zero promo end-cards` शामिल रखें। *(नोट: Google का अदृश्य `SynthID` सुरक्षा निशान हटाने की कोशिश न करें।)*
4. **कंसिस्टेंसी व हीरो-ओनली अवतार लॉक:**
   - यूज़र का सहेजा हुआ `Google Flow Avatar` **केवल `Hero` भूमिका** पर लगाएँ (`attach_hero_avatar=true`) — खलनायक, ऋषि, देव या सहायक पात्रों पर कभी नहीं।
   - `Character Bible`, `Environment Bible` और `Color Palette` हर `10s` बीट में वही दोहराएँ।
   - लगातार सीन जोड़ने के लिए `references` (अधिकतम `3`) और `flow_chain_scene` से पिछली क्लिप का आखिरी फ़्रेम इस्तेमाल करें।
5. **अलग-अलग कैमरा एंगल रोटेशन:** दो लगातार बीट्स में एक ही कैमरा एंगल न रखें (Wide Establishing → Low-Angle Tracking → Medium Heroic → Over-the-Shoulder → Dramatic Close-Up → Aerial Crane Drop → Side Silhouette Truck → Tension Push-In)।
6. **क्रमबद्ध (`1-by-1`) जनरेशन व चेकपॉइंट रिज़्यूम:** सभी प्रॉम्प्ट एक साथ न फेंकें; `001_scene.mp4`, `002_scene.mp4` क्रम में चलाएँ और हर क्लिप के बाद `checkpoint.json` अपडेट करें ताकि इंटरनेट कटने पर क्रेडिट बर्बाद न हों।
7. **ऑटो-रिट्राई (`max_retries=3`):**
   - ट्रैफ़िक/`429`/नेटवर्क एरर पर कुछ सेकंड रुककर दोबारा कोशिश करें।
   - प्रॉम्प्ट पॉलिसी एरर पर `sanitize_prompt_pg13()` से हिंसक शब्द हटाकर `PG-13` सिनेमाई भाषा में फिर से चलाएँ।
8. **हाइब्रिड वॉइस + लिप-सिंक नियम (`KikiVoice.ai` + `Flow`):**
   - **नेरेशन (`सूत्रधार` — ऑफ़-स्क्रीन):** `Flow` प्रॉम्प्ट मूक (केवल विज़ुअल, `zero BGM/SFX/speech`) रखें और एडिटिंग में **`Shriram` की क्लोन आवाज़ (`KikiVoice.ai`)** जोड़ें।
   - **पात्र संवाद (`Dialogue` — ऑन-स्क्रीन):**
     - *डिफ़ॉल्ट (सबसे स्थिर व तेज़):* `dialogue_flow_native` — संवाद शुद्ध देवनागरी कोट्स में `Google Flow` प्रॉम्प्ट के भीतर दें (`zero BGM/SFX`) ताकि 3D मुंह अपने-आप सिंक हो।
     - *क्लोन आवाज़ लिप-सिंक विकल्प:* `dialogue_kikivoice_lipsync` — `KikiVoice.ai` की संवाद क्लिप और `Flow` वीडियो को मुफ़्त `Hugging Face` (`Wav2Lip`/`LatentSync`) API से गुज़ारें; API बिज़ी होने पर साफ़ वाइड/बैक-एंगल कट पर सुरक्षित फ़ॉलबैक करें।
9. **मिनिमल-कट प्रोफ़ेशनल `FFmpeg` एडिटिंग:**
   - हर `10s` क्लिप को बिना झटके वाले छोटे कट लगाए पूरा रखें।
   - केवल सीन बदलने पर स्मूथ `xfade` (`0.45s`) और लोकल मुफ़्त अपस्केल (`360p` → `1080x1920` या `1920x1080`) + हल्का शार्पन व स्वर्णिम पौराणिक कलर ग्रेडिंग लगाएँ।
   - वीडियो फ़्रेम पर **कोई सबटाइटल न लिखें**।
   - ऑडियो डकिंग से `KikiVoice.ai` नेरेशन/संवाद साफ़ आगे और मंत्र/`BGM` (`-16dB`) पीछे रखें।
10. **केवल शुद्ध देवनागरी हिंदी:** स्क्रिप्ट में एक भी अंग्रेजी शब्द या अंक (`0–9`) न रखें — सभी गिनती शब्दों में लिखें।

## ६ प्रोफ़ेशनल अपग्रेड (चालू)
1. **हर पात्र की अलग वॉइस प्रोफ़ाइल (`VOICE_PROFILES`):** `narrator`, `hero`, `villain`, `deity`, `sage`, `female_divine`।
2. **असली `sidechaincompress` डकिंग व `-14 LUFS` नॉर्मलाइज़ेशन:** `YouTube` मानक के अनुसार आवाज़ आगे, `BGM` और मंत्र अपने-आप दबते/उभरते हैं।
3. **डायलॉग टाइम-फ़िट (`--fit-vo`):** `atempo` `0.90x–1.10x` के भीतर सुरक्षित फिटिंग।
4. **हाइब्रिड हुक `720p` (`--hook-720p`):** केवल पहले `10s` हुक को `720p` (`+8` क्रेडिट), बाकी पूरी वीडियो `360p` में।
5. **ऑटो `YouTube Chapters`:** `5m`–`30m` वीडियो में `00:00` से शुरू होने वाले `7` अध्याय अपने-आप बनते हैं।
6. **अपलोड से पहले ऑटो `QA` (`--qa` / `qa`):** ब्लैक फ़्रेम डिटेक्शन, ऑडियो/वीडियो स्ट्रीम जांच और `flash_check.py`।
