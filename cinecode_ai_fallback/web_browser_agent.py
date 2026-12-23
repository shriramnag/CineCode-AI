"""Lightweight online web browsing, readability extraction & voice-scroll controller.

Zero Chromium bloat — uses pure Python stdlib HTTP fetching + HTMLParser readability
cleaning for 4GB RAM Android/Termux devices, plus pairs seamlessly with
`webview_scroll_bridge.js` inside Android WebView for visual scrolling & TTS.
"""

from __future__ import annotations

import argparse
import html
import ipaddress
import json
import re
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from html.parser import HTMLParser
from typing import Any

try:
    from .offline_memory import OfflineMemory
except ImportError:
    from offline_memory import OfflineMemory

MAX_RESPONSE_BYTES = 2 * 1024 * 1024  # 2 MB cap keeps 4GB RAM phones safe
SKIP_TAGS = {"script", "style", "noscript", "svg", "iframe", "nav", "footer", "aside", "form"}
BLOCK_TAGS = {"p", "div", "article", "section", "br", "li", "h1", "h2", "h3", "h4", "blockquote", "tr"}
NOISE_ATTR_RE = re.compile(r"\b(ad|ads|advert|banner|cookie|consent|popup|modal|sidebar|newsletter|promo)\b", re.I)


@dataclass(frozen=True)
class ExtractedPage:
    url: str
    title: str
    text: str
    headings: list[str] = field(default_factory=list)
    links: list[str] = field(default_factory=list)
    tts_chunks: list[str] = field(default_factory=list)
    truncated: bool = False


