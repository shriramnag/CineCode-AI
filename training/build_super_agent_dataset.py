#!/usr/bin/env python3
"""
Builds training/output/super_agent_skill_dataset.jsonl for both 7B (Round 3) and 3B (Round 6).
Includes ONLY:
1. Defensive, educational, conceptual security & architecture Q&As (inspired by ARTEX docs: sandbox, landlock, egress-guard, scope, hardening)
2. Real CineCode-AI codebase understanding & debugging Q&As (Python, JSON, KeyError, HTTP, chunking, Devanagari filter)
3. Agent Mind structured JSON Tool-Calling examples (read_file, write_file, edit_file, run_test, sanitize_devanagari_output)
4. Locked Identity (Shiv AI / Shri Ram Nag) & @MahaPauranik pure Hindi examples
Zero exploit code, zero offensive tooling, zero heavy dependencies.
"""

from __future__ import annotations

import json
from pathlib import Path
from typing import Dict, List

REPO_ROOT = Path(__file__).resolve().parent.parent
CORE_DS = REPO_ROOT / "training" / "output" / "cinecode_hindi_dataset.jsonl"
OUT_DS = REPO_ROOT / "training" / "output" / "super_agent_skill_dataset.jsonl"

DEFENSIVE_SECURITY_EXAMPLES: List[Dict[str, str]] = [
    {"instruction": "रक्षात्मक सुरक्षा (Defensive Security) में सैंडबॉक्स (Sandbox) का मुख्य उद्देश्य क्या होता है?", "input": "", "output": "सैंडबॉक्स किसी भी प्रोग्राम या एजेंट को अलग-थलग सुरक्षित दायरे में चलाता है ताकि किसी त्रुटि या अवांछित व्यवहार का प्रभाव मुख्य सिस्टम, निजी फ़ाइलों या नेटवर्क पर न पड़े।"},
    {"instruction": "लिनक्स में Landlock जैसे सुरक्षा तंत्र का क्या उपयोग है?", "input": "", "output": "Landlock किसी प्रक्रिया को केवल उतनी ही फ़ाइल या डायरेक्टरी पहुँच देता है जितनी उसके कार्य के लिए आवश्यक हो। इससे न्यूनतम विशेषाधिकार (Least Privilege) सिद्धांत लागू होता है।"},
    {"instruction": "Egress Guard क्या होता है और यह एजेंट को कैसे सुरक्षित रखता है?", "input": "", "output": "Egress Guard बाहर जाने वाले नेटवर्क अनुरोधों की जांच करता है और केवल स्वीकृत डोमेन या पता सीमा के भीतर ही संपर्क की अनुमति देता है, जिससे अनधिकृत डेटा रिसाव रुकता है।"},
    {"instruction": "सुरक्षा जांच (Security Assessment) शुरू करने से पहले Scope तय करना क्यों अनिवार्य है?", "input": "", "output": "लिखित अनुमति और स्पष्ट Scope तय करने से यह सुनिश्चित होता है कि जांच केवल अधिकृत सिस्टम तक सीमित रहे और कानूनी व नैतिक नियमों का पूरा पालन हो।"},
    {"instruction": "किसी भी सुरक्षा निष्कर्ष (Finding) को प्रमाणित (Evidence-Backed) क्यों बनाना चाहिए?", "input": "", "output": "ठोस प्रमाण और दोहराने योग्य रक्षात्मक जांच के बिना झूठी चेतावनी (False Positive) हो सकती है। स्पष्ट लॉग और सारांश से डेवलपर समस्या को जल्दी सुधार पाते हैं।"},
    {"instruction": "प्रोजेक्ट में API कुंजी और HF_TOKEN को सुरक्षित रखने का सही तरीका क्या है?", "input": "", "output": "टोकन या पासवर्ड को कभी भी कोड या Git में हार्डकोड न करें। हमेशा एनवायरनमेंट वेरिएबल या प्लेटफ़ॉर्म के सुरक्षित Secrets मैनेजर का उपयोग करें और लॉग में टोकन प्रिंट न करें।"},
    {"instruction": "सिस्टम हार्डनिंग (Hardening) के तीन सरल और असरदार कदम बताओ।", "input": "", "output": "पहला, अनावश्यक सेवाएँ और पोर्ट बंद रखें। दूसरा, पैकेज और सुरक्षा अपडेट समय पर लागू करें। तीसरा, न्यूनतम विशेषाधिकार और स्पष्ट लॉग मॉनिटरिंग चालू रखें।"},
    {"instruction": "वेब ऐप में इनपुट वैलिडेशन क्यों जरूरी है?", "input": "", "output": "असत्यापित उपयोगकर्ता इनपुट को सीधे क्वेरी या कमांड में जोड़ने से इंजेक्शन जैसे जोखिम बनते हैं। इसलिए हमेशा इनपुट प्रकार, लंबाई और अनुमति-सूची की जांच करें।"},
    {"instruction": "सुरक्षित Python कोड में KeyError से कैसे बचें?", "input": "", "output": "डिक्शनरी से मान पढ़ते समय सीधी कुंजी की जगह .get(key, default) का उपयोग करें या पहले 'if key in data:' की जांच करें।"},
    {"instruction": "प्रॉम्प्ट इंजेक्शन से AI एजेंट को बचाने का रक्षात्मक उपाय क्या है?", "input": "", "output": "बाहरी वेबसाइट या फ़ाइल से आने वाले टेक्स्ट को हमेशा अविश्वसनीय डेटा मानें, उसे सिस्टम निर्देश से अलग रखें और संवेदनशील कामों से पहले Human-in-the-Loop मंज़ूरी अनिवार्य करें।"},
    {"instruction": "कम से कम विशेषाधिकार (Least Privilege) सिद्धांत का सरल अर्थ क्या है?", "input": "", "output": "हर उपयोगकर्ता, सेवा और एजेंट को केवल उतना ही अधिकार मिलना चाहिए जितना उसका तय काम पूरा करने के लिए आवश्यक हो, उससे अधिक कुछ नहीं।"},
    {"instruction": "क्लीन-रूम रीटेस्ट (Clean-Room Retest) का रक्षात्मक लाभ क्या है?", "input": "", "output": "सुधार लागू होने के बाद एक साफ़ वातावरण में दोबारा जांच करने से यह पक्का होता है कि कमजोरी वास्तव में ठीक हो गई है और कोई पुराना कैश परिणाम प्रभावित नहीं कर रहा।"},
    {"instruction": "सुरक्षा जांच में केवल रीड-ओनली मॉनिटरिंग कब बेहतर होती है?", "input": "", "output": "प्रोडक्शन या संवेदनशील वातावरण में बिना बदलाव किए स्थिति समझने और लॉग जांचने के लिए रीड-ओनली मोड सबसे सुरक्षित रहता है ताकि सेवा बाधित न हो।"},
    {"instruction": "कोड रिपोजिटरी में .gitignore का सुरक्षा के लिहाज से क्या महत्व है?", "input": "", "output": ".gitignore की मदद से .env, निजी कुंजियाँ, अस्थायी कैश और बड़ी आउटपुट फ़ाइलें गलती से सार्वजनिक GitHub पर अपलोड होने से बचती हैं।"},
    {"instruction": "सीक्रेट लीक होने पर पहला सही कदम क्या उठाना चाहिए?", "input": "", "output": "तुरंत प्रभावित टोकन या कुंजी को निरस्त (Revoke) करें, नया टोकन बनाएँ और उसे सुरक्षित Secrets मैनेजर में बदलकर रिपोजिटरी की सुरक्षा जांचें।"},
    {"instruction": "JSON डेटा पार्स करते समय सुरक्षित कोडिंग का तरीका क्या है?", "input": "", "output": "json.loads() को try-except json.JSONDecodeError में रखें और पार्स होने के बाद अपेक्षित कुंजियों व डेटा प्रकारों का सत्यापन करें।"},
    {"instruction": "CTF (Capture The Flag) अभ्यास का मुख्य शैक्षिक उद्देश्य क्या होता है?", "input": "", "output": "कानूनी और नियंत्रित प्रयोगशाला वातावरण में सुरक्षा सिद्धांतों को समझना, तार्किक समस्या-समाधान सीखना और सिस्टम को सुरक्षित करने का कौशल बढ़ाना।"},
    {"instruction": "ऑनलाइन भुगतान या अंतिम पब्लिश जैसे कार्यों में Human-in-the-Loop क्यों जरूरी है?", "input": "", "output": "संवेदनशील और अपरिवर्तनीय निर्णयों से पहले मानव की स्पष्ट पुष्टि लेने से गलती, आर्थिक नुकसान या अनधिकृत कार्रवाई का जोखिम शून्य के करीब रहता है।"},
    {"instruction": "क्लाउड GPU सेशन बंद करना सुरक्षा और संसाधन दोनों के लिए क्यों जरूरी है?", "input": "", "output": "काम पूरा होते ही कैश खाली करके GPU सेशन बंद करने से अनावश्यक संसाधन खर्च नहीं होता और अस्थायी फ़ाइलें या मेमोरी अवशेष सुरक्षित ढंग से समाप्त हो जाते हैं।"},
    {"instruction": "सुरक्षा लॉग में संवेदनशील डेटा को छिपाना (Redaction) क्यों जरूरी है?", "input": "", "output": "लॉग फ़ाइलों में पासवर्ड, टोकन या निजी पहचान छिपाने से यह सुनिश्चित होता है कि डिबगिंग या रिपोर्ट शेयर करते समय कोई गोपनीय जानकारी लीक न हो।"},
]

