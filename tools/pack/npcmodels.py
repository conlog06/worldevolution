"""3D-NPC-Modelle (aus Quadern, 4 bewegliche Teile: Körper, Kopf, rechter Arm, linker Arm).

python3 tools/pack/npcmodels.py <resourcepack-ordner>   (NACH pets.py ausführen)
custom_model_data auf PAPER: 4000 + index*10 + teil (0 Körper, 1 Kopf, 2 Arm rechts, 3 Arm links)
Reihenfolge NAMES muss zu ModelNpcs.MODELS (Java) passen. Vorderseite = Norden (-Z).
Drehpunkte liegen bei (8,8,8): Körper = Hüfte, Kopf = Hals, Arm = Schulter.
"""
import json, os, random, sys
from PIL import Image

OUT = sys.argv[1]
TEX = os.path.join(OUT, 'assets/worldevolution/textures/item/npc')
MOD = os.path.join(OUT, 'assets/worldevolution/models/npc')
os.makedirs(TEX, exist_ok=True); os.makedirs(MOD, exist_ok=True)
NAMES = []
ALL = {}


def lighten(c, f=0.25): return tuple(int(v + (255 - v) * f) for v in c[:3])
def darken(c, f=0.25): return tuple(int(v * (1 - f)) for v in c[:3])


