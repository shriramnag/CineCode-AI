"""Lightweight Python client for Termux `llama.cpp` server (OpenAI-compatible on localhost:8080).

Zero external dependencies (Python stdlib only) to minimize RAM & storage footprint
on 4GB RAM / 64GB storage Android devices.
"""

from __future__ import annotations

import json
import time
import urllib.error
import urllib.request
from dataclasses import dataclass
from typing import Any


@dataclass(frozen=True)
class LocalAiResult:
    ok: bool
    text: str = ""
    model: str = ""
    status_code: int = 0
    error_code: str = ""
    error_message: str = ""
    latency_ms: int = 0


class LocalAiClient:
    """Connector for local `llama-server` (`llama.cpp`) running on Termux ARM64."""

    DEFAULT_BASE_URL = "http://127.0.0.1:8080"

    def __init__(
        self,
        base_url: str = DEFAULT_BASE_URL,
        model: str = "qwen2.5-1.5b-instruct-q4_k_m",
        timeout_seconds: float = 60.0,
    ) -> None:
        self.base_url = base_url.rstrip("/")
        self.model = model
        self.timeout_seconds = timeout_seconds

    def health_check(self, timeout_seconds: float = 3.0) -> tuple[bool, str]:
        """Return (is_ready, status_detail) from llama.cpp `/health` endpoint."""
        url = f"{self.base_url}/health"
        req = urllib.request.Request(
            url,
            method="GET",
            headers={"User-Agent": "CineCode-AI-LocalClient/1.0"},
        )
        try:
            with urllib.request.urlopen(req, timeout=timeout_seconds) as resp:
                raw = resp.read().decode("utf-8", errors="replace")
                if not raw.strip():
                    return True, "ok"
                data = json.loads(raw)
                status = str(data.get("status", "ok")).lower()
                return status in ("ok", "ready", "no slot available"), status
        except urllib.error.HTTPError as exc:
            try:
                if exc.code == 503:
                    return False, "loading_model"
                return False, f"http_{exc.code}"
            finally:
                exc.close()
        except (urllib.error.URLError, TimeoutError, OSError) as exc:
            return False, f"unreachable: {exc}"
        except json.JSONDecodeError:
            return True, "ok"

    def list_models(self, timeout_seconds: float = 3.0) -> list[str]:
        """Fetch loaded model IDs from `/v1/models` when available."""
        url = f"{self.base_url}/v1/models"
        req = urllib.request.Request(
            url,
            method="GET",
            headers={"User-Agent": "CineCode-AI-LocalClient/1.0"},
        )
        try:
            with urllib.request.urlopen(req, timeout=timeout_seconds) as resp:
                data = json.loads(resp.read().decode("utf-8", errors="replace"))
                items = data.get("data") or []
                return [str(item.get("id")) for item in items if isinstance(item, dict) and item.get("id")]
        except Exception:
            return []

    def wait_until_ready(self, max_wait_seconds: float = 15.0, poll_interval: float = 0.5) -> bool:
        """Poll `/health` up to `max_wait_seconds` after server launch."""
        deadline = time.monotonic() + max_wait_seconds
        while time.monotonic() < deadline:
            ready, _ = self.health_check(timeout_seconds=2.0)
            if ready:
                return True
            time.sleep(poll_interval)
        return False

    def chat_completion(
        self,
        messages: list[dict[str, Any]],
        model: str | None = None,
        max_tokens: int = 512,
        temperature: float = 0.7,
        timeout_seconds: float | None = None,
    ) -> LocalAiResult:
        """Send an OpenAI-compatible chat request to `llama-server`."""
        started = time.monotonic()
        target_model = model or self.model
        timeout = timeout_seconds if timeout_seconds is not None else self.timeout_seconds
        url = f"{self.base_url}/v1/chat/completions"

        payload = json.dumps(
            {
                "model": target_model,
                "messages": messages,
                "max_tokens": max_tokens,
                "temperature": temperature,
                "stream": False,
            }
        ).encode("utf-8")

        req = urllib.request.Request(
            url,
            data=payload,
            method="POST",
            headers={
                "Content-Type": "application/json",
                "User-Agent": "CineCode-AI-LocalClient/1.0",
            },
        )

        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                body = resp.read().decode("utf-8", errors="replace")
                data = json.loads(body)
                choices = data.get("choices") or []
                text = ""
                if choices and isinstance(choices[0], dict):
                    msg = choices[0].get("message") or {}
                    text = str(msg.get("content") or choices[0].get("text") or "").strip()
                if not text:
                    return LocalAiResult(
                        ok=False,
                        status_code=resp.status,
                        error_code="empty_response",
                        error_message="Local llama.cpp returned an empty reply",
                        latency_ms=int((time.monotonic() - started) * 1000),
                    )
                return LocalAiResult(
                    ok=True,
                    text=text,
                    model=str(data.get("model") or target_model),
                    status_code=resp.status,
                    latency_ms=int((time.monotonic() - started) * 1000),
                )
        except urllib.error.HTTPError as exc:
            err_body = ""
            try:
                err_body = exc.read().decode("utf-8", errors="replace")[:300]
            except Exception:
                pass
            finally:
                exc.close()
            code = "local_model_loading" if exc.code == 503 else f"http_{exc.code}"
            return LocalAiResult(
                ok=False,
                status_code=exc.code,
                error_code=code,
                error_message=err_body or f"HTTP {exc.code} from local llama.cpp server",
                latency_ms=int((time.monotonic() - started) * 1000),
            )
        except TimeoutError as exc:
            return LocalAiResult(
                ok=False,
                error_code="timeout",
                error_message=f"Local llama.cpp timed out after {timeout}s: {exc}",
                latency_ms=int((time.monotonic() - started) * 1000),
            )
        except (urllib.error.URLError, OSError) as exc:
            return LocalAiResult(
                ok=False,
                error_code="local_server_unreachable",
                error_message=f"Local llama.cpp offline at {self.base_url}: {exc}",
                latency_ms=int((time.monotonic() - started) * 1000),
            )
        except (json.JSONDecodeError, ValueError) as exc:
            return LocalAiResult(
                ok=False,
                error_code="invalid_json",
                error_message=f"Malformed JSON from local llama.cpp: {exc}",
                latency_ms=int((time.monotonic() - started) * 1000),
            )
