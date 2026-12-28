---
name: "dsh-engineering-craft"
description: "Lightweight MIT defensive engineering patterns, session/reconnect reliability rules, error handling, code review, and 4 GB RAM performance checklists extracted from DeepSeek Harness."
category: "coding"
version: "0.1.0-lite"
---

# DeepSeek Harness Engineering Craft (`CineCode-AI` Lite Edition)

> मूल स्रोत: `deepseek-harness-master` (`MIT License`, `Copyright (c) 2026 DeepSeek`, पूरा लाइसेंस `LICENSE` और सुरक्षा नोट `SAFETY.md` में सुरक्षित)।
> **नोट (4 GB RAM सुरक्षा):** `CineCode-AI` में `DshChatBackend` / `DshBridgeClient` (`app/src/main/java/ai/antigem/data/agent/dsh/`) पहले से मौजूद है। पूरा `190 MB` (`30,331` फ़ाइलें) डेवलपर-प्रीव्यू मोनोरेपो ऐप में नहीं डाला गया — केवल ये **`155 KB` के शुद्ध MIT इंजीनियरिंग पैटर्न और स्किल्स** चुने गए हैं।

## संदर्भ फ़ाइलें (`references/`)
### डिफ़ेंसिव पैटर्न (`defensive-patterns/`)
- `general.md` — सामान्य सुरक्षा व स्टेट इनवेरिएंट नियम
- `client-components.md` — UI कंपोनेंट, पॉपअप और री-रेंडर बग रोकने के नियम
- `conversation-and-session.md` — डुप्लिकेट मैसेज, अटके हुए स्टेट और री-कनेक्ट बग रोकने के नियम
- `remote-and-api.md` — HTTP 429, टाइमआउट और रिमोट ब्रिज हैंडलिंग

### कोर गाइडलाइन्स (`core-guidelines/`)
- `prompt.md` — स्पष्ट प्रॉम्प्ट डिज़ाइन नियम
- `data-exchange.md` — साफ़ JSON/डेटा एक्सचेंज नियम

### इंजीनियरिंग स्किल्स (`skills/`)
- `dsh-error-handling.md` — बिना क्रैश हुए एरर पकड़ना और स्पष्ट संदेश देना
- `dsh-code-review.md` — मर्ज़ से पहले तेज़ व सटीक कोड रिव्यू चेकलिस्ट
- `dsh-session-projection.md` — चैट सेशन स्टेट सिंक नियम
- `dsh-speed-up-perf.md` — कम RAM और तेज़ स्पीड ऑप्टिमाइज़ेशन
- `dsh-find-simplifications.md` — जटिल कोड को हल्का और सरल बनाना
- `dsh-responsive-ui.md` — छोटे मोबाइल स्क्रीन पर साफ़ UI नियम
