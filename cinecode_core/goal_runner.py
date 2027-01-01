"""Goal-Driven Checklist Runner with Bounded Self-Healing Retry (stdlib only).

Breaks one goal into small trackable steps, heals minor recoverable errors automatically
up to `max_retries=3`, and stops immediately to ask the user on captcha, login, quota
confirmations, or exhausted retries.
"""

from __future__ import annotations

import json
import os
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Callable, Dict, List, Optional

MAX_SELF_HEAL_RETRIES = 3
HUMAN_GATE_MARKERS = ("captcha", "login_required", "auth_required", "quota_confirm", "permission_denied")


@dataclass
class GoalStep:
    step_id: str
    title: str
    status: str = "pending"  # pending | running | healed | done | needs_user
    attempts: int = 0
    last_error: str = ""
    healed_note: str = ""


@dataclass
class GoalRunState:
    goal: str
    steps: List[GoalStep] = field(default_factory=list)
    updated_at: float = field(default_factory=time.time)

    @property
    def is_complete(self) -> bool:
        return bool(self.steps) and all(s.status in ("done", "healed") for s in self.steps)

    @property
    def needs_user_step(self) -> Optional[GoalStep]:
        return next((s for s in self.steps if s.status == "needs_user"), None)

    def to_dict(self) -> Dict[str, object]:
        return {
            "goal": self.goal,
            "is_complete": self.is_complete,
            "updated_at": self.updated_at,
            "steps": [asdict(s) for s in self.steps],
        }


class GoalRunner:
    """Runs goal steps sequentially with atomic checkpointing and bounded self-healing."""

    def __init__(self, checkpoint_path: Optional[Path] = None, max_retries: int = MAX_SELF_HEAL_RETRIES) -> None:
        self.checkpoint_path = Path(checkpoint_path) if checkpoint_path is not None else None
        self.max_retries = max(1, min(int(max_retries), MAX_SELF_HEAL_RETRIES))

    def _save(self, state: GoalRunState) -> None:
        if self.checkpoint_path is None:
            return
        state.updated_at = time.time()
        self.checkpoint_path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.checkpoint_path.with_suffix(".json.part")
        tmp.write_text(json.dumps(state.to_dict(), indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        try:
            os.chmod(tmp, 0o600)
        except OSError:
            pass
        os.replace(tmp, self.checkpoint_path)

    def run(
        self,
        goal: str,
        step_titles: List[tuple[str, str]],
        executor: Callable[[GoalStep], tuple[bool, str]],
        healer: Optional[Callable[[GoalStep, str], tuple[bool, str]]] = None,
    ) -> GoalRunState:
        state = GoalRunState(
            goal=goal.strip(),
            steps=[GoalStep(step_id=sid, title=title) for sid, title in step_titles],
        )
        self._save(state)

        for step in state.steps:
            step.status = "running"
            healed_once = False
            while step.attempts < self.max_retries:
                step.attempts += 1
                ok, message = executor(step)
                if ok:
                    step.status = "healed" if healed_once else "done"
                    step.last_error = ""
                    break

                err = (message or "unknown_error").strip()
                step.last_error = err
                low = err.lower()
                if any(marker in low for marker in HUMAN_GATE_MARKERS):
                    step.status = "needs_user"
                    break

                if healer is not None and step.attempts < self.max_retries:
                    healed_ok, heal_note = healer(step, err)
                    if healed_ok:
                        healed_once = True
                        step.healed_note = heal_note
                        continue
                if step.attempts >= self.max_retries:
                    step.status = "needs_user"
                    break

            self._save(state)
            if step.status == "needs_user":
                break

        return state
