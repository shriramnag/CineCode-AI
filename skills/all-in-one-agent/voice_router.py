#!/usr/bin/env python3
"""
Lightweight Voice Chunking & Auto-Fallback Router (KikiVoice -> Google Colab CineVoice-AI).
Zero heavy dependencies: uses Python standard library only so it runs safely on 4 GB RAM Android phones.
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable, List, Optional


TAG_PATTERN = re.compile(r"\[(?:pause|tone|pace|SFX|BGM)\s*:[^\]]*\]", re.IGNORECASE)
WHITESPACE_PATTERN = re.compile(r"\s+")


@dataclass
class RouteEvent:
    chunk_index: int
    provider: str
    status: str
    detail: str = ""


@dataclass
class VoiceRouteResult:
    selected_initial_provider: str
    final_provider_used: str
    fallback_triggered: bool
    chunks: List[str]
    completed_chunks: List[dict] = field(default_factory=list)
    events: List[RouteEvent] = field(default_factory=list)


def strip_director_tags(text: str) -> str:
    """Remove [pause: ...], [tone: ...], [SFX: ...] tags before sending text to TTS."""
    cleaned = TAG_PATTERN.sub(" ", text)
    return WHITESPACE_PATTERN.sub(" ", cleaned).strip()


def split_hindi_script(text: str, max_chunk_chars: int = 380) -> List[str]:
    """Split a long Hindi script (10,000-12,000+ chars) into clean, natural TTS chunks."""
    cleaned = strip_director_tags(text)
    if not cleaned:
        return []

    sentences = re.split(r"(?<=[।?!\.])\s+", cleaned)
    chunks: List[str] = []
    current = ""

    for sentence in sentences:
        sentence = sentence.strip()
        if not sentence:
            continue
        if len(sentence) > max_chunk_chars:
            clauses = re.split(r"(?<=[,;—])\s+", sentence)
            for clause in clauses:
                clause = clause.strip()
                if not clause:
                    continue
                if len(current) + len(clause) + (1 if current else 0) <= max_chunk_chars:
                    current = f"{current} {clause}".strip()
                else:
                    if current:
                        chunks.append(current)
                    if len(clause) <= max_chunk_chars:
                        current = clause
                    else:
                        words = clause.split()
                        part = ""
                        for word in words:
                            if len(part) + len(word) + (1 if part else 0) <= max_chunk_chars:
                                part = f"{part} {word}".strip()
                            else:
                                if part:
                                    chunks.append(part)
                                part = word
                        current = part
        elif len(current) + len(sentence) + (1 if current else 0) <= max_chunk_chars:
            current = f"{current} {sentence}".strip()
        else:
            if current:
                chunks.append(current)
            current = sentence

    if current:
        chunks.append(current)

    return chunks


def route_voice_generation(
    script_text: str,
    preferred_provider: str = "kikivoice_core",
    max_chunk_chars: int = 380,
    kikivoice_runner: Optional[Callable[[int, str], tuple[bool, str]]] = None,
    colab_runner: Optional[Callable[[int, str], tuple[bool, str]]] = None,
) -> VoiceRouteResult:
    """
    Route chunk synthesis with automatic fallback from KikiVoice (Kiki Core)
    to Google Colab (CineVoice-AI) on quota/credit exhaustion or repeated failures.
    """
    chunks = split_hindi_script(script_text, max_chunk_chars=max_chunk_chars)
    active_provider = preferred_provider
    fallback_triggered = False
    completed: List[dict] = []
    events: List[RouteEvent] = []

    def _default_stub(provider_name: str, idx: int, chunk_text: str) -> tuple[bool, str]:
        return True, f"queued:{provider_name}:chunk_{idx:03d}:len={len(chunk_text)}"

    kiki_fn = kikivoice_runner or (lambda i, t: _default_stub("kikivoice_core", i, t))
    colab_fn = colab_runner or (lambda i, t: _default_stub("google_colab_cinevoice_ai", i, t))

    for idx, chunk in enumerate(chunks, start=1):
        if active_provider == "kikivoice_core":
            ok, msg = kiki_fn(idx, chunk)
            if ok:
                events.append(RouteEvent(idx, "kikivoice_core", "ok", msg))
                completed.append({"index": idx, "provider": "kikivoice_core", "status": "ok", "ref": msg, "chars": len(chunk)})
                continue

            # Auto-fallback triggers: quota/credit/rate_limit/timeout
            events.append(RouteEvent(idx, "kikivoice_core", "fallback_trigger", msg))
            active_provider = "google_colab_cinevoice_ai"
            fallback_triggered = True

        ok_colab, msg_colab = colab_fn(idx, chunk)
        status = "ok" if ok_colab else "error"
        events.append(RouteEvent(idx, "google_colab_cinevoice_ai", status, msg_colab))
        completed.append(
            {
                "index": idx,
                "provider": "google_colab_cinevoice_ai",
                "status": status,
                "ref": msg_colab,
                "chars": len(chunk),
            }
        )

    return VoiceRouteResult(
        selected_initial_provider=preferred_provider,
        final_provider_used=active_provider,
        fallback_triggered=fallback_triggered,
        chunks=chunks,
        completed_chunks=completed,
        events=events,
    )


def load_spec(spec_path: Optional[Path] = None) -> dict:
    path = spec_path or (Path(__file__).resolve().parent / "voice_router_spec.json")
    return json.loads(path.read_text(encoding="utf-8"))


if __name__ == "__main__":
    spec = load_spec()
    sample = (
        "[tone: गंभीर] नमस्कार दोस्तों। [pause: 0.8s] "
        "क्या आपने कभी सोचा है कि यह कहानी कहाँ से शुरू हुई? "
        "मुझे श्री राम नाग ने बनाया और ट्रेन किया है। "
    ) * 8
    result = route_voice_generation(sample, max_chunk_chars=spec["chunking"]["max_chunk_chars"])
    print(f"Chunks: {len(result.chunks)} | Initial: {result.selected_initial_provider} | Fallback: {result.fallback_triggered}")
