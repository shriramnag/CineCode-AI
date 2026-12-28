"""Phase 5: Lightweight FFmpeg Auto-Audio Ducking & Voice Cleaner (-14 LUFS).

Produces clean FFmpeg CLI args with:
- High-pass filter + gentle denoise on voiceover track
- Automatic BGM ducking (`sidechaincompress`) while narration is active
- YouTube loudness normalization (`-14 LUFS`, true peak `-1.5 dB`)
"""

from __future__ import annotations

from pathlib import Path
from typing import List


def build_ducking_mix_command(
    voice_path: Path | str,
    bgm_path: Path | str,
    output_path: Path | str,
    bgm_volume: float = 0.28,
    target_lufs: float = -14.0,
    ffmpeg_bin: str = "ffmpeg",
) -> List[str]:
    """Builds a safe FFmpeg argument list (no shell=True needed)."""
    vol = max(0.02, min(1.0, float(bgm_volume)))
    lufs = max(-24.0, min(-8.0, float(target_lufs)))
    filter_complex = (
        f"[0:a]highpass=f=80,lowpass=f=12000,afftdn=nf=-25,volume=1.0[vo];"
        f"[1:a]volume={vol:.2f}[bgm];"
        f"[bgm][vo]sidechaincompress=threshold=0.03:ratio=6:attack=25:release=250[ducked];"
        f"[vo][ducked]amix=inputs=2:duration=first:dropout_transition=2,"
        f"loudnorm=I={lufs:.1f}:TP=-1.5:LRA=11[out]"
    )
    return [
        ffmpeg_bin,
        "-y",
        "-i", str(voice_path),
        "-stream_loop", "-1",
        "-i", str(bgm_path),
        "-filter_complex", filter_complex,
        "-map", "[out]",
        "-c:a", "aac",
        "-b:a", "192k",
        str(output_path),
    ]
