#!/usr/bin/env python3
"""Points at a thing in the lock scene and clicks, through the emulator's own pointer (its local test server).
Usage: tools/lock-tap.py steel|gold|lock|X,Y [controller|eye_hand]
The emulator must have been started by tools/emulator.sh. Looks from the start position of the camera."""
import json
import socket
import struct
import sys
import time
import uuid

EYE = 1.56
HALF = 0.60  # tangent of half the view; the emulator reports 80 degrees but its window shows about 62 (measured by clicking)
ROOT, SCALE = (-0.045, 1.435, -0.99), 1.22  # LockStage.kt
PLACES = {"steel": (0.284, -0.02, -0.062), "gold": (0.386, -0.02, -0.062), "lock": (0.0, 0.10, 0.0)}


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


what, source = sys.argv[1], (sys.argv[2:] or ["controller"])[0]
if "," in what:
    x, y = map(float, what.split(","))
else:
    p = [r + SCALE * v for r, v in zip(ROOT, PLACES[what])]
    x, y = 0.5 + p[0] / -p[2] / (2 * HALF), 0.5 + (EYE - p[1]) / -p[2] / (2 * HALF)
mode = "controller_right" if source == "controller" else "eye_hand"
call(op="set_interaction_mode", mode=mode)
time.sleep(0.3)
a = call(op="inject_guest_tap", source=source, hand="right", x=round(x, 4), y=round(y, 4), holdMs=250)
time.sleep(0.7)
print(what, source, round(x, 3), round(y, 3), call(op="get_input_action", actionId=a["actionId"])["state"])
