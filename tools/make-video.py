#!/usr/bin/env python3
"""Puts the demo video together from clips made by make-clip.py: real emulator footage, captions, and a few plain cards.
Usage: tools/make-video.py STORY.json OUT.mp4   (needs Pillow; never plays anything)
STORY is a list of pieces: {"clip": FILE, "from": s, "to": s, "say": [[from, to, text], ...]} or {"card": [title, line, ...], "seconds": s, "picture": FILE, "sound": FILE}; a sound goes on from card to card.
"pace": 0.5 plays a clip at half its speed. "under": FILE plays that sound quietly beneath the piece; pieces in a row share one run of it, stretched to fit.
Times in "say" count from the beginning of the piece. Paths are relative to the story."""
import json
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

W, H, FPS = 1920, 1080, 30
GOLD, INK, PAPER = (242, 176, 77), (22, 19, 17), (244, 240, 234)
story_file, out = Path(sys.argv[1]), Path(sys.argv[2])
base = story_file.parent
tmp = Path(tempfile.mkdtemp(prefix="concept-lab-video-"))


def font(size, bold=False):
    return ImageFont.truetype("/System/Library/Fonts/Avenir Next.ttc", size, index=0 if bold else 5)


def wrap(d, text, f, width):
    lines = [""]
    for word in text.split():
        t = (lines[-1] + " " + word).strip()
        if d.textlength(t, font=f) <= width:
            lines[-1] = t
        else:
            lines.append(word)
    return lines


def caption(path, text):
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    f = font(44, True)
    lines = wrap(d, text, f, 1500)
    wide = max(d.textlength(l, font=f) for l in lines)
    top = H - 58 * len(lines) - 34 - 40
    d.rounded_rectangle(((W - wide) / 2 - 38, top, (W + wide) / 2 + 38, top + 58 * len(lines) + 34), radius=26, fill=(*INK, 222))
    for i, l in enumerate(lines):
        d.text((W / 2, top + 17 + 58 * i), l, font=f, fill=(255, 255, 255, 255), anchor="ma")
    img.save(path)


def card(path, texts, picture):
    img = Image.new("RGB", (W, H), INK)
    d = ImageDraw.Draw(img)
    left, width = 150, 1620
    if picture:
        p = Image.open(base / picture).convert("RGB")
        p.thumbnail((900, 860))
        img.paste(p, (W - p.width - 70, (H - p.height) // 2))
        width = W - p.width - 70 - left - 60
    title, *rest = texts
    f, g = font(76, True), font(42)
    heads = wrap(d, title, f, width)
    bodies = [wrap(d, t, g, width - 34) for t in rest]
    y = (H - 92 * len(heads) - 40 - sum(56 * len(b) + 24 for b in bodies)) / 2
    for l in heads:
        d.text((left, y), l, font=f, fill=PAPER)
        y += 92
    y += 40
    for b in bodies:
        d.rounded_rectangle((left, y + 10, left + 7, y + 56 * len(b) - 6), radius=3, fill=GOLD)
        for l in b:
            d.text((left + 34, y), l, font=g, fill=(214, 206, 196))
            y += 56
        y += 24
    img.save(path)


def run(*a):
    subprocess.run(["ffmpeg", "-v", "error", "-y", *map(str, a)], check=True)


CODE = ["-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p", "-r", str(FPS), "-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-ac", "2"]
parts, total, heard, under = [], 0.0, 0.0, []
for n, piece in enumerate(json.loads(story_file.read_text())):
    mp4 = tmp / f"{n:02}.mp4"
    if "card" in piece:
        png = tmp / f"{n:02}.png"
        card(png, piece["card"], piece.get("picture"))
        s = piece["seconds"]
        sound = ["-ss", heard, "-t", s, "-i", base / piece["sound"]] if "sound" in piece else ["-f", "lavfi", "-t", s, "-i", "anullsrc=r=48000:cl=stereo"]
        heard += s if "sound" in piece else 0
        run("-loop", 1, "-t", s, "-i", png, *sound,
            "-vf", f"fps={FPS},fade=t=in:d=0.35,fade=t=out:st={s - 0.35}:d=0.35,format=yuv420p", *CODE, mp4)
    else:
        a, pace = piece["from"], piece.get("pace", 1)
        s = (piece["to"] - a) / pace
        inputs, chain, last = [], [f"[0:v]setpts=(PTS-STARTPTS)/{pace},fps={FPS}[p]"], "[p]"
        for i, (t0, t1, text) in enumerate(piece.get("say", [])):
            png = tmp / f"{n:02}-{i}.png"
            caption(png, text)
            inputs += ["-loop", 1, "-t", s, "-i", png]
            chain.append(f"[{i + 1}:v]format=rgba,fade=t=in:st={t0}:d=0.25:alpha=1,fade=t=out:st={t1 - 0.25}:d=0.25:alpha=1[c{i}]")
            chain.append(f"{last}[c{i}]overlay=0:0:enable='between(t,{t0},{t1})'[v{i}]")
            last = f"[v{i}]"
        chain.append(f"{last}fade=t=in:d=0.2,fade=t=out:st={s - 0.2}:d=0.2,format=yuv420p[v]")
        run("-ss", a, "-t", s * pace, "-i", base / piece["clip"], *inputs, "-filter_complex", ";".join(chain) + f";[0:a]atempo={pace},afade=t=in:d=0.15,afade=t=out:st={s - 0.3}:d=0.3[a]",
            "-map", "[v]", "-map", "[a]", "-t", s, *CODE, mp4)
    print(f"{int(total // 60)}:{total % 60:04.1f}  {piece.get('clip') or piece['card'][0]}  ({s:.1f} s)")
    if "under" in piece:
        under = [piece["under"], under[1] if under else total, total + s]
    total += s
    parts.append(mp4)
(tmp / "list.txt").write_text("".join(f"file '{p}'\n" for p in parts))
LOUDER = "volume=5.5dB,alimiter=limit=0.8:level=false"  # without this the film is much quieter than others on YouTube
if under:
    file, t0, t1 = under
    lasts = float(subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(base / file)]))
    s = t1 - t0
    sound = ["-i", base / file, "-filter_complex", f"[1:a]atempo={max(0.5, min(1, lasts / s)):.4f},atrim=0:{s},afade=t=in:d=1.2,afade=t=out:st={s - 2.5}:d=2.5,volume=-5dB,"
             f"aresample=48000,aformat=channel_layouts=stereo,adelay={int(t0 * 1000)}:all=1[u];[0:a][u]amix=inputs=2:duration=first:normalize=0,{LOUDER}[a]", "-map", "0:v", "-map", "[a]"]
else:
    sound = ["-af", LOUDER]
run("-f", "concat", "-safe", 0, "-i", tmp / "list.txt", *sound, "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-movflags", "+faststart", out)
print(f"{out}: {total:.1f} s")
if total >= 178:
    raise SystemExit("too long: the rules allow less than three minutes")
