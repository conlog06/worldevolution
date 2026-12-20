"""Eigene Sounds (synthetisiert, keine fremden Samples) → assets/worldevolution/sounds + sounds.json.

python3 tools/pack/sounds.py <resourcepack-ordner>   (braucht numpy + ffmpeg mit libvorbis)
Abspielen: Key "worldevolution:<name>", z. B. worldevolution:ui.open
"""
import json, os, subprocess, sys, tempfile, wave
import numpy as np

OUT = sys.argv[1]
SND = os.path.join(OUT, 'assets/worldevolution/sounds')
os.makedirs(SND, exist_ok=True)
SR = 44100


def env(n, a=0.005, r=0.2):
    t = np.arange(n) / SR
    e = np.minimum(1, t / a) * np.exp(-t / r)
    return e


def tone(freq, dur, kind='sine', a=0.005, r=0.2, vib=0.0):
    n = int(dur * SR)
    t = np.arange(n) / SR
    ph = 2 * np.pi * freq * t + (vib * np.sin(2 * np.pi * 5.5 * t))
    if kind == 'sine':
        w = np.sin(ph)
    elif kind == 'bell':
        w = np.sin(ph) + 0.45 * np.sin(2.76 * ph) + 0.25 * np.sin(5.4 * ph) * np.exp(-t * 6)
    elif kind == 'brass':
        w = sum(np.sin(k * ph) / k ** 1.1 for k in range(1, 9))
    elif kind == 'pluck':
        w = np.sin(ph) + 0.5 * np.sin(2 * ph) * np.exp(-t * 12) + 0.25 * np.sin(3 * ph) * np.exp(-t * 20)
    elif kind == 'wood':
        w = np.sin(ph) * np.exp(-t * 40) + 0.3 * np.sin(1.5 * ph) * np.exp(-t * 60)
    else:
        raise ValueError(kind)
    return w * env(n, a, r)


def seq(notes, gap_tail=0.4):
    """notes: (start, freq, dur, kind, kw)"""
    total = max(s + d for s, _, d, _, _ in notes) + gap_tail
    out = np.zeros(int(total * SR))
    for s, f, d, k, kw in notes:
        w = tone(f, d, k, **kw)
        i = int(s * SR)
        out[i:i + len(w)] += w
    return out


def noise(dur, lp=0.02, r=0.3):
    n = int(dur * SR)
    x = np.random.default_rng(1).standard_normal(n)
    y = np.zeros(n)
    acc = 0.0
    for i in range(n):           # einfacher Tiefpass
        acc += lp * (x[i] - acc)
        y[i] = acc
    return y / (np.abs(y).max() + 1e-9) * env(n, 0.01, r)


def save(name, data):
    data = data / (np.abs(data).max() + 1e-9) * 0.85
    pcm = (data * 32767).astype(np.int16)
    with tempfile.NamedTemporaryFile(suffix='.wav', delete=False) as f:
        tmp = f.name
    with wave.open(tmp, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
    path = os.path.join(SND, name.replace('.', '_') + '.ogg')
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-c:a', 'libvorbis', '-q:a', '4', path], check=True)
    os.unlink(tmp)
    return name


def n(semi): return 440 * 2 ** ((semi - 9) / 12)   # 0 = C4 (ca. 261 Hz)


S = {}
# Menüs
S['ui.open'] = save('ui.open', seq([(0, n(12), 0.25, 'bell', {'r': 0.15}), (0.06, n(19), 0.3, 'bell', {'r': 0.18})], 0.25))
S['ui.click'] = save('ui.click', seq([(0, n(24), 0.08, 'wood', {'r': 0.04})], 0.05))
S['ui.success'] = save('ui.success', seq([(0, n(12), 0.2, 'pluck', {}), (0.09, n(16), 0.2, 'pluck', {}), (0.18, n(19), 0.4, 'pluck', {'r': 0.3})], 0.3))
# Kolosseum
S['arena.horn'] = save('arena.horn', seq([(0, n(-5), 0.5, 'brass', {'a': 0.06, 'r': 0.5, 'vib': 0.4}), (0.45, n(0), 1.1, 'brass', {'a': 0.05, 'r': 0.9, 'vib': 0.6})], 0.4))
S['arena.win'] = save('arena.win', seq([(0, n(7), 0.2, 'brass', {'r': 0.2}), (0.16, n(7), 0.2, 'brass', {'r': 0.2}), (0.32, n(7), 0.2, 'brass', {'r': 0.2}),
                                        (0.5, n(12), 0.9, 'brass', {'a': 0.02, 'r': 0.7, 'vib': 0.5}), (0.5, n(16), 0.9, 'brass', {'a': 0.02, 'r': 0.7}), (0.5, n(19), 0.9, 'brass', {'a': 0.02, 'r': 0.7})], 0.5))
S['arena.crowd'] = save('arena.crowd', noise(1.8, 0.06, 0.8) + 0.3 * noise(1.8, 0.2, 0.5))
# NPCs
S['npc.greet'] = save('npc.greet', seq([(0, n(19), 0.18, 'sine', {'vib': 0.8, 'r': 0.12}), (0.12, n(24), 0.22, 'sine', {'vib': 0.8, 'r': 0.15})], 0.2))
S['npc.hum'] = save('npc.hum', seq([(0, n(7), 0.25, 'sine', {'vib': 1.2, 'r': 0.2}), (0.18, n(4), 0.3, 'sine', {'vib': 1.2, 'r': 0.25})], 0.2))
# Stadt-Events
S['event.fanfare'] = save('event.fanfare', seq([(0, n(0), 0.25, 'brass', {}), (0.2, n(4), 0.25, 'brass', {}), (0.4, n(7), 0.25, 'brass', {}),
                                                (0.6, n(12), 1.0, 'brass', {'a': 0.02, 'r': 0.8, 'vib': 0.5})], 0.4))
S['boss.roar'] = save('boss.roar', noise(1.4, 0.015, 0.6) + 0.5 * seq([(0, n(-24), 1.2, 'brass', {'a': 0.08, 'r': 0.6, 'vib': 3})], 0.2)[:int(1.4 * SR)])

json.dump({k: {"sounds": [{"name": "worldevolution:" + k.replace('.', '_')}]} for k in S},
          open(os.path.join(OUT, 'assets/worldevolution/sounds.json'), 'w'), indent=2)
print('sounds ok', len(S))
