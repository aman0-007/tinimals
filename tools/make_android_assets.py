#!/usr/bin/env python3
"""Makes the Android app's icons from the fox sheet, and its chime. Needs Pillow.

Run after make_fox.py if the fox changed.
"""
import array
import math
import wave
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "android/app/src/main/res"
W, H = 36, 30
WHITE = (255, 255, 255, 255)
RATE = 22_050


def centred(im, scale, size):
    """The picture enlarged without blur, in the middle of a square."""
    out = Image.new("RGBA", (size, size))
    big = im.resize((im.width * scale, im.height * scale), Image.NEAREST)
    out.paste(big, ((size - big.width) // 2, (size - big.height) // 2))
    return out


def silhouette(im):
    """White, with the darkest pixels (eyes, nose, outline) left out."""
    out = Image.new("RGBA", im.size)
    for y in range(im.height):
        for x in range(im.width):
            r, g, b, a = im.getpixel((x, y))
            if a and r + g + b > 120:
                out.putpixel((x, y), WHITE)
    return out


def chime():
    """Three rising bell notes, ending in silence so that repeats are gentle."""
    notes = ((0.0, 659.3), (0.13, 830.6), (0.26, 987.8))
    samples = array.array("h")
    for i in range(int(RATE * 1.6)):
        t = i / RATE
        value = 0.0
        for start, pitch in notes:
            age = t - start
            if age >= 0:
                attack = min(1.0, age / 0.004)
                tone = math.sin(2 * math.pi * pitch * age) + 0.3 * math.sin(4 * math.pi * pitch * age)
                value += attack * math.exp(-age * 6) * tone
        samples.append(int(max(-1.0, min(1.0, value * 0.42)) * 32767))
    with wave.open(str(RES / "raw/chime.wav"), "wb") as out:
        out.setparams((1, 2, RATE, 0, "NONE", ""))
        out.writeframes(samples.tobytes())


fox = Image.open(ROOT / "characters/fox/sheet.png").convert("RGBA").crop((0, 0, W, H))
head = fox.crop((19, 3, 33, 19))
icons = RES / "drawable-nodpi"
centred(fox, 7, 432).save(icons / "icon_foreground.png", optimize=True)
centred(silhouette(fox), 7, 432).save(icons / "icon_monochrome.png", optimize=True)
centred(silhouette(head), 5, 96).save(icons / "ic_fox.png", optimize=True)
chime()
