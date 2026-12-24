Tools (all CPU, no downloads except npm/pip packages; the studio never fetches images or maps):
- env_report.sh, bench_render.sh: environment capabilities / render speed
- voice/trim.py: pause trimming. voice/align.py: sentence-anchored timing for Hindi narration (+ English subtitle lines) -> sentences.json, words.json
- make_textures.py: backlit-cloth texture + grain tiles (new --seed per video)
- make_sfx_puppet.py: synthesized sound set (tanpura, bell, gong, conch, damaru, dholak, puppet clack, weapons, thunder ...)
- mix.py: voice + sound design from timeline.json (beds loop and duck under the voice)
- contact_sheets.py: QA frame sheets; render_long.sh: chunked, resumable final render
