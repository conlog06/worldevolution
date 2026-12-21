"""Sprachdateien fürs Resource-Pack aus src/main/resources/i18n/en.json (Deutsch → Englisch).

python3 tools/pack/lang.py <resourcepack-ordner>
Schlüssel "we." + sha1(deutsch)[:12] – identisch zu de.crafterteam.core.text.I18n.
Minecraft lädt immer en_us als Basis → deutsche Clients brauchen eigene de_*-Dateien mit dem Originaltext.
"""
import hashlib, json, os, sys

OUT = sys.argv[1]
SRC = os.path.join(os.path.dirname(__file__), '../../src/main/resources/i18n/en.json')
en = json.load(open(SRC, encoding='utf-8'))
d = os.path.join(OUT, 'assets/worldevolution/lang')
os.makedirs(d, exist_ok=True)
key = lambda s: 'we.' + hashlib.sha1(s.encode('utf-8')).hexdigest()[:12]
json.dump({key(k): v for k, v in en.items()}, open(os.path.join(d, 'en_us.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=0)
for lang in ('de_de', 'de_at', 'de_ch', 'nds_de', 'bar', 'ksh'):
    json.dump({key(k): k for k in en}, open(os.path.join(d, lang + '.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=0)
print('lang ok', len(en))
