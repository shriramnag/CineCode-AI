#!/usr/bin/env python3
"""
Builds training/output/super_agent_master_dataset.jsonl (local core ~387+ records;
merged on Kaggle GPU with 150 Evol-Instruct-Code + 100 CodeAlpaca => ~637+ total).
All security content is strictly legal, defensive, conceptual, and educational.
"""

from __future__ import annotations

import json
from pathlib import Path
from typing import Dict, List

REPO_ROOT = Path(__file__).resolve().parent.parent
CORE_DS = REPO_ROOT / "training" / "output" / "cinecode_hindi_dataset.jsonl"
PREV_DS = REPO_ROOT / "training" / "output" / "super_agent_skill_dataset.jsonl"
OUT_DS = REPO_ROOT / "training" / "output" / "super_agent_master_dataset.jsonl"

EXTRA_DEFENSIVE_SECURITY: List[Dict[str, str]] = [
    {"instruction": "रक्षात्मक सुरक्षा जांच (Defensive Security) में ओपन पोर्ट्स चेक करने का क्या महत्व है? सरल हिंदी में समझाओ।", "input": "", "output": "ओपन पोर्ट्स की रक्षात्मक जांच से पता चलता है कि सिस्टम पर कौन-सी सेवाएँ बाहर से पहुँची जा सकती हैं। यदि कोई अनावश्यक या पुरानी सेवा खुली हो, तो उसे बंद करके या फ़ायरवॉल से सीमित करके हमले का दायरा (Attack Surface) तुरंत घटाया जा सकता है।"},
    {"instruction": "फ़ायरवॉल (Firewall) में Default Deny नीति का क्या अर्थ होता है?", "input": "", "output": "Default Deny का अर्थ है कि पहले सभी अनचाहे नेटवर्क कनेक्शन बंद रखे जाएँ और केवल उन्हीं पोर्ट्स या सेवाओं को अनुमति दी जाए जो काम के लिए स्पष्ट रूप से आवश्यक हों।"},
    {"instruction": "RBAC (Role-Based Access Control) सिस्टम को कैसे सुरक्षित रखता है?", "input": "", "output": "RBAC हर उपयोगकर्ता को उसकी भूमिका के अनुसार केवल सीमित अनुमतियाँ देता है, जिससे सामान्य उपयोगकर्ता या एजेंट संवेदनशील एडमिन सेटिंग्स नहीं बदल सकता।"},
    {"instruction": "API में Rate Limiting क्यों लगाई जाती है?", "input": "", "output": "Rate Limiting एक निश्चित समय में अनुरोधों की संख्या सीमित करती है ताकि किसी दुरुपयोग, अत्यधिक लोड या सेवा बंद होने (Denial of Service) से ऐप सुरक्षित रहे।"},
    {"instruction": "HTTPS और TLS एन्क्रिप्शन का मुख्य लाभ क्या है?", "input": "", "output": "HTTPS डेटा को भेजते समय एन्क्रिप्ट करता है ताकि रास्ते में कोई भी पासवर्ड, टोकन या निजी जानकारी पढ़ या बदल न सके।"},
    {"instruction": "डिपेंडेंसी ऑडिट (Dependency Audit) क्यों करना चाहिए?", "input": "", "output": "पुराने या कमजोर पैकेजों में ज्ञात सुरक्षा कमियाँ हो सकती हैं। नियमित जांच और सुरक्षित वर्ज़न अपडेट से पूरा प्रोजेक्ट सुरक्षित रहता है।"},
    {"instruction": "CSRF सुरक्षा टोकन क्या रक्षा करता है?", "input": "", "output": "CSRF टोकन यह सुनिश्चित करता है कि कोई भी बदलाव वाला अनुरोध वास्तव में उसी अधिकृत वेबसाइट से उपयोगकर्ता की सहमति से आया है, किसी अनजान साइट से नहीं।"},
    {"instruction": "XSS (Cross-Site Scripting) से बचाव का सबसे सरल नियम क्या है?", "input": "", "output": "उपयोगकर्ता से आए किसी भी टेक्स्ट को सीधे HTML के रूप में रेंडर करने के बजाय हमेशा सुरक्षित रूप से Escape या Sanitize करें और मजबूत Content Security Policy रखें।"},
    {"instruction": "डेटाबेस में SQL इंजेक्शन रोकने का पक्का उपाय क्या है?", "input": "", "output": "क्वेरी में स्ट्रिंग जोड़ने के बजाय हमेशा Parameterized Queries या Prepared Statements का उपयोग करें ताकि डेटा कभी कोड के रूप में न चले।"},
    {"instruction": "पासवर्ड स्टोर करने का सुरक्षित तरीका क्या है?", "input": "", "output": "पासवर्ड को कभी सादे टेक्स्ट में न रखें। हमेशा मजबूत एकतरफ़ा हैशिंग एल्गोरिदम और अलग-अलग Salt के साथ सुरक्षित रखें।"},
    {"instruction": "सुरक्षा निगरानी में लॉग रोटेशन और अलर्ट क्यों उपयोगी हैं?", "input": "", "output": "लॉग रोटेशन डिस्क भरने से रोकता है और असामान्य गतिविधियों पर समय रहते अलर्ट मिलने से टीम तुरंत रक्षात्मक कदम उठा सकती है।"},
    {"instruction": "Two-Factor Authentication (2FA) सुरक्षा कैसे बढ़ाता है?", "input": "", "output": "2FA पासवर्ड के साथ दूसरा सत्यापन चरण जोड़ता है, इसलिए केवल पासवर्ड चोरी हो जाने पर भी खाता अनधिकृत पहुँच से सुरक्षित रहता है।"},
    {"instruction": "बैकअप और रिकवरी योजना सुरक्षा का जरूरी हिस्सा क्यों है?", "input": "", "output": "किसी त्रुटि, हार्डवेयर खराबी या रैनसमवेयर घटना के बाद नियमित एन्क्रिप्टेड बैकअप से डेटा और सेवा सुरक्षित रूप से वापस लाई जा सकती है।"},
    {"instruction": "सीक्रेट स्कैनिंग (Secret Scanning) क्या करती है?", "input": "", "output": "यह कोड और कमिट इतिहास को जांचकर अनजाने में छूटे हुए टोकन, API कुंजी या निजी पासवर्ड को तुरंत पहचानने में मदद करती है।"},
    {"instruction": "एंड्रॉयड ऐप में न्यूनतम Permissions मांगना क्यों बेहतर है?", "input": "", "output": "केवल जरूरी अनुमतियाँ मांगने से उपयोगकर्ता की गोपनीयता सुरक्षित रहती है और ऐप पर भरोसा बढ़ता है।"},
    {"instruction": "कंटेनर को Root उपयोगकर्ता के बजाय Non-Root से चलाने का क्या लाभ है?", "input": "", "output": "Non-Root उपयोगकर्ता से चलाने पर यदि ऐप में कोई बग आ भी जाए, तो हमलावर या प्रक्रिया को होस्ट सिस्टम के पूरे अधिकार नहीं मिल पाते।"},
    {"instruction": "सुरक्षा रिपोर्ट लिखते समय CVSS या गंभीरता स्तर क्यों जोड़ा जाता है?", "input": "", "output": "गंभीरता स्तर से टीम को प्राथमिकता तय करने में मदद मिलती है ताकि सबसे बड़े जोखिम को सबसे पहले ठीक किया जाए।"},
    {"instruction": "आउटबाउंड डेटा फिल्टरिंग एजेंट की सुरक्षा में कैसे मदद करती है?", "input": "", "output": "यह सुनिश्चित करती है कि एजेंट केवल अधिकृत सेवाओं से संपर्क करे और अनजाने में स्थानीय फ़ाइलें या संवेदनशील जानकारी बाहर न भेजे।"},
    {"instruction": "Zero Trust सुरक्षा मॉडल का सरल सिद्धांत क्या है?", "input": "", "output": "Zero Trust का सिद्धांत है: कभी स्वतः भरोसा न करें, हर अनुरोध, पहचान और अनुमति की हर बार पुष्टि करें।"},
    {"instruction": "सुरक्षित कोड रिव्यू में क्या सबसे पहले देखना चाहिए?", "input": "", "output": "ऑथेंटिकेशन, इनपुट वैलिडेशन, सीक्रेट मैनेजमेंट, फ़ाइल पथ सुरक्षा और एरर हैंडलिंग की सबसे पहले जांच करनी चाहिए।"},
]

