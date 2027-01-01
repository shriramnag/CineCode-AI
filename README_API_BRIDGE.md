# Shiv AI API ब्रिज सेटअप गाइड (मुफ़्त व बिना अकाउंट)

यह गाइड आपको अपने **Shiv AI (CineCode-AI) 7B/3B GGUF** मॉडल को बिना किसी पेड API, बिना क्रेडिट कार्ड और बिना लॉगिन के **Android फ़ोन (Termux)** से जोड़ने का पूरा तरीका बताती है।

> **सुरक्षा नियम:** फ़ोन (`4 GB RAM / 64 GB Storage`) पर कभी भारी GGUF मॉडल या Ollama डाउनलोड/रन न करें। मॉडल हमेशा किसी बाहरी कंप्यूटर/लैपटॉप/सर्वर पर चलाएँ और फ़ोन से केवल हल्का `shiv_ai_client.py` चलाएँ।

---

## (क) बाहरी कंप्यूटर / सर्वर पर Ollama में `Shiv AI` चलाएँ (बिना अकाउंट)

1. अपनी निजी Hugging Face रिपोजिटरी से एक मॉडल डाउनलोड करें:
   - **7B (बेहतर समझ):** `Shriram1/CineCode-AI-7B-GGUF` → `Shiv-AI-CineCode-7B-Q4_K_M.gguf` + `Modelfile`
   - **3B (तेज़ व हल्का):** `Shriram1/CineCode-AI-3B-GGUF` → `Shiv-AI-CineCode-3B-Q4_K_M.gguf` + `Modelfile`
2. उसी फ़ोल्डर में यह कमांड चलाएँ:
   ```bash
   ollama create shiv-ai -f Modelfile
   ollama run shiv-ai
   ```
   Ollama अपने आप लोकल OpenAI-Compatible API को `http://localhost:11434/v1` पर चालू कर देता है।

---

## (ख) बिना अकाउंट के Cloudflare Quick Tunnel से मुफ़्त HTTPS लिंक बनाएँ

उसी कंप्यूटर पर एक नए टर्मिनल में यह कमांड चलाएँ:
```bash
cloudflared tunnel --url http://localhost:11434
```
कमांड के आउटपुट में आपको एक मुफ़्त HTTPS लिंक दिखेगा, जैसे:
```text
https://example-words-1234.trycloudflare.com
```
*(इसके लिए किसी Cloudflare अकाउंट या लॉगिन की ज़रूरत नहीं है। जब तक यह टर्मिनल खुला है, लिंक चालू रहेगा।)*

---

## (ग) Android फ़ोन के Termux में `shiv_ai_client.py` चलाएँ

Termux खोलें और केवल **`BASE_URL`** सेट करके स्क्रिप्ट चलाएँ:

```bash
export BASE_URL="https://example-words-1234.trycloudflare.com/v1"
export MODEL_NAME="shiv-ai"
python shiv_ai_client.py
```

### अपना कस्टम सवाल पूछें
```bash
python shiv_ai_client.py "सत्ययुग और कलयुग पर एक पौराणिक वीडियो के लिए छोटा हुक लिखो।"
```

### ऑफ़लाइन JSON टूल-कॉल पार्सिंग टेस्ट (बिना सर्वर के)
```bash
python shiv_ai_client.py --self-test
```

---

## मुख्य विशेषताएँ
- **शून्य बाहरी पैकेज:** केवल Python standard library पर चलता है।
- **स्मार्ट JSON टूल-कॉल पार्सर:** `read_file`, `write_file`, `edit_file`, `run_test`, और `sanitize_devanagari_output` (सिंगल व मल्टी-स्टेप दोनों) को सुरक्षित रूप से पहचानता है।
- **साफ़ हिंदी त्रुटि संदेश:** सर्वर बंद होने, नेटवर्क ड्रॉप या `60` सेकंड टाइमआउट पर साफ़ हिंदी संदेश दिखाता है।
