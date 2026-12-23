#!/usr/bin/env python3
"""Draws the small pictures above the pet: the weather, and notes for music. Needs Pillow.

One row of four cells for each, in the order of Scene in crates/core/src/sky.rs.
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

W, H, CELLS = 30, 20, 4
INK = (30, 20, 28, 255)
WHITE, GREY, DARK = (250, 252, 255, 255), (206, 214, 228, 255), (122, 130, 156, 255)
YELLOW, ORANGE, PALE = (255, 214, 74, 255), (255, 158, 54, 255), (255, 244, 180, 255)
DROP, NIGHT = (96, 168, 250, 255), (240, 232, 190, 255)
RED = (232, 72, 72, 255)
NOTES = (150, 96, 210, 255), (250, 110, 170, 255), (92, 150, 240, 255)


class Cell:
    def __init__(self):
        self.im = Image.new("RGBA", (W, H))
        self.d = ImageDraw.Draw(self.im)

    def px(self, x, y, colour):
        if 0 <= x < W and 0 <= y < H:
            self.im.putpixel((x, y), colour)

    def outline(self):
        src = self.im.copy()
        near = lambda x, y: any(0 <= x + a < W and 0 <= y + b < H and src.getpixel((x + a, y + b))[3]
                                for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        for y in range(H):
            for x in range(W):
                if not src.getpixel((x, y))[3] and near(x, y):
                    self.im.putpixel((x, y), INK)
        return self


def cloud(c, x, y, fill, shade):
    """18 wide, 9 high."""
    for box in ((x, y + 3, x + 7, y + 9), (x + 4, y, x + 12, y + 8), (x + 10, y + 2, x + 17, y + 9)):
        c.d.ellipse(box, fill=fill)
    c.d.rectangle((x + 3, y + 6, x + 14, y + 9), fill=fill)
    c.d.line([(x + 3, y + 9), (x + 14, y + 9)], fill=shade)


def sun(i):
    c = Cell()
    c.d.ellipse((10, 5, 19, 14), fill=YELLOW)
    c.outline()
    c.d.arc((11, 6, 18, 13), 20, 110, fill=ORANGE); c.px(12, 8, PALE); c.px(13, 7, PALE)
    for k in range(8):
        turn = math.pi * k / 4 + i * math.pi / 16
        for r in (7.5, 8.5) if (k + i) % 2 else (7.5,):
            c.px(round(14.5 + (r + 1) * math.cos(turn)), round(9.5 + r * math.sin(turn)), ORANGE)
    return c


def moon(i):
    c = Cell()
    c.d.ellipse((9, 3, 20, 14), fill=NIGHT); c.d.ellipse((13, 1, 23, 11), fill=(0, 0, 0, 0))
    c.outline()
    for k, (x, y) in enumerate(((21, 5), (25, 11), (4, 6))):
        c.px(x, y, WHITE)
        if (i + k) % 4 == 0:
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                c.px(x + dx, y + dy, PALE)
    return c


def cloudy(i):
    c = Cell()
    cloud(c, 9 - (0, 1, 2, 1)[i], 2, GREY, DARK)
    cloud(c, 4 + (0, 1, 2, 1)[i], 6, WHITE, GREY)
    return c.outline()


def falling(i, fill, shade, drop):
    c = Cell()
    cloud(c, 6, 1, fill, shade)
    c.outline()
    for k, x in enumerate((8, 12, 16, 20)):
        drop(c, x, 13 + (i * 2 + k * 3) % 7, k)
    return c


def umbrella(c):
    """Over the pet's head, its handle reaching down to it."""
    top = Cell()
    top.d.pieslice((7, 11, 23, 21), 180, 360, fill=RED)
    top.d.pieslice((12, 11, 18, 21), 180, 360, fill=WHITE)
    for x in (9, 15, 21):
        top.px(x, 16, (0, 0, 0, 0))
    top.d.line([(15, 16), (15, 19)], fill=DARK)
    top.outline()
    c.im.alpha_composite(top.im)
    return c


def rain(i, fill=GREY, shade=DARK):
    c = Cell()
    for box in ((7, 2, 13, 5), (10, 1, 17, 5), (15, 2, 22, 5)):
        c.d.ellipse(box, fill=fill)
    c.d.line([(9, 5), (20, 5)], fill=shade)
    c.outline()
    for k, x in enumerate((3, 6, 10, 14, 18, 23, 26)):
        # Down to the ground beside the umbrella, and onto it above.
        y = 8 + (i * 3 + k * 5) % (11 if x in (3, 26) else 4)
        c.px(x, y, DROP); c.px(x, y - 1, DROP)
    return umbrella(c)


