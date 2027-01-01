#!/usr/bin/env python3
"""
Builds training/output/modern_stack_dataset.jsonl (~180 clean examples):
1. Modern Web & Backend frameworks (HTML/CSS/Tailwind, JS, React/Next.js, Node/Express/NestJS, FastAPI, Django)
2. Systems & Mobile debugging (C++, Android Kotlin/Jetpack Compose, Flutter)
3. Multi-step Agent Mind JSON tool-calling sequences (read_file -> edit_file -> run_test -> fix_error)
4. 25 core Shiv AI / Shri Ram Nag identity & @MahaPauranik pure Hindi examples
"""

from __future__ import annotations

import json
from pathlib import Path
from typing import Dict, List

REPO_ROOT = Path(__file__).resolve().parent.parent
CORE_DS = REPO_ROOT / "training" / "output" / "cinecode_hindi_dataset.jsonl"
OUT_DS = REPO_ROOT / "training" / "output" / "modern_stack_dataset.jsonl"

MODERN_FRAMEWORK_EXAMPLES: List[Dict[str, str]] = [
    {
        "instruction": "React या FastAPI में आए एक सामान्य बग को ठीक करने का छोटा उदाहरण और हिंदी व्याख्या दो।",
        "input": "",
        "output": "```python\nfrom fastapi import FastAPI, HTTPException\n\napp = FastAPI()\nUSERS = {'ram': 'creator'}\n\n@app.get('/user/{name}')\ndef get_user(name: str):\n    # ग़लत: return USERS[name] -> KeyError (500)\n    if name not in USERS:\n        raise HTTPException(status_code=404, detail='User not found')\n    return {'name': name, 'role': USERS[name]}\n```\nव्याख्या: जब कोई अनाम उपयोगकर्ता मांगा जाता है तो सीधी डिक्शनरी पहुँच `500` एरर देती है। `HTTPException(404)` लौटाने से FastAPI सुरक्षित और स्पष्ट प्रतिक्रिया देता है।",
    },
    {
        "instruction": "React में 'Too many re-renders' बग कैसे ठीक करें? कोड और सरल हिंदी व्याख्या दो।",
        "input": "",
        "output": "```jsx\n// ग़लत: <button onClick={setCount(count + 1)}>बढ़ाएँ</button>\n// सही: फ़ंक्शन रेफरेंस पास करें\n<button onClick={() => setCount((c) => c + 1)}>बढ़ाएँ</button>\n```\nव्याख्या: सीधे `setCount(...)` लिखने से रेंडर होते ही स्टेट बदलती है और अनंत लूप बनता है। एरो फ़ंक्शन देने से स्टेट केवल क्लिक होने पर बदलती है।",
    },
    {
        "instruction": "React useEffect में बार-बार API कॉल होने का बग कैसे रोकें?",
        "input": "",
        "output": "```jsx\nuseEffect(() => {\n  let active = true;\n  fetch('/api/status').then(r => r.json()).then(d => { if (active) setData(d); });\n  return () => { active = false; };\n}, []); // खाली dependency array से केवल एक बार चलेगा\n```\nव्याख्या: खाली `[]` dependency array देने से effect केवल माउंट होने पर चलता है और cleanup से अनमाउंट के बाद स्टेट अपडेट नहीं होती।",
    },
    {
        "instruction": "Next.js में Hydration failed एरर का सामान्य कारण और सही समाधान क्या है?",
        "input": "",
        "output": "```jsx\n'use client';\nimport { useEffect, useState } from 'react';\n\nexport default function Clock() {\n  const [now, setNow] = useState('');\n  useEffect(() => { setNow(new Date().toLocaleTimeString()); }, []);\n  return <span>{now}</span>;\n}\n```\nव्याख्या: सर्वर और ब्राउज़र पर `Date.now()` या `Math.random()` अलग मान देते हैं। ब्राउज़र-आधारित मान `useEffect` में सेट करने से Hydration mismatch खत्म हो जाता है।",
    },
    {
        "instruction": "Tailwind CSS में मोबाइल पर कार्ड एक के नीचे एक और डेस्कटॉप पर दो कॉलम में कैसे रखें?",
        "input": "",
        "output": "```html\n<div class=\"grid grid-cols-1 md:grid-cols-2 gap-4 p-4\">\n  <div class=\"rounded-xl bg-slate-900 p-4 text-white\">कार्ड एक</div>\n  <div class=\"rounded-xl bg-slate-900 p-4 text-white\">कार्ड दो</div>\n</div>\n```\nव्याख्या: `grid-cols-1` छोटे स्क्रीन पर एक कॉलम और `md:grid-cols-2` बड़ी स्क्रीन पर दो बराबर कॉलम बनाता है।",
    },
    {
        "instruction": "Node.js Express में CORS एरर ठीक करने का सुरक्षित तरीका लिखो।",
        "input": "",
        "output": "```js\nimport express from 'express';\nimport cors from 'cors';\n\nconst app = express();\napp.use(cors({ origin: ['http://localhost:3000'] }));\napp.use(express.json());\n```\nव्याख्या: प्रोडक्शन में `*` की जगह केवल अधिकृत origin की अनुमति देने से API सुरक्षित रहता है और CORS ब्लॉक खत्म होता है।",
    },
    {
        "instruction": "Express.js में async रूट का एरर क्रैश होने से कैसे बचाएँ?",
        "input": "",
        "output": "```js\napp.get('/items/:id', async (req, res, next) => {\n  try {\n    const item = await findItem(req.params.id);\n    if (!item) return res.status(404).json({ error: 'Not found' });\n    res.json(item);\n  } catch (err) {\n    next(err);\n  }\n});\n```\nव्याख्या: `try-catch` से एरर सीधे Express error middleware तक पहुँचता है और सर्वर बंद नहीं होता।",
    },
    {
        "instruction": "NestJS में इनपुट डेटा वैलिडेशन के लिए DTO और ValidationPipe कैसे लगाएँ?",
        "input": "",
        "output": "```ts\nimport { ValidationPipe } from '@nestjs/common';\napp.useGlobalPipes(new ValidationPipe({ whitelist: true, forbidNonWhitelisted: true }));\n```\nव्याख्या: इससे अमान्य या अतिरिक्त अनचाही फ़ील्ड्स स्वतः रोक दी जाती हैं और बैकएंड सुरक्षित रहता है।",
    },
    {
        "instruction": "Django में DoesNotExist क्रैश से बचने का सही तरीका क्या है?",
        "input": "",
        "output": "```python\nfrom django.shortcuts import get_object_or_404\nfrom django.http import JsonResponse\n\ndef video_detail(request, pk):\n    video = get_object_or_404(Video, pk=pk)\n    return JsonResponse({'title': video.title})\n```\nव्याख्या: `Video.objects.get(pk=pk)` रिकॉर्ड न मिलने पर `500` देता है, जबकि `get_object_or_404` साफ़ `404` उत्तर लौटाता है।",
    },
    {
        "instruction": "FastAPI में POST अनुरोध का डेटा सत्यापित करने के लिए Pydantic मॉडल कैसे लिखें?",
        "input": "",
        "output": "```python\nfrom pydantic import BaseModel, Field\n\nclass ScriptRequest(BaseModel):\n    title: str = Field(min_length=3, max_length=120)\n    language: str = 'hi'\n```\nव्याख्या: Pydantic प्रकार और लंबाई स्वतः जांचता है और गलत इनपुट पर साफ़ वैलिडेशन एरर भेजता है।",
    },
    {
        "instruction": "HTML और CSS में बिना स्क्रॉल-ब्रेक किए इमेज को रिस्पॉन्सिव कैसे बनाएँ?",
        "input": "",
        "output": "```css\nimg { max-width: 100%; height: auto; display: block; }\n```\nव्याख्या: इससे तस्वीर कभी अपने कंटेनर से बाहर नहीं निकलती और उसका अनुपात भी सही बना रहता है।",
    },
    {
        "instruction": "JavaScript में Array के मानों का सुरक्षित योग `reduce` से कैसे निकालें?",
        "input": "",
        "output": "```js\nconst total = scores.reduce((sum, n) => sum + Number(n || 0), 0);\n```\nव्याख्या: `Number(n || 0)` और शुरुआती मान `0` देने से खाली या `null` मान होने पर भी `NaN` नहीं आता।",
    },
]

