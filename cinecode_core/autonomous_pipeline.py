"""Lightweight 4-Role Autonomous Multi-Agent Pipeline for CineCode-AI (4 GB RAM friendly).

Composes existing modules WITHOUT modifying them:
  1. Researcher              -> auto category detection + project_memory anti-repeat context
  2. Script/Visual Director  -> pronunciation fixes, clean narration, word/duration header, scene cues
  3. Voice/Edit Pipeline     -> KikiVoice (2,000-char sentence chunks) -> Google Colab auto-fallback
  4. Critic (Quality Gate)   -> reuses CriticAgent + digits/markdown/duplicate-hook/Colab-shutdown gates

Pure Python standard library only.
"""

from __future__ import annotations

import re
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Dict, List, Optional

_REPO_ROOT = Path(__file__).resolve().parent.parent
if str(_REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(_REPO_ROOT))

from cinecode_voice_router.voice_fallback_router import (
    DEFAULT_CHUNK_MAX_CHARS,
    MANDATORY_SHUTDOWN_REMINDER_HI,
    VoiceRoutePlan,
    clean_and_extract_tags,
    plan_voice_route,
)

try:
    from .critic_agent import CriticAgent, CriticReport
    from .project_memory import ChannelMemory, ProjectMemoryStore
except ImportError:
    from critic_agent import CriticAgent, CriticReport
    from project_memory import ChannelMemory, ProjectMemoryStore

CATEGORY_PROFILES: Dict[str, tuple[str, tuple[str, ...]]] = {
    "mythology_documentary": ("गंभीर, शांत, रहस्यमयी और गहरे ठहराव वाली आवाज़", ("शिव", "कृष्ण", "रामायण", "महाभारत", "इतिहास", "मंदिर", "पुराण", "डॉक्यूमेंट्री", "history", "mythology")),
    "tech_education": ("साफ़, तेज़, आत्मविश्वासी और सरल भाषा", ("ai", "एआई", "टेक", "tech", "कोड", "ऐप", "मॉडल", "gpu", "tutorial", "शिक्षा")),
    "facts_shorts": ("ऊर्जावान शुरुआत, तेज़ गति और सीधे मुद्दे की बात", ("फ़ैक्ट", "फैक्ट", "fact", "न्यूज़", "news", "शॉर्ट्स", "shorts", "रहस्य")),
    "motivation": ("भावनात्मक, जोशीली और दिल को छूने वाली टोन", ("मोटिवेशन", "सफलता", "जीवन", "संघर्ष", "motivation", "success", "आदत")),
    "story_thriller": ("धीमा उतार-चढ़ाव, फुसफुसाहट और लंबा ठहराव", ("कहानी", "हॉरर", "भूत", "सस्पेंस", "थ्रिलर", "horror", "thriller", "story")),
}

_DIGIT_RE = re.compile(r"[0-9\u0966-\u096F]+")
_MARKDOWN_LEFT_RE = re.compile(r"(\*\*|__|```|^\s*#{1,6}\s)", re.MULTILINE)


@dataclass
class ResearchBrief:
    topic: str
    category: str
    tone_guidance: str
    avoid_hooks: List[str]
    require_fact_check: bool = True


@dataclass
class DirectedPackage:
    word_count: int
    estimated_minutes: float
    cleaned_script: str
    opening_hook: str
    aspect_ratio: str
    subtitles_burned: bool
    bgm_sfx_cues: List[str] = field(default_factory=list)


@dataclass
class PipelineResult:
    passed: bool
    research: ResearchBrief
    directed: DirectedPackage
    voice_plan: VoiceRoutePlan
    critic_report: CriticReport
    memory_updated: bool = False
    shutdown_reminder: str = ""


def detect_category(topic: str, fallback: str = "facts_shorts") -> tuple[str, str]:
    low = (topic or "").lower()
    for cat, (tone, keywords) in CATEGORY_PROFILES.items():
        if any(k in low for k in keywords):
            return cat, tone
    tone = CATEGORY_PROFILES.get(fallback, CATEGORY_PROFILES["facts_shorts"])[0]
    return fallback, tone


def run_researcher(topic: str, channel_id: str, memory_store: ProjectMemoryStore) -> ResearchBrief:
    mem: ChannelMemory = memory_store.get_channel(channel_id)
    cat, tone = detect_category(topic, fallback=mem.category if mem.category in CATEGORY_PROFILES else "facts_shorts")
    return ResearchBrief(
        topic=topic.strip(),
        category=cat,
        tone_guidance=tone,
        avoid_hooks=list(mem.successful_hooks[-5:]),
        require_fact_check=cat in ("mythology_documentary", "tech_education", "facts_shorts"),
    )


