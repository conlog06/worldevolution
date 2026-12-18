"""HD-Menü-Hintergründe (4-fache Auflösung, wie Wynncraft): Startwahl + Banner-Menüs.

python3 tools/pack/gui2.py <resourcepack-ordner>   (nach gui.py ausführen – erweitert font/gui.json)
Glyphen: \\uE512 start (6 Reihen), \\uE520.. Banner-Menüs (6 Reihen, oberste Reihe = Bild).
"""
import json, math, os, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

OUT = sys.argv[1]
TEX = os.path.join(OUT, 'assets/worldevolution/textures/gui')
FONT_JSON = os.path.join(OUT, 'assets/worldevolution/font/gui.json')
S = 4                     # Auflösung pro GUI-Pixel
W = 176
ROWS = 6
H = 114 + ROWS * 18       # 222 GUI-Pixel
BOLD = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
REG = '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'

EDGE = (10, 11, 18)
BG_TOP = (22, 24, 38)
BG_BOT = (31, 34, 54)
SLOT = (40, 44, 70)
SLOT_EDGE = (14, 15, 24)
SLOT_HI = (60, 66, 104)
HILITE = (72, 78, 116)


def lerp(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(len(a)))


def font(size, bold=True):
    return ImageFont.truetype(BOLD if bold else REG, size)


