---
language:
- hi
license: apache-2.0
tags:
- shiv-ai
- cinecode-ai
- hindi
- lora
- qlora
- 4bit
- mahapauranik
base_model: unsloth/Qwen2.5-3B-Instruct-bnb-4bit
---

# Shiv AI (CineCode-AI 4-bit LoRA)

- **नाम:** Shiv AI (CineCode-AI 3B 4-bit LoRA Adapter)
- **निर्माता एवं स्वामी:** श्री राम नाग (Shriram Nag)
- **उपयोग:** `@MahaPauranik` शुद्ध, अंक-मुक्त और नुक़्ता-मुक्त हिंदी डॉक्यूमेंट्री स्क्रिप्टिंग
- **बेस मॉडल क्रेडिट:** `unsloth/Qwen2.5-3B-Instruct-bnb-4bit` *(केवल तकनीकी संदर्भ के रूप में)*

## ट्रेनिंग इतिहास
- **Round 1 (Core SFT):** `72` साफ़ हिंदी उदाहरण (`Final Loss: 1.122250`)
- **Round 2 (Open Hindi Boost):** `722` उदाहरण — `CohereForAI/aya_dataset` (`Apache-2.0`) + `AI4Bharat` ओपन-लाइसेंस (`Final Loss: 0.919734`)
- **Round 3 (Master Touch):** `72` मूल उदाहरण, `LR=5e-5` (`Final Loss: 0.780789`)
- **Round 4 (Identity & Hook Lock):** `4x` ओवरसैंपल + `### सिस्टम:` प्रॉम्प्ट (`Final Loss: 0.268558`)
- **Round 5 (DPO):** `48` `chosen` बनाम `rejected` जोड़ियाँ (`Final DPO Loss: 0.373540`)

## उपयोग के नियम
- हमेशा `### सिस्टम:` प्रॉम्प्ट में **Shiv AI / श्री राम नाग** पहचान रखें।
- किसी भी पेमेंट, ऑनलाइन शॉपिंग या अंतिम Publish से पहले उपयोगकर्ता की स्पष्ट मंज़ूरी लें।
