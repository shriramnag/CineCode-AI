"""Task-aware AI orchestrator built cleanly on top of `FallbackRouter` + `OfflineMemory`.

Does NOT modify `api_fallback_router.py`. Adds:
1. Task-type routing (long_script/coding -> Gemini, fast_chat/agent_tool -> Groq, high_volume -> Cerebras, etc.)
2. Network connectivity probe (instant jump to Local Offline AI when mobile data is off)
3. SQLite offline prompt cache check (zero quota / zero data when prompt was already answered)
4. Lightweight status indicator strings (`Active: Groq`, `Quota Low: Switching...`, `Offline: Qwen 1.5B`)
"""

from __future__ import annotations

import argparse
import json
import socket
import sys
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Callable, Mapping

try:
    from .api_fallback_router import (
        DEFAULT_CONFIG_PATH,
        DEFAULT_ENV_PATH,
        DEFAULT_LOG_PATH,
        FallbackRouter,
        ProviderAttempt,
    )
    from .offline_memory import DEFAULT_DB_PATH, OfflineMemory
except ImportError:
    from api_fallback_router import (
        DEFAULT_CONFIG_PATH,
        DEFAULT_ENV_PATH,
        DEFAULT_LOG_PATH,
        FallbackRouter,
        ProviderAttempt,
    )
    from offline_memory import DEFAULT_DB_PATH, OfflineMemory


TASK_PRIORITY_MAP: dict[str, list[str]] = {
    "general": ["google_ai_studio", "groq", "cerebras", "openrouter", "github_models", "mistral", "local_llamacpp"],
    "long_script": ["google_ai_studio", "openrouter", "cerebras", "groq", "github_models", "mistral", "local_llamacpp"],
    "coding": ["google_ai_studio", "github_models", "mistral", "groq", "cerebras", "openrouter", "local_llamacpp"],
    "full_file": ["google_ai_studio", "mistral", "github_models", "openrouter", "cerebras", "groq", "local_llamacpp"],
    "fast_chat": ["groq", "cerebras", "google_ai_studio", "openrouter", "github_models", "mistral", "local_llamacpp"],
    "agent_tool": ["groq", "cerebras", "google_ai_studio", "github_models", "openrouter", "mistral", "local_llamacpp"],
    "high_volume": ["cerebras", "groq", "openrouter", "google_ai_studio", "github_models", "mistral", "local_llamacpp"],
    "code_backup": ["mistral", "github_models", "google_ai_studio", "groq", "cerebras", "openrouter", "local_llamacpp"],
}


def format_local_model_label(model_name: str) -> str:
    lower = model_name.lower()
    if "0.5b" in lower:
        return "Qwen 0.5B"
    if "1.5b" in lower:
        return "Qwen 1.5B"
    if "3b" in lower:
        return "Qwen 3B"
    return model_name or "Local AI"


def check_internet_available(host: str = "1.1.1.1", port: int = 443, timeout: float = 1.5) -> bool:
    """Fast TCP socket probe requiring zero HTTP overhead on mobile data."""
    try:
        with socket.create_connection((host, port), timeout=timeout):
            return True
    except OSError:
        return False


@dataclass(frozen=True)
class OrchestratorResponse:
    ok: bool
    text: str = ""
    task_type: str = "general"
    provider_id: str = ""
    provider_name: str = ""
    model: str = ""
    status_text: str = ""
    cache_hit: bool = False
    offline_mode: bool = False
    latency_ms: int = 0
    attempts: list[ProviderAttempt] = field(default_factory=list)
    error: str = ""


