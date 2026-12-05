#!/usr/bin/env python3
"""Cut the demo video from the raw emulator recording and the action log written by demo-drive.sh.

Usage: make-demo.py TOUR.mp4 TOUR-LOG LIVE.mp4 LIVE-LOG OUT.mp4  (two takes: the tour of bundled explainers and the live generation)
Only real emulator footage is used, with captions and plain text cards drawn on top (PIL: this ffmpeg has no drawtext).
"""
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFont

W, H = 1920, 1080
FONT = "/System/Library/Fonts/Helvetica.ttc"
# Region of the 2160x2158 recording that holds the window, cropped to 16:9 and scaled to 1920x1080.
# The recording starts a few seconds before the log clock; a click shows up about this much after its log line.
OFFSET = 2
CROP = "crop=1800:1012:199:640,scale=1920:1080,fps=30"


def font(size, bold=False):
    return ImageFont.truetype(FONT, size, index=1 if bold else 0)


def wrap(draw, text, fnt, width):
    lines, cur = [], ""
    for word in text.split():
        t = (cur + " " + word).strip()
        if draw.textlength(t, font=fnt) <= width:
            cur = t
        else:
            lines.append(cur)
            cur = word
    lines.append(cur)
    return lines


def card(path, title, lines):
    img = Image.new("RGB", (W, H), (16, 22, 34))
    d = ImageDraw.Draw(img)
    y = 230
    for l in wrap(d, title, font(84, True), 1560):
        d.text((180, y), l, font=font(84, True), fill=(255, 255, 255))
        y += 104
    y += 40
    for line in lines:
        for l in wrap(d, line, font(48), 1560):
            d.text((180, y), l, font=font(48), fill=(200, 212, 230))
            y += 64
        y += 22
    img.save(path)


def caption(path, text):
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    f = font(40, True)
    d.rounded_rectangle((160, 940, W - 160, 1040), radius=24, fill=(10, 14, 24, 235))
    d.text((200, 966), text, font=f, fill=(255, 255, 255, 255))
    img.save(path)


def run(args):
    subprocess.run(["ffmpeg", "-v", "error", "-y", *args], check=True)


def read_marks(log):
    marks = {}
    for line in open(log):
        parts = line.split()
        if len(parts) == 2 and parts[0].isdigit():
            marks[parts[1]] = int(parts[0])
    return marks


def main(tour, tour_log, live, live_log, out):
    mt, ml = read_marks(tour_log), read_marks(live_log)
    tmp = tempfile.mkdtemp(prefix="demo-")
    segs = []

    def still(name, title, lines, secs):
        png = os.path.join(tmp, name + ".png")
        card(png, title, lines)
        mp4 = os.path.join(tmp, name + ".mp4")
        run(["-loop", "1", "-i", png, "-t", str(secs), "-vf", "fps=30,format=yuv420p", mp4])
        segs.append(mp4)

    def clip(raw, name, start, end, text, speed=1.0, off=None):
        off = OFFSET if off is None else off
        png = os.path.join(tmp, name + ".png")
        caption(png, text)
        mp4 = os.path.join(tmp, name + ".mp4")
        vf = f"[0:v]{CROP},setpts=PTS/{speed}[v];[v][1:v]overlay=0:0,format=yuv420p"
        run(["-ss", str(start + off), "-to", str(end + off), "-i", raw, "-i", png, "-filter_complex", vf, "-an", mp4])
        segs.append(mp4)

    still("title", "Concept Lab", [
        "A spatial explainer for PICO OS 6.",
        "Ask for something you want to understand. A frontier model designs a 3D model of it, and you step through how it works.",
        "Real footage from the PICO emulator. No voice, captions only.",
    ], 6)
    clip(tour, "lib", 7, mt["heatpump-open"], "Six explainers ship in the app, next to a slowly turning model.", off=3)
    clip(tour, "steps", mt["heatpump-open"], mt["part-card"], "Step through it: key parts stay lit, the rest dim, dots show the flow (sped up).", speed=1.6, off=3)
    clip(tour, "part", mt["part-card"], mt["part-card"] + 6, "Pick a part to read what it does.", off=3)
    clip(tour, "steps2", mt["part-card"] + 6, min(mt["library2"], 105), "Five steps, from the electric compressor to a warm room (sped up).", speed=2.2, off=3)
    still("live-card", "Ask anything", [
        "Type a topic. Claude designs the parts, the colours, the flows and the steps as one JSON scene.",
        "The app checks every rule before it draws. A broken answer is sent back once with the exact problems, and never drawn if it still fails.",
    ], 6)
    clip(live, "typing", ml["live-open"], ml["build-click"] + 1, "A topic and an API key. The key stays in memory only.")
    clip(live, "wait", ml["build-click"] + 1, ml["build-done"], "Claude is designing the scene (sped up).", speed=6.0)
    clip(live, "result", ml["build-done"], ml["end"], "A new explainer, checked against the rules and drawn.")
    still("how", "How it was built", [
        "Claude Code did the work from the terminal with the PICO CLI.",
        "It read the SDK, wrote the Kotlin app, built it, installed it on the emulator, drove the UI and judged its own screenshots.",
        "Every problem in this demo, from tiny text to a model hanging over the panel, was found in a screenshot and fixed the same way.",
        "Live mode uses the Claude API; the model never reaches the renderer without passing the validator.",
    ], 12)
    still("end", "Concept Lab", [
        "Android track  |  Best Use of Frontier Models  |  Best Use of Agentic Workflow",
        "Source, build steps and prompt log: github.com/Fuze5k/concept-lab",
    ], 6)

    lst = os.path.join(tmp, "list.txt")
    with open(lst, "w") as f:
        for s in segs:
            f.write(f"file '{s}'\n")
    run(["-f", "concat", "-safe", "0", "-i", lst, "-c:v", "libx264", "-crf", "20", "-pix_fmt", "yuv420p", "-movflags", "+faststart", out])
    print("wrote", out)


if __name__ == "__main__":
    main(*sys.argv[1:6])
