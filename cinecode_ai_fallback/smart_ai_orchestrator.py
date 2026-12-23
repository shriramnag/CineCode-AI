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
import os
import socket
import subprocess
import sys
import tempfile
import time
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Callable, Mapping

try:
    from .api_fallback_router import (
        BASE_DIR,
        DEFAULT_CONFIG_PATH,
        DEFAULT_ENV_PATH,
        DEFAULT_LOG_PATH,
        FallbackRouter,
        ProviderAttempt,
    )
    from .offline_memory import DEFAULT_DB_PATH, OfflineMemory
except ImportError:
    from api_fallback_router import (
        BASE_DIR,
        DEFAULT_CONFIG_PATH,
        DEFAULT_ENV_PATH,
        DEFAULT_LOG_PATH,
        FallbackRouter,
        ProviderAttempt,
    )
    from offline_memory import DEFAULT_DB_PATH, OfflineMemory

DEFAULT_MODE_STATE_PATH = BASE_DIR / "config" / "mode_state.json"
DEFAULT_START_SCRIPT = BASE_DIR / "start_ai.sh"
DEFAULT_STOP_SCRIPT = BASE_DIR / "stop_ai.sh"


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


def format_mode_badge(
    *,
    force_offline: bool,
    online: bool,
    active_provider_name: str = "",
    local_model_label: str = "Qwen 0.5B",
) -> str:
    """Return UI live status badge like `● Offline: Qwen 0.5B` or `● Online: Groq`."""
    if force_offline or not online:
        return f"● Offline: {local_model_label or 'Local AI'}"
    clean_name = (active_provider_name or "").strip()
    if clean_name:
        return f"● Online: {clean_name}"
    return "● Online: No API Key"


def read_mode_state(mode_state_path: Path = DEFAULT_MODE_STATE_PATH) -> dict[str, Any]:
    """Read persistent `force_offline` toggle safely, defaulting to False."""
    path = Path(mode_state_path)
    if not path.is_file():
        return {"force_offline": False, "updated_at": ""}
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        if isinstance(data, dict):
            return {
                "force_offline": bool(data.get("force_offline", False)),
                "updated_at": str(data.get("updated_at", "")),
            }
    except (OSError, json.JSONDecodeError, ValueError):
        pass
    return {"force_offline": False, "updated_at": ""}


def write_mode_state(
    force_offline: bool,
    mode_state_path: Path = DEFAULT_MODE_STATE_PATH,
) -> dict[str, Any]:
    """Atomically persist `force_offline` toggle to `config/mode_state.json`."""
    path = Path(mode_state_path)
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "force_offline": bool(force_offline),
        "updated_at": datetime.now(timezone.utc).isoformat(timespec="seconds"),
    }
    fd, tmp_name = tempfile.mkstemp(prefix=".mode_state.tmp.", dir=str(path.parent))
    tmp_path = Path(tmp_name)
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as fh:
            json.dump(payload, fh, indent=2, ensure_ascii=False)
            fh.write("\n")
            fh.flush()
            os.fsync(fh.fileno())
        os.replace(tmp_path, path)
    except Exception:
        try:
            tmp_path.unlink(missing_ok=True)
        except OSError:
            pass
        raise
    return payload


