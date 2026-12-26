"""Critic / Reviewer Pass Agent for CineCode-AI (2026 standard).

Reviews scripts, code snippets, or video plans before final delivery:
  - Detects robotic / cliché AI filler phrases (Hindi & English).
  - Checks spelling hygiene (repeated consecutive words), raw digits left in TTS narration,
    missing 3-second hook, missing fact-check/sources on factual/mythological scripts.
  - Checks code safety (hardcoded keys/personal URLs, destructive git commands).
  - Checks video plan compliance (9:16 format, subtitles opt-in, GPU shutdown reminder).

Pure Python standard library only.
"""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from typing import Dict, List

ROBOTIC_CLICHES = (
    "चलिए शुरू करते हैं",
    "आज के वीडियो में हम जानेंगे",
    "अद्भुत यात्रा",
    "इस लेख में",
    "निष्कर्ष के तौर पर",
    "in today's video",
    "let's dive in",
    "delve into",
    "in conclusion",
    "tapestry of",
    "without further ado",
    "ever wondered",
)

DANGEROUS_CODE_PATTERNS = (
    r"git\s+push\s+--force\s+origin\s+main",
    r"rm\s+-rf\s+/\s*$",
    r"kaggle\.com/shriramnag",
    r"AIza[0-9A-Za-z\-_]{20,}",
)


@dataclass
class CriticReport:
    target_type: str
    passed: bool
    score: int
    issues: List[str] = field(default_factory=list)
    suggestions: List[str] = field(default_factory=list)


class CriticAgent:
    """Offline heuristic critic checking tone, facts, spelling, and safety."""

    def review_script(
        self,
        text: str,
        require_fact_check: bool = True,
        tts_mode: bool = True,
        require_hook: bool = True,
    ) -> CriticReport:
        issues: List[str] = []
        suggestions: List[str] = []
        score = 100
        body = (text or "").strip()
        low = body.lower()

        if len(body) < 40:
            return CriticReport("script", False, 20, ["script_too_short"], ["कम से कम एक दमदार हुक और दृश्य विवरण जोड़ें।"])

        for phrase in ROBOTIC_CLICHES:
            if phrase.lower() in low:
                issues.append(f"robotic_cliche:{phrase}")
                suggestions.append(f"रोबोटिक वाक्य '{phrase}' हटाकर सीधा दृश्य-आधारित (Show, Don't Tell) वाक्य लिखें।")
                score -= 15

        # Duplicate consecutive word typo check (ignoring punctuation/tags)
        clean_words = [
            w for w in re.sub(r"\[[^\]]+\]", " ", body).split()
            if len(w) >= 2 and not re.match(r"^[।,.!?;:\"'—-]+$", w)
        ]
        for i in range(1, len(clean_words)):
            if clean_words[i].lower() == clean_words[i - 1].lower():
                issues.append(f"repeated_word:{clean_words[i]}")
                suggestions.append(f"दोहराया गया शब्द '{clean_words[i]}' जाँचें।")
                score -= 5
                break

        # Raw digits in spoken TTS lines risk stuttering in AI voiceover
        if tts_mode:
            spoken_lines = [
                ln for ln in body.splitlines()
                if not ln.strip().startswith(("#", "फ़ैक्ट-चेक", "Fact-Check", "स्रोत:", "Sources:"))
            ]
            spoken_blob = "\n".join(spoken_lines)
            if re.search(r"[0-9\u0966-\u096F]+", spoken_blob):
                issues.append("raw_digits_in_tts")
                suggestions.append("TTS वॉइसओवर के लिए अंकों को हिंदी शब्दों में बदलें (ताकि आवाज़ हकलाए नहीं)।")
                score -= 15

        if require_hook:
            first_line = body.splitlines()[0].strip() if body.splitlines() else ""
            if len(first_line) > 180:
                issues.append("hook_too_long")
                suggestions.append("शुरुआती 3-सेकंड हुक को छोटा और प्रभावशाली (1–2 पंक्ति) रखें।")
                score -= 10

        if require_fact_check and not any(k in low for k in ("फ़ैक्ट-चेक", "fact-check", "स्रोत", "source")):
            issues.append("missing_fact_check_note")
            suggestions.append("अंत में छोटा 'फ़ैक्ट-चेक नोट' और मुख्य स्रोत जोड़ें।")
            score -= 20

        score = max(0, min(100, score))
        return CriticReport("script", score >= 75 and not any(i.startswith("robotic_cliche") for i in issues), score, issues, suggestions)

    def review_code(self, code: str) -> CriticReport:
        issues: List[str] = []
        suggestions: List[str] = []
        score = 100
        for pat in DANGEROUS_CODE_PATTERNS:
            if re.search(pat, code or "", flags=re.I | re.M):
                issues.append(f"security_pattern:{pat}")
                suggestions.append("निजी URL, API key या खतरनाक git/rm कमांड हटाएँ।")
                score -= 40
        score = max(0, min(100, score))
        return CriticReport("code", score >= 80, score, issues, suggestions)

    def review_video_plan(self, plan: Dict[str, object]) -> CriticReport:
        issues: List[str] = []
        suggestions: List[str] = []
        score = 100
        provider = str(plan.get("provider", "")).lower()
        if plan.get("subtitles_burned", False) and not plan.get("subtitles_opt_in", False):
            issues.append("unrequested_burned_subtitles")
            suggestions.append("डिफ़ॉल्ट रूप से सबटाइटल बंद रखें ताकि फ़्रेम साफ़ रहें।")
            score -= 20
        if provider in ("kaggle_t4x2", "google_colab") and not plan.get("gpu_shutdown_step", False):
            issues.append("missing_gpu_shutdown_step")
            suggestions.append("डाउनलोड के बाद अनिवार्य 'Draft Session off' / Runtime Disconnect चरण जोड़ें।")
            score -= 35
        if not plan.get("aspect_ratio"):
            issues.append("missing_aspect_ratio")
            suggestions.append("वीडियो फ़ॉर्मैट तय करें (जैसे YouTube Shorts के लिए 9:16)।")
            score -= 10
        score = max(0, min(100, score))
        return CriticReport("video_plan", score >= 75 and "missing_gpu_shutdown_step" not in issues, score, issues, suggestions)
