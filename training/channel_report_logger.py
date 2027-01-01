#!/usr/bin/env python3
"""
Reusable per-channel YouTube transcript reporting utility for future runs.
Tracks fetched video counts, Q&A counts, and exact per-channel errors/bot-blocks.
(Not executed against YouTube during modern-framework polish.)
"""

from __future__ import annotations

import json
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Dict, List


@dataclass
class ChannelStats:
    channel: str
    videos_attempted: int = 0
    videos_fetched: int = 0
    qa_generated: int = 0
    errors: List[str] = field(default_factory=list)


class ChannelReportLogger:
    def __init__(self) -> None:
        self._stats: Dict[str, ChannelStats] = {}

    def _get(self, channel: str) -> ChannelStats:
        if channel not in self._stats:
            self._stats[channel] = ChannelStats(channel=channel)
        return self._stats[channel]

    def record_attempt(self, channel: str) -> None:
        self._get(channel).videos_attempted += 1

    def record_success(self, channel: str, qa_count: int) -> None:
        st = self._get(channel)
        st.videos_fetched += 1
        st.qa_generated += qa_count

    def record_error(self, channel: str, message: str) -> None:
        self._get(channel).errors.append(message)

    def to_markdown(self) -> str:
        lines = [
            "| चैनल का नाम | प्रयास | निकले गए वीडियो | Q&A | एरर / बोट-ब्लॉक |",
            "| :--- | :---: | :---: | :---: | :--- |",
        ]
        for st in self._stats.values():
            err = "; ".join(st.errors[:2]) if st.errors else "कोई एरर नहीं"
            lines.append(f"| `{st.channel}` | {st.videos_attempted} | {st.videos_fetched} | {st.qa_generated} | {err} |")
        return "\n".join(lines)

    def save(self, out_dir: Path) -> None:
        out_dir.mkdir(parents=True, exist_ok=True)
        (out_dir / "youtube_channel_report.json").write_text(
            json.dumps({k: asdict(v) for k, v in self._stats.items()}, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )
        (out_dir / "youtube_channel_report.md").write_text(self.to_markdown(), encoding="utf-8")
