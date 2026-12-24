#!/usr/bin/env python3
"""Offline sketch of a ConceptScene (orthographic, painter's algorithm) to check layout before the emulator exists.

Usage: preview.py FILE.json OUT_DIR [yaw_deg] [pitch_deg]   writes one PNG per step (cumulative moves applied).
It is a layout check only: the real look comes from the PICO renderer.
"""
import json
import math
import os
import sys

from PIL import Image, ImageDraw

W, H, SCALE = 560, 560, 380


def rot_matrix(rx, ry, rz):
    rx, ry, rz = map(math.radians, (rx, ry, rz))
    cx, sx, cy, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    Rx = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    Ry = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    Rz = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    def mul(a, b):
        return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
    return mul(Rz, mul(Ry, Rx))


def apply(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


def local_points(p):
    sx, sy, sz = p["size"]
    shape = p["shape"]
    if shape == "box":
        return [[x * sx / 2, y * sy / 2, z * sz / 2] for x in (-1, 1) for y in (-1, 1) for z in (-1, 1)]
    pts = []
    n = 14
    for k in range(n):
        a = 2 * math.pi * k / n
        cx, cz = math.cos(a) * sx / 2, math.sin(a) * sz / 2
        if shape == "cylinder":
            pts += [[cx, -sy / 2, cz], [cx, sy / 2, cz]]
        elif shape == "cone":
            pts += [[cx, -sy / 2, cz]]
        else:  # sphere: ring set approximates the silhouette
            for t in range(-2, 3):
                lat = math.pi * t / 5
                pts.append([cx * math.cos(lat), sy / 2 * math.sin(lat), cz * math.cos(lat)])
    if shape == "cone":
        pts.append([0, sy / 2, 0])
    return pts


def hull(points):
    pts = sorted(set((round(x, 2), round(y, 2)) for x, y in points))
    if len(pts) <= 2:
        return pts
    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
    lower, upper = [], []
    for p in pts:
        while len(lower) >= 2 and cross(lower[-2], lower[-1], p) <= 0:
            lower.pop()
        lower.append(p)
    for p in reversed(pts):
        while len(upper) >= 2 and cross(upper[-2], upper[-1], p) <= 0:
            upper.pop()
        upper.append(p)
    return lower[:-1] + upper[:-1]


def hexrgb(c):
    return tuple(int(c[i:i + 2], 16) for i in (1, 3, 5))


def project(v, yaw, pitch):
    y, p = math.radians(yaw), math.radians(pitch)
    x1 = v[0] * math.cos(y) + v[2] * math.sin(y)
    z1 = -v[0] * math.sin(y) + v[2] * math.cos(y)
    y2 = v[1] * math.cos(p) - z1 * math.sin(p)
    z2 = v[1] * math.sin(p) + z1 * math.cos(p)
    return (W / 2 + x1 * SCALE, H * 0.9 - y2 * SCALE), z2


def render(doc, step_i, yaw, pitch):
    img = Image.new("RGB", (W, H), (18, 22, 32))
    layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer, "RGBA")
    pos = {p["id"]: list(p["pos"]) for p in doc["parts"]}
    for s in doc["steps"][: step_i + 1]:
        for m in s.get("moves", []):
            pos[m["part"]] = list(m["pos"])
    step = doc["steps"][step_i]
    hl = set(step.get("highlight", []))
    items = []
    for p in doc["parts"]:
        m = rot_matrix(*p.get("rot", [0, 0, 0]))
        pts = [[a + b for a, b in zip(apply(m, q), pos[p["id"]])] for q in local_points(p)]
        proj = [project(q, yaw, pitch) for q in pts]
        depth = sum(z for _, z in proj) / len(proj)
        poly = hull([xy for xy, _ in proj])
        items.append((depth, p, poly))
    items.sort(key=lambda t: t[0])
    for _, p, poly in items:
        r, g, b = hexrgb(p["color"])
        a = int(255 * p.get("opacity", 1))
        if hl and p["id"] not in hl:
            a = int(a * 0.3)
        if len(poly) >= 3:
            d.polygon(poly, fill=(r, g, b, a), outline=(255, 255, 255, min(a, 90)))
    for fid in step.get("flows", []):
        f = next(x for x in doc["flows"] if x["id"] == fid)
        pts = [project(q, yaw, pitch)[0] for q in f["points"]]
        d.line(pts, fill=hexrgb(f["color"]) + (255,), width=3)
        for q in pts:
            d.ellipse([q[0] - 4, q[1] - 4, q[0] + 4, q[1] + 4], fill=(255, 255, 255, 230))
    img.paste(layer, (0, 0), layer)
    dd = ImageDraw.Draw(img)
    dd.text((12, 10), f"{doc['title']}  |  step {step_i + 1}/{len(doc['steps'])}: {step['title']}", fill=(235, 235, 235))
    return img


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    doc = json.load(open(argv[0]))
    out = argv[1]
    yaw = float(argv[2]) if len(argv) > 2 else -25
    pitch = float(argv[3]) if len(argv) > 3 else 18
    os.makedirs(out, exist_ok=True)
    for i in range(len(doc["steps"])):
        render(doc, i, yaw, pitch).save(os.path.join(out, f"{doc['id']}-step{i + 1}.png"))
    print("wrote", len(doc["steps"]), "images to", out)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
