"""Möbel (3D aus Quadern) + Erfolgs-Medaillen.

python3 tools/pack/furniture.py <resourcepack-ordner>   (NACH npcmodels.py ausführen)
custom_model_data auf PAPER: 6000+i = Möbel (Reihenfolge = Furniture.TYPES in Java!) · 6500+t = Medaille (Bronze…Diamant)
"""
import json, os, random, sys
from PIL import Image, ImageDraw

OUT = sys.argv[1]
TEX = os.path.join(OUT, 'assets/worldevolution/textures/item/furniture')
MOD = os.path.join(OUT, 'assets/worldevolution/models/furniture')
os.makedirs(TEX, exist_ok=True); os.makedirs(MOD, exist_ok=True)

# Farbfelder (4×4 Pixel je Feld)
PAL = [(92, 60, 36), (176, 132, 82), (170, 40, 45), (235, 232, 222), (50, 80, 160), (70, 140, 60), (180, 95, 60), (130, 130, 138),
       (255, 230, 140), (30, 30, 34), (120, 70, 40), (60, 110, 170), (220, 180, 50), (110, 110, 115), (190, 225, 240), (250, 140, 30)]
im = Image.new('RGBA', (16, 16))
rnd = random.Random(7)
for i, c in enumerate(PAL):
    cx, cy = (i % 4) * 4, (i // 4) * 4
    for x in range(4):
        for y in range(4):
            n = rnd.randint(-9, 9)
            im.putpixel((cx + x, cy + y), tuple(max(0, min(255, v + n)) for v in c) + (255,))
im.save(os.path.join(TEX, 'palette.png'))

DW, LW, RED, WHITE, BLUE, LEAF, POT, IRON, LIGHT, BLACK, LEATHER, BOOK, GOLD, STONE, GLASS, FLAME = range(16)


def el(fr, to, cell):
    cx, cy = (cell % 4) * 4, (cell // 4) * 4
    uv = [cx + 0.5, cy + 0.5, cx + 3.5, cy + 3.5]
    return {"from": fr, "to": to, "faces": {f: {"uv": uv, "texture": "#t"} for f in ("north", "south", "east", "west", "up", "down")}}


def legs(x0, z0, x1, z1, h, cell=DW, t=1.5):
    return [el([x0, 0, z0], [x0 + t, h, z0 + t], cell), el([x1 - t, 0, z0], [x1, h, z0 + t], cell),
            el([x0, 0, z1 - t], [x0 + t, h, z1], cell), el([x1 - t, 0, z1 - t], [x1, h, z1], cell)]


F = {}
F['stuhl'] = legs(3, 3, 13, 13, 7) + [el([3, 7, 3], [13, 8.5, 13], LW), el([3, 8.5, 11.5], [13, 20, 13], DW), el([4.5, 12, 11], [11.5, 18, 11.5], LW)]
F['tisch'] = legs(1, 1, 15, 15, 14) + [el([0, 14, 0], [16, 16, 16], LW)]
F['sofa'] = [el([-8, 0, 2], [24, 3, 14], DW), el([-8, 3, 2], [24, 8, 14], RED), el([-8, 8, 11], [24, 17, 14], RED),
             el([-8, 3, 2], [-5, 12, 14], RED), el([21, 3, 2], [24, 12, 14], RED), el([-5, 8, 3], [8, 9, 11], WHITE), el([8, 8, 3], [21, 9, 11], WHITE)]
F['bett'] = [el([0, 0, -8], [16, 5, 24], DW), el([0.5, 5, -7.5], [15.5, 8, 23.5], WHITE), el([0.5, 8, -7.5], [15.5, 8.6, 14], BLUE),
             el([2, 8, 16.5], [14, 10, 22.5], WHITE), el([0, 5, 23], [16, 16, 24.5], DW), el([0, 5, -8.5], [16, 10, -7.5], DW)]
F['stehlampe'] = [el([5, 0, 5], [11, 1, 11], IRON), el([7.5, 1, 7.5], [8.5, 24, 8.5], IRON), el([3.5, 22, 3.5], [12.5, 30, 12.5], LIGHT)]
F['tischlampe'] = [el([6, 0, 6], [10, 1, 10], GOLD), el([7.5, 1, 7.5], [8.5, 6, 8.5], GOLD), el([5, 6, 5], [11, 11, 11], LIGHT)]
F['regal'] = [el([0, 0, 8], [16, 32, 16], DW)] + [el([1, 1 + y * 7.5, 7.5], [15, 1.5 + y * 7.5, 15.5], LW) for y in range(4)] \
    + [el([1.5 + i * 2.3, 1.5 + y * 7.5, 9], [3.3 + i * 2.3, 6.5 + y * 7.5, 15], [RED, BOOK, LEAF, GOLD, BLUE, LEATHER][(i + y) % 6]) for y in range(3) for i in range(6)]
F['schrank'] = [el([0, 0, 4], [16, 30, 16], LEATHER), el([0.5, 1, 3.5], [7.8, 29, 4], LW), el([8.2, 1, 3.5], [15.5, 29, 4], LW),
                el([6.5, 14, 3], [7.3, 17, 3.5], GOLD), el([8.7, 14, 3], [9.5, 17, 3.5], GOLD)]
F['pflanze'] = [el([4, 0, 4], [12, 7, 12], POT), el([4.5, 6.5, 4.5], [11.5, 7, 11.5], LEATHER), el([7.5, 7, 7.5], [8.5, 12, 8.5], LEAF),
                el([3, 11, 3], [13, 19, 13], LEAF), el([5, 18, 5], [11, 23, 11], LEAF)]
F['teppich'] = [el([-8, 0, -8], [24, 0.6, 24], RED), el([-6, 0.6, -6], [22, 0.7, 22], GOLD), el([-5, 0.7, -5], [21, 0.8, 21], RED)]
F['kamin'] = [el([0, 0, 8], [16, 24, 16], STONE), el([-2, 14, 6], [18, 16, 16], STONE), el([3, 0, 6], [13, 1, 8], STONE),
              el([3, 1, 7.5], [13, 11, 8], BLACK), el([5, 1, 7], [11, 6, 7.5], FLAME), el([5, 5, 7], [11, 6, 7.5], LIGHT), el([4, 26, 10], [12, 32, 14], STONE)]
F['fass'] = [el([2, 0, 2], [14, 16, 14], LW), el([1.5, 2, 1.5], [14.5, 3, 14.5], IRON), el([1.5, 13, 1.5], [14.5, 14, 14.5], IRON), el([3, 16, 3], [13, 16.3, 13], DW)]
F['standuhr'] = [el([3, 0, 6], [13, 30, 13], DW), el([4, 20, 5.5], [12, 28, 6], WHITE), el([7.6, 22, 5], [8.4, 26, 5.5], BLACK),
                 el([6, 6, 5.5], [10, 18, 6], GLASS), el([7.5, 8, 5.2], [8.5, 14, 5.6], GOLD)]
F['bank'] = [el([-8, 0, 3], [-6, 7, 13], IRON), el([22, 0, 3], [24, 7, 13], IRON), el([-8, 7, 2], [24, 8.5, 13], LW),
             el([-8, 8.5, 12], [24, 16, 13.5], LW), el([-8, 11, 11.5], [24, 12, 12], DW)]
F['laterne'] = [el([7, 0, 7], [9, 20, 9], BLACK), el([5, 20, 5], [11, 21, 11], BLACK), el([5.5, 21, 5.5], [10.5, 27, 10.5], LIGHT),
                el([5, 27, 5], [11, 28.5, 11], BLACK), el([4, 0, 4], [12, 1, 12], BLACK)]
F['kiste'] = [el([1, 0, 1], [15, 12, 15], LW), el([0.5, 0, 0.5], [2, 12, 2], DW), el([14, 0, 0.5], [15.5, 12, 2], DW),
              el([0.5, 0, 14], [2, 12, 15.5], DW), el([14, 0, 14], [15.5, 12, 15.5], DW), el([0.5, 5.5, 0.5], [15.5, 6.5, 15.5], DW)]

ORDER = ['stuhl', 'tisch', 'sofa', 'bett', 'stehlampe', 'tischlampe', 'regal', 'schrank', 'pflanze', 'teppich', 'kamin', 'fass',
         'standuhr', 'bank', 'laterne', 'kiste']
DISPLAY = {"gui": {"rotation": [25, 135, 0], "translation": [0, -2, 0], "scale": [0.5, 0.5, 0.5]},
           "ground": {"scale": [0.4, 0.4, 0.4]}, "fixed": {"scale": [0.5, 0.5, 0.5]},
           "thirdperson_righthand": {"scale": [0.3, 0.3, 0.3]}, "firstperson_righthand": {"scale": [0.3, 0.3, 0.3]}}
for n in ORDER:
    json.dump({"textures": {"t": "worldevolution:item/furniture/palette", "particle": "worldevolution:item/furniture/palette"},
               "elements": F[n], "display": DISPLAY}, open(os.path.join(MOD, n + '.json'), 'w'), indent=1)

# Medaillen (2D)
MEDALS = [('bronze', (205, 127, 50)), ('silber', (200, 205, 215)), ('gold', (250, 200, 50)), ('platin', (150, 230, 220)), ('diamant', (90, 220, 255))]
for name, c in MEDALS:
    m = Image.new('RGBA', (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(m)
    d.polygon([(9, 0), (15, 0), (17, 10), (13, 12)], fill=(180, 30, 40))
    d.polygon([(23, 0), (17, 0), (15, 10), (19, 12)], fill=(40, 70, 170))
    dark = tuple(int(v * 0.6) for v in c)
    d.ellipse([5, 9, 27, 31], fill=dark)
    d.ellipse([7, 11, 25, 29], fill=c)
    light = tuple(min(255, int(v * 1.25 + 30)) for v in c)
    # Stern
    import math
    pts = []
    for k in range(10):
        r = 6 if k % 2 == 0 else 2.6
        a = -math.pi / 2 + k * math.pi / 5
        pts.append((16 + r * math.cos(a), 20 + r * math.sin(a)))
    d.polygon(pts, fill=light)
    d.arc([8, 12, 24, 28], 200, 300, fill=(255, 255, 255, 180), width=1)
    m.save(os.path.join(TEX, 'medal_' + name + '.png'))
    json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "worldevolution:item/furniture/medal_" + name}},
              open(os.path.join(MOD, 'medal_' + name + '.json'), 'w'))

p = os.path.join(OUT, 'assets/minecraft/items/paper.json')
data = json.load(open(p))
ex = [e for e in data['model']['entries'] if not (6000 <= e['threshold'] < 7000)]
ex += [{"threshold": 6000 + i, "model": {"type": "minecraft:model", "model": "worldevolution:furniture/" + n}} for i, n in enumerate(ORDER)]
ex += [{"threshold": 6500 + i, "model": {"type": "minecraft:model", "model": "worldevolution:furniture/medal_" + n}} for i, (n, _) in enumerate(MEDALS)]
ex.sort(key=lambda e: e['threshold'])
data['model']['entries'] = ex
json.dump(data, open(p, 'w'), indent=2)

if len(sys.argv) > 2:   # Vorschau
    print('preview skipped')
print('furniture ok', len(ORDER))
