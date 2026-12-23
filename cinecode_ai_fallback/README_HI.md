# CineCode-AI मल्टी-प्रोवाइडर फ़ॉलबैक और ऑफ़लाइन Termux सूट (`v1.0.2`)

यह पूरा मॉड्यूल **4GB RAM / 64GB स्टोरेज** वाले Android फ़ोन और Termux के लिए बनाया गया है। मुख्य ऐप (`main`, `feature/myraa-integration`, Kotlin/UI) को बिल्कुल लॉक रखा गया है।

## शामिल सभी 5 मॉड्यूल
1. **Task A — स्मार्ट कार्य-आधारित AI रूटिंग (`smart_ai_orchestrator.py` + `api_fallback_router.py`):**
   - `long_script`/`coding` → Google AI Studio पहले, `fast_chat`/`agent_tool` → Groq पहले, `high_volume` → Cerebras पहले
   - `HTTP 429`, कोटा समाप्ति, टाइमआउट या इंटरनेट बंद होने पर तुरंत अगले प्रोवाइडर या लोकल ऑफ़लाइन `Qwen` पर स्विच
   - स्टेटस स्ट्रिंग: `Active: Groq`, `Quota Low: Switching...`, `Offline: Qwen 1.5B`, `Cache: Instant (Offline)`
2. **Task B — ऑफ़लाइन Termux `llama.cpp` + रिज़्यूमेबल डाउनलोड (`offline_termux_setup.sh`, `resumable_download.sh`, `start_ai.sh`, `stop_ai.sh`, `local_ai_client.py`):**
   - डिफ़ॉल्ट रूप से बिना कोई नया पैकेज इंस्टॉल किए **`curl -C -`** से रिज़्यूमेबल डाउनलोड (और यदि `aria2c` पहले से उपलब्ध हो तो ऑटोमैटिक `aria2c` मल्टी-चंक)
   - एक कमांड से चालू/बंद: `./start_ai.sh` और `./stop_ai.sh`
3. **Task C — ऑफ़लाइन FFmpeg वीडियो एडिटिंग एजेंट + ऑटो-RAM मैनेजर (`offline_video_agent.py`):**
   - JSON कमांड: `probe`, `trim`, `merge`, `attach_voiceover`, `add_bgm`, `normalize_volume`, `extract_audio`
   - भारी रेंडर से पहले अपने-आप `stop_ai.sh` चलाकर RAM खाली करता है (और `--restart-ai` देने पर बाद में दोबारा शुरू करता है)
4. **Task D — SQLite + FTS5 दीर्घकालिक मेमोरी व ऑफ़लाइन प्रॉम्प्ट कैश (`offline_memory.py`):**
   - बिना किसी भारी वेक्टर डेटाबेस के स्थानीय `data/cinecode_memory.db` (~2 MB cache cap)
   - `save_memory`, `search_memory`, `get_recent_context`, और शून्य-कोटा प्रॉम्प्ट कैश
5. **Task E — हल्का वेब ब्राउज़िंग, ऑटो-स्क्रॉल व हिंदी/अंग्रेज़ी वॉइस कंट्रोल (`web_browser_agent.py` + `webview_scroll_bridge.js`):**
   - भारी Chromium के बिना विज्ञापन-रहित साफ़ टेक्स्ट एक्सट्रैक्शन व Android WebView JS ब्रिज (`window.scrollBy`, `extractReadableText`)
   - वॉइस कमांड: *"नीचे स्क्रॉल करो"*, *"ऊपर जाओ"*, *"रुको"*, *"पढ़ कर सुनाओ"*, *"सबसे नीचे जाओ"*, *"मेमोरी में सेव करो"*

## सेटअप और तुरंत उपयोग
```bash
cd cinecode_ai_fallback
cp .env.example .env
chmod +x *.sh

# 1) वर्ज़न व सभी प्रोवाइडर का स्टेटस देखें
python3 version_manager.py show
python3 smart_ai_orchestrator.py --status

# 2) कार्य के अनुसार AI से पूछें (ऑफ़लाइन कैश + नेटवर्क जांच सहित)
python3 smart_ai_orchestrator.py --task fast_chat --prompt "नमस्ते CineCode-AI"

# 3) ऑफ़लाइन वीडियो एडिटिंग (RAM ऑटो-मैनेजमेंट सहित)
python3 offline_video_agent.py --json '{"action":"probe","input":"video.mp4"}'

# 4) SQLite मेमोरी सहेजें और खोजें
python3 offline_memory.py save --title "नियम" --content "वीडियो बिना सबटाइटल के 9:16 हो"
python3 offline_memory.py search "सबटाइटल"

# 5) वेबपेज पढ़ें / वॉइस कमांड जांचें
python3 web_browser_agent.py voice "नीचे स्क्रॉल करो"

# 6) लोकल ऑफ़लाइन AI सेटअप व कंट्रोल (GGUF: 0.5b या 1.5b)
./offline_termux_setup.sh 1.5b
./start_ai.sh
./stop_ai.sh
```

## स्वचालित जाँच चलाना
```bash
python3 -W error::ResourceWarning -m unittest discover -s cinecode_ai_fallback/tests -v
```
