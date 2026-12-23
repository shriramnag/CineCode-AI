"""Unit tests for Force Offline Mode toggle, live status badge, `.env` key manager, and local settings UI."""

from __future__ import annotations

import json
import os
import stat
import sys
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

MODULE_DIR = Path(__file__).resolve().parents[1]
if str(MODULE_DIR) not in sys.path:
    sys.path.insert(0, str(MODULE_DIR))

from env_key_manager import (
    ALLOWED_API_KEYS,
    get_masked_key_status,
    mask_secret,
    read_allowed_keys,
    update_env_keys,
)
from offline_settings_ui import create_settings_server
from smart_ai_orchestrator import (
    SmartAiOrchestrator,
    format_mode_badge,
    read_mode_state,
    write_mode_state,
)


class _MockAiServer:
    def __init__(self) -> None:
        self.calls: list[str] = []
        outer = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, fmt: str, *args: object) -> None:
                return

            def do_GET(self) -> None:  # noqa: N802
                if self.path == "/health":
                    body = json.dumps({"status": "ok"}).encode("utf-8")
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.end_headers()
                    self.wfile.write(body)
                    return
                self.send_response(404)
                self.end_headers()

            def do_POST(self) -> None:  # noqa: N802
                length = int(self.headers.get("Content-Length", "0") or 0)
                if length:
                    self.rfile.read(length)
                outer.calls.append(self.path)
                if self.path == "/v1/chat/completions":
                    payload = {
                        "model": "qwen2.5-0.5b-instruct-q4_k_m",
                        "choices": [{"message": {"content": "Local Qwen 0.5B reply"}}],
                    }
                else:
                    payload = {"choices": [{"message": {"content": "Groq online reply"}}]}
                raw = json.dumps(payload).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(raw)

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def __enter__(self) -> "_MockAiServer":
        self.thread.start()
        return self

    def __exit__(self, *args: object) -> None:
        self.server.shutdown()
        self.server.server_close()


