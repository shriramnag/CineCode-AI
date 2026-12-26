"""Central Multi-Agent Studio Orchestrator & Safety Sandbox for CineCode-AI (2050-Ready).

Unifies:
  1. Immutable Creator Identity (`identity_guard.py`) prepended to EVERY agent prompt.
  2. 3-Layer Memory + SQLite FTS5 (`memory_manager.py`).
  3. Plug-and-Play Model Registry (`model_registry.json`).
  4. Durable Checkpointing (resume seamlessly after app close or network drop).
  5. Human-in-the-Loop Approval Gate for risky actions.
  6. Critic Reviewer integration (`critic_agent.py`) & Safety Sandbox Rules.
"""

from __future__ import annotations

import json
import sqlite3
import sys
import time
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

try:
    from .critic_agent import CriticAgent, CriticReport
    from .identity_guard import CreatorIdentity, build_identity_prompt_header, load_identity
    from .memory_manager import MemoryManager
except ImportError:
    from critic_agent import CriticAgent, CriticReport
    from identity_guard import CreatorIdentity, build_identity_prompt_header, load_identity
    from memory_manager import MemoryManager

DEFAULT_REGISTRY_PATH = Path(__file__).resolve().parent / "model_registry.json"
DEFAULT_CHECKPOINT_DB = Path.home() / ".config" / "cinecode" / "memory" / "checkpoints.db"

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

RISKY_APPROVAL_ACTIONS = {
    "publish_video": "सार्वजनिक पब्लिश करने से पहले यूज़र की पुष्टि अनिवार्य है।",
    "delete_file": "फ़ाइल/डेटा डिलीट करने से पहले यूज़र की मंज़ूरी अनिवार्य है।",
    "modify_main_branch": "`main` ब्रांच बदलने से पहले स्पष्ट मंज़ूरी अनिवार्य है।",
    "upload_public": "पब्लिक अपलोड से पहले यूज़र रिव्यू अनिवार्य है।",
    "spend_paid_credits": "पेड क्रेडिट खर्च करने से पहले यूज़र की मंज़ूरी अनिवार्य है।",
}


class StudioOrchestrator:
    """Central hub assembling prompts, memory, checkpoints, approval gates, and model bindings."""

    def __init__(
        self,
        memory: Optional[MemoryManager] = None,
        registry_path: Path | str = DEFAULT_REGISTRY_PATH,
        identity: Optional[CreatorIdentity] = None,
        checkpoint_db: Path | str = DEFAULT_CHECKPOINT_DB,
    ) -> None:
        self.identity = identity or load_identity()
        self.memory = memory or MemoryManager()
        self.registry_path = Path(registry_path)
        self.critic = CriticAgent()
        self.checkpoint_db = Path(checkpoint_db)
        self.checkpoint_db.parent.mkdir(parents=True, exist_ok=True)
        with sqlite3.connect(str(self.checkpoint_db)) as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS checkpoints (
                    run_id TEXT PRIMARY KEY,
                    step_name TEXT NOT NULL,
                    state_json TEXT NOT NULL,
                    updated_at REAL NOT NULL
                )
                """
            )
            conn.commit()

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

    # ---- Durable Checkpointing ----
    def save_checkpoint(self, run_id: str, step_name: str, state: Dict[str, Any]) -> None:
        now = round(time.time(), 2)
        with sqlite3.connect(str(self.checkpoint_db)) as conn:
            conn.execute(
                """
                INSERT INTO checkpoints (run_id, step_name, state_json, updated_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(run_id) DO UPDATE SET
                    step_name=excluded.step_name, state_json=excluded.state_json, updated_at=excluded.updated_at
                """,
                (run_id, step_name, json.dumps(state, ensure_ascii=False), now),
            )
            conn.commit()

    def load_checkpoint(self, run_id: str) -> Optional[Dict[str, Any]]:
        with sqlite3.connect(str(self.checkpoint_db)) as conn:
            row = conn.execute(
                "SELECT run_id, step_name, state_json, updated_at FROM checkpoints WHERE run_id = ?",
                (run_id,),
            ).fetchone()
        if not row:
            return None
        return {"run_id": row[0], "step_name": row[1], "state": json.loads(row[2]), "updated_at": float(row[3])}

    def clear_checkpoint(self, run_id: str) -> None:
        with sqlite3.connect(str(self.checkpoint_db)) as conn:
            conn.execute("DELETE FROM checkpoints WHERE run_id = ?", (run_id,))
            conn.commit()

    # ---- Human-in-the-Loop Approval Gate ----
    @staticmethod
    def requires_approval(action: str) -> Tuple[bool, str]:
        key = (action or "").strip().lower()
        if key in RISKY_APPROVAL_ACTIONS:
            return True, RISKY_APPROVAL_ACTIONS[key]
        return False, "safe_auto_action"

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
            f"- Ask explicit user approval before publish/delete/main-branch/paid actions.\n"
            f"- On Kaggle/Colab GPU tasks, confirm 'Draft Session off' / runtime disconnect.\n\n"
            f"### Current Task\n{task.strip()}"
        )

    def review_script(self, text: str, require_fact_check: bool = True, tts_mode: bool = True) -> CriticReport:
        return self.critic.review_script(text, require_fact_check=require_fact_check, tts_mode=tts_mode)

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
