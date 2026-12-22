"""Comprehensive unit and live-mock integration tests for cinecode_ai_fallback."""

from __future__ import annotations

import json
import os
import sys
import tempfile
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

MODULE_DIR = Path(__file__).resolve().parents[1]
if str(MODULE_DIR) not in sys.path:
    sys.path.insert(0, str(MODULE_DIR))

from api_fallback_router import FallbackRouter, parse_env_file
from local_ai_client import LocalAiClient
from version_manager import bump_version, parse_version, read_version


class VersionManagerTests(unittest.TestCase):
    def test_custom_rollover_progression(self) -> None:
        self.assertEqual(parse_version("v1.0.0").next_patch().format(), "v1.0.1")
        self.assertEqual(parse_version("v1.0.99").next_patch().format(), "v1.0.100")
        self.assertEqual(parse_version("v1.0.100").next_patch().format(), "v1.1.000")
        self.assertEqual(parse_version("v1.1.000").next_patch().format(), "v1.1.001")
        self.assertEqual(parse_version("v1.1.100").next_patch().format(), "v1.2.000")
        self.assertEqual(parse_version("v1.11.100").next_patch().format(), "v1.12.000")
        self.assertEqual(parse_version("v1.12.000").next_patch().format(), "v1.12.001")
        self.assertEqual(parse_version("v1.12.100").next_patch().format(), "v2.0.000")
        self.assertEqual(parse_version("v1.12.050").next_minor().format(), "v2.0.000")

    def test_version_file_bump_roundtrip(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            vf = Path(tmp) / "VERSION"
            vf.write_text("v1.0.100\n", encoding="utf-8")
            self.assertEqual(bump_version("patch", vf), "v1.1.000")
            self.assertEqual(read_version(vf).format(), "v1.1.000")

    def test_invalid_version_raises(self) -> None:
        with self.assertRaises(ValueError):
            parse_version("v1.0.101")
        with self.assertRaises(ValueError):
            parse_version("v1.13.000")
        with self.assertRaises(ValueError):
            parse_version("invalid")


class MockProviderServer:
    """Thread-safe local HTTP stub simulating Gemini, OpenAI-compatible APIs, and llama.cpp."""

    def __init__(self) -> None:
        self.calls: list[dict[str, object]] = []
        self.behavior: dict[str, tuple[int, dict | str, float]] = {}
        outer = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, fmt: str, *args: object) -> None:
                return

            def do_GET(self) -> None:  # noqa: N802
                if self.path == "/health":
                    status, payload, delay = outer.behavior.get("/health", (200, {"status": "ok"}, 0.0))
                    if delay:
                        time.sleep(delay)
                    raw = json.dumps(payload).encode("utf-8") if isinstance(payload, dict) else str(payload).encode("utf-8")
                    self.send_response(status)
                    self.send_header("Content-Type", "application/json")
                    self.end_headers()
                    self.wfile.write(raw)
                    return
                if self.path == "/v1/models":
                    raw = json.dumps({"data": [{"id": "qwen2.5-1.5b-instruct-q4_k_m"}]}).encode("utf-8")
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json")
                    self.end_headers()
                    self.wfile.write(raw)
                    return
                self.send_response(404)
                self.end_headers()

            def do_POST(self) -> None:  # noqa: N802
                length = int(self.headers.get("Content-Length", "0"))
                body = self.rfile.read(length).decode("utf-8", errors="replace") if length else ""
                outer.calls.append(
                    {
                        "path": self.path,
                        "auth": self.headers.get("Authorization"),
                        "x_goog_key": self.headers.get("x-goog-api-key"),
                        "body": body,
                    }
                )
                status, payload, delay = outer.behavior.get(self.path, (500, {"error": "unconfigured"}, 0.0))
                if delay:
                    time.sleep(delay)
                raw = json.dumps(payload).encode("utf-8") if isinstance(payload, dict) else str(payload).encode("utf-8")
                self.send_response(status)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                try:
                    self.wfile.write(raw)
                except BrokenPipeError:
                    pass

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.port = self.server.server_address[1]
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def __enter__(self) -> "MockProviderServer":
        self.thread.start()
        return self

    def __exit__(self, *args: object) -> None:
        self.server.shutdown()
        self.server.server_close()


