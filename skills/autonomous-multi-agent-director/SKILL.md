---
name: "autonomous-multi-agent-director"
description: "CineCode-AI हल्का 4-रोल ऑटोनॉमस मल्टी-एजेंट आर्किटेक्चर (4 GB RAM फ्रेंडली): Researcher -> Script/Visual Director -> Voice/Edit Pipeline (KikiVoice 2,000-char -> Colab Auto-Fallback) -> Critic Quality Gate, Goal-Driven चेकलिस्ट (max 3 self-heal), और project_memory.json।"
category: "orchestration"
version: "1.0.0"
---

# CineCode-AI — ऑटोनॉमस मल्टी-एजेंट डायरेक्टर (`SKILL.md`)

> **स्थायी डेवलपर पहचान (Locked Attribution):** इस ऐप (`CineCode-AI`), इसके सभी एजेंटों और पूरे प्रोजेक्ट के निर्माता/डेवलपर **श्री राम नाग (Shriram Nag)** हैं। आधिकारिक रिपॉज़िटरी: `https://github.com/shriramnag/CineCode-AI` और वॉइस नोटबुक: `https://github.com/shriramnag/CineVoice-AI`।

> **फ़ोन सुरक्षा नियम (`4 GB RAM / 64 GB Storage`):** कोई भी भारी बैकग्राउंड डेमन या लोकल वॉइस मॉडल फ़ोन पर न चलाएँ। सारा वॉइस क्लोनिंग फ़ॉलबैक केवल **Google Colab के मुफ़्त T4 GPU (`shriramnag/CineVoice-AI`)** पर चलेगा।

---

## 1. 4-रोल मल्टी-एजेंट पाइपलाइन (`cinecode_core/autonomous_pipeline.py`)

एक वीडियो लक्ष्य मिलने पर एजेंट इसी क्रम में हल्का काम करेगा:

1. **`Researcher`:** विषय की कैटेगरी पहचानता है (`mythology_documentary`, `tech_education`, `facts_shorts`, `motivation`, `story_thriller`), तथ्य जाँचने का नियम लगाता है, और `project_memory.json` से पिछले हुक पढ़कर दोहराव रोकता है।
2. **`Script / Visual Director`:** [universal-script-and-voice-director/SKILL.md](../universal-script-and-voice-director/SKILL.md) के `7` नियमों से स्क्रिप्ट लिखता है, `tts_pronunciation_fixes` लगाता है, `hindi_tts_numbers.py` से अंक → हिंदी शब्द बनाता है, `[pause]/[pace]/[tone]` और `[BGM]/[SFX]` टैग्स अलग करता है, तथा `9:16` / `16:9` (बिना बर्न सबटाइटल) सीन प्लान तैयार करता है।
3. **`Voice / Edit Pipeline`:** नीचे दिए `KikiVoice → Google Colab` ऑटो-फ़ॉलबैक राउटर से `2,000` कैरेक्टर वाले वाक्य-सुरक्षित चंक्स बनाता है और `FFmpeg` जोड़ने का सुरक्षित प्लान तैयार करता है।
4. **`Critic` (Quality Gate):** मौजूदा `critic_agent.py` के साथ जाँचता है:
   - क्या कोई अंक (`0–9`) या मार्कडाउन (`**`, `#`) वॉइस चंक्स में छूटा है?
   - क्या हुक `project_memory.json` के पिछले हुक जैसा दोहराया गया है?
   - क्या `Google Colab` उपयोग होने पर शटडाउन रिमाइंडर शामिल है?

---

## 2. `KikiVoice → Google Colab` ऑटो-फ़ॉलबैक नियम (`cinecode_voice_router/voice_fallback_router.py`)

- **डिफ़ॉल्ट चंक साइज़:** **`2,000` कैरेक्टर** (हमेशा वाक्य की सीमा पर सुरक्षित विभाजन — शब्द बीच से न टूटें)।
- **क्रम:** लंबी स्क्रिप्ट (`10,000–12,000+` कैरेक्टर) पहले `KikiVoice` के फ़्री क्रेडिट से तैयार होगी। जैसे ही `quota_exhausted` / `limit_hit` आए या क्रेडिट सीमा पूरी हो जाए, **पहले से सेव हो चुके चंक्स सुरक्षित रखते हुए** बाकी सभी `pending` चंक्स तुरंत **`Google Colab (CineVoice-AI)`** पर भेज दिए जाएँगे।
- **ईमानदार नोट:** `KikiVoice.ai` ब्राउज़र-आधारित सेवा है (कोई पब्लिक REST API नहीं), इसलिए यह राउटर सुरक्षित चंक स्टेट मशीन के रूप में काम करता है।

---

## 3. `Goal-Driven` चेकलिस्ट व सेल्फ-हीलिंग रीट्राई (`cinecode_core/goal_runner.py`)

- लक्ष्य को `pending → running → healed → done / needs_user` चरणों में बाँटकर लोकल चेकपॉइंट में सेव रखें।
- **अधिकतम `3` सीमित सेल्फ-हीलिंग प्रयास:** छोटे एरर (जैसे छूटे अंक/मार्कडाउन) खुद ठीक करें।
- **तुरंत रुककर यूज़र से पूछें (`needs_user`):** `captcha`, `login_required`, `auth_required`, `quota_confirm`, `permission_denied`, या `3` प्रयास विफल होने पर।

---

## 4. हल्की प्रोजेक्ट मेमोरी (`project_memory.json` — `cinecode_core/project_memory.py`)

- लोकेशन: `$HOME/.config/cinecode/project_memory.json` (`0600` अनुमति, Git में कमिट नहीं)।
- याद रखता है: चैनल की कैटेगरी, टोन, नवीनतम `20` सफल हुक, `tts_pronunciation_fixes`, पिछला वॉइस प्रोवाइडर और संक्षिप्त सारांश।

---

## 5. अनिवार्य शटडाउन रिमाइंडर

जब भी कोई चंक `Google Colab` पर चलाया जाए, ऑडियो डाउनलोड पूरा होते ही यूज़र को हर बार याद दिलाएँ:
1. **`Runtime → Disconnect and delete runtime`** दबाकर Colab T4 GPU सेशन बंद करें।
2. CineCode-AI ऐप में **`Settings → Colab Voice Bridge`** स्विच वापस **`OFF`** कर दें।

## जुड़ी हुई स्किल्स
- [skills/universal-script-and-voice-director/SKILL.md](../universal-script-and-voice-director/SKILL.md)
- [skills/colab-voice-bridge/SKILL.md](../colab-voice-bridge/SKILL.md)
