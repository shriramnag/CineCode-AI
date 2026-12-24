"""Standalone Online/Offline Multi-Skill Video Style Picker & Film-Finish Bridge.

Lets users tick any combination of CineCode-AI editing skills (Desi Horror,
MahaPauranik, Cinematic Shot Director, Still-to-Film, Talking-Head, Kinetic Shorts,
Tech Demo, Documentary) in Auto, Online, or Offline mode and on Submit generates:
  1. Mood-matched 6-layer camera prompts (Google Flow / Veo / Sora / Offline FFmpeg)
  2. Beat-grid timing (60/BPM beat, 240/BPM bar)
  3. Direct FFmpeg film-finish pipeline bridge (`finish.py` -> `flash_check.py` -> `contact_sheet.py`)
"""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[1]
CINEMATIC_SCRIPTS_DIR = (
    REPO_ROOT
    / "app"
    / "src"
    / "main"
    / "assets"
    / "cinecode_motion_skills"
    / "cinematic-still-to-film"
    / "scripts"
)


@dataclass(frozen=True)
class SkillSpec:
    id: str
    label_hi: str
    description_hi: str
    asset_skill_path: str
    default_bpm: int
    shot_grade: str
    moves: tuple[str, ...]
    invariants: str


SKILLS: tuple[SkillSpec, ...] = (
    SkillSpec(
        id="desi_horror",
        label_hi="देसी हॉरर कहानी व 2D एनिमेशन",
        description_hi="डरावने देसी पात्र, कोहरा, धीमा सस्पेंस, और ठंडा शैडो लुक।",
        asset_skill_path="desi-horror-kahani-video/SKILL.md",
        default_bpm=88,
        shot_grade="sat=0.78,contrast=1.18,rm=-0.04,bm=0.06",
        moves=(
            "Locked-off static frame holding dread and silence",
            "Slow dolly push-in from medium to tight close-up eyes",
            "Creeping corridor track toward ajar wooden door",
            "Sudden tight reaction cut held steady, zero orbit",
        ),
        invariants="Character face, clothes, and flashlight hand stay identical; cold cyan rim light, drifting fog, zero text overlays.",
    ),
    SkillSpec(
        id="mahapauranik",
        label_hi="महापौराणिक 3D Flow Studio (@MahaPauranik)",
        description_hi="360p क्रेडिट-सेवर Google Flow, कंसिस्टेंसी बाइबिल, हाइब्रिड KikiVoice लिप-सिंक, मंत्र/BGM व मिनिमल-कट एडिटिंग।",
        asset_skill_path="mahapauranik-flow-studio/SKILL.md",
        default_bpm=96,
        shot_grade="sat=1.08,contrast=1.10,rh=0.05,gh=0.02,bs=-0.02",
        moves=(
            "Slow pedestal rise revealing divine temple architecture",
            "Steady majestic push-in across warm diya-lit hall",
            "Gentle low-angle tilt up following radiant silhouette",
            "Locked-off heroic tableau with drifting golden dust",
        ),
        invariants="Sacred attire, warm oil-lamp lighting, respectful iconography, clean frame without burned subtitles.",
    ),
    SkillSpec(
        id="cinematic_director",
        label_hi="सिनेमैटिक शॉट डायरेक्टर (22 कैमरा मूव्स)",
        description_hi="6-लेयर सटीक कैमरा प्रॉम्प्ट, Start→End निर्देश और BPM बीट-ग्रिड कट।",
        asset_skill_path="cinematic-shot-director/SKILL.md",
        default_bpm=120,
        shot_grade="sat=0.95,contrast=1.12,rm=-0.02,rh=0.03,bm=0.02",
        moves=(
            "Eye-level medium shot, slow dolly push-in, steady speed",
            "Lateral truck left behind foreground depth layer",
            "Gentle crane drop settling on subject hands",
            "Locked-off establishing wide held for one full bar",
        ),
        invariants="One dominant camera move per shot, consistent screen direction, steady speed, no accidental zoom or orbit.",
    ),
    SkillSpec(
        id="still_to_film",
        label_hi="स्टिल-टू-फ़िल्म 2.5D पैरालैक्स व फ़िल्म फ़िनिश",
        description_hi="फ़ोटो से डेप्थ मूवमेंट, FFmpeg कलर मैच, ग्रेन, विग्नेट व फ्लैश-चेक।",
        asset_skill_path="cinematic-still-to-film/SKILL.md",
        default_bpm=110,
        shot_grade="sat=0.92,contrast=1.14,rs=-0.02,bs=0.03,rh=0.04",
        moves=(
            "Depth-parallax slow push (1.0x -> 1.18x) keeping planar edges flat",
            "Subtle horizontal parallax drift across foreground layer",
            "Gentle pull-back revealing full atmospheric plate",
            "Locked-off living plate with subtle fog/dust motion",
        ),
        invariants="Keep pan/tilt within 10% plate bounds, gentle film grain and vignette, zero flicker/flashes.",
    ),
    SkillSpec(
        id="talking_head",
        label_hi="टॉकिंग-हेड रील व शॉर्ट्स",
        description_hi="साफ़ फ़ेस फ्रेमिंग, स्पीच पॉज़ कट्स, और 1.03x हल्का पंच-इन।",
        asset_skill_path="talking-head-motion-graphics/SKILL.md",
        default_bpm=116,
        shot_grade="sat=1.03,contrast=1.06,rh=0.02",
        moves=(
            "Locked-off eye-level talking-head frame",
            "Subtle 1.03x punch-in cut on emphasis sentence",
            "Balanced medium close-up holding natural posture",
            "Clean locked-off ending frame",
        ),
        invariants="Natural skin tones, centered eye-line, crisp voice priority, zero burned subtitles.",
    ),
    SkillSpec(
        id="kinetic_shorts",
        label_hi="काइनेटिक टेक्स्ट / मोशन शॉर्ट्स",
        description_hi="तेज़ यूट्यूब शॉर्ट्स (9:16), ऊर्जावान पेसिंग और बीट-लॉक्ड कट्स।",
        asset_skill_path="cinecode-motion-best-practices/SKILL.md",
        default_bpm=128,
        shot_grade="sat=1.06,contrast=1.10",
        moves=(
            "Fast crisp push-in landing exactly on beat 1",
            "Clean rhythmic hard cut on downbeat",
            "Dynamic tight close-up reveal",
            "Steady payoff hold for final musical ring-out",
        ),
        invariants="High contrast clarity, beat-locked cuts, clean visual frame free of unwanted clutter.",
    ),
    SkillSpec(
        id="tech_demo",
        label_hi="टेक डेमो / कोडिंग ट्यूटोरियल",
        description_hi="16:9 साफ़ स्क्रीन प्रेजेंटेशन, फुर्तीले कट्स और क्रिस्प वॉयसओवर।",
        asset_skill_path="cinecode-motion-best-practices/SKILL.md",
        default_bpm=112,
        shot_grade="sat=1.00,contrast=1.05",
        moves=(
            "Locked-off crisp UI frame",
            "Smooth controlled focus onto target code block",
            "Clean cut to output result screen",
            "Wide summary hold",
        ),
        invariants="Sharp legible UI pixels, zero film grain over code, neutral balanced colors.",
    ),
    SkillSpec(
        id="documentary_long",
        label_hi="डॉक्यूमेंट्री / लंबी कहानी (5-चरण 16:9)",
        description_hi="गंभीर नेरेशन, 135-145 wpm रिसर्च स्क्रिप्ट, 2-3s विज़ुअल पेसिंग व सिनेमाई ऑडियो।",
        asset_skill_path="crime-doc-dossier-studio/references/documentary-5step-director-master.md",
        default_bpm=92,
        shot_grade="sat=0.90,contrast=1.12,rm=-0.01,bm=0.02,rh=0.02",
        moves=(
            "Wide establishing locked-off shot breathing for two bars",
            "Slow documentary dolly push revealing key detail",
            "Measured lateral reveal matching narrator cadence",
            "Quiet contemplative pull-back closing frame",
        ),
        invariants="Natural realistic atmosphere, patient pacing, human narrative flow at -16 LUFS.",
    ),
    SkillSpec(
        id="horror_puppet_v10",
        label_hi="फुल-बॉडी 2D हॉरर पपेट व यूनीक DNA (v10)",
        description_hi="हाथ-पैर हिलते कटआउट पपेट, भारतीय कमरे, हर कहानी में नए चेहरे और 30fps लिप-सिंक।",
        asset_skill_path="cinecode-horror-puppet-v10/SKILL.md",
        default_bpm=86,
        shot_grade="sat=0.80,contrast=1.16,rm=-0.03,bm=0.05",
        moves=(
            "Full-body 3/4 cutout puppet walking slowly through textured Indian room",
            "Locked-off medium wide showing trembling hands holding prop",
            "Brief 2s dramatic close-up reaction cut on audio peak",
            "Steady creeping dolly reveal toward dark doorway",
        ),
        invariants="Unique per-story Procedural Character DNA, 100% pure 2D puppet animation, zero burned subtitles.",
    ),
    SkillSpec(
        id="crime_doc",
        label_hi="क्राइम डॉक्यूमेंट्री व विंटेज डोज़ियर",
        description_hi="8-मिनट जाँच स्क्रिप्ट + चारकोल डेस्क, Polaroid, 35mm, रेड-थ्रेड बोर्ड और तथ्य-जाँच।",
        asset_skill_path="crime-doc-dossier-studio/SKILL.md",
        default_bpm=94,
        shot_grade="sat=0.72,contrast=1.18,rs=-0.03,rh=0.04,bm=0.02",
        moves=(
            "Slow detective-desk push-in onto pinned Polaroid case file",
            "Tactile lateral slide across red-thread evidence board",
            "Subtle typewriter-synced hold on newsprint clipping",
            "Locked-off noir wide framed with heavy black vignette",
        ),
        invariants="Charcoal #252525 desk, red accent only, sepia archival look, factual research sources verified, clean frames without captions.",
    ),
    SkillSpec(
        id="business_doc",
        label_hi="बिज़नेस व फ़ाइनेंस डॉक्यूमेंट्री (PAISAWALA)",
        description_hi="10 आइडिया, वेरिफ़ाइड रिसर्च, 110-130 wpm हिंदी स्क्रिप्ट व 2D इलस्ट्रेटेड बिज़नेस सीन (L001 ट्रैकर)।",
        asset_skill_path="crime-doc-dossier-studio/references/business-documentary-master-prompt.md",
        default_bpm=104,
        shot_grade="sat=0.96,contrast=1.08,rh=0.03,gh=0.02,bs=-0.02",
        moves=(
            "Steady 2D illustrated push-in across Indian market or factory growth scene",
            "Clean lateral reveal linking founder decision to chart metric",
            "Measured medium shot in boardroom holding documentary pacing",
            "Warm vintage wide closing frame on brand legacy",
        ),
        invariants="Consistent 2D illustrated business documentary style, zero skipped/repeated script lines (L001+), verified facts only, no watermarks.",
    ),
    SkillSpec(
        id="horror_folklore_studio",
        label_hi="भारतीय लोक-कथा व वायरल हॉरर स्टूडियो",
        description_hi="25 देसी लोक-मान्यता टॉपिक, सीरीज़ रोडमैप, Quality Inspector (0-100), Character Bible व SEO।",
        asset_skill_path="desi-horror-kahani-video/references/02-viral-horror-full-studio-master.md",
        default_bpm=84,
        shot_grade="sat=0.76,contrast=1.20,rm=-0.04,bm=0.06",
        moves=(
            "Atmosphere-first village night establishing shot holding dread",
            "Slow folklore taboo reveal near peepal tree or dark well",
            "Tense 2D painted close-up with sharp rim light",
            "Cliffhanger locked-off frame holding eerie silence",
        ),
        invariants="Genuine Indian folklore only, bold character names in prompts, 2D Indian animated movie style, clean frames without captions.",
    ),
    SkillSpec(
        id="animation_16_styles",
        label_hi="16 मुफ़्त 3D/2D एनीमेशन शैलियाँ व 6-फ़ेज़ स्टूडियो",
        description_hi="16 वायरल एनीमेशन स्टाइल, ब्रांड डिज़ाइन सिस्टम, रेफरेंस स्टाइल क्लोनर और QA चेकलिस्ट।",
        asset_skill_path="cinecode-motion-best-practices/references/cinecode-16-animation-styles-pack.md",
        default_bpm=114,
        shot_grade="sat=1.02,contrast=1.08",
        moves=(
            "Locked-off styled establishing shot matching selected animation bible",
            "Smooth deterministic camera push synced to narration beats",
            "Layered depth reveal across clean stylized environment",
            "Crisp payoff hold ready for film-finish check",
        ),
        invariants="Follow selected CineCode-AI style bible strictly, zero stolen creator assets, free local tools only, -14 LUFS audio.",
    ),
    SkillSpec(
        id="indian_mythology_puppet",
        label_hi="भारतीय पौराणिक शैडो-पपेट स्टूडियो (Tholu Bommalata)",
        description_hi="पारंपरिक बैकलिट शैडो-पपेट एनीमेशन, 20 पौराणिक SFX (शंख/डमरू/ढोलक/तानपूरा) और गोल्डन क्लॉथ टेक्सचर।",
        asset_skill_path="indian-mythology-puppet-studio/SKILL.md",
        default_bpm=90,
        shot_grade="sat=1.14,contrast=1.16,rh=0.08,gh=0.04,bs=-0.05",
        moves=(
            "Warm backlit cloth wide tableau with articulated shadow-puppet silhouettes",
            "Measured sideways puppet walk synchronized to dholak and temple-bell beats",
            "Heroic leaping arc across glowing parchment sky toward radiant sun disc",
            "Sacred diya-lit locked-off closing frame holding devotional awe",
        ),
        invariants="Authentic Tholu Bommalata pierced leather shadow-puppet silhouettes, warm saffron/gold backlit cloth glow, respectful Hindu iconography, clean frames with zero burned subtitles.",
    ),
    SkillSpec(
        id="cinecode_animestudio",
        label_hi="AnimeStudio 2D/2.5D कार्टून व IK रिग इंजन (Android+Desktop)",
        description_hi="विवरण से IK/फ़िज़िक्स रिग वाले कार्टून/एनीमे पात्र (toon.json), JSON सीन, SVG/PSD इम्पोर्ट और लिप-सिंक।",
        asset_skill_path="cinecode-animestudio-studio/animestudio/SKILL.md",
        default_bpm=118,
        shot_grade="sat=1.06,contrast=1.08,rh=0.02,bm=0.01",
        moves=(
            "Clean 2D vector establishing shot with layered parallax background sets",
            "Deterministic IK walk-cycle pan tracking cartoon character smoothly",
            "Expressive close-up reaction cut synced to viseme lip-sync cues",
            "Crisp anime-style kinetic action hold with secondary hair/cloth physics",
        ),
        invariants="Deterministic pure SVG rigs (pose = f(document, time)), consistent character DNA in toon.json, zero burned subtitles, MIT upstream attribution preserved.",
    ),
)

