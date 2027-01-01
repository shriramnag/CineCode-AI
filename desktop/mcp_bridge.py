#!/usr/bin/env python3
"""
Lightweight MCP Tool Registry & Safe Router for Shiv AI / CineCode-AI.
Reads already-registered MCP tool schemas from local MCP directory without
launching any server, downloading any model, or crashing if MCP is offline.
"""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional

DEFAULT_MCP_ROOT = Path.home() / ".gemini" / "antigravity-cli" / "mcp"


def list_registered_mcp_tools(
    mcp_root: Optional[Path] = None,
    max_tools: int = 30,
) -> List[Dict[str, Any]]:
    """Safely inspect registered MCP tool JSON schemas and return compact metadata."""
    root = mcp_root or DEFAULT_MCP_ROOT
    if not root.exists() or not root.is_dir():
        return []

    tools: List[Dict[str, Any]] = []
    for server_dir in sorted(p for p in root.iterdir() if p.is_dir()):
        server_name = server_dir.name
        for schema_file in sorted(server_dir.glob("*.json")):
            if len(tools) >= max_tools:
                return tools
            try:
                data = json.loads(schema_file.read_text(encoding="utf-8"))
                name = str(data.get("name") or schema_file.stem).strip()
                if not name:
                    continue
                params = data.get("parameters", {})
                required = params.get("required", []) if isinstance(params, dict) else []
                desc = str(data.get("description", "")).strip().splitlines()[0][:120]
                tools.append(
                    {
                        "server": server_name,
                        "name": name,
                        "full_name": f"{server_name}:{name}",
                        "description": desc,
                        "required_params": list(required) if isinstance(required, list) else [],
                    }
                )
            except Exception:
                # Skip unreadable/malformed schema cleanly
                continue
    return tools


def format_mcp_tools_for_prompt(tools: List[Dict[str, Any]]) -> str:
    """Format registered MCP tools concisely for Shiv AI system prompt."""
    if not tools:
        return ""
    lines = ["उपलब्ध MCP टूल्स (केवल इन्हीं नामों से JSON टूल-कॉल भेजें):"]
    for t in tools:
        req = ", ".join(t.get("required_params", [])) or "कोई अनिवार्य पैरामीटर नहीं"
        lines.append(f"- {t['full_name']} (पैरामीटर: {req})")
    return "\n".join(lines)


def resolve_mcp_tool(
    tool_name: str,
    registered_tools: List[Dict[str, Any]],
) -> Optional[Dict[str, Any]]:
    """Find a registered MCP tool by exact full_name ('server:tool') or tool name."""
    for t in registered_tools:
        if tool_name == t["full_name"] or tool_name == t["name"]:
            return t
    return None


def route_mcp_tool_call(
    tool_name: str,
    arguments: Dict[str, Any],
    registered_tools: List[Dict[str, Any]],
    mcp_dispatcher: Optional[Callable[[str, str, Dict[str, Any]], Dict[str, Any]]] = None,
) -> Dict[str, Any]:
    """Safely route a validated JSON tool-call to an authorized MCP tool handler."""
    match = resolve_mcp_tool(tool_name, registered_tools)
    if match is None:
        return {
            "ok": False,
            "tool": tool_name,
            "error": f"सुरक्षा रोक: अज्ञात या अनधिकृत MCP टूल '{tool_name}' अस्वीकार किया गया।",
        }

    if mcp_dispatcher is None:
        return {
            "ok": False,
            "server": match["server"],
            "tool": match["name"],
            "error": "MCP सर्वर अभी चालू/उपलब्ध नहीं है।",
        }

    try:
        result = mcp_dispatcher(match["server"], match["name"], arguments)
        return {
            "ok": True,
            "server": match["server"],
            "tool": match["name"],
            "result": result,
        }
    except Exception as exc:
        return {
            "ok": False,
            "server": match["server"],
            "tool": match["name"],
            "error": f"MCP टूल चलाने में त्रुटि: {exc}",
        }
