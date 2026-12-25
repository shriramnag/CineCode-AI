# CineCode-AI Free Assets & Auto-Audio/Transition मॉड्यूल

यह पूरी तरह **अलग, हल्का और 100% मुफ़्त (CC0 / Royalty-Free)** मॉड्यूल है। इसे जोड़ने में पुराने किसी भी कोड को नहीं बदला गया है।

## 1. मुफ़्त API Key कहाँ पेस्ट करें
`cinecode_free_assets/.env.example` की कॉपी बनाकर `cinecode_free_assets/.env` नाम से सेव करें और अपनी फ्री कुंजियाँ भरें:
- `PIXABAY_API_KEY=` — [Pixabay API](https://pixabay.com/api/docs/) (स्टॉक वीडियो, पेपर-कट इमेज व ओवरले)
- `FREESOUND_API_KEY=` — [Freesound API](https://freesound.org/apiv2/apply/) (केवल CC0 `.mp3` SFX व BGM)

*(`.env` फ़ाइल `.gitignore` में रखी गई है ताकि आपकी कुंजी कभी GitHub पर अपलोड न हो।)*

## 2. उपयोग (बिना किसी अतिरिक्त पैकेज के)
```bash
# कैटेगरी के अनुसार डिफ़ॉल्ट नियम और लोकल फ़ाइलों की स्थिति देखें
python3 cinecode_free_assets/asset_fetcher.py plan --category paper_cut_history

# पहले लोकल चेक करेगा; न मिलने पर Freesound से CC0 .mp3 डाउनलोड करके assets_index.json अपडेट करेगा
python3 cinecode_free_assets/asset_fetcher.py fetch-audio --name shankh --query "conch shell temple" --category sfx/mythology_history

# Pixabay से पेपर-कट/ओवरले इमेज या वीडियो (24 घंटे की कैशिंग सहित)
python3 cinecode_free_assets/asset_fetcher.py fetch-visual --name paper_texture --query "vintage paper texture" --category visual_effects/paper_cut_overlays --type image
```
