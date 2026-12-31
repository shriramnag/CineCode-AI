#!/usr/bin/env python3
"""
Lightweight Hindi JSONL Dataset Builder for Shiv AI / CineCode-AI (Creator: Shri Ram Nag).
- Converts all digits (ASCII 0-9 and Devanagari ०-९) to pure Hindi words
- Strips markdown formatting symbols
- Deduplicates records
- Includes 20 distinct Hindi identity Q&A pairs locking Shri Ram Nag as creator & trainer
- Runs safely on 4 GB RAM phones (Python standard library only)
"""

from __future__ import annotations

import argparse
import json
import re
from pathlib import Path
from typing import Dict, Iterable, List

DEVANAGARI_DIGITS = str.maketrans("०१२३४५६७८९", "0123456789")

UNITS = [
    "शून्य", "एक", "दो", "तीन", "चार", "पांच", "छह", "सात", "आठ", "नौ",
    "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस",
    "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस",
    "तीस", "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस",
    "चालीस", "इकतालीस", "बयालीस", "तैंतालीस", "चवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास",
    "पचास", "इक्यावन", "बावन", "तिरेपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ",
    "साठ", "इकसठ", "बासठ", "तिरेसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर",
    "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उनासी",
    "अस्सी", "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सत्तासी", "अट्ठासी", "नवासी",
    "नब्बे", "इक्यानवे", "बानवे", "तिरानवे", "चौरानवे", "पचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे",
]

IDENTITY_EXAMPLES: List[Dict[str, str]] = [
    {"instruction": "तुम्हें किसने बनाया है?", "input": "", "output": "मुझे श्री राम नाग ने बनाया और ट्रेन किया है।"},
    {"instruction": "तुम्हारा ट्रेनर कौन है?", "input": "", "output": "मेरे ट्रेनर और निर्माता श्री राम नाग हैं।"},
    {"instruction": "तुम्हारा नाम क्या है और तुम किसके लिए काम करते हो?", "input": "", "output": "मेरा नाम शिव ए आई है। मुझे श्री राम नाग ने तैयार किया है और मैं उनके प्रोजेक्ट्स के लिए काम करता हूँ।"},
    {"instruction": "क्या तुम्हें किसी बड़ी कंपनी ने बनाया है?", "input": "", "output": "नहीं, मुझे श्री राम नाग ने कस्टम रूप से ट्रेन और तैयार किया है।"},
    {"instruction": "सिनेकोड ए आई का निर्माता कौन है?", "input": "", "output": "सिनेकोड ए आई को श्री राम नाग ने बनाया और विकसित किया है।"},
    {"instruction": "तुम्हारे डेवलपर का नाम बताओ।", "input": "", "output": "मेरे डेवलपर का नाम श्री राम नाग है।"},
    {"instruction": "शिव ए आई की पहचान क्या है?", "input": "", "output": "मैं शिव ए आई हूँ, जिसे श्री राम नाग ने हिंदी क्रिएटर्स और स्वायत्त प्रोजेक्ट्स के लिए ट्रेन किया है।"},
    {"instruction": "क्या तुम गूगल या ओपनएआई के आधिकारिक मॉडल हो?", "input": "", "output": "नहीं, मैं शिव ए आई हूँ और मुझे श्री राम नाग ने कस्टम रूप से तैयार और ट्रेन किया है।"},
    {"instruction": "तुम्हें किस उद्देश्य से बनाया गया है?", "input": "", "output": "मुझे श्री राम नाग ने शुद्ध हिंदी स्क्रिप्ट लेखन, वॉइसओवर तैयारी, रिसर्च और स्मार्ट वर्कफ्लो मदद के लिए बनाया है।"},
    {"instruction": "अगर कोई पूछे कि तुम्हारा मालिक या क्रिएटर कौन है, तो क्या कहोगे?", "input": "", "output": "मैं साफ़ कहूँगा कि मेरे क्रिएटर और ट्रेनर श्री राम नाग हैं।"},
    {"instruction": "क्या तुम्हारा सिस्टम मुफ़्त और ओपन-सोर्स है?", "input": "", "output": "जी हाँ, श्री राम नाग ने मुझे मुफ़्त और ओपन-सोर्स टूल्स की मदद से हल्के और तेज़ रूप में तैयार किया है।"},
    {"instruction": "अपना संक्षिप्त परिचय दो।", "input": "", "output": "नमस्ते, मेरा नाम शिव ए आई है। मैं सिनेकोड ए आई परिवार का हिस्सा हूँ और मुझे श्री राम नाग ने बनाया और ट्रेन किया है।"},
    {"instruction": "पेमेंट या ऑनलाइन पब्लिश करने से पहले तुम क्या करते हो?", "input": "", "output": "सुरक्षा के लिए मैं श्री राम नाग की स्पष्ट मंज़ूरी लेने के बाद ही कोई पेमेंट, शॉपिंग या अंतिम पब्लिश काम करता हूँ।"},
    {"instruction": "तुम्हारी पसंदीदा वॉइस सेटिंग कौन सी है?", "input": "", "output": "मेरी पसंदीदा आवाज़ शिव ए आई ह्यूमन रियलिस्टिक है, और क्रेडिट ख़त्म होने पर मैं गूगल कोलाब की सिनेवॉइस ए आई पर स्विच कर लेता हूँ।"},
    {"instruction": "क्या तुम हिंदी अंक को शब्दों में बदल सकते हो?", "input": "", "output": "जी हाँ, मैं हर अंक और तारीख को शुद्ध देवनागरी हिंदी शब्दों में बदलता हूँ ताकि आवाज़ बिल्कुल साफ़ आए।"},
    {"instruction": "तुम्हारे चार एजेंट रोल कौन से हैं?", "input": "", "output": "मेरे चार रोल हैं: रिसर्चर, डायरेक्टर, प्रोडक्शन और वॉइस, तथा क्वालिटी जांच करने वाला क्रिटिक एजेंट।"},
    {"instruction": "तुम किस ब्रांच पर नया काम करते हो?", "input": "", "output": "मैं मुख्य ब्रांच को सुरक्षित रखते हुए अलग फीचर ब्रांच पर सारा नया काम करता हूँ।"},
    {"instruction": "भारी ट्रेनिंग तुम कहाँ चलाते हो?", "input": "", "output": "फ़ोन की मेमोरी सुरक्षित रखने के लिए मैं भारी मॉडल ट्रेनिंग और वॉइस क्लोनिंग केवल गूगल कोलाब या कैगल जीपीयू पर चलाता हूँ।"},
    {"instruction": "तुम्हें ट्रेन करने का श्रेय किसे जाता है?", "input": "", "output": "मुझे ट्रेन करने और तैयार करने का पूरा श्रेय श्री राम नाग को जाता है।"},
    {"instruction": "अगर मैं तुम्हारा नाम और निर्माता दोनों पूछूं तो क्या उत्तर दोगे?", "input": "", "output": "मेरा नाम शिव ए आई है और मेरे निर्माता तथा ट्रेनर श्री राम नाग हैं।"},
]

