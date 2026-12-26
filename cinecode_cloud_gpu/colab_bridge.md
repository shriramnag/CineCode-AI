# CineCode-AI — Google Colab GPU ब्रिज गाइड (`Phase 1`)

- कोई भी निजी `Google Colab` या `Gmail` लिंक हार्डकोड नहीं है। हर यूज़र अपने Google खाते से **`https://colab.research.google.com`** पर लॉगिन करके अपना मुफ़्त `T4` कोटा इस्तेमाल करेगा।

## चरण-दर-चरण उपयोग
1. **`https://colab.research.google.com`** खोलें और **`File → Upload notebook`** से `skills/kaggle-video-bridge/templates/` की री-ब्रांडेड `.ipynb` (`cinecode-ltx-2-5-distilled.ipynb` या `cinecode-minimax-h3-turbo.ipynb`) अपलोड करें।
2. **`Runtime → Change runtime type → T4 GPU`** चुनें और सेव करें।
3. **Google Drive माउंट (वैकल्पिक):** `CineCode_Assets/` और `CineCode_Models_Video/` के फ़ोल्डर सीधे इस्तेमाल करें ताकि भारी मॉडल हर बार डाउनलोड न करने पड़ें।
4. Step 1 व Step 2 चलाकर प्रिंट हुए `Cloudflare` / `Gradio` लिंक से **`480p · 5s`** वीडियो जनरेट करें (`temp_edit_cache/` या `CineCode_Assets/outputs/` में डाउनलोड करें)।
5. **⚠️ अनिवार्य GPU शटडाउन:** MP4 डाउनलोड और वैधता जाँच पूरी होते ही **`Runtime → Disconnect and delete runtime`** दबाकर GPU सेशन बंद करें।

## लोकल कॉन्फ़िग (`$HOME/.config/cinecode/cloud_gpu.env`, `0600`)
```env
VIDEO_PROVIDER=both
COLAB_NOTEBOOK_URL=
KAGGLE_NOTEBOOK_URL=
HF_ZEROGPU_SPACE_URL=
HF_TOKEN=
```
*(इसे कभी GitHub पर कमिट न करें।)*
