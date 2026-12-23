"""Lightweight local settings UI (`http://127.0.0.1:8090`) for CineCode-AI Offline Suite.

Pure Python stdlib (zero extra packages). Provides:
1. Force Offline Mode toggle + live status badge (`● Offline: Qwen 0.5B` / `● Online: Groq`)
2. Secure copy-paste fields for the 6 free API keys saved atomically (`0600`) to `.env`
3. CSRF protection on all POST endpoints and masked secret display on GET endpoints
"""

from __future__ import annotations

import argparse
import html
import json
import secrets
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any, Callable

try:
    from .env_key_manager import (
        ALLOWED_API_KEYS,
        DEFAULT_ENV_PATH,
        get_masked_key_status,
        update_env_keys,
    )
    from .smart_ai_orchestrator import (
        DEFAULT_CONFIG_PATH,
        DEFAULT_MODE_STATE_PATH,
        DEFAULT_START_SCRIPT,
        DEFAULT_STOP_SCRIPT,
        SmartAiOrchestrator,
    )
except ImportError:
    from env_key_manager import (
        ALLOWED_API_KEYS,
        DEFAULT_ENV_PATH,
        get_masked_key_status,
        update_env_keys,
    )
    from smart_ai_orchestrator import (
        DEFAULT_CONFIG_PATH,
        DEFAULT_MODE_STATE_PATH,
        DEFAULT_START_SCRIPT,
        DEFAULT_STOP_SCRIPT,
        SmartAiOrchestrator,
    )


