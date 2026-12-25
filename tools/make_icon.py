#!/usr/bin/env python3
"""Draws the app's icon: a brass wheel with a keyhole, the pins of the lock lined up in its light. Needs Pillow. Usage: tools/make_icon.py"""
import math
import pathlib
from PIL import Image, ImageChops, ImageDraw, ImageFilter

RES = pathlib.Path(__file__).resolve().parent.parent / "app/app/src/main/res"
N = 1024
K = 2  # drawn larger, then scaled down


def blank():
    return Image.new("RGBA", (N * K, N * K), (0, 0, 0, 0))


def ramp(top, bottom):
    col = Image.new("RGBA", (1, N * K))
    for y in range(N * K):
        t = y / (N * K - 1)
        col.putpixel((0, y), tuple(round(a + (b - a) * t) for a, b in zip(top, bottom)) + (255,))
    return col.resize((N * K, N * K))


def masked(picture, mask):
    out = blank()
    out.paste(picture, (0, 0), mask)
    return out


def disc(r, cx=N / 2, cy=N / 2):
    m = Image.new("L", (N * K, N * K), 0)
    ImageDraw.Draw(m).ellipse([(cx - r) * K, (cy - r) * K, (cx + r) * K, (cy + r) * K], fill=255)
    return m


def gear(r, teeth=16):
    m = Image.new("L", (N * K, N * K), 0)
    line = []
    for i in range(teeth):
        for a, q in ((-0.30, 0.90), (-0.17, 1.0), (0.17, 1.0), (0.30, 0.90)):
            t = 2 * math.pi * (i + a) / teeth
            line.append(((N / 2 + r * q * math.sin(t)) * K, (N / 2 - r * q * math.cos(t)) * K))
    ImageDraw.Draw(m).polygon(line, fill=255)
    return m.filter(ImageFilter.GaussianBlur(4 * K)).point(lambda v: max(0, min(255, (v - 118) * 14)))


back = masked(ramp((46, 34, 30), (16, 13, 17)), disc(N / 2))
glow = blank()
ImageDraw.Draw(glow).ellipse([N * K * 0.2, N * K * 0.2, N * K * 0.8, N * K * 0.8], fill=(255, 168, 72, 120))
back = Image.composite(Image.alpha_composite(back, glow.filter(ImageFilter.GaussianBlur(90 * K))), blank(), disc(N / 2))

# the wheel with a round window
wheel = ImageChops.subtract(gear(352), disc(214))
front = masked(ramp((255, 219, 142), (160, 104, 34)), wheel)
edge = ImageChops.subtract(wheel, ImageChops.offset(wheel, 0, 5 * K))
front = Image.alpha_composite(front, masked(Image.new("RGBA", front.size, (255, 246, 214, 170)), edge))
window = masked(ramp((24, 19, 24), (38, 25, 20)), disc(216))
front = Image.alpha_composite(window, front)
# five pins, each cut in two, every cut on one line of light
draw = ImageDraw.Draw(front)
for i, low in enumerate((92, 128, 74, 112, 84)):
    x = N / 2 + (i - 2) * 66
    draw.rounded_rectangle([(x - 22) * K, (512 + 8) * K, (x + 22) * K, (512 + 8 + low) * K], 12 * K, fill=(214, 122, 74, 255))
    draw.rounded_rectangle([(x - 22) * K, (512 - 8 - 110) * K, (x + 22) * K, (512 - 8) * K], 8 * K, fill=(206, 214, 224, 255))
light = blank()
ImageDraw.Draw(light).rounded_rectangle([(N / 2 - 178) * K, 505 * K, (N / 2 + 178) * K, 519 * K], 7 * K, fill=(255, 214, 120, 255))
for blur in (26, 9):
    front = Image.alpha_composite(front, Image.composite(light.filter(ImageFilter.GaussianBlur(blur * K)), blank(), disc(216)))
front = Image.alpha_composite(front, light)


def small(im, size=N):
    return im.resize((size, size), Image.LANCZOS)


def field(im):
    """White inside, falling to black over the last 28 pixels before the edge, as in the template's own files."""
    a = small(im).getchannel("A")
    soft = a.filter(ImageFilter.GaussianBlur(12)).point(lambda v: max(0, min(255, (v - 128) * 2)))
    out = Image.merge("RGBA", (soft, soft, soft, a))
    return out


small(back).save(RES / "drawable/icon_3d_layer_0.png", optimize=True)
small(front).save(RES / "drawable/icon_3d_layer_1.png", optimize=True)
field(back).save(RES / "drawable/icon_3d_sdf_0.png", optimize=True)
field(front).save(RES / "drawable/icon_3d_sdf_1.png", optimize=True)
flat = Image.alpha_composite(back, front)
small(flat).save(RES / "mipmap-xxxhdpi/ic_spatial_launcher.png", optimize=True)
# the adaptive icon shows the middle two thirds
wide = Image.new("RGBA", (1424, 1424), (16, 13, 17, 255))
wide.alpha_composite(small(flat, 1000), (212, 212))
wide.save(RES / "drawable/ic_launcher_foreground.png", optimize=True)
