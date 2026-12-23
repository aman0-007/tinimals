#!/usr/bin/env python3
"""Draws the pet's home in the corner of the screen. Needs Pillow.

One row of two cells for each decoration, in the order of Decor in crates/core/src/home.rs.
The pet sleeps on the cushion, whose middle is at CUSHION in HomeView.kt.
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

W, H, CELLS, CUSHION = 72, 44, 2, 42
INK, WHITE = (30, 20, 28, 255), (250, 252, 255, 255)
WALL, PLANK, ROOF, TILE = (222, 172, 114, 255), (196, 142, 88, 255), (196, 78, 70, 255), (164, 56, 58, 255)
DARK, GLOW, BED, RIM, BOWL = (74, 50, 58, 255), (255, 206, 104, 255), (118, 152, 222, 255), (86, 116, 190, 255), (226, 98, 72, 255)
RED, YELLOW, GREEN, BLUE, PINK = (226, 62, 72, 255), (255, 222, 90, 255), (92, 184, 92, 255), (92, 150, 240, 255), (250, 110, 170, 255)
SHADOW, WATER, ORANGE, VIOLET = (196, 214, 238, 255), (120, 184, 250, 255), (255, 158, 54, 255), (150, 96, 210, 255)


def house(i):
    im = Image.new("RGBA", (W, H))
    d = ImageDraw.Draw(im)
    d.rectangle((4, 18, 31, 43), fill=INK); d.rectangle((5, 18, 30, 42), fill=WALL)
    for y in (23, 28, 33, 38):
        d.line([(5, y), (30, y)], fill=PLANK)
    d.polygon([(17, 3), (18, 3), (35, 20), (32, 23), (18, 9), (17, 9), (3, 23), (0, 20)], fill=INK)
    d.polygon([(17, 4), (18, 4), (33, 20), (32, 21), (18, 7), (17, 7), (3, 21), (2, 20)], fill=ROOF)
    for k in range(4):
        d.line([(6 + 3 * k, 17 - 3 * k), (7 + 3 * k, 18 - 3 * k)], fill=TILE); d.line([(28 - 3 * k, 18 - 3 * k), (29 - 3 * k, 17 - 3 * k)], fill=TILE)
    d.polygon([(17, 10), (18, 10), (27, 19), (8, 19)], fill=WALL)
    d.ellipse((9, 21, 26, 38), fill=INK); d.rectangle((9, 30, 26, 43), fill=INK)
    d.ellipse((10, 22, 25, 37), fill=DARK); d.rectangle((10, 30, 25, 43), fill=DARK)
    d.ellipse((14, 26, 21, 33), fill=GLOW)  # a lamp inside
    d.rectangle((13, 13, 22, 17), fill=INK); d.rectangle((14, 14, 21, 16), fill=WHITE)  # its sign, with a paw
    for x, y in ((16, 14), (18, 14), (20, 14), (17, 16), (18, 16), (19, 16), (18, 15)):
        d.point((x, y), fill=TILE)
    d.ellipse((CUSHION - 21, 32, CUSHION + 21, 43), fill=INK); d.ellipse((CUSHION - 20, 33, CUSHION + 20, 42), fill=RIM)
    d.ellipse((CUSHION - 17, 35, CUSHION + 17, 42), fill=BED)
    for x in range(CUSHION - 14, CUSHION + 15, 7):
        d.point((x, 38), fill=WHITE)
    d.polygon([(62, 38), (71, 38), (70, 43), (63, 43)], fill=INK); d.polygon([(63, 39), (70, 39), (69, 42), (64, 42)], fill=BOWL)
    d.line([(64, 38), (69, 38)], fill=WATER)
    return im, d


def plain(i): return house(i)[0]


def on_roof(d, colour, thick):
    d.line([(1, 20), (17, 4), (18, 4), (34, 20)], fill=colour, width=thick)


def snow(i):
    im, d = house(i)
    on_roof(d, WHITE, 3)
    for x, long in ((3, 3), (8, 2), (27, 2), (32, 3)):
        d.line([(x, 19), (x, 19 + long)], fill=SHADOW)
    d.rectangle((0, 42, 71, 43), fill=WHITE); d.line([(0, 43), (71, 43)], fill=SHADOW); d.ellipse((58, 39, 63, 43), fill=WHITE)
    return im


def lights(d, i, colours):
    for k in range(9):
        x = 2 + 4 * k
        y = 21 - (x - 1 if x < 18 else 34 - x) + 2
        d.rectangle((x, y, x + 1, y + 1), fill=colours[(k + i) % len(colours)])


def christmas(i):
    im = snow(i)
    d = ImageDraw.Draw(im)
    lights(d, i, (RED, YELLOW, GREEN, BLUE))
    d.arc((13, 19, 22, 28), 0, 360, fill=GREEN, width=2)
    for x, y in ((14, 21), (20, 21), (17, 26)):
        d.point((x, y), fill=RED)
    d.rectangle((62, 31, 71, 37), fill=INK); d.rectangle((63, 32, 70, 37), fill=GREEN); d.rectangle((66, 31, 67, 37), fill=RED)
    return im


def diwali(i):
    im, d = house(i)
    lights(d, i, (ORANGE, YELLOW, PINK))
    for k in range(8):  # marigolds over the door
        x = 10 + 2 * k
        d.rectangle((x, 21 + round(2 * math.sin(math.pi * k / 7)), x + 1, 22 + round(2 * math.sin(math.pi * k / 7))), fill=(ORANGE, YELLOW)[k % 2])
    for x in (2, 28, 64):
        y = 34 if x == 64 else 40
        d.rectangle((x, y, x + 5, y + 1), fill=INK); d.rectangle((x + 1, y, x + 4, y + 1), fill=RED)
        d.rectangle((x + 2, y - 3 + i, x + 3, y - 1), fill=YELLOW); d.point((x + 2 + i, y - 4 + i), fill=ORANGE)
    return im


def holi(i):
    im, d = house(i)
    for k in range(34):
        x, y = (k * 17 + 5) % 66, 6 + (k * 11) % 36
        if im.getpixel((x, y))[3]:
            d.rectangle((x, y, x + 2, y + 1), fill=(PINK, YELLOW, GREEN, BLUE, VIOLET)[k % 5])
    return im


def rain(i):
    im, d = house(i)
    d.rectangle((0, 42, 71, 43), fill=WATER)
    for x in (6 + 3 * i, 38 + 4 * i, 60 - 3 * i):
        d.line([(x, 42), (x + 4, 42)], fill=WHITE)
    for x, y in ((1, 24 + 6 * i), (34, 30 - 5 * i)):
        d.line([(x, y), (x, y + 1)], fill=WATER)
    return im


# In the order of the enum Decor in home.rs.
DECOR = plain, snow, christmas, diwali, holi, rain
sheet = Image.new("RGBA", (W * CELLS, H * len(DECOR)))
for row, decor in enumerate(DECOR):
    for i in range(CELLS):
        sheet.paste(decor(i), (i * W, row * H))
sheet.save(Path(__file__).resolve().parent.parent / "android/app/src/main/assets/home.png", optimize=True)
