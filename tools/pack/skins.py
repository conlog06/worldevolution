"""Eigene NPC-Skins (64×64, klassisches Modell) – kommen über den Profil-„Skin-Patch“ aus dem Ressourcenpaket.

python3 tools/pack/skins.py <resourcepack-ordner>
Datei: assets/worldevolution/textures/entity/npc/<id>.png  → Key worldevolution:entity/npc/<id>
"""
import os, random, sys
from PIL import Image

OUT = sys.argv[1]
DIR = os.path.join(OUT, 'assets/worldevolution/textures/entity/npc')
os.makedirs(DIR, exist_ok=True)

# Teile: (u, v, w, h, d) – Basis & Overlay
HEAD, HEAD_O = (0, 0, 8, 8, 8), (32, 0, 8, 8, 8)
BODY, BODY_O = (16, 16, 8, 12, 4), (16, 32, 8, 12, 4)
RARM, RARM_O = (40, 16, 4, 12, 4), (40, 32, 4, 12, 4)
LARM, LARM_O = (32, 48, 4, 12, 4), (48, 48, 4, 12, 4)
RLEG, RLEG_O = (0, 16, 4, 12, 4), (0, 32, 4, 12, 4)
LLEG, LLEG_O = (16, 48, 4, 12, 4), (0, 48, 4, 12, 4)
FACES = ('top', 'bottom', 'right', 'front', 'left', 'back')


def face_rect(part, face):
    u, v, w, h, d = part
    return {'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d), 'right': (u, v + d, d, h),
            'front': (u + d, v + d, w, h), 'left': (u + d + w, v + d, d, h), 'back': (u + d + w + d, v + d, w, h)}[face]


class Skin:
    def __init__(self, seed):
        self.im = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
        self.rnd = random.Random(seed)

    def px(self, x, y, c, noise=6):
        if len(c) == 4 and c[3] == 0:
            self.im.putpixel((x, y), (0, 0, 0, 0))
            return
        n = self.rnd.randint(-noise, noise)
        self.im.putpixel((x, y), tuple(max(0, min(255, v + n)) for v in c[:3]) + ((c[3] if len(c) > 3 else 255),))

    def fill(self, part, color, faces=FACES, noise=6):
        for f in faces:
            x0, y0, w, h = face_rect(part, f)
            for x in range(x0, x0 + w):
                for y in range(y0, y0 + h):
                    self.px(x, y, color, noise)

    def rows(self, part, y_from, y_to, color, faces=('right', 'front', 'left', 'back'), noise=6):
        """Waagerechte Bänder (Zeilen relativ zur Seitenhöhe) auf den Seitenflächen."""
        for f in faces:
            x0, y0, w, h = face_rect(part, f)
            for x in range(x0, x0 + w):
                for y in range(y0 + y_from, y0 + min(h, y_to)):
                    self.px(x, y, color, noise)

    def front(self, part, x, y, color, noise=3):
        x0, y0, w, h = face_rect(part, 'front')
        if 0 <= x < w and 0 <= y < h:
            self.px(x0 + x, y0 + y, color, noise)

    def face_px(self, part, f, x, y, color, noise=3):
        x0, y0, w, h = face_rect(part, f)
        if 0 <= x < w and 0 <= y < h:
            self.px(x0 + x, y0 + y, color, noise)

    def save(self, name):
        self.im.save(os.path.join(DIR, name + '.png'))


def lighten(c, f=0.25):
    return tuple(int(v + (255 - v) * f) for v in c[:3])


def darken(c, f=0.25):
    return tuple(int(v * (1 - f)) for v in c[:3])


