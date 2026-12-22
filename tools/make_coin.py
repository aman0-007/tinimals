#!/usr/bin/env python3
"""Draws characters/coin/sheet.png: a fox face on heads, a paw on tails.

Seven cells turn it from heads (0) over its edge (3) to tails (6).
"""
from pathlib import Path
from PIL import Image, ImageDraw

SIZE = 18
INK, GOLD, SHINE, SHADE = (30, 20, 28, 255), (246, 190, 60, 255), (255, 226, 130, 255), (196, 132, 30, 255)

HEADS = """
..x......x..
.xxx....xxx.
.xxxxxxxxxx.
.xxxxxxxxxx.
.xx.xxxx.xx.
.xxxxxxxxxx.
..xxx..xxx..
...xxxxxx...
.....xx.....
"""
TAILS = """
...xx..xx...
...xx..xx...
.xx......xx.
.xx.xxxx.xx.
...xxxxxx...
..xxxxxxxx..
..xxxxxxxx..
...xx..xx...
"""


def face(art):
    im = Image.new("RGBA", (SIZE, SIZE))
    d = ImageDraw.Draw(im)
    d.ellipse((0, 0, SIZE - 1, SIZE - 1), fill=INK)
    d.ellipse((1, 1, SIZE - 2, SIZE - 2), fill=GOLD)
    d.arc((1, 1, SIZE - 2, SIZE - 2), 150, 300, fill=SHINE)
    d.arc((1, 1, SIZE - 2, SIZE - 2), -30, 120, fill=SHADE)
    rows = art.split()
    top = (SIZE - len(rows)) // 2
    for y, row in enumerate(rows):
        for x, dot in enumerate(row):
            if dot == "x":
                im.putpixel((x + 3, top + y), SHADE if art is TAILS else (190, 84, 32, 255))
    return im


def turned(im, width):
    cell = Image.new("RGBA", (SIZE, SIZE))
    cell.paste(im.resize((width, SIZE), Image.NEAREST), ((SIZE - width) // 2, 0))
    return cell


edge = Image.new("RGBA", (SIZE, SIZE))
ImageDraw.Draw(edge).rectangle((7, 0, 10, SIZE - 1), fill=INK)
ImageDraw.Draw(edge).rectangle((8, 1, 9, SIZE - 2), fill=SHINE)
heads, tails = face(HEADS), face(TAILS)
cells = [heads, turned(heads, 14), turned(heads, 8), edge, turned(tails, 8), turned(tails, 14), tails]
sheet = Image.new("RGBA", (SIZE * len(cells), SIZE))
for i, cell in enumerate(cells):
    sheet.paste(cell, (i * SIZE, 0))
out = Path(__file__).resolve().parent.parent / "characters/coin/sheet.png"
out.parent.mkdir(exist_ok=True)
sheet.save(out, optimize=True)
