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


def rain(i):
    def drop(c, x, y, _):
        c.px(x, y, DROP); c.px(x, y - 1, DROP)
    return falling(i, GREY, DARK, drop)


def snow(i):
    def flake(c, x, y, k):
        x += (i + k) % 2
        for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)) if k % 2 else ((0, 0),):
            c.px(x + dx, y + dy, WHITE)
    return falling(i, WHITE, GREY, flake)


def storm(i):
    c = rain(i)
    if i in (1, 2):
        cloud(c, 6, 1, DARK, INK) if i == 2 else None
        c.d.polygon([(15, 10), (11, 15), (14, 15), (12, 19), (18, 13), (15, 13), (17, 10)], fill=YELLOW)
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
SCENES = sun, moon, cloudy, rain, snow, storm, fog, wind, notes, thinking, working
sheet = Image.new("RGBA", (W * CELLS, H * len(SCENES)))
for row, scene in enumerate(SCENES):
    for i in range(CELLS):
        sheet.paste(scene(i).im, (i * W, row * H))
sheet.save(Path(__file__).resolve().parent.parent / "android/app/src/main/assets/sky.png", optimize=True)