class Part:
    def __init__(self, pal):
        self.els, self.pal = [], pal

    def box(self, x0, y0, z0, x1, y1, z1, color, rot=None):
        color = tuple(color[:3])
        idx = self.pal.setdefault(color, len(self.pal))
        cx, cy = (idx % 8) * 2, (idx // 8) * 2
        uv = [cx + 0.5, cy + 0.5, cx + 1.5, cy + 1.5]
        e = {"from": [x0, y0, z0], "to": [x1, y1, z1],
             "faces": {f: {"uv": uv, "texture": "#t"} for f in ("north", "south", "east", "west", "up", "down")}}
        if rot: e["rotation"] = rot
        self.els.append(e)

    def sym(self, x0, y0, z0, x1, y1, z1, color):
        """gespiegelt links + rechts"""
        self.box(x0, y0, z0, x1, y1, z1, color)
        self.box(16 - x1, y0, z0, 16 - x0, y1, z1, color)


GOLD = (230, 190, 70)
WHITE = (245, 245, 245)
BLACK = (28, 28, 32)
STEEL = (185, 190, 200)
WOOD = (120, 84, 50)


def tool(p, kind):
    """Gegenstand in der rechten Hand (Arm-Teil, Hand bei y -2..0, zeigt nach vorn = -Z)."""
    if kind == 'sword':
        p.box(7.5, -1.8, 3.5, 8.5, -0.8, 6.5, WOOD); p.box(6.2, -2.2, 3, 9.8, -0.4, 3.8, GOLD)
        p.box(7.4, -2.0, -8, 8.6, -0.6, 3, STEEL); p.box(7.7, -1.7, -9.5, 8.3, -0.9, -8, lighten(STEEL))
    elif kind == 'hammer':
        p.box(7.5, -1.8, -2, 8.5, -0.8, 7, WOOD); p.box(6, -3.5, -5.5, 10, 1, -2, (90, 92, 100)); p.box(6.3, -3.2, -6, 9.7, 0.7, -5.5, STEEL)
    elif kind == 'staff':
        p.box(7.5, -9, 4.3, 8.5, 13, 5.3, WOOD); p.box(6.8, 13, 3.6, 9.2, 15.4, 6, (150, 90, 230)); p.box(7.3, 15.4, 4.1, 8.7, 16.4, 5.5, (210, 170, 255))
    elif kind == 'rod':
        p.box(7.6, -1.6, -1, 8.4, -0.8, 7, WOOD); p.box(7.7, -1.5, -13, 8.3, -0.9, -1, (150, 110, 70), {"angle": 22.5, "axis": "x", "origin": [8, -1.2, -1]})
        p.box(7.9, -7, -11.6, 8.1, 3, -11.4, WHITE); p.box(7.5, -8, -12, 8.5, -7, -11, (220, 50, 50))
    elif kind == 'hoe':
        p.box(7.5, -9, 4.3, 8.5, 12, 5.3, WOOD); p.box(7.3, 11, 1, 8.7, 12.3, 5.3, STEEL)
    elif kind == 'axe':
        p.box(7.5, -1.8, -3, 8.5, -0.8, 7, WOOD); p.box(7.6, -4.5, -6, 8.4, 0.5, -2.5, STEEL); p.box(7.7, -5.2, -5.5, 8.3, -4.5, -3, lighten(STEEL))
    elif kind == 'book':
        p.box(5.5, -2.6, 2.5, 10.5, -1.6, 6.2, (140, 40, 40)); p.box(5.8, -2.4, 2.3, 10.2, -1.8, 2.6, WHITE); p.box(7.3, -1.6, 3.6, 8.7, -1.4, 5, GOLD)
    elif kind == 'bag':
        p.box(6, -6.5, 5.5, 10, -2.5, 9.5, (150, 110, 60)); p.box(7, -2.5, 6.5, 9, -1.8, 8.5, (110, 80, 40)); p.box(7.4, -5.3, 5.2, 8.6, -4.1, 5.5, GOLD)
    elif kind == 'scroll':
        p.box(5, -2.4, 3.5, 11, -1, 5, (240, 228, 190)); p.sym(4.4, -2.7, 3.2, 5, -0.7, 5.3, (150, 40, 40))
    elif kind == 'lantern':
        p.box(7, -7, 5, 9, -3.5, 7, (255, 200, 90)); p.box(6.7, -3.5, 4.7, 9.3, -3, 7.3, BLACK); p.box(6.7, -7.4, 4.7, 9.3, -7, 7.3, BLACK); p.box(7.8, -3, 5.8, 8.2, -2, 6.2, BLACK)
    elif kind == 'gavel':
        p.box(7.6, -1.7, 0, 8.4, -0.9, 7, WOOD); p.box(6.5, -2.8, -2.5, 9.5, 0.2, 0, (90, 60, 35))
    elif kind == 'shield':
        p.box(10, -5, 3.5, 10.8, 5, 10.5, (150, 30, 40)); p.box(10.8, -1, 6, 11.1, 1, 8, GOLD)
    elif kind == 'gift':
        p.box(5.5, -6.5, 3.5, 10.5, -2, 8.5, (200, 40, 50)); p.box(7.5, -6.6, 3.4, 8.5, -1.9, 8.6, GOLD); p.box(6.5, -2, 5, 9.5, -1, 7, GOLD)
    elif kind == 'compass':
        p.box(6.2, -2.4, 3, 9.8, -1.6, 6.6, GOLD); p.box(6.8, -1.6, 3.6, 9.2, -1.4, 6, WHITE); p.box(7.8, -1.4, 4, 8.2, -1.3, 5.2, (220, 40, 40))
    elif kind == 'carrot':
        p.box(7.2, -2, 0, 8.8, -0.5, 6, (240, 130, 30)); p.box(7.5, -1.8, -2, 8.5, -0.7, 0, (240, 150, 40)); p.box(7.4, -1.6, 6, 8.6, -0.6, 8, (70, 160, 60))


def make(name, skin=(232, 190, 150), hair=(60, 40, 25), hair_style='short', eyes=(60, 90, 160), beard=None,
         shirt=(60, 90, 160), trim=None, pants=(50, 50, 60), shoes=(40, 30, 25), sleeves=None, robe=False,
         hat=None, apron=None, belt=(60, 40, 25), cape=None, armor=None, scarf=None, glasses=None,
         item=None, pack=None, pauldrons=None):
    pal = {}
    body, head, arm_r, arm_l = Part(pal), Part(pal), Part(pal), Part(pal)
    sleeves = sleeves or shirt
    # ── Körper (Hüfte = y 8, Füße = y -4) ──
    if robe:
        body.box(3.6, -3.2, 5.6, 12.4, 8.5, 10.4, shirt)
        body.box(3.4, -3.4, 5.4, 12.6, -2.2, 10.6, trim or darken(shirt))
        body.sym(4.5, -4, 5.2, 7.5, -3.2, 10, shoes)
    else:
        body.sym(4, -2, 6, 7.9, 8, 10, pants)
        body.sym(3.8, -4, 5, 8, -2, 10.2, shoes)
    body.box(4, 8, 6, 12, 20, 10, shirt)
    if trim:
        body.box(7.2, 9.5, 5.8, 8.8, 20, 6, trim); body.box(3.9, 19.2, 5.9, 12.1, 20.1, 10.1, trim)
    if belt:
        body.box(3.8, 8, 5.8, 12.2, 9.6, 10.2, belt); body.box(7.1, 8.1, 5.5, 8.9, 9.5, 5.8, GOLD)
    if apron:
        body.box(4.6, 2, 5.4, 11.4, 17.5, 5.9, apron); body.box(5.6, 17.5, 5.5, 6.4, 20, 5.9, darken(apron)); body.box(9.6, 17.5, 5.5, 10.4, 20, 5.9, darken(apron))
        body.box(6.5, 9, 5.2, 9.5, 12, 5.5, darken(apron, 0.15))
    if armor:
        body.box(3.6, 10.5, 5.5, 12.4, 20.3, 10.5, armor); body.box(5, 13, 5.2, 11, 18.5, 5.5, lighten(armor)); body.box(7.4, 11, 5.1, 8.6, 19.5, 5.3, darken(armor))
        body.box(3.7, 7.5, 5.6, 12.3, 10.5, 10.4, darken(armor, 0.3))
    if scarf:
        body.box(3.7, 18.3, 5.3, 12.3, 20.6, 10.7, scarf); body.box(8.6, 13.5, 5.1, 10.4, 18.5, 5.6, scarf); body.box(8.6, 13, 5.1, 10.4, 13.5, 5.6, darken(scarf))
    if cape:
        body.box(3.8, -1, 10.1, 12.2, 20, 10.9, cape, {"angle": -22.5 if False else 0, "axis": "x", "origin": [8, 20, 10]})
        body.box(3.6, 18.6, 9.8, 12.4, 20.4, 11.1, lighten(cape, 0.15))
    if pack:
        body.box(4.6, 10.5, 10, 11.4, 19, 13.4, pack); body.box(5.4, 12, 13.4, 10.6, 16, 14.2, darken(pack)); body.box(4.4, 18.4, 9.9, 11.6, 19.6, 13.6, lighten(pack))
    # ── Kopf (Hals = y 8) ──
    head.box(4, 8, 4, 12, 16, 12, skin)
    head.box(7.3, 10, 3.2, 8.7, 11.6, 4, darken(skin, 0.08))                       # Nase
    for (xw, xp) in ((4.9, 5.9), (10.1, 9.1)):                                       # Augen
        head.box(min(xw, xw + 1), 11.6, 3.85, max(xw, xw + 1), 12.9, 4, WHITE)
        head.box(xp, 11.6, 3.8, xp + 1, 12.9, 3.95, eyes)
    head.sym(4.8, 13.2, 3.7, 7, 13.8, 4, darken(hair, 0.15) if hair_style != 'bald' else darken(skin, 0.3))   # Brauen
    if not beard:
        head.box(6.6, 9, 3.85, 9.4, 9.5, 4, darken(skin, 0.35))                     # Mund
    if hair_style == 'bald':
        head.sym(3.7, 9.5, 6, 4, 13.5, 12.2, hair); head.box(3.7, 9.5, 12, 12.3, 13.5, 12.3, hair)
    else:
        head.box(3.6, 15, 3.6, 12.4, 16.6, 12.4, hair); head.box(3.6, 13.8, 3.6, 12.4, 15, 4.2, hair)
        head.box(3.6, 9.5, 11.8, 12.4, 15, 12.4, hair); head.sym(3.6, 11.5, 7, 4.1, 15, 12, hair)
        head.box(5, 16.6, 5, 11, 17.1, 11, lighten(hair, 0.12))
        if hair_style == 'long':
            head.box(3.5, 2.5, 11.6, 12.5, 9.5, 12.7, hair); head.sym(3.4, 5, 8.5, 4.1, 11.5, 12.2, hair)
            head.box(4.5, 1.5, 11.8, 11.5, 2.5, 12.6, darken(hair, 0.12))
    if beard:
        head.box(4.3, 6.2, 3.3, 11.7, 10, 4, beard); head.sym(3.7, 7.5, 4, 4.1, 11.5, 7.5, beard)
        head.box(5.5, 4.5, 3.4, 10.5, 6.2, 4, beard); head.box(6.6, 9.2, 3.2, 9.4, 9.9, 3.4, darken(beard, 0.4))
    if glasses:
        head.sym(4.5, 11.2, 3.5, 7.3, 13.3, 3.7, glasses); head.box(7.3, 12, 3.5, 8.7, 12.5, 3.7, glasses)
        head.sym(4.9, 11.6, 3.45, 6.9, 12.9, 3.55, (200, 230, 255))
    if hat:
        kind, col = hat
        if kind == 'hood':
            head.box(3.3, 8.5, 5, 12.7, 16.9, 12.8, col); head.box(3.3, 15.4, 3.2, 12.7, 16.9, 5, col); head.sym(3.3, 8.5, 3.6, 4.2, 15.4, 5, col)
            head.box(5, 16.9, 5.5, 11, 17.6, 12, darken(col, 0.12))
        elif kind == 'wizard':
            head.box(1.5, 15.6, 1.5, 14.5, 16.5, 14.5, col); head.box(4.2, 16.5, 4.2, 11.8, 19, 11.8, col); head.box(5.2, 19, 5.4, 10.8, 21.5, 11, col)
            head.box(6.2, 21.5, 6.8, 9.8, 23.5, 10.4, col); head.box(7, 23.5, 8, 9, 25, 10.4, col); head.box(4.1, 16.5, 4.1, 11.9, 17.6, 11.9, GOLD)
        elif kind == 'straw':
            head.box(0.8, 15.6, 0.8, 15.2, 16.4, 15.2, col); head.box(4.2, 16.4, 4.2, 11.8, 18.8, 11.8, col); head.box(4.1, 16.4, 4.1, 11.9, 17.3, 11.9, darken(col, 0.35))
        elif kind == 'cap':
            head.box(3.5, 15.2, 3.5, 12.5, 17.5, 12.5, col); head.box(4, 15.2, 0.8, 12, 15.9, 3.6, darken(col, 0.15)); head.box(7.4, 17.5, 7.4, 8.6, 18, 8.6, lighten(col))
        elif kind == 'hardhat':
            head.box(3.3, 15, 3.3, 12.7, 17.8, 12.7, col); head.box(2.6, 14.6, 1.6, 13.4, 15.3, 13.4, col); head.box(7.2, 17.8, 3.6, 8.8, 18.5, 12.4, lighten(col, 0.3))
        elif kind == 'crown':
            head.box(3.6, 15.6, 3.6, 12.4, 17.4, 12.4, col)
            for x in (3.6, 6.1, 8.6, 11.1):
                head.box(x, 17.4, 3.6, x + 1.3, 18.9, 4.9, col); head.box(x, 17.4, 11.1, x + 1.3, 18.9, 12.4, col)
            head.sym(3.6, 17.4, 7.3, 4.9, 18.9, 8.7, col); head.box(7.3, 16, 3.4, 8.7, 17, 3.6, (200, 40, 60))
        elif kind == 'helmet':
            head.box(3.4, 12.8, 3.4, 12.6, 16.9, 12.7, col); head.box(3.4, 8.4, 6, 12.6, 12.8, 12.7, col); head.sym(3.4, 8.4, 3.4, 5.4, 12.8, 6, col)
            head.box(7.3, 9.5, 3.2, 8.7, 13.5, 3.6, darken(col, 0.2)); head.box(7.3, 16.9, 4, 8.7, 19.2, 12.5, (190, 40, 50)); head.box(3.3, 12.6, 3.3, 12.7, 13.4, 12.8, darken(col, 0.2))
        elif kind == 'band':
            head.box(3.5, 13.9, 3.5, 12.5, 15, 12.5, col); head.box(9.5, 10.5, 12.5, 10.7, 14.5, 13.1, col)
        elif kind == 'santa':
            head.box(3.3, 14.6, 3.3, 12.7, 16.2, 12.7, WHITE); head.box(3.8, 16.2, 3.8, 12.2, 18.4, 12.2, col); head.box(5.5, 18.4, 6, 11.5, 20.2, 12, col)
            head.box(8, 19.2, 10.5, 13, 21, 13.5, col); head.box(12, 17, 11, 14.4, 19.4, 13.4, WHITE)
    # ── Arme (Schulter = y 8, Hand = y -2) ──
    for arm in (arm_r, arm_l):
        arm.box(6, 1.5, 6, 10, 10, 10, sleeves); arm.box(6.2, -2, 6.2, 9.8, 1.5, 9.8, skin)
        if trim: arm.box(5.9, 1.5, 5.9, 10.1, 2.5, 10.1, trim)
        if armor or pauldrons:
            c = pauldrons or armor
            arm.box(5.5, 7.5, 5.5, 10.5, 11, 10.5, c); arm.box(5.8, 11, 5.8, 10.2, 11.7, 10.2, lighten(c)); arm.box(5.8, 0.5, 5.8, 10.2, 3.5, 10.2, darken(c, 0.2))
    if item == 'shield':
        tool(arm_l, 'shield'); tool(arm_r, 'sword')
    elif item:
        tool(arm_r, item)
    # ── Textur (8×8 Farbfelder à 4 px) ──
    assert len(pal) <= 64, (name, len(pal))
    im = Image.new('RGBA', (32, 32), (0, 0, 0, 0))
    rnd = random.Random(name)
    for color, i in pal.items():
        for x in range(4):
            for y in range(4):
                n = rnd.randint(-7, 7)
                im.putpixel(((i % 8) * 4 + x, (i // 8) * 4 + y), tuple(max(0, min(255, v + n)) for v in color) + (255,))
    im.save(os.path.join(TEX, name + '.png'))
    parts = {'body': body.els, 'head': head.els, 'arm_r': arm_r.els, 'arm_l': arm_l.els}
    for pn, els in parts.items():
        json.dump({"textures": {"t": "worldevolution:item/npc/" + name, "particle": "worldevolution:item/npc/" + name}, "elements": els},
                  open(os.path.join(MOD, f'{name}_{pn}.json'), 'w'))
    NAMES.append(name); ALL[name] = (parts, im)


TAN, LIGHT, DARK, BROWN = (232, 190, 150), (245, 210, 180), (150, 100, 70), (195, 140, 100)
# ── Story ──
make('eldrin', skin=LIGHT, hair=(200, 200, 205), hair_style='long', beard=(225, 225, 230), shirt=(40, 50, 110), trim=GOLD, robe=True, belt=GOLD, hat=('wizard', (35, 45, 105)), item='staff', glasses=(180, 150, 60))
make('marla', skin=TAN, hair=(120, 70, 30), hair_style='long', shirt=(240, 200, 40), trim=(200, 160, 30), pants=(40, 70, 140), shoes=(60, 60, 70), hat=('cap', (240, 200, 40)), belt=None, item='rod', pack=(110, 80, 50))
make('lyra', skin=LIGHT, hair=(240, 240, 250), hair_style='long', eyes=(160, 80, 220), shirt=(110, 50, 170), trim=(240, 220, 120), robe=True, belt=(240, 220, 120), hat=('band', (240, 220, 120)), cape=(70, 30, 120), item='lantern')
make('thora', skin=TAN, hair=(200, 80, 40), hair_style='long', shirt=(150, 40, 40), pants=(70, 70, 80), armor=STEEL, hat=('helmet', STEEL), cape=(170, 30, 40), item='shield')
make('brokk', skin=BROWN, hair=(90, 55, 30), hair_style='bald', beard=(130, 75, 35), shirt=(120, 90, 70), sleeves=BROWN, apron=(90, 60, 40), pants=(60, 50, 45), item='hammer')
make('ragnar', skin=TAN, hair=(40, 30, 25), beard=(50, 35, 25), shirt=(90, 70, 50), sleeves=(70, 55, 40), pants=(70, 80, 50), hat=('hood', (120, 100, 80)), scarf=(150, 130, 100), item='axe', pauldrons=(80, 60, 45), pack=(90, 70, 50))
make('selma', skin=DARK, hair=(25, 20, 20), hair_style='long', eyes=(70, 40, 20), shirt=(170, 30, 50), trim=GOLD, pants=(60, 30, 40), robe=True, hat=('band', GOLD), belt=GOLD, item='bag')
make('jorin', skin=TAN, hair=(170, 120, 60), shirt=(190, 60, 50), apron=(60, 90, 160), pants=(60, 90, 160), hat=('straw', (220, 190, 110)), belt=None, item='hoe')
make('kael', skin=BROWN, hair=(30, 25, 20), shirt=(120, 40, 30), sleeves=BROWN, armor=(190, 130, 60), pants=(90, 50, 30), hat=('band', (160, 30, 30)), item='sword', cape=(150, 30, 30))
make('wren', skin=LIGHT, hair=(150, 80, 40), hair_style='long', eyes=(60, 140, 70), shirt=(60, 110, 50), sleeves=(70, 90, 50), pants=(90, 70, 45), hat=('hood', (50, 100, 45)), belt=(70, 45, 25), item='axe', pack=(100, 70, 40))
make('aldric', skin=LIGHT, hair=(235, 235, 240), beard=(235, 235, 240), shirt=(40, 70, 150), trim=GOLD, robe=True, scarf=GOLD, belt=None, item='scroll', cape=(30, 50, 110))
# ── Menü-NPCs ──
make('npc_skyblock', skin=TAN, hair=(120, 80, 40), shirt=(110, 180, 255), trim=WHITE, pants=(70, 90, 140), hat=('cap', (90, 60, 40)), glasses=(60, 60, 70), pack=(240, 240, 250), scarf=(240, 240, 250))
make('npc_citybuild', skin=BROWN, hair=(30, 25, 20), shirt=(255, 140, 30), trim=(250, 230, 60), pants=(60, 80, 130), hat=('hardhat', (250, 200, 30)), item='hammer')
make('npc_start', skin=LIGHT, hair=(200, 150, 60), shirt=(60, 160, 90), trim=WHITE, pants=(50, 60, 70), item='compass', pack=(120, 90, 60))
make('npc_stadt', skin=TAN, hair=(60, 40, 30), shirt=(130, 60, 170), trim=GOLD, pants=(50, 40, 70), hat=('cap', (130, 60, 170)), item='scroll')
make('npc_miete', skin=DARK, hair=(20, 20, 20), shirt=(200, 140, 40), apron=(240, 230, 210), pants=(90, 60, 40), hat=('straw', (210, 180, 100)), item='carrot')
make('npc_arena', skin=BROWN, hair=(40, 30, 20), shirt=(160, 30, 30), armor=(190, 130, 60), pants=(80, 40, 30), hat=('helmet', (190, 130, 60)), item='shield')
make('npc_clan', skin=TAN, hair=(30, 30, 35), shirt=(150, 30, 40), trim=GOLD, cape=(150, 30, 40), pants=(40, 40, 50), pauldrons=GOLD, item='sword')
make('npc_menu', skin=LIGHT, hair=(40, 40, 45), shirt=(30, 30, 35), trim=WHITE, pants=(30, 30, 35), shoes=(20, 20, 20), item='book')
make('npc_shop', skin=TAN, hair=(90, 60, 30), beard=(90, 60, 30), shirt=(70, 120, 70), apron=(235, 225, 205), pants=(70, 60, 50), item='bag')
make('npc_ah', skin=LIGHT, hair=(150, 150, 155), shirt=(110, 30, 40), trim=GOLD, pants=(40, 30, 35), glasses=(40, 40, 45), item='gavel')
make('npc_bank', skin=LIGHT, hair=(70, 50, 30), shirt=(30, 90, 60), trim=GOLD, pants=(30, 40, 35), glasses=(180, 150, 60), item='bag')
make('npc_boerse', skin=TAN, hair=(25, 25, 30), shirt=(40, 45, 70), trim=(200, 40, 40), pants=(40, 45, 70), item='scroll')
make('npc_schmiede', skin=BROWN, hair=(60, 40, 30), hair_style='bald', beard=(60, 40, 30), shirt=(100, 80, 60), sleeves=BROWN, apron=(70, 50, 35), pants=(60, 50, 40), item='hammer')
make('npc_pets', skin=LIGHT, hair=(240, 170, 60), hair_style='long', shirt=(120, 200, 180), trim=WHITE, pants=(80, 110, 160), item='carrot')
make('npc_eventshop', skin=LIGHT, hair=(240, 240, 240), beard=WHITE, shirt=(200, 30, 40), trim=WHITE, pants=(200, 30, 40), shoes=(25, 25, 25), hat=('santa', (200, 30, 40)), belt=(25, 25, 25), item='gift', pack=(150, 100, 50))
make('npc_wahl', skin=TAN, hair=(90, 90, 95), shirt=(30, 50, 120), trim=GOLD, robe=True, hat=('crown', GOLD), scarf=(150, 30, 40), cape=(150, 30, 40), item='scroll')
make('npc_default', skin=TAN, hair=(80, 50, 30), shirt=(90, 110, 140), pants=(60, 60, 70))
# ── 3D-Bosse (folgen einem unsichtbaren Mob, werden groß skaliert) ──
ICE = (170, 225, 250)
make('boss_frostkoenig', skin=(190, 225, 245), hair=(235, 245, 255), hair_style='long', eyes=(40, 200, 255), beard=(240, 250, 255), shirt=(60, 120, 190), trim=ICE, robe=True, belt=ICE, hat=('crown', ICE), cape=(40, 90, 160), pauldrons=ICE, item='staff')
BRONZE = (205, 127, 50)
make('boss_bronze', skin=(120, 95, 80), hair=(40, 30, 25), eyes=(255, 140, 40), beard=(50, 35, 25), shirt=(90, 50, 30), armor=BRONZE, pants=(70, 45, 30), shoes=(60, 40, 25), hat=('helmet', BRONZE), cape=(120, 50, 25), item='shield')
make('boss_silber', skin=(150, 150, 160), hair=(30, 30, 35), eyes=(120, 220, 255), shirt=(50, 55, 70), armor=(200, 205, 215), pants=(60, 65, 80), shoes=(50, 50, 60), hat=('helmet', (200, 205, 215)), cape=(40, 40, 60), pauldrons=(225, 230, 240), item='sword')
make('boss_gold', skin=(250, 215, 120), hair=(255, 200, 60), hair_style='long', eyes=(255, 255, 200), shirt=(240, 170, 30), trim=(255, 240, 150), robe=True, belt=(255, 240, 150), hat=('crown', (255, 220, 80)), cape=(230, 120, 20), pauldrons=(255, 220, 80), item='staff')
# ── neue Stadt-NPCs (Reihenfolge = Java MODELS!) ──
make('npc_kutscher', hair=(70, 45, 30), beard=(80, 55, 35), shirt=(40, 60, 40), trim=(200, 170, 80), pants=(60, 45, 35), shoes=(35, 25, 20), hat=('cap', (40, 40, 45)), scarf=(170, 40, 40), item='compass')
make('npc_waechter', skin=(220, 180, 140), hair=(50, 40, 30), beard=(60, 50, 40), shirt=(50, 50, 80), armor=(130, 130, 140), pants=(45, 45, 60), hat=('helmet', (120, 120, 130)), cape=(30, 30, 60), item='lantern')
make('npc_moebel', hair=(150, 90, 40), shirt=(170, 120, 70), apron=(110, 70, 40), pants=(70, 55, 40), hat=('band', (140, 40, 40)), item='hammer')
make('npc_brett', skin=(240, 200, 165), hair=(200, 160, 80), hair_style='long', shirt=(90, 140, 120), trim=(240, 240, 220), pants=(60, 70, 80), glasses=(40, 40, 40), item='scroll')
make('npc_rennen', hair=(30, 25, 20), shirt=(200, 50, 50), trim=(255, 255, 255), pants=(240, 240, 240), shoes=(30, 30, 30), hat=('cap', (200, 50, 50)), item='gavel')

# Texturen liegen unter textures/item/… → automatisch im Item-Atlas (eigene Atlas-Dateien brechen den Client)
for atlas in ('blocks', 'items'):
    ap = os.path.join(OUT, 'assets/minecraft/atlases', atlas + '.json')
    if os.path.exists(ap):
        os.remove(ap)

# ── in paper.json einhängen ──
p = os.path.join(OUT, 'assets/minecraft/items/paper.json')
data = json.load(open(p))
ex = [e for e in data['model']['entries'] if not (4000 <= e['threshold'] < 9000)]
for i, n in enumerate(NAMES):
    for k, pn in enumerate(('body', 'head', 'arm_r', 'arm_l')):
        ex.append({"threshold": 4000 + i * 10 + k, "model": {"type": "minecraft:model", "model": f"worldevolution:npc/{n}_{pn}"}})
ex.sort(key=lambda e: e['threshold'])
data['model']['entries'] = ex
json.dump(data, open(p, 'w'), indent=2)
print('npc models ok', len(NAMES)); print(', '.join('"%s"' % n for n in NAMES))

# ── Vorschau (optional): python3 npcmodels.py <pack> <bild.png> ──
if len(sys.argv) > 2:
    import math
    from PIL import ImageDraw
    OFF = {'body': (0, 12, 0), 'head': (0, 24, 0), 'arm_r': (6, 22, 0), 'arm_l': (-6, 22, 0)}
    def rot_pt(p, r):
        if not r or not r['angle']: return p
        a = math.radians(r['angle']); o = r['origin']; x, y, z = [p[i] - o[i] for i in range(3)]; c, s = math.cos(a), math.sin(a)
        if r['axis'] == 'x': y, z = y * c - z * s, y * s + z * c
        return (x + o[0], y + o[1], z + o[2])
    def proj(p, yaw=math.radians(32), pitch=math.radians(18)):
        x, y, z = p
        x, z = x * math.cos(yaw) - z * math.sin(yaw), x * math.sin(yaw) + z * math.cos(yaw)
        y, z = y * math.cos(pitch) - z * math.sin(pitch), y * math.sin(pitch) + z * math.cos(pitch)
        return (x, -y, z)
    per = 10; CW, CH, SC = 150, 250, 5.2
    canvas = Image.new('RGB', (per * CW, ((len(NAMES) + per - 1) // per) * CH), (52, 56, 72))
    d = ImageDraw.Draw(canvas)
    for k, n in enumerate(NAMES):
        parts, tex = ALL[n]; faces = []
        for pn, els in parts.items():
            ox, oy, oz = OFF[pn]
            for e in els:
                f, t = e['from'], e['to']; uv = e['faces']['north']['uv']; col = tex.getpixel((int(uv[0] * 2 + 1), int(uv[1] * 2 + 1)))
                c = {}
                for X in (0, 1):
                    for Y in (0, 1):
                        for Z in (0, 1):
                            q = rot_pt(((t if X else f)[0], (t if Y else f)[1], (t if Z else f)[2]), e.get('rotation'))
                            c[(X, Y, Z)] = proj((q[0] - 8 + ox, q[1] - 8 + oy, q[2] - 8 + oz))
                quads = {'up': [(0, 1, 0), (1, 1, 0), (1, 1, 1), (0, 1, 1)], 'n': [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)], 's': [(0, 0, 1), (1, 0, 1), (1, 1, 1), (0, 1, 1)],
                         'w': [(0, 0, 0), (0, 0, 1), (0, 1, 1), (0, 1, 0)], 'e': [(1, 0, 0), (1, 0, 1), (1, 1, 1), (1, 1, 0)], 'down': [(0, 0, 0), (1, 0, 0), (1, 0, 1), (0, 0, 1)]}
                sh = {'up': 1.0, 'down': 0.5, 'n': 0.85, 's': 0.6, 'w': 0.7, 'e': 0.7}
                for qn, idx in quads.items():
                    pts = [c[i] for i in idx]
                    faces.append((sum(pt[2] for pt in pts) / 4, [(pt[0], pt[1]) for pt in pts], tuple(int(v * sh[qn]) for v in col[:3])))
        faces.sort(key=lambda f: -f[0])
        bx, by = (k % per) * CW + CW // 2, (k // per) * CH + CH - 55
        for _, pts, col in faces:
            d.polygon([(bx + x * SC, by + y * SC) for x, y in pts], fill=col)
    canvas.save(sys.argv[2])
