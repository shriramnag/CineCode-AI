"""Offline unit tests for cinecode_script_engine."""

from __future__ import annotations

import sys
import unittest
from pathlib import Path

_ROOT = Path(__file__).resolve().parent.parent.parent
sys.path.insert(0, str(_ROOT))
from cinecode_script_engine.hindi_tts_numbers import convert_numbers_for_hindi_tts, int_to_hindi_words  # noqa: E402
from cinecode_script_engine.script_writer import ResearchPacket, ScriptWriter  # noqa: E402


class TestScriptEngine(unittest.TestCase):
    def test_hindi_tts_number_conversion(self) -> None:
        self.assertEqual(int_to_hindi_words(1947), "उन्नीस सौ सैंतालीस")
        self.assertEqual(int_to_hindi_words(3), "तीन")
        converted = convert_numbers_for_hindi_tts("सन् 1947 में 100% बदल गया और ३ बजे सन्नाटा था।")
        self.assertNotRegex(converted, r"[0-9\u0966-\u096F]")
        self.assertIn("उन्नीस सौ सैंतालीस", converted)
        self.assertIn("सौ प्रतिशत", converted)
        self.assertIn("तीन", converted)

    def test_research_first_enforced_for_mythology_and_history(self) -> None:
        writer = ScriptWriter()
        with self.assertRaises(ValueError):
            writer.compose_script(
                persona_key="mahapauranik",
                hook_line="कैलश पर रात के 3 बजे नीली चमक दिखी।",
                scene_beats=["बर्फ पर किसी के कदम नहीं थे।"],
                research=None,
            )

    def test_compose_verified_script_passes_critic(self) -> None:
        writer = ScriptWriter()
        res = writer.compose_script(
            persona_key="historical_doc",
            hook_line="1947 की उस बारिश भरी रात दिल्ली का नक्शा चुपचाप बदल रहा था।",
            scene_beats=[
                "लालटेन की पीली रोशनी मेज़ पर बिछे पीले कागज़ों पर काँप रही थी।",
                "सिर्फ 3 हस्ताक्षरों ने लाखों घरों की सीमाएँ तय कर दीं।",
            ],
            research=ResearchPacket(
                topic="1947 Partition Archive",
                era_or_time="अगस्त 1947",
                sources=["राष्ट्रीय अभिलेखागार (National Archives of India)"],
            ),
            closing_line="कागज़ सूख गए, पर वह रात इतिहास में आज भी साँस ले रही है।",
        )
        self.assertEqual(res.research_status, "verified")
        self.assertTrue(res.critic_report.passed, res.critic_report.issues)
        self.assertIn("[pause]", res.final_script)
        self.assertIn("उन्नीस सौ सैंतालीस", res.final_script)
        self.assertIn("फ़ैक्ट-चेक नोट:", res.final_script)

    def test_all_four_personas_loaded(self) -> None:
        writer = ScriptWriter()
        self.assertEqual(
            set(writer.list_personas()),
            {"mahapauranik", "historical_doc", "horror_narration", "cartoon_2d"},
        )


if __name__ == "__main__":
    unittest.main()
