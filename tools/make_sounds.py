#!/usr/bin/env python3
"""The lock's sounds, made from damped sine partials only: no noise, so nothing can hiss. Never plays anything.
Usage: tools/make_lock_sounds.py OUT_DIR"""
import math
import struct
import sys
import wave

RATE = 48000


def struck(length, partials, attack=0.002):
    """partials: (frequency, loudness, seconds until it has fallen to a third)"""
    out = [0.0] * int(length * RATE)
    for f, a, d in partials:
        for i in range(len(out)):
            t = i / RATE
            rise = 0.5 - 0.5 * math.cos(math.pi * min(1.0, t / attack))
            out[i] += a * rise * math.exp(-t / d * 1.1) * math.sin(2 * math.pi * f * t)
    return out


def mix(length, *layers):
    out = [0.0] * int(length * RATE)
    for at, gain, s in layers:
        o = int(at * RATE)
        for i, v in enumerate(s):
            if o + i < len(out):
                out[o + i] += gain * v
    return out


def save(path, s, peak):
    fade = int(0.012 * RATE)
    for i in range(fade):
        s[-1 - i] *= i / fade
    k = peak / max(abs(v) for v in s)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(32767 * k * v)) for v in s))


def pin(step):
    """A brass pin drops off a tooth: a short, round tick with a small body under it."""
    k = 1 + 0.045 * step
    return struck(0.16, [(410 * k, 0.8, 0.030), (1020 * k, 0.55, 0.022), (1690 * k, 0.28, 0.014), (2540 * k, 0.10, 0.008)], 0.0012)


def chime(step):
    f = [293.66, 369.99, 440.0, 587.33, 739.99][step]  # D major, going up along the edge
    return struck(1.5, [(f, 1.0, 0.55), (f * 2.0, 0.30, 0.34), (f * 2.76, 0.12, 0.16), (f * 0.5, 0.25, 0.40)], 0.004)


def refuse():
    knock = struck(0.22, [(148, 1.0, 0.055), (236, 0.6, 0.040), (415, 0.28, 0.024), (905, 0.10, 0.012)], 0.002)
    return mix(0.32, (0.0, 1.0, knock), (0.085, 0.45, knock))


def turn():
    n = int(1.0 * RATE)
    roll = []
    phase = 0.0
    for i in range(n):
        t = i / n
        phase += 2 * math.pi * (66 + 22 * t) / RATE
        roll.append(math.sin(math.pi * t) ** 2 * (math.sin(phase) + 0.35 * math.sin(2 * phase)))
    thunk = struck(0.9, [(73.4, 1.0, 0.20), (110, 0.8, 0.15), (220, 0.35, 0.09), (440, 0.14, 0.05), (980, 0.06, 0.02)], 0.003)
    return mix(1.9, (0.0, 0.22, roll), (0.88, 1.0, thunk))


def lift():
    a = struck(0.30, [(1180, 0.6, 0.050), (1790, 0.35, 0.035), (2620, 0.12, 0.020)], 0.002)
    return mix(0.45, (0.0, 0.8, a), (0.07, 0.5, a))


def door():
    """The little door swings open: a soft broken chord that stays open at the top."""
    layers = []
    for n, (at, f) in enumerate([(0.00, 293.66), (0.13, 440.0), (0.26, 587.33), (0.40, 739.99), (0.58, 880.0)]):
        layers.append((at, 1.0 - 0.10 * n, struck(2.2, [(f, 1.0, 0.85), (f * 2.0, 0.22, 0.45), (f * 0.5, 0.28, 0.60)], 0.012)))
    return mix(2.8, *layers)


def valve():
    """A valve drops onto its seat: a small dull tick."""
    return struck(0.12, [(620, 0.8, 0.018), (1340, 0.30, 0.010), (300, 0.5, 0.026)], 0.0012)


def spark():
    return struck(0.10, [(1870, 0.7, 0.012), (2490, 0.3, 0.008)], 0.0010)


def fire():
    """The mixture burns: one round push, felt more than heard."""
    n = int(0.55 * RATE)
    push, phase = [], 0.0
    for i in range(n):
        t = i / RATE
        phase += 2 * math.pi * (58 + 62 * math.exp(-t / 0.035)) / RATE
        push.append(min(1.0, t / 0.005) * math.exp(-t / 0.13) * (math.sin(phase) + 0.28 * math.sin(2 * phase)))
    return push


def stop():
    return struck(0.30, [(392, 0.7, 0.09), (784, 0.25, 0.05), (196, 0.5, 0.10)], 0.003)


out = sys.argv[1]
for i in range(5):
    save(f"{out}/pin{i}.wav", pin(i), 0.32)
    save(f"{out}/chime{i}.wav", chime(i), 0.30)
save(f"{out}/refuse.wav", refuse(), 0.45)
save(f"{out}/turn.wav", turn(), 0.60)
save(f"{out}/lift.wav", lift(), 0.14)
save(f"{out}/door.wav", door(), 0.34)
save(f"{out}/valve.wav", valve(), 0.12)
save(f"{out}/spark.wav", spark(), 0.08)
save(f"{out}/fire.wav", fire(), 0.42)
save(f"{out}/stop.wav", stop(), 0.20)