def make(name, skin=(232, 190, 150), hair=(60, 40, 25), hair_style='short', eyes=(60, 90, 160), beard=None,
         shirt=(60, 90, 160), trim=None, pants=(50, 50, 60), shoes=(40, 30, 25), sleeves=None, robe=False,
         hat=None, apron=None, belt=(60, 40, 25), cape=None, armor=None, scarf=None, glasses=None, emblem=None):
    s = Skin(name)
    sleeves = sleeves or shirt
    # ── Kopf ──
    s.fill(HEAD, skin)
    for x in (1, 2, 5, 6):
        s.front(HEAD, x, 4, (245, 245, 245) if x in (1, 5) else eyes)
    s.front(HEAD, 3, 6, darken(skin, 0.3)); s.front(HEAD, 4, 6, darken(skin, 0.3))
    s.front(HEAD, 3, 5, darken(skin, 0.12)); s.front(HEAD, 4, 5, darken(skin, 0.12))
    for x in (1, 2, 5, 6):
        s.front(HEAD, x, 3, darken(hair, 0.1) if hair_style != 'bald' else darken(skin, 0.2))
    if hair_style != 'bald':
        s.fill(HEAD, hair, faces=('top',))
        s.rows(HEAD, 0, 2, hair, faces=('front',))
        s.rows(HEAD, 0, 4 if hair_style == 'short' else 8, hair, faces=('right', 'left'))
        s.rows(HEAD, 0, 8, hair, faces=('back',))
        if hair_style == 'long':
            s.rows(HEAD_O, 0, 8, hair, faces=('right', 'left', 'back'))
            s.fill(HEAD_O, hair, faces=('top',))
            s.rows(HEAD_O, 0, 1, hair, faces=('front',))
    else:
        s.rows(HEAD, 3, 6, hair, faces=('right', 'left', 'back'))
    if beard:
        for y in (6, 7):
            for x in range(1, 7):
                s.front(HEAD, x, y, beard)
        for x in (1, 2, 5, 6):
            s.front(HEAD, x, 5, beard)
        s.rows(HEAD, 5, 8, beard, faces=('right', 'left'))
        s.front(HEAD, 3, 6, darken(beard, 0.35)); s.front(HEAD, 4, 6, darken(beard, 0.35))
    if glasses:
        for x in range(1, 7):
            s.face_px(HEAD_O, 'front', x, 4, glasses)
        for x in (1, 2, 5, 6):
            s.face_px(HEAD_O, 'front', x, 4, lighten(glasses, 0.5))
    # ── Hüte & Helme (Overlay) ──
    if hat:
        kind, col = hat
        if kind == 'hood':
            s.fill(HEAD_O, col, faces=('top', 'right', 'left', 'back'))
            s.rows(HEAD_O, 0, 2, col, faces=('front',))
            for y in range(2, 8):
                s.face_px(HEAD_O, 'front', 0, y, col); s.face_px(HEAD_O, 'front', 7, y, col)
        elif kind in ('cap', 'hardhat', 'straw', 'crown', 'helmet', 'band', 'santa'):
            if kind == 'crown':
                s.rows(HEAD_O, 0, 2, col)
                for x in (0, 2, 4, 6):
                    s.face_px(HEAD_O, 'front', x, 0, (0, 0, 0, 0))
                s.face_px(HEAD_O, 'front', 3, 1, (200, 40, 60))
            elif kind == 'band':
                s.rows(HEAD_O, 2, 3, col)
            elif kind == 'helmet':
                s.fill(HEAD_O, col, faces=('top', 'right', 'left', 'back'))
                s.rows(HEAD_O, 0, 3, col, faces=('front',))
                for y in range(3, 8):
                    s.face_px(HEAD_O, 'front', 3, y, darken(col, 0.2)); s.face_px(HEAD_O, 'front', 4, y, darken(col, 0.2))
                s.rows(HEAD_O, 2, 3, darken(col, 0.25))
            else:
                s.fill(HEAD_O, col, faces=('top',))
                s.rows(HEAD_O, 0, 2 if kind != 'santa' else 3, col)
                if kind == 'santa':
                    s.rows(HEAD_O, 2, 3, (245, 245, 245))
                if kind == 'straw':
                    s.rows(HEAD_O, 1, 2, darken(col, 0.3))
    # ── Körper ──
    s.fill(BODY, shirt)
    s.fill(RARM, sleeves); s.fill(LARM, sleeves)
    s.rows(RARM, 10, 12, skin); s.rows(LARM, 10, 12, skin)
    s.fill(RARM, skin, faces=('bottom',)); s.fill(LARM, skin, faces=('bottom',))
    if trim:
        for y in range(12):
            s.front(BODY, 3, y, trim); s.front(BODY, 4, y, trim)
        s.rows(RARM, 9, 10, trim); s.rows(LARM, 9, 10, trim)
        s.rows(BODY, 0, 1, trim)
    if belt:
        s.rows(BODY, 8, 9, belt)
        s.front(BODY, 3, 8, (230, 200, 80)); s.front(BODY, 4, 8, (230, 200, 80))
    if apron:
        for y in range(2, 12):
            for x in range(1, 7):
                s.front(BODY, x, y, apron)
    if scarf:
        s.rows(BODY, 0, 2, scarf)
    if emblem:
        col, pts = emblem
        for (x, y) in pts:
            s.front(BODY, x, y, col)
    if armor:
        s.fill(BODY_O, armor, faces=('top', 'right', 'front', 'left', 'back'))
        s.rows(BODY_O, 9, 12, (0, 0, 0, 0))
        s.rows(BODY_O, 0, 1, lighten(armor, 0.3))
        s.fill(RARM_O, armor, faces=('top',)); s.fill(LARM_O, armor, faces=('top',))
        s.rows(RARM_O, 0, 4, armor); s.rows(LARM_O, 0, 4, armor)
    if cape:
        s.fill(BODY_O, cape, faces=('back',))
    # ── Beine ──
    s.fill(RLEG, pants); s.fill(LLEG, pants)
    s.rows(RLEG, 10, 12, shoes); s.rows(LLEG, 10, 12, shoes)
    s.fill(RLEG, shoes, faces=('bottom',)); s.fill(LLEG, shoes, faces=('bottom',))
    if robe:
        s.fill(RLEG, shirt); s.fill(LLEG, shirt)
        s.rows(RLEG, 11, 12, shoes); s.rows(LLEG, 11, 12, shoes)
        s.fill(RLEG, shoes, faces=('bottom',)); s.fill(LLEG, shoes, faces=('bottom',))
        if trim:
            s.rows(RLEG, 10, 11, trim); s.rows(LLEG, 10, 11, trim)
    s.save(name)


