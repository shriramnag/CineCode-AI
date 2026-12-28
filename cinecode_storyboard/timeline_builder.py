"""Phase 2: Script-to-Timeline & Lightweight HTML Storyboard Preview Builder."""

from __future__ import annotations

import html
import json
import re
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import List

CAMERA_ANGLES = [
    "wide establishing shot",
    "slow dolly-in medium shot",
    "close-up emotional beat",
    "over-the-shoulder angle",
    "low-angle dramatic tilt",
    "pan left-to-right reveal",
]


@dataclass
class StoryboardScene:
    index: int
    narration: str
    duration_sec: float
    camera_angle: str
    aspect_ratio: str
    sfx_hint: str
    burn_subtitles: bool = False  # Clean frames by default


def _split_script(script_text: str) -> List[str]:
    clean = script_text.strip()
    if not clean:
        return []
    blocks = [b.strip() for b in re.split(r"\n\s*\n+", clean) if b.strip()]
    if len(blocks) >= 2:
        return blocks
    return [s.strip() for s in re.split(r"(?<=[।.!?])\s+", clean) if s.strip()]


def _infer_sfx(line: str) -> str:
    low = line.lower()
    if any(k in low for k in ("भूत", "डर", "रात", "दरवाज", "horror", "ghost", "shadow")):
        return "horror/creepy_wind"
    if any(k in low for k in ("शंख", "मंदिर", "शिव", "राम", "युद्ध", "myth", "temple")):
        return "mythology_history/shankh"
    if any(k in low for k in ("टिप", "सफल", "पैसा", "बिजनेस", "click", "number")):
        return "text_animation/click"
    return "transitions/whoosh-short"


def build_timeline(
    script_text: str,
    title: str = "CineCode Storyboard",
    aspect_ratio: str = "9:16",
    target_wpm: int = 140,
    burn_subtitles: bool = False,
) -> dict:
    """Converts a Hindi/English script into structured scene JSON with camera angles & timings."""
    parts = _split_script(script_text)
    scenes: List[StoryboardScene] = []
    for idx, line in enumerate(parts, start=1):
        words = max(1, len(line.split()))
        dur = round(max(2.5, min(10.0, (words / max(80, target_wpm)) * 60.0)), 1)
        scenes.append(
            StoryboardScene(
                index=idx,
                narration=line,
                duration_sec=dur,
                camera_angle=CAMERA_ANGLES[(idx - 1) % len(CAMERA_ANGLES)],
                aspect_ratio=aspect_ratio,
                sfx_hint=_infer_sfx(line),
                burn_subtitles=burn_subtitles,
            )
        )
    total_sec = round(sum(s.duration_sec for s in scenes), 1)
    return {
        "title": title,
        "aspect_ratio": aspect_ratio,
        "burn_subtitles_default": False,
        "total_scenes": len(scenes),
        "total_duration_sec": total_sec,
        "scenes": [asdict(s) for s in scenes],
    }


def export_storyboard_html(timeline: dict, output_path: Path | str) -> Path:
    """Writes a tiny zero-dependency offline HTML storyboard preview (< 50 KB)."""
    out = Path(output_path)
    out.parent.mkdir(parents=True, exist_ok=True)
    cards = []
    for s in timeline.get("scenes", []):
        cards.append(
            f'<div class="card">'
            f'<div class="meta">सीन {int(s["index"])} · {s["duration_sec"]}s · {html.escape(str(s["camera_angle"]))}</div>'
            f'<div class="text">{html.escape(str(s["narration"]))}</div>'
            f'<div class="sfx">SFX: {html.escape(str(s["sfx_hint"]))}</div>'
            f'</div>'
        )
    doc = (
        '<!doctype html><html lang="hi"><head><meta charset="utf-8">'
        '<meta name="viewport" content="width=device-width,initial-scale=1">'
        f'<title>{html.escape(str(timeline.get("title", "Storyboard")))}</title>'
        '<style>body{background:#0e121b;color:#f4f6fb;font-family:sans-serif;padding:16px}'
        '.card{border:1px solid #f5a62355;border-radius:16px;padding:12px;margin:10px 0;background:#141a26}'
        '.meta{color:#06b6d4;font-size:12px;font-weight:bold}.text{margin:6px 0;line-height:1.5}'
        '.sfx{color:#f5a623;font-size:11px}</style></head><body>'
        f'<h2>{html.escape(str(timeline.get("title", "Storyboard")))} '
        f'({timeline.get("aspect_ratio", "9:16")} · {timeline.get("total_duration_sec", 0)}s)</h2>'
        + "".join(cards)
        + '</body></html>'
    )
    out.write_text(doc, encoding="utf-8")
    return out


def save_timeline_json(timeline: dict, output_path: Path | str) -> Path:
    out = Path(output_path)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(timeline, ensure_ascii=False, indent=2), encoding="utf-8")
    return out
