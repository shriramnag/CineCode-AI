# Style guide: desi horror kahani (2D flat animated story)

This is the look this skill reproduces, worked out frame by frame from four reference videos (two "Paanchvi Roti" episodes, "Saat Dibbe" and "Aaine Ki Roti"). Use it to decide which shots, moods, camera moves and effects go with each line of a script. The engine already handles the colours, fonts and textures, so stick to the choices described here.

## 1. Format
- 16:9, 1920x1080, 30 fps, about -14 LUFS.
- A long video is made of **episodes of about 75–95 seconds**, each one Shorts-sized. Each episode ends on a twist line, then a small letter-spaced card appears, e.g. `PART 3 · PAANCHVI ROTI · KHATAM` (a `card` shot, about 2.5 s, music only). The next episode opens with a one-line recap of the core rule ("Hamare ghar mein chaar log rehte hain... aur roz paanch rotiyan banti hain.").
- The series closes on a `season_card` ("SEASON 2 / COMING SOON" with a subscribe pill), followed by a spoken outro line asking viewers to comment.
- There is no intro, logo or channel name. The video starts straight on the first line of the story.

## 2. Narration and captions
- First-person narrator, usually a child or teen ("Main"). Hinglish, written in Roman script on screen.
- **One caption = one breath:** 3–8 words, often half a sentence. Use "..." for dramatic pauses. The video runs at about 30–35 caption lines per minute.
- Captions sit at the bottom in a semi-transparent dark rounded box, bold white Poppins. Words reveal one by one as they are spoken, and words not yet spoken show faintly.
- Highlight **1–2 words per line:**
  - `*yellow*` for the key noun or clue: roti, aaina, dibba, 2:40, a name, a number.
  - `^red^` for words of danger or fear: daanton, khoon, mat kholna, kaun, MERI, a monster's name.
- Use CAPS on screen for the shock word ("Woh aawaaz... ^MERI^ thi.").

## 3. Characters (flat vector, no outlines)
- Faces are big flat ellipses with large round white eyes, a tiny line nose, small mouth lines and no outlines. Characters are framed as **busts**: head and shoulders, big, centred, shoulders cut off by the bottom of the frame.
- Family set: `boy` (narrator, blue tee, mole), `girl`, `papa` (moustache, blue kurta), `mummy` (green saree pallu with gold border, sindoor, bindi), `dadi` (white pallu with maroon border in a pointed arch, wrinkles, grey hair, red tilak), `bua` (maroon pallu), `dadaji` (white cap, glasses; mostly seen in a garlanded photo frame), `baba` (tantrik: saffron robe, white beard, tripundra, rudraksha).
- Monsters: `ghost_child` (Munjya type: grey, hollow eyes, wide toothy grin), `brahmarakshas` (grey, orange eyes, fangs, long hair, janeu), `chudail`, `shadow` (tall thin black figure with red eyes), `silhouette` (plain black person shapes for crowds or family groups).
- **The scare move is the evil swap:** a trusted character (Dadi, Maa, the narrator's own reflection) suddenly becomes `evil`: black sockets, glowing red eyes, a grin full of teeth and greyed skin. This happens with a red flash, a small zoom punch and a stinger sound. In story.json it is `"swap": {"who": "dadi", "mood": "evil", "line": 1}`.
- Moods: `normal`, `whisper` (Dadi warnings), `scared` (narrator reactions), `sad`, `angry`, `smile`, `closed`, `evil`, `possessed` (white glowing eyes).
- Characters barely move. Life comes from the camera, blinks (automatic) and mood changes between shots.

## 4. Backgrounds
- They are always dark and textured, with smoke or grunge overlays, a heavy vignette, film grain and dust specks (all automatic).
- Lighting has two pockets: **cold moonlight** (a blue barred window with a diagonal light beam) and **warm diya or candle light** in a wall niche. The usual room has a wooden almirah on the left, a barred window on the right, a garlanded photo of the late grandparent, a diya niche and a clay matka.
- Settings: `room_night`, `room_warm`, `bedroom`, `kitchen` (rasoi, chulha fire), `window_close` (big barred window, peepal tree, plate on the sill), `door` (main darwaza), `courtyard` (aangan with tulsi), `village_night` (peepal and huts with lit windows), `forest_night`, `ghat` (river steps and bargad), `havan` (orange, bunting, Om, trishul, havan fire), `void` (smoke only, in black, red, blue, warm or purple; use it for impact words, monsters and cards).

## 5. Props as visual clues (a big part of the style)
- Each mystery object gets its own close-up shot: `roti` (with bite marks or a number), `roti_grid` (numbered rotis with one in red), `plate`, `mirror` (gold arch, can hold a figure inside), `letter` (handwritten note, Devanagari works), `jars` (labelled dibbe on a shelf, one glowing), `photo` (garlanded portrait, can be evil), `clock` (always a fixed scary time such as 2:40), `phone` (incoming call that contradicts what the narrator hears), `bottle` (a spirit trapped inside), `payal`, `footprints`, `cards` (years on a string: 1994 / 2004 / 2012), `thread`, `bed` (heads on pillows), `diya`, `lantern`, `bell`, `fire`, `havan_kund`, `arm` (an arm with bangles reaching into frame).
- Use occasional small sticker tags (`tag`) to name things ("PURANA AAINA", "MAIN DARWAZA"), and now and then a big `impact` title (Montserrat Black, line 1 white and line 2 red, e.g. "ROTI RAKHNA|BHOOL GAYE"). Use these sparingly, about once a minute.

## 6. Camera and effects
- Every shot has a slow move: `push_in` (default, gently toward `focus`), `pull_out`, `pan_left`, `pan_right`, `tilt_up`, `tilt_down` and `static`. Use `crash_zoom` only on shock beats.
- Shots are cut mostly hard, with a fade to black after cards and at time jumps (`"trans": "fade"`).
- Effects: `red_flash` (the scare hit, with automatic hit sound and shake), `shake`, `lightning` (white double flash with thunder), `flicker` (lights dying), `white_flash`, `darken` (the shot sinks into black at the end of a part).
- Before every scare, the music drops to **total silence** for about 0.7 s (automatic). Use `"drop_music": true` on whole shots that should feel dead quiet.

## 7. Sound
- A low dark drone runs under everything at a low level so the voice stays clear. Stingers and hits mark the scares, along with knocks (3 knocks at the door), heartbeat, wind, thunder, the temple bell and a long boom under cards.
- The monster's laugh ("Haaaa... haaaa...") and impostor voices are done by the voice artist, not as SFX.

## 8. Shot grammar (how to cut a script)
- New idea, place or speaker → new shot. A shot usually covers 1–3 caption lines and lasts 2–6 s.
- Dialogue → bust of the speaker. A reaction → the narrator `scared`. A clue in the narration → a prop close-up. A sound ("thaali bajji", "dastak hui") → the object or door, with an SFX on that line.
- When a voice comes from outside or above → `window_close`, `door` or a `void` shot with a `shadow`, never the real person.
- Twist line → push in on the face, or a `void` red shot with the monster, then the part card.
- Avoid putting the same background in 4 shots in a row. Alternate a bust, a prop close-up and a wide room shot.

## 9. Don'ts
- No channel name, logo, watermark or banner in the video.
- No bounce or pop text animations. Captions reveal word by word, and impact titles simply appear with a glow.
- No comic onomatopoeia (BOOM!, DHAM!) during scary scenes. It kills the horror (the weakest reference did this).
- Don't make shots longer than 8 s without a camera change or a cut.