TAN, LIGHT, DARK, BROWN = (232, 190, 150), (245, 210, 180), (150, 100, 70), (195, 140, 100)
GOLD = (230, 190, 70)
# ── Story ──
make('eldrin', skin=LIGHT, hair=(200, 200, 205), hair_style='long', beard=(225, 225, 230), shirt=(40, 50, 110), trim=GOLD, robe=True, shoes=(60, 40, 30), belt=GOLD, hat=('hood', (30, 40, 90)))
make('marla', skin=TAN, hair=(120, 70, 30), hair_style='long', shirt=(240, 200, 40), trim=(200, 160, 30), pants=(40, 70, 140), shoes=(60, 60, 70), hat=('cap', (240, 200, 40)), belt=None)
make('lyra', skin=LIGHT, hair=(240, 240, 250), hair_style='long', eyes=(160, 80, 220), shirt=(110, 50, 170), trim=(240, 220, 120), robe=True, belt=(240, 220, 120), emblem=((255, 240, 150), [(2, 3), (5, 5), (3, 7)]))
make('thora', skin=TAN, hair=(200, 80, 40), hair_style='long', shirt=(150, 40, 40), pants=(70, 70, 80), armor=(185, 190, 200), hat=('helmet', (185, 190, 200)), cape=(170, 30, 40))
make('brokk', skin=BROWN, hair=(90, 55, 30), hair_style='bald', beard=(130, 75, 35), shirt=(120, 90, 70), sleeves=BROWN, apron=(90, 60, 40), pants=(60, 50, 45))
make('ragnar', skin=TAN, hair=(40, 30, 25), beard=(50, 35, 25), shirt=(90, 70, 50), sleeves=(70, 55, 40), pants=(70, 80, 50), hat=('hood', (120, 100, 80)), scarf=(150, 130, 100))
make('selma', skin=DARK, hair=(25, 20, 20), hair_style='long', eyes=(70, 40, 20), shirt=(170, 30, 50), trim=GOLD, pants=(60, 30, 40), hat=('band', GOLD), belt=GOLD)
make('jorin', skin=TAN, hair=(170, 120, 60), shirt=(190, 60, 50), sleeves=(190, 60, 50), apron=(60, 90, 160), pants=(60, 90, 160), hat=('straw', (220, 190, 110)), belt=None)
make('kael', skin=BROWN, hair=(30, 25, 20), shirt=(120, 40, 30), sleeves=BROWN, armor=(190, 130, 60), pants=(90, 50, 30), hat=('band', (160, 30, 30)))
make('wren', skin=LIGHT, hair=(150, 80, 40), hair_style='long', eyes=(60, 140, 70), shirt=(60, 110, 50), sleeves=(70, 90, 50), pants=(90, 70, 45), hat=('hood', (50, 100, 45)), belt=(70, 45, 25))
make('aldric', skin=LIGHT, hair=(235, 235, 240), beard=(235, 235, 240), shirt=(40, 70, 150), trim=GOLD, pants=(30, 40, 80), scarf=GOLD, belt=None)
# ── Menü-NPCs ──
make('npc_skyblock', skin=TAN, hair=(120, 80, 40), shirt=(110, 180, 255), trim=(255, 255, 255), pants=(70, 90, 140), hat=('cap', (90, 60, 40)), glasses=(60, 60, 70))
make('npc_citybuild', skin=BROWN, hair=(30, 25, 20), shirt=(255, 140, 30), trim=(250, 230, 60), pants=(60, 80, 130), hat=('hardhat', (250, 200, 30)))
make('npc_start', skin=LIGHT, hair=(200, 150, 60), shirt=(60, 160, 90), trim=(240, 240, 240), pants=(50, 60, 70))
make('npc_stadt', skin=TAN, hair=(60, 40, 30), shirt=(130, 60, 170), trim=GOLD, pants=(50, 40, 70), hat=('cap', (130, 60, 170)))
make('npc_miete', skin=DARK, hair=(20, 20, 20), shirt=(200, 140, 40), apron=(240, 230, 210), pants=(90, 60, 40))
make('npc_arena', skin=BROWN, hair=(40, 30, 20), shirt=(160, 30, 30), armor=(190, 130, 60), pants=(80, 40, 30), hat=('helmet', (190, 130, 60)))
make('npc_clan', skin=TAN, hair=(30, 30, 35), shirt=(150, 30, 40), trim=GOLD, cape=(150, 30, 40), pants=(40, 40, 50), emblem=(GOLD, [(3, 3), (4, 3), (3, 4), (4, 4), (3, 5), (4, 5)]))
make('npc_menu', skin=LIGHT, hair=(40, 40, 45), shirt=(30, 30, 35), trim=(240, 240, 240), pants=(30, 30, 35), shoes=(20, 20, 20))
make('npc_shop', skin=TAN, hair=(90, 60, 30), beard=(90, 60, 30), shirt=(70, 120, 70), apron=(235, 225, 205), pants=(70, 60, 50))
make('npc_ah', skin=LIGHT, hair=(150, 150, 155), shirt=(110, 30, 40), trim=GOLD, pants=(40, 30, 35), glasses=(40, 40, 45))
make('npc_bank', skin=LIGHT, hair=(70, 50, 30), shirt=(30, 90, 60), trim=GOLD, pants=(30, 40, 35), glasses=(180, 150, 60))
make('npc_boerse', skin=TAN, hair=(25, 25, 30), shirt=(40, 45, 70), trim=(200, 40, 40), pants=(40, 45, 70))
make('npc_schmiede', skin=BROWN, hair=(60, 40, 30), hair_style='bald', beard=(60, 40, 30), shirt=(100, 80, 60), sleeves=BROWN, apron=(70, 50, 35), pants=(60, 50, 40))
make('npc_pets', skin=LIGHT, hair=(240, 170, 60), hair_style='long', shirt=(120, 200, 180), trim=(255, 255, 255), pants=(80, 110, 160))
make('npc_eventshop', skin=LIGHT, hair=(240, 240, 240), beard=(245, 245, 245), shirt=(200, 30, 40), trim=(245, 245, 245), pants=(200, 30, 40), shoes=(25, 25, 25), hat=('santa', (200, 30, 40)), belt=(25, 25, 25))
make('npc_wahl', skin=TAN, hair=(90, 90, 95), shirt=(30, 50, 120), trim=GOLD, pants=(30, 30, 40), hat=('crown', GOLD), scarf=(150, 30, 40))
make('npc_default', skin=TAN, hair=(80, 50, 30), shirt=(90, 110, 140), pants=(60, 60, 70))
print('skins ok', len(os.listdir(DIR)))
