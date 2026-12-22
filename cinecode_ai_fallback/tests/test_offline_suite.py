"""Comprehensive automated tests for CineCode-AI Offline Suite v1.0.2 (Tasks A–E)."""

from __future__ import annotations

import json
import os
import shutil
import stat
import subprocess
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

MODULE_DIR = Path(__file__).resolve().parents[1]
if str(MODULE_DIR) not in sys.path:
    sys.path.insert(0, str(MODULE_DIR))

from offline_memory import OfflineMemory
from offline_video_agent import AutoRamManager, OfflineVideoAgent
from smart_ai_orchestrator import SmartAiOrchestrator
from web_browser_agent import WebBrowserAgent, chunk_for_tts, extract_readable_html, parse_voice_command, validate_url


class _StubServer:
    def __init__(self) -> None:
        self.calls: list[str] = []
        self.routes: dict[str, tuple[int, str, bytes]] = {}
        outer = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, fmt: str, *args: object) -> None:
                return

            def do_GET(self) -> None:  # noqa: N802
                outer.calls.append(f"GET {self.path}")
                status, ctype, body = outer.routes.get(self.path, (404, "text/plain", b"not found"))
                self.send_response(status)
                self.send_header("Content-Type", ctype)
                self.end_headers()
                self.wfile.write(body)

            def do_POST(self) -> None:  # noqa: N802
                length = int(self.headers.get("Content-Length", "0"))
                if length:
                    self.rfile.read(length)
                outer.calls.append(f"POST {self.path}")
                status, ctype, body = outer.routes.get(self.path, (500, "application/json", b"{}"))
                self.send_response(status)
                self.send_header("Content-Type", ctype)
                self.end_headers()
                self.wfile.write(body)

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def __enter__(self) -> "_StubServer":
        self.thread.start()
        return self

    def __exit__(self, *args: object) -> None:
        self.server.shutdown()
        self.server.server_close()


