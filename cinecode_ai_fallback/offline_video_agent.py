"""Offline FFmpeg Video Editing Agent & Auto-RAM Manager for CineCode-AI (Termux ARM64).

Features:
- Accepts clean JSON tool commands from online AI or offline local Qwen (`llama.cpp`).
- Supported actions: `probe`, `trim`, `merge`, `attach_voiceover`, `add_bgm`,
  `normalize_volume`, `extract_audio`.
- Strictly validates inputs/options and calls `ffmpeg`/`ffprobe` with `shell=False`
  plus atomic temp output replacement so crashes never leave corrupt videos.
- Auto-RAM Manager pauses/stops local `llama-server` before heavy rendering to free RAM
  on 4GB Android phones and optionally restarts it afterward.
"""

from __future__ import annotations

import argparse
import json
import math
import os
import shutil
import signal
import subprocess
import tempfile
import time
from pathlib import Path
from typing import Any

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_PID_FILE = BASE_DIR / "llama_server.pid"
DEFAULT_STOP_SCRIPT = BASE_DIR / "stop_ai.sh"
DEFAULT_START_SCRIPT = BASE_DIR / "start_ai.sh"

ALLOWED_VIDEO_EXTS = {".mp4", ".mkv", ".mov", ".webm"}
ALLOWED_AUDIO_EXTS = {".mp3", ".wav", ".m4a", ".aac", ".ogg"}
ALLOWED_ACTIONS = {
    "probe",
    "trim",
    "merge",
    "attach_voiceover",
    "add_bgm",
    "normalize_volume",
    "extract_audio",
}


def read_available_ram_mb() -> int | None:
    """Read MemAvailable in MB from /proc/meminfo without spawning subprocesses."""
    try:
        for line in Path("/proc/meminfo").read_text(encoding="utf-8", errors="ignore").splitlines():
            if line.startswith("MemAvailable:"):
                parts = line.split()
                if len(parts) >= 2:
                    return int(parts[1]) // 1024
    except OSError:
        return None
    return None


class AutoRamManager:
    """Stops local Termux `llama-server` before heavy FFmpeg jobs and optionally restarts it."""

    def __init__(
        self,
        pid_file: Path = DEFAULT_PID_FILE,
        stop_script: Path = DEFAULT_STOP_SCRIPT,
        start_script: Path = DEFAULT_START_SCRIPT,
    ) -> None:
        self.pid_file = Path(pid_file)
        self.stop_script = Path(stop_script)
        self.start_script = Path(start_script)

    def is_ai_server_running(self) -> bool:
        if not self.pid_file.is_file():
            return False
        try:
            pid = int(self.pid_file.read_text(encoding="utf-8").strip())
            if pid <= 0:
                return False
            os.kill(pid, 0)
            return True
        except (ValueError, OSError):
            return False

    def pause_ai(self) -> bool:
        """Stop `llama-server` if running. Returns True if it was running and stopped."""
        if not self.is_ai_server_running():
            return False
        if self.stop_script.is_file():
            subprocess.run(["bash", str(self.stop_script)], check=False, capture_output=True, text=True, timeout=20)
            return True
        try:
            pid = int(self.pid_file.read_text(encoding="utf-8").strip())
            os.kill(pid, signal.SIGTERM)
            time.sleep(0.5)
            return True
        except (ValueError, OSError):
            return False

    def resume_ai(self) -> bool:
        """Restart `llama-server` via `start_ai.sh` when available."""
        if not self.start_script.is_file():
            return False
        res = subprocess.run(["bash", str(self.start_script)], check=False, capture_output=True, text=True, timeout=30)
        return res.returncode == 0


def _validate_path_str(raw: Any, field_name: str) -> Path:
    if not isinstance(raw, str) or not raw.strip():
        raise ValueError(f"Field '{field_name}' must be a non-empty file path string")
    if "\x00" in raw:
        raise ValueError(f"Field '{field_name}' contains invalid null byte")
    return Path(raw).expanduser().resolve()


def _validate_existing_file(raw: Any, field_name: str) -> Path:
    path = _validate_path_str(raw, field_name)
    if not path.is_file() or path.stat().st_size <= 0:
        raise ValueError(f"Input file for '{field_name}' does not exist or is empty: {path}")
    return path


def _validate_output_file(raw: Any, allowed_exts: set[str]) -> Path:
    path = _validate_path_str(raw, "output")
    if path.suffix.lower() not in allowed_exts:
        raise ValueError(
            f"Unsupported output extension '{path.suffix}'. Allowed: {sorted(allowed_exts)}"
        )
    path.parent.mkdir(parents=True, exist_ok=True)
    return path


