#!/usr/bin/env python3
"""
Lightweight Python API Bridge for Shiv AI (CineCode-AI) GGUF models.
Connects to any free, account-less OpenAI-compatible Ollama endpoint
(local or via Cloudflare Quick Tunnel: trycloudflare.com).

Zero external dependencies: Python standard library only.
Safe for 4 GB RAM / 64 GB Storage Android Termux phones.
"""

from __future__ import annotations

import json
import os
import re
import sys
import urllib.error
import urllib.request
from dataclasses import dataclass
from typing import Any, Dict, List, Optional

DEFAULT_BASE_URL = "http://localhost:11434/v1"
DEFAULT_MODEL_NAME = "shiv-ai"
DEFAULT_SYSTEM_PROMPT = (
    "तुम शिव ए आई (Shiv AI / CineCode-AI) हो। तुम्हारे निर्माता और स्वामी श्री राम नाग (Shriram Nag) हैं। "
    "हमेशा शुद्ध, स्वाभाविक, अंक-मुक्त और नुक़्ता-मुक्त देवनागरी हिंदी, सटीक कोड और सही JSON टूल-कॉल में उत्तर दो।"
)
ALLOWED_TOOLS = {"read_file", "write_file", "edit_file", "run_test", "sanitize_devanagari_output"}


@dataclass
class ShivAIResponse:
    ok: bool
    text: str
    error: Optional[str] = None
    tool_call: Optional[Dict[str, Any]] = None
    plan_steps: Optional[List[Dict[str, Any]]] = None


def parse_tool_call(
    raw_text: str,
    extra_allowed_tools: Optional[set[str]] = None,
) -> tuple[Optional[Dict[str, Any]], Optional[List[Dict[str, Any]]]]:
    """
    Safely extract a valid JSON tool-call or multi-step plan from model output.
    Returns (single_tool_call, plan_steps). Never raises on plain Hindi chat.
    """
    if not raw_text:
        return None, None

    allowed = ALLOWED_TOOLS | (extra_allowed_tools or set())

    match = re.search(r"\{[\s\S]*\}", raw_text)
    if not match:
        return None, None

    try:
        obj = json.loads(match.group(0))
    except (json.JSONDecodeError, TypeError, ValueError):
        return None, None

    if not isinstance(obj, dict):
        return None, None

    # Multi-step agent format: {"plan": [...], "steps": [{"tool": ..., "arguments": ...}]}
    if isinstance(obj.get("steps"), list):
        valid_steps = [
            step for step in obj["steps"]
            if isinstance(step, dict)
            and step.get("tool") in allowed
            and isinstance(step.get("arguments", {}), dict)
        ]
        if valid_steps:
            return None, valid_steps

    # Single tool-call format: {"tool": "write_file", "arguments": {...}}
    tool_name = obj.get("tool")
    if isinstance(tool_name, str) and tool_name in allowed and isinstance(obj.get("arguments", {}), dict):
        return {"tool": tool_name, "arguments": obj.get("arguments", {})}, None

    return None, None


class ShivAIClient:
    def __init__(
        self,
        base_url: Optional[str] = None,
        model_name: Optional[str] = None,
        timeout: int = 60,
    ) -> None:
        raw_base = (base_url or os.environ.get("BASE_URL") or DEFAULT_BASE_URL).strip().rstrip("/")
        # If user provides tunnel root like https://abc.trycloudflare.com, append /v1 automatically
        if not raw_base.endswith("/v1"):
            raw_base = f"{raw_base}/v1"
        self.base_url = raw_base
        self.model_name = (model_name or os.environ.get("MODEL_NAME") or DEFAULT_MODEL_NAME).strip()
        self.timeout = timeout

    def chat(
        self,
        prompt: str,
        system_prompt: str = DEFAULT_SYSTEM_PROMPT,
        temperature: float = 0.6,
        top_p: float = 0.9,
        max_tokens: int = 300,
    ) -> ShivAIResponse:
        endpoint = f"{self.base_url}/chat/completions"
        payload = {
            "model": self.model_name,
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": prompt},
            ],
            "temperature": temperature,
            "top_p": top_p,
            "max_tokens": max_tokens,
        }
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        req = urllib.request.Request(
            endpoint,
            data=data,
            headers={"Content-Type": "application/json; charset=utf-8"},
            method="POST",
        )

        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                body = resp.read().decode("utf-8", errors="replace")
        except urllib.error.HTTPError as exc:
            return ShivAIResponse(
                ok=False,
                text="",
                error=f"सर्वर ने HTTP त्रुटि लौटाई ({exc.code})। कृपया जांचें कि मॉडल '{self.model_name}' Ollama में चल रहा है।",
            )
        except TimeoutError:
            return ShivAIResponse(
                ok=False,
                text="",
                error=f"सर्वर से उत्तर आने में समय सीमा समाप्त ({self.timeout} सेकंड)। कृपया अपना कंप्यूटर और टनल जांचें।",
            )
        except urllib.error.URLError as exc:
            return ShivAIResponse(
                ok=False,
                text="",
                error=f"सर्वर से कनेक्ट नहीं हो सका ({self.base_url}): {exc.reason}। कृपया सुनिश्चित करें कि Ollama और Cloudflare टनल चालू हैं।",
            )
        except Exception as exc:
            return ShivAIResponse(
                ok=False,
                text="",
                error=f"अप्रत्याशित नेटवर्क त्रुटि: {exc}",
            )

        try:
            parsed = json.loads(body)
            content = str(parsed["choices"][0]["message"]["content"]).strip()
        except (KeyError, IndexError, TypeError, json.JSONDecodeError):
            return ShivAIResponse(
                ok=False,
                text="",
                error="सर्वर से प्राप्त उत्तर मान्य JSON प्रारूप में नहीं था।",
            )

        tool_call, plan_steps = parse_tool_call(content)
        return ShivAIResponse(ok=True, text=content, tool_call=tool_call, plan_steps=plan_steps)


