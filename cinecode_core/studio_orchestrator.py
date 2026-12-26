"""Central Multi-Agent Studio Orchestrator & Safety Sandbox for CineCode-AI (2050-Ready).

Unifies:
  1. Immutable Creator Identity (`identity_guard.py`) prepended to EVERY agent prompt.
  2. 3-Layer Memory (`memory_manager.py`): short-term, long-term, and self-learning.
  3. Plug-and-Play Model Registry (`model_registry.json`) — zero single-model lock-in.
  4. Safety Sandbox Rules protecting `main`, per-user privacy, 4GB RAM budget, and GPU shutdown.
"""

from __future__ import annotations

import json
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional

try:
    from .identity_guard import CreatorIdentity, build_identity_prompt_header, load_identity
    from .memory_manager import MemoryManager
except ImportError:
    from identity_guard import CreatorIdentity, build_identity_prompt_header, load_identity
    from memory_manager import MemoryManager

DEFAULT_REGISTRY_PATH = Path(__file__).resolve().parent / "model_registry.json"

ROLE_OBJECTIVES = {
    "writer": "Scriptwriting, hook design, natural spoken Hindi/Devanagari narration, and beat timing.",
    "director": "Scene framing, camera angles, pacing, continuity (last-frame -> first-frame), and provider choice.",
    "editor": "FFmpeg assembly, clean 9:16 frames (subtitles opt-in), temp_edit_cache auto-clean.",
    "sound": "Voice sync, CC0 SFX/BGM selection, audio ducking, and -14 LUFS loudness polish.",
    "coder": "Modular, branch-isolated, tested code keeping `main` locked and zero hardcoded secrets.",
}

FORBIDDEN_COMMAND_PATTERNS = (
    "rm -rf /",
    "git push --force origin main",
    "git reset --hard origin/main",
)


class StudioOrchestrator:
    """Central hub assembling prompts, memory, model bindings, and sandbox checks."""

    def __init__(
        self,
        memory: Optional[MemoryManager] = None,
        registry_path: Path | str = DEFAULT_REGISTRY_PATH,
        identity: Optional[CreatorIdentity] = None,
    ) -> None:
        self.identity = identity or load_identity()
        self.memory = memory or MemoryManager()
        self.registry_path = Path(registry_path)

    def load_registry(self) -> Dict[str, Any]:
        return json.loads(self.registry_path.read_text(encoding="utf-8"))

    def select_model(self, capability: str, preferred_id: Optional[str] = None) -> Dict[str, Any]:
        caps = self.load_registry().get("capabilities", {})
        candidates: List[Dict[str, Any]] = [
            m for m in caps.get(capability, []) if isinstance(m, dict) and m.get("enabled", False)
        ]
        if not candidates:
            raise KeyError(f"No enabled models registered for capability: {capability}")
        if preferred_id:
            for m in candidates:
                if m.get("id") == preferred_id:
                    return m
        candidates.sort(key=lambda m: int(m.get("priority", 100)))
        return candidates[0]

    def register_custom_model(
        self,
        capability: str,
        model_entry: Dict[str, Any],
        in_memory_only: bool = True,
    ) -> List[Dict[str, Any]]:
        """Validate a plug-and-play model descriptor without hardcoding secrets."""
        if not model_entry.get("id"):
            raise ValueError("Model entry must include 'id'.")
        forbidden_keys = {"api_key", "secret", "password", "token"}
        if any(k.lower() in forbidden_keys for k in model_entry.keys()):
            raise ValueError("Never store raw API keys or tokens inside model_registry.json.")
        reg = self.load_registry()
        bucket = reg.setdefault("capabilities", {}).setdefault(capability, [])
        bucket = [m for m in bucket if m.get("id") != model_entry["id"]]
        bucket.append(model_entry)
        reg["capabilities"][capability] = bucket
        if not in_memory_only:
            self.registry_path.write_text(json.dumps(reg, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        return bucket

    def build_agent_prompt(self, role: str, task: str, memory_query: str = "") -> str:
        role_key = role.strip().lower()
        if role_key not in ROLE_OBJECTIVES:
            raise ValueError(f"Unknown studio role {role!r}. Valid: {list(ROLE_OBJECTIVES.keys())}")
        header = build_identity_prompt_header(role=role_key, identity=self.identity)
        mem = self.memory.build_context(query=memory_query or task)
        return (
            f"{header}\n\n"
            f"### Role Objective ({role_key})\n{ROLE_OBJECTIVES[role_key]}\n\n"
            f"### 3-Layer Memory\n{mem}\n\n"
            f"### Sandbox Rules\n"
            f"- Keep `main` branch locked; make changes only on approved feature branches.\n"
            f"- Use per-user private accounts only; never hardcode personal emails/URLs/tokens.\n"
            f"- Purge `temp_edit_cache/` & `temp_plugin_cache/` after render/task.\n"
            f"- On Kaggle/Colab GPU tasks, confirm 'Draft Session off' / runtime disconnect.\n\n"
            f"### Current Task\n{task.strip()}"
        )

    @staticmethod
    def check_sandbox_command(command: str) -> tuple[bool, str]:
        low = (command or "").lower()
        for pat in FORBIDDEN_COMMAND_PATTERNS:
            if pat in low:
                return False, f"blocked_pattern:{pat}"
        return True, "ok"


def main() -> int:
    orch = StudioOrchestrator()
    print(orch.build_agent_prompt("director", "Plan a 45s 9:16 Hindi mystery Short"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
