# CineCode-AI वीडियो स्टाइल व स्किल पिकर स्टूडियो (`v1.0.1`)

यह मॉड्यूल **ऑनलाइन और ऑफ़लाइन दोनों मोड** में काम करता है। यहाँ आप *देसी हॉरर*, *महापौराणिक*, *सिनेमैटिक शॉट डायरेक्टर*, *स्टिल-टू-फ़िल्म 2.5D पैरालैक्स*, *टॉकिंग-हेड*, *काइनेटिक शॉर्ट्स*, *टेक डेमो* और *डॉक्यूमेंट्री* में से एक या कई स्किल पर टिक करके **सबमिट** कर सकते हैं।

## तुरंत उपयोग (Termux)
```bash
cd cinecode_style_picker
# सभी 8 स्किल देखें
python3 style_picker_engine.py list

# हॉरर + सिनेमैटिक + स्टिल-टू-फ़िल्म का प्लान बनाएं
python3 style_picker_engine.py plan \
  --skills desi_horror,cinematic_director,still_to_film \
  --topic "रात 3 बजे की हवेली" \
  --mode offline \
  --aspect 9:16 \
  --out output/plan.json

# बने हुए प्लान से असली FFmpeg फ़िल्म फ़िनिश + फ्लैश-चेक + कॉन्टैक्ट शीट चलाएं
python3 style_picker_engine.py finish \
  --input raw.mp4 \
  --output output/final.mp4 \
  --plan output/plan.json
```

## HTML इंटरैक्टिव UI
`style_picker_ui.html` को सीधे किसी भी मोबाइल ब्राउज़र या WebView में खोलें — यह बिना इंटरनेट के भी पूरा प्लान और `finish.py` कमांड तैयार कर देता है।

## Android Jetpack Compose घटक (लॉक किए गए मुख्य ऐप को छेड़े बिना)
- `CineCodeVideoStylePicker.kt` — प्लान और 6-लेयर प्रॉम्प्ट जनरेटर
- `CineCodeVideoStylePickerDialog.kt` — टिक (Checkbox) आधारित Material 3 डायलॉग
