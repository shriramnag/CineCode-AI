# CineCode-AI — नया सेल-शेडेड 2D हॉरर कैरेक्टर इंजन (`v11`)

यह मॉड्यूल अलग ब्रांच `feature/horror-cel-shaded-v11` पर बनाया गया है।
सभी पुरानी फ़ाइलें (`horror_engine.py`, `hk_chars.py`, `hk_modern_rig.py`) और बाकी सभी Git ब्रांच पूरी तरह लॉक और सुरक्षित हैं।

## क्या-क्या नया अपग्रेड हुआ है?

1. **बिना PyCairo के मोबाइल-फ्रेंडली इंजन:** यह केवल पहले से मौजूद `Pillow` और `NumPy` का इस्तेमाल करता है (4GB RAM / 64GB स्टोरेज फोन के लिए हल्का और तेज़)।
2. **मोटी-पतली कॉमिक आउटलाइन और लेयर्ड बाल:** बाहरी किनारे मोटे इंक बॉर्डर से और अंदरूनी सिलवटें पतली पेन लाइन से बनती हैं। आगे और पीछे के बालों की परतें हल्की हवा में झूलती हैं।
3. **पूरे शरीर पर २-टोन सेल शेडिंग:** अब केवल चेहरे पर ही नहीं बल्कि हुडी/कुर्ता/साड़ी, बांहों, हाथों, पैरों और जूतों पर भी दो-स्तरीय गहरी सेल शेडिंग आती है।
4. **दोहरी हॉरर लाइटिंग (नीली + गरम पीली):** पीछे की ओर नीली चांदनी/रिम लाइट और सामने की ओर से टॉर्च या दीये की गरम पीली बाउंस लाइट, साथ में धूल के कण और उड़ता कोहरा।
5. **३-अवस्था पलक झपकना और ६-विज़ीम लिप-सिंक:**
   - पलकें: `open`, `half`, `closed`
   - मुंह के आकार: `closed`, `half`, `open_a`, `round_o`, `wide_e`, `frown_sh`
   - ऑडियो विश्लेषक (`extract_viseme_timeline_6`) वॉइसओवर की आवाज़ सुनकर इन ६ आकारों को खुद चुनता है।
6. **डर की स्वाभाविक गति (माइक्रो-एनीमेशन):** सांस लेना, कंधों का हल्का कांपना, सिर का झुकना, टॉर्च वाले हाथ की थरथराहट और टॉर्च की रौशनी का हल्का झिलमिलाना।

## मोबाइल (`Termux`) + क्लोन की हुई आवाज़ (`KikiVoice.ai`) के साथ चलाने के तरीके

1. **एक-कमांड मोबाइल लॉन्चर (आपकी डिफ़ॉल्ट क्लोन आवाज़ अपने-आप उठाता है):**
```bash
bash app/src/main/assets/cinecode_motion_skills/cinecode-horror-puppet-v10/scripts/run_mobile_v11.sh
```

2. **अपनी नई `KikiVoice.ai` ऑडियो फ़ाइल और पसंदीदा कैरेक्टर के साथ चलाने के लिए:**
```bash
bash app/src/main/assets/cinecode_motion_skills/cinecode-horror-puppet-v10/scripts/run_mobile_v11.sh /sdcard/Download/merivoice.mp3 saree_woman /sdcard/Download/horror_short.mp4
```
उपलब्ध कैरेक्टर प्रीसेट: `young_man`, `saree_woman`, `elder_man`, `hooded_ghost`

3. **सीधे Python से (ऑडियो लिप-सिंक + साफ़ `9:16` बिना सबटाइटल वीडियो):**
```bash
python3 app/src/main/assets/cinecode_motion_skills/cinecode-horror-puppet-v10/scripts/horror_cel_v11.py --preset young_man --audio "$HOME/projects/user_voice/shriram_cloned_voice_sample.mp3" --demo-video voiced_v11_9_16.mp4
```

4. **पहले और बाद की तुलना इमेज बनाने के लिए:**
```bash
python3 app/src/main/assets/cinecode_motion_skills/cinecode-horror-puppet-v10/scripts/horror_cel_v11.py --preview-comparison comparison_v11.jpg
```

5. **स्वचालित टेस्ट चलाने के लिए:**
```bash
python3 -W error::ResourceWarning -m unittest discover -s app/src/main/assets/cinecode_motion_skills/cinecode-horror-puppet-v10/scripts/tests -v
```

*(सलाह: `4GB RAM` मोबाइल पर लोकल भारी वॉइस-क्लोनिंग मॉडल फोन को धीमा या बंद कर सकता है। इसलिए `KikiVoice.ai` में `"Shriram original voice"` प्रोफ़ाइल से `.mp3` बनाकर सीधे ऊपर दी गई कमांड में देना सबसे तेज़ और सुरक्षित तरीका है।)*