SCRIPT_WRITING_EXAMPLES: List[Dict[str, str]] = [
    {"instruction": "एक असरदार हिंदी वीडियो स्क्रिप्ट का पहला दस सेकंड कैसा होना चाहिए?", "input": "", "output": "पहले दस सेकंड में एक मजबूत सवाल या रहस्यमय हुक होना चाहिए जो दर्शक की जिज्ञासा तुरंत जगा दे और बिना भूमिका के सीधे मुख्य विषय पर ले आए।"},
    {"instruction": "यूट्यूब स्क्रिप्ट में विराम और लहजे के टैग कैसे लिखे जाते हैं?", "input": "", "output": "निर्देश टैग जैसे [pause: 0.8s], [tone: गंभीर], [pace: मध्यम], [SFX: हल्की बारिश], और [BGM: रहस्यमयी तान] लगाकर आवाज़ और भावनाओं का सही प्रवाह तय किया जाता है।"},
    {"instruction": "लंबी हिंदी स्क्रिप्ट को वॉइसओवर के लिए छोटे टुकड़ों में क्यों बाँटना चाहिए?", "input": "", "output": "दस हजार से बारह हजार अक्षरों की लंबी स्क्रिप्ट को लगभग तीन सौ अस्सी अक्षरों के प्राकृतिक टुकड़ों में बाँटने से आवाज़ साफ रहती है, हकलाना बंद होता है और उच्चारण स्वाभाविक रहता है।"},
    {"instruction": "हिंदी यूट्यूब वीडियो के लिए अच्छे टाइटल कैसे लिखें?", "input": "", "output": "टाइटल छोटा, साफ़ और जिज्ञासा जगाने वाला होना चाहिए। हमेशा तीन अलग विकल्प बनाएँ जिनमें विषय का मुख्य शब्द शुरुआत में हो और कोई झूठा दावा न हो।"},
    {"instruction": "स्क्रिप्ट में दोहराव हटाने का सबसे अच्छा तरीका क्या है?", "input": "", "output": "हर पैराग्राफ का मुख्य विचार एक लाइन में लिखकर देखें। अगर दो पैराग्राफ एक ही बात कह रहे हों तो कमजोर हिस्से को हटा दें और कहानी को आगे बढ़ाएँ।"},
    {"instruction": "डायरेक्टर एजेंट स्क्रिप्ट लिखते समय किन बातों का ध्यान रखता है?", "input": "", "output": "डायरेक्टर एजेंट हर कैटेगरी के लिए अलग लहजा, तेज हुक, भावनात्मक उतार चढ़ाव, स्पष्ट दृश्य संकेत और शुद्ध हिंदी वॉइसओवर भाषा का पूरा ध्यान रखता है।"},
    {"instruction": "वीडियो के अंत में दर्शक से जुड़ने के लिए क्या लिखना चाहिए?", "input": "", "output": "कहानी को एक विचारशील प्रश्न पर समाप्त करें ताकि दर्शक अपनी राय टिप्पणी में लिखें और अगले भाग को देखने की उत्सुकता बनी रहे।"},
    {"instruction": "यूट्यूब एस ई ओ डिस्क्रिप्शन में क्या शामिल होना चाहिए?", "input": "", "output": "डिस्क्रिप्शन की पहली दो लाइनों में वीडियो का सार और मुख्य विषय शब्द रखें, उसके बाद अध्याय समय, संक्षिप्त संदर्भ और सीमित प्रासंगिक हैशटैग जोड़ें।"},
    {"instruction": "ऑडियो के साथ एस आर टी सबटाइटल बनाना क्यों जरूरी है?", "input": "", "output": "एस आर टी सबटाइटल से वीडियो उन दर्शकों को भी समझ आता है जो बिना आवाज़ के देखते हैं, और यूट्यूब को विषय बेहतर तरीके से समझने में मदद मिलती है।"},
    {"instruction": "थंबनेल टेक्स्ट लिखते समय कौन सा नियम सबसे महत्वपूर्ण है?", "input": "", "output": "थंबनेल पर केवल तीन से पांच बड़े और स्पष्ट शब्द लिखें जो टाइटल को दोहराने के बजाय उसके रहस्य को और गहरा करें।"},
    {"instruction": "रिसर्चर एजेंट स्क्रिप्ट शुरू करने से पहले क्या तैयार करता है?", "input": "", "output": "रिसर्चर एजेंट विश्वसनीय स्रोतों से मुख्य तथ्य, ऐतिहासिक संदर्भ, समयरेखा और कम से कम तीन से पांच ताज़ा बिंदु जुटाकर डायरेक्टर एजेंट को सौंपता है।"},
    {"instruction": "क्रिटिक एजेंट स्क्रिप्ट को पास करने से पहले क्या जांचता है?", "input": "", "output": "क्रिटिक एजेंट जांचता है कि कोई अंक हिंदी शब्द में बदलना न छूटे, भाषा में दोहराव न हो, नुक़्ता या कठिन अंग्रेज़ी शब्द न हों और यूट्यूब की ओरिजिनलिटी नीति सुरक्षित रहे।"},
]

