#!/usr/bin/env python3
"""Validate ConceptScene JSON (conceptlab/1). The rules mirror core/ (Kotlin); see spec/FORMAT.md.

Usage: validate.py FILE...        exit 0 when every file is valid, 1 otherwise.
       validate.py --expect-invalid FILE...   each file must fail; the file stem must start with the error code.
"""
import json
import re
import sys

SCHEMA = "conceptlab/1"
SHAPES = {"box", "sphere", "cylinder", "cone"}
ANIMS = {"spin", "pulse", "bob"}
AXES = {"x", "y", "z"}
ID_SCENE = re.compile(r"^[a-z][a-z0-9-]{0,39}$")
ID_PART = re.compile(r"^[a-z][a-z0-9_]{0,31}$")
COLOR = re.compile(r"^#[0-9A-Fa-f]{6}$")
X_RANGE = (-0.6, 0.6)
Y_RANGE = (-0.05, 1.1)
Z_RANGE = (-0.6, 0.6)

ROOT_KEYS = {"schema", "id", "title", "summary", "parts", "flows", "steps"}
PART_KEYS = {"id", "name", "shape", "pos", "size", "color", "rot", "opacity", "info", "anim"}
ANIM_KEYS = {"type", "axis", "speed"}
FLOW_KEYS = {"id", "label", "color", "points", "speed", "dots"}
STEP_KEYS = {"title", "text", "highlight", "flows", "moves"}
MOVE_KEYS = {"part", "pos"}


def _num(v):
    return isinstance(v, (int, float)) and not isinstance(v, bool) and v == v and abs(v) != float("inf")


def _vec3(v):
    return isinstance(v, list) and len(v) == 3 and all(_num(x) for x in v)


def _text(v, lo, hi):
    return isinstance(v, str) and lo <= len(v.strip()) and len(v) <= hi


class Errors(list):
    def add(self, code, path, msg):
        self.append((code, path, msg))


def _keys(obj, allowed, path, errs):
    for k in obj:
        if k not in allowed:
            errs.add("unknown_key", path, f"unknown key '{k}'")


def _in_bounds(pos, half, errs, path, what):
    for axis, (lo, hi), c, h in zip("xyz", (X_RANGE, Y_RANGE, Z_RANGE), pos, half):
        if c - h < lo - 1e-9 or c + h > hi + 1e-9:
            errs.add("out_of_bounds", path, f"{what} leaves the model space on {axis}: {c - h:.3f}..{c + h:.3f}, allowed {lo}..{hi}")
            return


