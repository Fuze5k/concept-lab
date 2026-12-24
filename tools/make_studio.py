#!/usr/bin/env python3
"""Paints the light the metal reflects: a small photo studio as an equirectangular Radiance .hdr. No photo, no download.
Usage: tools/make_studio.py OUT.hdr"""
import math
import sys

W, H = 512, 256


def soft(d, inner, outer):
    t = min(1.0, max(0.0, (outer - d) / (outer - inner)))
    return t * t * (3 - 2 * t)


def box(az, el, caz, cel, w, h, edge):
    """1 inside a soft-edged panel centred at (caz, cel), degrees."""
    da = abs((az - caz + 180) % 360 - 180)
    return soft(da, w / 2 - edge, w / 2 + edge) * soft(abs(el - cel), h / 2 - edge, h / 2 + edge)


# azimuth 0 is where the player stands, 90 is on the player's right; elevation up is positive
PANELS = [
    # az, el, width, height, edge, colour, strength
    (-48, 42, 62, 34, 5, (1.00, 0.90, 0.76), 9.0),   # large warm softbox, up left
    (62, 24, 14, 74, 4, (0.70, 0.85, 1.00), 6.0),    # tall cool strip on the right
    (8, 74, 80, 16, 6, (1.00, 0.97, 0.92), 5.0),     # narrow light overhead
    (168, 28, 96, 12, 5, (1.00, 0.82, 0.58), 5.0),   # warm rim from behind
    (-118, 12, 18, 60, 6, (0.80, 0.88, 1.00), 2.5),  # weak cool strip, far left
    (-6, 16, 46, 26, 13, (1.00, 0.93, 0.84), 1.5),   # weak wide light from the player's side, fills the faces
    (0, -32, 120, 16, 8, (1.00, 0.78, 0.55), 0.45),  # light coming back from the wooden plate
]


def light(az, el):
    up = (el + 90) / 180
    base = 0.05 + 0.20 * up * up
    c = [base * 1.02, base, base * 1.0]
    if el < 0:
        c = [0.055, 0.045, 0.038]
    for caz, cel, w, h, edge, colour, k in PANELS:
        a = box(az, el, caz, cel, w, h, edge)
        if a > 0:
            c = [v + a * k * q for v, q in zip(c, colour)]
    return c


def rgbe(c):
    m = max(c)
    if m < 1e-9:
        return (0, 0, 0, 0)
    f, e = math.frexp(m)
    s = f * 256 / m
    return (min(255, int(c[0] * s)), min(255, int(c[1] * s)), min(255, int(c[2] * s)), e + 128)


def main():
    out = bytearray(b"#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y %d +X %d\n" % (H, W))
    for y in range(H):
        el = 90 - (y + 0.5) * 180 / H
        row = [rgbe(light((x + 0.5) * 360 / W - 180, el)) for x in range(W)]
        out += bytes((2, 2, W >> 8, W & 255))
        for ch in range(4):
            line = bytes(p[ch] for p in row)
            for i in range(0, W, 128):
                out += bytes((128,)) + line[i:i + 128]
    open(sys.argv[1], "wb").write(out)


main()
