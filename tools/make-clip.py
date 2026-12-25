#!/usr/bin/env python3
"""Turns a take of tools/take.sh into a clip at the scene's own speed, with sound. Never plays anything.
Usage: [CROP=0.345] tools/make-clip.py TAKE.mp4 OUT.mp4 [from_second [to_second]]   (CROP: the top of the picture, for tall cards 0.30)

The app logs its scene clock, so each recorded frame is put where it belongs even if the Mac was too busy to run in real time.
The emulator records no sound: the track is the app's own sound files, placed where the app logged that it started them."""
import os
import re
import statistics
import struct
import subprocess
import sys
import wave
from bisect import bisect_right
from pathlib import Path

RATE = 48000
FPS = 30
here = Path(__file__).resolve().parent.parent
take, out = Path(sys.argv[1]), Path(sys.argv[2])
log = take.with_suffix(".log").read_text().splitlines()


def run(*a):
    return subprocess.run(a, check=True, capture_output=True).stdout


def epoch(line):
    return float(line.split()[0])


ticks = [(epoch(l), float(l.rsplit(" ", 1)[1])) for l in log if " scene " in l]


def between(x, a, b):
    """b at x, by the pairs (a, b), extended straight at the ends"""
    i = min(max(bisect_right(a, x), 1), len(a) - 1)
    k = (x - a[i - 1]) / max(1e-6, a[i] - a[i - 1])
    return b[i - 1] + k * (b[i] - b[i - 1])


real, scene = [t for t, _ in ticks], [s for _, s in ticks]
frames = [float(v.strip(b",")) for v in run("ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "frame=pts_time", "-of",
                                "csv=p=0", str(take)).split()]

# Where the recording starts on the guest's clock: the room blinks at "mark", seen in a patch of the back wall.
raw = run("ffmpeg", "-v", "error", "-i", str(take), "-fps_mode", "passthrough", "-vf", "crop=iw*0.08:ih*0.05:iw*0.63:ih*0.30,scale=1:1,format=gray", "-f", "rawvideo", "-")
dark_log = next(epoch(l) for l in log if l.endswith(": mark"))
start_guess = float(take.with_suffix(".start").read_text())
near = [i for i, f in enumerate(frames[:len(raw)]) if abs(start_guess + f - dark_log) < 12]
usual = statistics.median(raw[i] for i in near[:10])
first = next(i for i in near if all(raw[j] <= usual - 3 for j in range(i, min(i + 3, len(raw)))))
start = dark_log - frames[first]
print(f"{len(frames)} frames, recording began {start - start_guess:+.2f} s after the stamp")

at = [between(start + f, real, scene) for f in frames]
begin = scene[0] + float(sys.argv[3]) if len(sys.argv) > 3 else between(dark_log, real, scene) + 2.6
end = scene[0] + float(sys.argv[4]) if len(sys.argv) > 4 else at[-1]
chosen = [max(0, bisect_right(at, begin + n / FPS) - 1) for n in range(int((end - begin) * FPS))]
print(f"clip {len(chosen) / FPS:.1f} s, {len(set(chosen)) / (len(chosen) / FPS):.1f} different frames a second")

# sound
track = [0.0] * int((len(chosen) / FPS + 0.1) * RATE)
for l in log:
    m = re.search(r"sound (\w+) started", l)
    if not m:
        continue
    o = int((between(epoch(l), real, scene) - begin) * RATE)
    with wave.open(str(here / f"app/app/src/main/assets/sound/{m[1]}.wav")) as w:
        s = struct.unpack(f"<{w.getnframes()}h", w.readframes(w.getnframes()))
    for i, v in enumerate(s):
        if 0 <= o + i < len(track):
            track[o + i] += v / 32768
peak = max(abs(v) for v in track) or 1
sound = out.with_suffix(".wav")
with wave.open(str(sound), "wb") as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
    w.writeframes(b"".join(struct.pack("<h", int(32767 * v * min(1, 0.7 / peak))) for v in track))

size = [int(v) for v in run("ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "stream=width,height", "-of", "csv=p=0", str(take)).strip().split(b",")]
decode = subprocess.Popen(["ffmpeg", "-v", "error", "-i", str(take), "-fps_mode", "passthrough", "-f", "rawvideo", "-pix_fmt", "yuv420p", "-"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
w, h = size
crop_h = int(w * 9 / 16) // 2 * 2
encode = subprocess.Popen(["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "yuv420p", "-s", f"{w}x{h}", "-r", str(FPS), "-i", "-", "-i", str(sound),
    "-vf", f"crop={w}:{crop_h}:0:ih*{os.environ.get("CROP", "0.345")},scale=1920:1080:flags=lanczos", "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p",
    "-c:a", "aac", "-b:a", "160k", "-shortest", "-movflags", "+faststart", str(out)], stdin=subprocess.PIPE)
want = iter(chosen)
now = next(want)
for i in range(len(frames)):
    picture = decode.stdout.read(w * h * 3 // 2)
    if len(picture) < w * h * 3 // 2:
        break
    while now == i:
        encode.stdin.write(picture)
        now = next(want, None)
    if now is None:
        break
encode.stdin.close(); decode.kill(); encode.wait()
sound.unlink()
print(out)