def _validate_number(raw: Any, field_name: str, *, min_val: float, max_val: float) -> float:
    if isinstance(raw, bool) or not isinstance(raw, (int, float)):
        raise ValueError(f"Field '{field_name}' must be a number")
    val = float(raw)
    if not math.isfinite(val) or val < min_val or val > max_val:
        raise ValueError(f"Field '{field_name}' ({val}) must be between {min_val} and {max_val}")
    return val


def _escape_concat_path(path: Path) -> str:
    return str(path).replace("'", "'\\''")


class OfflineVideoAgent:
    """Safe, offline Termux FFmpeg bridge with automatic 4GB RAM protection."""

    def __init__(
        self,
        *,
        ffmpeg_bin: str | None = None,
        ffprobe_bin: str | None = None,
        ram_manager: AutoRamManager | None = None,
    ) -> None:
        self.ffmpeg_bin = ffmpeg_bin or shutil.which("ffmpeg") or "ffmpeg"
        self.ffprobe_bin = ffprobe_bin or shutil.which("ffprobe") or "ffprobe"
        self.ram_manager = ram_manager or AutoRamManager()

    def _run_subprocess(self, args: list[str], timeout_seconds: int = 300) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            args,
            shell=False,
            capture_output=True,
            text=True,
            timeout=timeout_seconds,
            check=False,
        )

    def probe(self, input_path: Path) -> dict[str, Any]:
        res = self._run_subprocess(
            [
                self.ffprobe_bin,
                "-v",
                "error",
                "-print_format",
                "json",
                "-show_format",
                "-show_streams",
                str(input_path),
            ],
            timeout_seconds=30,
        )
        if res.returncode != 0:
            raise RuntimeError(f"ffprobe failed: {res.stderr.strip()[:400]}")
        data = json.loads(res.stdout or "{}")
        streams = data.get("streams") or []
        fmt = data.get("format") or {}
        has_audio = any(s.get("codec_type") == "audio" for s in streams)
        video_stream = next((s for s in streams if s.get("codec_type") == "video"), {})
        return {
            "path": str(input_path),
            "duration_sec": float(fmt.get("duration") or 0.0),
            "size_bytes": int(fmt.get("size") or input_path.stat().st_size),
            "has_video": bool(video_stream),
            "has_audio": has_audio,
            "width": int(video_stream.get("width") or 0),
            "height": int(video_stream.get("height") or 0),
            "video_codec": str(video_stream.get("codec_name") or ""),
        }

    def execute_command(
        self,
        command: dict[str, Any],
        *,
        auto_manage_ram: bool = True,
        restart_ai_after: bool = False,
        timeout_seconds: int = 300,
    ) -> dict[str, Any]:
        """Validate and execute one JSON video editing command safely."""
        if not isinstance(command, dict):
            return {"ok": False, "error": "Command payload must be a JSON object"}
        action = str(command.get("action", "")).strip().lower()
        if action not in ALLOWED_ACTIONS:
            return {"ok": False, "error": f"Unsupported action '{action}'. Allowed: {sorted(ALLOWED_ACTIONS)}"}

        started = time.monotonic()
        if action == "probe":
            try:
                inp = _validate_existing_file(command.get("input"), "input")
                return {"ok": True, "action": "probe", "media": self.probe(inp)}
            except Exception as exc:
                return {"ok": False, "action": "probe", "error": str(exc)}

        ram_before = read_available_ram_mb()
        ai_was_paused = False
        ai_restarted = False
        tmp_output: Path | None = None
        concat_list_path: Path | None = None
        result: dict[str, Any] = {"ok": False, "action": action, "error": "Unknown error"}

        try:
            ffmpeg_args, final_output = self._build_ffmpeg_args(action, command)
            tmp_output = final_output.parent / f".tmp_{os.getpid()}_{time.time_ns()}{final_output.suffix}"
            # Replace placeholder output token cleanly
            final_args = [str(tmp_output) if tok == "__TMP_OUTPUT__" else tok for tok in ffmpeg_args]
            if "__CONCAT_LIST__" in final_args:
                idx = final_args.index("__CONCAT_LIST__")
                concat_list_path = Path(command["_concat_list_path"])
                final_args[idx] = str(concat_list_path)

            if auto_manage_ram:
                ai_was_paused = self.ram_manager.pause_ai()

            res = self._run_subprocess(final_args, timeout_seconds=timeout_seconds)
            if res.returncode != 0:
                result = {
                    "ok": False,
                    "action": action,
                    "error": f"FFmpeg failed (exit {res.returncode}): {res.stderr.strip()[-500:]}",
                    "ai_paused_for_ram": ai_was_paused,
                    "ai_restarted": False,
                }
            elif not tmp_output.is_file() or tmp_output.stat().st_size <= 0:
                result = {
                    "ok": False,
                    "action": action,
                    "error": "FFmpeg exited 0 but produced no valid output file",
                    "ai_paused_for_ram": ai_was_paused,
                    "ai_restarted": False,
                }
            else:
                os.replace(tmp_output, final_output)
                tmp_output = None
                result = {
                    "ok": True,
                    "action": action,
                    "output": str(final_output),
                    "size_bytes": final_output.stat().st_size,
                    "elapsed_ms": int((time.monotonic() - started) * 1000),
                    "ram_before_mb": ram_before,
                    "ram_after_mb": read_available_ram_mb(),
                    "ai_paused_for_ram": ai_was_paused,
                    "ai_restarted": False,
                }
        except Exception as exc:
            result = {
                "ok": False,
                "action": action,
                "error": str(exc),
                "ai_paused_for_ram": ai_was_paused,
                "ai_restarted": False,
            }
        finally:
            if tmp_output is not None and tmp_output.exists():
                try:
                    tmp_output.unlink()
                except OSError:
                    pass
            if concat_list_path is not None and concat_list_path.exists():
                try:
                    concat_list_path.unlink()
                except OSError:
                    pass
            if ai_was_paused and restart_ai_after:
                ai_restarted = self.ram_manager.resume_ai()
                result["ai_restarted"] = ai_restarted

        return result

    def _build_ffmpeg_args(self, action: str, cmd: dict[str, Any]) -> tuple[list[str], Path]:
        base = [self.ffmpeg_bin, "-y", "-hide_banner", "-loglevel", "error"]

        if action == "trim":
            inp = _validate_existing_file(cmd.get("input"), "input")
            out = _validate_output_file(cmd.get("output"), ALLOWED_VIDEO_EXTS | ALLOWED_AUDIO_EXTS)
            start = _validate_number(cmd.get("start_sec", 0), "start_sec", min_val=0, max_val=86400)
            args = [*base, "-ss", f"{start:.3f}", "-i", str(inp)]
            if cmd.get("duration_sec") is not None:
                dur = _validate_number(cmd["duration_sec"], "duration_sec", min_val=0.05, max_val=86400)
                args += ["-t", f"{dur:.3f}"]
            elif cmd.get("end_sec") is not None:
                end = _validate_number(cmd["end_sec"], "end_sec", min_val=start + 0.05, max_val=86400)
                args += ["-t", f"{(end - start):.3f}"]
            else:
                raise ValueError("trim requires either 'duration_sec' or 'end_sec'")
            if cmd.get("fast_copy", False):
                args += ["-c", "copy"]
            elif out.suffix.lower() in ALLOWED_VIDEO_EXTS:
                args += ["-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-c:a", "aac", "-b:a", "128k"]
            else:
                args += ["-c:a", "aac" if out.suffix.lower() in (".m4a", ".aac") else "libmp3lame"]
            args += ["__TMP_OUTPUT__"]
            return args, out

        if action == "merge":
            raw_inputs = cmd.get("inputs")
            if not isinstance(raw_inputs, list) or len(raw_inputs) < 2:
                raise ValueError("merge requires 'inputs' list with at least 2 files")
            valid_inputs = [_validate_existing_file(p, f"inputs[{i}]") for i, p in enumerate(raw_inputs)]
            out = _validate_output_file(cmd.get("output"), ALLOWED_VIDEO_EXTS)

            fd, list_path = tempfile.mkstemp(prefix="cinecode_concat_", suffix=".txt", dir=str(out.parent))
            with os.fdopen(fd, "w", encoding="utf-8") as fh:
                for p in valid_inputs:
                    fh.write(f"file '{_escape_concat_path(p)}'\n")
            cmd["_concat_list_path"] = list_path

            args = [*base, "-f", "concat", "-safe", "0", "-i", "__CONCAT_LIST__"]
            if cmd.get("reencode", True):
                args += ["-c:v", "libx264", "-preset", "veryfast", "-crf", "23", "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart"]
            else:
                args += ["-c", "copy"]
            args += ["__TMP_OUTPUT__"]
            return args, out

        if action == "attach_voiceover":
            video = _validate_existing_file(cmd.get("input"), "input")
            voice = _validate_existing_file(cmd.get("voiceover"), "voiceover")
            out = _validate_output_file(cmd.get("output"), ALLOWED_VIDEO_EXTS)
            keep_original = bool(cmd.get("keep_original_audio", False))
            original_vol = _validate_number(cmd.get("original_volume", 0.2), "original_volume", min_val=0.0, max_val=2.0)
            voice_vol = _validate_number(cmd.get("voice_volume", 1.0), "voice_volume", min_val=0.1, max_val=4.0)
            shortest = bool(cmd.get("shortest", True))

            info = self.probe(video)
            args = [*base, "-i", str(video), "-i", str(voice)]
            if keep_original and info["has_audio"]:
                fc = (
                    f"[0:a]volume={original_vol:.2f}[orig];"
                    f"[1:a]volume={voice_vol:.2f}[vo];"
                    f"[orig][vo]amix=inputs=2:duration=first:dropout_transition=2,alimiter=limit=0.95[aout]"
                )
                args += ["-filter_complex", fc, "-map", "0:v:0", "-map", "[aout]"]
            else:
                fc = f"[1:a]volume={voice_vol:.2f},alimiter=limit=0.95[aout]"
                args += ["-filter_complex", fc, "-map", "0:v:0", "-map", "[aout]"]
            args += ["-c:v", "copy", "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart"]
            if shortest:
                args += ["-shortest"]
            args += ["__TMP_OUTPUT__"]
            return args, out

        if action == "add_bgm":
            video = _validate_existing_file(cmd.get("input"), "input")
            bgm = _validate_existing_file(cmd.get("bgm"), "bgm")
            out = _validate_output_file(cmd.get("output"), ALLOWED_VIDEO_EXTS)
            bgm_vol = _validate_number(cmd.get("bgm_volume", 0.18), "bgm_volume", min_val=0.01, max_val=2.0)
            info = self.probe(video)
            args = [*base, "-i", str(video), "-stream_loop", "-1", "-i", str(bgm)]
            if info["has_audio"]:
                fc = (
                    f"[1:a]volume={bgm_vol:.2f}[bg];"
                    f"[0:a][bg]amix=inputs=2:duration=first:dropout_transition=2,alimiter=limit=0.95[aout]"
                )
            else:
                fc = f"[1:a]volume={bgm_vol:.2f},alimiter=limit=0.95[aout]"
            args += ["-filter_complex", fc, "-map", "0:v:0", "-map", "[aout]", "-c:v", "copy", "-c:a", "aac", "-b:a", "160k", "-shortest", "-movflags", "+faststart", "__TMP_OUTPUT__"]
            return args, out

        if action == "normalize_volume":
            inp = _validate_existing_file(cmd.get("input"), "input")
            out = _validate_output_file(cmd.get("output"), ALLOWED_VIDEO_EXTS | ALLOWED_AUDIO_EXTS)
            target_i = _validate_number(cmd.get("target_lufs", -16.0), "target_lufs", min_val=-36.0, max_val=-5.0)
            args = [*base, "-i", str(inp), "-af", f"loudnorm=I={target_i:.1f}:TP=-1.5:LRA=11"]
            if out.suffix.lower() in ALLOWED_VIDEO_EXTS:
                args += ["-c:v", "copy", "-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart"]
            else:
                args += ["-c:a", "pcm_s16le" if out.suffix.lower() == ".wav" else "aac"]
            args += ["__TMP_OUTPUT__"]
            return args, out

        if action == "extract_audio":
            inp = _validate_existing_file(cmd.get("input"), "input")
            out = _validate_output_file(cmd.get("output"), ALLOWED_AUDIO_EXTS)
            ext = out.suffix.lower()
            codec = "pcm_s16le" if ext == ".wav" else ("libmp3lame" if ext == ".mp3" else "aac")
            args = [*base, "-i", str(inp), "-vn", "-c:a", codec]
            if ext != ".wav":
                args += ["-b:a", "160k"]
            args += ["__TMP_OUTPUT__"]
            return args, out

        raise ValueError(f"Unhandled action: {action}")


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Offline FFmpeg Video Editing Agent")
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--json", dest="cmd_json", help="Inline JSON command string")
    group.add_argument("--file", type=Path, help="Path to JSON command file")
    parser.add_argument("--no-ram-pause", action="store_true", help="Do not stop local llama.cpp before rendering")
    parser.add_argument("--restart-ai", action="store_true", help="Restart local llama.cpp after rendering finishes")
    args = parser.parse_args()

    payload = json.loads(args.cmd_json if args.cmd_json else args.file.read_text(encoding="utf-8"))
    agent = OfflineVideoAgent()
    result = agent.execute_command(
        payload,
        auto_manage_ram=not args.no_ram_pause,
        restart_ai_after=args.restart_ai,
    )
    print(json.dumps(result, indent=2, ensure_ascii=False))
    return 0 if result.get("ok") else 1


if __name__ == "__main__":
    raise SystemExit(main())
