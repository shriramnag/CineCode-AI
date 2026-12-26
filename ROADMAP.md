# CineCode-AI — मास्टर रोडमैप (`6` फ़ेज़ · `22` फ़ीचर्स)

> **ब्रांच और सुरक्षा नियम:** `main` (`281d41f`) और सभी पुराने वर्किंग मॉड्यूल/प्लगइन्स पूरी तरह लॉक हैं। हर नया फ़ेज़ अलग `feature/` ब्रांच पर छोटे मॉड्यूलर पैच के रूप में बनाया जाएगा और मंज़ूरी + टेस्ट पास होने के बाद ही `feature/myraa-integration` में मर्ज होगा।

## अनिवार्य आर्किटेक्चर सिद्धांत

1. **हल्का `4 GB RAM` मोबाइल-फ़र्स्ट डिज़ाइन:**
   - कोई भी भारी मॉडल (`6–15 GB`), साउंड लाइब्रेरी या ओवरले पैक `APK` में नहीं डाला जाएगा।
   - सभी भारी फ़ाइलें यूज़र की Google Drive (`CineCode_Assets/`, `CineCode_Plugins/`, `CineCode_Models_*`) या क्लाउड पर रहेंगी।
   - ऐप केवल हल्के JSON मैनिफ़ेस्ट (`assets_index.json`, `plugins_manifest.json`, `model_registry.json`, `drive_pool.json`) रखेगा।
   - अस्थायी कैश सीमा **`512 MB`** (`temp_edit_cache/`, `temp_plugin_cache/`) रहेगी और रेंडर/जॉब पूरा होते ही अपने-आप साफ़ होगी।

2. **जीरो हार्डकोडिंग (मल्टी-यूज़र सुरक्षित):**
   - किसी भी निजी `Gmail`, `Kaggle` प्रोफ़ाइल URL, `Drive Folder ID`, `OAuth` सीक्रेट या `API Key` को कोड/GitHub में हार्डकोड नहीं किया जाएगा।
   - हर यूज़र `Settings` में अपने खुद के अकाउंट जोड़ेगा (`Android Keystore AES-256-GCM` एन्क्रिप्टेड + लोकल `0600` फ़ाइल `$HOME/.config/cinecode/*`)।

3. **वीडियो डिफ़ॉल्ट वरीयता:**
   - डिफ़ॉल्ट फ़ॉर्मैट: `9:16` (`1080×1920`) Shorts (और `16:9` विकल्प)
   - डिफ़ॉल्ट सबटाइटल: **बंद (ऑप्ट-इन)** — फ़्रेम साफ़ रहेंगे; यूज़र चाहें तो `Auto-Caption` प्रीसेट चालू कर सकेंगे।

---

## पहले से तैयार आधार (`v2.0.9-beta.27`, लॉक `main: 281d41f`)
- **Free Assets & Auto-Audio:** `cinecode_free_assets/` (`Pixabay` + `Freesound` CC0, `gdrive_asset_streamer.py`, एन्क्रिप्टेड `Free Assets API Keys`)
- **On-Demand Plugins:** `cinecode_plugins_ondemand/` (`6` भारी `on_demand` + `10` छोटे `local`)
- **Local Skill Importer & Backup:** `LocalSkillImporter.kt` (`Settings` + चैट `[+]` व चिप, `25 MB` Zip-Slip सुरक्षा, `Download/CineCode-Skills/`)
- **Google Drive Storage Pool:** `cinecode_gdrive_pool/` + `GDriveStoragePoolManager.kt` (`1`/`3`/`5`/`6+` खाते, `90%` ऑटो-स्विच)
- **Kaggle Dual T4 GPU Bridge:** `skills/kaggle-video-bridge/` (`3` री-ब्रांडेड `.ipynb` टेम्पलेट, `3`-मोड सिलेक्टर, चैट विकल्प, अनिवार्य `"Draft Session off"` शटडाउन)

