# story.json reference

One JSON file describes the whole video. Coordinates are in a 1920x1080 frame (x right, y down, centre is 960,540). Colours are `[r,g,b]` lists.

## Top level
(The `//` comments only explain the fields. Real JSON cannot contain comments, so leave them out of the file.)
```json
{
  "voiceover": "vo.mp3",          // required for the final render (mp3/wav/m4a), path relative to story.json
  "srt": "vo.srt",                // optional: exact timings, one cue per caption line (same count as lines)
  "music": null,                  // optional: user's own BGM file (looped). Default: built-in dark drone
  "music_level": 0.11,            // BGM gain under the voice (0.08-0.15)
  "sfx_dir": null,                // optional folder with own SFX named hit.mp3, stinger.mp3, knock.mp3 ... (override built-ins)
  "lufs": -14, "tail": 1.2, "seed": 1,
  "silence_before_scare": true,   // music cuts out 0.7 s before every hit/stinger
  "default_bg": "room_night",
  "cast": {"aman": {"kind": "boy"}, "dadi": {"kind": "dadi"}, "maa": {"kind": "mummy"}},
  "shots": [ ... ]
}
```

## A shot
```json
{
  "bg": "room_night", "bg_opts": {"window": "right"},
  "chars": [{"who": "dadi", "mood": "whisper"}],
  "props": [{"name": "clock", "x": 1500, "y": 300, "size": 220, "opts": {"time": "2:40"}}],
  "lines": ["Raat *2:40* par...", "khidki par ^thaali^ bajji."],
  "cam": "push_in", "focus": [960, 400],
  "fx": [{"type": "red_flash", "line": 1}],
  "swap": {"who": "dadi", "mood": "evil", "line": 1},
  "sfx": [{"name": "knock", "line": 1}],
  "drop_music": false, "trans": "cut"
}
```
- `lines` are the spoken caption lines of this shot, in order. Every spoken line of the voiceover must appear in exactly one shot, in the same order. Mark `*yellow*` and `^red^` words.
- A shot with no `lines` is a silent shot and needs `"dur"` (seconds). Cards are silent shots:
  - `{"type": "card", "text": "PART 1 · PAANCHVI ROTI · KHATAM", "dur": 2.5}`
  - `{"type": "season_card", "dur": 4, "card_opts": {"title": "SEASON 2", "sub": "COMING SOON", "cta": "Season 2 ke liye channel ko SUBSCRIBE karo", "small": "aur BELL icon dabao — taaki koi episode miss na ho"}}`
- Event timing: `{"line": k}` fires when caption line k of the shot starts (0-based), and `{"at": 1.5}` fires that many seconds into the shot.

### chars
`{"who": "<cast id>"}` or `{"kind": "<kind>"}` plus optional `mood`, `pos`, `framing`, `x`, `y`, `h`, `opts`.
- kinds: `boy girl papa mummy dadi bua dadaji baba ghost_child brahmarakshas chudail shadow silhouette`
- moods: `normal whisper scared sad angry smile closed evil possessed`
- pos: `center left right far_left far_right`. With 2 characters they go left and right automatically.
- framing (busts): `bust` (default for one character: huge, cut at the shoulders), `medium` (default for 2–3 characters), `small`, `tiny`. `shadow` and `silhouette` are full-body: `y` is the feet and `h` the height.
- opts: boy/girl `{"shirt": [r,g,b], "stripes": true, "mole": false}`; ladies `{"necklace": true, "blouse": [r,g,b]}`; shadow `{"col": [r,g,b]}`.

### bg + bg_opts
| bg | opts |
|---|---|
| room_night | window: "right"/"left"/null, photo, almirah_on, diya, warm (bool) |
| room_warm | same as room_night (warm candle light, no moon beam) |
| bedroom | room without almirah |
| kitchen | – |
| window_close | plate, moon, tree, light (day sky) |
| door | footprints |
| courtyard, village_night, forest_night, ghat | – |
| havan | fire, fire_col |
| void | tone: black / red / blue / warm / purple |

### props (`name`, `x`, `y`, `size`, `opts`, `layer`: "back" (default, behind characters) or "front")
| name | size means | opts |
|---|---|---|
| roti | diameter | number, bite, num_col |
| roti_grid | overall | count, highlight (1-based number shown red) |
| plate | width | side (bool, side view) |
| mirror | height | inside (kind shown in mirror), mood, glow (red aura) |
| letter | height | lines [..], title (Devanagari OK) |
| jars | shelf width | labels [..], highlight (0-based index glows), thread |
| photo | height | kind, mood, dark, garland |
| clock | diameter | time "2:40" |
| phone | height | caller |
| bottle | height | trapped (red eyes inside), thread |
| payal | width | label |
| footprints | scale (1.0) | toward [x,y], count |
| cards | card size | items [["PHOTO","1994"],["MAIN","2004"]] |
| bed | width | heads [["boy","scared"],["dadi","closed"]], blanket |
| arm | length | side "left"/"right", sleeve, skin, bangles |
| tag | font size (~34) | text, col, tilt |
| impact | font size (~110) | text "LINE ONE\|LINE TWO" (line 2 red) |
| bubble | ~200 | text |
| question | font size | col |
| thread | thickness scale | col, knot |
| diya, lantern, fire, havan_kund, bell, tulsi, belan, moon, lightning, magnifier | size | fire: col; havan_kund: fire_col |
| peepal | ~500 = normal tree | col |
| hut | ~150 = normal | lit |

### cam
`push_in` (default), `pull_out`, `pan_left`, `pan_right`, `tilt_up`, `tilt_down`, `static`, `crash_zoom`. `focus` sets the point to push toward (default [960,470], roughly the face of a bust).

### fx (list; each is a string or `{"type":..., "line"|"at":..., "dur", "amp"}`)
`red_flash` (+ auto hit SFX, shake and zoom punch), `shake`, `lightning` (+ thunder), `flicker`, `white_flash`, `darken`, `punch`.

### sfx (string, list of strings or `{"name", "line"|"at", "gain"}`)
`hit stinger whoosh riser knock heartbeat thunder bell boom glass wind`. Sounds added automatically: red_flash → hit, swap → stinger, lightning → thunder, card → boom.

### other shot keys
`drop_music` (whole shot silent under the voice), `trans: "fade"` (fade in from black), `fade_in` / `fade_out` (bool), `blink: false` (stop automatic blinking), `dur` (silent shots).

## Timing rules (how the voiceover is matched)
1. With `srt` given and one cue per caption line, those timings are used as they are.
2. Otherwise the engine finds pauses in the voiceover and assigns line boundaries to them in order. **For this to work, the voice must pause about 0.4–0.7 s between caption lines** and must not add or skip lines.
3. Always run `--align` and read the printed start time of each line against the audio before the full render.
