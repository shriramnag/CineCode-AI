"""Standalone 7-tier free AI API Fallback Router for CineCode-AI (Android / Termux).

Priority order:
  1. Google AI Studio (Gemini API)
  2. Groq
  3. Cerebras
  4. OpenRouter (Free tier)
  5. GitHub Models
  6. Mistral
  7. Local Offline Backup (Termux `llama.cpp` server on http://127.0.0.1:8080)

Pure Python stdlib implementation optimized for 4GB RAM / 64GB storage smartphones.
"""

from __future__ import annotations

import argparse
import json
import logging
import os
import sys
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from logging.handlers import RotatingFileHandler
from pathlib import Path
from typing import Any, Mapping

try:
    from .local_ai_client import LocalAiClient
    from .version_manager import read_version
except ImportError:
    from local_ai_client import LocalAiClient
    from version_manager import read_version

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_CONFIG_PATH = BASE_DIR / "config" / "providers.json"
DEFAULT_ENV_PATH = BASE_DIR / ".env"
DEFAULT_LOG_PATH = BASE_DIR / "logs" / "fallback_router.log"


@dataclass(frozen=True)
class ProviderAttempt:
    provider_id: str
    provider_name: str
    model: str
    ok: bool
    status_code: int = 0
    reason: str = ""
    latency_ms: int = 0


@dataclass(frozen=True)
class RouterResponse:
    ok: bool
    text: str = ""
    provider_id: str = ""
    provider_name: str = ""
    model: str = ""
    latency_ms: int = 0
    attempts: list[ProviderAttempt] = field(default_factory=list)
    error: str = ""


def parse_env_file(env_path: Path) -> dict[str, str]:
    """Read key=value pairs from `.env` safely without external packages."""
    parsed: dict[str, str] = {}
    if not env_path.is_file():
        return parsed
    for raw_line in env_path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("export "):
            line = line[len("export "):].strip()
        if "=" not in line:
            continue
        key, val = line.split("=", 1)
        key = key.strip()
        val = val.strip()
        if len(val) >= 2 and ((val[0] == val[-1] == '"') or (val[0] == val[-1] == "'")):
            val = val[1:-1]
        if key:
            parsed[key] = val
    return parsed


def _setup_logger(log_path: Path | None) -> logging.Logger:
    logger = logging.getLogger("cinecode_ai_fallback.router")
    logger.setLevel(logging.INFO)
    if not logger.handlers:
        fmt = logging.Formatter("%(asctime)s [%(levelname)s] %(message)s", "%Y-%m-%d %H:%M:%S")
        stream_h = logging.StreamHandler(sys.stderr)
        stream_h.setFormatter(fmt)
        logger.addHandler(stream_h)
        if log_path is not None:
            try:
                log_path.parent.mkdir(parents=True, exist_ok=True)
                file_h = RotatingFileHandler(log_path, maxBytes=256 * 1024, backupCount=1, encoding="utf-8")
                file_h.setFormatter(fmt)
                logger.addHandler(file_h)
            except OSError:
                pass
    return logger


def _redact_secret(text: str, secret: str) -> str:
    if secret and len(secret) > 6:
        return text.replace(secret, "***REDACTED***")
    return text


def _classify_http_error(status_code: int, body: str) -> tuple[str, bool]:
    """Return (reason_code, should_cooldown_provider)."""
    lower = body.lower()
    if status_code == 429 or "rate limit" in lower or "too many requests" in lower:
        return f"http_{status_code}_rate_limit", True
    if status_code == 402 or "quota" in lower or "resource_exhausted" in lower or "credits" in lower:
        return f"http_{status_code}_quota_exhausted", True
    if status_code in (401, 403):
        return f"http_{status_code}_auth_or_blocked", True
    if status_code >= 500 or status_code == 408:
        return f"http_{status_code}_server_error", False
    return f"http_{status_code}_error", False


def resolve_active_local_model(models_dir: Path | None = None) -> str:
    """Return model name resolved from `models/active.gguf` symlink, or '' if absent."""
    active_link = (models_dir or (BASE_DIR / "models")) / "active.gguf"
    try:
        if active_link.is_symlink() or active_link.exists():
            resolved = active_link.resolve(strict=True)
            if resolved.is_file():
                name = resolved.name
                return name[:-5] if name.lower().endswith(".gguf") else name
    except OSError:
        pass
    return ""


