"""KikiVoice -> Google Colab (CineVoice-AI) Auto-Fallback Voice Router.

Honest design note:
  KikiVoice.ai has no official public REST API (browser workflow). Rather than scraping or
  adding paid services, this lightweight stdlib state machine:
    1. Cleans timestamps/markdown and extracts `[pause]` / `[pace]` / `[tone]` / `[BGM]` / `[SFX]`
       tags so TTS never reads tags aloud.
    2. Converts Arabic & Devanagari digits into pure spoken Hindi words via `hindi_tts_numbers`.
    3. Splits long scripts (10,000-12,000+ chars) safely on sentence boundaries (~2,000 chars/chunk).
    4. Routes initial chunks to KikiVoice free credits and seamlessly moves every remaining
       pending chunk to Google Colab (CineVoice-AI) upon `quota_exhausted` / `limit_hit` —
       preserving all completed audio chunks untouched.
    5. Builds a safe FFmpeg concat command and always attaches the mandatory Colab shutdown reminder.
"""

from __future__ import annotations

import re
import sys
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Dict, List, Optional, Tuple

_REPO_ROOT = Path(__file__).resolve().parent.parent
if str(_REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(_REPO_ROOT))

from cinecode_script_engine.hindi_tts_numbers import convert_numbers_for_hindi_tts

DEFAULT_CHUNK_MAX_CHARS = 2_000
PROVIDER_KIKIVOICE = "kikivoice"
PROVIDER_COLAB = "colab_cinevoice"
MANDATORY_SHUTDOWN_REMINDER_HI = (
    "⚠️ अनिवार्य शटडाउन रिमाइंडर: ऑडियो डाउनलोड पूरा होते ही Google Colab में "
    "`Runtime → Disconnect and delete runtime` दबाकर T4 GPU सेशन बंद करें, और "
    "CineCode-AI ऐप में `Settings → Colab Voice Bridge` स्विच वापस `OFF` कर दें।"
)

_TIMESTAMP_RE = re.compile(r"[\[(]\s*\d{1,2}:\d{2}(?::\d{2})?(?:\.\d{1,3})?\s*[\])]")
_DIRECTION_TAG_RE = re.compile(r"\[\s*(pause|pace|tone|bgm|sfx)\s*:\s*([^\]]+?)\s*\]", re.IGNORECASE)
_CODE_BLOCK_RE = re.compile(r"```[\s\S]*?```")
_SENTENCE_SPLIT_RE = re.compile(r"(?<=[।.!?])\s+|\n+")


@dataclass
class VoiceDirectionTag:
    kind: str  # pause | pace | tone | bgm | sfx
    value: str
    char_offset: int


@dataclass
class VoiceChunk:
    index: int
    text: str
    char_count: int
    provider: str = PROVIDER_KIKIVOICE
    status: str = "pending"  # pending | done | limit_hit | quota_exhausted
    audio_path: str = ""
    note: str = ""


@dataclass
class VoiceRoutePlan:
    output_name: str
    max_chunk_chars: int
    total_chars: int
    chunks: List[VoiceChunk] = field(default_factory=list)
    direction_tags: List[VoiceDirectionTag] = field(default_factory=list)
    fallback_triggered: bool = False
    fallback_reason: str = ""
    shutdown_reminder: str = ""

    @property
    def uses_colab(self) -> bool:
        return any(c.provider == PROVIDER_COLAB for c in self.chunks)

    @property
    def pending_colab_chunks(self) -> List[VoiceChunk]:
        return [c for c in self.chunks if c.provider == PROVIDER_COLAB and c.status != "done"]

    @property
    def completed_chunks(self) -> List[VoiceChunk]:
        return [c for c in self.chunks if c.status == "done"]

    def to_dict(self) -> Dict[str, object]:
        return {
            "output_name": self.output_name,
            "max_chunk_chars": self.max_chunk_chars,
            "total_chars": self.total_chars,
            "uses_colab": self.uses_colab,
            "fallback_triggered": self.fallback_triggered,
            "fallback_reason": self.fallback_reason,
            "shutdown_reminder": self.shutdown_reminder,
            "chunks": [asdict(c) for c in self.chunks],
            "direction_tags": [asdict(t) for t in self.direction_tags],
        }


def clean_and_extract_tags(raw_script: str, convert_digits: bool = True) -> Tuple[str, List[VoiceDirectionTag]]:
    """Removes timestamps/markdown, separates `[pause]/[pace]/[tone]/[BGM]/[SFX]`, and normalizes digits."""
    if not raw_script or not raw_script.strip():
        return "", []

    text = raw_script.replace("\r\n", "\n").replace("\r", "\n")
    text = _CODE_BLOCK_RE.sub(" ", text)
    text = _TIMESTAMP_RE.sub(" ", text)

    tags: List[VoiceDirectionTag] = []

    def _collect_tag(match: re.Match[str]) -> str:
        tags.append(
            VoiceDirectionTag(
                kind=match.group(1).strip().lower(),
                value=match.group(2).strip(),
                char_offset=match.start(),
            )
        )
        return " "

    text = _DIRECTION_TAG_RE.sub(_collect_tag, text)
    # Remove markdown formatting markers while preserving spoken Hindi prose & punctuation.
    text = re.sub(r"(?m)^\s*#{1,6}\s+", "", text)
    text = re.sub(r"(?m)^\s*[-*•>+]\s+", "", text)
    text = re.sub(r"[*_`~|<>{}]+", " ", text)
    text = text.replace("—", ", ").replace("–", ", ")
    if convert_digits:
        text = convert_numbers_for_hindi_tts(text)
    text = re.sub(r"[ \t]+", " ", text)
    text = re.sub(r"\n{3,}", "\n\n", text).strip()
    return text, tags