REAL_WORLD_BUGFIX_EXAMPLES: List[Dict[str, str]] = [
    {"instruction": "Python में IndexError: list index out of range कैसे ठीक करें? हिंदी में कारण व कोड दो।", "input": "", "output": "कारण: जब सूची में मौजूद लंबाई से बड़ा इंडेक्स मांगा जाता है। समाधान:\n```python\nitems = ['क', 'ख']\nval = items[2] if len(items) > 2 else 'डिफ़ॉल्ट'\n```\nइंडेक्स पहुँचने से पहले हमेशा `len()` जांचें।"},
    {"instruction": "Python में TypeError: unsupported operand type(s) for +: 'int' and 'str' का हल बताओ।", "input": "", "output": "कारण: संख्या और टेक्स्ट को सीधे जोड़ना। समाधान:\n```python\nage = 20\nmsg = 'उम्र: ' + str(age)\n```\nया f-string उपयोग करें: `f'उम्र: {age}'`।"},
    {"instruction": "Python में AttributeError: 'NoneType' object has no attribute 'strip' क्यों आता है?", "input": "", "output": "कारण: जब कोई वेरिएबल `None` हो और उस पर स्ट्रिंग मेथड कॉल किया जाए। समाधान:\n```python\ntext = (raw_text or '').strip()\n```"},
    {"instruction": "Python में UnicodeDecodeError होने पर UTF-8 फ़ाइल सुरक्षित कैसे पढ़ें?", "input": "", "output": "कारण: सिस्टम डिफ़ॉल्ट एन्कोडिंग UTF-8 न होना। समाधान:\n```python\nwith open('notes.txt', encoding='utf-8', errors='replace') as f:\n    data = f.read()\n```"},
    {"instruction": "Linux या Termux में Permission denied एरर आए तो स्क्रिप्ट कैसे जांचें?", "input": "", "output": "पहले `ls -l script.sh` से अनुमति देखें। यदि केवल अपनी स्क्रिप्ट चलाने योग्य बनानी हो, तो `chmod +x script.sh` चलाकर `./script.sh` से चलाएँ।"},
    {"instruction": "Android में OutOfMemoryError (4 GB RAM) से बचने का सबसे असरदार उपाय क्या है?", "input": "", "output": "बड़ी फ़ाइलों या मॉडलों को पूरी तरह RAM में लोड न करें। स्ट्रीमिंग/चंकिंग उपयोग करें, अनावश्यक ऑब्जेक्ट हटाएँ और भारी AI कार्य केवल क्लाउड GPU पर चलाएँ।"},
    {"instruction": "Git में detached HEAD स्थिति में सुरक्षित रूप से नई ब्रांच कैसे बनाएँ?", "input": "", "output": "```bash\ngit checkout -b feature/save-my-work\n```\nइससे वर्तमान कमिट सुरक्षित रूप से नई नाम वाली ब्रांच पर आ जाता है।"},
    {"instruction": "Python में ZeroDivisionError से बचने का साफ तरीका लिखो।", "input": "", "output": "```python\ndef safe_div(a, b):\n    return a / b if b != 0 else 0\n```\nभाग देने से पहले हर (denominator) शून्य न होने की जांच करें।"},
    {"instruction": "JavaScript में Cannot read properties of undefined कैसे ठीक करें?", "input": "", "output": "Optional chaining (`?.`) और डिफ़ॉल्ट मान (`??`) उपयोग करें:\n```javascript\nconst title = data?.video?.title ?? 'अनाम';\n```"},
    {"instruction": "Python में json.dumps() से हिंदी अक्षर \\u0915 जैसे क्यों दिखते हैं और इसे कैसे ठीक करें?", "input": "", "output": "डिफ़ॉल्ट रूप से `ensure_ascii=True` होता है। इसे `ensure_ascii=False` सेट करें:\n```python\njson.dumps(data, ensure_ascii=False)\n```"},
    {"instruction": "Bash में वेरिएबल में स्पेस होने पर कमांड टूट जाए तो क्या करें?", "input": "", "output": "वेरिएबल को हमेशा डबल कोट्स में रखें:\n```bash\ncp \"$src_file\" \"$dst_dir/\"\n```"},
    {"instruction": "Python में ModuleNotFoundError आने पर सबसे पहले क्या जांचें?", "input": "", "output": "जांचें कि सही Python वर्ज़न या virtual environment सक्रिय है (`which python3` / `python3 -m pip list`) और पैकेज उसी इंटरप्रेटर में इंस्टॉल है।"},
    {"instruction": "HTTP 429 Too Many Requests एरर आने पर स्मार्ट एजेंट क्या करे?", "input": "", "output": "तुरंत बार-बार अनुरोध न भेजें। Exponential backoff के साथ थोड़ा इंतज़ार करें या सुरक्षित Auto-Fallback प्रोवाइडर (जैसे KikiVoice से Google Colab) पर स्विच करें।"},
    {"instruction": "Python में Mutable Default Argument बग क्या है और इसे कैसे सुधारें?", "input": "", "output": "डिफ़ॉल्ट में `[]` या `{}` न दें, बल्कि `None` दें:\n```python\ndef add_item(item, bucket=None):\n    if bucket is None:\n        bucket = []\n    bucket.append(item)\n    return bucket\n```"},
    {"instruction": "Linux में डिस्क स्पेस कौन-सा फ़ोल्डर घेर रहा है यह कैसे देखें?", "input": "", "output": "```bash\ndu -sh * | sort -h\n```\nऔर कुल खाली स्थान देखने के लिए `df -h` चलाएँ।"},
]