SKILL_BY_ID: dict[str, SkillSpec] = {s.id: s for s in SKILLS}


def list_skills() -> list[dict[str, Any]]:
    return [
        {
            "id": s.id,
            "label_hi": s.label_hi,
            "description_hi": s.description_hi,
            "asset_skill_path": s.asset_skill_path,
            "default_bpm": s.default_bpm,
            "shot_grade": s.shot_grade,
        }
        for s in SKILLS
    ]


def generate_production_plan(
    *,
    selected_skills: list[str],
    topic_or_script: str,
    mode: str = "auto",
    aspect: str = "9:16",
    voice: str = "shriram_clone",
    duration_sec: int = 45,
    bpm_override: int | None = None,
    burn_subtitles: bool = False,
) -> dict[str, Any]:
    picked = [SKILL_BY_ID[sid] for sid in dict.fromkeys(selected_skills) if sid in SKILL_BY_ID]
    if not picked:
        picked = [SKILL_BY_ID["cinematic_director"]]

    picked_ids = {s.id for s in picked}
    primary = picked[0]
    mode_norm = mode.strip().lower()
    if mode_norm not in ("auto", "online", "offline"):
        mode_norm = "auto"

    if aspect == "16:9":
        width, height = 1920, 1080
        aspect_norm = "16:9"
    else:
        width, height = 1080, 1920
        aspect_norm = "9:16"

    bpm = max(60, min(180, int(bpm_override if bpm_override is not None else primary.default_bpm)))
    beat_sec = round(60.0 / bpm, 4)
    bar_sec = round(240.0 / bpm, 4)
    dur = max(10.0, min(1800.0, float(duration_sec)))
    shot_count = max(3, min(6, int(dur / (bar_sec * 2.0)) or 3))
    per_shot = round(dur / shot_count, 2)

    if "crime_doc" in picked_ids:
        grade = "sat=0.72,contrast=1.18,rs=-0.03,rh=0.04,bm=0.02"
    elif ("desi_horror" in picked_ids or "horror_puppet_v10" in picked_ids) and ("cinematic_director" in picked_ids or "still_to_film" in picked_ids):
        grade = "sat=0.76,contrast=1.20,rm=-0.04,bm=0.07"
    elif "mahapauranik" in picked_ids and ("cinematic_director" in picked_ids or "still_to_film" in picked_ids):
        grade = "sat=1.08,contrast=1.12,rh=0.06,gh=0.03,bs=-0.02"
    else:
        grade = primary.shot_grade

    topic_clean = (topic_or_script or "").strip() or "सिनेकोड एआई वीडियो प्रोजेक्ट"
    moves_pool = list(dict.fromkeys(m for s in picked for m in s.moves))
    invariants = " ".join(s.invariants for s in picked)
    beat_labels = [
        "ओपनिंग हुक (Hook)",
        "माहौल स्थापना (Setup)",
        "मुख्य मोड़ (Rising Action)",
        "क्लाइमेक्स (Peak)",
        "अंतिम प्रभाव (Payoff)",
        "समापन (Closing Hold)",
    ]

    shots = []
    for idx in range(shot_count):
        start = round(idx * per_shot, 2)
        move = moves_pool[idx % len(moves_pool)]
        prompt = (
            f"{aspect_norm} shot ({width}x{height}), beat {idx + 1}/{shot_count} for \"{topic_clean}\". "
            f"Camera: {move}. Duration: {per_shot:.2f}s (locked to {bpm} BPM grid). "
            f"Must never change: {invariants}"
        )
        if not burn_subtitles:
            prompt += " No subtitles, no text overlays, clean visual frame."
        shots.append(
            {
                "index": idx + 1,
                "label": beat_labels[idx % len(beat_labels)],
                "start_sec": start,
                "duration_sec": per_shot,
                "camera_move": move,
                "prompt": prompt,
            }
        )

    qa_checklist = [
        f"फ़ॉर्मेट सत्यापन: {width}x{height} ({aspect_norm})",
        "बिना स्क्रीन सबटाइटल के साफ़ वीडियो फ़्रेम" if not burn_subtitles else "यूज़र अनुरोध पर सबटाइटल चालू",
        "FFmpeg फ़िनिश और फ्लैश जांच: finish.py -> flash_check.py -> contact_sheet.py",
        f"ऑडियो लक्ष्य: -16 LUFS (आवाज़ प्रोफ़ाइल: {voice})",
    ]
    if mode_norm == "offline":
        qa_checklist.append("ऑफ़लाइन RAM सुरक्षा: FFmpeg रेंडर से पहले स्थानीय llama.cpp रोकें")

    return {
        "brand": "CineCode-AI Video Style Picker Studio",
        "topic": topic_clean,
        "mode": mode_norm,
        "aspect": aspect_norm,
        "resolution": f"{width}x{height}",
        "voice": voice,
        "mood_title_hi": " + ".join(s.label_hi for s in picked),
        "selected_skills": [s.id for s in picked],
        "skills_to_load": list(dict.fromkeys(s.asset_skill_path for s in picked)),
        "bpm": bpm,
        "beat_seconds": beat_sec,
        "bar_seconds": bar_sec,
        "finish_shot_grade": grade,
        "burn_subtitles": burn_subtitles,
        "duration_sec": dur,
        "shots": shots,
        "qa_checklist_hi": qa_checklist,
    }


