#!/usr/bin/env python3
"""Points, clicks and drags in the room through the emulator's own controller (its local test server).
Usage: tools/hand.py tap PLACE | tools/hand.py drag PLACE DX DY DZ [seconds]
PLACE is a name (key_steel, key_gold, bow, lock...) or X,Y,Z in metres of the room. The emulator must have been started by tools/emulator.sh."""
import json
import math
import socket
import struct
import sys
import time
import uuid

# Measured on 2026-12-24 from the app's log of hits and drags: the emulated controller is held 26 cm in front of
# the head and 9 cm above the camera.
HOME = (-0.032, 1.65, -0.256)
TAN_HALF = math.tan(math.radians(40))
TABLE = (0.0, 1.26, -1.0)  # Room.kt


def lock(x, y, z):
    return tuple(t + 1.10 * v for t, v in zip(TABLE, (x, y + 0.18, z)))


def engine(x, y, z):
    return tuple(t + 0.98 * v for t, v in zip(TABLE, (x, y, z)))


PLACES = {"key_steel": lock(0.284, 0.0, -0.062), "key_gold": lock(0.386, 0.0, -0.062), "bow": lock(0.185, -0.005, 0.0), "lock": lock(0.0, 0.0, 0.04),
          "wheel_right": engine(0.137, 0.195, -0.015), "wheel_top": engine(0.0, 0.34, -0.015),
          "dial_intake": engine(0.024, 0.086, 0.125), "dial_compression": engine(0.024, 0.056, 0.140),
          "dial_power": engine(-0.024, 0.056, 0.140), "dial_exhaust": engine(-0.024, 0.086, 0.125)}


# the five things in the library, from the left (Room.spot)
PLACES.update({n: ((i - 2) * 1.24 / 5, 1.33, -0.98) for i, n in enumerate(("shelf_lock", "shelf_engine", "shelf_bicycle", "shelf_zipper", "shelf_ask"))})


# the parts of the two scenes that are taken by hand
PLACES.update({"crank": (0.17, 1.40, -0.93), "pull": (0.0, 1.50, -0.98)})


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
at = PLACES.get(place) or tuple(map(float, place.split(",")))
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