OFFICIAL_DOCS_EXAMPLES: List[Dict[str, str]] = [
    {"instruction": "Python आधिकारिक दस्तावेज़ के अनुसार List और Tuple में मुख्य अंतर क्या है?", "input": "", "output": "List mutable (बदली जा सकने वाली) होती है, जबकि Tuple immutable (अपरिवर्तनीय) होती है और सुरक्षित कुंजी या स्थिर रिकॉर्ड के लिए बेहतर मानी जाती है।"},
    {"instruction": "Python में context manager (`with` स्टेटमेंट) क्यों अनुशंसित है?", "input": "", "output": "`with` ब्लॉक समाप्त होते ही फ़ाइल या नेटवर्क संसाधन अपने आप बंद हो जाते हैं, चाहे बीच में कोई एरर ही क्यों न आ जाए।"},
    {"instruction": "Python में dict.get() और dict.setdefault() में क्या अंतर है?", "input": "", "output": "`get(k, d)` केवल डिफ़ॉल्ट मान लौटाता है और डिक्शनरी नहीं बदलता; जबकि `setdefault(k, d)` कुंजी न होने पर उसे डिक्शनरी में जोड़ भी देता है।"},
    {"instruction": "Python pathlib.Path का उपयोग os.path से बेहतर क्यों माना जाता है?", "input": "", "output": "`pathlib.Path` ऑब्जेक्ट-ओरिएंटेड, साफ़ और क्रॉस-प्लेटफ़ॉर्म है तथा `.read_text()`, `.exists()`, `.rglob()` जैसे आसान मेथड देता है।"},
    {"instruction": "MDN के अनुसार HTTP GET और POST में मुख्य अंतर क्या है?", "input": "", "output": "GET का उपयोग डेटा पढ़ने के लिए किया जाता है (सुरक्षित व idempotent), जबकि POST का उपयोग नया डेटा भेजने या सर्वर पर बदलाव करने के लिए किया जाता है।"},
    {"instruction": "MDN के अनुसार JavaScript में async/await का क्या लाभ है?", "input": "", "output": "`async/await` Promises को पढ़ने में आसान सिंक्रोनस शैली में लिखने देता है और `try-catch` से एरर हैंडलिंग सीधी हो जाती है।"},
    {"instruction": "Linux man page के अनुसार `grep -rn` का क्या कार्य है?", "input": "", "output": "`-r` सभी सब-डायरेक्टरी में खोजता है और `-n` मिलान वाली पंक्ति की सही संख्या (line number) दिखाता है।"},
    {"instruction": "Linux में `curl -fsSL` के चारों फ़्लैग क्या करते हैं?", "input": "", "output": "`-f` HTTP एरर पर असफल लौटता है, `-s` प्रोग्रेस मीटर छिपाता है, `-S` एरर आने पर संदेश दिखाता है और `-L` रीडायरेक्ट का पालन करता है।"},
    {"instruction": "Python में `re.sub()` का सुरक्षित उपयोग कैसे होता है?", "input": "", "output": "`re.sub(pattern, replacement, text)` पैटर्न से मेल खाने वाले हर हिस्से को बदलता है; कच्चे पैटर्न के लिए हमेशा raw string `r'...'` का उपयोग करें।"},
    {"instruction": "Python में `dataclasses` का उपयोग कब करें?", "input": "", "output": "जब केवल संरचित डेटा रखने वाली हल्की क्लास बनानी हो और `__init__`, `__repr__`, तुलना मेथड अपने आप चाहिए हों।"},
]


