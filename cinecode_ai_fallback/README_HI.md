# CineCode-AI मल्टी-प्रोवाइडर फ्री AI फ़ॉलबैक राउटर और ऑफ़लाइन Termux मॉड्यूल

यह मॉड्यूल **4GB RAM / 64GB स्टोरेज** वाले Android फ़ोन और Termux के लिए बनाया गया है। इसमें **कोई भी पुराना कोड नहीं बदला गया है** — सभी फ़ाइलें पूरी तरह अलग और प्लग-एंड-प्ले हैं।

## 7-स्तरीय फ़ॉलबैक प्राथमिकता (Priority Order)
1. **Google AI Studio** (`GEMINI_API_KEY`)
2. **Groq** (`GROQ_API_KEY`)
3. **Cerebras** (`CEREBRAS_API_KEY`)
4. **OpenRouter Free Tier** (`OPENROUTER_API_KEY`)
5. **GitHub Models** (`GITHUB_TOKEN`)
6. **Mistral Free Tier** (`MISTRAL_API_KEY`)
7. **लोकल ऑफ़लाइन बैकअप** (`Termux llama.cpp` सर्वर `http://127.0.0.1:8080`)

## सेटअप निर्देश

### 1. API कुंजियाँ (Keys) डालें
```bash
cd cinecode_ai_fallback
cp .env.example .env
nano .env
```
(जिस प्रोवाइडर की चाबी खाली छोड़ेंगे, राउटर उसे 1 मिलीसेकंड से कम में छोड़कर अगले प्रोवाइडर पर चला जाएगा।)

### 2. ऑफ़लाइन AI (Termux ARM64 llama.cpp + GGUF) इंस्टॉल करें
```bash
chmod +x offline_termux_setup.sh offline_llm_ctl.sh
# 1.5B मॉडल (~1.1 GB, बेहतर गुणवत्ता):
./offline_termux_setup.sh 1.5b
# या 0.5B मॉडल (~400 MB, बहुत हल्का और तेज़):
./offline_termux_setup.sh 0.5b
```

### 3. ऑफ़लाइन सर्वर चालू/बंद करें (वीडियो एडिटिंग से पहले RAM खाली करने के लिए)
```bash
# ऑफ़लाइन AI शुरू करें:
./offline_llm_ctl.sh start

# FFmpeg वीडियो रेंडरिंग से पहले बंद करके RAM खाली करें:
./offline_llm_ctl.sh stop

# स्थिति देखें:
./offline_llm_ctl.sh status
```

### 4. राउटर टेस्ट और उपयोग
```bash
# सभी 7 प्रोवाइडर का स्टेटस देखें:
python3 api_fallback_router.py --status

# सीधे प्रश्न पूछें:
python3 api_fallback_router.py --prompt "हिंदी में एक छोटा हॉरर सीन लिखें"
```

### Python कोड में उपयोग
```python
from cinecode_ai_fallback import FallbackRouter

router = FallbackRouter()
reply = router.chat("यह एक टेस्ट प्रॉम्प्ट है।")
if reply.ok:
    print(f"उत्तर दिया: {reply.provider_name} ({reply.model})")
    print(reply.text)
```