class FallbackRouter:
    """Routes chat completion requests across 6 free cloud APIs + local Termux llama.cpp."""

    def __init__(
        self,
        config_path: Path = DEFAULT_CONFIG_PATH,
        env_path: Path = DEFAULT_ENV_PATH,
        log_path: Path | None = DEFAULT_LOG_PATH,
        env_override: Mapping[str, str] | None = None,
        models_dir: Path | None = None,
    ) -> None:
        self.config_path = Path(config_path)
        self.env_path = Path(env_path)
        if models_dir is not None:
            self.models_dir = Path(models_dir)
        elif self.config_path.resolve() == DEFAULT_CONFIG_PATH.resolve():
            self.models_dir = BASE_DIR / "models"
        else:
            self.models_dir = self.config_path.parent / "models"
        self.logger = _setup_logger(log_path)
        self.version = read_version().format()

        self.env_vars: dict[str, str] = parse_env_file(self.env_path)
        # Process environment takes precedence over .env file
        for k, v in os.environ.items():
            if v:
                self.env_vars[k] = v
        if env_override:
            for k, v in env_override.items():
                self.env_vars[k] = v

        self.config = self._load_config()
        self.providers = sorted(
            self.config.get("providers", []),
            key=lambda p: int(p.get("priority", 999)),
        )
        self._cooldown_until: dict[str, float] = {}

    def _load_config(self) -> dict[str, Any]:
        if not self.config_path.is_file():
            raise FileNotFoundError(f"Providers config not found: {self.config_path}")
        return json.loads(self.config_path.read_text(encoding="utf-8"))

    def _resolve_api_key(self, provider: dict[str, Any]) -> str:
        env_name = str(provider.get("api_key_env", "")).strip()
        if env_name and self.env_vars.get(env_name, "").strip():
            return self.env_vars[env_name].strip()
        return str(provider.get("api_key", "")).strip()

    def _build_messages(self, prompt: str, system_prompt: str | None = None) -> list[dict[str, str]]:
        messages: list[dict[str, str]] = []
        if system_prompt and system_prompt.strip():
            messages.append({"role": "system", "content": system_prompt.strip()})
        messages.append({"role": "user", "content": prompt})
        return messages

    def chat(
        self,
        prompt: str | None = None,
        *,
        messages: list[dict[str, Any]] | None = None,
        system_prompt: str | None = None,
        max_tokens: int | None = None,
        temperature: float | None = None,
        respect_cooldown: bool = True,
    ) -> RouterResponse:
        """Execute a request using the strict 7-tier fallback cascade."""
        if messages is None:
            if not prompt or not prompt.strip():
                return RouterResponse(ok=False, error="Empty prompt provided")
            messages = self._build_messages(prompt, system_prompt)

        req_max_tokens = int(max_tokens or self.config.get("max_tokens", 512))
        req_temp = float(temperature if temperature is not None else self.config.get("temperature", 0.7))
        online_timeout = float(self.config.get("request_timeout_seconds", 18))
        local_timeout = float(self.config.get("local_timeout_seconds", 60))
        cooldown_sec = float(self.config.get("cooldown_seconds_on_rate_limit", 60))

        attempts: list[ProviderAttempt] = []
        now = time.monotonic()

        for provider in self.providers:
            pid = str(provider.get("id", "unknown"))
            pname = str(provider.get("name", pid))
            ptype = str(provider.get("type", "openai"))
            model = str(provider.get("model", ""))

            if not provider.get("enabled", True):
                attempts.append(ProviderAttempt(pid, pname, model, False, reason="disabled"))
                continue

            requires_key = bool(provider.get("requires_api_key", ptype != "local"))
            api_key = self._resolve_api_key(provider)
            if requires_key and not api_key:
                attempts.append(ProviderAttempt(pid, pname, model, False, reason="missing_api_key"))
                self.logger.info("[SKIP] %s (%s): missing API key", pname, pid)
                continue

            if respect_cooldown and ptype != "local":
                until = self._cooldown_until.get(pid, 0.0)
                if now < until:
                    remaining = int(until - now) + 1
                    attempts.append(
                        ProviderAttempt(pid, pname, model, False, reason=f"cooldown_{remaining}s")
                    )
                    self.logger.info("[SKIP] %s (%s): in rate-limit cooldown (%ds left)", pname, pid, remaining)
                    continue

            if ptype == "local":
                attempt, reply = self._call_local(provider, messages, req_max_tokens, req_temp, local_timeout)
            elif ptype == "gemini":
                attempt, reply = self._call_gemini(provider, api_key, messages, req_max_tokens, req_temp, online_timeout)
            else:
                attempt, reply = self._call_openai(provider, api_key, messages, req_max_tokens, req_temp, online_timeout)

            attempts.append(attempt)
            if attempt.ok:
                fallback_count = sum(1 for a in attempts[:-1] if not a.ok)
                self.logger.info(
                    "[OK] Answered by %s (%s | model=%s | %dms | prior_skips_or_failures=%d)",
                    pname,
                    pid,
                    attempt.model,
                    attempt.latency_ms,
                    fallback_count,
                )
                return RouterResponse(
                    ok=True,
                    text=reply,
                    provider_id=pid,
                    provider_name=pname,
                    model=attempt.model,
                    latency_ms=attempt.latency_ms,
                    attempts=attempts,
                )

            # Set short rate-limit cooldown when appropriate
            if ptype != "local" and (
                attempt.status_code in (401, 402, 403, 429) or "rate_limit" in attempt.reason or "quota" in attempt.reason
            ):
                self._cooldown_until[pid] = time.monotonic() + cooldown_sec

            self.logger.warning(
                "[FALLBACK] %s (%s) failed: %s (%dms) -> switching to next tier",
                pname,
                pid,
                attempt.reason,
                attempt.latency_ms,
            )

        summary = "; ".join(f"{a.provider_id}:{a.reason}" for a in attempts)
        self.logger.error("[ALL_FAILED] All 7 tiers unavailable: %s", summary)
        return RouterResponse(
            ok=False,
            attempts=attempts,
            error=f"All providers failed or skipped ({summary})",
        )

    def _call_gemini(
        self,
        provider: dict[str, Any],
        api_key: str,
        messages: list[dict[str, Any]],
        max_tokens: int,
        temperature: float,
        timeout: float,
    ) -> tuple[ProviderAttempt, str]:
        started = time.monotonic()
        pid = str(provider["id"])
        pname = str(provider["name"])
        model = str(provider.get("model", "gemini-2.0-flash"))
        endpoint = str(provider["endpoint"]).format(model=model)

        system_parts: list[dict[str, str]] = []
        contents: list[dict[str, Any]] = []
        for msg in messages:
            role = str(msg.get("role", "user")).lower()
            content = str(msg.get("content", ""))
            if role == "system":
                system_parts.append({"text": content})
            else:
                gem_role = "model" if role == "assistant" else "user"
                contents.append({"role": gem_role, "parts": [{"text": content}]})

        body_obj: dict[str, Any] = {
            "contents": contents,
            "generationConfig": {
                "temperature": temperature,
                "maxOutputTokens": max_tokens,
            },
        }
        if system_parts:
            body_obj["systemInstruction"] = {"parts": system_parts}

        req = urllib.request.Request(
            endpoint,
            data=json.dumps(body_obj).encode("utf-8"),
            method="POST",
            headers={
                "Content-Type": "application/json",
                "x-goog-api-key": api_key,
                "User-Agent": f"CineCode-AI-FallbackRouter/{self.version}",
            },
        )
        return self._execute_http(pid, pname, model, req, api_key, timeout, started, parser="gemini")

    def _call_openai(
        self,
        provider: dict[str, Any],
        api_key: str,
        messages: list[dict[str, Any]],
        max_tokens: int,
        temperature: float,
        timeout: float,
    ) -> tuple[ProviderAttempt, str]:
        started = time.monotonic()
        pid = str(provider["id"])
        pname = str(provider["name"])
        model = str(provider.get("model", ""))
        endpoint = str(provider["endpoint"])

        headers = {
            "Content-Type": "application/json",
            "Authorization": f"Bearer {api_key}",
            "User-Agent": f"CineCode-AI-FallbackRouter/{self.version}",
        }
        extra_headers = provider.get("extra_headers") or {}
        if isinstance(extra_headers, dict):
            for hk, hv in extra_headers.items():
                headers[str(hk)] = str(hv)

        body_obj = {
            "model": model,
            "messages": messages,
            "max_tokens": max_tokens,
            "temperature": temperature,
        }
        req = urllib.request.Request(
            endpoint,
            data=json.dumps(body_obj).encode("utf-8"),
            method="POST",
            headers=headers,
        )
        return self._execute_http(pid, pname, model, req, api_key, timeout, started, parser="openai")

    def _execute_http(
        self,
        pid: str,
        pname: str,
        model: str,
        req: urllib.request.Request,
        api_key: str,
        timeout: float,
        started: float,
        *,
        parser: str,
    ) -> tuple[ProviderAttempt, str]:
        try:
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                raw = resp.read().decode("utf-8", errors="replace")
                data = json.loads(raw)
                text = self._extract_reply(data, parser)
                latency_ms = int((time.monotonic() - started) * 1000)
                if not text:
                    return (
                        ProviderAttempt(pid, pname, model, False, resp.status, "empty_response", latency_ms),
                        "",
                    )
                return (
                    ProviderAttempt(pid, pname, model, True, resp.status, "ok", latency_ms),
                    text,
                )
        except urllib.error.HTTPError as exc:
            body = ""
            try:
                body = exc.read().decode("utf-8", errors="replace")[:300]
            except Exception:
                pass
            finally:
                exc.close()
            body = _redact_secret(body, api_key)
            reason, _ = _classify_http_error(exc.code, body)
            latency_ms = int((time.monotonic() - started) * 1000)
            return ProviderAttempt(pid, pname, model, False, exc.code, f"{reason}: {body}".strip(": "), latency_ms), ""
        except TimeoutError as exc:
            latency_ms = int((time.monotonic() - started) * 1000)
            return ProviderAttempt(pid, pname, model, False, 0, f"timeout: {exc}", latency_ms), ""
        except (urllib.error.URLError, OSError) as exc:
            latency_ms = int((time.monotonic() - started) * 1000)
            msg = _redact_secret(str(exc), api_key)
            # urllib may wrap socket.timeout inside URLError.reason
            reason_code = "timeout" if "timed out" in msg.lower() else "network_error"
            return ProviderAttempt(pid, pname, model, False, 0, f"{reason_code}: {msg}", latency_ms), ""
        except (json.JSONDecodeError, ValueError, KeyError, IndexError) as exc:
            latency_ms = int((time.monotonic() - started) * 1000)
            return ProviderAttempt(pid, pname, model, False, 0, f"invalid_response: {exc}", latency_ms), ""

    def _extract_reply(self, data: dict[str, Any], parser: str) -> str:
        if parser == "gemini":
            candidates = data.get("candidates") or []
            if not candidates:
                return ""
            parts = ((candidates[0] or {}).get("content") or {}).get("parts") or []
            return "".join(str(p.get("text", "")) for p in parts if isinstance(p, dict)).strip()

        choices = data.get("choices") or []
        if not choices or not isinstance(choices[0], dict):
            return ""
        msg = choices[0].get("message")
        if isinstance(msg, dict):
            content = msg.get("content")
            if isinstance(content, str):
                return content.strip()
        return str(choices[0].get("text") or "").strip()

    def resolve_local_model(self, provider: dict[str, Any]) -> str:
        """Prefer actual `models/active.gguf` symlink target over env/config defaults."""
        active_model = resolve_active_local_model(self.models_dir)
        if active_model:
            return active_model
        model_env = str(provider.get("model_env", "LOCAL_LLM_MODEL")).strip()
        fallback = str(provider.get("model", "qwen2.5-1.5b-instruct-q4_k_m"))
        return self.env_vars.get(model_env, fallback).strip() or fallback

    def _call_local(
        self,
        provider: dict[str, Any],
        messages: list[dict[str, Any]],
        max_tokens: int,
        temperature: float,
        timeout: float,
    ) -> tuple[ProviderAttempt, str]:
        pid = str(provider["id"])
        pname = str(provider["name"])
        base_url_env = str(provider.get("base_url_env", "LOCAL_LLM_URL")).strip()

        endpoint = str(provider.get("endpoint", "http://127.0.0.1:8080/v1/chat/completions"))
        default_base = endpoint.split("/v1/")[0] if "/v1/" in endpoint else "http://127.0.0.1:8080"
        base_url = self.env_vars.get(base_url_env, default_base).strip() or default_base
        model = self.resolve_local_model(provider)

        client = LocalAiClient(base_url=base_url, model=model, timeout_seconds=timeout)
        res = client.chat_completion(
            messages=messages,
            model=model,
            max_tokens=max_tokens,
            temperature=temperature,
            timeout_seconds=timeout,
        )
        if res.ok:
            return ProviderAttempt(pid, pname, res.model or model, True, res.status_code, "ok", res.latency_ms), res.text
        reason = f"{res.error_code}: {res.error_message}".strip(": ")
        return ProviderAttempt(pid, pname, model, False, res.status_code, reason, res.latency_ms), ""

    def status_report(self) -> list[dict[str, Any]]:
        """Return non-secret status summary for all 7 tiers + local server health."""
        report: list[dict[str, Any]] = []
        for p in self.providers:
            pid = str(p.get("id"))
            ptype = str(p.get("type", "openai"))
            if ptype == "local":
                base_url = self.env_vars.get(str(p.get("base_url_env", "LOCAL_LLM_URL")), "http://127.0.0.1:8080")
                ok, health = LocalAiClient(base_url=base_url).health_check(timeout_seconds=1.5)
                report.append(
                    {
                        "priority": p.get("priority"),
                        "id": pid,
                        "name": p.get("name"),
                        "configured": True,
                        "ready": ok,
                        "detail": health,
                        "model": self.resolve_local_model(p),
                    }
                )
            else:
                has_key = bool(self._resolve_api_key(p))
                report.append(
                    {
                        "priority": p.get("priority"),
                        "id": pid,
                        "name": p.get("name"),
                        "configured": has_key,
                        "ready": has_key and bool(p.get("enabled", True)),
                        "detail": "key_set" if has_key else f"missing_{p.get('api_key_env', 'key')}",
                        "model": p.get("model"),
                    }
                )
        return report


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI 7-Tier Free AI Fallback Router")
    parser.add_argument("--prompt", "-p", help="Prompt text to send to the AI router")
    parser.add_argument("--system", "-s", default="You are a concise, helpful CineCode-AI coding and video assistant.")
    parser.add_argument("--status", action="store_true", help="Print configured providers & offline server status")
    parser.add_argument("--config", type=Path, default=DEFAULT_CONFIG_PATH)
    parser.add_argument("--env-file", type=Path, default=DEFAULT_ENV_PATH)
    parser.add_argument("--json", action="store_true", help="Emit JSON output")
    args = parser.parse_args()

    router = FallbackRouter(config_path=args.config, env_path=args.env_file)
    if args.status:
        payload = {"version": router.version, "providers": router.status_report()}
        if args.json:
            print(json.dumps(payload, indent=2, ensure_ascii=False))
        else:
            print(f"CineCode-AI Fallback Router ({router.version})")
            for item in payload["providers"]:
                mark = "READY" if item["ready"] else "SKIP/OFF"
                print(f"  {item['priority']}. [{mark}] {item['name']} ({item['model']}) -> {item['detail']}")
        return 0

    if not args.prompt:
        parser.print_help()
        return 1

    res = router.chat(args.prompt, system_prompt=args.system)
    if args.json:
        print(
            json.dumps(
                {
                    "ok": res.ok,
                    "provider_id": res.provider_id,
                    "provider_name": res.provider_name,
                    "model": res.model,
                    "latency_ms": res.latency_ms,
                    "text": res.text,
                    "error": res.error,
                    "attempts": [a.__dict__ for a in res.attempts],
                },
                indent=2,
                ensure_ascii=False,
            )
        )
    elif res.ok:
        print(f"[{res.provider_name} | {res.model} | {res.latency_ms}ms]")
        print(res.text)
    else:
        print(f"ERROR: {res.error}", file=sys.stderr)
    return 0 if res.ok else 2


if __name__ == "__main__":
    raise SystemExit(main())
