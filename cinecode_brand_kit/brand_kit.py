"""Phase 5: 6-Channel Brand Kit loader & lookup for CineCode-AI."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Dict, List, Optional

DEFAULT_PRESETS_PATH = Path(__file__).resolve().parent / "brand_presets.json"


def load_brand_kits(path: Path | str = DEFAULT_PRESETS_PATH) -> Dict[str, dict]:
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    return dict(data.get("channels", {}))


def list_channel_names(path: Path | str = DEFAULT_PRESETS_PATH) -> List[str]:
    return list(load_brand_kits(path).keys())


def get_brand_kit(channel_name: str, path: Path | str = DEFAULT_PRESETS_PATH) -> Optional[dict]:
    kits = load_brand_kits(path)
    if channel_name in kits:
        return kits[channel_name]
    low = channel_name.strip().lower()
    for k, v in kits.items():
        if k.lower() == low:
            return v
    return None