---

## 6 फ़ेज़ व सभी 22 फ़ीचर्स का स्ट्रक्चर

### फ़ेज़ 1 — मल्टी-क्लाउड व ऑटो-रिकवरी (`2` फ़ीचर्स) *(प्राथमिकता: सबसे पहले)*
| # | फ़ीचर | प्रस्तावित मॉड्यूल | विवरण |
| :-: | :--- | :--- | :--- |
| 1 | मल्टी-क्लाउड GPU सपोर्ट | `cinecode_cloud_gpu/provider_router.py` + `CloudGpuProviders.kt` | `Google Flow` + `Kaggle T4x2` + `Google Colab` + `HF ZeroGPU` — एक समान इंटरफ़ेस, यूज़र का अपना अकाउंट |
| 2 | स्मार्ट `Auto-Retry` जॉब क्यू | `cinecode_job_queue/job_queue.py` + `temp_jobs/` | हल्की SQLite/JSON क्यू, नेटवर्क कट / `429` / टनल ड्रॉप पर ऑटो-रिज़्यूम, अधिकतम रिट्राय + मॉडल फ़ॉलबैक |

### फ़ेज़ 2 — कंसिस्टेंसी व स्मार्ट एडिटिंग (`4` फ़ीचर्स)
| # | फ़ीचर | प्रस्तावित मॉड्यूल | विवरण |
| :-: | :--- | :--- | :--- |
| 3 | कैरेक्टर व वॉइस लॉक बैंक | `cinecode_cast_bank/cast_bank.py` | हर कैरेक्टर की रेफ़रेंस इमेज (Drive ID), सीड/ट्रेट्स और वॉइस सैंपल लॉक ताकि हर सीन एक जैसा रहे |
| 4 | स्क्रिप्ट-टू-टाइमलाइन (`Storyboard Preview`) | `cinecode_storyboard/timeline_builder.py` | स्क्रिप्ट से सीन JSON, कैमरा एंगल और हल्का HTML/इमेज स्टोरीबोर्ड प्रीव्यू (रेंडर से पहले) |
| 5 | ऑटो-कैप्शन / सबटाइटल प्रीसेट (ऑप्ट-इन) | `cinecode_captions/caption_presets.py` | `SRT/ASS` टाइमिंग व बोल्ड/एनिमेटेड प्रीसेट (**डिफ़ॉल्ट बंद**, केवल यूज़र ऑन करने पर रेंडर) |
| 6 | वन-क्लिक ऑटो-डबिंग | `cinecode_dubbing/auto_dub.py` | भाषा बदलकर डायलॉग ट्रांसलेट + TTS/क्लोन वॉइस + अवधि-सिंक्ड ऑडियो मिक्स |

### फ़ेज़ 3 — सेफ़्टी, SEO व पब्लिशिंग (`3` फ़ीचर्स)
| # | फ़ीचर | प्रस्तावित मॉड्यूल | विवरण |
| :-: | :--- | :--- | :--- |
| 7 | रीयल-टाइम कॉपीराइट / वॉटरमार्क गार्ड | `cinecode_safety_guard/media_guard.py` | एक्सपोर्ट से पहले लाइसेंस (`CC0`/Royalty-Free) जाँच + वॉटरमार्क/ऑडियो क्लैम जोखिम चेतावनी |
| 8 | ऑटो थंबनेल + YouTube SEO पैक | `cinecode_seo_pack/seo_generator.py` | हाई-CTR थंबनेल कॉन्सेप्ट, टाइटल, डिस्क्रिप्शन, हैशटैग और टैग्स (`JSON` + `TXT`) |
| 9 | डायरेक्ट YouTube ड्राफ्ट अपलोड | `cinecode_publisher/youtube_draft.py` | यूज़र के अपने `OAuth` से वीडियो **Unlisted/Draft** के रूप में अपलोड (पब्लिक करने से पहले रिव्यू) |

