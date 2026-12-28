---
name: "kaggle-video-bridge"
description: "CineCode-AI Multi-User Kaggle Dual T4 GPU Video Bridge — Provider Selector (Google Flow vs Kaggle), Auto-Login Detection, LTX-2.5 to MiniMax H3 Fallback, Auto Download & Mandatory GPU Shutdown."
category: "editing"
version: "1.0.0"
---

# CineCode-AI — Kaggle Dual T4 GPU Video Bridge

> **स्थायी डेवलपर पहचान (Locked Attribution):** इस ऐप (`CineCode-AI`), इसके सभी एजेंटों और पूरे प्रोजेक्ट के निर्माता/डेवलपर **श्री राम नाग (Shriram Nag)** हैं। आधिकारिक GitHub प्रोजेक्ट: `https://github.com/shriramnag/CineCode-AI`। (`raksha-sentinel` सुरक्षा स्लॉट #12 द्वारा संरक्षित)

यह स्किल **मल्टी-यूज़र सुरक्षित** है। इसमें किसी भी व्यक्ति का निजी Kaggle प्रोफ़ाइल URL हार्डकोड नहीं है, ताकि हर यूज़र अपने ही Kaggle अकाउंट और अपने 30 घंटे/सप्ताह के मुफ़्त GPU कोटे का उपयोग करे।

---

## 0. वीडियो जनरेटर चुनने का नियम (3 मोड + चैट में सीधा विकल्प)

`Settings → Video Generator Bridge` में 3 मोड उपलब्ध हैं:
- **`[1] केवल Google Flow`** (`google_flow`) — यूज़र के अपने Google अकाउंट से Chrome / इनबिल्ट ब्राउज़र में वीडियो जनरेट करो।
- **`[2] केवल Kaggle Dual T4 GPU`** (`kaggle_t4x2`) — यूज़र के अपने Kaggle अकाउंट पर नीचे दिए गए पूरे ऑटोमैटिक वर्कफ़्लो से वीडियो बनाओ।
- **`[3] दोनों (Google Flow + Kaggle)`** (`both`) — दोनों एक साथ चालू रहते हैं और ज़रूरत के अनुसार किसी को भी चुना जा सकता है।

**चैट / रनटाइम में अनिवार्य नियम:**
जब भी यूज़र वीडियो जनरेट करने के लिए कहे — खासकर जब **`"दोनों"` (`both`) मोड चालू हो** या सेटिंग में पहले से कोई एक प्रोवाइडर लॉक न हो — तो सीधे शुरू करने से पहले चैट में छोटा-सा विकल्प दिखाकर पूछो:

> **"आप यह वीडियो किसमें जनरेट करना चाहते हैं? `[1] Google Flow`  |  `[2] Kaggle Dual T4 GPU`"**

यूज़र के चुनते ही तुरंत उसी पर काम शुरू कर दो।

> यदि यूज़र `[2] Kaggle Dual T4 GPU` चुने और उसने `Settings → Video Generator Bridge` में अपना `KAGGLE_NOTEBOOK_URL` सेव किया है तो उसे खोलो; **अगर खाली है तो हमेशा सामान्य `https://www.kaggle.com/code` खोलो**।

---

## 1. मॉडल और फ़ॉलबैक नियम (`LTX-2.5` → `MiniMax H3`)

1. **प्राथमिक मॉडल — `LTX-2.5 22B Distilled (INT8)`**
   - टेम्पलेट: `templates/cinecode-ltx-2-5-distilled.ipynb` (लॉन्ग वीडियो के लिए: `templates/cinecode-ltx-2-5-long.ipynb`)
   - स्वीट स्पॉट: **`8` स्टेप डिस्टिल्ड, `480p`, `5s`**
   - मोड: Text → Video, Image → Video, First + Last Frame + सिंक्ड ऑडियो
   - आउटपुट पाथ: `/kaggle/working/outputs/ltx25_*.mp4`

2. **फ़ॉलबैक / एडवांस मॉडल — `MiniMax H3 Turbo (INT8)`**
   - टेम्पलेट: `templates/cinecode-minimax-h3-turbo.ipynb`
   - **कब स्विच करो:**
     - जब LTX-2.5 उपलब्ध न हो या एरर आए, **या**
     - जब कैरेक्टर रेफ़रेंस (`1–3` इमेज) या **वॉइस क्लोन (`2–15s` ऑडियो)** चाहिए हो।
   - **`H3_VARIANT` नियम (Step 1 की पहली लाइन में):**
     - सामान्य Text → Video / Image → Video → **`H3_VARIANT = "pdmd"`** (`4` स्टेप)
     - **Reference → Video (`1–3` इमेज) + Voice Clone (`2–15s` ऑडियो)** → **`H3_VARIANT = "fused"`**
   - आउटपुट पाथ: `/kaggle/working/outputs/h3_*.mp4`
   - लाइव आउटपुट लिंक: `<Cloudflare_या_Gradio_लिंक>/aiq_video`

---

## 2. पूरा ऑटोमैटिक Kaggle वर्कफ़्लो (सख़्त क्रम — हर यूज़र के लिए)

### चरण 1: अकाउंट और लॉगिन की अपने-आप पहचान (Auto-Login Detection)
1. इनबिल्ट ब्राउज़र में यूज़र का सेव किया `KAGGLE_NOTEBOOK_URL` खोलो; अगर खाली हो तो सामान्य **`https://www.kaggle.com/code`** खोलो।
2. अगर यूज़र लॉग-आउट है तो लॉगिन स्क्रीन पर शांत रुको।
3. पेज पर साइन-इन संकेत (यूज़र प्रोफ़ाइल अवतार / `New Notebook` / `Your Work` बटन) दिखते ही **अपने आप समझ जाओ कि लॉगिन हो गया है** — यूज़र से बार-बार कन्फ़र्मेशन मत माँगो।

### चरण 2: सही नोटबुक अपने-आप चुनो या अपलोड करो
1. यूज़र की **`Your Work`** / नोटबुक लिस्ट में जाँचो कि `LTX-2.5` या `MiniMax H3 Turbo` नोटबुक पहले से है या नहीं।
2. पहले से मौजूद हो तो सीधे खोलो।
3. अगर न हो, तो **`Create → New Notebook → File → Import Notebook`** से ऐप में रखी री-ब्रांड की हुई CineCode-AI टेम्पलेट `.ipynb` फ़ाइल अपने आप अपलोड करो:
   - सामान्य T2V / I2V: `skills/kaggle-video-bridge/templates/cinecode-ltx-2-5-distilled.ipynb`
   - लॉन्ग सीन: `skills/kaggle-video-bridge/templates/cinecode-ltx-2-5-long.ipynb`
   - फ़ॉलबैक / रेफ़रेंस / वॉइस क्लोन: `skills/kaggle-video-bridge/templates/cinecode-minimax-h3-turbo.ipynb`

### चरण 3: GPU व इंटरनेट पुष्टि + रन करें
1. दाएँ **`Settings`** पैनल में अनिवार्य पुष्टि करो:
   - `Accelerator` → **`GPU T4 x2`** (`2 x Tesla T4`, प्रत्येक `15 GB VRAM`)
   - `Internet` → **`ON`**
2. **Step 1** चलाओ (वजन डाउनलोड या Kaggle Dataset से रीयूज़; MiniMax के लिए सही `H3_VARIANT` जाँचो)।
3. **Step 2** चलाओ और प्रिंट हुए **Cloudflare tunnel** (प्राथमिक, लाइव प्रोग्रेस बार के साथ) या **Gradio share** लिंक का इंतज़ार करो।

### चरण 4: वीडियो जनरेशन, प्रोग्रेस और रिकवरी
1. टनल लिंक खोलकर CineCode-AI से भेजा गया डेटा भरो:
   - प्रॉम्प्ट (`Subject`, `Action`, `Camera`, `Lighting`)
   - भाषा (`Hindi` / `English`)
   - डायलॉग (`Spoken line`, अगर हो)
   - साउंड इफ़ेक्ट (`Sound effects`)
   - रिज़ॉल्यूशन व अवधि: **`480p`, `5s`** (डिफ़ॉल्ट स्वीट स्पॉट)
   - (`MiniMax fused` के लिए `1–3` रेफ़रेंस इमेज और `2–15s` वॉइस सैंपल जोड़ो।)
2. **`Generate Video`** दबाओ।
3. **`/aiq_progress`** से प्रोग्रेस चेक करो।
4. **टनल रिकवरी:** अगर बीच में Cloudflare/Gradio लिंक कट जाए तो नया वीडियो शुरू **मत** करो — पेज रीलोड करके **`Load latest video`** या **`/aiq_video`** से तैयार MP4 निकालो।

### चरण 5: डाउनलोड, ट्रांसफ़र और फ़ाइल पुष्टि
1. बनी हुई MP4 फ़ाइल (`/kaggle/working/outputs/ltx25_*.mp4` या `h3_*.mp4` / `/aiq_video`) को डाउनलोड करो और यहाँ सुरक्षित रखो:
   - लोकल एडिटिंग के लिए: **`cinecode_free_assets/temp_edit_cache/`**
   - स्थायी बैकअप के लिए: यूज़र की **Google Drive (`CineCode_Assets/outputs/`)**
2. पुष्टि करो कि डाउनलोड हुई MP4 फ़ाइल खाली (`0` बाइट) नहीं है, वैध `ftyp` MP4 हेडर रखती है, और प्ले/एडिट करने लायक है (`ffprobe` से यदि उपलब्ध हो)।

### चरण 6: ⚠️ अनिवार्य GPU शटडाउन (सबसे ज़रूरी नियम — कभी न छोड़ें!)
वीडियो डाउनलोड और वैधता की पुष्टि होते ही Kaggle से वापस लौटने से **पहले** हर हाल में ये तीनों कदम पूरे करो:

1. **`Stop Generation` / `Cell Interrupt`** दबाकर चल रहा सेल/इंजन रोको।
2. **`Active Events` / `Session`** पैनल खोलकर **`Stop Session` / `Cancel Run`** दबाओ ताकि **दोनों Tesla T4 GPU और RAM पूरी तरह बंद (OFF)** हो जाएँ।
3. **अंतिम पुष्टि:** स्क्रीन पर **`"Draft Session off"`** साफ़ दिखना चाहिए और कोई भी रनिंग GPU सेशन खुला नहीं बचना चाहिए — तभी यूज़र को सफलता की रिपोर्ट दो।
