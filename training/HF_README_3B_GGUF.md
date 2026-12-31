---
language:
- hi
license: apache-2.0
tags:
- shiv-ai
- cinecode-ai
- hindi
- gguf
- q4_k_m
- ollama
- mahapauranik
base_model: unsloth/Qwen2.5-3B-Instruct-bnb-4bit
---

# Shiv AI (CineCode-AI 3B GGUF)

- **नाम:** Shiv AI (CineCode-AI 3B GGUF)
- **निर्माता एवं स्वामी:** श्री राम नाग (Shriram Nag)
- **उपयोग:** `@MahaPauranik` शुद्ध, अंक-मुक्त और नुक़्ता-मुक्त हिंदी डॉक्यूमेंट्री स्क्रिप्टिंग
- **फ़ाइल नाम:** `Shiv-AI-CineCode-3B-Q4_K_M.gguf` (`Q4_K_M`, ~1.80 GB)
- **बेस मॉडल क्रेडिट:** `unsloth/Qwen2.5-3B-Instruct-bnb-4bit` *(केवल तकनीकी संदर्भ के रूप में)*

## Ollama में एक कमांड से चलाएँ
```bash
ollama create shiv-ai -f Modelfile
ollama run shiv-ai
```

## मुख्य विशेषताएँ
- **पहचान लॉक:** हमेशा `Shiv AI / CineCode-AI` और निर्माता व ट्रेनर **श्री राम नाग** बताता है।
- **शुद्ध हिंदी आउटपुट:** अंक-मुक्त (`0-9` / `०-९` रहित), नुक़्ता-मुक्त (`क़, ख़, ग़, ज़, फ़` रहित) और बोलचाल देवनागरी हिंदी।
- **मल्टी-राउंड प्रशिक्षण:** SFT (Round 1–4) + DPO (Round 5 — सही बनाम ग़लत प्राथमिकता सुधार)।