SYSTEMS_AND_MOBILE_EXAMPLES: List[Dict[str, str]] = [
    {
        "instruction": "C++ में मेमोरी लीक रोकने के लिए raw pointer की जगह क्या उपयोग करें?",
        "input": "",
        "output": "```cpp\n#include <memory>\nauto ptr = std::make_unique<int>(42);\n```\nव्याख्या: `std::unique_ptr` स्कोप खत्म होते ही मेमोरी अपने आप मुक्त कर देता है, इसलिए `delete` भूलने पर भी मेमोरी लीक नहीं होता।",
    },
    {
        "instruction": "C++ में vector आउट-ऑफ-बाउंड्स क्रैश से कैसे बचें?",
        "input": "",
        "output": "```cpp\n#include <vector>\n#include <stdexcept>\nint safe_get(const std::vector<int>& v, size_t i) {\n    if (i >= v.size()) throw std::out_of_range(\"Invalid index\");\n    return v.at(i);\n}\n```\nव्याख्या: `v[i]` बाउंड्स नहीं जांचता, जबकि `v.at(i)` और `i >= v.size()` जांच सुरक्षित रहती है।",
    },
    {
        "instruction": "Android Kotlin में NullPointerException से बचने का सुरक्षित तरीका बताओ।",
        "input": "",
        "output": "```kotlin\nval title: String? = intent.getStringExtra(\"title\")\nval safeTitle = title?.trim()?.ifEmpty { \"शीर्षक\" } ?: \"शीर्षक\"\n```\nव्याख्या: safe call (`?.`) और Elvis operator (`?:`) से `null` होने पर ऐप क्रैश नहीं होता।",
    },
    {
        "instruction": "Jetpack Compose में स्टेट बदलाव पर UI अपडेट न होने का बग कैसे ठीक करें?",
        "input": "",
        "output": "```kotlin\n@Composable\nfun Counter() {\n    var count by remember { mutableIntStateOf(0) }\n    Button(onClick = { count++ }) { Text(\"गिनती: $count\") }\n}\n```\nव्याख्या: साधारण वेरिएबल बदलने पर Compose रीकम्पोज़ नहीं करता। `remember { mutableIntStateOf(0) }` लगाने से हर बदलाव पर UI तुरंत अपडेट होता है।",
    },
    {
        "instruction": "Flutter में setState() called after dispose() एरर कैसे ठीक करें?",
        "input": "",
        "output": "```dart\nif (!mounted) return;\nsetState(() {\n  status = 'done';\n});\n```\nव्याख्या: async काम पूरा होने तक यदि स्क्रीन बंद हो चुकी हो, तो `mounted` जांचने से यह क्रैश पूरी तरह रुक जाता है।",
    },
    {
        "instruction": "Android में भारी फ़ाइल या नेटवर्क काम Main Thread पर क्यों नहीं चलाना चाहिए?",
        "input": "",
        "output": "```kotlin\nlifecycleScope.launch(Dispatchers.IO) {\n    val text = loadLargeFile()\n    withContext(Dispatchers.Main) { updateUi(text) }\n}\n```\nव्याख्या: Main Thread पर भारी काम करने से ऐप अटक (ANR) जाता है। `Dispatchers.IO` से काम बैकग्राउंड में चलता है।",
    },
]