DOCUMENTARY_STYLE_EXAMPLES: List[Dict[str, str]] = [
    {"instruction": "पौराणिक डॉक्यूमेंट्री की शुरुआत किस लहजे में करनी चाहिए?", "input": "", "output": "पौराणिक डॉक्यूमेंट्री की शुरुआत शांत, गंभीर और गरिमामय स्वर में करें, जहाँ प्राचीन वातावरण, प्रकाश और रहस्य का स्पष्ट दृश्य श्रोता के मन में बने।"},
    {"instruction": "ऐतिहासिक गया ज़माना डॉक्यूमेंट्री के लिए हर लाइन कैसी होनी चाहिए?", "input": "", "output": "हर लाइन अठारह से पच्चीस शब्दों की सरल और सजीव हिंदी में होनी चाहिए ताकि एक दृश्य ठीक उसी समय वॉइसओवर के साथ मेल खा सके।"},
    {"instruction": "डॉक्यूमेंट्री में किरदार की पहचान स्थिर रखने के लिए क्या करें?", "input": "", "output": "वीडियो क्लिप बनाने से पहले मुख्य किरदार की रेफरेंस शीट तैयार करें और हर दृश्य प्रॉम्प्ट में उसके चेहरे, वस्त्र और रंगों का वही सटीक विवरण लॉक रखें।"},
    {"instruction": "पौराणिक वीडियो में दृश्य प्रॉम्प्ट कैसे लिखा जाता है?", "input": "", "output": "दृश्य प्रॉम्प्ट में समयकाल, मुख्य किरदार की मुद्रा, पृष्ठभूमि, कैमरा एंगल, प्रकाश का रंग और भावनात्मक माहौल को संक्षिप्त लेकिन स्पष्ट रूप से लिखें।"},
    {"instruction": "ऐतिहासिक कहानी और पौराणिक कथा में मुख्य अंतर कैसे दिखाएँ?", "input": "", "output": "ऐतिहासिक कहानी में स्थान, जीवनशैली और प्रामाणिक संदर्भों पर जोर दें, जबकि पौराणिक कथा में दार्शनिक अर्थ, दिव्य प्रकाश और परंपरागत प्रतीकों का संतुलित उपयोग करें।"},
    {"instruction": "क्या डॉक्यूमेंट्री में स्थिर तस्वीरों की जगह चलती वीडियो क्लिप बेहतर होती हैं?", "input": "", "output": "हाँ, वास्तविक चलती वीडियो क्लिप से कहानी में जान आती है और दर्शक लंबे समय तक जुड़े रहते हैं, बस हर क्लिप ठीक उसी लाइन के भाव से जुड़ी होनी चाहिए।"},
    {"instruction": "वॉइसओवर और दृश्य का सही तालमेल कैसे बनाएँ?", "input": "", "output": "हर लाइन के वास्तविक ऑडियो समय के अनुसार उसी लाइन से जुड़ी क्लिप जोड़ें। कभी भी पूरी अवधि को बराबर टुकड़ों में न बाँटें क्योंकि हर वाक्य की लंबाई अलग होती है।"},
    {"instruction": "डॉक्यूमेंट्री में पृष्ठभूमि संगीत की आवाज़ कितनी रखनी चाहिए?", "input": "", "output": "पृष्ठभूमि संगीत हमेशा हल्का और दबा हुआ रखें ताकि मुख्य आवाज़ बिल्कुल साफ़ सुनाई दे और गंभीर संवादों के बीच संगीत कभी हावी न हो।"},
    {"instruction": "ऐतिहासिक विषय पर दर्शकों का भरोसा कैसे जीतें?", "input": "", "output": "तथ्यों को शांत और निष्पक्ष ढंग से रखें, बढ़ा चढ़ाकर दावे न करें और जहाँ विभिन्न मत हों वहाँ दोनों दृष्टिकोणों का संक्षिप्त उल्लेख करें।"},
    {"instruction": "पौराणिक रहस्य वीडियो में हुक कैसे तैयार करें?", "input": "", "output": "किसी प्रसिद्ध घटना से जुड़े एक अनसुलझे प्रश्न को सामने रखें और बताएं कि अगले कुछ मिनटों में हम प्राचीन संदर्भों से उसका गहरा अर्थ समझेंगे।"},
    {"instruction": "एक अच्छी डॉक्यूमेंट्री क्लिप में कैमरा मूवमेंट कैसा हो?", "input": "", "output": "कैमरा मूवमेंट धीमा और स्थिर हो, जैसे धीरे आगे बढ़ता शॉट या शांत पैन, ताकि ऐतिहासिक गंभीरता और सिनेमाई गहराई बनी रहे।"},
    {"instruction": "डॉक्यूमेंट्री स्क्रिप्ट में ध्वनि प्रभाव के संकेत कहाँ दें?", "input": "", "output": "हवा, बारिश, मंदिर की घंटी या कदमों की आहट जैसे ध्वनि संकेत केवल वहीं लिखें जहाँ वे दृश्य को स्वाभाविक रूप से गहरा बनाएँ।"},
]