class FallbackRouterTests(unittest.TestCase):
    def test_default_providers_config_has_exact_7_tiers(self) -> None:
        cfg = json.loads((MODULE_DIR / "config" / "providers.json").read_text(encoding="utf-8"))
        ids = [p["id"] for p in sorted(cfg["providers"], key=lambda x: x["priority"])]
        self.assertEqual(
            ids,
            [
                "google_ai_studio",
                "groq",
                "cerebras",
                "openrouter",
                "github_models",
                "mistral",
                "local_llamacpp",
            ],
        )

    def test_parse_env_file_handles_quotes_comments_and_exports(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            env_file = Path(tmp) / ".env"
            env_file.write_text(
                '# comment\nGEMINI_API_KEY="gem-123"\nexport GROQ_API_KEY=\'groq-456\'\nEMPTY=\n',
                encoding="utf-8",
            )
            parsed = parse_env_file(env_file)
            self.assertEqual(parsed["GEMINI_API_KEY"], "gem-123")
            self.assertEqual(parsed["GROQ_API_KEY"], "groq-456")
            self.assertEqual(parsed["EMPTY"], "")

    def test_7_tier_cascade_fails_over_429_timeout_quota_network_to_local_offline(self) -> None:
        with MockProviderServer() as srv, tempfile.TemporaryDirectory() as tmp:
            base = f"http://127.0.0.1:{srv.port}"
            # 1: Gemini 429 rate limit
            srv.behavior["/gemini"] = (429, {"error": {"message": "Rate limit exceeded secret_gem_key_999"}}, 0.0)
            # 2: Groq slow timeout (timeout=0.3s in test config)
            srv.behavior["/groq"] = (200, {"choices": [{"message": {"content": "late"}}]}, 0.8)
            # 3: Cerebras 402 quota exhausted
            srv.behavior["/cerebras"] = (402, {"error": "insufficient_quota"}, 0.0)
            # 4: OpenRouter 503 server error
            srv.behavior["/openrouter"] = (503, {"error": "upstream overloaded"}, 0.0)
            # 5: GitHub Models points to closed port -> URLError network drop!
            # 6: Mistral 401 auth failure
            srv.behavior["/mistral"] = (401, {"error": "unauthorized"}, 0.0)
            # 7: Local Termux llama.cpp succeeds offline
            srv.behavior["/v1/chat/completions"] = (
                200,
                {
                    "model": "qwen2.5-1.5b-instruct-q4_k_m",
                    "choices": [{"message": {"content": "Offline backup reply from Termux llama.cpp!"}}],
                },
                0.0,
            )

            cfg_path = Path(tmp) / "providers.json"
            cfg_path.write_text(
                json.dumps(
                    {
                        "request_timeout_seconds": 0.3,
                        "local_timeout_seconds": 2.0,
                        "cooldown_seconds_on_rate_limit": 30,
                        "providers": [
                            {"id": "google_ai_studio", "name": "Google AI Studio", "priority": 1, "type": "gemini", "model": "gemini-2.0-flash", "endpoint": f"{base}/gemini", "api_key_env": "GEMINI_API_KEY"},
                            {"id": "groq", "name": "Groq", "priority": 2, "type": "openai", "model": "llama-3.1-8b-instant", "endpoint": f"{base}/groq", "api_key_env": "GROQ_API_KEY"},
                            {"id": "cerebras", "name": "Cerebras", "priority": 3, "type": "openai", "model": "llama3.1-8b", "endpoint": f"{base}/cerebras", "api_key_env": "CEREBRAS_API_KEY"},
                            {"id": "openrouter", "name": "OpenRouter", "priority": 4, "type": "openai", "model": "free", "endpoint": f"{base}/openrouter", "api_key_env": "OPENROUTER_API_KEY"},
                            {"id": "github_models", "name": "GitHub Models", "priority": 5, "type": "openai", "model": "gpt-4o-mini", "endpoint": "http://127.0.0.1:9/chat/completions", "api_key_env": "GITHUB_TOKEN"},
                            {"id": "mistral", "name": "Mistral", "priority": 6, "type": "openai", "model": "mistral-small", "endpoint": f"{base}/mistral", "api_key_env": "MISTRAL_API_KEY"},
                            {"id": "local_llamacpp", "name": "Local Offline Backup", "priority": 7, "type": "local", "requires_api_key": False, "model": "qwen2.5-1.5b-instruct-q4_k_m", "endpoint": f"{base}/v1/chat/completions"},
                        ],
                    }
                ),
                encoding="utf-8",
            )
            env_path = Path(tmp) / ".env"
            env_path.write_text(
                "GEMINI_API_KEY=secret_gem_key_999\nGROQ_API_KEY=gk\nCEREBRAS_API_KEY=ck\nOPENROUTER_API_KEY=ok\nGITHUB_TOKEN=gh\nMISTRAL_API_KEY=mk\n",
                encoding="utf-8",
            )

            router = FallbackRouter(config_path=cfg_path, env_path=env_path, log_path=Path(tmp) / "router.log")
            res = router.chat("Hello offline fallback", system_prompt="Be brief")

            self.assertTrue(res.ok, res.error)
            self.assertEqual(res.provider_id, "local_llamacpp")
            self.assertEqual(res.text, "Offline backup reply from Termux llama.cpp!")
            self.assertEqual(len(res.attempts), 7)
            self.assertIn("http_429_rate_limit", res.attempts[0].reason)
            # Ensure secret key is redacted from logs/reason strings
            self.assertNotIn("secret_gem_key_999", res.attempts[0].reason)
            self.assertIn("***REDACTED***", res.attempts[0].reason)
            self.assertIn("timeout", res.attempts[1].reason)
            self.assertIn("http_402_quota_exhausted", res.attempts[2].reason)
            self.assertIn("http_503_server_error", res.attempts[3].reason)
            self.assertIn("network_error", res.attempts[4].reason)
            self.assertIn("http_401_auth_or_blocked", res.attempts[5].reason)

            # Second request skips cooled-down online providers cleanly & still hits local offline backup
            res2 = router.chat("Second call")
            self.assertTrue(res2.ok)
            self.assertEqual(res2.provider_id, "local_llamacpp")
            self.assertTrue(res2.attempts[0].reason.startswith("cooldown_"))

    def test_gemini_primary_succeeds_and_local_client_health(self) -> None:
        with MockProviderServer() as srv, tempfile.TemporaryDirectory() as tmp:
            base = f"http://127.0.0.1:{srv.port}"
            srv.behavior["/gemini"] = (
                200,
                {"candidates": [{"content": {"parts": [{"text": "Namaste Shriram boss!"}]}}]},
                0.0,
            )
            cfg_path = Path(tmp) / "providers.json"
            cfg_path.write_text(
                json.dumps(
                    {
                        "request_timeout_seconds": 3,
                        "providers": [
                            {"id": "google_ai_studio", "name": "Google AI Studio", "priority": 1, "type": "gemini", "model": "gemini-2.0-flash", "endpoint": f"{base}/gemini", "api_key_env": "GEMINI_API_KEY"},
                            {"id": "local_llamacpp", "name": "Local", "priority": 7, "type": "local", "requires_api_key": False, "endpoint": f"{base}/v1/chat/completions"},
                        ],
                    }
                ),
                encoding="utf-8",
            )
            router = FallbackRouter(
                config_path=cfg_path,
                env_path=Path(tmp) / "missing.env",
                log_path=None,
                env_override={"GEMINI_API_KEY": "valid-gem-key"},
            )
            res = router.chat("Say hi")
            self.assertTrue(res.ok)
            self.assertEqual(res.provider_id, "google_ai_studio")
            self.assertEqual(res.text, "Namaste Shriram boss!")
            self.assertEqual(srv.calls[0]["x_goog_key"], "valid-gem-key")

            client = LocalAiClient(base_url=base)
            ok, detail = client.health_check()
            self.assertTrue(ok)
            self.assertEqual(detail, "ok")
            self.assertEqual(client.list_models(), ["qwen2.5-1.5b-instruct-q4_k_m"])

            srv.behavior["/health"] = (503, {"status": "loading"}, 0.0)
            ok2, detail2 = client.health_check()
            self.assertFalse(ok2)
            self.assertEqual(detail2, "loading_model")

    def test_status_report_reads_active_gguf_symlink_and_falls_back(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tpath = Path(tmp)
            models_dir = tpath / "models"
            models_dir.mkdir()
            cfg_path = tpath / "providers.json"
            cfg_path.write_text(
                json.dumps(
                    {
                        "providers": [
                            {
                                "id": "local_llamacpp",
                                "name": "Local Offline Backup",
                                "priority": 7,
                                "type": "local",
                                "requires_api_key": False,
                                "model": "qwen2.5-1.5b-instruct-q4_k_m",
                                "endpoint": "http://127.0.0.1:9/v1/chat/completions",
                                "model_env": "LOCAL_LLM_MODEL",
                                "base_url_env": "LOCAL_LLM_URL",
                            }
                        ]
                    }
                ),
                encoding="utf-8",
            )
            router = FallbackRouter(
                config_path=cfg_path,
                env_path=tpath / "missing.env",
                log_path=None,
                env_override={"LOCAL_LLM_URL": "http://127.0.0.1:9", "LOCAL_LLM_MODEL": "qwen2.5-1.5b-instruct-q4_k_m"},
                models_dir=models_dir,
            )
            # Without active.gguf symlink -> falls back to env/config default
            self.assertEqual(router.status_report()[0]["model"], "qwen2.5-1.5b-instruct-q4_k_m")

            # With active.gguf symlink -> resolves real loaded model file name
            real_model = models_dir / "qwen2.5-0.5b-instruct-q4_k_m.gguf"
            real_model.write_bytes(b"gguf")
            os.symlink(real_model.name, models_dir / "active.gguf")
            self.assertEqual(router.status_report()[0]["model"], "qwen2.5-0.5b-instruct-q4_k_m")

            # Broken symlink -> falls back cleanly instead of raising
            os.unlink(models_dir / "active.gguf")
            os.symlink("missing-model.gguf", models_dir / "active.gguf")
            self.assertEqual(router.status_report()[0]["model"], "qwen2.5-1.5b-instruct-q4_k_m")


if __name__ == "__main__":
    unittest.main()