def split_into_sentence_chunks(text: str, max_chars: int = DEFAULT_CHUNK_MAX_CHARS) -> List[str]:
    """Splits long narration safely on sentence boundaries without breaking Hindi words."""
    clean = (text or "").strip()
    if not clean:
        return []
    limit = max(200, int(max_chars))
    if len(clean) <= limit:
        return [clean]

    sentences = [s.strip() for s in _SENTENCE_SPLIT_RE.split(clean) if s.strip()]
    chunks: List[str] = []
    current = ""

    for sent in sentences:
        if len(sent) > limit:
            # Extremely long single sentence: split safely on whitespace boundaries.
            if current:
                chunks.append(current)
                current = ""
            word_buf = ""
            for word in sent.split():
                candidate = f"{word_buf} {word}".strip()
                if len(candidate) <= limit:
                    word_buf = candidate
                else:
                    if word_buf:
                        chunks.append(word_buf)
                    # Absolute fallback only if one unbroken token exceeds limit.
                    while len(word) > limit:
                        chunks.append(word[:limit])
                        word = word[limit:]
                    word_buf = word
            if word_buf:
                current = word_buf
            continue

        candidate = f"{current} {sent}".strip() if current else sent
        if len(candidate) <= limit:
            current = candidate
        else:
            if current:
                chunks.append(current)
            current = sent

    if current:
        chunks.append(current)
    return chunks


def plan_voice_route(
    raw_script: str,
    output_name: str = "Shiv AI human realistic",
    max_chunk_chars: int = DEFAULT_CHUNK_MAX_CHARS,
    kikivoice_remaining_chars: Optional[int] = None,
    convert_digits: bool = True,
) -> VoiceRoutePlan:
    """Creates a KikiVoice-first chunk route with overflow automatically sent to Google Colab."""
    cleaned, tags = clean_and_extract_tags(raw_script, convert_digits=convert_digits)
    parts = split_into_sentence_chunks(cleaned, max_chars=max_chunk_chars)

    budget = None if kikivoice_remaining_chars is None else max(0, int(kikivoice_remaining_chars))
    used_kiki = 0
    chunks: List[VoiceChunk] = []
    fallback_triggered = False
    fallback_reason = ""

    for idx, part in enumerate(parts):
        length = len(part)
        if budget is not None and (used_kiki + length) > budget:
            provider = PROVIDER_COLAB
            if not fallback_triggered:
                fallback_triggered = True
                fallback_reason = "kikivoice_credit_limit_reached"
        else:
            provider = PROVIDER_KIKIVOICE
            used_kiki += length
        chunks.append(VoiceChunk(index=idx, text=part, char_count=length, provider=provider))

    plan = VoiceRoutePlan(
        output_name=output_name.strip() or "Shiv AI human realistic",
        max_chunk_chars=max(200, int(max_chunk_chars)),
        total_chars=len(cleaned),
        chunks=chunks,
        direction_tags=tags,
        fallback_triggered=fallback_triggered,
        fallback_reason=fallback_reason,
    )
    if plan.uses_colab:
        plan.shutdown_reminder = MANDATORY_SHUTDOWN_REMINDER_HI
    return plan


def mark_chunk_done(plan: VoiceRoutePlan, chunk_index: int, audio_path: str) -> None:
    """Records a completed chunk so fallback never regenerates already-saved audio."""
    for chunk in plan.chunks:
        if chunk.index == chunk_index:
            chunk.status = "done"
            chunk.audio_path = audio_path
            chunk.note = "saved"
            return


def trigger_colab_fallback(
    plan: VoiceRoutePlan,
    failed_chunk_index: int,
    reason: str = "quota_exhausted",
) -> List[VoiceChunk]:
    """Switches failed chunk and every remaining pending chunk seamlessly to Google Colab."""
    switched: List[VoiceChunk] = []
    for chunk in plan.chunks:
        if chunk.status == "done":
            continue
        if chunk.index >= failed_chunk_index:
            if chunk.index == failed_chunk_index:
                chunk.note = f"switched_from_{chunk.provider}:{reason}"
            else:
                chunk.note = "auto_routed_to_colab"
            chunk.provider = PROVIDER_COLAB
            chunk.status = "pending"
            switched.append(chunk)

    if switched:
        plan.fallback_triggered = True
        plan.fallback_reason = reason
        plan.shutdown_reminder = MANDATORY_SHUTDOWN_REMINDER_HI
    return switched


def build_ffmpeg_concat_plan(audio_files: List[str], output_file: str, list_file: str) -> Dict[str, object]:
    """Returns a safe argv list (no shell=True) and concat manifest content for FFmpeg stitching."""
    valid = [p for p in audio_files if p and p.strip()]
    escaped_lines = ["file '" + p.replace("'", "'\\''") + "'" for p in valid]
    return {
        "list_file": list_file,
        "list_content": "\n".join(escaped_lines) + ("\n" if escaped_lines else ""),
        "argv": [
            "ffmpeg", "-y", "-f", "concat", "-safe", "0",
            "-i", list_file, "-c:a", "libmp3lame", "-q:a", "2", output_file,
        ],
        "output_file": output_file,
        "temp_cleanup_hint": "जोड़ने के बाद temp_edit_cache/ की अस्थायी चंक फ़ाइलें साफ़ करें।",
    }
