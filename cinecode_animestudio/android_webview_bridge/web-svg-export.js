/* CineCode-AI Browser/WebView SVG -> Canvas PNG/WebM Exporter (Zero Native Binary Dependency) */
(function (global) {
  "use strict";

  function findStageSvg(selector) {
    if (selector) return document.querySelector(selector);
    var svgs = Array.prototype.slice.call(document.querySelectorAll("svg"));
    if (!svgs.length) return null;
    svgs.sort(function (a, b) {
      var ra = a.getBoundingClientRect();
      var rb = b.getBoundingClientRect();
      return rb.width * rb.height - ra.width * ra.height;
    });
    return svgs[0];
  }

  function svgToPngBlob(svgEl, width, height) {
    return new Promise(function (resolve, reject) {
      if (!svgEl) return reject(new Error("No SVG stage element found."));
      var clone = svgEl.cloneNode(true);
      clone.setAttribute("xmlns", "http://www.w3.org/2000/svg");
      var vb = svgEl.viewBox && svgEl.viewBox.baseVal;
      var w = width || (vb && vb.width) || Math.max(1, Math.round(svgEl.getBoundingClientRect().width)) || 1080;
      var h = height || (vb && vb.height) || Math.max(1, Math.round(svgEl.getBoundingClientRect().height)) || 1920;
      clone.setAttribute("width", String(w));
      clone.setAttribute("height", String(h));

      var serialized = new XMLSerializer().serializeToString(clone);
      var svgBlob = new Blob([serialized], { type: "image/svg+xml;charset=utf-8" });
      var url = URL.createObjectURL(svgBlob);
      var img = new Image();
      img.onload = function () {
        try {
          var canvas = document.createElement("canvas");
          canvas.width = w;
          canvas.height = h;
          var ctx = canvas.getContext("2d");
          ctx.drawImage(img, 0, 0, w, h);
          URL.revokeObjectURL(url);
          canvas.toBlob(function (blob) {
            if (!blob) return reject(new Error("Canvas toBlob failed."));
            resolve(blob);
          }, "image/png");
        } catch (err) {
          URL.revokeObjectURL(url);
          reject(err);
        }
      };
      img.onerror = function (err) {
        URL.revokeObjectURL(url);
        reject(err || new Error("SVG image load failed."));
      };
      img.src = url;
    });
  }

  function downloadBlob(blob, filename) {
    var a = document.createElement("a");
    var url = URL.createObjectURL(blob);
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    setTimeout(function () {
      URL.revokeObjectURL(url);
    }, 1500);
  }

  function exportCurrentFramePng(options) {
    var opts = options || {};
    var svg = findStageSvg(opts.selector);
    return svgToPngBlob(svg, opts.width, opts.height).then(function (blob) {
      downloadBlob(blob, opts.filename || "cinecode-anime-frame.png");
      return { ok: true, size: blob.size };
    });
  }

  function mountMobileBar() {
    if (typeof window === "undefined" || !document.body) return;
    if (window.__TAURI_INTERNALS__) return; // Desktop Tauri already has native export
    if (document.getElementById("cinecode-anime-mobile-bar")) return;
    if (window.innerWidth > 960 && !/Android/i.test(navigator.userAgent)) return;

    var bar = document.createElement("div");
    bar.id = "cinecode-anime-mobile-bar";
    bar.className = "cinecode-mobile-export-bar";
    var btn = document.createElement("button");
    btn.type = "button";
    btn.textContent = "PNG फ़्रेम सेव";
    btn.addEventListener("click", function () {
      btn.disabled = true;
      exportCurrentFramePng({ filename: "cinecode-anime-frame.png" })
        .then(function () {
          btn.textContent = "सेव हुआ!";
          setTimeout(function () {
            btn.textContent = "PNG फ़्रेम सेव";
            btn.disabled = false;
          }, 1200);
        })
        .catch(function () {
          btn.textContent = "स्टेज नहीं मिला";
          setTimeout(function () {
            btn.textContent = "PNG फ़्रेम सेव";
            btn.disabled = false;
          }, 1400);
        });
    });
    bar.appendChild(btn);
    document.body.appendChild(bar);
  }

  global.CineCodeAnimeExport = {
    svgToPngBlob: svgToPngBlob,
    exportCurrentFramePng: exportCurrentFramePng,
    mountMobileBar: mountMobileBar,
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", mountMobileBar);
  } else {
    mountMobileBar();
  }
})(window);
