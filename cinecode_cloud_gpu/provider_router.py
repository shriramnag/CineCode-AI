"""Unified Multi-Cloud GPU Provider Router for CineCode-AI (Phase 1).

Supports 4 user-owned cloud providers under one interface:
  1. `google_flow`  — User's own Google Flow session
  2. `kaggle_t4x2`  — User's own Kaggle Dual T4 (mandatory "Draft Session off" shutdown!)
  3. `google_colab` — User's own Google Colab T4 notebook (`Runtime -> Disconnect & delete`)
  4. `hf_zerogpu`   — User-configured Hugging Face ZeroGPU endpoint

Zero hardcoded personal accounts, emails, Kaggle profile URLs, or API tokens.
Pure Python standard library only.
"""

from __future__ import annotations

import argparse
import json
import sys
import time
import urllib.parse
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, List, Optional

try:
    from .hf_zerogpu_adapter import HfZeroGpuAdapter, validate_hf_url
except ImportError:
    from hf_zerogpu_adapter import HfZeroGpuAdapter, validate_hf_url

DEFAULT_CONFIG_ENV = Path.home() / ".config" / "cinecode" / "cloud_gpu.env"
FALLBACK_KAGGLE_ENV = Path.home() / ".config" / "cinecode" / "kaggle_bridge.env"

PROVIDERS_ORDER = ("google_flow", "kaggle_t4x2", "google_colab", "hf_zerogpu")

DEFAULT_URLS = {
    "google_flow": "https://labs.google/fx/tools/flow",
    "kaggle_t4x2": "https://www.kaggle.com/code",
    "google_colab": "https://colab.research.google.com",
    "hf_zerogpu": "",
}

ALLOWED_HOSTS = {
    "google_flow": ("labs.google", ".labs.google"),
    "kaggle_t4x2": ("kaggle.com", ".kaggle.com"),
    "google_colab": ("colab.research.google.com",),
}

RUNTIME_CHOICE_PROMPT_HI = (
    "आप यह वीडियो किसमें जनरेट करना चाहते हैं? "
    "[1] Google Flow  |  [2] Kaggle Dual T4 GPU  |  [3] Google Colab  |  [4] HF ZeroGPU"
)


@dataclass(frozen=True)
class ProviderSpec:
    provider_id: str
    entry_url: str
    requires_gpu_shutdown: bool
    shutdown_instruction: str
    model_hint: str


def _parse_env(path: Path) -> Dict[str, str]:
    out: Dict[str, str] = {}
    if not path.is_file():
        return out
    for line in path.read_text(encoding="utf-8", errors="ignore").splitlines():
        s = line.strip()
        if not s or s.startswith("#") or "=" not in s:
            continue
        k, v = s.split("=", 1)
        out[k.strip()] = v.strip().strip('"').strip("'")
    return out


def validate_provider_url(provider_id: str, raw_url: str) -> str:
    clean = (raw_url or "").strip()
    if provider_id == "hf_zerogpu":
        return validate_hf_url(clean)
    if not clean:
        return DEFAULT_URLS[provider_id]
    parsed = urllib.parse.urlparse(clean)
    host = (parsed.hostname or "").lower()
    allowed = ALLOWED_HOSTS.get(provider_id, ())
    if parsed.scheme != "https" or not any(host == h or (h.startswith(".") and host.endswith(h)) for h in allowed):
        raise ValueError(f"Invalid HTTPS URL for {provider_id}: {raw_url!r}")
    return clean