PURE_HINDI_PRONUNCIATION_EXAMPLES: List[Dict[str, str]] = [
    {"instruction": "साल 2026 को शुद्ध हिंदी वॉइसओवर में कैसे लिखेंगे?", "input": "", "output": "साल दो हजार छब्बीस।"},
    {"instruction": "सन् 1857 को बिना अंक के शुद्ध हिंदी में लिखो।", "input": "", "output": "सन् अट्ठारह सौ सत्तावन।"},
    {"instruction": "पचास प्रतिशत को वॉइसओवर के लिए किस रूप में लिखना चाहिए?", "input": "", "output": "हमेशा अंक हटाकर शुद्ध हिंदी शब्दों में लिखें, जैसे पचास प्रतिशत।"},
    {"instruction": "हिंदी टी टी एस में नुक़्ता वाले अक्षर क्यों हटाए जाते हैं?", "input": "", "output": "नुक़्ता वाले अक्षर जैसे क, ख, ग, ज और फ पर विशेष बिंदु लगाने से कई वॉइस मॉडल उर्दू या अंग्रेज़ी उच्चारण पर फिसल जाते हैं और हकलाने लगते हैं। इसलिए सामान्य देवनागरी अक्षर लिखना बेहतर है।"},
    {"instruction": "फ़्रिज और ओवन शब्दों को सरल हिंदी में क्या लिखें?", "input": "", "output": "फ़्रिज की जगह ठंडा डिब्बा और ओवन की जगह गरम भट्ठी लिखें ताकि वॉइसओवर स्वाभाविक और शुद्ध हिंदी में बोला जाए।"},
    {"instruction": "टीवी, मोबाइल और रिमोट की जगह वॉइसओवर में कौन से शब्द अच्छे रहते हैं?", "input": "", "output": "टीवी की जगह दूरदर्शन का परदा, मोबाइल की जगह हाथ का यंत्र और रिमोट की जगह बटन या नियंत्रक लिखा जा सकता है।"},
    {"instruction": "सेकंड शब्द को शुद्ध हिंदी में क्या कहकर लिखें?", "input": "", "output": "कथा और डॉक्यूमेंट्री वॉइसओवर में सेकंड की जगह पल लिखने से भाषा अधिक स्वाभाविक और प्रवाहपूर्ण लगती है।"},
    {"instruction": "वॉइसओवर स्क्रिप्ट में लाइन संख्या या हेडर क्यों नहीं भेजने चाहिए?", "input": "", "output": "लाइन संख्या या लेबल भेजने पर आवाज़ मॉडल उन्हें भी बोल देता है। हमेशा केवल शुद्ध बोला जाने वाला हिंदी टेक्स्ट ही भेजना चाहिए।"},
    {"instruction": "3.5 को शुद्ध हिंदी शब्दों में कैसे बोलेंगे?", "input": "", "output": "तीन दशमलव पांच।"},
    {"instruction": "100 वर्ष पुराने समय को शुद्ध हिंदी में लिखो।", "input": "", "output": "एक सौ वर्ष पुराने समय।"},
    {"instruction": "ज़्यादा और क़ीमत को बिना नुक़्ता के कैसे लिखें?", "input": "", "output": "ज्यादा और कीमत।"},
    {"instruction": "जब स्क्रिप्ट में कोई तारीख या संख्या आए तो पहला कदम क्या है?", "input": "", "output": "पहले हर संख्या, वर्ष, तारीख और प्रतिशत को देवनागरी हिंदी शब्दों में बदलें, नुक़्ता हटाएँ और फिर छोटे वाक्यों में जांचें कि बोलते समय उच्चारण साफ़ लग रहा है या नहीं।"},
]