class ForceOfflineModeTests(unittest.TestCase):
    def test_badge_formatting(self) -> None:
        self.assertEqual(
            format_mode_badge(force_offline=True, online=True, active_provider_name="Groq", local_model_label="Qwen 0.5B"),
            "● Offline: Qwen 0.5B",
        )
        self.assertEqual(
            format_mode_badge(force_offline=False, online=True, active_provider_name="Groq", local_model_label="Qwen 0.5B"),
            "● Online: Groq",
        )
        self.assertEqual(
            format_mode_badge(force_offline=False, online=False, active_provider_name="Groq", local_model_label="Qwen 0.5B"),
            "● Offline: Qwen 0.5B",
        )
        self.assertEqual(
            format_mode_badge(force_offline=False, online=True, active_provider_name="", local_model_label="Qwen 0.5B"),
            "● Online: No API Key",
        )

    def test_mode_state_persistence_and_corrupt_fallback(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            state_path = Path(tmp) / "config" / "mode_state.json"
            self.assertFalse(read_mode_state(state_path)["force_offline"])

            saved = write_mode_state(True, state_path)
            self.assertTrue(saved["force_offline"])
            self.assertTrue(read_mode_state(state_path)["force_offline"])

            state_path.write_text("{corrupt-json", encoding="utf-8")
            self.assertFalse(read_mode_state(state_path)["force_offline"])

    def test_force_offline_toggle_triggers_scripts_and_skips_online_tiers(self) -> None:
        with _MockAiServer() as srv, tempfile.TemporaryDirectory() as tmp:
            tpath = Path(tmp)
            base = f"http://127.0.0.1:{srv.port}"
            cfg = tpath / "providers.json"
            cfg.write_text(
                json.dumps(
                    {
                        "request_timeout_seconds": 2,
                        "local_timeout_seconds": 2,
                        "providers": [
                            {"id": "groq", "name": "Groq", "priority": 2, "type": "openai", "model": "llama-3.1-8b-instant", "endpoint": f"{base}/groq", "api_key_env": "GROQ_API_KEY"},
                            {"id": "local_llamacpp", "name": "Local Offline Backup", "priority": 7, "type": "local", "requires_api_key": False, "model": "qwen2.5-0.5b-instruct-q4_k_m", "endpoint": f"{base}/v1/chat/completions"},
                        ],
                    }
                ),
                encoding="utf-8",
            )
            models_dir = tpath / "models"
            models_dir.mkdir()
            (models_dir / "qwen2.5-0.5b-instruct-q4_k_m.gguf").write_bytes(b"gguf")
            os.symlink("qwen2.5-0.5b-instruct-q4_k_m.gguf", models_dir / "active.gguf")

            start_sh = tpath / "start_ai.sh"
            stop_sh = tpath / "stop_ai.sh"
            start_sh.write_text("#!/usr/bin/env bash\nexit 0\n", encoding="utf-8")
            stop_sh.write_text("#!/usr/bin/env bash\nexit 0\n", encoding="utf-8")
            calls: list[str] = []

            def fake_runner(script: Path) -> tuple[bool, str]:
                calls.append(script.name)
                return True, f"ran {script.name}"

            state_path = tpath / "config" / "mode_state.json"
            with SmartAiOrchestrator(
                config_path=cfg,
                env_path=tpath / "missing.env",
                log_path=None,
                db_path=tpath / "mem.db",
                mode_state_path=state_path,
                start_script=start_sh,
                stop_script=stop_sh,
                env_override={"GROQ_API_KEY": "gsk_test_1234567890", "LOCAL_LLM_URL": base},
                online_checker=lambda: True,
                server_runner=fake_runner,
            ) as orch:
                # Initially online -> badge shows ● Online: Groq
                st0 = orch.get_status_payload()
                self.assertFalse(st0["force_offline"])
                self.assertEqual(st0["badge"], "● Online: Groq")

                # Switch ON -> runs start_ai.sh, badge shows ● Offline: Qwen 0.5B
                st_off = orch.set_force_offline(True, manage_server=True)
                self.assertTrue(st_off["force_offline"])
                self.assertEqual(st_off["server_action"], "start_ai")
                self.assertEqual(st_off["badge"], "● Offline: Qwen 0.5B")
                self.assertEqual(calls, ["start_ai.sh"])

                # Even with online_checker=True, ask() bypasses Groq and calls local llama.cpp
                res_off = orch.ask("Hello offline", task_type="fast_chat")
                self.assertTrue(res_off.ok)
                self.assertEqual(res_off.provider_id, "local_llamacpp")
                self.assertEqual(res_off.badge, "● Offline: Qwen 0.5B")
                self.assertEqual(srv.calls, ["/v1/chat/completions"])

                # Switch OFF -> runs stop_ai.sh, routes back to Groq online
                st_on = orch.set_force_offline(False, manage_server=True)
                self.assertFalse(st_on["force_offline"])
                self.assertEqual(st_on["server_action"], "stop_ai")
                self.assertEqual(st_on["badge"], "● Online: Groq")
                self.assertEqual(calls, ["start_ai.sh", "stop_ai.sh"])

                res_on = orch.ask("Hello online", task_type="fast_chat")
                self.assertTrue(res_on.ok)
                self.assertEqual(res_on.provider_id, "groq")
                self.assertEqual(res_on.badge, "● Online: Groq")
                self.assertEqual(srv.calls[-1], "/groq")


class EnvKeyManagerTests(unittest.TestCase):
    def test_update_preserves_comments_permissions_and_rejects_bad_input(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            env_path = Path(tmp) / ".env"
            env_path.write_text(
                "# Header comment\nGEMINI_API_KEY=\nLOCAL_LLM_URL=http://127.0.0.1:8080\n",
                encoding="utf-8",
            )
            update_env_keys(
                {
                    "GEMINI_API_KEY": "AIzaSyTestKey123456",
                    "GROQ_API_KEY": "gsk_LiveExample9999",
                    "MISTRAL_API_KEY": "",
                },
                env_path=env_path,
                keep_existing_on_blank=True,
            )
            text = env_path.read_text(encoding="utf-8")
            self.assertIn("# Header comment", text)
            self.assertIn("LOCAL_LLM_URL=http://127.0.0.1:8080", text)
            self.assertIn("GEMINI_API_KEY=AIzaSyTestKey123456", text)
            self.assertIn("GROQ_API_KEY=gsk_LiveExample9999", text)

            # Verify restrictive 0600 permissions
            mode = stat.S_IMODE(env_path.stat().st_mode)
            self.assertEqual(mode, 0o600)

            # Blank update with keep_existing_on_blank keeps saved key
            update_env_keys({"GEMINI_API_KEY": ""}, env_path=env_path, keep_existing_on_blank=True)
            self.assertEqual(read_allowed_keys(env_path)["GEMINI_API_KEY"], "AIzaSyTestKey123456")

            # Status masks secrets properly
            statuses = {s["key"]: s for s in get_masked_key_status(env_path)}
            self.assertEqual(len(statuses), len(ALLOWED_API_KEYS))
            self.assertTrue(statuses["GEMINI_API_KEY"]["configured"])
            self.assertEqual(statuses["GEMINI_API_KEY"]["masked"], mask_secret("AIzaSyTestKey123456"))
            self.assertNotIn("AIzaSyTestKey123456", json.dumps(statuses))

            # Reject unknown keys and newline injection
            with self.assertRaises(ValueError):
                update_env_keys({"EVIL_VAR": "x"}, env_path=env_path)
            with self.assertRaises(ValueError):
                update_env_keys({"GROQ_API_KEY": "abc\nINJECTED=1"}, env_path=env_path)


class OfflineSettingsUiTests(unittest.TestCase):
    def test_settings_ui_csrf_mode_toggle_and_key_save(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tpath = Path(tmp)
            env_path = tpath / ".env"
            env_path.write_text("LOCAL_LLM_URL=http://127.0.0.1:8080\n", encoding="utf-8")
            cfg_path = tpath / "providers.json"
            cfg_path.write_text(
                json.dumps(
                    {
                        "providers": [
                            {"id": "groq", "name": "Groq", "priority": 2, "type": "openai", "model": "llama-3.1-8b-instant", "endpoint": "http://127.0.0.1:9/groq", "api_key_env": "GROQ_API_KEY"},
                            {"id": "local_llamacpp", "name": "Local", "priority": 7, "type": "local", "requires_api_key": False, "model": "qwen2.5-0.5b-instruct-q4_k_m", "endpoint": "http://127.0.0.1:9/v1/chat/completions"},
                        ]
                    }
                ),
                encoding="utf-8",
            )
            models_dir = tpath / "models"
            models_dir.mkdir()
            (models_dir / "qwen2.5-0.5b-instruct-q4_k_m.gguf").write_bytes(b"gguf")
            os.symlink("qwen2.5-0.5b-instruct-q4_k_m.gguf", models_dir / "active.gguf")

            ran: list[str] = []
            server, token = create_settings_server(
                host="127.0.0.1",
                port=0,
                config_path=cfg_path,
                env_path=env_path,
                mode_state_path=tpath / "config" / "mode_state.json",
                start_script=tpath / "start_ai.sh",
                stop_script=tpath / "stop_ai.sh",
                online_checker=lambda: True,
                server_runner=lambda p: (ran.append(p.name) or True, "ok"),
            )
            port = server.server_address[1]
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                base = f"http://127.0.0.1:{port}"
                # GET HTML page includes CSRF token
                with urllib.request.urlopen(f"{base}/", timeout=3) as resp:
                    page = resp.read().decode("utf-8")
                    self.assertIn(token, page)

                # POST without CSRF token -> 403
                bad_req = urllib.request.Request(
                    f"{base}/api/mode",
                    data=json.dumps({"force_offline": True}).encode("utf-8"),
                    method="POST",
                    headers={"Content-Type": "application/json"},
                )
                with self.assertRaises(urllib.error.HTTPError) as ctx:
                    urllib.request.urlopen(bad_req, timeout=3)
                ctx.exception.close()
                self.assertEqual(ctx.exception.code, 403)

                # POST /api/keys saves Groq key safely and updates masked status
                key_req = urllib.request.Request(
                    f"{base}/api/keys",
                    data=json.dumps({"keys": {"GROQ_API_KEY": "gsk_WebUiSecret1234"}}).encode("utf-8"),
                    method="POST",
                    headers={"Content-Type": "application/json", "X-CSRF-Token": token},
                )
                with urllib.request.urlopen(key_req, timeout=3) as resp:
                    body = json.loads(resp.read().decode("utf-8"))
                    self.assertTrue(body["ok"])
                    self.assertNotIn("gsk_WebUiSecret1234", json.dumps(body))
                    self.assertEqual(body["badge"], "● Online: Groq")
                self.assertEqual(read_allowed_keys(env_path)["GROQ_API_KEY"], "gsk_WebUiSecret1234")

                # POST /api/mode toggles Force Offline ON and runs start_ai.sh
                mode_req = urllib.request.Request(
                    f"{base}/api/mode",
                    data=json.dumps({"force_offline": True}).encode("utf-8"),
                    method="POST",
                    headers={"Content-Type": "application/json", "X-CSRF-Token": token},
                )
                with urllib.request.urlopen(mode_req, timeout=3) as resp:
                    mbody = json.loads(resp.read().decode("utf-8"))
                    self.assertTrue(mbody["force_offline"])
                    self.assertEqual(mbody["badge"], "● Offline: Qwen 0.5B")
                    self.assertEqual(ran, ["start_ai.sh"])
            finally:
                server.shutdown()
                server.server_close()


if __name__ == "__main__":
    unittest.main()
