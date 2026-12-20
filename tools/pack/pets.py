"""Haustier-Modelle (3D aus Quadern, je 2 Animations-Frames) + unsichtbares Knopf-Item.

python3 tools/pack/pets.py <resourcepack-ordner>   (nach items.py ausführen)
custom_model_data auf PAPER: 3001+2*i (+1 = Frame 2) · 9000 = unsichtbar (für Bild-Menüs)
"""
import json, os, random, sys
from PIL import Image

OUT = sys.argv[1]
TEX = os.path.join(OUT, 'assets/worldevolution/textures/item/pet')
MOD = os.path.join(OUT, 'assets/worldevolution/models/pet')
os.makedirs(TEX, exist_ok=True); os.makedirs(MOD, exist_ok=True)

def palette_tex(name, colors):
    """16 Farbfelder à 4×4 Pixel mit leichter Körnung."""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    rnd = random.Random(name)
    for i, c in enumerate(colors):
        cx, cy = (i % 4) * 4, (i // 4) * 4
        for x in range(4):
            for y in range(4):
                n = rnd.randint(-10, 10)
                im.putpixel((cx + x, cy + y), tuple(max(0, min(255, v + n)) for v in c[:3]) + ((c[3] if len(c) > 3 else 255),))
    im.save(os.path.join(TEX, name + '.png'))

def el(fr, to, cell, rot=None):
    cx, cy = (cell % 4) * 4, (cell // 4) * 4
    uv = [cx + 1, cy + 1, cx + 3, cy + 3]
    e = {"from": fr, "to": to, "faces": {f: {"uv": uv, "texture": "#t"} for f in ("north", "south", "east", "west", "up", "down")}}
    if rot: e["rotation"] = rot
    return e

def wing(x0, x1, y, z0, z1, cell, side, up):
    # dünne Fläche, um die Körperkante gedreht (Flügelschlag = anderes Vorzeichen)
    ang = (22.5 if up else -22.5) * (1 if side > 0 else -1)
    origin = [x0 if side > 0 else x1, y, (z0 + z1) / 2]
    return el([x0, y, z0], [x1, y + 0.5, z1], cell, {"angle": ang, "axis": "z", "origin": origin})

DISPLAY = {"fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
           "ground": {"scale": [0.6, 0.6, 0.6]},
           "gui": {"rotation": [25, 135, 0], "translation": [0, -1, 0], "scale": [0.7, 0.7, 0.7]},
           "thirdperson_righthand": {"scale": [0.4, 0.4, 0.4]}, "firstperson_righthand": {"scale": [0.4, 0.4, 0.4]}}

def model(name, tex, elements):
    json.dump({"textures": {"t": "worldevolution:item/pet/" + tex, "particle": "worldevolution:item/pet/" + tex},
               "elements": elements, "display": DISPLAY}, open(os.path.join(MOD, name + '.json'), 'w'), indent=1)

K = (25, 25, 30)          # schwarz (Augen)
W = (245, 245, 250)
# ── Biene ──
palette_tex('biene', [(245, 200, 40), K, W + (200,), (60, 40, 20), (255, 230, 120), (120, 200, 255, 170)])
def biene(f):
    return [el([4, 4, 3], [12, 10, 13], 0), el([3.9, 3.9, 6], [12.1, 10.1, 7.5], 1), el([3.9, 3.9, 9.5], [12.1, 10.1, 11], 1),
            el([7.5, 6, 13], [8.5, 7, 14.5], 3), el([5, 7, 2.9], [6.5, 8.5, 3], 1), el([9.5, 7, 2.9], [11, 8.5, 3], 1),
            el([5.5, 10, 3], [6, 12.5, 3.5], 3), el([10, 10, 3], [10.5, 12.5, 3.5], 3),
            wing(8, 15, 10, 5, 10, 5, 1, f == 0), wing(1, 8, 10, 5, 10, 5, -1, f == 0)]
# ── Fuchs ──
palette_tex('fuchs', [(230, 120, 40), W, K, (60, 40, 30), (250, 160, 80)])
def fuchs(f):
    rot = {"angle": 22.5 if f else -22.5, "axis": "y", "origin": [8, 6, 12]}
    return [el([4, 3, 4], [12, 8, 12], 0), el([5, 2.9, 5], [11, 4, 11], 1),
            el([4.5, 5, 0], [11.5, 11, 5], 0), el([6.5, 5, -2], [9.5, 7.5, 0], 1), el([7.5, 6.5, -2.1], [8.5, 7.5, -2], 2),
            el([5.5, 8.5, -0.1], [6.5, 9.5, 0], 2), el([9.5, 8.5, -0.1], [10.5, 9.5, 0], 2),
            el([4.5, 11, 1], [6.5, 13.5, 2.5], 0), el([9.5, 11, 1], [11.5, 13.5, 2.5], 0),
            el([4.5, 0, 4.5], [6, 3, 6], 3), el([10, 0, 4.5], [11.5, 3, 6], 3), el([4.5, 0, 10], [6, 3, 11.5], 3), el([10, 0, 10], [11.5, 3, 11.5], 3),
            el([6.5, 5, 12], [9.5, 8.5, 17], 0, rot), el([6.5, 5, 17], [9.5, 8.5, 18.5], 1, rot)]
# ── Axolotl ──
palette_tex('axolotl', [(250, 160, 190), (220, 80, 150), K, (255, 200, 220)])
def axolotl(f):
    rot = {"angle": 22.5 if f else -22.5, "axis": "y", "origin": [8, 5, 13]}
    return [el([5, 3, 4], [11, 7, 13], 0), el([4, 3, 0], [12, 8, 4], 0), el([5, 2.9, 4.5], [11, 3.5, 12.5], 3),
            el([2.5, 6, 1], [4, 9.5, 2], 1), el([12, 6, 1], [13.5, 9.5, 2], 1), el([2.5, 4, 2.5], [4, 7, 3.5], 1), el([12, 4, 2.5], [13.5, 7, 3.5], 1),
            el([5, 6, -0.1], [6.5, 7, 0], 2), el([9.5, 6, -0.1], [11, 7, 0], 2),
            el([7.5, 4, 13], [8.5, 7.5, 19], 1, rot), el([4, 1.5, 5], [5.5, 3, 6.5], 0), el([10.5, 1.5, 5], [12, 3, 6.5], 0),
            el([4, 1.5, 10], [5.5, 3, 11.5], 0), el([10.5, 1.5, 10], [12, 3, 11.5], 0)]
# ── Wolkengeist ──
palette_tex('wolkengeist', [W, (200, 225, 255), K, (255, 160, 180), (230, 240, 255)])
def wolkengeist(f):
    dy = 0.6 if f else 0
    return [el([3, 4 + dy, 4], [13, 10 + dy, 12], 0), el([1.5, 5 + dy, 5], [5, 9 + dy, 11], 4), el([11, 5 + dy, 5], [14.5, 9 + dy, 11], 4),
            el([5, 9 + dy, 5], [11, 12.5 + dy, 11], 0), el([4, 3.5 + dy, 5], [12, 4.5 + dy, 11], 1),
            el([5.5, 7 + dy, 3.9], [7, 8.8 + dy, 4], 2), el([9, 7 + dy, 3.9], [10.5, 8.8 + dy, 4], 2),
            el([4.2, 5.8 + dy, 3.9], [5.6, 6.6 + dy, 4], 3), el([10.4, 5.8 + dy, 3.9], [11.8, 6.6 + dy, 4], 3)]
# ── Phönix ──
palette_tex('phoenix', [(220, 50, 40), (255, 140, 30), (255, 220, 60), K, (255, 90, 40)])
def phoenix(f):
    return [el([5, 5, 4], [11, 10, 12], 0), el([6, 9, 1], [10, 13, 5], 1), el([7, 10, -1], [9, 11.5, 1], 2),
            el([6.5, 11.5, 0.9], [7.5, 12.5, 1], 3), el([8.5, 11.5, 0.9], [9.5, 12.5, 1], 3),
            el([7.5, 13, 2], [8.5, 16, 4], 4), el([7, 12.5, 4], [9, 14.5, 6], 2),
            el([6, 6, 12], [10, 7, 19], 2), el([7, 7, 12], [9, 7.6, 20.5], 4),
            wing(11, 19, 9, 4, 11, 1, 1, f == 0), wing(-3, 5, 9, 4, 11, 1, -1, f == 0),
            el([6.5, 2, 7], [7.5, 5, 8], 2), el([8.5, 2, 7], [9.5, 5, 8], 2)]
# ── Drache ──
palette_tex('drache', [(110, 50, 170), (60, 20, 100), (255, 210, 60), (200, 170, 230), K, (150, 80, 210)])
def drache(f):
    return [el([5, 4, 4], [11, 9, 13], 0), el([6, 8, 0], [10, 12, 5], 0), el([6.5, 8, -2.5], [9.5, 10.5, 0], 5),
            el([6.5, 10.5, 0], [7.5, 11.5, -0.1], 2), el([8.5, 10.5, 0], [9.5, 11.5, -0.1], 2),
            el([6, 12, 3], [7, 14.5, 4], 3), el([9, 12, 3], [10, 14.5, 4], 3),
            el([7.5, 9, 5], [8.5, 10.5, 6], 3), el([7.5, 9, 8], [8.5, 10.5, 9], 3), el([7.5, 9, 11], [8.5, 10.5, 12], 3),
            el([7, 5, 13], [9, 7, 19], 0), el([7.5, 7, 16], [8.5, 8, 17], 3),
            wing(11, 20, 9, 5, 12, 1, 1, f == 0), wing(-4, 5, 9, 5, 12, 1, -1, f == 0),
            el([5, 0, 5], [6.5, 4, 6.5], 1), el([9.5, 0, 5], [11, 4, 6.5], 1), el([5, 0, 10.5], [6.5, 4, 12], 1), el([9.5, 0, 10.5], [11, 4, 12], 1)]

PETS = [('biene', biene), ('fuchs', fuchs), ('axolotl', axolotl), ('wolkengeist', wolkengeist), ('phoenix', phoenix), ('drache', drache)]
entries = []
for i, (name, fn) in enumerate(PETS):
    for fr in range(2):
        model(f'{name}_{fr}', name, fn(fr))
        entries.append((3001 + i * 2 + fr, f'worldevolution:pet/{name}_{fr}'))
# unsichtbares Item (Bild-Menüs: Klickflächen)
os.makedirs(os.path.join(OUT, 'assets/worldevolution/textures/item'), exist_ok=True)
Image.new('RGBA', (16, 16), (0, 0, 0, 0)).save(os.path.join(OUT, 'assets/worldevolution/textures/item/blank.png'))
json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "worldevolution:item/blank"}},
          open(os.path.join(OUT, 'assets/worldevolution/models/item/blank.json'), 'w'))
entries.append((9000, 'worldevolution:item/blank'))
# in paper.json einhängen
p = os.path.join(OUT, 'assets/minecraft/items/paper.json')
data = json.load(open(p))
ex = data['model']['entries']
ex = [e for e in ex if e['threshold'] < 3000]
ex += [{"threshold": t, "model": {"type": "minecraft:model", "model": m}} for t, m in entries]
ex.sort(key=lambda e: e['threshold'])
data['model']['entries'] = ex
json.dump(data, open(p, 'w'), indent=2)
print('pets ok', len(entries))