def snow(i):
    def flake(c, x, y, k):
        x += (i + k) % 2
        for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)) if k % 2 else ((0, 0),):
            c.px(x + dx, y + dy, WHITE)
    return falling(i, WHITE, GREY, flake)


def storm(i):
    c = rain(i, *((DARK, INK) if i == 2 else (GREY, DARK)))
    if i in (1, 2):
        c.d.polygon([(25, 2), (22, 7), (25, 7), (23, 12), (28, 5), (25, 5), (27, 2)], fill=YELLOW)
    return c


def fog(i):
    c = Cell()
    for k, (y, x, length) in enumerate(((3, 6, 16), (8, 3, 20), (13, 7, 17))):
        x += (i, -i)[k % 2] if i < 3 else (1, -1)[k % 2]
        c.d.rectangle((x, y, x + length, y + 1), fill=(WHITE, GREY)[k % 2])
    return c.outline()


def wind(i):
    c = Cell()
    for y, start, length, up in ((6, 2, 15, -1), (10, 5, 18, -1), (14, 3, 12, 1)):
        x = start + i
        c.d.line([(x, y), (x + length, y)], fill=WHITE)
        c.d.arc((x + length - 2, y + min(0, 4 * up), x + length + 2, y + max(0, 4 * up)), -90 if up < 0 else 0, 90 if up < 0 else 180, fill=WHITE)
        c.d.arc((x + length - 2, y + min(0, 4 * up), x + length + 2, y + max(0, 4 * up)), 180, 90, fill=WHITE)
    return c.outline()


def notes(i):
    c = Cell()
    for k, x in enumerate((4, 13, 22)):
        rise = (i + k * 3) % 4
        x, y = x + (0, 1, 0, -1)[rise], 13 - 3 * rise
        c.d.rectangle((x, y + 4, x + 2, y + 5), fill=NOTES[k])
        c.d.line([(x + 2, y), (x + 2, y + 5)], fill=NOTES[k]); c.d.line([(x + 2, y), (x + 4, y + 1)], fill=NOTES[k])
    return c.outline()


def listening(i):
    """A microphone, and the sound that reaches it."""
    c = Cell()
    c.d.rounded_rectangle((12, 3, 17, 11), 2, fill=GREY)
    c.d.line([(13, 5), (13, 9)], fill=WHITE)
    c.d.line([(15, 6), (16, 6)], fill=DARK); c.d.line([(15, 8), (16, 8)], fill=DARK)
    c.d.line([(10, 9), (10, 12), (12, 14), (17, 14), (19, 12), (19, 9)], fill=DROP)
    c.d.rectangle((14, 14, 15, 16), fill=DROP); c.d.line([(12, 17), (17, 17)], fill=DROP)
    c.outline()
    for k in range((0, 1, 2, 1)[i]):
        r = 2 + k
        for side, x in ((-1, 7 - 3 * k), (1, 22 + 3 * k)):
            c.d.line([(x, 8 - r), (x, 8 + r)], fill=NOTES[k])
    return c


def thinking(i):
    """A cloud of thought, with one dot more each time."""
    c = Cell()
    cloud(c, 6, 1, WHITE, GREY)
    c.d.ellipse((10, 13, 12, 15), fill=WHITE); c.d.rectangle((9, 18, 9, 18), fill=WHITE)
    c.outline()
    for k in range(i):
        c.d.rectangle((10 + 4 * k, 6, 11 + 4 * k, 7), fill=NOTES[k])
    return c


def working(i):
    """A gear at work."""
    c = Cell()
    for k in range(8):
        turn = math.pi * k / 4 + i * math.pi / 16
        x, y = 14.5 + 6.5 * math.cos(turn), 9.5 + 6.5 * math.sin(turn)
        c.d.rectangle((round(x - 0.9), round(y - 0.9), round(x + 0.9), round(y + 0.9)), fill=ORANGE)
    c.d.ellipse((9, 4, 20, 15), fill=YELLOW)
    c.d.arc((10, 5, 19, 14), 180, 270, fill=PALE)
    c.outline()
    c.d.ellipse((12, 7, 17, 12), fill=INK); c.d.ellipse((13, 8, 16, 11), fill=(0, 0, 0, 0))
    return c


# In the order of the enum Scene in sky.rs.
SCENES = sun, moon, cloudy, rain, snow, storm, fog, wind, notes, listening, thinking, working
sheet = Image.new("RGBA", (W * CELLS, H * len(SCENES)))
for row, scene in enumerate(SCENES):
    for i in range(CELLS):
        sheet.paste(scene(i).im, (i * W, row * H))
sheet.save(Path(__file__).resolve().parent.parent / "android/app/src/main/assets/sky.png", optimize=True)