### फ़ेज़ 4 — ऐप मैनेजमेंट व कम-RAM अनुकूलन (`2` फ़ीचर्स)
| # | फ़ीचर | प्रस्तावित मॉड्यूल | विवरण |
| :-: | :--- | :--- | :--- |
| 10 | `Auto-Cleanup Dashboard` | `app/.../myraa/StorageCleanupDashboard.kt` | लाइव स्टोरेज मीटर (`uploads`, `cache`, `temp_*`, `scratch`) + वन-क्लिक सुरक्षित कैश सफ़ाई |
| 11 | `Cloud Skill Store` | `cinecode_skill_store/store_client.py` | GitHub / Drive कैटलॉग से हल्की स्किल्स खोजना, प्रीव्यू करना और वन-टैप इंस्टॉल/अपडेट |

### फ़ेज़ 5 — प्रो स्टूडियो फ़िनिशिंग (`6` फ़ीचर्स)
| # | फ़ीचर | प्रस्तावित मॉड्यूल | विवरण |
| :-: | :--- | :--- | :--- |
| 12 | सीन-टू-सीन कंटिन्यूटी (`Last → First Frame`) | `cinecode_continuity/frame_chainer.py` | पिछली क्लिप का आखिरी साफ़ फ़्रेम निकालकर अगली क्लिप का `First Frame` बनाकर जोड़ना |
| 13 | लॉन्ग-टू-शॉर्ट्स ऑटो क्लिपर (`9:16`) | `cinecode_clipper/shorts_clipper.py` | लंबे वीडियो के बेस्ट हुक हिस्से चुनकर `1080×1920` स्मार्ट-क्रॉप Shorts बनाना |
| 14 | ऑटो-ऑडियो डकिंग व वॉइस क्लीनर | `cinecode_audio_mix/ducking_cleaner.py` | FFmpeg `sidechaincompress` डकिंग + हाई-पास/नॉइज़ रिडक्शन + लाउडनेस नॉर्मलाइज़ (`-14 LUFS`) |
| 15 | मल्टी-चैनल ब्रांड किट | `cinecode_brand_kit/brand_kit.py` | हर चैनल का अलग लोगो, रंग, फ़ॉन्ट, इंट्रो/आउट्रो (Drive ID) और टोन प्रोफ़ाइल |
| 16 | `AI Director Mode` | `cinecode_director/director_mode.py` | स्क्रिप्ट से पेसिंग, इमोशन बीट्स, कट्स, BGM स्विच और कैमरा रिदम की ऑटो योजना |
| 17 | हल्का JSON क्लाउड प्रोजेक्ट सिंक | `cinecode_project_sync/json_sync.py` | भारी मीडिया नहीं — सिर्फ़ छोटे प्रोजेक्ट JSON (`< 1 MB`) Google Drive पर सिंक ताकि PC/फ़ोन एक साथ चलें |

### फ़ेज़ 6 — फ़्यूचर AI टेक्नोलॉजी (`5` फ़ीचर्स)
| # | फ़ीचर | प्रस्तावित मॉड्यूल | विवरण |
| :-: | :--- | :--- | :--- |
| 18 | मल्टी-एजेंट स्टूडियो क्रू | `cinecode_crew/studio_crew.py` | `4` रोल: राइटर · डायरेक्टर · एडिटर · साउंड इंजीनियर — हल्की चरणबद्ध पाइपलाइन |
| 19 | लोकल-टू-क्लाउड हाइब्रिड राउटर | `cinecode_hybrid_router/hybrid_router.py` | `4 GB RAM` मोबाइल पर हल्के काम लोकल, भारी रेंडर क्लाउड पर अपने-आप भेजना |
| 20 | सिनेमैटिक कैमरा मूवमेंट प्रीसेट्स | `cinecode_camera_presets/presets.json` | डॉली, पैन, ऑर्बिट, हैंडहेल्ड, व्हिप-पैन, स्लो-ज़ूम प्रॉम्प्ट व FFmpeg प्रीसेट्स |
| 21 | `Talk-to-Edit` वॉइस डायरेक्टिंग | `cinecode_voice_edit/talk_to_edit.py` | बोलकर निर्देश दें (जैसे "तीसरा सीन 2 सेकंड छोटा करो, BGM धीमा करो") → JSON कमांड → FFmpeg |
| 22 | ओपन-मॉडल प्लग-एंड-प्ले एडेप्टर | `cinecode_models/model_registry.json` | बिना कोर कोड बदले नए ओपन-सोर्स वीडियो/इमेज/वॉइस/LLM मॉडल जोड़ने का एकीकृत रजिस्ट्री एडेप्टर |