class SmartAiOrchestrator:
    """Lightweight task-routing, offline-cache, and status-reporting wrapper over `FallbackRouter`."""

    def __init__(
        self,
        *,
        config_path: Path = DEFAULT_CONFIG_PATH,
        env_path: Path = DEFAULT_ENV_PATH,
        log_path: Path | None = DEFAULT_LOG_PATH,
        db_path: Path = DEFAULT_DB_PATH,
        env_override: Mapping[str, str] | None = None,
        online_checker: Callable[[], bool] | None = None,
        on_status: Callable[[str], None] | None = None,
    ) -> None:
        self.router = FallbackRouter(
            config_path=config_path,
            env_path=env_path,
            log_path=log_path,
            env_override=env_override,
        )
        self.memory = OfflineMemory(db_path=db_path)
        self.online_checker = online_checker or check_internet_available
        self.on_status = on_status
        self.last_status = "Idle"

    def close(self) -> None:
        self.memory.close()

    def __enter__(self) -> "SmartAiOrchestrator":
        return self

    def __exit__(self, *args: object) -> None:
        self.close()

    def _emit_status(self, status: str) -> str:
        self.last_status = status
        if self.on_status is not None:
            self.on_status(status)
        return status

    def _ordered_providers_for_task(self, task_type: str, online: bool) -> list[dict[str, Any]]:
        priority_list = TASK_PRIORITY_MAP.get(task_type, TASK_PRIORITY_MAP["general"])
        rank = {pid: idx for idx, pid in enumerate(priority_list)}
        ordered = sorted(
            self.router.providers,
            key=lambda p: (rank.get(str(p.get("id")), 99), int(p.get("priority", 999))),
        )
        if not online:
            return [p for p in ordered if str(p.get("type", "")) == "local"]
        return ordered

    def _local_model_label(self) -> str:
        for p in self.router.providers:
            if str(p.get("type", "")) == "local":
                env_name = str(p.get("model_env", "LOCAL_LLM_MODEL"))
                model = self.router.env_vars.get(env_name, str(p.get("model", "qwen2.5-1.5b-instruct-q4_k_m")))
                return format_local_model_label(model)
        return "Local AI"

    def ask(
        self,
        prompt: str,
        *,
        task_type: str = "general",
        system_prompt: str = "",
        use_cache: bool = True,
        save_to_cache: bool = True,
        include_memory_context: bool = False,
        memory_category: str | None = None,
        max_tokens: int | None = None,
        temperature: float | None = None,
        cache_max_age_seconds: float | None = None,
    ) -> OrchestratorResponse:
        started = time.monotonic()
        clean_task = task_type.strip().lower() or "general"
        if not prompt or not prompt.strip():
            status = self._emit_status("Error: Empty Prompt")
            return OrchestratorResponse(ok=False, task_type=clean_task, status_text=status, error="Empty prompt provided")

        effective_system = system_prompt.strip()
        if include_memory_context:
            mem_block = self.memory.format_context_block(limit=5, category=memory_category, max_chars=1400)
            if mem_block:
                effective_system = f"{effective_system}\n\n{mem_block}".strip() if effective_system else mem_block

        # 1. Offline SQLite cache check BEFORE any API or local model call
        if use_cache:
            cached = self.memory.get_cached_response(
                prompt,
                system_prompt=effective_system,
                task_type=clean_task,
                max_age_seconds=cache_max_age_seconds,
            )
            if cached is not None:
                status = self._emit_status("Cache: Instant (Offline)")
                return OrchestratorResponse(
                    ok=True,
                    text=cached["text"],
                    task_type=clean_task,
                    provider_id=cached["provider_id"],
                    provider_name="Offline SQLite Cache",
                    model=cached["model"],
                    status_text=status,
                    cache_hit=True,
                    offline_mode=True,
                    latency_ms=int((time.monotonic() - started) * 1000),
                )

        # 2. Check mobile data / internet connectivity
        online = False
        try:
            online = bool(self.online_checker())
        except Exception:
            online = False

        local_label = self._local_model_label()
        if not online:
            self._emit_status(f"Offline: {local_label}")
        else:
            self._emit_status(f"Routing: {clean_task}")

        # Temporarily swap provider order cleanly without altering FallbackRouter source
        original_providers = self.router.providers
        try:
            self.router.providers = self._ordered_providers_for_task(clean_task, online=online)
            res = self.router.chat(
                prompt,
                system_prompt=effective_system or None,
                max_tokens=max_tokens,
                temperature=temperature,
            )
        finally:
            self.router.providers = original_providers

        if not res.ok:
            status = self._emit_status("Offline: No AI Available")
            return OrchestratorResponse(
                ok=False,
                task_type=clean_task,
                status_text=status,
                offline_mode=not online,
                latency_ms=int((time.monotonic() - started) * 1000),
                attempts=res.attempts,
                error=res.error,
            )

        if res.provider_id == "local_llamacpp":
            had_online_failures = any(
                (not a.ok and a.reason not in ("disabled", "missing_api_key"))
                for a in res.attempts[:-1]
            )
            if had_online_failures:
                self._emit_status("Quota Low: Switching...")
            status = self._emit_status(f"Offline: {format_local_model_label(res.model)}")
        else:
            had_real_fail = any(
                (not a.ok and a.reason not in ("disabled", "missing_api_key"))
                for a in res.attempts[:-1]
            )
            if had_real_fail:
                self._emit_status("Quota Low: Switching...")
                status = self._emit_status(f"Quota Low: Switching... -> Active: {res.provider_name}")
            else:
                status = self._emit_status(f"Active: {res.provider_name}")

        if save_to_cache:
            self.memory.save_cached_response(
                prompt,
                res.text,
                provider_id=res.provider_id,
                model=res.model,
                system_prompt=effective_system,
                task_type=clean_task,
            )

        return OrchestratorResponse(
            ok=True,
            text=res.text,
            task_type=clean_task,
            provider_id=res.provider_id,
            provider_name=res.provider_name,
            model=res.model,
            status_text=status,
            cache_hit=False,
            offline_mode=(not online or res.provider_id == "local_llamacpp"),
            latency_ms=int((time.monotonic() - started) * 1000),
            attempts=res.attempts,
        )


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Smart Task-Aware AI Orchestrator")
    parser.add_argument("--prompt", "-p", help="Prompt text")
    parser.add_argument("--task", "-t", default="general", choices=sorted(TASK_PRIORITY_MAP.keys()))
    parser.add_argument("--system", "-s", default="")
    parser.add_argument("--no-cache", action="store_true")
    parser.add_argument("--with-memory", action="store_true")
    parser.add_argument("--json", action="store_true")
    parser.add_argument("--status", action="store_true")
    args = parser.parse_args()

    with SmartAiOrchestrator() as orch:
        if args.status:
            online = check_internet_available()
            print(
                json.dumps(
                    {
                        "online": online,
                        "status": f"Online" if online else f"Offline: {orch._local_model_label()}",
                        "memory": orch.memory.stats(),
                        "providers": orch.router.status_report(),
                    },
                    indent=2,
                    ensure_ascii=False,
                )
            )
            return 0
        if not args.prompt:
            parser.print_help()
            return 1
        res = orch.ask(
            args.prompt,
            task_type=args.task,
            system_prompt=args.system,
            use_cache=not args.no_cache,
            include_memory_context=args.with_memory,
        )
        if args.json:
            print(
                json.dumps(
                    {
                        "ok": res.ok,
                        "status_text": res.status_text,
                        "cache_hit": res.cache_hit,
                        "offline_mode": res.offline_mode,
                        "provider_id": res.provider_id,
                        "model": res.model,
                        "latency_ms": res.latency_ms,
                        "text": res.text,
                        "error": res.error,
                    },
                    indent=2,
                    ensure_ascii=False,
                )
            )
        elif res.ok:
            print(f"[{res.status_text} | {res.latency_ms}ms]")
            print(res.text)
        else:
            print(f"[{res.status_text}] {res.error}", file=sys.stderr)
        return 0 if res.ok else 2


if __name__ == "__main__":
    raise SystemExit(main())