class _ReadableHtmlParser(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self._skip_depth = 0
        self._in_title = False
        self._in_heading = False
        self.title_parts: list[str] = []
        self.text_parts: list[str] = []
        self.headings: list[str] = []
        self._heading_buf: list[str] = []
        self.links: list[str] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        t = tag.lower()
        attr_map = {k.lower(): (v or "") for k, v in attrs}
        cls_id = f"{attr_map.get('class', '')} {attr_map.get('id', '')}"
        if t in SKIP_TAGS or (t in ("div", "section") and NOISE_ATTR_RE.search(cls_id)):
            self._skip_depth += 1
            return
        if self._skip_depth > 0:
            if t in ("div", "section", "aside", "nav", "footer"):
                self._skip_depth += 1
            return
        if t == "title":
            self._in_title = True
        elif t in ("h1", "h2", "h3"):
            self._in_heading = True
            self._heading_buf = []
            self.text_parts.append("\n")
        elif t in BLOCK_TAGS:
            self.text_parts.append("\n")
        if t == "a":
            href = attr_map.get("href", "").strip()
            if href.startswith(("http://", "https://")) and len(self.links) < 40:
                self.links.append(href)

    def handle_endtag(self, tag: str) -> None:
        t = tag.lower()
        if self._skip_depth > 0:
            if t in SKIP_TAGS or t in ("div", "section"):
                self._skip_depth -= 1
            return
        if t == "title":
            self._in_title = False
        elif t in ("h1", "h2", "h3") and self._in_heading:
            self._in_heading = False
            heading = " ".join("".join(self._heading_buf).split())
            if heading:
                self.headings.append(heading)
            self.text_parts.append("\n")
        elif t in BLOCK_TAGS:
            self.text_parts.append("\n")

    def handle_data(self, data: str) -> None:
        if self._skip_depth > 0:
            return
        if self._in_title:
            self.title_parts.append(data)
            return
        if self._in_heading:
            self._heading_buf.append(data)
        self.text_parts.append(data)


def validate_url(url: str, *, allow_local: bool = False) -> str:
    clean = (url or "").strip()
    parsed = urllib.parse.urlparse(clean)
    if parsed.scheme not in ("http", "https") or not parsed.netloc:
        raise ValueError(f"Only http:// and https:// URLs are allowed (got {clean!r})")
    host = (parsed.hostname or "").lower()
    if not allow_local:
        if host in ("localhost", "127.0.0.1", "::1"):
            raise ValueError("Localhost URL blocked by default; pass allow_local=True only for local testing")
        try:
            ip = ipaddress.ip_address(host)
            if ip.is_private or ip.is_loopback or ip.is_link_local:
                raise ValueError(f"Private network host blocked: {host}")
        except ValueError as err:
            if "Private network" in str(err):
                raise
    return clean


def extract_readable_html(raw_html: str, url: str = "", max_chars: int = 12000) -> ExtractedPage:
    parser = _ReadableHtmlParser()
    parser.feed(raw_html)
    title = html.unescape(" ".join("".join(parser.title_parts).split()))
    raw_text = html.unescape("".join(parser.text_parts))
    lines = [" ".join(line.split()) for line in raw_text.splitlines()]
    clean_lines = [line for line in lines if line]
    full_text = "\n".join(clean_lines)
    truncated = len(full_text) > max_chars
    final_text = full_text[:max_chars].strip()
    return ExtractedPage(
        url=url,
        title=title or url,
        text=final_text,
        headings=parser.headings[:25],
        links=list(dict.fromkeys(parser.links))[:25],
        tts_chunks=chunk_for_tts(final_text, max_chars=260),
        truncated=truncated,
    )


def chunk_for_tts(text: str, max_chars: int = 260) -> list[str]:
    """Split extracted article into short Hindi/English sentence chunks for smooth TTS."""
    clean = " ".join((text or "").split())
    if not clean:
        return []
    sentences = re.split(r"(?<=[।.!?])\s+", clean)
    chunks: list[str] = []
    cur = ""
    for sent in sentences:
        if not sent:
            continue
        if len(cur) + len(sent) + 1 <= max_chars:
            cur = f"{cur} {sent}".strip()
        else:
            if cur:
                chunks.append(cur)
            if len(sent) <= max_chars:
                cur = sent
            else:
                for i in range(0, len(sent), max_chars):
                    chunks.append(sent[i : i + max_chars].strip())
                cur = ""
    if cur:
        chunks.append(cur)
    return chunks


def parse_voice_command(transcript: str) -> dict[str, Any]:
    """Parse Hindi (Devanagari), Hinglish, and English voice scroll/read commands."""
    raw = (transcript or "").strip()
    lower = raw.lower()

    if any(k in lower for k in ("sabse neeche", "सबसे नीचे", "scroll bottom", "go to bottom", "page end")):
        return {
            "action": "scroll_bottom",
            "js": "window.__cinecodeWebBridge && window.__cinecodeWebBridge.scrollBottom();",
            "speak_hint": "पेज के सबसे नीचे जा रहा हूँ।",
        }
    if any(k in lower for k in ("sabse upar", "सबसे ऊपर", "scroll top", "go to top", "page top")):
        return {
            "action": "scroll_top",
            "js": "window.__cinecodeWebBridge && window.__cinecodeWebBridge.scrollTop();",
            "speak_hint": "पेज के सबसे ऊपर जा रहा हूँ।",
        }
    if any(k in lower for k in ("auto scroll", "ऑटो स्क्रॉल", "apne aap neeche", "अपने आप नीचे")):
        return {
            "action": "auto_scroll_start",
            "step_px": 140,
            "interval_ms": 650,
            "js": "window.__cinecodeWebBridge && window.__cinecodeWebBridge.startAutoScroll(140, 650);",
            "speak_hint": "ऑटो स्क्रॉल शुरू कर दिया है।",
        }
    if any(k in lower for k in ("neeche", "niche", "नीचे", "scroll down", "down")):
        return {
            "action": "scroll_down",
            "amount_px": 520,
            "js": "window.__cinecodeWebBridge && window.__cinecodeWebBridge.scrollBy(520);",
            "speak_hint": "नीचे स्क्रॉल कर रहा हूँ।",
        }
    if any(k in lower for k in ("upar", "ऊपर", "scroll up", "up")):
        return {
            "action": "scroll_up",
            "amount_px": -520,
            "js": "window.__cinecodeWebBridge && window.__cinecodeWebBridge.scrollBy(-520);",
            "speak_hint": "ऊपर स्क्रॉल कर रहा हूँ।",
        }
    if any(k in lower for k in ("ruko", "stop", "pause", "रुको", "रोको", "बंद करो")):
        return {
            "action": "stop",
            "js": "window.__cinecodeWebBridge && window.__cinecodeWebBridge.stop();",
            "speak_hint": "रोक दिया गया है।",
        }
    if any(k in lower for k in ("padh kar sunao", "padhkar sunao", "read aloud", "पढ़ कर सुनाओ", "पढ़कर सुनाओ", "sunao", "सुनाओ")):
        return {
            "action": "read_aloud",
            "speak_lang": "hi-IN",
            "js": "window.__cinecodeWebBridge && window.__cinecodeWebBridge.extractReadableText(4000);",
            "speak_hint": "पेज की मुख्य जानकारी पढ़कर सुना रहा हूँ।",
        }
    if any(k in lower for k in ("save karo", "सेव करो", "yaad rakho", "याद रखो", "save summary")):
        return {
            "action": "save_to_memory",
            "js": "window.__cinecodeWebBridge && window.__cinecodeWebBridge.extractReadableText(4000);",
            "speak_hint": "इस पेज का सारांश ऑफ़लाइन मेमोरी में सहेज रहा हूँ।",
        }
    return {"action": "unknown", "raw": raw, "js": "", "speak_hint": ""}


class WebBrowserAgent:
    """Lightweight HTTP reader + readability extractor paired with Android WebView JS bridge."""

    def __init__(self, *, timeout_seconds: float = 15.0, allow_local: bool = False) -> None:
        self.timeout_seconds = timeout_seconds
        self.allow_local = allow_local

    def fetch_and_extract(
        self,
        url: str,
        *,
        max_chars: int = 12000,
        save_to_memory: bool = False,
        memory: OfflineMemory | None = None,
    ) -> dict[str, Any]:
        try:
            safe_url = validate_url(url, allow_local=self.allow_local)
            req = urllib.request.Request(
                safe_url,
                method="GET",
                headers={
                    "User-Agent": "Mozilla/5.0 (Linux; Android 14; Mobile) CineCode-AI-Reader/1.0",
                    "Accept": "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.5",
                },
            )
            with urllib.request.urlopen(req, timeout=self.timeout_seconds) as resp:
                raw_bytes = resp.read(MAX_RESPONSE_BYTES + 1)
                capped = len(raw_bytes) > MAX_RESPONSE_BYTES
                if capped:
                    raw_bytes = raw_bytes[:MAX_RESPONSE_BYTES]
                charset = resp.headers.get_content_charset() or "utf-8"
                decoded = raw_bytes.decode(charset, errors="replace")
                page = extract_readable_html(decoded, url=safe_url, max_chars=max_chars)
                saved_id = None
                if save_to_memory and memory is not None and page.text:
                    saved_id = memory.save_memory(
                        title=page.title[:100],
                        content=page.text[:3000],
                        category="web_summary",
                        tags=f"web,{urllib.parse.urlparse(safe_url).netloc}",
                    )
                return {
                    "ok": True,
                    "url": page.url,
                    "title": page.title,
                    "text": page.text,
                    "headings": page.headings,
                    "links": page.links,
                    "tts_chunks": page.tts_chunks,
                    "truncated": page.truncated or capped,
                    "saved_memory_id": saved_id,
                }
        except urllib.error.HTTPError as exc:
            try:
                return {"ok": False, "url": url, "error": f"HTTP {exc.code}: {exc.reason}"}
            finally:
                exc.close()
        except Exception as exc:
            return {"ok": False, "url": url, "error": str(exc)}


def main() -> int:
    parser = argparse.ArgumentParser(description="CineCode-AI Lightweight Web Reader & Voice Scroll Controller")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_fetch = sub.add_parser("fetch", help="Fetch URL and extract clean readable text")
    p_fetch.add_argument("url")
    p_fetch.add_argument("--save", action="store_true", help="Save extracted summary into SQLite OfflineMemory")
    p_fetch.add_argument("--allow-local", action="store_true")

    p_voice = sub.add_parser("voice", help="Parse Hindi/Hinglish/English voice scroll command")
    p_voice.add_argument("transcript")

    args = parser.parse_args()
    if args.cmd == "voice":
        print(json.dumps(parse_voice_command(args.transcript), indent=2, ensure_ascii=False))
        return 0

    agent = WebBrowserAgent(allow_local=args.allow_local)
    if args.save:
        with OfflineMemory() as mem:
            res = agent.fetch_and_extract(args.url, save_to_memory=True, memory=mem)
    else:
        res = agent.fetch_and_extract(args.url)
    print(json.dumps(res, indent=2, ensure_ascii=False))
    return 0 if res.get("ok") else 1


if __name__ == "__main__":
    raise SystemExit(main())