def _run_server_script(script_path: Path, timeout_seconds: float = 25.0) -> tuple[bool, str]:
    path = Path(script_path)
    if not path.is_file():
        return False, f"script_not_found: {path}"
    try:
        proc = subprocess.run(
            ["bash", str(path)],
            cwd=str(path.parent),
            capture_output=True,
            text=True,
            timeout=timeout_seconds,
            shell=False,
            check=False,
        )
        out = ((proc.stdout or "") + "\n" + (proc.stderr or "")).strip()
        return proc.returncode == 0, out[-800:]
    except (OSError, subprocess.TimeoutExpired) as exc:
        return False, str(exc)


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
    badge: str = ""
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
        mode_state_path: Path = DEFAULT_MODE_STATE_PATH,
        start_script: Path = DEFAULT_START_SCRIPT,
        stop_script: Path = DEFAULT_STOP_SCRIPT,
        env_override: Mapping[str, str] | None = None,
        online_checker: Callable[[], bool] | None = None,
        on_status: Callable[[str], None] | None = None,
        server_runner: Callable[[Path], tuple[bool, str]] | None = None,
    ) -> None:
        self.router = FallbackRouter(
            config_path=config_path,
            env_path=env_path,
            log_path=log_path,
            env_override=env_override,
        )
        self.memory = OfflineMemory(db_path=db_path)
        self.mode_state_path = Path(mode_state_path)
        self.start_script = Path(start_script)
        self.stop_script = Path(stop_script)
        self.online_checker = online_checker or check_internet_available
        self.on_status = on_status
        self.server_runner = server_runner or _run_server_script
        self.last_status = "Idle"

    def is_force_offline(self) -> bool:
        return bool(read_mode_state(self.mode_state_path).get("force_offline", False))

    def _active_online_provider_name(self, providers: list[dict[str, Any]]) -> str:
        for item in providers:
            if item.get("id") != "local_llamacpp" and item.get("ready"):
                return str(item.get("name") or item.get("id") or "")
        return ""

    def get_status_payload(self) -> dict[str, Any]:
        mode_state = read_mode_state(self.mode_state_path)
        force_offline = bool(mode_state.get("force_offline", False))
        online = False
        try:
            online = bool(self.online_checker())
        except Exception:
            online = False
        providers = self.router.status_report()
        local_label = self._local_model_label()
        active_online = self._active_online_provider_name(providers)
        badge = format_mode_badge(
            force_offline=force_offline,
            online=online,
            active_provider_name=active_online,
            local_model_label=local_label,
        )
        return {
            "online": online,
            "force_offline": force_offline,
            "mode": "offline" if force_offline else "online",
            "badge": badge,
            "status": "Offline: " + local_label if (force_offline or not online) else "Online",
            "updated_at": str(mode_state.get("updated_at", "")),
            "memory": self.memory.stats(),
            "providers": providers,
        }

    def set_force_offline(self, force_offline: bool, *, manage_server: bool = True) -> dict[str, Any]:
        state = write_mode_state(force_offline, self.mode_state_path)
        server_ok = True
        server_action = "none"
        server_output = ""
        if manage_server:
            if force_offline:
                server_action = "start_ai"
                server_ok, server_output = self.server_runner(self.start_script)
            else:
                server_action = "stop_ai"
                server_ok, server_output = self.server_runner(self.stop_script)
        payload = self.get_status_payload()
        payload.update(
            {
                "ok": server_ok,
                "force_offline": state["force_offline"],
                "server_action": server_action,
                "server_output": server_output,
            }
        )
        return payload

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
                return format_local_model_label(self.router.resolve_local_model(p))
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
                    badge=f"● Offline: Cache ({self._local_model_label()})",
                    cache_hit=True,
                    offline_mode=True,
                    latency_ms=int((time.monotonic() - started) * 1000),
                )

        # 2. Respect Force Offline toggle before checking internet connectivity
        force_offline = self.is_force_offline()
        online = False
        if not force_offline:
            try:
                online = bool(self.online_checker())
            except Exception:
                online = False

        local_label = self._local_model_label()
        if force_offline or not online:
            self._emit_status(f"Offline: {local_label}")
        else:
            self._emit_status(f"Routing: {clean_task}")

        # Temporarily swap provider order cleanly without altering FallbackRouter source
        original_providers = self.router.providers
        try:
            self.router.providers = self._ordered_providers_for_task(clean_task, online=(online and not force_offline))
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
                badge=f"● Offline: {local_label}",
                offline_mode=(force_offline or not online),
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
            lbl = format_local_model_label(res.model)
            status = self._emit_status(f"Offline: {lbl}")
            badge = f"● Offline: {lbl}"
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
            badge = f"● Online: {res.provider_name}"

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
            badge=badge,
            cache_hit=False,
            offline_mode=(force_offline or not online or res.provider_id == "local_llamacpp"),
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
    parser.add_argument("--mode", choices=["offline", "online", "status"], help="Switch Force Offline mode or print mode status")
    parser.add_argument("--no-server", action="store_true", help="Update mode_state.json without running start_ai.sh / stop_ai.sh")
    args = parser.parse_args()

    with SmartAiOrchestrator() as orch:
        if args.mode in ("offline", "online"):
            payload = orch.set_force_offline(args.mode == "offline", manage_server=not args.no_server)
            print(json.dumps(payload, indent=2, ensure_ascii=False))
            return 0 if payload.get("ok", True) else 2
        if args.mode == "status" or args.status:
            print(json.dumps(orch.get_status_payload(), indent=2, ensure_ascii=False))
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
                        "badge": res.badge,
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
            print(f"[{res.badge or res.status_text} | {res.latency_ms}ms]")
            print(res.text)
        else:
            print(f"[{res.badge or res.status_text}] {res.error}", file=sys.stderr)
        return 0 if res.ok else 2


if __name__ == "__main__":
    raise SystemExit(main())
