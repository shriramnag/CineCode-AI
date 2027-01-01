#!/usr/bin/env python3
"""
Lightweight Desktop (PC) Controller for CineCode-AI / Shiv AI.
Shares SKILL.md, project_memory.json, and voice_router.py with the Android app core.
Uses Python standard library only (zero heavy dependencies, zero paid APIs).
"""

from __future__ import annotations

import ast
import json
import os
import re
import shutil
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parent.parent
SKILL_DIR = REPO_ROOT / "skills" / "all-in-one-agent"
UI_HTML = Path(__file__).resolve().parent / "ui" / "index.html"
MEMORY_FILE = SKILL_DIR / "project_memory.json"
SKILL_FILE = SKILL_DIR / "SKILL.md"

# Import shared lightweight helpers
if str(Path(__file__).resolve().parent) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parent))
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))
if str(SKILL_DIR) not in sys.path:
    sys.path.insert(0, str(SKILL_DIR))
if str(REPO_ROOT / "training") not in sys.path:
    sys.path.insert(0, str(REPO_ROOT / "training"))

from shiv_ai_client import ALLOWED_TOOLS, DEFAULT_SYSTEM_PROMPT, ShivAIClient, parse_tool_call  # noqa: E402
from mcp_bridge import (  # noqa: E402
    format_mcp_tools_for_prompt,
    list_registered_mcp_tools,
    resolve_mcp_tool,
    route_mcp_tool_call,
)
from voice_router import split_hindi_script  # noqa: E402


def load_memory() -> dict[str, Any]:
    if MEMORY_FILE.exists():
        return json.loads(MEMORY_FILE.read_text(encoding="utf-8"))
    return {"error": "project_memory.json not found"}


def get_system_status() -> dict[str, Any]:
    memory = load_memory()
    return {
        "agent": memory.get("identity", {}).get("agent_name", "Shiv AI / CineCode-AI"),
        "creator": memory.get("identity", {}).get("creator_hindi", "श्री राम नाग"),
        "branch": memory.get("safety_policy", {}).get("active_branch", "feature/all-in-one-super-agent"),
        "ffmpeg_available": shutil.which("ffmpeg") is not None,
        "skill_loaded": SKILL_FILE.exists(),
        "memory_loaded": MEMORY_FILE.exists(),
        "preferred_voice": memory.get("voice_preferences", {}).get("preferred_voice_name", "Shiv AI human realistic"),
        "model_providers": ["shiv-ai"],
        "default_model": os.environ.get("MODEL_NAME", "shiv-ai"),
        "default_base_url": os.environ.get("BASE_URL", "http://localhost:11434/v1"),
        "human_in_the_loop_required": True,
    }


def _resolve_safe_path(raw_path: str, workspace_root: Path) -> Path:
    root = workspace_root.resolve()
    target = (root / raw_path).resolve()
    target.relative_to(root)  # Raises ValueError on path traversal outside workspace
    return target