def gradient(w, h, top, bottom):
    im = Image.new('RGBA', (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        d.line([(0, y), (w, y)], fill=lerp(top, bottom, y / max(1, h - 1)) + (255,))
    return im


def rounded_mask(w, h, r):
    m = Image.new('L', (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=255)
    return m


def base_panel():
    im = gradient(W * S, H * S, BG_TOP, BG_BOT)
    d = ImageDraw.Draw(im)
    rnd = random.Random(3)
    for _ in range(260):  # leichte Textur
        x, y = rnd.randrange(W * S), rnd.randrange(H * S)
        c = rnd.randint(-6, 6)
        px = im.getpixel((x, y))
        d.point((x, y), fill=(max(0, px[0] + c), max(0, px[1] + c), max(0, px[2] + c), 255))
    out = Image.new('RGBA', im.size, (0, 0, 0, 0))
    out.paste(im, (0, 0), rounded_mask(W * S, H * S, 6 * S))
    d = ImageDraw.Draw(out)
    d.rounded_rectangle([0, 0, W * S - 1, H * S - 1], radius=6 * S, outline=EDGE + (255,), width=2 * S)
    d.rounded_rectangle([2 * S, 2 * S, W * S - 2 * S - 1, H * S - 2 * S - 1], radius=5 * S, outline=HILITE + (150,), width=S)
    return out


def slot(im, gx, gy, tint=None):
    d = ImageDraw.Draw(im)
    x, y = gx * S, gy * S
    d.rounded_rectangle([x, y, x + 18 * S - 1, y + 18 * S - 1], radius=3 * S, fill=(tint or SLOT) + (235,), outline=SLOT_EDGE + (255,), width=S)
    d.line([(x + 3 * S, y + S + 1), (x + 15 * S, y + S + 1)], fill=SLOT_HI + (255,), width=S)


def player_inv(im):
    y0 = H - 83
    d = ImageDraw.Draw(im)
    d.line([(6 * S, (y0 - 6) * S), ((W - 7) * S, (y0 - 6) * S)], fill=HILITE + (150,), width=S)
    for r in range(3):
        for c in range(9):
            slot(im, 7 + c * 18, y0 + r * 18)
    for c in range(9):
        slot(im, 7 + c * 18, H - 25)


def shadow_text(d, xy, text, f, fill, anchor='mm', shadow=(0, 0, 0, 170), off=None):
    off = off or max(2, f.size // 12)
    d.text((xy[0] + off, xy[1] + off), text, font=f, fill=shadow, anchor=anchor)
    d.text(xy, text, font=f, fill=fill, anchor=anchor)


def card(im, box_gui, art, radius=4):
    x0, y0, x1, y1 = [v * S for v in box_gui]
    w, h = x1 - x0, y1 - y0
    art = art.resize((w, h), Image.LANCZOS) if art.size != (w, h) else art
    im.paste(art, (x0, y0), rounded_mask(w, h, radius * S))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([x0, y0, x1 - 1, y1 - 1], radius=radius * S, outline=EDGE + (255,), width=S)
    d.rounded_rectangle([x0 + S, y0 + S, x1 - S - 1, y1 - S - 1], radius=(radius - 1) * S, outline=(255, 255, 255, 60), width=1)


# ── Kunst: Skyblock ────────────────────────────────
def cloud(d, cx, cy, r, color):
    for dx, dy, rr in ((0, 0, 1.0), (-0.9, 0.25, 0.7), (0.9, 0.25, 0.75), (-0.45, -0.35, 0.65), (0.5, -0.3, 0.6)):
        R = r * rr
        d.ellipse([cx + dx * r - R, cy + dy * r - R * 0.75, cx + dx * r + R, cy + dy * r + R * 0.75], fill=color)


def island(d, cx, cy, w, grass=(96, 196, 80), dirt=(122, 84, 52), stone=(96, 96, 110), tree=True):
    h = w * 0.18
    d.polygon([(cx - w / 2, cy), (cx + w / 2, cy), (cx + w * 0.3, cy + h * 1.6), (cx + w * 0.05, cy + h * 3.2), (cx - w * 0.25, cy + h * 1.8)], fill=dirt)
    d.polygon([(cx - w * 0.2, cy + h * 1.8), (cx + w * 0.2, cy + h * 1.7), (cx + w * 0.05, cy + h * 3.2)], fill=stone)
    d.rectangle([cx - w / 2, cy - h * 0.55, cx + w / 2, cy + h * 0.15], fill=grass)
    d.rectangle([cx - w / 2, cy - h * 0.55, cx + w / 2, cy - h * 0.3], fill=lerp(grass, (255, 255, 255), 0.25))
    if tree:
        tx = cx - w * 0.22
        d.rectangle([tx - w * 0.025, cy - h * 2.4, tx + w * 0.025, cy - h * 0.5], fill=(110, 78, 46))
        d.ellipse([tx - w * 0.14, cy - h * 3.9, tx + w * 0.14, cy - h * 1.9], fill=(52, 140, 60))
        d.ellipse([tx - w * 0.09, cy - h * 3.7, tx + w * 0.06, cy - h * 2.6], fill=(80, 170, 80))
    # OneBlock
    bx = cx + w * 0.18
    s = w * 0.11
    d.rectangle([bx - s, cy - h * 0.55 - s * 2, bx + s, cy - h * 0.55], fill=(124, 92, 58))
    d.rectangle([bx - s, cy - h * 0.55 - s * 2, bx + s, cy - h * 0.55 - s * 1.5], fill=(108, 200, 84))


def art_skyblock(w, h):
    im = gradient(w, h, (92, 160, 255), (176, 150, 255))
    d = ImageDraw.Draw(im, 'RGBA')
    d.ellipse([w * 0.66, h * 0.06, w * 0.86, h * 0.06 + w * 0.2], fill=(255, 240, 170, 255))
    for i in range(10):
        a = i / 10 * math.tau
        d.line([(w * 0.76, h * 0.06 + w * 0.1), (w * 0.76 + math.cos(a) * w * 0.17, h * 0.06 + w * 0.1 + math.sin(a) * w * 0.17)], fill=(255, 240, 170, 70), width=3)
    rnd = random.Random(5)
    for _ in range(9):
        cloud(d, rnd.uniform(0, w), rnd.uniform(h * 0.45, h * 0.95), rnd.uniform(w * 0.05, w * 0.1), (255, 255, 255, rnd.randint(150, 220)))
    island(d, w * 0.5, h * 0.42, w * 0.62)
    island(d, w * 0.16, h * 0.2, w * 0.2, tree=False)
    island(d, w * 0.86, h * 0.62, w * 0.18, tree=False)
    for _ in range(4):
        cloud(d, rnd.uniform(0, w), rnd.uniform(h * 0.78, h), rnd.uniform(w * 0.08, w * 0.13), (255, 255, 255, 235))
    shade = gradient(w, int(h * 0.36), (0, 0, 0), (0, 0, 0))
    shade.putalpha(Image.linear_gradient('L').resize(shade.size).point(lambda v: int(v * 0.75)))
    im.alpha_composite(shade, (0, h - shade.size[1]))
    shadow_text(d, (w / 2, h * 0.79), 'SKYBLOCK', font(int(w * 0.13)), (255, 255, 255, 255))
    shadow_text(d, (w / 2, h * 0.9), 'Ein Block. Unendlich viel Himmel.', font(int(w * 0.045), False), (220, 230, 255, 255))
    return im


def art_city(w, h):
    im = gradient(w, h, (255, 160, 90), (110, 50, 140))
    d = ImageDraw.Draw(im, 'RGBA')
    d.ellipse([w * 0.12, h * 0.14, w * 0.36, h * 0.14 + w * 0.24], fill=(255, 220, 140, 255))
    rnd = random.Random(11)
    # ferne Skyline
    x = 0
    while x < w:
        bw, bh = rnd.uniform(w * 0.05, w * 0.1), rnd.uniform(h * 0.15, h * 0.35)
        d.rectangle([x, h * 0.72 - bh, x + bw, h], fill=(150, 70, 120, 200))
        x += bw + 2
    # Palast in der Mitte
    cx, base = w * 0.5, h * 0.72
    d.rectangle([cx - w * 0.2, base - h * 0.18, cx + w * 0.2, h], fill=(70, 34, 80, 255))
    d.ellipse([cx - w * 0.11, base - h * 0.36, cx + w * 0.11, base - h * 0.12], fill=(70, 34, 80, 255))
    d.polygon([(cx - w * 0.012, base - h * 0.44), (cx + w * 0.012, base - h * 0.44), (cx, base - h * 0.5)], fill=(255, 210, 120, 255))
    d.rectangle([cx - w * 0.006, base - h * 0.44, cx + w * 0.006, base - h * 0.35], fill=(70, 34, 80, 255))
    for t in (-0.17, 0.17):
        d.rectangle([cx + w * t - w * 0.03, base - h * 0.3, cx + w * t + w * 0.03, h], fill=(70, 34, 80, 255))
        d.polygon([(cx + w * t - w * 0.04, base - h * 0.3), (cx + w * t + w * 0.04, base - h * 0.3), (cx + w * t, base - h * 0.4)], fill=(90, 40, 100, 255))
    # nahe Häuser
    x = 0
    while x < w:
        bw, bh = rnd.uniform(w * 0.07, w * 0.12), rnd.uniform(h * 0.08, h * 0.2)
        if abs(x + bw / 2 - cx) > w * 0.22:
            d.rectangle([x, h * 0.78 - bh, x + bw, h], fill=(40, 20, 52, 255))
            d.polygon([(x - 2, h * 0.78 - bh), (x + bw + 2, h * 0.78 - bh), (x + bw / 2, h * 0.78 - bh - bw * 0.5)], fill=(52, 26, 64, 255))
            for wy in range(int(h * 0.78 - bh + 6), int(h * 0.9), 10):
                for wx in range(int(x + 4), int(x + bw - 4), 8):
                    if rnd.random() < 0.55:
                        d.rectangle([wx, wy, wx + 3, wy + 4], fill=(255, 210, 110, 255))
        x += bw + 1
    for wy in range(int(base - h * 0.15), int(h * 0.95), 9):
        for wx in range(int(cx - w * 0.18), int(cx + w * 0.18), 9):
            if rnd.random() < 0.4:
                d.rectangle([wx, wy, wx + 3, wy + 4], fill=(255, 220, 130, 255))
    shade = Image.new('RGBA', (w, int(h * 0.36)), (0, 0, 0, 0))
    shade.putalpha(Image.linear_gradient('L').resize(shade.size).point(lambda v: int(v * 0.8)))
    im.alpha_composite(shade, (0, h - shade.size[1]))
    shadow_text(d, (w / 2, h * 0.79), 'CITYBUILD', font(int(w * 0.13)), (255, 255, 255, 255))
    shadow_text(d, (w / 2, h * 0.9), 'Dein Grundstück in TempestCity.', font(int(w * 0.045), False), (255, 225, 200, 255))
    return im


def make_start():
    im = base_panel()
    d = ImageDraw.Draw(im, 'RGBA')
    # Karten über Reihe 0–4: links Spalten 0–3, rechts 5–8
    cw, ch = 4 * 18 * S, 5 * 18 * S
    card(im, (7, 17, 7 + 72, 17 + 90), art_skyblock(cw, ch), radius=5)
    card(im, (97, 17, 97 + 72, 17 + 90), art_city(cw, ch), radius=5)
    # Mitte: „ODER“-Medaillon
    cx, cy = 88 * S, 62 * S
    d.ellipse([cx - 9 * S, cy - 9 * S, cx + 9 * S, cy + 9 * S], fill=(26, 28, 44, 255), outline=(255, 215, 120, 255), width=S)
    shadow_text(d, (cx, cy), 'ODER', font(int(4.2 * S)), (255, 225, 140, 255))
    for yy in (24, 100):
        d.line([(cx, yy * S), (cx, (cy - 11 * S) if yy < 60 else (cy + 11 * S))], fill=(255, 215, 120, 120), width=S)
    # untere Leiste (Reihe 5): Info-Slot Mitte
    d.rounded_rectangle([7 * S, 109 * S, 169 * S, 124 * S], radius=3 * S, fill=(18, 20, 32, 230), outline=EDGE + (255,), width=S)
    shadow_text(d, (52 * S, 116.5 * S), 'Die andere Welt schaltest', font(int(3.2 * S), False), (200, 205, 235, 255))
    shadow_text(d, (124 * S, 116.5 * S), 'du später frei – Fortschritt bleibt!', font(int(3.2 * S), False), (200, 205, 235, 255))
    slot(im, 79, 107)
    player_inv(im)
    return im


# ── Banner-Menüs ───────────────────────────────────
def build_banner(key, title, sub, top, bottom, motif):
    bw, bh = 162 * S, 29 * S
    art = gradient(bw, bh, top, bottom)
    d = ImageDraw.Draw(art, 'RGBA')
    motif(d, bw, bh)
    shade = Image.new('RGBA', (bw, bh), (0, 0, 0, 0))
    g = Image.linear_gradient('L').rotate(90, expand=True).resize((bw, bh))
    shade.putalpha(g.point(lambda v: int((255 - v) * 0.65)))
    art.alpha_composite(shade)
    d = ImageDraw.Draw(art, 'RGBA')
    shadow_text(d, (8 * S, 12 * S), title, font(int(8 * S)), (255, 255, 255, 255), anchor='lm')
    if sub:
        shadow_text(d, (8 * S, 22 * S), sub, font(int(3.4 * S), False), (232, 232, 248, 255), anchor='lm')
    im = base_panel()
    card(im, (7, 4, 169, 33), art, radius=4)
    for r in range(1, 6):
        for c in range(9):
            slot(im, 7 + c * 18, 17 + r * 18)
    player_inv(im)
    return im


def m_city(d, w, h):
    rnd = random.Random(2)
    x = w * 0.45
    while x < w:
        bw, bh = rnd.uniform(w * 0.03, w * 0.06), rnd.uniform(h * 0.3, h * 0.8)
        d.rectangle([x, h - bh, x + bw, h], fill=(40, 20, 60, 200))
        x += bw + 3
    cx = w * 0.78
    d.ellipse([cx - w * 0.05, h * 0.15, cx + w * 0.05, h * 0.75], fill=(60, 26, 80, 255))
    d.rectangle([cx - w * 0.09, h * 0.5, cx + w * 0.09, h], fill=(60, 26, 80, 255))


def m_clan(d, w, h):
    for i, x in enumerate((0.62, 0.74, 0.86)):
        col = [(200, 40, 60), (40, 110, 200), (230, 180, 40)][i]
        X = w * x
        d.rectangle([X - 2, h * 0.05, X + 2, h], fill=(80, 60, 40, 255))
        d.polygon([(X + 2, h * 0.1), (X + w * 0.07, h * 0.1), (X + w * 0.07, h * 0.75), (X + w * 0.035, h * 0.6), (X + 2, h * 0.75)], fill=col + (255,))
    cx, cy = w * 0.5, h * 0.5
    d.polygon([(cx - h * 0.3, cy - h * 0.38), (cx + h * 0.3, cy - h * 0.38), (cx + h * 0.3, cy + h * 0.05), (cx, cy + h * 0.42), (cx - h * 0.3, cy + h * 0.05)],
              fill=(255, 215, 120, 220), outline=(120, 80, 20, 255))


def m_arena(d, w, h):
    for i in range(14):
        x = w * 0.58 + i * w * 0.03
        d.rectangle([x, h * 0.35, x + w * 0.03, h], fill=(150, 100, 70, 230))
        d.ellipse([x, h * 0.25, x + w * 0.03, h * 0.45], fill=(150, 100, 70, 230))
        d.rectangle([x + w * 0.007, h * 0.45, x + w * 0.023, h * 0.85], fill=(40, 20, 20, 255))
    d.line([(w * 0.47, h * 0.15), (w * 0.53, h * 0.85)], fill=(220, 220, 235, 255), width=6)
    d.line([(w * 0.53, h * 0.15), (w * 0.47, h * 0.85)], fill=(220, 220, 235, 255), width=6)


def m_market(d, w, h):
    stripe = w * 0.03
    cols = [(220, 60, 60), (250, 245, 235)]
    for i in range(int(w * 0.6 / stripe)):
        x = w * 0.4 + i * stripe
        d.polygon([(x, 0), (x + stripe, 0), (x + stripe, h * 0.45), (x + stripe / 2, h * 0.55), (x, h * 0.45)], fill=cols[i % 2] + (255,))
    for i in range(6):
        x = w * 0.45 + i * w * 0.09
        d.ellipse([x, h * 0.65, x + w * 0.05, h * 0.95], fill=[(255, 150, 40), (240, 60, 60), (120, 200, 60)][i % 3] + (255,))


def m_pets(d, w, h):
    rnd = random.Random(4)
    for i in range(9):
        x, y = w * (0.4 + i * 0.065), h * (0.25 + (i % 2) * 0.4)
        r = h * 0.12
        d.ellipse([x - r, y - r * 0.8, x + r, y + r * 0.8], fill=(255, 255, 255, 120))
        for dx in (-0.9, -0.3, 0.3, 0.9):
            d.ellipse([x + dx * r - r * 0.32, y - r * 1.5, x + dx * r + r * 0.32, y - r * 0.9], fill=(255, 255, 255, 120))


def m_story(d, w, h):
    x0, x1 = w * 0.55, w * 0.95
    d.rounded_rectangle([x0, h * 0.15, x1, h * 0.85], radius=8, fill=(240, 222, 180, 255), outline=(120, 80, 40, 255), width=3)
    d.line([((x0 + x1) / 2, h * 0.15), ((x0 + x1) / 2, h * 0.85)], fill=(120, 80, 40, 255), width=3)
    for i in range(5):
        y = h * (0.28 + i * 0.11)
        d.line([(x0 + 10, y), ((x0 + x1) / 2 - 10, y)], fill=(150, 120, 80, 255), width=2)
        d.line([((x0 + x1) / 2 + 10, y), (x1 - 10, y)], fill=(150, 120, 80, 255), width=2)


def m_rent(d, w, h):
    for i in range(7):
        x = w * 0.42 + i * w * 0.08
        d.rectangle([x, h * 0.55, x + w * 0.07, h], fill=(110, 75, 45, 255))
        for k in range(3):
            d.line([(x, h * (0.62 + k * 0.12)), (x + w * 0.07, h * (0.62 + k * 0.12))], fill=(80, 55, 30, 255), width=2)
        d.ellipse([x + w * 0.02, h * 0.3, x + w * 0.05, h * 0.55], fill=(240, 200, 60, 255))


BANNERS = [
    ('stadt', '\ue520', 'TEMPESTCITY', 'Stadtführer & Reiseziele', (60, 90, 200), (150, 60, 170), m_city),
    ('clan', '\ue521', 'CLAN', 'Mitglieder · Bank · Tresor · Wettbewerb', (150, 40, 50), (60, 30, 90), m_clan),
    ('arena', '\ue522', 'KOLOSSEUM', 'Duelle & Monster-Wellen', (180, 90, 40), (90, 20, 30), m_arena),
    ('markt', '\ue523', 'MIETFLÄCHEN', 'Marktstände · Äcker · Waldstücke', (200, 120, 40), (110, 60, 30), m_market),
    ('pets', '\ue524', 'HAUSTIERE', 'Begleiter mit Bonus', (60, 160, 140), (40, 60, 130), m_pets),
    ('story', '\ue525', 'GESCHICHTE', 'Das Erbe des Himmels', (120, 80, 40), (50, 30, 70), m_story),
    ('rent', '\ue526', 'MEINE FLÄCHEN', 'Verwalten & Freunde', (90, 120, 50), (40, 70, 40), m_rent),
]

if __name__ == '__main__':
    os.makedirs(TEX, exist_ok=True)
    data = json.load(open(FONT_JSON))
    providers = [p for p in data['providers'] if not (p.get('type') == 'bitmap' and any(ord(c) >= 0xE512 for c in ''.join(p['chars'])))]
    im = make_start()
    im.save(os.path.join(TEX, 'start.png'))
    providers.append({"type": "bitmap", "file": "worldevolution:gui/start.png", "ascent": 13, "height": H, "chars": ['\ue512']})
    for key, ch, title, sub, top, bottom, motif in BANNERS:
        im = build_banner(key, title, sub, top, bottom, motif)
        im.save(os.path.join(TEX, f'b_{key}.png'))
        providers.append({"type": "bitmap", "file": f"worldevolution:gui/b_{key}.png", "ascent": 13, "height": H, "chars": [ch]})
    json.dump({"providers": providers}, open(FONT_JSON, 'w'), indent=2)
    print('ok start +', [b[0] for b in BANNERS])