class CloudGpuRouter:
    """Routes video generation jobs across Flow, Kaggle T4x2, Colab, and HF ZeroGPU."""

    def __init__(
        self,
        env_path: Path | str = DEFAULT_CONFIG_ENV,
        kaggle_env_path: Path | str = FALLBACK_KAGGLE_ENV,
        default_cooldown_s: int = 300,
        clock: Optional[callable] = None,
    ) -> None:
        self.env_path = Path(env_path)
        self.kaggle_env_path = Path(kaggle_env_path)
        self.default_cooldown_s = default_cooldown_s
        self._clock = clock or time.time
        self._cooldowns: Dict[str, float] = {}

    def _merged_env(self) -> Dict[str, str]:
        merged = _parse_env(self.kaggle_env_path)
        merged.update(_parse_env(self.env_path))
        return merged

    def get_spec(self, provider_id: str) -> ProviderSpec:
        if provider_id not in PROVIDERS_ORDER:
            raise KeyError(f"Unknown cloud GPU provider: {provider_id}")
        env = self._merged_env()
        if provider_id == "google_flow":
            return ProviderSpec(
                provider_id="google_flow",
                entry_url=validate_provider_url("google_flow", env.get("GOOGLE_FLOW_URL", "")),
                requires_gpu_shutdown=False,
                shutdown_instruction="No persistent GPU session to shut down.",
                model_hint="Flow 360p (credit saver)",
            )
        if provider_id == "kaggle_t4x2":
            return ProviderSpec(
                provider_id="kaggle_t4x2",
                entry_url=validate_provider_url("kaggle_t4x2", env.get("KAGGLE_NOTEBOOK_URL", "")),
                requires_gpu_shutdown=True,
                shutdown_instruction="Stop Generation -> Stop Session / Cancel Run -> Confirm 'Draft Session off'",
                model_hint="LTX-2.5 22B Distilled INT8 -> MiniMax H3 Turbo INT8",
            )
        if provider_id == "google_colab":
            return ProviderSpec(
                provider_id="google_colab",
                entry_url=validate_provider_url("google_colab", env.get("COLAB_NOTEBOOK_URL", "")),
                requires_gpu_shutdown=True,
                shutdown_instruction="Runtime -> Disconnect and delete runtime",
                model_hint="Colab T4 (LTX-2.5 / MiniMax H3 + Drive CineCode_Assets/)",
            )
        return ProviderSpec(
            provider_id="hf_zerogpu",
            entry_url=validate_provider_url("hf_zerogpu", env.get("HF_ZEROGPU_SPACE_URL", "")),
            requires_gpu_shutdown=False,
            shutdown_instruction="Stateless ZeroGPU quota; no manual session shutdown needed.",
            model_hint="HF ZeroGPU Space (fallback)",
        )

    def mark_cooldown(self, provider_id: str, seconds: Optional[int] = None) -> None:
        duration = self.default_cooldown_s if seconds is None else max(1, int(seconds))
        self._cooldowns[provider_id] = float(self._clock()) + duration

    def is_in_cooldown(self, provider_id: str) -> bool:
        until = self._cooldowns.get(provider_id, 0.0)
        return float(self._clock()) < until

    def clear_cooldown(self, provider_id: str) -> None:
        self._cooldowns.pop(provider_id, None)

    def choose_provider_chain(
        self,
        preferred: Optional[str] = None,
        needs_voice_clone_or_ref: bool = False,
        include_unconfigured_hf: bool = False,
    ) -> List[str]:
        """Build ordered failover list skipping providers currently in cooldown."""
        env = self._merged_env()
        pref = (preferred or env.get("VIDEO_PROVIDER") or "both").strip().lower()
        if needs_voice_clone_or_ref:
            base = ["kaggle_t4x2", "google_colab", "hf_zerogpu", "google_flow"]
        elif pref in PROVIDERS_ORDER:
            base = [pref] + [p for p in PROVIDERS_ORDER if p != pref]
        else:
            base = list(PROVIDERS_ORDER)

        hf_configured = bool(env.get("HF_ZEROGPU_SPACE_URL", "").strip())
        chain: List[str] = []
        for pid in base:
            if pid == "hf_zerogpu" and not hf_configured and not include_unconfigured_hf:
                continue
            if self.is_in_cooldown(pid):
                continue
            chain.append(pid)
        return chain

    def build_hf_adapter(self) -> HfZeroGpuAdapter:
        env = self._merged_env()
        return HfZeroGpuAdapter(
            space_url=env.get("HF_ZEROGPU_SPACE_URL", ""),
            hf_token=env.get("HF_TOKEN", ""),
        )


def main(argv: Optional[List[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Multi-Cloud GPU Provider Router")
    parser.add_argument("--preferred", default=None)
    parser.add_argument("--ref-voice", action="store_true")
    args = parser.parse_args(argv)
    router = CloudGpuRouter()
    chain = router.choose_provider_chain(preferred=args.preferred, needs_voice_clone_or_ref=args.ref_voice)
    specs = [router.get_spec(p).__dict__ for p in chain]
    print(json.dumps({"chain": chain, "prompt": RUNTIME_CHOICE_PROMPT_HI, "specs": specs}, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
