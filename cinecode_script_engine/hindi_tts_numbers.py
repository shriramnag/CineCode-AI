"""Convert Arabic & Devanagari digits into natural spoken Hindi words for TTS voiceover.

Ensures AI voices (Shiv AI / KikiVoice / offline TTS) never stutter on numbers or years.
Pure Python standard library only.
"""

from __future__ import annotations

import re

_ZERO_TO_99 = [
    "शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ",
    "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस",
    "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस",
    "तीस", "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस",
    "चालीस", "इकतालीस", "बयालीस", "तैंतालीस", "चवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास",
    "पचास", "इक्यावन", "बावन", "तिरपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ",
    "साठ", "इकसठ", "बासठ", "तिरसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर",
    "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उनासी",
    "अस्सी", "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सतासी", "अठासी", "नवासी",
    "नब्बे", "इक्यानवे", "बानवे", "तिरानवे", "चौरानवे", "पचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे",
]

_DEVANAGARI_DIGITS = str.maketrans("०१२३४५६७८९", "0123456789")


def int_to_hindi_words(n: int) -> str:
    if n < 0:
        return f"माइनस {int_to_hindi_words(-n)}"
    if n < 100:
        return _ZERO_TO_99[n]
    # Natural spoken Indian year style for 1100..1999 (e.g., 1947 -> उन्नीस सौ सैंतालीस)
    if 1100 <= n <= 1999:
        hundreds = n // 100
        rest = n % 100
        head = f"{_ZERO_TO_99[hundreds]} सौ"
        return head if rest == 0 else f"{head} {_ZERO_TO_99[rest]}"
    parts = []
    crore, n = divmod(n, 10_000_000)
    if crore:
        parts.append(f"{int_to_hindi_words(crore)} करोड़")
    lakh, n = divmod(n, 100_000)
    if lakh:
        parts.append(f"{int_to_hindi_words(lakh)} लाख")
    thousand, n = divmod(n, 1_000)
    if thousand:
        parts.append(f"{int_to_hindi_words(thousand)} हज़ार")
    hundred, n = divmod(n, 100)
    if hundred:
        parts.append(f"{_ZERO_TO_99[hundred]} सौ")
    if n:
        parts.append(_ZERO_TO_99[n])
    return " ".join(parts)


def convert_numbers_for_hindi_tts(text: str) -> str:
    """Replace Arabic/Devanagari numbers & `%` inside spoken Hindi narration lines."""
    if not text:
        return text
    normalized = text.translate(_DEVANAGARI_DIGITS)
    normalized = re.sub(r"(\d+)\s*%", lambda m: f"{int_to_hindi_words(int(m.group(1)))} प्रतिशत", normalized)
    normalized = re.sub(
        r"\b(\d+)\.(\d+)\b",
        lambda m: f"{int_to_hindi_words(int(m.group(1)))} दशमलव " + " ".join(_ZERO_TO_99[int(d)] for d in m.group(2)),
        normalized,
    )
    normalized = re.sub(r"\d+", lambda m: int_to_hindi_words(int(m.group(0))), normalized)
    return normalized
