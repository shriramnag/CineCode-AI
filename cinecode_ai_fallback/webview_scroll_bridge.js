/* CineCode-AI Lightweight Android WebView Scroll & Readability Bridge
 * Zero external libraries — inject via WebView.evaluateJavascript(...)
 * Supports hands-free Hindi/Hinglish/English voice commands + Speech/TTS callbacks.
 */
(function () {
  "use strict";

  if (window.__cinecodeWebBridge) return;

  var scrollTimer = null;

  function stop() {
    if (scrollTimer !== null) {
      window.clearInterval(scrollTimer);
      scrollTimer = null;
    }
    if (window.speechSynthesis && typeof window.speechSynthesis.cancel === "function") {
      try {
        window.speechSynthesis.cancel();
      } catch (_err) {}
    }
    return { ok: true, action: "stop" };
  }

  function scrollByPx(dy) {
    var delta = Number(dy);
    if (!Number.isFinite(delta)) delta = 520;
    window.scrollBy({ top: delta, left: 0, behavior: "smooth" });
    return { ok: true, action: delta >= 0 ? "scroll_down" : "scroll_up", scrollY: window.scrollY || 0 };
  }

  function scrollTop() {
    stop();
    window.scrollTo({ top: 0, left: 0, behavior: "smooth" });
    return { ok: true, action: "scroll_top" };
  }

  function scrollBottom() {
    stop();
    var target = Math.max(
      document.body ? document.body.scrollHeight : 0,
      document.documentElement ? document.documentElement.scrollHeight : 0
    );
    window.scrollTo({ top: target, left: 0, behavior: "smooth" });
    return { ok: true, action: "scroll_bottom" };
  }

  function startAutoScroll(stepPx, intervalMs) {
    stop();
    var step = Number(stepPx);
    var interval = Number(intervalMs);
    if (!Number.isFinite(step) || step === 0) step = 140;
    if (!Number.isFinite(interval) || interval < 150) interval = 650;

    scrollTimer = window.setInterval(function () {
      var docHeight = Math.max(
        document.body ? document.body.scrollHeight : 0,
        document.documentElement ? document.documentElement.scrollHeight : 0
      );
      if ((window.scrollY || 0) + window.innerHeight >= docHeight - 4) {
        stop();
        return;
      }
      window.scrollBy({ top: step, left: 0, behavior: "smooth" });
    }, interval);
    return { ok: true, action: "auto_scroll_start", stepPx: step, intervalMs: interval };
  }

  function extractReadableText(maxChars) {
    var limit = Number(maxChars);
    if (!Number.isFinite(limit) || limit < 100) limit = 4000;

    var clone = (document.querySelector("article, main") || document.body).cloneNode(true);
    var junk = clone.querySelectorAll(
      "script, style, noscript, svg, iframe, nav, footer, aside, form, .ad, .ads, .cookie, .banner, .popup"
    );
    for (var i = 0; i < junk.length; i++) {
      if (junk[i].parentNode) junk[i].parentNode.removeChild(junk[i]);
    }
    var rawText = (clone.innerText || clone.textContent || "").replace(/\s+/g, " ").trim();
    var text = rawText.slice(0, limit);
    var result = {
      ok: true,
      url: String(window.location.href || ""),
      title: String(document.title || ""),
      text: text,
      truncated: rawText.length > limit
    };
    if (window.CineCodeVoiceBridge && typeof window.CineCodeVoiceBridge.onPageText === "function") {
      try {
        window.CineCodeVoiceBridge.onPageText(JSON.stringify(result));
      } catch (_err) {}
    }
    return result;
  }

  function handleVoiceCommand(transcript) {
    var lower = String(transcript || "").trim().toLowerCase();
    if (lower.indexOf("sabse neeche") !== -1 || lower.indexOf("सबसे नीचे") !== -1 || lower.indexOf("bottom") !== -1) {
      return scrollBottom();
    }
    if (lower.indexOf("sabse upar") !== -1 || lower.indexOf("सबसे ऊपर") !== -1 || lower.indexOf("top") !== -1) {
      return scrollTop();
    }
    if (lower.indexOf("auto scroll") !== -1 || lower.indexOf("ऑटो स्क्रॉल") !== -1) {
      return startAutoScroll(140, 650);
    }
    if (lower.indexOf("neeche") !== -1 || lower.indexOf("niche") !== -1 || lower.indexOf("नीचे") !== -1 || lower.indexOf("down") !== -1) {
      return scrollByPx(520);
    }
    if (lower.indexOf("upar") !== -1 || lower.indexOf("ऊपर") !== -1 || lower.indexOf("up") !== -1) {
      return scrollByPx(-520);
    }
    if (lower.indexOf("ruko") !== -1 || lower.indexOf("stop") !== -1 || lower.indexOf("रुको") !== -1 || lower.indexOf("बंद") !== -1) {
      return stop();
    }
    if (lower.indexOf("padh") !== -1 || lower.indexOf("read aloud") !== -1 || lower.indexOf("पढ़") !== -1 || lower.indexOf("सुनाओ") !== -1) {
      return extractReadableText(4000);
    }
    return { ok: false, action: "unknown", raw: String(transcript || "") };
  }

  window.__cinecodeWebBridge = {
    scrollBy: scrollByPx,
    scrollTop: scrollTop,
    scrollBottom: scrollBottom,
    startAutoScroll: startAutoScroll,
    stop: stop,
    extractReadableText: extractReadableText,
    handleVoiceCommand: handleVoiceCommand
  };
})();
