# CineCode-AI / Shiv AI — Desktop (PC) कंट्रोलर रूपरेखा

यह हल्का फ़ोल्डर PC / डेस्कटॉप के लिए **Python + Web (HTML/JS)** आधारित कंट्रोलर है, जो Android (`app/`) के Kotlin **MYRAA** कोर के साथ यही साझा फ़ाइलें उपयोग करता है:
- `skills/all-in-one-agent/SKILL.md` (4-रोल मल्टी-एजेंट नियम)
- `skills/all-in-one-agent/project_memory.json` (हल्की प्रोजेक्ट मेमोरी व TTS सुधार)
- `skills/all-in-one-agent/voice_router.py` (`KikiVoice → Google Colab CineVoice-AI` Auto-Fallback)

## संरचना
- `desktop/controller.py` — केवल Python standard library पर आधारित लोकल सर्वर (`127.0.0.1:8787`), जो:
  - `SKILL.md` और `project_memory.json` पढ़ता है
  - `Hindi Script Cleaner` (अंक → हिंदी शब्द, नुक़्ता सफ़ाई, टैग सफ़ाई, चंकिंग) चलाता है
  - लोकल `FFmpeg` की उपलब्धता जाँचता है (बिना भारी मॉडल डाउनलोड किए)
  - ब्राउज़र ऑटोमेशन और Colab/Kaggle GPU लिंक का डैशबोर्ड देता है
- `desktop/ui/index.html` — हल्का ऑफ़लाइन HTML+JS कंट्रोल पैनल (Mini App: Hindi Script Cleaner + 4-Role Goal Checklist + Voice Router Preview)

## Android (`app/`) से साझा समन्वय
- Android पर मौजूद Kotlin MYRAA (`automation_accessibility_service.xml`, `Voice.proto`, Wireless ADB, Quiet Smart Narration, Hands-Free Voice Loop) और Desktop कंट्रोलर दोनों एक ही `project_memory.json` स्कीमा और `SKILL.md` नियम साझा करेंगे।
- किसी भी पेमेंट, शॉपिंग, बैंक लॉगिन या सोशल मीडिया के अंतिम **Publish** बटन से पहले **Human-in-the-Loop** मंज़ूरी अनिवार्य रहेगी।

## चलाने का तरीका (PC या Termux पर)
```bash
python3 desktop/controller.py
# फिर ब्राउज़र में खोलें: http://127.0.0.1:8787
```

## सुरक्षा नियम
- इस कंट्रोलर में कोई पेड API या भारी AI मॉडल डाउनलोड नहीं है।
- केवल मुफ़्त और ओपन-सोर्स टूल्स (Python stdlib, HTML/JS, लोकल FFmpeg) का उपयोग किया गया है।