def _render_html(csrf_token: str) -> str:
    safe_csrf = html.escape(csrf_token, quote=True)
    rows_html = "\n".join(
        f"""
        <div class="field">
          <div class="row-top">
            <label for="k_{html.escape(k)}">{html.escape(label)}</label>
            <span class="chip" id="st_{html.escape(k)}">Not set</span>
          </div>
          <div class="input-wrap">
            <input type="password" id="k_{html.escape(k)}" data-key="{html.escape(k)}"
                   autocomplete="off" spellcheck="false" placeholder="{html.escape(k)} यहाँ पेस्ट करें" />
            <button type="button" class="ghost" onclick="toggleEye('k_{html.escape(k)}', this)">देखें</button>
          </div>
        </div>"""
        for k, label in ALLOWED_API_KEYS
    )
    return f"""<!doctype html>
<html lang="hi">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<meta name="csrf-token" content="{safe_csrf}" />
<title>CineCode-AI ऑफ़लाइन व API सेटिंग्स</title>
<style>
  :root {{ --bg:#0f1115; --card:#171a21; --line:#282e3b; --fg:#e8edf5; --muted:#95a1b5; --ok:#22c55e; --off:#f59e0b; --btn:#3b82f6; }}
  * {{ box-sizing:border-box; }}
  body {{ margin:0; padding:16px; background:var(--bg); color:var(--fg); font-family:system-ui,-apple-system,sans-serif; }}
  .wrap {{ max-width:620px; margin:0 auto; display:flex; flex-direction:column; gap:14px; }}
  .card {{ background:var(--card); border:1px solid var(--line); border-radius:14px; padding:16px; }}
  h1 {{ margin:0 0 6px; font-size:20px; }}
  h2 {{ margin:0 0 10px; font-size:16px; }}
  p {{ margin:0; color:var(--muted); font-size:13px; line-height:1.45; }}
  .badge {{ display:inline-block; padding:6px 12px; border-radius:999px; font-weight:600; font-size:14px; border:1px solid var(--line); background:#11151d; }}
  .badge.on {{ color:var(--ok); border-color:rgba(34,197,94,.45); }}
  .badge.off {{ color:var(--off); border-color:rgba(245,158,11,.45); }}
  .mode-row {{ display:flex; align-items:center; justify-content:space-between; gap:12px; margin-top:12px; flex-wrap:wrap; }}
  .field {{ margin-top:12px; }}
  .row-top {{ display:flex; justify-content:space-between; align-items:center; margin-bottom:4px; gap:8px; }}
  label {{ font-size:13px; font-weight:600; }}
  .chip {{ font-size:11px; color:var(--muted); }}
  .input-wrap {{ display:flex; gap:8px; }}
  input {{ flex:1; min-width:0; background:#0d1016; color:var(--fg); border:1px solid var(--line); border-radius:10px; padding:10px 12px; font-size:14px; }}
  button {{ border:0; border-radius:10px; padding:10px 14px; font-weight:600; font-size:14px; cursor:pointer; background:var(--btn); color:#fff; }}
  button.ghost {{ background:#222836; color:var(--fg); padding:10px 12px; }}
  button.offbtn {{ background:var(--off); color:#111; }}
  button.onbtn {{ background:var(--ok); color:#0b140e; }}
  button:disabled {{ opacity:.6; cursor:not-allowed; }}
  .msg {{ margin-top:10px; font-size:13px; color:var(--ok); min-height:18px; }}
  .msg.err {{ color:#f87171; }}
</style>
</head>
<body>
<div class="wrap">
  <div class="card">
    <h1>CineCode-AI ऑफ़लाइन व API सेटिंग्स</h1>
    <p>Force Offline टॉगल और 6 फ़्री API कुंजियाँ (सीधे <code>cinecode_ai_fallback/.env</code> में सुरक्षित सेव)।</p>
    <div class="mode-row">
      <span id="liveBadge" class="badge off">● लोड हो रहा है...</span>
      <button id="toggleBtn" type="button" onclick="toggleMode()">मोड बदलें</button>
    </div>
    <div id="modeMsg" class="msg"></div>
  </div>
  <div class="card">
    <h2>फ़्री API कुंजियाँ (.env)</h2>
    <p>खाली छोड़ी गई फ़ील्ड पुरानी कुंजी को सुरक्षित रखेगी।</p>
    {rows_html}
    <div class="mode-row" style="margin-top:16px">
      <button id="saveBtn" type="button" onclick="saveKeys()">Save (.env अपडेट करें)</button>
      <button type="button" class="ghost" onclick="refresh()">रिफ़्रेश</button>
    </div>
    <div id="saveMsg" class="msg"></div>
  </div>
</div>
<script>
const CSRF = document.querySelector('meta[name="csrf-token"]').content;
let currentForceOffline = false;
function toggleEye(id, btn) {{
  const el = document.getElementById(id);
  const show = el.type === 'password';
  el.type = show ? 'text' : 'password';
  btn.textContent = show ? 'छिपाएँ' : 'देखें';
}}
function applyStatus(data) {{
  currentForceOffline = !!data.force_offline;
  const badge = document.getElementById('liveBadge');
  badge.textContent = data.badge || (currentForceOffline ? '● Offline' : '● Online');
  badge.className = 'badge ' + ((data.badge || '').startsWith('● Online') ? 'on' : 'off');
  const tbtn = document.getElementById('toggleBtn');
  if (currentForceOffline) {{
    tbtn.textContent = 'Online मोड चालू करें (RAM खाली)';
    tbtn.className = 'onbtn';
  }} else {{
    tbtn.textContent = 'Force Offline ON करें';
    tbtn.className = 'offbtn';
  }}
  (data.keys || []).forEach(item => {{
    const chip = document.getElementById('st_' + item.key);
    if (chip) chip.textContent = item.configured ? ('सेव है: ' + item.masked) : 'सेट नहीं है';
  }});
}}
async function refresh() {{
  const r = await fetch('/api/status', {{ cache: 'no-store' }});
  const data = await r.json();
  applyStatus(data);
}}
async function toggleMode() {{
  const btn = document.getElementById('toggleBtn');
  const msg = document.getElementById('modeMsg');
  btn.disabled = true; msg.className = 'msg'; msg.textContent = 'मोड बदल रहा है...';
  try {{
    const r = await fetch('/api/mode', {{
      method: 'POST',
      headers: {{ 'Content-Type': 'application/json', 'X-CSRF-Token': CSRF }},
      body: JSON.stringify({{ force_offline: !currentForceOffline }})
    }});
    const data = await r.json();
    if (!r.ok) throw new Error(data.error || 'Error');
    applyStatus(data);
    msg.textContent = data.force_offline ? 'Force Offline ON — लोकल llama.cpp मोड।' : 'Online मोड ON — RAM खाली कर दी गई।';
  }} catch (e) {{
    msg.className = 'msg err'; msg.textContent = String(e);
  }} finally {{ btn.disabled = false; }}
}}
async function saveKeys() {{
  const btn = document.getElementById('saveBtn');
  const msg = document.getElementById('saveMsg');
  const updates = {{}};
  document.querySelectorAll('input[data-key]').forEach(el => {{
    if (el.value.trim() !== '') updates[el.dataset.key] = el.value.trim();
  }});
  if (Object.keys(updates).length === 0) {{
    msg.className = 'msg err'; msg.textContent = 'सेव करने के लिए कम से कम एक कुंजी पेस्ट करें।'; return;
  }}
  btn.disabled = true; msg.className = 'msg'; msg.textContent = 'सेव हो रहा है...';
  try {{
    const r = await fetch('/api/keys', {{
      method: 'POST',
      headers: {{ 'Content-Type': 'application/json', 'X-CSRF-Token': CSRF }},
      body: JSON.stringify({{ keys: updates, keep_existing_on_blank: true }})
    }});
    const data = await r.json();
    if (!r.ok) throw new Error(data.error || 'Error');
    document.querySelectorAll('input[data-key]').forEach(el => {{ el.value = ''; }});
    applyStatus(data);
    msg.textContent = 'कुंजियाँ सुरक्षित रूप से .env (0600) में सेव हो गईं!';
  }} catch (e) {{
    msg.className = 'msg err'; msg.textContent = String(e);
  }} finally {{ btn.disabled = false; }}
}}
refresh();
</script>
</body>
</html>"""


