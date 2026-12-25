#!/usr/bin/env python3
"""Points, clicks and drags in the room through the emulator's own controller (its local test server).
Usage: tools/hand.py tap PLACE | tools/hand.py drag PLACE DX DY DZ [seconds] | tools/hand.py turn PLACE X Y DEGREES [seconds]
turn goes round the point X,Y of the room, clockwise. PLACE is a name (key_steel, key_gold, bow, lock...) shelf_ID, mm:X,Y,Z in a scene, or X,Y,Z in metres of the room. The emulator must have been started by tools/emulator.sh."""
import json
import math
import os
import socket
import struct
import subprocess
import sys
import time
import uuid

# Measured on 2026-12-24 from the app's log of hits and drags: the emulated controller is held 26 cm in front of
# the head and 9 cm above the camera.
HOME = (-0.032, 1.65, -0.256)
TAN_HALF = math.tan(math.radians(40))
TABLE = (0.0, 1.26, -1.08)  # Room.kt; the takes leave the table where it stands


def lock(x, y, z):
    return tuple(t + 1.10 * v for t, v in zip(TABLE, (x, y + 0.18, z)))


def engine(x, y, z):
    return tuple(t + 0.98 * v for t, v in zip(TABLE, (x, y, z)))


def watch(x, y, z):
    return tuple(t + 1.5 * v for t, v in zip(TABLE, (x, y + 0.024, z)))


PLACES = {"key_steel": lock(0.284, 0.0, -0.062), "key_gold": lock(0.386, 0.0, -0.062), "bow": lock(0.185, -0.005, 0.0), "lock": lock(0.0, 0.0, 0.04),
          "wheel_right": engine(0.137, 0.195, -0.015), "wheel_top": engine(0.0, 0.34, -0.015),
          "dial_intake": engine(0.024, 0.086, 0.125), "dial_compression": engine(0.024, 0.056, 0.140),
          "dial_power": engine(-0.024, 0.056, 0.140), "dial_exhaust": engine(-0.024, 0.086, 0.125)}


PLACES.update({"knob": (TABLE[0] + 0.612, TABLE[1] + 0.045, TABLE[2] + 0.0), "base": (TABLE[0], TABLE[1] + 0.015, TABLE[2] + 0.140)})
PLACES.update({"key_top": watch(-0.105, 0.128 + 0.045, 0.04), "balance": watch(0.1168, 0.2231, 0.03), "balance_right": watch(0.1168 + 0.045, 0.2231, 0.03)})


def said(what):
    """The rest of the app's last log line that has [what] in it."""
    log = subprocess.run(["adb", "logcat", "-d", "-s", "ConceptLab"], capture_output=True, text=True).stdout
    return [l for l in log.splitlines() if what in l][-1].split(what)[1]


def place_of(name):
    """shelf_NAME: a thing in the library. mm:X,Y,Z: a point of the scene on stage, in the scene's own millimetres."""
    if name.startswith("shelf_"):
        x, y, z = map(float, dict(x.split("=") for x in (os.environ.get("SHELF") or said(": shelf ")).split())[name[6:]].split(","))
        return TABLE[0] + x, TABLE[1] + y, TABLE[2] + z
    if name.startswith("mm:"):
        x, y, z = (float(v) / 1000 for v in name[3:].split(","))
        k = float(said(" size "))
        return TABLE[0] + k * x, TABLE[1] + k * (y + 0.030), TABLE[2] + k * z
    return PLACES.get(name) or tuple(map(float, name.split(",")))


def read(s, n):
    b = b""
    while len(b) < n:
        c = s.recv(n - len(b))
        if not c:
            raise ConnectionError("closed")
        b += c
    return b


def call(**q):
    body = json.dumps({"version": 1, "requestId": uuid.uuid4().hex, **q}).encode()
    with socket.create_connection(("127.0.0.1", 20178), timeout=10) as s:
        s.sendall(struct.pack(">II", 2, len(body)) + body)
        a = json.loads(read(s, struct.unpack(">I", read(s, 4))[0]))
    if not a.get("ok"):
        raise SystemExit("emulator: " + str(a.get("error")))
    return a["data"]


def screen(p):
    """Where on the emulator's view the ray to [p] goes through."""
    x, y, z = (p[i] - HOME[i] for i in range(3))
    yaw, pitch = math.atan2(x, -z), math.asin(y / math.sqrt(x * x + y * y + z * z))
    return round(0.5 + math.tan(yaw) / (2 * TAN_HALF), 4), round(0.5 - math.tan(pitch) / math.cos(yaw) / (2 * TAN_HALF), 4)


def finish(action):
    for _ in range(100):
        state = call(op="get_input_action", actionId=action).get("state")
        if state in ("completed", "failed"):
            return state
        time.sleep(0.1)
    return "timeout"


verb, place = sys.argv[1:3]
at = place_of(place)
for _ in range(40):  # an action that is still under way holds the hand
    try:
        call(op="set_interaction_mode", mode="controller_right")
        break
    except SystemExit:
        time.sleep(0.25)
time.sleep(0.2)
if verb == "tap":
    x, y = screen(at)
    a = call(op="inject_guest_tap", source="controller", hand="right", x=x, y=y, holdMs=250)
elif verb == "turn":
    cx, cy, degrees = map(float, sys.argv[3:6])
    if place.startswith("mm:"):  # then the middle is given in millimetres too
        cx, cy = place_of(f"mm:{cx},{cy},0")[:2]
    seconds = float(sys.argv[6]) if len(sys.argv) > 6 else 2.0
    path = []
    for i in range(37):
        t = -math.radians(degrees) * i / 36
        dx, dy = at[0] - cx, at[1] - cy
        x, y = screen((cx + dx * math.cos(t) - dy * math.sin(t), cy + dx * math.sin(t) + dy * math.cos(t), at[2]))
        path.append({"x": x, "y": y, "atMs": int(1000 * seconds * i / 36)})
    a = call(op="inject_guest_drag", source="controller", hand="right", holdBeforeMoveMs=350, holdAfterMoveMs=250, path=path)
else:
    d = list(map(float, sys.argv[3:6]))
    seconds = float(sys.argv[6]) if len(sys.argv) > 6 else 1.2
    path = []
    for i in range(13):
        t = i / 12
        x, y = screen([at[j] + d[j] * t for j in range(3)])
        path.append({"x": x, "y": y, "atMs": int(1000 * seconds * t)})
    a = call(op="inject_guest_drag", source="controller", hand="right", holdBeforeMoveMs=350, holdAfterMoveMs=250, path=path)
print(verb, place, screen(at), finish(a["actionId"]))