---

## प्रस्तावित फ़ोल्डर स्ट्रक्चर

```text
CineCode-AI/
├── ROADMAP.md
├── future_modules_plan.json
├── cinecode_cloud_gpu/            # फ़ेज़ 1
├── cinecode_job_queue/            # फ़ेज़ 1
├── cinecode_cast_bank/            # फ़ेज़ 2
├── cinecode_storyboard/           # फ़ेज़ 2
├── cinecode_captions/             # फ़ेज़ 2 (opt-in)
├── cinecode_dubbing/              # फ़ेज़ 2
├── cinecode_safety_guard/         # फ़ेज़ 3
├── cinecode_seo_pack/             # फ़ेज़ 3
├── cinecode_publisher/            # फ़ेज़ 3
├── cinecode_skill_store/          # फ़ेज़ 4
├── cinecode_continuity/           # फ़ेज़ 5
├── cinecode_clipper/              # फ़ेज़ 5
├── cinecode_audio_mix/            # फ़ेज़ 5
├── cinecode_brand_kit/            # फ़ेज़ 5
├── cinecode_director/             # फ़ेज़ 5
├── cinecode_project_sync/         # फ़ेज़ 5
├── cinecode_crew/                 # फ़ेज़ 6
├── cinecode_hybrid_router/        # फ़ेज़ 6
├── cinecode_camera_presets/       # फ़ेज़ 6
├── cinecode_voice_edit/           # फ़ेज़ 6
└── cinecode_models/               # फ़ेज़ 6 (model_registry.json)
```

---

## फ़ेज़ 1 की शुरुआती कार्यसूची (मंज़ूरी मिलते ही शुरू करने योग्य)

1. नई ब्रांच `feature/phase1-cloud-gpu-queue` बनाएँ (`main` `281d41f` लॉक)।
2. `cinecode_cloud_gpu/provider_router.py` लिखें — `Flow`, `Kaggle T4x2`, `Colab` और `HF ZeroGPU` के लिए एक समान एडेप्टर इंटरफ़ेस (जीरो हार्डकोडेड अकाउंट, हर यूज़र की अपनी लोकल कॉन्फ़िग)।
3. `cinecode_cloud_gpu/colab_bridge.md` टेम्पलेट गाइड और `hf_zerogpu_adapter.py` (फ़्री लिमिट व कोल्ड-स्टार्ट हैंडलिंग सहित) तैयार करें।
4. `cinecode_job_queue/job_queue.py` लिखें — हल्की `SQLite` / `JSON` क्यू (`pending` → `running` → `retrying` → `done` / `failed`), नेटवर्क कट या `429` पर एक्सपोनेन्शियल बैकऑफ़, ऑटो प्रोवाइडर फ़ॉलबैक (`Kaggle` → `Colab` → `HF ZeroGPU`), और रेंडर के बाद `temp_edit_cache/` ऑटो-क्लीन।
5. `tests/` में ऑफ़लाइन यूनिट टेस्ट चलाकर (`py_compile` + `unittest`) रिपोर्ट दें, और मंज़ूरी मिलने पर ही ऐप `Settings` में जोड़ें।