def execute_shiv_tool(
    tool_name: str,
    arguments: dict[str, Any],
    workspace_root: Path | None = None,
) -> dict[str, Any]:
    """Safely execute whitelisted tool calls from Shiv AI inside workspace_root only."""
    if tool_name not in ALLOWED_TOOLS:
        return {"ok": False, "tool": tool_name, "error": f"अस्वीकृत टूल: {tool_name}"}

    root = (workspace_root or REPO_ROOT).resolve()
    try:
        if tool_name == "sanitize_devanagari_output":
            return {"ok": True, "tool": tool_name, "result": sanitize_devanagari_output(str(arguments.get("text", "")))}

        rel_path = str(arguments.get("path") or arguments.get("file_path") or arguments.get("target") or "").strip()
        if not rel_path:
            return {"ok": False, "tool": tool_name, "error": "फ़ाइल का पाथ (path) खाली है।"}
        target = _resolve_safe_path(rel_path, root)

        if tool_name == "read_file":
            if not target.exists():
                return {"ok": False, "tool": tool_name, "error": f"फ़ाइल नहीं मिली: {rel_path}"}
            return {"ok": True, "tool": tool_name, "path": rel_path, "content": target.read_text(encoding="utf-8")}

        if tool_name == "write_file":
            content = str(arguments.get("content", ""))
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(content, encoding="utf-8")
            return {"ok": True, "tool": tool_name, "path": rel_path, "bytes": target.stat().st_size}

        if tool_name == "edit_file":
            if not target.exists():
                return {"ok": False, "tool": tool_name, "error": f"फ़ाइल नहीं मिली: {rel_path}"}
            src = target.read_text(encoding="utf-8")
            old_text = str(arguments.get("target", ""))
            new_text = str(arguments.get("replacement", ""))
            if not old_text or old_text not in src:
                return {"ok": False, "tool": tool_name, "error": "बदलने योग्य टेक्स्ट (target) फ़ाइल में नहीं मिला।"}
            target.write_text(src.replace(old_text, new_text, 1), encoding="utf-8")
            return {"ok": True, "tool": tool_name, "path": rel_path, "updated": True}

        if tool_name == "run_test":
            if not target.exists():
                return {"ok": False, "tool": tool_name, "error": f"टेस्ट फ़ाइल नहीं मिली: {rel_path}"}
            if target.suffix == ".py":
                ast.parse(target.read_text(encoding="utf-8"), filename=str(target))
                return {"ok": True, "tool": tool_name, "path": rel_path, "check": "ast_parse", "passed": True}
            if target.suffix == ".json":
                json.loads(target.read_text(encoding="utf-8"))
                return {"ok": True, "tool": tool_name, "path": rel_path, "check": "json_validate", "passed": True}
            return {"ok": True, "tool": tool_name, "path": rel_path, "check": "exists", "passed": True}
    except ValueError:
        return {"ok": False, "tool": tool_name, "error": "सुरक्षा रोक: वर्कस्पेस के बाहर की फ़ाइल तक पहुँच की अनुमति नहीं है।"}
    except Exception as exc:
        return {"ok": False, "tool": tool_name, "error": str(exc)}

    return {"ok": False, "tool": tool_name, "error": "अज्ञात टूल त्रुटि"}


def handle_shiv_agent_chat(
    prompt: str,
    base_url: str | None = None,
    model_name: str = "shiv-ai",
    execute_tools: bool = False,
    workspace_root: Path | None = None,
    client: ShivAIClient | None = None,
    include_mcp_tools: bool = True,
    mcp_root: Path | None = None,
    mcp_dispatcher: Any = None,
) -> dict[str, Any]:
    """
    Main Shiv AI agent entrypoint with optional MCP tool bridge:
    - Connects through shiv_ai_client.py (default model 'shiv-ai', BASE_URL http://localhost:11434/v1)
    - Includes registered MCP tools in system prompt when available (gracefully degrades if offline)
    - Routes local built-in tools to execute_shiv_tool() (with path-traversal protection intact)
    - Routes registered MCP tools to route_mcp_tool_call(); blocks unknown/unauthorized tool names
    - Returns plain Hindi text directly for regular chat
    """
    mcp_tools = list_registered_mcp_tools(mcp_root=mcp_root) if include_mcp_tools else []
    extra_names = {t["full_name"] for t in mcp_tools} | {t["name"] for t in mcp_tools}

    sys_prompt = DEFAULT_SYSTEM_PROMPT
    mcp_prompt_block = format_mcp_tools_for_prompt(mcp_tools)
    if mcp_prompt_block:
        sys_prompt = f"{sys_prompt}\n\n{mcp_prompt_block}"

    ai = client or ShivAIClient(base_url=base_url, model_name=model_name)
    try:
        res = ai.chat(prompt, system_prompt=sys_prompt)
    except TypeError:
        # Backward compatibility for simple mock clients accepting only chat(prompt)
        res = ai.chat(prompt)

    if not res.ok:
        return {"ok": False, "model": model_name, "error": res.error}

    # Re-parse with authorized MCP tool names included (keeps plain Hindi chat untouched)
    tc, ps = parse_tool_call(res.text, extra_allowed_tools=extra_names)

    out: dict[str, Any] = {
        "ok": True,
        "model": ai.model_name,
        "base_url": ai.base_url,
        "text": res.text,
        "mcp_tools_loaded": len(mcp_tools),
        "tool_call": tc,
        "plan_steps": ps,
        "tool_results": [],
    }

    def _dispatch_one(name: str, args: dict[str, Any]) -> dict[str, Any]:
        if name in ALLOWED_TOOLS:
            return execute_shiv_tool(name, args, workspace_root)
        if resolve_mcp_tool(name, mcp_tools) is not None:
            return route_mcp_tool_call(name, args, mcp_tools, mcp_dispatcher=mcp_dispatcher)
        return {"ok": False, "tool": name, "error": f"सुरक्षा रोक: अज्ञात या अनधिकृत टूल '{name}' अस्वीकार किया गया।"}

    if execute_tools:
        if tc:
            out["tool_results"].append(_dispatch_one(tc["tool"], tc.get("arguments", {})))
        elif ps:
            for step in ps:
                out["tool_results"].append(_dispatch_one(step["tool"], step.get("arguments", {})))
    return out


