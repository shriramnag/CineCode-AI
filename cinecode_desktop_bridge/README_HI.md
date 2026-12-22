# CineCode-AI Desktop Bridge (Ask-First Guard & PC Control Core)

यह मॉड्यूल **CineCode-AI** का हल्का डेस्कटॉप/PC कंट्रोल कोर (`~4.8 MB`) है, जिसे `opensky` (MIT लाइसेंस) से लेकर `50+ MB` के भारी डेमो वीडियो/डिज़ाइन हटाकर और **`CineCode-AI`** ब्रांडिंग (`ai.cinecod.desktop`) के साथ जोड़ा गया है।

## मुख्य लाभ
1. **Ask-First सुरक्षा इंजन (`app/controls/cost.js` और Android में `MyraaActionSafetyGuard.kt`):** पैसे भेजने (`pay`), डिलीट करने (`delete`), कमांड चलाने (`run`) या मैसेज भेजने (`send`) से पहले अनिवार्य अनुमति।
2. **Android ऐप पर शून्य भार:** यह मॉड्यूल अलग फ़ोल्डर `cinecode_desktop_bridge/` में है, इसलिए फ़ोन की APK साइज या बैटरी पर कोई अतिरिक्त बोझ नहीं पड़ता।
3. **सत्यापन कमांड (PC या Termux पर चलाएं):**
   ```bash
   node cinecode_desktop_bridge/scripts/verify-cinecode-desktop.js
   ```
4. **पूर्ण डेस्कटॉप मोड के लिए (केवल Windows/Mac/Linux PC पर):**
   ```bash
   cd cinecode_desktop_bridge && npm install && npm start
   ```
