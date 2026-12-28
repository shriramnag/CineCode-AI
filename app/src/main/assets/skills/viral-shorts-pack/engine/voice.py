#!/usr/bin/env python3
"""Voice + har word ki timing.
  python voice.py make  short.json [--voice hi-IN-MadhurNeural] [--rate +8%]   (edge-tts, free)
  python voice.py align short.json                                             (apni recording ki timing, faster-whisper)
"""
import argparse, json, pathlib, sys
if hasattr(sys.stdout, "reconfigure"): sys.stdout.reconfigure(encoding="utf-8")

def need(mod, pkg):
    try: return __import__(mod)
    except ImportError: sys.exit(f"❌ {pkg} install nahi hai. Ye chalao: {sys.executable} -m pip install {pkg}")

a = argparse.ArgumentParser(); a.add_argument("cmd", choices=["make", "align"]); a.add_argument("file")
a.add_argument("--voice", default="hi-IN-MadhurNeural"); a.add_argument("--rate", default="+8%"); a.add_argument("--model", default="small")
o = a.parse_args(); f = pathlib.Path(o.file).resolve(); spec = json.loads(f.read_text(encoding="utf-8-sig"))
text = " ".join(s["say"].strip() for s in spec["scenes"] if s.get("say", "").strip())
if not text: sys.exit("❌ Kisi scene me say line nahi hai.")
words = []
if o.cmd == "make":
    need("edge_tts", "edge-tts"); import edge_tts
    out = f.parent / (spec.get("voice") or "voice.mp3")
    if out.exists() and not (f.parent / ".voice-ai").exists():
        sys.exit(f"❌ {out.name} pehle se hai, shayad aapki recording. Uske liye align chalao, ya file ka naam badlo.")
    try:
        with open(out, "wb") as h:
            for c in edge_tts.Communicate(text, o.voice, rate=o.rate, boundary="WordBoundary").stream_sync():
                if c["type"] == "audio": h.write(c["data"])
                elif c["type"] == "WordBoundary": words.append({"w": c["text"], "s": round(c["offset"] / 1e7, 3), "e": round((c["offset"] + c["duration"]) / 1e7, 3)})
    except Exception as e:
        out.unlink(missing_ok=True); sys.exit(f"❌ edge-tts se voice nahi bani ({e}). Internet check karo ya apni recording use karo.")
    (f.parent / ".voice-ai").write_text("ok"); spec["voice"] = out.name
    f.write_text(json.dumps(spec, ensure_ascii=False, indent=2), encoding="utf-8")
else:
    need("faster_whisper", "faster-whisper"); from faster_whisper import WhisperModel
    v = f.parent / (spec.get("voice") or "")
    if not v.is_file(): sys.exit('❌ short.json me "voice": "meri-awaaz.mp3" likho aur file wahin rakho.')
    print("Pehli baar model download hoga, thoda ruko...")
    segs, _ = WhisperModel(o.model, compute_type="int8").transcribe(str(v), language=spec.get("lang", "hi"), word_timestamps=True, initial_prompt=text[:200])
    words = [{"w": w.word.strip(), "s": round(w.start, 3), "e": round(w.end, 3)} for s in segs for w in s.words]
if not words: sys.exit("❌ Word timing nahi mili.")
(f.parent / "words.json").write_text(json.dumps(words, ensure_ascii=False), encoding="utf-8")
print(f"✅ {len(words)} words ki timing taiyar, {words[-1]['e']:.1f} seconds")