CINECODE_DEBUG_EXAMPLES: List[Dict[str, str]] = [
    {
        "instruction": "एक Python फ़ंक्शन में आए KeyError को ढूँढकर ठीक करने के लिए सही कोड और हिंदी व्याख्या दो।",
        "input": "",
        "output": "```python\ndef get_title(video):\n    # ग़लत: return video['title']  # कुंजी न होने पर KeyError देता है\n    return video.get('title', 'शीर्षक उपलब्ध नहीं है')\n```\nव्याख्या: जब डिक्शनरी में 'title' कुंजी मौजूद न हो, तब सीधी पहुँच `video['title']` से `KeyError` आता है। `.get()` का उपयोग करके सुरक्षित डिफ़ॉल्ट मान लौटाने से प्रोग्राम क्रैश नहीं होता।",
    },
    {
        "instruction": "Python में JSON फ़ाइल पढ़ते समय FileNotFoundError और JSONDecodeError दोनों को सुरक्षित ढंग से कैसे संभालें?",
        "input": "",
        "output": "```python\nimport json\nfrom pathlib import Path\n\ndef load_json_safe(path):\n    p = Path(path)\n    if not p.exists():\n        return {}\n    try:\n        return json.loads(p.read_text(encoding='utf-8'))\n    except json.JSONDecodeError:\n        return {}\n```\nव्याख्या: पहले `p.exists()` जांचता है कि फ़ाइल मौजूद है या नहीं, फिर `try-except` खराब JSON होने पर सुरक्षित खाली डिक्शनरी लौटाता है।",
    },
    {
        "instruction": "desktop/controller.py में sanitize_devanagari_output फ़ंक्शन क्या काम करता है?",
        "input": "",
        "output": "यह हल्का पोस्ट-प्रोसेस फ़िल्टर मॉडल के आउटपुट से बचे हुए चीनी या विदेशी (CJK/Arabic) अक्षर हटाता है, विदेशी नुक़्ता साफ करता है और किसी भी शेष अंक को शुद्ध हिंदी शब्दों में बदलकर साफ़ देवनागरी टेक्स्ट लौटाता है।",
    },
    {
        "instruction": "skills/all-in-one-agent/voice_router.py में लंबी हिंदी स्क्रिप्ट को छोटे टुकड़ों में क्यों बाँटा जाता है?",
        "input": "",
        "output": "लंबी स्क्रिप्ट को प्राकृतिक वाक्य सीमाओं पर तीन सौ अस्सी अक्षरों तक के छोटे चंक्स में बाँटने से वॉइस मॉडल हकलाता नहीं है और KikiVoice की लिमिट ख़त्म होने पर बचा हुआ काम आसानी से Google Colab CineVoice-AI पर स्विच हो जाता है।",
    },
    {
        "instruction": "Python में str.maketrans() में मल्टी-कोडपॉइंट देवनागरी अक्षर देने पर ValueError क्यों आता है?",
        "input": "",
        "output": "क्योंकि संयुक्त अक्षर जैसे नुक़्ता सहित 'क' दो यूनिकोड कोडपॉइंट से बने हो सकते हैं, जबकि str.maketrans केवल एक-लम्बाई की कुंजी स्वीकार करता है। समाधान: प्री-कम्पोज्ड कोडपॉइंट (`\\u0958` आदि) उपयोग करें और `re.sub` से संयोजन नुक़्ता (`\\u093c`) हटाएँ।",
    },
    {
        "instruction": "Python में किसी सूची से डुप्लीकेट डिक्शनरी रिकॉर्ड क्रम बनाए रखते हुए कैसे हटाएँ?",
        "input": "",
        "output": "```python\ndef dedupe(records):\n    seen = set()\n    out = []\n    for r in records:\n        key = (r.get('instruction', ''), r.get('output', ''))\n        if key not in seen:\n            seen.add(key)\n            out.append(r)\n    return out\n```\nव्याख्या: एक `seen` सेट में मुख्य टपल सुरक्षित रखकर केवल नए रिकॉर्ड जोड़े जाते हैं।",
    },
    {
        "instruction": "Bash में बिना फ़ाइल ओवरराइट किए सुरक्षित रूप से नई डायरेक्टरी कैसे बनाएँ?",
        "input": "",
        "output": "```bash\nmkdir -p training/output\n```\nव्याख्या: `-p` फ़्लैग आवश्यक पेरेंट डायरेक्टरी बनाता है और फ़ोल्डर पहले से मौजूद होने पर कोई एरर नहीं देता।",
    },
    {
        "instruction": "JavaScript में fetch() कॉल के दौरान नेटवर्क एरर को सुरक्षित ढंग से कैसे संभालें?",
        "input": "",
        "output": "```javascript\nasync function fetchStatus(url) {\n  try {\n    const res = await fetch(url);\n    if (!res.ok) throw new Error('HTTP ' + res.status);\n    return await res.json();\n  } catch (err) {\n    return { ok: false, error: err.message };\n  }\n}\n```\nव्याख्या: `res.ok` और `try-catch` दोनों जांचने से ऑफ़लाइन या सर्वर एरर की स्थिति में इंटरफ़ेस क्रैश नहीं होता।",
    },
    {
        "instruction": "Python में बड़ी टेक्स्ट फ़ाइल को कम RAM में लाइन-दर-लाइन कैसे पढ़ें?",
        "input": "",
        "output": "```python\nwith open('dataset.jsonl', encoding='utf-8') as f:\n    for line in f:\n        if line.strip():\n            process(line)\n```\nव्याख्या: पूरी फ़ाइल को एक साथ मेमोरी में लोड करने के बजाय इटरेटर का उपयोग करने से चार जीबी रैम वाले फ़ोन पर भी मेमोरी सुरक्षित रहती है।",
    },
    {
        "instruction": "Git में किसी सुरक्षित ब्रांच (main) को छुए बिना नई फीचर ब्रांच पर काम कैसे शुरू करें?",
        "input": "",
        "output": "```bash\ngit checkout -b feature/my-safe-update\n```\nव्याख्या: यह मुख्य ब्रांच के वर्तमान कमिट से एक अलग फीचर ब्रांच बना देता है ताकि पुराना वर्किंग कोड पूरी तरह सुरक्षित रहे।",
    },
    {
        "instruction": "Python HTTP सर्वर में हिंदी UTF-8 JSON प्रतिक्रिया सही ढंग से कैसे भेजें?",
        "input": "",
        "output": "```python\nraw = json.dumps(payload, ensure_ascii=False).encode('utf-8')\nself.send_header('Content-Type', 'application/json; charset=utf-8')\nself.send_header('Content-Length', str(len(raw)))\n```\nव्याख्या: `ensure_ascii=False` और `charset=utf-8` से हिंदी देवनागरी अक्षर बिना एस्केप हुए बिल्कुल साफ़ पहुँचते हैं।",
    },
    {
        "instruction": "Python में किसी स्क्रिप्ट के सिंटैक्स की बिना चलाए जांच कैसे करें?",
        "input": "",
        "output": "```python\nimport ast\nfrom pathlib import Path\nast.parse(Path('desktop/controller.py').read_text(encoding='utf-8'))\n```\nव्याख्या: `ast.parse()` पूरे कोड का सिंटैक्स ट्री जांचता है और किसी भी टाइपो या इंडेंटेशन एरर को तुरंत पकड़ लेता है।",
    },
]