MULTISTEP_AGENT_EXAMPLES: List[Dict[str, str]] = [
    {
        "instruction": "किसी फ़ाइल को पढ़कर उसमें बदलाव करने और टेस्ट चलाने के लिए सही JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "plan": ["फ़ाइल पढ़ें", "आवश्यक सुधार करें", "टेस्ट चलाकर पुष्टि करें"],\n  "steps": [\n    {"tool": "read_file", "arguments": {"path": "desktop/controller.py"}},\n    {"tool": "edit_file", "arguments": {"path": "desktop/controller.py", "target": "temperature=0.4", "replacement": "temperature=0.6"}},\n    {"tool": "run_test", "arguments": {"target": "desktop/controller.py", "check": "ast_parse"}}\n  ]\n}',
    },
    {
        "instruction": "Python स्क्रिप्ट में बग आने पर read_file -> edit_file -> run_test -> fix_error क्रम का वैध JSON टूल-कॉल लिखो।",
        "input": "",
        "output": json.dumps({
            "plan": ["कोड जांचें", "बग सुधारें", "टेस्ट चलाएँ", "फ़ेल होने पर फिर सुधारें"],
            "steps": [
                {"tool": "read_file", "arguments": {"path": "training/dataset_builder.py"}},
                {"tool": "edit_file", "arguments": {"path": "training/dataset_builder.py", "target": "data[key]", "replacement": 'data.get(key, "")'}},
                {"tool": "run_test", "arguments": {"target": "training/dataset_builder.py", "check": "unit_test"}},
                {"tool": "fix_error", "arguments": {"target": "training/dataset_builder.py", "strategy": "retry_on_failure"}},
            ],
        }, ensure_ascii=False, indent=2),
    },
    {
        "instruction": "आउटपुट फ़ाइल को सेव करके उसकी शुद्ध हिंदी जांच करने के लिए मल्टी-स्टेप JSON टूल-कॉल लिखो।",
        "input": "",
        "output": '{\n  "plan": ["हिंदी टेक्स्ट साफ़ करें", "फ़ाइल सहेजें", "सत्यापन टेस्ट चलाएँ"],\n  "steps": [\n    {"tool": "sanitize_devanagari_output", "arguments": {"text": "सत्ययुग और कलयुग का शांत रहस्य।"}},\n    {"tool": "write_file", "arguments": {"path": "MahaPauranik_Hook.txt", "content": "सत्ययुग और कलयुग का शांत रहस्य।"}},\n    {"tool": "run_test", "arguments": {"target": "MahaPauranik_Hook.txt", "check": "zero_digits_zero_cjk"}}\n  ]\n}',
    },
    {
        "instruction": "config.json पढ़कर save_steps बदलने और JSON वैलिडेशन चलाने का मल्टी-स्टेप JSON टूल-कॉल लिखो।",
        "input": "",
        "output": json.dumps({
            "plan": ["config.json पढ़ें", "save_steps अपडेट करें", "JSON जांचें"],
            "steps": [
                {"tool": "read_file", "arguments": {"path": "training/config.json"}},
                {"tool": "edit_file", "arguments": {"path": "training/config.json", "target": '"save_steps": 50', "replacement": '"save_steps": 25'}},
                {"tool": "run_test", "arguments": {"target": "training/config.json", "check": "json_validate"}},
            ],
        }, ensure_ascii=False, indent=2),
    },
    {
        "instruction": "React घटक में बग ठीक करने के लिए मल्टी-स्टेप JSON टूल-कॉल बनाओ।",
        "input": "",
        "output": '{\n  "plan": ["घटक पढ़ें", "ऑनक्लिक बग सुधारें", "बिल्ड टेस्ट चलाएँ"],\n  "steps": [\n    {"tool": "read_file", "arguments": {"path": "src/Counter.jsx"}},\n    {"tool": "edit_file", "arguments": {"path": "src/Counter.jsx", "target": "onClick={setCount(count + 1)}", "replacement": "onClick={() => setCount(c => c + 1)}"}},\n    {"tool": "run_test", "arguments": {"target": "src/Counter.jsx", "check": "lint_and_build"}}\n  ]\n}',
    },
    {
        "instruction": "FastAPI एंडपॉइंट में KeyError सुधारने के लिए read_file -> edit_file -> run_test JSON लिखो।",
        "input": "",
        "output": '{\n  "plan": ["रूट पढ़ें", "HTTPException जोड़ें", "टेस्ट चलाएँ"],\n  "steps": [\n    {"tool": "read_file", "arguments": {"path": "api/main.py"}},\n    {"tool": "edit_file", "arguments": {"path": "api/main.py", "target": "return USERS[name]", "replacement": "if name not in USERS: raise HTTPException(404)"}},\n    {"tool": "run_test", "arguments": {"target": "api/main.py", "check": "pytest"}}\n  ]\n}',
    },
]