def main() -> None:
    rows: List[Dict[str, str]] = []
    # 1. Include previous super_agent_skill_dataset.jsonl (164 rows: Identity, @MahaPauranik, ARTEX defensive, CineCode debug, JSON tool-calls)
    if PREV_DS.exists():
        for line in PREV_DS.read_text(encoding="utf-8").splitlines():
            if line.strip():
                rows.append(json.loads(line))
    # 2. Extra defensive security concepts (especially open ports Q&A - 2x weight)
    rows.extend(EXTRA_DEFENSIVE_SECURITY)
    rows.extend(EXTRA_DEFENSIVE_SECURITY[:2])
    # 3. Real-world bug fixes (2x)
    rows.extend(REAL_WORLD_BUGFIX_EXAMPLES)
    rows.extend(REAL_WORLD_BUGFIX_EXAMPLES)
    # 4. Official docs concepts (2x)
    rows.extend(OFFICIAL_DOCS_EXAMPLES)
    rows.extend(OFFICIAL_DOCS_EXAMPLES)

    OUT_DS.parent.mkdir(parents=True, exist_ok=True)
    with OUT_DS.open("w", encoding="utf-8") as fh:
        for r in rows:
            fh.write(json.dumps(r, ensure_ascii=False) + "\n")
    print(f"Saved {len(rows)} records to {OUT_DS} ({OUT_DS.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