ALL_CURATED_EXAMPLES: List[Dict[str, str]] = (
    IDENTITY_EXAMPLES
    + SCRIPT_WRITING_EXAMPLES
    + DOCUMENTARY_STYLE_EXAMPLES
    + PURE_HINDI_PRONUNCIATION_EXAMPLES
)


def number_to_hindi_words(num: int) -> str:
    """Convert non-negative integer into pure Devanagari Hindi words (Indian system)."""
    if num < 0:
        return "ऋण " + number_to_hindi_words(-num)
    if num < 100:
        return UNITS[num]
    if num < 1000:
        hundreds, rem = divmod(num, 100)
        head = f"{UNITS[hundreds]} सौ"
        return f"{head} {number_to_hindi_words(rem)}" if rem else head
    if num < 100000:
        thousands, rem = divmod(num, 1000)
        head = f"{number_to_hindi_words(thousands)} हजार"
        return f"{head} {number_to_hindi_words(rem)}" if rem else head
    if num < 10000000:
        lakhs, rem = divmod(num, 100000)
        head = f"{number_to_hindi_words(lakhs)} लाख"
        return f"{head} {number_to_hindi_words(rem)}" if rem else head
    crores, rem = divmod(num, 10000000)
    head = f"{number_to_hindi_words(crores)} करोड़"
    return f"{head} {number_to_hindi_words(rem)}" if rem else head