def run_script_director(
    raw_script: str,
    channel_id: str,
    memory_store: ProjectMemoryStore,
    aspect_ratio: str = "9:16",
) -> DirectedPackage:
    fixed = memory_store.apply_pronunciation_fixes(channel_id, raw_script)
    cleaned, tags = clean_and_extract_tags(fixed, convert_digits=True)
    words = [w for w in cleaned.split() if w.strip()]
    word_count = len(words)
    est_min = round(word_count / 140.0, 2) if word_count else 0.0
    opening_hook = next((ln.strip() for ln in cleaned.splitlines() if ln.strip()), "")[:180]
    cues = [f"[{t.kind.upper()}: {t.value}]" for t in tags if t.kind in ("bgm", "sfx")]
    return DirectedPackage(
        word_count=word_count,
        estimated_minutes=est_min,
        cleaned_script=cleaned,
        opening_hook=opening_hook,
        aspect_ratio=aspect_ratio,
        subtitles_burned=False,
        bgm_sfx_cues=cues,
    )


def run_critic_gate(
    directed: DirectedPackage,
    voice_plan: VoiceRoutePlan,
    research: ResearchBrief,
    channel_id: str,
    memory_store: ProjectMemoryStore,
    critic: Optional[CriticAgent] = None,
) -> CriticReport:
    agent = critic or CriticAgent()
    script_rep = agent.review_script(
        directed.cleaned_script,
        require_fact_check=research.require_fact_check,
        tts_mode=True,
        require_hook=True,
    )
    video_rep = agent.review_video_plan(
        {
            "provider": "google_colab" if voice_plan.uses_colab else "google_flow",
            "aspect_ratio": directed.aspect_ratio,
            "subtitles_burned": directed.subtitles_burned,
            "subtitles_opt_in": False,
            "gpu_shutdown_step": bool(voice_plan.shutdown_reminder) if voice_plan.uses_colab else True,
        }
    )

    issues = list(script_rep.issues) + list(video_rep.issues)
    suggestions = list(script_rep.suggestions) + list(video_rep.suggestions)
    score = min(script_rep.score, video_rep.score)

    if any(_DIGIT_RE.search(c.text) for c in voice_plan.chunks):
        issues.append("chunk_contains_raw_digits")
        suggestions.append("भेजने से पहले सभी बचे हुए अंकों को हिंदी शब्दों में बदलें।")
        score -= 20

    if _MARKDOWN_LEFT_RE.search(directed.cleaned_script):
        issues.append("markdown_leftover_in_voice_text")
        suggestions.append("वॉइस टेक्स्ट से सभी मार्कडाउन चिह्न हटाएँ।")
        score -= 10

    if directed.opening_hook and memory_store.is_hook_duplicate(channel_id, directed.opening_hook):
        issues.append("duplicate_hook_in_project_memory")
        suggestions.append("पिछले वीडियो का हुक दोहराएँ नहीं — नया सवाल या नज़रिया चुनें।")
        score -= 20

    if voice_plan.uses_colab and "Disconnect and delete runtime" not in voice_plan.shutdown_reminder:
        issues.append("missing_colab_shutdown_reminder")
        suggestions.append("Colab सेशन बंद करने का अनिवार्य रिमाइंडर जोड़ें।")
        score -= 35

    score = max(0, min(100, score))
    passed = (
        script_rep.passed
        and video_rep.passed
        and "chunk_contains_raw_digits" not in issues
        and "duplicate_hook_in_project_memory" not in issues
        and "missing_colab_shutdown_reminder" not in issues
    )
    return CriticReport("autonomous_pipeline", passed, score, issues, suggestions)


def run_4_role_pipeline(
    topic: str,
    raw_script: str,
    channel_id: str,
    memory_store: Optional[ProjectMemoryStore] = None,
    output_name: str = "Shiv AI human realistic",
    max_chunk_chars: int = DEFAULT_CHUNK_MAX_CHARS,
    kikivoice_remaining_chars: Optional[int] = None,
    aspect_ratio: str = "9:16",
    save_on_pass: bool = True,
) -> PipelineResult:
    """Executes Researcher -> Script/Visual Director -> Voice/Edit Pipeline -> Critic Gate."""
    store = memory_store or ProjectMemoryStore()
    research = run_researcher(topic, channel_id, store)
    directed = run_script_director(raw_script, channel_id, store, aspect_ratio=aspect_ratio)
    voice_plan = plan_voice_route(
        raw_script=directed.cleaned_script,
        output_name=output_name,
        max_chunk_chars=max_chunk_chars,
        kikivoice_remaining_chars=kikivoice_remaining_chars,
        convert_digits=False,  # already converted by Script Director
    )
    critic_rep = run_critic_gate(directed, voice_plan, research, channel_id, store)

    memory_updated = False
    if critic_rep.passed and save_on_pass:
        primary_voice = voice_plan.chunks[0].provider if voice_plan.chunks else "kikivoice"
        store.record_video_outcome(
            channel_id=channel_id,
            category=research.category,
            tone_profile=research.tone_guidance,
            hook=directed.opening_hook,
            summary=f"{topic[:100]} ({directed.word_count} शब्द)",
            voice_provider=primary_voice,
        )
        memory_updated = True

    reminder = MANDATORY_SHUTDOWN_REMINDER_HI if voice_plan.uses_colab else ""
    return PipelineResult(
        passed=critic_rep.passed,
        research=research,
        directed=directed,
        voice_plan=voice_plan,
        critic_report=critic_rep,
        memory_updated=memory_updated,
        shutdown_reminder=reminder,
    )
