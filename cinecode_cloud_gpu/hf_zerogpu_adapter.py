"""Lightweight Hugging Face ZeroGPU fallback adapter for CineCode-AI.

Pure Python standard library only (safe for 4GB RAM Android/Termux devices).
Zero hardcoded tokens or private Space URLs — each user may configure their own
optional `HF_ZEROGPU_SPACE_URL` and `HF_TOKEN` inside local `0600` config.
"""

from __future__ import annotations

import json
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from typing import Any, Callable, Dict, Optional

ALLOWED_HF_SUFFIXES = (".hf.space", "huggingface.co")
DEFAULT_TIMEOUT_S = 60


@dataclass
class ZeroGpuResult:
    ok: bool
    output_url: str = ""
    error: str = ""
    retryable: bool = False
    cold_start: bool = False
    http_status: int = 0
    raw: Optional[Dict[str, Any]] = None


def validate_hf_url(raw_url: str) -> str:
    clean = (raw_url or "").strip()
    if not clean:
        return ""
    parsed = urllib.parse.urlparse(clean)
    host = (parsed.hostname or "").lower()
    if parsed.scheme != "https" or not any(host == s or host.endswith(s) for s in ALLOWED_HF_SUFFIXES):
        raise ValueError(f"Only HTTPS Hugging Face URLs are allowed, got: {raw_url!r}")
    return clean


class HfZeroGpuAdapter:
    """Thin stdlib client for Gradio/ZeroGPU HTTP endpoints with cold-start & 429 handling."""

    def __init__(
        self,
        space_url: str = "",
        hf_token: str = "",
        timeout_s: int = DEFAULT_TIMEOUT_S,
        requester: Optional[Callable[[str, Dict[str, Any], Dict[str, str], int], tuple[int, str]]] = None,
    ) -> None:
        self.space_url = validate_hf_url(space_url)
        self.hf_token = (hf_token or "").strip()
        self.timeout_s = timeout_s
        self._requester = requester

    def is_configured(self) -> bool:
        return bool(self.space_url)

    def _default_post(
        self,
        url: str,
        payload: Dict[str, Any],
        headers: Dict[str, str],
        timeout_s: int,
    ) -> tuple[int, str]:
        data = json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(url, data=data, headers=headers, method="POST")
        try:
            with urllib.request.urlopen(req, timeout=timeout_s) as resp:
                return int(resp.status), resp.read().decode("utf-8", errors="ignore")
        except urllib.error.HTTPError as exc:
            body = exc.read().decode("utf-8", errors="ignore")
            return int(exc.code), body
        except (urllib.error.URLError, TimeoutError) as exc:
            raise TimeoutError(str(exc)) from exc

    def submit_job(
        self,
        prompt: str,
        resolution: str = "480p",
        duration_s: int = 5,
        mode: str = "t2v",
        image_ref: str = "",
    ) -> ZeroGpuResult:
        if not self.space_url:
            return ZeroGpuResult(
                ok=False,
                error="HF_ZEROGPU_SPACE_URL is not configured by the user.",
                retryable=False,
            )
        endpoint = self.space_url.rstrip("/") + "/api/predict"
        payload = {
            "data": [prompt, resolution, int(duration_s), mode, image_ref],
        }
        headers = {
            "Content-Type": "application/json; charset=utf-8",
            "User-Agent": "CineCode-AI/1.0",
        }
        if self.hf_token:
            headers["Authorization"] = f"Bearer {self.hf_token}"

        try:
            fn = self._requester or self._default_post
            status, body = fn(endpoint, payload, headers, self.timeout_s)
        except TimeoutError as exc:
            return ZeroGpuResult(ok=False, error=f"timeout: {exc}", retryable=True, cold_start=True)

        low = body.lower()
        if status == 429 or "zerogpu" in low and "quota" in low:
            return ZeroGpuResult(
                ok=False,
                error="HF ZeroGPU quota or rate limit reached (HTTP 429).",
                retryable=True,
                http_status=status or 429,
            )
        if status in (502, 503, 504) or "loading" in low or "sleeping" in low:
            return ZeroGpuResult(
                ok=False,
                error="HF Space is waking up / cold-starting.",
                retryable=True,
                cold_start=True,
                http_status=status,
            )
        if status >= 400:
            return ZeroGpuResult(
                ok=False,
                error=f"HF ZeroGPU HTTP {status}: {body[:200]}",
                retryable=False,
                http_status=status,
            )
        try:
            parsed = json.loads(body) if body.strip() else {}
        except json.JSONDecodeError:
            return ZeroGpuResult(ok=False, error="Invalid JSON from HF ZeroGPU endpoint.", retryable=True, http_status=status)

        data = parsed.get("data")
        out_url = ""
        if isinstance(data, list) and data:
            first = data[0]
            if isinstance(first, str):
                out_url = first
            elif isinstance(first, dict):
                out_url = str(first.get("url") or first.get("path") or "")
        return ZeroGpuResult(ok=bool(out_url), output_url=out_url, http_status=status, raw=parsed, error="" if out_url else "No output URL returned.")
