"""Research-First Natural Human Script Writer for CineCode-AI.

Enforces all 4 storytelling rules:
  1. `research_first`: Mythological/historical/factual personas require verified sources/notes.
  2. Human tone: 3-second hook, Show Don't Tell, short+long pacing, `[pause]`, emotion tags.
  3. TTS optimization: Converts numbers to spoken Hindi Devanagari words (`hindi_tts_numbers.py`).
  4. Personas (`story_personas.json`): महापौराणिक, ऐतिहासिक डॉक्यूमेंट्री, हॉरर नैरेशन, 2D कार्टून.
  5. Mandatory Critic Pass (`cinecode_core.critic_agent.CriticAgent`) + Fact-Check Note.

Pure Python standard library only.
"""

from __future__ import annotations

import json
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Dict, List, Optional

_ROOT = Path(__file__).resolve().parent.parent
if str(_ROOT) not in sys.path:
    sys.path.insert(0, str(_ROOT))

from cinecode_core.critic_agent import CriticAgent, CriticReport  # noqa: E402
from cinecode_script_engine.hindi_tts_numbers import convert_numbers_for_hindi_tts  # noqa: E402

DEFAULT_PERSONAS_PATH = Path(__file__).resolve().parent / "story_personas.json"


@dataclass
class ResearchPacket:
    topic: str
    era_or_time: str = ""
    key_facts: List[str] = field(default_factory=list)
    sources: List[str] = field(default_factory=list)

    @property
    def has_sources(self) -> bool:
        return bool([s for s in self.sources if s.strip()])


@dataclass
class ScriptResult:
    persona: str
    research_status: str
    final_script: str
    fact_check_note: str
    critic_report: CriticReport


class ScriptWriter:
    def __init__(self, personas_path: Path | str = DEFAULT_PERSONAS_PATH) -> None:
        self.personas_path = Path(personas_path)
        self.personas: Dict[str, Dict[str, object]] = json.loads(
            self.personas_path.read_text(encoding="utf-8")
        )["personas"]
        self.critic = CriticAgent()

    def list_personas(self) -> List[str]:
        return list(self.personas.keys())

    def get_persona(self, key: str) -> Dict[str, object]:
        norm = key.strip().lower()
        if norm not in self.personas:
            raise KeyError(f"Unknown persona {key!r}. Valid: {self.list_personas()}")
        return self.personas[norm]

    def compose_script(
        self,
        persona_key: str,
        hook_line: str,
        scene_beats: List[str],
        research: Optional[ResearchPacket] = None,
        closing_line: str = "",
        strict_research: bool = True,
    ) -> ScriptResult:
        persona = self.get_persona(persona_key)
        needs_research = bool(persona.get("require_research_first", False))

        if needs_research and (research is None or not research.has_sources):
            if strict_research:
                raise ValueError(
                    f"Persona '{persona_key}' requires research_first sources before writing the script."
                )
            research_status = "needs_research"
        else:
            research_status = "verified" if (research and research.has_sources) else "creative_fiction"

        tags = list(persona.get("emotion_tags", ["[गंभीर]"]))  # type: ignore[arg-type]
        primary_tag = str(tags[0])
        second_tag = str(tags[1] if len(tags) > 1 else tags[0])

        spoken_parts: List[str] = []
        # 3-second hook with Hindi TTS number normalization
        spoken_parts.append(f"{primary_tag} {convert_numbers_for_hindi_tts(hook_line.strip())} [pause]")

        for idx, beat in enumerate(scene_beats):
            clean = convert_numbers_for_hindi_tts(beat.strip())
            if not clean:
                continue
            tag = second_tag if idx % 2 == 1 else primary_tag
            spoken_parts.append(f"{tag} {clean} [pause]")

        if closing_line.strip():
            spoken_parts.append(f"{primary_tag} {convert_numbers_for_hindi_tts(closing_line.strip())}")

        sources_list = research.sources if research else []
        era = research.era_or_time if research else ""
        if sources_list:
            fact_note = (
                f"फ़ैक्ट-चेक नोट: स्थिति={research_status}"
                + (f" | काल/समय={era}" if era else "")
                + f" | स्रोत: {', '.join(sources_list)}"
            )
        else:
            fact_note = f"फ़ैक्ट-चेक नोट: स्थिति={research_status} | स्रोत: रचनात्मक कथा (काल्पनिक दृश्य)"

        full_text = "\n\n".join(spoken_parts) + f"\n\n---\n{fact_note}"
        report = self.critic.review_script(
            full_text,
            require_fact_check=True,
            tts_mode=True,
            require_hook=True,
        )
        return ScriptResult(
            persona=persona_key,
            research_status=research_status,
            final_script=full_text,
            fact_check_note=fact_note,
            critic_report=report,
        )