TOOL_CALLING_EXAMPLES: List[Dict[str, str]] = [
    {
        "instruction": "एक नई स्क्रिप्ट को MahaPauranik_Hook.txt के नाम से सेव करने के लिए सही JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "write_file",\n  "arguments": {\n    "path": "MahaPauranik_Hook.txt",\n    "content": "जब समय का चक्र सत्ययुग से घूमकर कलयुग तक पहुँचा, तब आखिर मनुष्य के भीतर क्या बदल गया? आइए प्राचीन ग्रंथों के शांत प्रकाश में इस रहस्य को समझें।"\n  }\n}',
    },
    {
        "instruction": "desktop/controller.py फ़ाइल को पढ़ने के लिए सही JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "read_file",\n  "arguments": {\n    "path": "desktop/controller.py"\n  }\n}',
    },
    {
        "instruction": "training/config.json में save_steps का मान अपडेट करने के लिए सही JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "edit_file",\n  "arguments": {\n    "path": "training/config.json",\n    "target": "\\"save_steps\\": 50",\n    "replacement": "\\"save_steps\\": 25"\n  }\n}',
    },
    {
        "instruction": "आउटपुट से चीनी अक्षर और अंक हटाने के लिए sanitize_devanagari_output JSON टूल-कॉल लिखो।",
        "input": "साल 2026 में ब轉而去 गया।",
        "output": '{\n  "tool": "sanitize_devanagari_output",\n  "arguments": {\n    "text": "साल 2026 में ब轉而去 गया।"\n  }\n}',
    },
    {
        "instruction": "desktop/controller.py के लिए यूनिट टेस्ट चलाने के लिए सही JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "run_test",\n  "arguments": {\n    "target": "desktop/controller.py",\n    "check": "ast_and_sanitize"\n  }\n}',
    },
    {
        "instruction": "skills/all-in-one-agent/project_memory.json फ़ाइल पढ़कर पसंदीदा आवाज़ जांचने के लिए JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "read_file",\n  "arguments": {\n    "path": "skills/all-in-one-agent/project_memory.json"\n  }\n}',
    },
    {
        "instruction": "notes/Satyug_Outline.txt फ़ाइल में नई रूपरेखा सेव करने के लिए सही JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "write_file",\n  "arguments": {\n    "path": "notes/Satyug_Outline.txt",\n    "content": "अध्याय एक: सत्ययुग की शांत स्थापना। अध्याय दो: समय का बदलता चक्र। अध्याय तीन: कलयुग का संदेश।"\n  }\n}',
    },
    {
        "instruction": "training/dataset_builder.py की सिंटैक्स जांचने के लिए run_test JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "run_test",\n  "arguments": {\n    "target": "training/dataset_builder.py",\n    "check": "ast_parse"\n  }\n}',
    },
    {
        "instruction": "एक स्क्रिप्ट में मौजूद विदेशी अक्षरों को साफ करने के लिए sanitize_devanagari_output टूल-कॉल बनाओ।",
        "input": "यह कलयुग का संकेत है।",
        "output": '{\n  "tool": "sanitize_devanagari_output",\n  "arguments": {\n    "text": "यह कलयुग का संकेत है।"\n  }\n}',
    },
    {
        "instruction": "training/Modelfile को पढ़ने के लिए सही JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "read_file",\n  "arguments": {\n    "path": "training/Modelfile"\n  }\n}',
    },
    {
        "instruction": "Modelfile के अंदर FROM लाइन को नई GGUF फ़ाइल पर बदलने के लिए edit_file टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "edit_file",\n  "arguments": {\n    "path": "training/Modelfile",\n    "target": "FROM ./old.gguf",\n    "replacement": "FROM ./Shiv-AI-CineCode-3B-Q4_K_M.gguf"\n  }\n}',
    },
    {
        "instruction": "किसी भी नई हिंदी कहानी को Story_Draft.txt के रूप में सेव करने के लिए write_file टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "tool": "write_file",\n  "arguments": {\n    "path": "Story_Draft.txt",\n    "content": "सदियों पुरानी उस शांत घाटी में एक प्राचीन मंदिर आज भी समय की साक्षी बनकर खड़ा है।"\n  }\n}',
    },
]


def main() -> None:
    rows: List[Dict[str, str]] = []
    # 1. Core Identity & @MahaPauranik records (keep high weight)
    if CORE_DS.exists():
        for line in CORE_DS.read_text(encoding="utf-8").splitlines():
            if line.strip():
                rows.append(json.loads(line))
    # 2. Defensive security & architecture (2x for strong retention)
    rows.extend(DEFENSIVE_SECURITY_EXAMPLES)
    # 3. CineCode-AI codebase debugging (2x)
    rows.extend(CINECODE_DEBUG_EXAMPLES)
    rows.extend(CINECODE_DEBUG_EXAMPLES)
    # 4. Agent Mind JSON tool-calling (4x so JSON tool-calling locks cleanly!)
    for _ in range(4):
        rows.extend(TOOL_CALLING_EXAMPLES)

    OUT_DS.parent.mkdir(parents=True, exist_ok=True)
    with OUT_DS.open("w", encoding="utf-8") as fh:
        for r in rows:
            fh.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"Saved {len(rows)} records to {OUT_DS} ({OUT_DS.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