def run_cli_self_test() -> int:
    """Offline mock validation test (zero network or model required)."""
    sample_single = '{"tool": "write_file", "arguments": {"path": "MahaPauranik_Hook.txt", "content": "सत्ययुग और कलयुग का शांत रहस्य।"}}'
    sample_multi = (
        '{"plan": ["पढ़ें", "सुधारें", "जांचें"], "steps": ['
        '{"tool": "read_file", "arguments": {"path": "app.py"}},'
        '{"tool": "edit_file", "arguments": {"path": "app.py", "target": "a", "replacement": "b"}},'
        '{"tool": "run_test", "arguments": {"target": "app.py", "check": "ast"}}'
        ']}'
    )
    sample_chat = "मेरा नाम शिव ए आई है। मुझे श्री राम नाग ने बनाया और ट्रेन किया है।"
    sample_bad_json = "यह सामान्य संदेश है {टूटा हुआ json"
    sample_disallowed = '{"tool": "delete_everything", "arguments": {}}'

    t1, p1 = parse_tool_call(sample_single)
    assert t1 is not None and t1["tool"] == "write_file" and p1 is None

    t2, p2 = parse_tool_call(sample_multi)
    assert t2 is None and p2 is not None and len(p2) == 3

    t3, p3 = parse_tool_call(sample_chat)
    assert t3 is None and p3 is None

    t4, p4 = parse_tool_call(sample_bad_json)
    assert t4 is None and p4 is None

    t5, p5 = parse_tool_call(sample_disallowed)
    assert t5 is None and p5 is None

    # Verify friendly Hindi error when local server is not running
    offline_client = ShivAIClient(base_url="http://127.0.0.1:1/v1", timeout=2)
    err_resp = offline_client.chat("नमस्ते")
    assert not err_resp.ok and err_resp.error and "कनेक्ट" in err_resp.error

    print("PASS: single tool_call parsed ->", t1["tool"])
    print("PASS: multi-step plan parsed ->", [s["tool"] for s in p2])
    print("PASS: plain Hindi chat, broken JSON, & disallowed tool safely handled")
    print("PASS: offline error message ->", err_resp.error)
    return 0


def main() -> int:
    if "--self-test" in sys.argv:
        return run_cli_self_test()

    client = ShivAIClient()
    print(f"Shiv AI API Bridge तैयार है | BASE_URL={client.base_url} | MODEL={client.model_name}")

    prompt = " ".join(arg for arg in sys.argv[1:] if not arg.startswith("--")).strip()
    if not prompt:
        prompt = "तुम्हारा नाम क्या है और तुम्हें किसने बनाया है?"

    print(f"\nप्रश्न: {prompt}\nउत्तर का इंतज़ार...")
    res = client.chat(prompt)
    if not res.ok:
        print(f"त्रुटि: {res.error}")
        return 1

    print(f"\nShiv AI उत्तर:\n{res.text}")
    if res.tool_call:
        print(f"\nपार्स किया गया टूल-कॉल: {json.dumps(res.tool_call, ensure_ascii=False, indent=2)}")
    elif res.plan_steps:
        print(f"\nपार्स किए गए मल्टी-स्टेप कार्य ({len(res.plan_steps)}): {json.dumps(res.plan_steps, ensure_ascii=False, indent=2)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