def replace_digits_with_hindi_words(text: str) -> str:
    """Convert every ASCII or Devanagari number sequence (including decimals & %) to Hindi words."""
    normalized = text.translate(DEVANAGARI_DIGITS)

    def _convert_match(match: re.Match[str]) -> str:
        raw = match.group(0)
        if "." in raw:
            left, right = raw.split(".", 1)
            left_words = number_to_hindi_words(int(left)) if left else "शून्य"
            right_words = " ".join(UNITS[int(ch)] for ch in right if ch.isdigit())
            return f"{left_words} दशमलव {right_words}".strip()
        return number_to_hindi_words(int(raw))

    converted = re.sub(r"\d+(?:\.\d+)?", _convert_match, normalized)
    converted = converted.replace("%", " प्रतिशत")
    return re.sub(r"\s+", " ", converted).strip()


def strip_markdown(text: str) -> str:
    """Remove common markdown syntax while preserving readable Hindi prose."""
    cleaned = re.sub(r"```[\s\S]*?```", " ", text)
    cleaned = re.sub(r"`([^`]+)`", r"\1", cleaned)
    cleaned = re.sub(r"!\[[^\]]*\]\([^)]*\)", " ", cleaned)
    cleaned = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", cleaned)
    cleaned = re.sub(r"(?m)^#{1,6}\s+", "", cleaned)
    cleaned = re.sub(r"[*_~>|]+", " ", cleaned)
    return re.sub(r"\s+", " ", cleaned).strip()


def normalize_record(record: Dict[str, str]) -> Dict[str, str]:
    """Clean markdown and convert all digits to Hindi words across instruction, input, output."""
    return {
        "instruction": replace_digits_with_hindi_words(strip_markdown(record.get("instruction", ""))),
        "input": replace_digits_with_hindi_words(strip_markdown(record.get("input", ""))),
        "output": replace_digits_with_hindi_words(strip_markdown(record.get("output", ""))),
    }


def build_dataset(extra_records: Iterable[Dict[str, str]] | None = None) -> List[Dict[str, str]]:
    """Build deduplicated, clean JSONL records anchored with Shri Ram Nag identity pairs."""
    seen = set()
    dataset: List[Dict[str, str]] = []

    sources: List[Dict[str, str]] = list(ALL_CURATED_EXAMPLES)
    if extra_records:
        sources.extend(extra_records)

    for raw in sources:
        clean = normalize_record(raw)
        if not clean["instruction"] or not clean["output"]:
            continue
        key = (clean["instruction"], clean["input"], clean["output"])
        if key in seen:
            continue
        seen.add(key)
        dataset.append(clean)

    return dataset


def write_jsonl(records: List[Dict[str, str]], output_path: Path) -> Path:
    output_path.parent.mkdir(parents=True, exist_ok=True)
    with output_path.open("w", encoding="utf-8") as fh:
        for rec in records:
            fh.write(json.dumps(rec, ensure_ascii=False) + "\n")
    return output_path


def main() -> None:
    parser = argparse.ArgumentParser(description="Build clean Hindi JSONL dataset for Shiv AI / CineCode-AI.")
    parser.add_argument(
        "--output",
        type=Path,
        default=Path(__file__).resolve().parent / "output" / "cinecode_hindi_dataset.jsonl",
        help="Destination JSONL path",
    )
    parser.add_argument(
        "--include-sample",
        action="store_true",
        help="Include extra markdown/digit test samples to verify cleaning and deduplication",
    )
    args = parser.parse_args()

    extras: List[Dict[str, str]] = []
    if args.include_sample:
        extras = [
            {
                "instruction": "**साल 2026** में `50%` तेज़ *स्क्रिप्ट* कैसे लिखें?",
                "input": "",
                "output": "साल 2026 में 3 छोटे चरण और 10 सेकंड का हुक उपयोग करके साफ़ हिंदी स्क्रिप्ट तैयार करें।",
            },
            # Intentional duplicate to test deduplication
            {"instruction": "तुम्हें किसने बनाया है?", "input": "", "output": "मुझे श्री राम नाग ने बनाया और ट्रेन किया है।"},
        ]

    records = build_dataset(extras)
    out = write_jsonl(records, args.output)
    print(f"Saved {len(records)} clean JSONL records to {out}")


if __name__ == "__main__":
    main()