def create_settings_server(
    host: str = "127.0.0.1",
    port: int = 8090,
    *,
    config_path: Path = DEFAULT_CONFIG_PATH,
    env_path: Path = DEFAULT_ENV_PATH,
    mode_state_path: Path = DEFAULT_MODE_STATE_PATH,
    start_script: Path = DEFAULT_START_SCRIPT,
    stop_script: Path = DEFAULT_STOP_SCRIPT,
    manage_server: bool = True,
    csrf_token: str | None = None,
    online_checker: Callable[[], bool] | None = None,
    server_runner: Callable[[Path], tuple[bool, str]] | None = None,
) -> tuple[ThreadingHTTPServer, str]:
    token = csrf_token or secrets.token_urlsafe(24)

    def _build_status() -> dict[str, Any]:
        with SmartAiOrchestrator(
            config_path=config_path,
            env_path=env_path,
            log_path=None,
            mode_state_path=mode_state_path,
            start_script=start_script,
            stop_script=stop_script,
            online_checker=online_checker,
            server_runner=server_runner,
        ) as orch:
            payload = orch.get_status_payload()
        payload["keys"] = get_masked_key_status(env_path)
        return payload

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, fmt: str, *args: object) -> None:
            return

        def _send_json(self, code: int, obj: dict[str, Any]) -> None:
            raw = json.dumps(obj, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)

        def _check_csrf(self) -> bool:
            got = self.headers.get("X-CSRF-Token", "")
            return bool(got) and secrets.compare_digest(got, token)

        def _read_json(self) -> dict[str, Any]:
            length = int(self.headers.get("Content-Length", "0") or 0)
            if length > 64 * 1024:
                raise ValueError("Payload too large")
            raw = self.rfile.read(length).decode("utf-8", errors="replace") if length else "{}"
            data = json.loads(raw)
            if not isinstance(data, dict):
                raise ValueError("Expected JSON object")
            return data

        def do_GET(self) -> None:  # noqa: N802
            if self.path in ("/", "/index.html"):
                raw = _render_html(token).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Cache-Control", "no-store")
                self.send_header("X-Content-Type-Options", "nosniff")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)
                return
            if self.path == "/api/status":
                self._send_json(200, _build_status())
                return
            self._send_json(404, {"ok": False, "error": "not_found"})

        def do_POST(self) -> None:  # noqa: N802
            if not self._check_csrf():
                self._send_json(403, {"ok": False, "error": "invalid_csrf_token"})
                return
            try:
                body = self._read_json()
            except (ValueError, json.JSONDecodeError) as exc:
                self._send_json(400, {"ok": False, "error": str(exc)})
                return

            if self.path == "/api/mode":
                force_offline = bool(body.get("force_offline", False))
                with SmartAiOrchestrator(
                    config_path=config_path,
                    env_path=env_path,
                    log_path=None,
                    mode_state_path=mode_state_path,
                    start_script=start_script,
                    stop_script=stop_script,
                    online_checker=online_checker,
                    server_runner=server_runner,
                ) as orch:
                    payload = orch.set_force_offline(force_offline, manage_server=manage_server)
                payload["keys"] = get_masked_key_status(env_path)
                self._send_json(200 if payload.get("ok", True) else 500, payload)
                return

            if self.path == "/api/keys":
                keys_obj = body.get("keys")
                if not isinstance(keys_obj, dict):
                    self._send_json(400, {"ok": False, "error": "keys must be an object"})
                    return
                try:
                    update_env_keys(
                        keys_obj,
                        env_path=env_path,
                        keep_existing_on_blank=bool(body.get("keep_existing_on_blank", True)),
                    )
                except ValueError as exc:
                    self._send_json(400, {"ok": False, "error": str(exc)})
                    return
                payload = _build_status()
                payload["ok"] = True
                self._send_json(200, payload)
                return

            self._send_json(404, {"ok": False, "error": "not_found"})

    server = ThreadingHTTPServer((host, port), Handler)
    return server, token


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Local Settings UI (Force Offline + .env API Keys)")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8090)
    args = parser.parse_args()

    if args.host not in ("127.0.0.1", "localhost"):
        raise SystemExit("Refusing to bind settings UI to a non-loopback address")

    server, _ = create_settings_server(host=args.host, port=args.port)
    print(f"CineCode-AI Settings UI listening at http://{args.host}:{args.port}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