CJK_AND_FOREIGN_RE = re.compile(
    r"[\u4e00-\u9fff\u3400-\u4dbf\u3040-\u30ff\uac00-\ud7af\u0600-\u06ff]+"
)


def sanitize_devanagari_output(raw_text: str) -> dict[str, Any]:
    """
    Lightweight post-process Devanagari filter for model outputs.
    - Removes leftover Chinese/CJK/Japanese/Korean/Arabic characters
    - Removes foreign loanword nuqta (keeps natural Hindi ड़/ढ़)
    - Converts remaining digits (0-9 / ०-९) to pure Hindi words
    """
    removed_foreign = CJK_AND_FOREIGN_RE.findall(raw_text)
    text = CJK_AND_FOREIGN_RE.sub("", raw_text)

    try:
        from dataset_builder import replace_digits_with_hindi_words, strip_nuqta

        text = replace_digits_with_hindi_words(strip_nuqta(text))
    except Exception:
        text = re.sub(r"\s+", " ", text).strip()

    text = re.sub(r"\s+([।,.?!])", r"\1", text)
    text = re.sub(r"\s+", " ", text).strip()
    return {
        "cleaned_text": text,
        "removed_foreign_count": sum(len(x) for x in removed_foreign),
        "remaining_digits": len(re.findall(r"[0-9०-९]", text)),
    }


def clean_and_chunk_script(raw_text: str, max_chunk_chars: int = 380) -> dict[str, Any]:
    memory = load_memory()
    fixes = memory.get("tts_pronunciation_fixes", {})
    text = raw_text
    for bad, good in fixes.items():
        text = text.replace(bad, good)
    # Try reusing training/dataset_builder.py digit converter if present
    try:
        from dataset_builder import replace_digits_with_hindi_words, strip_markdown

        text = replace_digits_with_hindi_words(strip_markdown(text))
    except Exception:
        pass
    chunks = split_hindi_script(text, max_chunk_chars=max_chunk_chars)
    return {
        "cleaned_text": text,
        "chunk_count": len(chunks),
        "chunks": chunks,
    }


class DesktopControllerHandler(BaseHTTPRequestHandler):
    def _send_json(self, payload: dict[str, Any], status: int = 200) -> None:
        raw = json.dumps(payload, ensure_ascii=False, indent=2).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self) -> None:  # noqa: N802
        if self.path == "/" or self.path == "/index.html":
            html = UI_HTML.read_text(encoding="utf-8").encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(html)))
            self.end_headers()
            self.wfile.write(html)
        elif self.path == "/api/status":
            self._send_json(get_system_status())
        elif self.path == "/api/memory":
            self._send_json(load_memory())
        else:
            self._send_json({"error": "Not Found"}, status=404)

    def do_POST(self) -> None:  # noqa: N802
        if self.path == "/api/clean":
            length = int(self.headers.get("Content-Length", "0"))
            body = json.loads(self.rfile.read(length).decode("utf-8") or "{}")
            result = clean_and_chunk_script(
                body.get("text", ""),
                max_chunk_chars=int(body.get("max_chunk_chars", 380)),
            )
            self._send_json(result)
        elif self.path == "/api/sanitize":
            length = int(self.headers.get("Content-Length", "0"))
            body = json.loads(self.rfile.read(length).decode("utf-8") or "{}")
            self._send_json(sanitize_devanagari_output(body.get("text", "")))
        elif self.path == "/api/chat":
            length = int(self.headers.get("Content-Length", "0"))
            body = json.loads(self.rfile.read(length).decode("utf-8") or "{}")
            self._send_json(
                handle_shiv_agent_chat(
                    prompt=str(body.get("prompt", "")),
                    base_url=body.get("base_url"),
                    model_name=str(body.get("model", "shiv-ai")),
                    execute_tools=bool(body.get("execute_tools", False)),
                )
            )
        else:
            self._send_json({"error": "Not Found"}, status=404)

    def log_message(self, format: str, *args: Any) -> None:  # noqa: A002
        return


def main(host: str = "127.0.0.1", port: int = 8787) -> None:
    server = HTTPServer((host, port), DesktopControllerHandler)
    print(f"Shiv AI / CineCode-AI Desktop Controller running at http://{host}:{port}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nStopped cleanly.")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