def validate(doc):
    errs = Errors()
    if not isinstance(doc, dict):
        errs.add("bad_type", "$", "root must be an object")
        return errs
    _keys(doc, ROOT_KEYS, "$", errs)
    if doc.get("schema") != SCHEMA:
        errs.add("bad_schema", "$.schema", f"must be '{SCHEMA}'")
    if not (isinstance(doc.get("id"), str) and ID_SCENE.match(doc["id"])):
        errs.add("bad_id", "$.id", "id must match ^[a-z][a-z0-9-]{0,39}$")
    if not _text(doc.get("title"), 1, 60):
        errs.add("bad_text", "$.title", "title must be 1-60 characters")
    if not _text(doc.get("summary"), 1, 200):
        errs.add("bad_text", "$.summary", "summary must be 1-200 characters")

    parts = doc.get("parts")
    flows = doc.get("flows", [])
    steps = doc.get("steps")
    if not isinstance(parts, list) or not 3 <= len(parts) <= 40:
        errs.add("bad_count", "$.parts", "parts must be a list of 3-40")
        parts = []
    if not isinstance(flows, list) or len(flows) > 8:
        errs.add("bad_count", "$.flows", "flows must be a list of at most 8")
        flows = []
    if not isinstance(steps, list) or not 3 <= len(steps) <= 8:
        errs.add("bad_count", "$.steps", "steps must be a list of 3-8")
        steps = []

    part_ids = set()
    for i, p in enumerate(parts):
        path = f"$.parts[{i}]"
        if not isinstance(p, dict):
            errs.add("bad_type", path, "part must be an object")
            continue
        _keys(p, PART_KEYS, path, errs)
        pid = p.get("id")
        if not (isinstance(pid, str) and ID_PART.match(pid)):
            errs.add("bad_id", path + ".id", "id must match ^[a-z][a-z0-9_]{0,31}$")
        elif pid in part_ids:
            errs.add("duplicate_id", path + ".id", f"duplicate part id '{pid}'")
        else:
            part_ids.add(pid)
        if not _text(p.get("name"), 1, 40):
            errs.add("bad_text", path + ".name", "name must be 1-40 characters")
        if not _text(p.get("info"), 1, 240):
            errs.add("bad_text", path + ".info", "info must be 1-240 characters")
        if p.get("shape") not in SHAPES:
            errs.add("bad_shape", path + ".shape", f"shape must be one of {sorted(SHAPES)}")
        if not (isinstance(p.get("color"), str) and COLOR.match(p["color"])):
            errs.add("bad_color", path + ".color", "color must be #RRGGBB")
        if "opacity" in p and not (_num(p["opacity"]) and 0.15 <= p["opacity"] <= 1):
            errs.add("bad_number", path + ".opacity", "opacity must be 0.15-1")
        size_ok = _vec3(p.get("size")) and all(0.005 <= s <= 1.2 for s in p["size"])
        if not size_ok:
            errs.add("bad_size", path + ".size", "size must be 3 numbers, each 0.005-1.2")
        pos_ok = _vec3(p.get("pos"))
        if not pos_ok:
            errs.add("bad_vector", path + ".pos", "pos must be 3 numbers")
        rot = p.get("rot")
        if rot is not None and not _vec3(rot):
            errs.add("bad_vector", path + ".rot", "rot must be 3 numbers")
            rot = None
        if size_ok and pos_ok:
            if rot and any(abs(r) > 1e-9 for r in rot):
                half = [max(p["size"]) / 2] * 3
            else:
                half = [s / 2 for s in p["size"]]
            _in_bounds(p["pos"], half, errs, path, "part")
        a = p.get("anim")
        if a is not None:
            if not isinstance(a, dict):
                errs.add("bad_type", path + ".anim", "anim must be an object")
            else:
                _keys(a, ANIM_KEYS, path + ".anim", errs)
                if a.get("type") not in ANIMS:
                    errs.add("bad_anim", path + ".anim.type", f"type must be one of {sorted(ANIMS)}")
                if "axis" in a and a["axis"] not in AXES:
                    errs.add("bad_anim", path + ".anim.axis", "axis must be x, y or z")
                if not (_num(a.get("speed")) and 0.05 <= a["speed"] <= 2):
                    errs.add("bad_anim", path + ".anim.speed", "speed must be 0.05-2")

    flow_ids = set()
    for i, f in enumerate(flows):
        path = f"$.flows[{i}]"
        if not isinstance(f, dict):
            errs.add("bad_type", path, "flow must be an object")
            continue
        _keys(f, FLOW_KEYS, path, errs)
        fid = f.get("id")
        if not (isinstance(fid, str) and ID_PART.match(fid)):
            errs.add("bad_id", path + ".id", "id must match ^[a-z][a-z0-9_]{0,31}$")
        elif fid in flow_ids:
            errs.add("duplicate_id", path + ".id", f"duplicate flow id '{fid}'")
        else:
            flow_ids.add(fid)
        if not _text(f.get("label"), 1, 40):
            errs.add("bad_text", path + ".label", "label must be 1-40 characters")
        if not (isinstance(f.get("color"), str) and COLOR.match(f["color"])):
            errs.add("bad_color", path + ".color", "color must be #RRGGBB")
        if not (_num(f.get("speed")) and 0.05 <= f["speed"] <= 1):
            errs.add("bad_number", path + ".speed", "speed must be 0.05-1")
        if "dots" in f and not (isinstance(f["dots"], int) and not isinstance(f["dots"], bool) and 1 <= f["dots"] <= 12):
            errs.add("bad_number", path + ".dots", "dots must be an integer 1-12")
        pts = f.get("points")
        if not (isinstance(pts, list) and 2 <= len(pts) <= 16 and all(_vec3(q) for q in pts)):
            errs.add("bad_vector", path + ".points", "points must be 2-16 positions of 3 numbers")
        else:
            for j, q in enumerate(pts):
                _in_bounds(q, (0, 0, 0), errs, f"{path}.points[{j}]", "flow point")

    for i, s in enumerate(steps):
        path = f"$.steps[{i}]"
        if not isinstance(s, dict):
            errs.add("bad_type", path, "step must be an object")
            continue
        _keys(s, STEP_KEYS, path, errs)
        if not _text(s.get("title"), 1, 48):
            errs.add("bad_text", path + ".title", "title must be 1-48 characters")
        if not _text(s.get("text"), 1, 280):
            errs.add("bad_text", path + ".text", "text must be 1-280 characters")
        for key, known in (("highlight", part_ids), ("flows", flow_ids)):
            refs = s.get(key, [])
            if not (isinstance(refs, list) and all(isinstance(r, str) for r in refs)):
                errs.add("bad_type", f"{path}.{key}", f"{key} must be a list of ids")
                continue
            for r in refs:
                if r not in known:
                    errs.add("unknown_ref", f"{path}.{key}", f"unknown id '{r}'")
        moves = s.get("moves", [])
        if not isinstance(moves, list):
            errs.add("bad_type", path + ".moves", "moves must be a list")
            moves = []
        for j, m in enumerate(moves):
            mp = f"{path}.moves[{j}]"
            if not isinstance(m, dict):
                errs.add("bad_type", mp, "move must be an object")
                continue
            _keys(m, MOVE_KEYS, mp, errs)
            if m.get("part") not in part_ids:
                errs.add("unknown_ref", mp + ".part", f"unknown part '{m.get('part')}'")
            if not _vec3(m.get("pos")):
                errs.add("bad_vector", mp + ".pos", "pos must be 3 numbers")
            else:
                # size of the moved part decides the margin
                part = next((p for p in parts if isinstance(p, dict) and p.get("id") == m.get("part")), None)
                if part and _vec3(part.get("size")):
                    rotated = _vec3(part.get("rot")) and any(abs(r) > 1e-9 for r in part["rot"])
                    half = [max(part["size"]) / 2] * 3 if rotated else [x / 2 for x in part["size"]]
                    _in_bounds(m["pos"], half, errs, mp, "moved part")
    return errs


def main(argv):
    expect_invalid = "--expect-invalid" in argv
    files = [a for a in argv if not a.startswith("--")]
    if not files:
        print(__doc__)
        return 2
    bad = 0
    for f in files:
        try:
            doc = json.load(open(f))
        except (OSError, ValueError) as e:
            print(f"FAIL {f}: cannot read JSON: {e}")
            bad += 1
            continue
        errs = validate(doc)
        if expect_invalid:
            stem = f.rsplit("/", 1)[-1].rsplit(".", 1)[0]
            codes = {c for c, _, _ in errs}
            want = stem.split("__")[0]
            if want in codes:
                print(f"ok   {f}: rejected with {want}")
            else:
                print(f"FAIL {f}: expected {want}, got {sorted(codes) or 'valid'}")
                bad += 1
        elif errs:
            bad += 1
            print(f"FAIL {f}")
            for c, p, m in errs:
                print(f"  [{c}] {p}: {m}")
        else:
            print(f"ok   {f}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