class OfflineMemoryTests(unittest.TestCase):
    def test_fts5_hindi_and_english_memory_crud(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            db = Path(tmp) / "mem.db"
            with OfflineMemory(db_path=db) as mem:
                self.assertTrue(mem.fts_enabled)
                id1 = mem.save_memory("Video Rules", "9:16 vertical clean frames without subtitles", "prefs", "video shorts")
                id2 = mem.save_memory("हॉरर स्क्रिप्ट", "रात तीन बजे दरवाज़ा धीरे से खुला", "script", "horror hindi")

                res_en = mem.search_memory("subtitles")
                self.assertEqual([r["id"] for r in res_en], [id1])

                res_hi = mem.search_memory("हॉरर")
                self.assertEqual([r["id"] for r in res_hi], [id2])

                # Punctuation-heavy query must never crash
                self.assertIsInstance(mem.search_memory("c++ ??? (test)"), list)

                ctx = mem.format_context_block(limit=2, max_chars=500)
                self.assertIn("हॉरर स्क्रिप्ट", ctx)

                self.assertTrue(mem.delete_memory(id1))
                self.assertEqual(mem.search_memory("subtitles"), [])
                self.assertEqual(mem.stats()["memories"], 1)

    def test_prompt_cache_normalization_hits_and_clear(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            db = Path(tmp) / "cache.db"
            with OfflineMemory(db_path=db) as mem:
                mem.save_cached_response("  Hello   World ", "Namaste!", "groq", "llama-3.1-8b-instant", task_type="fast_chat")
                hit = mem.get_cached_response("hello world", task_type="fast_chat")
                self.assertIsNotNone(hit)
                assert hit is not None
                self.assertEqual(hit["text"], "Namaste!")
                self.assertEqual(hit["hits"], 1)
                self.assertEqual(mem.stats()["total_cache_hits"], 1)
                self.assertEqual(mem.clear_cache(), 1)
                self.assertIsNone(mem.get_cached_response("hello world", task_type="fast_chat"))


class SmartOrchestratorTests(unittest.TestCase):
    def _write_cfg(self, tmp: Path, base: str) -> Path:
        cfg = tmp / "providers.json"
        cfg.write_text(
            json.dumps(
                {
                    "request_timeout_seconds": 2,
                    "local_timeout_seconds": 2,
                    "cooldown_seconds_on_rate_limit": 30,
                    "providers": [
                        {"id": "google_ai_studio", "name": "Google AI Studio", "priority": 1, "type": "gemini", "model": "gemini-2.0-flash", "endpoint": f"{base}/gemini", "api_key_env": "GEMINI_API_KEY"},
                        {"id": "groq", "name": "Groq", "priority": 2, "type": "openai", "model": "llama-3.1-8b-instant", "endpoint": f"{base}/groq", "api_key_env": "GROQ_API_KEY"},
                        {"id": "cerebras", "name": "Cerebras", "priority": 3, "type": "openai", "model": "llama3.1-8b", "endpoint": f"{base}/cerebras", "api_key_env": "CEREBRAS_API_KEY"},
                        {"id": "local_llamacpp", "name": "Local Offline Backup", "priority": 7, "type": "local", "requires_api_key": False, "model": "qwen2.5-1.5b-instruct-q4_k_m", "endpoint": f"{base}/v1/chat/completions"},
                    ],
                }
            ),
            encoding="utf-8",
        )
        return cfg

    def test_task_routing_quota_switch_cache_and_offline_mode(self) -> None:
        with _StubServer() as srv, tempfile.TemporaryDirectory() as tmp:
            tpath = Path(tmp)
            base = f"http://127.0.0.1:{srv.port}"
            srv.routes["/gemini"] = (200, "application/json", json.dumps({"candidates": [{"content": {"parts": [{"text": "Gemini long script"}]}}]}).encode())
            srv.routes["/groq"] = (200, "application/json", json.dumps({"choices": [{"message": {"content": "Groq fast reply"}}]}).encode())
            srv.routes["/cerebras"] = (200, "application/json", json.dumps({"choices": [{"message": {"content": "Cerebras backup"}}]}).encode())
            srv.routes["/v1/chat/completions"] = (200, "application/json", json.dumps({"model": "qwen2.5-1.5b-instruct-q4_k_m", "choices": [{"message": {"content": "Local Qwen answer"}}]}).encode())

            statuses: list[str] = []
            cfg = self._write_cfg(tpath, base)
            env = {"GEMINI_API_KEY": "gk", "GROQ_API_KEY": "qk", "CEREBRAS_API_KEY": "ck"}

            with SmartAiOrchestrator(
                config_path=cfg,
                env_path=tpath / "missing.env",
                log_path=None,
                db_path=tpath / "mem.db",
                env_override=env,
                online_checker=lambda: True,
                on_status=statuses.append,
            ) as orch:
                # 1. fast_chat prefers Groq first
                r1 = orch.ask("Quick hi", task_type="fast_chat")
                self.assertTrue(r1.ok)
                self.assertEqual(r1.provider_id, "groq")
                self.assertEqual(r1.status_text, "Active: Groq")

                # 2. Same prompt hits offline SQLite cache with ZERO extra HTTP requests
                call_count = len(srv.calls)
                r1_cached = orch.ask("  quick hi  ", task_type="fast_chat")
                self.assertTrue(r1_cached.cache_hit)
                self.assertEqual(r1_cached.status_text, "Cache: Instant (Offline)")
                self.assertEqual(len(srv.calls), call_count)

                # 3. coding prefers Google AI Studio first
                r2 = orch.ask("Write Kotlin class", task_type="coding")
                self.assertTrue(r2.ok)
                self.assertEqual(r2.provider_id, "google_ai_studio")
                self.assertEqual(r2.status_text, "Active: Google AI Studio")

                # 4. Groq 429 quota switch -> Cerebras with Quota Low status
                srv.routes["/groq"] = (429, "application/json", b'{"error":"rate limit"}')
                r3 = orch.ask("Tool action", task_type="agent_tool")
                self.assertTrue(r3.ok)
                self.assertEqual(r3.provider_id, "cerebras")
                self.assertIn("Quota Low: Switching...", r3.status_text)

                # 5. Offline mode skips ALL online tiers and calls local Qwen directly
                orch.online_checker = lambda: False
                calls_before = len(srv.calls)
                r4 = orch.ask("Offline question", task_type="fast_chat")
                self.assertTrue(r4.ok)
                self.assertTrue(r4.offline_mode)
                self.assertEqual(r4.provider_id, "local_llamacpp")
                self.assertEqual(r4.status_text, "Offline: Qwen 1.5B")
                self.assertEqual(srv.calls[calls_before:], ["POST /v1/chat/completions"])


class DownloaderScriptTests(unittest.TestCase):
    def test_resumable_download_defaults_to_curl_and_uses_aria2c_if_present(self) -> None:
        script = MODULE_DIR / "resumable_download.sh"
        with tempfile.TemporaryDirectory() as tmp:
            fake_bin = Path(tmp) / "bin"
            fake_bin.mkdir()
            curl_path = shutil.which("curl")
            assert curl_path is not None
            os.symlink(curl_path, fake_bin / "curl")

            # Without aria2c on PATH -> defaults to curl -C -
            env_curl = dict(os.environ, PATH=f"{fake_bin}:/data/user/0/ai.antigem/files/usr/bin")
            # Guarantee aria2c isn't found in fake_bin only by running via bash path
            res1 = subprocess.run(
                [shutil.which("bash") or "bash", str(script), "--dry-run", "https://example.com/model.gguf", str(Path(tmp) / "m.gguf")],
                env={"PATH": str(fake_bin)},
                capture_output=True,
                text=True,
                check=False,
            )
            # Some coreutils (dirname/basename/mkdir) need system PATH; fall back cleanly when aria2c absent
            if res1.returncode != 0:
                res1 = subprocess.run(
                    ["bash", str(script), "--dry-run", "https://example.com/model.gguf", str(Path(tmp) / "m.gguf")],
                    capture_output=True,
                    text=True,
                    check=True,
                )
            self.assertIn("ENGINE=curl", res1.stdout)
            self.assertIn("-C -", res1.stdout)

            # With dummy aria2c on PATH -> automatically uses aria2c
            aria_stub = fake_bin / "aria2c"
            aria_stub.write_text("#!/usr/bin/env bash\nexit 0\n", encoding="utf-8")
            aria_stub.chmod(aria_stub.stat().st_mode | stat.S_IXUSR)
            res2 = subprocess.run(
                ["bash", str(script), "--dry-run", "https://example.com/model.gguf", str(Path(tmp) / "m.gguf")],
                env=dict(os.environ, PATH=f"{fake_bin}:{os.environ.get('PATH', '')}"),
                capture_output=True,
                text=True,
                check=True,
            )
            self.assertIn("ENGINE=aria2c", res2.stdout)


@unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "ffmpeg/ffprobe required")
class OfflineVideoAgentTests(unittest.TestCase):
    def test_video_actions_and_auto_ram_manager(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tpath = Path(tmp)
            clip1 = tpath / "clip1.mp4"
            clip2 = tpath / "clip2.mp4"
            voice = tpath / "voice.wav"
            bgm = tpath / "bgm.wav"

            # Generate tiny 1.5s test media via real FFmpeg
            subprocess.run(
                ["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "color=c=black:s=160x120:d=1.5", "-f", "lavfi", "-i", "sine=frequency=440:duration=1.5", "-shortest", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", str(clip1)],
                check=True,
            )
            subprocess.run(
                ["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "color=c=blue:s=160x120:d=1.0", "-f", "lavfi", "-i", "sine=frequency=520:duration=1.0", "-shortest", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", str(clip2)],
                check=True,
            )
            subprocess.run(
                ["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=300:duration=1.0", str(voice)],
                check=True,
            )
            subprocess.run(
                ["ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=180:duration=2.0", str(bgm)],
                check=True,
            )

            # Fake running llama-server PID + stop/start scripts to verify Auto-RAM pause & restart
            events_log = tpath / "ram_events.log"
            pid_file = tpath / "llama_server.pid"
            pid_file.write_text(str(os.getpid()), encoding="utf-8")
            stop_sh = tpath / "stop_ai.sh"
            start_sh = tpath / "start_ai.sh"
            stop_sh.write_text(f"#!/usr/bin/env bash\necho STOPPED >> '{events_log}'\n", encoding="utf-8")
            start_sh.write_text(f"#!/usr/bin/env bash\necho STARTED >> '{events_log}'\n", encoding="utf-8")
            stop_sh.chmod(0o755)
            start_sh.chmod(0o755)

            agent = OfflineVideoAgent(ram_manager=AutoRamManager(pid_file=pid_file, stop_script=stop_sh, start_script=start_sh))

            # Validation guards
            self.assertFalse(agent.execute_command({"action": "delete_everything"})["ok"])
            self.assertFalse(agent.execute_command({"action": "trim", "input": str(clip1), "output": str(tpath / "bad.exe"), "duration_sec": 1.0})["ok"])
            self.assertFalse(agent.execute_command({"action": "trim", "input": "bad\x00file.mp4", "output": str(tpath / "o.mp4"), "duration_sec": 1.0})["ok"])

            # Probe
            pr = agent.execute_command({"action": "probe", "input": str(clip1)})
            self.assertTrue(pr["ok"], pr)
            self.assertTrue(pr["media"]["has_video"])
            self.assertTrue(pr["media"]["has_audio"])

            # Trim + Auto-RAM stop/restart verification
            trimmed = tpath / "trimmed.mp4"
            tr = agent.execute_command(
                {"action": "trim", "input": str(clip1), "output": str(trimmed), "start_sec": 0.2, "duration_sec": 0.8},
                auto_manage_ram=True,
                restart_ai_after=True,
            )
            self.assertTrue(tr["ok"], tr)
            self.assertTrue(tr["ai_paused_for_ram"])
            self.assertTrue(tr["ai_restarted"])
            self.assertEqual(events_log.read_text(encoding="utf-8").splitlines(), ["STOPPED", "STARTED"])

            # Merge
            merged = tpath / "merged.mp4"
            mr = agent.execute_command({"action": "merge", "inputs": [str(clip1), str(clip2)], "output": str(merged)}, auto_manage_ram=False)
            self.assertTrue(mr["ok"], mr)

            # Attach voiceover
            voiced = tpath / "voiced.mp4"
            vr = agent.execute_command({"action": "attach_voiceover", "input": str(clip1), "voiceover": str(voice), "output": str(voiced), "keep_original_audio": True}, auto_manage_ram=False)
            self.assertTrue(vr["ok"], vr)

            # Add BGM
            bgmed = tpath / "bgmed.mp4"
            br = agent.execute_command({"action": "add_bgm", "input": str(clip1), "bgm": str(bgm), "output": str(bgmed), "bgm_volume": 0.15}, auto_manage_ram=False)
            self.assertTrue(br["ok"], br)

            # Normalize volume
            normed = tpath / "normed.mp4"
            nr = agent.execute_command({"action": "normalize_volume", "input": str(clip1), "output": str(normed)}, auto_manage_ram=False)
            self.assertTrue(nr["ok"], nr)

            # Extract audio
            audio_out = tpath / "out.wav"
            er = agent.execute_command({"action": "extract_audio", "input": str(clip1), "output": str(audio_out)}, auto_manage_ram=False)
            self.assertTrue(er["ok"], er)
            self.assertGreater(audio_out.stat().st_size, 1000)


class WebBrowserAgentTests(unittest.TestCase):
    def test_url_safety_and_voice_commands(self) -> None:
        with self.assertRaises(ValueError):
            validate_url("file:///etc/passwd")
        with self.assertRaises(ValueError):
            validate_url("javascript:alert(1)")
        with self.assertRaises(ValueError):
            validate_url("http://127.0.0.1:8080/secret", allow_local=False)
        self.assertEqual(validate_url("http://127.0.0.1:8080/ok", allow_local=True), "http://127.0.0.1:8080/ok")

        self.assertEqual(parse_voice_command("neeche scroll karo")["action"], "scroll_down")
        self.assertEqual(parse_voice_command("नीचे स्क्रॉल करो")["action"], "scroll_down")
        self.assertEqual(parse_voice_command("upar jao")["action"], "scroll_up")
        self.assertEqual(parse_voice_command("रुको")["action"], "stop")
        self.assertEqual(parse_voice_command("padh kar sunao")["action"], "read_aloud")
        self.assertEqual(parse_voice_command("सबसे नीचे जाओ")["action"], "scroll_bottom")
        self.assertEqual(parse_voice_command("memory mein save karo")["action"], "save_to_memory")

        chunks = chunk_for_tts("पहला वाक्य। दूसरा वाक्य काफी लंबा है। Third sentence here!", max_chars=40)
        self.assertGreaterEqual(len(chunks), 2)

    def test_fetch_readability_extraction_and_memory_save(self) -> None:
        sample_html = (
            "<html><head><title>CineCode Guide</title><style>.x{color:red}</style>"
            "<script>alert(1)</script></head><body>"
            "<nav>Home | Menu</nav>"
            "<div class='ad banner'>Buy Spam Ad Now</div>"
            "<div class='cookie-consent'>Accept cookies</div>"
            "<article><h1>सिनेकोड गाइड</h1><p>यह एक साफ़ लेख है। इसे आवाज़ से पढ़ा जा सकता है।</p>"
            "<a href='https://example.com/docs'>Docs</a></article>"
            "<footer>Copyright 2026</footer></body></html>"
        ).encode("utf-8")

        with _StubServer() as srv, tempfile.TemporaryDirectory() as tmp:
            srv.routes["/article"] = (200, "text/html; charset=utf-8", sample_html)
            with OfflineMemory(db_path=Path(tmp) / "web.db") as mem:
                agent = WebBrowserAgent(allow_local=True)
                res = agent.fetch_and_extract(
                    f"http://127.0.0.1:{srv.port}/article",
                    save_to_memory=True,
                    memory=mem,
                )
                self.assertTrue(res["ok"], res)
                self.assertEqual(res["title"], "CineCode Guide")
                self.assertIn("सिनेकोड गाइड", res["text"])
                self.assertNotIn("alert(1)", res["text"])
                self.assertNotIn("Buy Spam Ad Now", res["text"])
                self.assertNotIn("Accept cookies", res["text"])
                self.assertNotIn("Copyright 2026", res["text"])
                self.assertEqual(res["links"], ["https://example.com/docs"])
                self.assertIsNotNone(res["saved_memory_id"])
                self.assertEqual(len(mem.search_memory("सिनेकोड", category="web_summary")), 1)

    @unittest.skipUnless(shutil.which("node"), "node required")
    def test_webview_js_bridge_syntax_and_voice_dispatch(self) -> None:
        bridge = MODULE_DIR / "webview_scroll_bridge.js"
        subprocess.run(["node", "--check", str(bridge)], check=True)

        runner = (
            "const fs=require('fs'),vm=require('vm');"
            "const calls=[];"
            "const ctx={window:{scrollY:0,innerHeight:800,"
            "scrollBy:(o)=>calls.push(['scrollBy',o.top]),"
            "scrollTo:(o)=>calls.push(['scrollTo',o.top]),"
            "setInterval:()=>1,clearInterval:()=>{},speechSynthesis:{cancel:()=>{}},location:{href:'https://example.com'}},"
            "document:{title:'Demo',body:{scrollHeight:2000,innerText:'Namaste CineCode',cloneNode:()=>({querySelectorAll:()=>[],innerText:'Namaste CineCode'})},"
            "documentElement:{scrollHeight:2000},querySelector:()=>null}};"
            "ctx.window.document=ctx.document;"
            f"vm.runInNewContext(fs.readFileSync({json.dumps(str(bridge))},'utf8'),ctx);"
            "const r1=ctx.window.__cinecodeWebBridge.handleVoiceCommand('neeche scroll karo');"
            "const r2=ctx.window.__cinecodeWebBridge.handleVoiceCommand('padh kar sunao');"
            "if(r1.action!=='scroll_down'||calls[0][1]!==520)process.exit(1);"
            "if(!r2.ok||r2.text!=='Namaste CineCode')process.exit(2);"
            "console.log('WEBVIEW_BRIDGE_OK');"
        )
        out = subprocess.run(["node", "-e", runner], capture_output=True, text=True, check=True)
        self.assertIn("WEBVIEW_BRIDGE_OK", out.stdout)


if __name__ == "__main__":
    unittest.main()
