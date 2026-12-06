"""Moderne Menü-Hintergründe (Font-Glyphen im Inventartitel, wie bei Wynncraft).

python3 tools/pack/gui.py <resourcepack-ordner>
Erzeugt assets/worldevolution/textures/gui/*.png und assets/worldevolution/font/gui.json.
Glyphen: \\uE500+rows (menu1..6), \\uE510 select, \\uE511 profiles; \\uF001 = -8 px, \\uF002 = -169 px.
"""
import json, os, sys, random
from PIL import Image, ImageDraw

OUT = sys.argv[1]
TEX = os.path.join(OUT, 'assets/worldevolution/textures/gui')
os.makedirs(TEX, exist_ok=True)
W = 176

BG_TOP = (24, 26, 40)
BG_BOT = (33, 36, 56)
EDGE = (10, 11, 18)
HILITE = (70, 76, 112)
SLOT = (40, 44, 70)
SLOT_EDGE = (14, 15, 24)
SLOT_HI = (58, 63, 98)
CYAN = (0, 212, 255)
PURPLE = (123, 47, 247)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(len(a)))


def panel(h):
    im = Image.new('RGBA', (W, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for y in range(h):
        d.line([(0, y), (W - 1, y)], fill=lerp(BG_TOP, BG_BOT, y / h) + (255,))
    # Kopfzeile mit Verlauf
    for x in range(W):
        c = lerp(CYAN, PURPLE, x / W)
        for y in range(0, 15):
            a = 120 if y < 14 else 255
            im.putpixel((x, y), lerp(BG_TOP, c, 0.35 if y < 14 else 0.9) + (255,))
    # Rahmen mit abgerundeten Ecken
    d.rounded_rectangle([0, 0, W - 1, h - 1], radius=5, outline=EDGE + (255,), width=2)
    d.rounded_rectangle([2, 2, W - 3, h - 3], radius=4, outline=HILITE + (140,), width=1)
    # Ecken transparent
    for (cx, cy) in ((0, 0), (W - 1, 0), (0, h - 1), (W - 1, h - 1)):
        for dx in range(3):
            for dy in range(3 - dx):
                im.putpixel((abs(cx - dx), abs(cy - dy)), (0, 0, 0, 0))
    return im


def slot(im, x, y, glow=None):
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([x, y, x + 17, y + 17], radius=3, fill=SLOT + (255,), outline=SLOT_EDGE + (255,))
    d.line([(x + 2, y + 1), (x + 15, y + 1)], fill=SLOT_HI + (255,))
    if glow:
        d.rounded_rectangle([x - 1, y - 1, x + 18, y + 18], radius=4, outline=glow + (255,), width=1)


def player_inv(im, h):
    d = ImageDraw.Draw(im)
    y0 = h - 83
    d.line([(6, y0 - 12), (W - 7, y0 - 12)], fill=HILITE + (160,))
    for r in range(3):
        for c in range(9):
            slot(im, 7 + c * 18, y0 + r * 18)
    for c in range(9):
        slot(im, 7 + c * 18, h - 25)


def container_slots(im, rows, skip=()):
    for r in range(rows):
        for c in range(9):
            if r * 9 + c in skip:
                continue
            slot(im, 7 + c * 18, 17 + r * 18)


glyphs = []
# ── generische Menüs 1–6 Reihen ──
for rows in range(1, 7):
    h = 114 + rows * 18
    im = panel(h)
    container_slots(im, rows)
    player_inv(im, h)
    im.save(os.path.join(TEX, f'menu{rows}.png'))
    glyphs.append((f'menu{rows}', chr(0xE500 + rows), h))


def clouds(im, box, color, n, seed):
    rnd = random.Random(seed)
    d = ImageDraw.Draw(im)
    x0, y0, x1, y1 = box
    for _ in range(n):
        cx, cy = rnd.randint(x0, x1), rnd.randint(y0, y1)
        r = rnd.randint(3, 7)
        d.ellipse([cx - r, cy - r // 2, cx + r, cy + r // 2], fill=color)


def card(im, box, top, bottom, radius=5):
    x0, y0, x1, y1 = box
    layer = Image.new('RGBA', im.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for y in range(y0, y1 + 1):
        d.line([(x0, y), (x1, y)], fill=lerp(top, bottom, (y - y0) / max(1, y1 - y0)) + (255,))
    mask = Image.new('L', im.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle(box, radius=radius, fill=255)
    im.paste(layer, (0, 0), mask)
    ImageDraw.Draw(im).rounded_rectangle(box, radius=radius, outline=EDGE + (255,), width=1)


# ── Startwahl / Welten (3 Reihen): zwei Karten Skyblock | Citybuild ──
h = 114 + 3 * 18
im = panel(h)
# Skyblock-Karte links (Spalten 0–3)
card(im, (7, 17, 78, 70), (120, 170, 255), (190, 175, 255))
clouds(im, (10, 45, 75, 68), (255, 255, 255, 200), 14, 1)
dd = ImageDraw.Draw(im)
dd.polygon([(12, 24), (32, 24), (28, 30), (16, 30)], fill=(110, 214, 176, 255))      # schwebende Insel
dd.polygon([(16, 30), (28, 30), (22, 38)], fill=(110, 110, 125, 255))
dd.polygon([(62, 52), (74, 52), (71, 56), (65, 56)], fill=(110, 214, 176, 255))
dd.polygon([(65, 56), (71, 56), (68, 61)], fill=(110, 110, 125, 255))
# Citybuild-Karte rechts (Spalten 5–8)
card(im, (97, 17, 168, 70), (255, 170, 90), (120, 60, 140))
rnd = random.Random(7)
x = 99
while x < 166:
    bw = rnd.randint(5, 9)
    bh = rnd.randint(12, 34)
    dd.rectangle([x, 70 - bh, x + bw, 69], fill=(35, 30, 55, 255))
    for wy in range(70 - bh + 3, 66, 4):
        for wx in range(x + 2, x + bw - 1, 3):
            if rnd.random() < 0.5:
                dd.point((wx, wy), fill=(255, 220, 120, 255))
    x += bw + 1
# Mitte
card(im, (80, 30, 95, 57), (50, 54, 84), (40, 44, 70), radius=3)
for i, gx in ((11, 43), (13, 79), (15, 115)):
    slot(im, gx, 35, glow=(255, 255, 255))
player_inv(im, h)
im.save(os.path.join(TEX, 'select.png'))
glyphs.append(('select', '', h))

# ── Profile (4 Reihen): 5 Charakter-Karten ──
h = 114 + 4 * 18
im = panel(h)
colors = [((0, 212, 255), (40, 60, 120)), ((123, 47, 247), (50, 30, 90)), ((255, 170, 0), (90, 50, 20)),
          ((61, 220, 132), (20, 80, 50)), ((255, 77, 109), (90, 20, 40))]
for i, col in enumerate(range(2, 7)):
    x0 = 7 + col * 18
    card(im, (x0, 25, x0 + 17, 70), colors[i][0], colors[i][1], radius=3)
    slot(im, x0, 35, glow=(255, 255, 255))
slot(im, 7 + 4 * 18, 17)          # Info oben (Slot 4)
slot(im, 7 + 4 * 18, 17 + 3 * 18)  # Schließen (Slot 31)
player_inv(im, h)
im.save(os.path.join(TEX, 'profiles.png'))
glyphs.append(('profiles', '', h))

# ── Font ──
providers = [{"type": "space", "advances": {"": -8, "": -169}}]
for name, ch, gh in glyphs:
    providers.append({"type": "bitmap", "file": f"worldevolution:gui/{name}.png", "ascent": 13, "height": gh, "chars": [ch]})
os.makedirs(os.path.join(OUT, 'assets/worldevolution/font'), exist_ok=True)
json.dump({"providers": providers}, open(os.path.join(OUT, 'assets/worldevolution/font/gui.json'), 'w'), indent=2)
print('ok', [g[0] for g in glyphs])