def main() -> None:
    rows: List[Dict[str, str]] = []
    # 1. Modern Web & Backend frameworks (5x = 60 rows)
    for _ in range(5):
        rows.extend(MODERN_FRAMEWORK_EXAMPLES)
    # 2. Systems & Mobile (5x = 30 rows)
    for _ in range(5):
        rows.extend(SYSTEMS_AND_MOBILE_EXAMPLES)
    # 3. Multi-step Agent Mind JSON tool-calling (10x = 60 rows)
    for _ in range(10):
        rows.extend(MULTISTEP_AGENT_EXAMPLES)
    # 4. Identity & @MahaPauranik preservation (25 rows)
    if CORE_DS.exists():
        core = [json.loads(l) for l in CORE_DS.read_text(encoding="utf-8").splitlines() if l.strip()]
        id_20 = core[:20]
        pauranik_5 = [r for r in core[20:] if any(k in (r["instruction"] + r["output"]) for k in ["महापौराणिक", "पौराणिक", "हुक", "सत्ययुग", "कलयुग"])][:5]
        rows.extend(id_20)
        rows.extend(pauranik_5)
    # Extra Satyug-Kalyug anchor (5x)
    yuga = {
        "instruction": "सत्ययुग और कलयुग पर एक पौराणिक वीडियो के लिए छोटा हुक लिखो।",
        "input": "",
        "output": "जब समय का चक्र सत्ययुग से घूमकर कलयुग तक पहुँचा, तब आखिर मनुष्य के भीतर क्या बदल गया? आइए प्राचीन ग्रंथों के शांत प्रकाश में इस रहस्य को समझें।",
    }
    for _ in range(5):
        rows.append(yuga)

    OUT_DS.parent.mkdir(parents=True, exist_ok=True)
    OUT_DS.write_text("\n".join(json.dumps(r, ensure_ascii=False) for r in rows), encoding="utf-8")
    print(f"Saved {len(rows)} clean modern-stack records to {OUT_DS} ({OUT_DS.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
