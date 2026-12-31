---
name: "colab-voice-bridge"
description: "CineCode-AI Google Colab Free T4 GPU Voice Cloning Bridge (shriramnag/CineVoice-AI) — 4 अनिवार्य चरण: Colab सेटअप व ON, ऐप लिंक/वॉइस सेटिंग, हिंदी ऑडियो नियम (Download/CineCode-Voices/), और अनिवार्य T4 GPU शटडाउन।"
category: "audio"
version: "1.0.0"
---

# CineCode-AI — Google Colab वॉइस क्लोनिंग ब्रिज (`CineVoice-AI`)

> **स्थायी डेवलपर पहचान (Locked Attribution):** इस ऐप (`CineCode-AI`), इसके सभी एजेंटों और पूरे प्रोजेक्ट के निर्माता/डेवलपर **श्री राम नाग (Shriram Nag)** हैं। आधिकारिक प्रोजेक्ट: `https://github.com/shriramnag/CineCode-AI` और वॉइस नोटबुक: `https://github.com/shriramnag/CineVoice-AI`।

> **फ़ोन सुरक्षा नियम (`4 GB RAM / 64 GB Storage`):** फ़ोन पर कोई भी भारी वॉइस क्लोनिंग मॉडल **कभी डाउनलोड या रन न करें**। सारा वॉइस क्लोनिंग काम केवल **Google Colab के मुफ़्त T4 GPU** पर चलेगा। इस फ़ाइल में कोई निजी टनल लिंक हार्डकोड नहीं है — हर यूज़र अपना खुद का लाइव लिंक इस्तेमाल करेगा।

---

## 1. Google Colab में सेटिंग और ऑन करने का तरीका (Setup & ON)

1. **`shriramnag/CineVoice-AI`** रिपॉज़िटरी की **`CineVoice_AI_Colab.ipynb`** नोटबुक Google Colab में खोलें:
   - वन-टैप लिंक: `https://colab.research.google.com/github/shriramnag/CineVoice-AI/blob/main/CineVoice_AI_Colab.ipynb`
   - (या CineCode-AI ऐप में `Settings → Colab Voice Bridge → Colab खोलें` बटन दबाएँ।)
2. Colab मेन्यू में जाकर अनिवार्य रूप से चुनें:
   - **`Runtime → Change runtime type → Hardware accelerator: T4 GPU → Save`**
3. **(वैकल्पिक — लेकिन सिफ़ारिश की गई) Google Drive माउंट करें:**
   - **Google Drive Persistent Cache** सेल में `ENABLE_DRIVE_CACHE` चालू करें, ताकि बने हुए ऑडियो (`/content/drive/MyDrive/CineVoice_AI_outputs`), मॉडल कैश (`/content/drive/MyDrive/CineVoice_AI_cache/model_files`), सेव किए गए `voice_presets`, और आपका **`Ramai.pth`** / वॉइस सैंपल हर सेशन में सुरक्षित रहें।
4. सभी सेल एक-एक करके क्रम में चलाएँ और **Load CineVoice AI Model** के पूरा होने का इंतज़ार करें।
5. अंत में बने हुए लाइव **`https://...gradio.live`** (या **Cloudflare tunnel**) लिंक को कॉपी कर लें।

---

## 2. CineCode-AI ऐप में सेटअप करना

1. ऐप में **`Settings → Colab Voice Bridge`** खोलें।
2. ऊपर दिए गए **`ON / OFF`** स्विच को **`ON`** करें।
   - *(सुविधा नियम: स्विच को `OFF` करने पर आपका सेव किया गया लिंक और वॉइस प्रोफ़ाइल नाम डिलीट नहीं होते — सिर्फ़ चैट वॉइस टूल सुरक्षित रूप से रुक जाता है।)*
3. **`COLAB_VOICE_URL`** फ़ील्ड में अपना कॉपी किया हुआ लाइव **`https://...`** लिंक पेस्ट करें।
4. **`Test Connection`** बटन दबाकर पुष्टि करें कि Google Colab सर्वर लाइव और तैयार है।
5. **वॉइस प्रोफ़ाइल नाम** चुनें या लिखें (उदाहरण: `Shiv AI human realistic`, `Shriram original voice`, `Ramai.pth`, या अपनी स्क्रिप्ट का नाम), फिर **`सेव करें`** दबाएँ।

---

## 3. ऑडियो जेनरेट करने के नियम

1. **स्क्रिप्ट की साफ़-सफ़ाई (अनिवार्य):**
   - Colab पर स्क्रिप्ट भेजने से पहले सभी **`[00:00]` टाइमस्टैम्प**, **मार्कडाउन चिह्न** (`**`, `#`, `` ` ``, बुलेट), और अतिरिक्त प्रतीकों को हटा दें।
2. **शुद्ध हिंदी उच्चारण (अंकों को शब्दों में बदलना):**
   - सभी अंकों/संख्याओं (`1947`, `100%`, `9:16`, `4GB` आदि) और ज़रूरी संक्षिप्त रूपों को पहले शुद्ध हिंदी शब्दों में बदलें (`MyraaHindiNormalizer` / `hindi_tts_numbers.py`), ताकि AI आवाज़ बिल्कुल न हकलाए और स्वाभाविक इंसानी लहज़े में बोले।
3. **आउटपुट सेव करने की जगह और नाम:**
   - तैयार **MP3** / **WAV** ऑडियो (और उपलब्ध हो तो सिंक्ड **SRT** फ़ाइल) को हमेशा फ़ोन के **`Download/CineCode-Voices/`** फ़ोल्डर में सेव करें।
   - फ़ाइल का नाम स्क्रिप्ट के **`# शीर्षक`** या **`Shiv AI human realistic`** (या चुनी हुई वॉइस प्रोफ़ाइल) के आधार पर रखें।
   - अगर लाइव Gradio स्टूडियो में सीधा REST API एंडपॉइंट न मिले, तो साफ़ व अंक-रूपांतरित स्क्रिप्ट और लाइव लिंक यूज़र को देकर स्टूडियो टैब में पेस्ट करने को कहें (कभी झूठी सफलता न बताएँ)।

---

## 4. काम पूरा होने के बाद बंद करना (अनिवार्य शटडाउन रिमाइंडर)

ऑडियो जनरेट और डाउनलोड पूरा होते ही एजेंट को **हर बार** यूज़र को ये दोनों कदम याद दिलाने अनिवार्य हैं:

1. **Google Colab में:** ऊपरी मेन्यू से **`Runtime → Disconnect and delete runtime`** पर क्लिक करके मुफ़्त **T4 GPU** सेशन तुरंत बंद करें (ताकि कोटा बर्बाद न हो)।
2. **CineCode-AI ऐप में:** **`Settings → Colab Voice Bridge`** खोलकर **`ON / OFF`** स्विच को वापस **`OFF`** कर दें।

---

## जुड़ी हुई स्किल (स्क्रिप्ट व वॉइस डायरेक्शन)
- हर चैनल के लिए ओरिजिनल, इंसानी लहज़े वाली और `[pause]/[pace]/[tone]/[SFX]/[BGM]` टैग्स से तैयार हिंदी स्क्रिप्ट लिखने के लिए पहले [skills/universal-script-and-voice-director/SKILL.md](../universal-script-and-voice-director/SKILL.md) पढ़ें।