def run_film_finish_pipeline(
    raw_video: Path,
    out_video: Path,
    plan: dict[str, Any],
    *,
    create_contact_sheet: bool = True,
    scripts_dir: Path = CINEMATIC_SCRIPTS_DIR,
) -> dict[str, Any]:
    """Run bundled `finish.py`, `flash_check.py`, and optional `contact_sheet.py` offline."""
    raw_path = Path(raw_video).resolve()
    out_path = Path(out_video).resolve()
    if not raw_path.is_file():
        return {"ok": False, "error": f"Raw video not found: {raw_path}"}
    out_path.parent.mkdir(parents=True, exist_ok=True)

    finish_py = scripts_dir / "finish.py"
    flash_py = scripts_dir / "flash_check.py"
    sheet_py = scripts_dir / "contact_sheet.py"
    if not finish_py.is_file() or not flash_py.is_file():
        return {"ok": False, "error": f"Cinematic scripts missing under {scripts_dir}"}

    # Measure actual clip duration so shot grade spans exact video length cleanly
    probe = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "default=noprint_wrappers=1:nokey=1", str(raw_path)],
        capture_output=True,
        text=True,
        check=False,
    )
    if probe.returncode != 0:
        return {"ok": False, "error": f"ffprobe failed: {probe.stderr.strip()}"}
    actual_dur = max(0.2, float((probe.stdout or "1.0").strip()))
    fade_start = round(max(0.0, actual_dur - min(1.0, actual_dur * 0.25)), 2)
    grade = str(plan.get("finish_shot_grade", "sat=0.95,contrast=1.10"))

    fin_cmd = [
        sys.executable,
        str(finish_py),
        str(raw_path),
        str(out_path),
        "--shot",
        f"0,{actual_dur:.2f},{grade}",
        "--fade-out",
        f"{fade_start:.2f}",
    ]
    fin_res = subprocess.run(fin_cmd, capture_output=True, text=True, check=False)
    if fin_res.returncode != 0 or not out_path.is_file():
        return {"ok": False, "error": f"finish.py failed: {fin_res.stderr.strip()}"}

    flash_res = subprocess.run(
        [sys.executable, str(flash_py), str(out_path)],
        capture_output=True,
        text=True,
        check=False,
    )
    sheet_path: str | None = None
    if create_contact_sheet and sheet_py.is_file():
        target_sheet = out_path.with_name(f"{out_path.stem}_contact_sheet.jpg")
        s_res = subprocess.run(
            [sys.executable, str(sheet_py), str(out_path), "--n", "4", "--cols", "2", "--out", str(target_sheet)],
            capture_output=True,
            text=True,
            check=False,
        )
        if s_res.returncode == 0 and target_sheet.is_file():
            sheet_path = str(target_sheet)

    return {
        "ok": True,
        "output_video": str(out_path),
        "size_bytes": out_path.stat().st_size,
        "duration_sec": round(actual_dur, 2),
        "grade_applied": grade,
        "flash_check_ok": flash_res.returncode == 0,
        "flash_check_report": (flash_res.stdout or flash_res.stderr).strip(),
        "contact_sheet": sheet_path,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Multi-Skill Video Style Picker")
    sub = parser.add_subparsers(dest="cmd", required=True)

    sub.add_parser("list", help="List all selectable video skills")

    p_plan = sub.add_parser("plan", help="Generate mood-matched production plan JSON")
    p_plan.add_argument("--skills", required=True, help="Comma-separated skill IDs (e.g. desi_horror,cinematic_director)")
    p_plan.add_argument("--topic", required=True, help="Topic or Hindi script text")
    p_plan.add_argument("--mode", default="auto", choices=["auto", "online", "offline"])
    p_plan.add_argument("--aspect", default="9:16", choices=["9:16", "16:9"])
    p_plan.add_argument("--voice", default="shriram_clone")
    p_plan.add_argument("--duration", type=int, default=45)
    p_plan.add_argument("--bpm", type=int, default=None)
    p_plan.add_argument("--out", type=Path, default=None)

    p_fin = sub.add_parser("finish", help="Apply offline FFmpeg cinematic finish + QA using a plan")
    p_fin.add_argument("--input", type=Path, required=True)
    p_fin.add_argument("--output", type=Path, required=True)
    p_fin.add_argument("--plan", type=Path, required=True)
    p_fin.add_argument("--no-sheet", action="store_true")

    args = parser.parse_args()
    if args.cmd == "list":
        print(json.dumps(list_skills(), indent=2, ensure_ascii=False))
        return 0
    if args.cmd == "plan":
        plan = generate_production_plan(
            selected_skills=[x.strip() for x in args.skills.split(",") if x.strip()],
            topic_or_script=args.topic,
            mode=args.mode,
            aspect=args.aspect,
            voice=args.voice,
            duration_sec=args.duration,
            bpm_override=args.bpm,
        )
        out_txt = json.dumps(plan, indent=2, ensure_ascii=False)
        if args.out:
            args.out.parent.mkdir(parents=True, exist_ok=True)
            args.out.write_text(out_txt + "\n", encoding="utf-8")
        print(out_txt)
        return 0
    if args.cmd == "finish":
        plan_obj = json.loads(args.plan.read_text(encoding="utf-8"))
        res = run_film_finish_pipeline(
            args.input,
            args.output,
            plan_obj,
            create_contact_sheet=not args.no_sheet,
        )
        print(json.dumps(res, indent=2, ensure_ascii=False))
        return 0 if res.get("ok") else 1
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
