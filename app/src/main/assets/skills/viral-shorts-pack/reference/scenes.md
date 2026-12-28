# short.json reference

```json
{ "theme": "paper", "accent": "#E4572E", "voice": "voice.mp3", "music": "music.mp3",
  "handle": "@yourchannel", "captions": true, "scenes": [ ... ] }
```
Themes: paper, dark, blueprint, mitti, pop. `voice`, `music`, `handle` are optional. Music must be free to use.
Canvas is 1080x1920. Captions sit at y=1500; keep content between y=200 and y=1380.

## Common fields
- `say`: spoken words of this scene. Without `say`, set `duration` in seconds.
- `at`: when an element appears. A word from this scene's `say`, or seconds from scene start. Left out = automatic.
- `title`: big heading on top (not for headline). `mark`: list of words to highlight in the heading/text.
- `icon`: a name from https://lucide.dev/icons such as brain, ship, battery, zap. `image`: a picture path relative to short.json.
- Images become black and white with a white cut border. PNG with transparent background becomes a cutout. `"color": true` on the same item keeps colours.

## Scene types
**headline** - hook and ending
`{"type":"headline","say":"..","text":"1 पंच और बेहोश?","mark":["बेहोश?"],"markAt":"बेहोश","icon":"zap","sub":"small line","subAt":"word"}`

**map** - real satellite map with mountains, paper-cut coast and crumpled paper sea. Only if the user asks for a flat map, add `"look":"paper"`. `span` = how many degrees wide the view is: city area 3, India 40, continent 60, world 170
`{"type":"map","say":"..","from":{"lon":-4,"lat":45,"span":34},"to":{"lon":78,"lat":21,"span":40},"moveAt":"word","highlight":[{"id":"IND","at":"word"}],"places":[{"name":"मुंबई","lon":72.87,"lat":19.07,"at":"word","below":true}],"routes":[{"from":[72.8,19],"to":[55.3,25.2],"at":"word","icon":"plane","via":[[60,20]]}]}`
Extra for satellite: `"mapText":[{"text":"PANAMA","lon":..,"lat":..,"size":120,"space":14,"at":..}]` puts big letters on land; add `"italic":true` for sea names. `"cutouts":[{"src":"photos/king.png","x":800,"y":1060,"w":430,"caption":"..","at":"word"}]` puts photo cutouts on the map (x,y on screen, or lon,lat). A route can carry a cutout: `"src":"photos/ship.png"`.
Best opening: start with span 40-60 and zoom to span 2-4 on the place. The first close zoom downloads satellite tiles and needs internet; later runs use the cache.
Order is always longitude, latitude. `highlight` uses 3-letter country codes. `via` is for sea routes around land. `"borders": false` hides borders.
The map follows the Indian point of view for India's borders. Do not replace the map file.

**fullphoto** - real photo on the full screen, slow zoom and film grain: `{"type":"fullphoto","say":"..","src":"photos/a.jpg","caption":"बॉम्बे, 1893","title":".."}`. `"color":true` keeps colours.

**video** - old footage: `{"type":"video","say":"..","clip":"clips/a.mp4","start":0,"caption":"..","frame":true}`. `frame` shows it as a print on paper; without it, full screen.

**photo** - 1 to 3 photos: `{"type":"photo","say":"..","title":"..","images":[{"src":"photos/a.jpg","caption":"1890","at":"word"}]}`

**layers** - inside view, 2 to 5 layers, top one first
`{"type":"layers","say":"..","layers":[{"name":"बैटरी","note":"3-4 words","art":"battery","color":"#B9BEC8","at":"word"}]}`
`art`: screen, board, battery, camera, plain. Or use `image`.

**flow** - cause and effect, 2 to 4 steps: `{"type":"flow","say":"..","title":"..","steps":[{"icon":"brain","label":"..","at":"word","hot":true}]}`

**number** - `{"type":"number","say":"..","value":10,"prefix":"£","suffix":"","label":"..","icon":"key-round","at":"word"}`. Years: add `"plain": true`.

**compare** - `{"type":"compare","say":"..","left":{"name":"..","icon":"..","points":["..",".."],"at":"word"},"right":{...}}`

**timeline** - 2 to 4 events: `{"type":"timeline","say":"..","title":"..","events":[{"year":"1661","text":"..","at":"word"}]}`

**shapes** - islands or pieces that can join: `{"type":"shapes","say":"..","title":"..","items":[{"x":540,"y":800,"r":120,"name":".."}],"joinAt":"word","note":"illustrative, not to scale"}`

**custom** - any other style. `{"type":"custom","say":"..","file":"scenes/x.js"}`
```js
// x.js: called for every frame. t = seconds since scene start. Must depend only on t (no Math.random, no timers).
export default (c, t, k) => {           // c = canvas 2d context
  c.fillStyle = k.accent; c.fillRect(0, 0, k.W, k.H);
  k.text('नमस्ते', 540, 500, {size: 140, max: 900});
  k.pop(t, k.at('word') ?? 0.5, () => k.card(0, 0, 500, 300), 540, 900);
};
```
Helpers in `k`: W, H, theme, accent, images, text, card, pop, icon, pic, scene, dur, at, clamp, lerp, outC, io. List pictures and icons the scene needs in the scene as `"images":[{"src":".."}]` and `"items":[{"icon":".."}]`; then `k.images['path']` and `k.icon('name', x, y, size)` work.
