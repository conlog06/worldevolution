"""Kosmetik: 3D-Hüte & Rücken-Items (NACH furniture.py ausführen).

custom_model_data auf PAPER: 7000+i (Reihenfolge = Cosmetics.HATS dann BACKS in Java)
Modelle: 16 Einheiten = 1 Block, Unterkante y=0 = Kopfoberseite (Hüte) bzw. Mitte Rücken (Rucksäcke).
"""
import json, os, random, sys
from PIL import Image

OUT = sys.argv[1]
TEX = os.path.join(OUT, 'assets/worldevolution/textures/item/cosmetic')
MOD = os.path.join(OUT, 'assets/worldevolution/models/cosmetic')
os.makedirs(TEX, exist_ok=True); os.makedirs(MOD, exist_ok=True)
PAL = [(25, 25, 30), (180, 30, 40), (250, 200, 50), (240, 240, 245), (120, 75, 40), (80, 60, 140), (60, 160, 230), (230, 120, 180),
       (90, 160, 70), (200, 200, 210), (140, 140, 150), (255, 140, 30), (255, 250, 190), (70, 70, 80), (160, 110, 60), (40, 90, 50)]
BLACK, RED, GOLD, WHITE, LEATHER, PURPLE, BLUE, PINK, GREEN, SILVER, IRON, ORANGE, HALO, DARK, BROWN, DGREEN = range(16)
im = Image.new('RGBA', (16, 16))
rnd = random.Random(3)
for i, c in enumerate(PAL):
    cx, cy = (i % 4) * 4, (i // 4) * 4
    for x in range(4):
        for y in range(4):
            n = rnd.randint(-8, 8)
            im.putpixel((cx + x, cy + y), tuple(max(0, min(255, v + n)) for v in c) + (255,))
im.save(os.path.join(TEX, 'palette.png'))


def el(fr, to, cell, rot=None):
    cx, cy = (cell % 4) * 4, (cell // 4) * 4
    uv = [cx + 0.5, cy + 0.5, cx + 3.5, cy + 3.5]
    e = {"from": fr, "to": to, "faces": {f: {"uv": uv, "texture": "#t"} for f in ("north", "south", "east", "west", "up", "down")}}
    if rot: e["rotation"] = rot
    return e


M = {}
# Hüte (Kopf = x/z 4..12, Oberseite y=0)
M['zylinder'] = [el([2, 0, 2], [14, 1, 14], BLACK), el([4.5, 1, 4.5], [11.5, 9, 11.5], BLACK), el([4.4, 1.5, 4.4], [11.6, 3, 11.6], RED)]
M['krone'] = [el([4, 0, 4], [12, 3, 12], GOLD)] + [el([x, 3, z], [x + 1.5, 6, z + 1.5], GOLD) for x, z in [(4, 4), (10.5, 4), (4, 10.5), (10.5, 10.5), (7.25, 4), (7.25, 10.5), (4, 7.25), (10.5, 7.25)]] \
    + [el([7.4, 1, 3.6], [8.6, 2.2, 4], RED), el([7.4, 1, 12], [8.6, 2.2, 12.4], BLUE)]
M['wikinger'] = [el([3.8, -2, 3.8], [12.2, 3, 12.2], IRON), el([4.5, 3, 4.5], [11.5, 4.5, 11.5], IRON),
                 el([1, 1, 7], [3.8, 3, 9], WHITE), el([0.5, 3, 7.2], [2, 7, 8.8], WHITE), el([12.2, 1, 7], [15, 3, 9], WHITE), el([14, 3, 7.2], [15.5, 7, 8.8], WHITE)]
M['zauberhut'] = [el([1.5, 0, 1.5], [14.5, 1, 14.5], PURPLE), el([4, 1, 4], [12, 5, 12], PURPLE), el([5.5, 5, 5.5], [10.5, 9, 10.5], PURPLE),
                  el([6.8, 9, 6.8], [9.2, 13, 9.2], PURPLE), el([3.9, 1.5, 3.9], [12.1, 2.5, 12.1], GOLD), el([7.5, 13, 7.5], [8.5, 14, 8.5], GOLD)]
M['partyhut'] = [el([4.5, 0, 4.5], [11.5, 3, 11.5], PINK), el([5.5, 3, 5.5], [10.5, 6, 10.5], BLUE), el([6.5, 6, 6.5], [9.5, 9, 9.5], PINK),
                 el([7.3, 9, 7.3], [8.7, 11, 8.7], GOLD)]
M['cowboy'] = [el([0, 0, 1], [16, 1, 15], BROWN), el([0, 1, 1], [2, 2.5, 15], BROWN), el([14, 1, 1], [16, 2.5, 15], BROWN),
               el([4.5, 1, 4], [11.5, 6, 12], BROWN), el([4.4, 1.2, 3.9], [11.6, 2.4, 12.1], BLACK)]
M['heiligenschein'] = [el([3, 3, 3], [13, 3.8, 4.2], HALO), el([3, 3, 11.8], [13, 3.8, 13], HALO), el([3, 3, 4.2], [4.2, 3.8, 11.8], HALO), el([11.8, 3, 4.2], [13, 3.8, 11.8], HALO)]
M['hasenohren'] = [el([4.5, 0, 7.5], [6.5, 8, 8.5], WHITE), el([9.5, 0, 7.5], [11.5, 8, 8.5], WHITE), el([5, 1, 7.4], [6, 7, 7.5], PINK), el([10, 1, 7.4], [11, 7, 7.5], PINK)]
# Rücken (Mitte Rücken = 0,0,0 → z>8 hinter dem Spieler)
M['rucksack'] = [el([3, -6, 10], [13, 6, 15], LEATHER), el([4, -2, 15], [12, 3, 16.5], BROWN), el([3, 6, 10], [13, 7, 15], BROWN), el([7.4, 0, 16.4], [8.6, 1.5, 16.8], GOLD)]
M['engelsfluegel'] = [el([8, -4, 10], [9, 8, 11], WHITE), el([9, -2, 10.5], [20, 7, 11.5], WHITE, {"angle": 22.5, "axis": "y", "origin": [8, 0, 10]}),
                      el([-4, -2, 10.5], [7, 7, 11.5], WHITE, {"angle": -22.5, "axis": "y", "origin": [8, 0, 10]}),
                      el([11, -6, 10.6], [18, -2, 11.4], WHITE, {"angle": 22.5, "axis": "y", "origin": [8, 0, 10]}),
                      el([-2, -6, 10.6], [5, -2, 11.4], WHITE, {"angle": -22.5, "axis": "y", "origin": [8, 0, 10]})]
M['jetpack'] = [el([3, -5, 10], [7, 6, 14], SILVER), el([9, -5, 10], [13, 6, 14], SILVER), el([7, -2, 10.5], [9, 4, 12], IRON),
                el([3.5, -7, 10.5], [6.5, -5, 13.5], DARK), el([9.5, -7, 10.5], [12.5, -5, 13.5], DARK), el([4, -9, 11], [6, -7, 13], ORANGE), el([10, -9, 11], [12, -7, 13], ORANGE)]
M['drachenfluegel'] = [el([8, -2, 10], [9, 6, 11], DARK), el([9, -3, 10.5], [22, 9, 11], DGREEN, {"angle": 22.5, "axis": "y", "origin": [8, 0, 10]}),
                       el([-6, -3, 10.5], [7, 9, 11], DGREEN, {"angle": -22.5, "axis": "y", "origin": [8, 0, 10]}),
                       el([9, 8, 10.4], [22, 9.5, 11.1], DARK, {"angle": 22.5, "axis": "y", "origin": [8, 0, 10]}),
                       el([-6, 8, 10.4], [7, 9.5, 11.1], DARK, {"angle": -22.5, "axis": "y", "origin": [8, 0, 10]})]

# Rücken-Modelle um z=8 zentrieren (die Position hinter dem Spieler setzt Java)
for n in ['rucksack', 'engelsfluegel', 'jetpack', 'drachenfluegel']:
    zs = [v for e in M[n] for v in (e['from'][2], e['to'][2])]
    shift = 8 - (min(zs) + max(zs)) / 2
    for e in M[n]:
        e['from'][2] += shift; e['to'][2] += shift
        if 'rotation' in e: e['rotation']['origin'][2] += shift

ORDER = ['zylinder', 'krone', 'wikinger', 'zauberhut', 'partyhut', 'cowboy', 'heiligenschein', 'hasenohren',
         'rucksack', 'engelsfluegel', 'jetpack', 'drachenfluegel']
DISPLAY = {"gui": {"rotation": [25, 135, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]}, "ground": {"scale": [0.4, 0.4, 0.4]},
           "fixed": {"scale": [0.6, 0.6, 0.6]}}
for n in ORDER:
    json.dump({"textures": {"t": "worldevolution:item/cosmetic/palette", "particle": "worldevolution:item/cosmetic/palette"},
               "elements": M[n], "display": DISPLAY}, open(os.path.join(MOD, n + '.json'), 'w'), indent=1)

p = os.path.join(OUT, 'assets/minecraft/items/paper.json')
data = json.load(open(p))
ex = [e for e in data['model']['entries'] if not (7000 <= e['threshold'] < 8000)]
ex += [{"threshold": 7000 + i, "model": {"type": "minecraft:model", "model": "worldevolution:cosmetic/" + n}} for i, n in enumerate(ORDER)]
ex.sort(key=lambda e: e['threshold'])
data['model']['entries'] = ex
json.dump(data, open(p, 'w'), indent=2)
print('cosmetics ok', len(ORDER))
