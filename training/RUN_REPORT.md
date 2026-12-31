# ट्रेनिंग रन रिपोर्ट टेम्पलेट — Shiv AI / CineCode-AI

- **दिनांक:** `YYYY-MM-DD`
- **ब्रांच:** `feature/all-in-one-super-agent`
- **निर्माता एवं ट्रेनर:** श्री राम नाग (Shri Ram Nag)
- **चलाने का स्थान:** `Google Colab (T4 GPU)` / `Kaggle (T4 x2 / P100)`
- **बेस मॉडल (4-bit):** `unsloth/Qwen2.5-3B-Instruct-bnb-4bit`
- **डेटासेट फ़ाइल:** `training/output/cinecode_hindi_dataset.jsonl`
- **कुल उदाहरण (पहचान Q&A सहित):** `20+`
- **Final Loss:** `TBD`
- **सेव लोकेशन:** `training/output/shiv-ai-qlora-adapter` (या Google Drive / Hugging Face)
- **पुष्टि किया गया बाइट-साइज:** `TBD बाइट्स`

## ट्रेनिंग के बाद साफ़-सफ़ाई चेकलिस्ट
- [ ] अस्थायी कैश हटाया गया
- [ ] `gc.collect()` और `torch.cuda.empty_cache()` चलाया गया
- [ ] **Google Colab:** `Runtime → Disconnect and delete runtime` किया गया
- [ ] **Kaggle:** GPU Session **Stop** किया गया
- [ ] ऐप ब्रिज स्विच **OFF** किया गया
- [ ] मुख्य प्रोजेक्ट (`feature/all-in-one-super-agent`) पर सुरक्षित वापसी हुई
