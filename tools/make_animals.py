#!/usr/bin/env python3
"""Draws every animal in characters/ and the app icon. Needs Pillow.

The poses are shared. An animal is a class with its colours and the parts that
make it look different: tail, ears, face, mane. To add one, write such a class
and append it to ANIMALS. frames() gives the order that character.toml refers to;
moves() adds what the animals do for fun, and writes their part of that file.
"""
import math
import re
from pathlib import Path
from PIL import Image, ImageChops, ImageDraw

# What a pose is drawn in, and the spare room above and beside it for hats, ears and tails.
W, H, TOP, SIDE = 36, 30, 7, 7
CELL_W, CELL_H, COLS = W + 2 * SIDE, TOP + H, 8
N = (30, 20, 28, 255)
P, Z, WHITE = (244, 150, 150, 255), (150, 190, 255, 255), (255, 255, 255, 255)
SILVER, PALE_GOLD = (206, 212, 224, 255), (255, 240, 150, 255)
STRAP = (70, 84, 120, 255)
CUSHION = (255, 92, 120, 255)
GREEN, PALE = (92, 184, 92, 255), (168, 226, 150, 255)
CLEAR = (0, 0, 0, 0)


class Pen:
    """Draws on a cell, counting from the corner of the pose instead of that of the cell."""

    def __init__(self, im): self.d = ImageDraw.Draw(im)

    def __getattr__(self, shape):
        draw = getattr(self.d, shape)
        return lambda points, *args, **options: draw(in_cell(points), *args, **options)


def in_cell(points):
    """Moves (x0, y0, x1, y1) or a list of (x, y) from the pose into its cell."""
    if isinstance(points, tuple):
        return tuple(at + (TOP if i % 2 else SIDE) for i, at in enumerate(points))
    return [(x + SIDE, y + TOP) for x, y in points]


class Canvas:
    def __init__(self):
        self.show(Image.new("RGBA", (CELL_W, CELL_H), CLEAR))
        self.head = None

    def show(self, im):
        self.im, self.d = im, Pen(im)
        return self

    def poly(self, pts, c): self.d.polygon(pts, fill=c)
    def oval(self, box, c): self.d.ellipse(box, fill=c)
    def box(self, box, c): self.d.rectangle(box, fill=c)
    def px(self, x, y, c):
        if self.has(x, y):
            self.im.putpixel((x + SIDE, y + TOP), c)

    def at(self, x, y): return self.im.getpixel((x + SIDE, y + TOP)) if self.has(x, y) else CLEAR

    @staticmethod
    def has(x, y): return -SIDE <= x < W + SIDE and -TOP <= y < H

    @staticmethod
    def dots(): return [(x, y) for y in range(-TOP, H) for x in range(-SIDE, W + SIDE)]

    def glaze(self, shape, points, colour):
        """Draws something see-through."""
        layer = Canvas()
        getattr(layer.d, shape)(points, fill=colour)
        self.im.alpha_composite(layer.im)

    def outline(self):
        solid = self.im.getchannel("A").point(lambda alpha: 255 if alpha else 0)
        grown = solid.copy()
        for step in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            near = Image.new("L", solid.size)
            near.paste(solid, step)
            grown = ImageChops.lighter(grown, near)
        self.im.paste(N, mask=ImageChops.subtract(grown, solid))
        return self

    def is_cut(self):
        """Whether something coloured lies on an edge other than the floor, so that its rest may be missing."""
        return any(max(self.at(x, y)[:3]) > 60 for x, y in self.dots() if x in (-SIDE, W + SIDE - 1) or y == -TOP)

    def art(self, x, y, rows, colours):
        """Small pictures typed as text. Keys of colours are letters; '.' is empty."""
        for dy, row in enumerate(rows.split()):
            for dx, dot in enumerate(row):
                if dot != ".":
                    self.px(x + dx, y + dy, colours[dot])
        return self

    def mirrored(self):
        self.show(self.im.transpose(Image.FLIP_LEFT_RIGHT))
        if self.head:
            self.head = (W - 14 - self.head[0], self.head[1])
        return self

    def moved(self, dx, dy=0):
        im = Image.new("RGBA", self.im.size, CLEAR)
        im.paste(self.im, (dx, dy))
        self.show(im)
        if self.head:
            self.head = (self.head[0] + dx, self.head[1] + dy)
        return self


def sorted_box(x0, y0, x1, y1): return min(x0, x1), y0, max(x0, x1), y1


class Fox:
    name = "Fox"
    fur, shade, light = (232, 119, 46, 255), (190, 84, 32, 255), (250, 158, 84, 255)
    pale, paw = (255, 240, 220, 255), (62, 36, 38, 255)
    leg = fur        # the upper half of the legs
    cheek = P
    lash = N         # closed eyes
    eye, glint, eye_ring = N, WHITE, WHITE  # open ones, and what shows around them in fright
    feet = ((13, 1), (23, 1), (10, 0), (20, 0))  # where the legs are, and which are the far ones
    hand = None      # a raised paw, if it looks different from the feet
    sleeve = None    # and the arm it belongs to
    wool = (44, 122, 140, 255), (30, 88, 106, 255)  # its sweater
    ears_back = False   # while it is in the air

    def tail(self, c, y, sway=0, x=0):
        """Standing. sway moves the tip down (+) or up (-)."""
        s = y + sway
        c.poly([(x + 11, y + 3), (x + 6, y + 2), (x + 2, s - 3), (x + 3, s - 7),
                (x + 7, s - 5), (x + 9, y - 1), (x + 13, y)], self.fur)
        c.poly([(x + 2, s - 3), (x + 3, s - 7), (x + 7, s - 5), (x + 5, s - 2)], self.pale)
        c.d.line([(x + 6, y + 2), (x + 11, y + 3)], fill=self.shade)

    def tail_sitting(self, c, tip):
        c.poly([(12, 28), (5, 28), (1, 25 - tip), (2, 21 - tip), (6, 22 - tip), (7, 24), (13, 23)], self.fur)
        c.poly([(1, 25 - tip), (2, 21 - tip), (6, 22 - tip), (5, 25 - tip)], self.pale)

    def tail_asleep(self, c):
        """Wrapped around the front of the curled-up body."""
        c.poly([(5, 24), (7, 28), (20, 28), (20, 26), (12, 24)], self.shade)
        c.poly([(16, 26), (16, 28), (21, 28), (21, 27)], self.pale)

    def tail_hanging(self, c, s):
        c.poly([(14, 21), (8 - s, 23), (5 - s, 28), (9 - s, 28), (13, 25)], self.fur)
        c.poly([(6 - s, 26), (5 - s, 28), (9 - s, 28), (9 - s, 26)], self.pale)

    def ears(self, c, x, y, droop):
        for ex, side in ((x + 1, -1), (x + 12, 1)) if droop else ():  # out to the sides
            c.poly([(ex, y + 1), (ex + 4 * side, y + 1), (ex + 5 * side, y + 5), (ex, y + 5)], self.fur)
            c.box(sorted_box(ex + 4 * side, y + 3, ex + 5 * side, y + 5), self.paw)
            c.px(ex + 2 * side, y + 3, P); c.px(ex + 3 * side, y + 3, P)
        for ex in () if droop else (x + 1, x + 9):
            c.poly([(ex, y + 3), (ex + 1, y - 4), (ex + 4, y + 2)], self.fur)
            c.px(ex + 1, y - 4, self.paw); c.px(ex + 1, y - 3, self.paw)
            c.px(ex + 2, y - 1, P); c.px(ex + 2, y, P)

    def behind_head(self, c, x, y): pass
    def face(self, c, x, y): pass
    def nose(self, c, x, y): c.box((x + 7, y + 7, x + 8, y + 7), N)
    def coat(self, c, shape):
        """Markings on the body. shape: the pose's name."""


class Panda(Fox):
    name = "Panda"
    fur, shade, light = (240, 240, 236, 255), (190, 194, 206, 255), (255, 255, 255, 255)
    pale, paw = (255, 255, 255, 255), (48, 46, 58, 255)
    leg = shoulders = paw
    patch, lash = (66, 62, 78, 255), (226, 226, 232, 255)

    def tail(self, c, y, sway=0, x=0):
        c.oval((x + 5, y - 2 + sway // 2, x + 10, y + 3 + sway // 2), self.fur)

    def tail_sitting(self, c, tip): c.oval((5, 23 - tip // 2, 10, 28 - tip // 2), self.fur)
    def tail_asleep(self, c): c.box((13, 26, 20, 28), self.paw)
    def tail_hanging(self, c, s): c.oval((9 - s, 21, 14 - s, 25), self.fur)

    def ears(self, c, x, y, droop):
        for ex in (x - 2, x + 11):
            top = y + 1 if droop else y - 3
            c.oval((ex, top, ex + 5, top + 5), self.paw)
            c.box((ex + 2, top + 2, ex + 3, top + 3), self.patch)

    def face(self, c, x, y):
        c.poly([(x + 3, y + 3), (x + 6, y + 3), (x + 6, y + 6), (x + 4, y + 8), (x + 2, y + 7), (x + 2, y + 5)], self.patch)
        c.poly([(x + 9, y + 3), (x + 12, y + 3), (x + 13, y + 5), (x + 13, y + 7), (x + 11, y + 8), (x + 9, y + 6)], self.patch)

    def coat(self, c, shape):
        """The black band over the shoulders."""
        if shape == "stand": c.poly([(18, 14), (23, 14), (25, 18), (25, 23), (20, 23)], self.paw)
        if shape == "sit": c.poly([(17, 13), (25, 14), (25, 20), (20, 20), (16, 17)], self.paw)
        if shape == "sleep": c.poly([(17, 18), (22, 19), (22, 27), (17, 27)], self.paw)
        if shape == "dangle": c.box((12, 14, 23, 18), self.paw)
        if shape == "land": c.poly([(18, 17), (25, 18), (26, 24), (20, 24)], self.paw)
        if shape == "stretch": c.poly([(18, 17), (26, 20), (25, 26), (20, 25)], self.paw)


class Lion(Fox):
    name = "Lion"
    fur, shade, light = (236, 182, 88, 255), (190, 132, 54, 255), (252, 214, 134, 255)
    pale, paw = (255, 240, 208, 255), (176, 116, 52, 255)
    leg = fur
    mane, mane_dark = (158, 82, 36, 255), (120, 58, 28, 255)

    def rope(self, c, points):
        """A thin tail with a tuft at its end."""
        c.d.line(points, fill=self.fur, width=2)
        x, y = points[-1]
        c.oval((x - 2, y - 2, x + 2, y + 2), self.mane)

    def tail(self, c, y, sway=0, x=0):
        s = y + sway
        self.rope(c, [(x + 10, y + 1), (x + 6, y + 1), (x + 4, s - 3), (x + 4, s - 7)])

    def tail_sitting(self, c, tip): self.rope(c, [(12, 27), (7, 27), (4, 25 - tip), (3, 21 - tip)])
    def tail_asleep(self, c): self.rope(c, [(6, 25), (9, 27), (16, 27)])
    def tail_hanging(self, c, s): self.rope(c, [(13, 22), (10 - s, 23), (8 - s, 26)])

    def behind_head(self, c, x, y):
        c.oval((x - 3, y - 3, x + 15, y + 13), self.mane)
        for dx, dy in ((-3, 1), (-3, 7), (0, 12), (6, 13), (12, 12), (1, -3), (7, -4), (12, -2)):
            c.oval((x + dx - 1, y + dy - 1, x + dx + 2, y + dy + 2), self.mane)
        for dx, dy in ((-2, 4), (-1, 9), (3, 12), (9, 12), (4, -2), (10, -2)):
            c.box((x + dx, y + dy, x + dx + 1, y + dy), self.mane_dark)

    def ears(self, c, x, y, droop):
        for ex in (x - 1, x + 10):
            top = y + 1 if droop else y - 2
            c.oval((ex, top, ex + 4, top + 4), self.fur)
            c.box((ex + 1, top + 1, ex + 2, top + 2), P)


class Stormy(Fox):
    """A spark squirrel: an invented animal whose curled tail glows."""
    name = "Stormy"
    fur, shade, light = (88, 104, 188, 255), (58, 68, 142, 255), (136, 156, 230, 255)
    pale, paw = (222, 236, 250, 255), (44, 48, 104, 255)
    leg = fur
    glow, core = (110, 236, 200, 255), (214, 255, 240, 255)
    cheek = glow

    def curl(self, c, x, y):
        """A big round tail, curled in on a glowing middle. x, y: its top left."""
        c.oval((x, y, x + 10, y + 12), self.fur)
        c.d.arc((x + 1, y + 1, x + 9, y + 11), 150, 330, fill=self.light)
        c.oval((x + 3, y + 3, x + 8, y + 9), self.shade)
        c.oval((x + 4, y + 4, x + 7, y + 8), self.glow)
        c.box((x + 5, y + 5, x + 6, y + 6), self.core)

    def tail(self, c, y, sway=0, x=0):
        c.poly([(x + 5, y - 2), (x + 13, y), (x + 12, y + 5), (x + 7, y + 4)], self.fur)
        self.curl(c, x + 1, y - 12 + sway)

    def tail_sitting(self, c, tip):
        c.poly([(13, 28), (5, 28), (4, 21), (9, 21)], self.fur)
        self.curl(c, 1, 12 - tip)

    def tail_asleep(self, c): self.curl(c, 5, 16)

    def tail_hanging(self, c, s):
        c.poly([(14, 20), (7 - s, 17), (6 - s, 22), (13, 24)], self.fur)
        self.curl(c, 1 - s, 14)

    def ears(self, c, x, y, droop):
        for ex, side in ((x + 2, -1), (x + 11, 1)):
            if droop:
                c.poly([(ex, y + 1), (ex + 4 * side, y + 3), (ex + 3 * side, y + 6), (ex, y + 4)], self.fur)
                c.px(ex + 4 * side, y + 3, self.glow)
            else:
                c.oval((ex - 2, y - 3, ex + 2, y + 3), self.fur)
                c.d.line([(ex, y - 5), (ex, y - 3)], fill=self.fur)
                c.px(ex, y - 5, self.glow)
                c.box((ex, y - 1, ex, y), self.pale)

    def face(self, c, x, y):
        for dx, dy in ((7, 0), (6, 1), (7, 2)):  # a small crescent
            c.px(x + dx, y + dy, self.glow)


class Ember(Fox):
    """A baby dragon."""
    name = "Ember"
    fur, shade, light = (60, 158, 134, 255), (34, 108, 98, 255), (118, 204, 172, 255)
    pale, paw = (246, 232, 184, 255), (30, 84, 82, 255)
    leg = fur
    wing, wing_dark = (238, 146, 84, 255), (190, 98, 56, 255)
    wings_up = 0

    def tail(self, c, y, sway=0, x=0):
        s = y + sway
        c.poly([(x + 12, y + 4), (x + 6, y + 4), (x + 2, s), (x + 3, s - 4), (x + 7, y), (x + 13, y - 1)], self.fur)
        c.poly([(x + 1, s - 2), (x + 3, s - 7), (x + 5, s - 2)], self.wing)

    def tail_sitting(self, c, tip):
        c.poly([(12, 28), (6, 28), (2, 25 - tip), (3, 22 - tip), (7, 24), (13, 24)], self.fur)
        c.poly([(1, 24 - tip), (3, 18 - tip), (5, 23 - tip)], self.wing)

    def tail_asleep(self, c):
        c.poly([(6, 25), (8, 28), (17, 28), (17, 26)], self.shade)
        c.poly([(16, 25), (21, 27), (16, 28)], self.wing)

    def tail_hanging(self, c, s):
        c.poly([(14, 21), (9 - s, 23), (7 - s, 27), (13, 25)], self.fur)
        c.poly([(5 - s, 26), (8 - s, 29), (10 - s, 25)], self.wing)

    def ears(self, c, x, y, droop):
        for ex, side in ((x + 2, -1), (x + 11, 1)):  # horns, then small fins at the side
            c.poly([(ex, y + 2), (ex + side, y - 4), (ex + 2 * side, y - 4), (ex + 2 * side, y + 3)], self.pale)
            low = 3 if droop else 0
            c.poly([(ex + 2 * side, y + 3), (ex + 4 * side, y + 1 + low), (ex + 4 * side, y + 5 + low), (ex + 2 * side, y + 7)], self.wing)

    def coat(self, c, shape):
        """A wing on its back."""
        up = self.wings_up
        at = {"stand": (15, 17), "sit": (14, 18), "land": (14, 19), "stretch": (13, 18), "sleep": (13, 21)}.get(shape)
        if not at:
            return
        x, y = at
        c.poly([(x + 3, y), (x - 2, y - 7 - up), (x - 8, y - 5 - up), (x - 7, y - 1 - up // 2), (x - 3, y - 1), (x - 1, y + 2)], self.wing)
        c.d.line([(x + 2, y), (x - 2, y - 6 - up)], fill=self.wing_dark)
        c.d.line([(x + 1, y), (x - 6, y - 3 - up)], fill=self.wing_dark)


class Rusty(Fox):
    """A robot puppy, bolted together from spare parts."""
    name = "Rusty"
    fur, shade, light = (190, 200, 210, 255), (128, 140, 156, 255), (230, 236, 242, 255)
    pale, paw = (244, 246, 248, 255), (166, 88, 54, 255)
    rust = (222, 140, 84, 255)
    leg = shade
    bulb = (140, 236, 120, 255)
    cheek = (255, 214, 120, 255)

    def rod(self, c, points):
        c.d.line(points, fill=self.shade)
        x, y = points[-1]
        c.box((x - 1, y - 1, x + 1, y + 1), self.rust)

    def tail(self, c, y, sway=0, x=0):
        s = y + sway
        self.rod(c, [(x + 10, y), (x + 7, y - 1), (x + 8, s - 3), (x + 5, s - 4), (x + 5, s - 7)])

    def tail_sitting(self, c, tip): self.rod(c, [(12, 26), (8, 26), (7, 23 - tip), (4, 23 - tip), (4, 19 - tip)])
    def tail_asleep(self, c): self.rod(c, [(7, 26), (10, 27), (14, 27)])
    def tail_hanging(self, c, s): self.rod(c, [(13, 21), (10 - s, 22), (10 - s, 25), (7 - s, 26)])

    def ears(self, c, x, y, droop):
        for ex, side in ((x + 1, -1), (x + 12, 1)):  # long and square, hanging from a bolt
            low = 1 if droop else 0
            c.poly([(ex, y + 2), (ex + side, y - 1 + low), (ex + 3 * side, y - 1 + low), (ex + 4 * side, y + 2)], self.rust)
            c.box(sorted_box(ex + 2 * side, y + low, ex + 4 * side, y + 9 + low), self.rust)
            c.box(sorted_box(ex + 2 * side, y + 8 + low, ex + 4 * side, y + 9 + low), self.paw)
            c.px(ex + 3 * side, y + 1 + low, self.light)
        c.d.line([(x + 7, y - 3), (x + 7, y)], fill=self.shade)
        c.box((x + 6, y - 5, x + 8, y - 3), self.bulb)

    def face(self, c, x, y):
        c.box((x + 8, y + 2, x + 12, y + 6), self.rust)  # a patch over one eye

    def coat(self, c, shape):
        rivets = {"stand": ((12, 16), (12, 20)), "sit": ((12, 22), (15, 24)), "land": ((11, 20), (15, 20)),
                  "sleep": ((10, 23), (14, 21)), "stretch": ((12, 17), (15, 19)), "dangle": ()}.get(shape, ())
        for x, y in rivets:
            c.box((x, y, x + 1, y + 1), self.shade); c.px(x, y, self.light)


class Gizmo(Fox):
    """An owl who invents things."""
    name = "Gizmo"
    fur, shade, light = (134, 92, 156, 255), (92, 58, 116, 255), (176, 134, 194, 255)
    pale, paw = (250, 236, 208, 255), (238, 154, 62, 255)
    leg = paw
    feet = ((17, 1), (13, 0))
    hand = shade
    brass, glass, belt = (222, 172, 74, 255), (150, 226, 226, 255), (122, 76, 48, 255)
    wings_up = 0

    def fan(self, c, x, y, dy):
        """Tail feathers, from the body at x, y to the left."""
        c.poly([(x, y - 3), (x - 8, y - 4 + dy), (x - 9, y - 1 + dy), (x - 7, y + dy), (x - 8, y + 2 + dy), (x, y + 2)], self.shade)
        c.d.line([(x - 7, y - 2 + dy), (x, y)], fill=self.light)

    def tail(self, c, y, sway=0, x=0): self.fan(c, x + 11, y + 1, sway)
    def tail_sitting(self, c, tip): self.fan(c, 11, 26, -tip)
    def tail_asleep(self, c): c.poly([(4, 24), (2, 28), (9, 28), (10, 26)], self.shade)
    def tail_hanging(self, c, s): c.poly([(14, 22), (10 - s, 24), (9 - s, 28), (14 - s, 28), (17, 24)], self.shade)

    def ears(self, c, x, y, droop):
        for ex, side in ((x + 2, -1), (x + 11, 1)):  # tufts
            if droop:
                c.poly([(ex, y), (ex + 4 * side, y + 2), (ex + 3 * side, y + 4), (ex, y + 4)], self.shade)
            else:
                c.poly([(ex + 2 * -side, y + 1), (ex + 2 * side, y - 4), (ex + 2 * side, y + 3)], self.shade)

    def face(self, c, x, y):
        for ex in (x + 1, x + 7):
            c.oval((ex, y + 2, ex + 6, y + 8), self.pale)
        c.d.line([(x, y + 1), (x + 13, y + 1)], fill=self.belt)  # goggles, pushed up
        for ex in (x + 2, x + 8):
            c.box((ex, y - 1, ex + 3, y + 2), self.brass)
            c.box((ex + 1, y, ex + 2, y + 1), self.glass)

    def nose(self, c, x, y):
        c.poly([(x + 6, y + 6), (x + 9, y + 6), (x + 8, y + 9), (x + 7, y + 9)], self.paw)

    def coat(self, c, shape):
        """A folded wing, and the belt with its tools."""
        up = self.wings_up
        wing = {"stand": (10, 15), "sit": (11, 18), "land": (10, 18), "stretch": (10, 17), "sleep": (9, 20)}.get(shape)
        belt = {"stand": (13, 21, 23), "sit": (13, 24, 24), "land": (12, 23, 23), "dangle": (13, 21, 22)}.get(shape)
        if belt:
            x, y, end = belt
            c.box((x, y, end, y + 1), self.belt)
            c.box((end - 3, y, end - 2, y + 1), self.brass)
        if wing and up:
            x, y = wing
            c.poly([(x + 8, y + 1), (x + 5, y - up), (x - 4, y - 2 - up), (x - 3, y + 1 - up // 2), (x, y + 4)], self.shade)
            c.d.line([(x + 6, y + 1), (x - 2, y - 1 - up)], fill=self.light)
        elif wing:
            x, y = wing
            c.poly([(x, y), (x + 7, y + 1), (x + 7, y + 4), (x + 2, y + 7), (x - 2, y + 5)], self.shade)
            c.d.line([(x + 1, y + 2), (x + 5, y + 3)], fill=self.light)


class Tocky(Fox):
    """A turtle whose shell is a clock."""
    name = "Tocky"
    fur, shade, light = (150, 214, 160, 255), (92, 160, 120, 255), (198, 240, 196, 255)
    pale, paw = (240, 250, 220, 255), (84, 146, 112, 255)
    leg = fur
    shell, rim = (172, 88, 84, 255), (118, 54, 62, 255)
    dial, bell = (252, 244, 222, 255), (236, 184, 72, 255)
    hands = 0        # the time on its shell, in eighths of a turn

    def nub(self, c, x, y): c.poly([(x + 4, y - 1), (x, y + 1), (x + 4, y + 3)], self.fur)
    def tail(self, c, y, sway=0, x=0): self.nub(c, x + 3, y + 3 + sway // 2)
    def tail_sitting(self, c, tip): self.nub(c, 2, 25 - tip)
    def tail_asleep(self, c): c.box((14, 26, 20, 28), self.paw)
    def tail_hanging(self, c, s): self.nub(c, 8 - s, 23)

    def ears(self, c, x, y, droop):
        for ex in (x + 1, x + 9):  # the bells of an alarm clock
            top = y - 1 if droop else y - 3
            c.oval((ex, top, ex + 4, top + 4), self.bell)
            c.px(ex + 1, top + 1, PALE_GOLD)
        c.d.line([(x + 7, y - 2), (x + 7, y)], fill=self.rim)

    def clock(self, c, x, y, r):
        """The shell: a rim, and a dial with two hands. x, y: its middle."""
        c.oval((x - r, y - r, x + r, y + r), self.rim)
        c.oval((x - r + 1, y - r, x + r - 1, y + r - 2), self.shell)
        c.oval((x - r + 3, y - r + 2, x + r - 3, y + r - 3), self.dial)
        for a in range(4):
            c.px(round(x + (r - 4) * math.cos(a * math.pi / 2)), round(y - 0.5 + (r - 4) * math.sin(a * math.pi / 2)), self.rim)
        for turn, length in ((self.hands, r - 4), (self.hands / 4 + 2, r - 5)):
            a = turn * math.pi / 4 - math.pi / 2
            c.d.line([(x, y), (round(x + length * math.cos(a)), round(y + length * math.sin(a)))], fill=N)

    def coat(self, c, shape):
        x, y, r = {"stand": (14, 15, 8), "sit": (11, 19, 8), "land": (14, 19, 8), "stretch": (12, 15, 7),
                   "sleep": (13, 20, 8), "dangle": (17, 20, 6), "ball": (17, 17, 10)}[shape]
        self.clock(c, x, y, r)


class Pockets(Fox):
    """A raccoon who does magic."""
    name = "Pockets"
    fur, shade, light = (150, 152, 166, 255), (106, 108, 124, 255), (190, 192, 204, 255)
    pale, paw = (240, 238, 234, 255), (66, 62, 76, 255)
    leg = fur
    mask, lash = (98, 92, 114, 255), (236, 232, 226, 255)
    cape, lining, gold = (150, 40, 72, 255), (100, 24, 54, 255), (240, 192, 74, 255)
    cape_up = 0

    def rings(self, c, points):
        """A thick tail with dark rings."""
        for i, (x, y) in enumerate(points):
            c.oval((x - 3, y - 3, x + 2, y + 2), self.mask if i % 2 == 0 else self.light)

    def tail(self, c, y, sway=0, x=0):
        s = y + sway
        self.rings(c, [(x + 3, s - 8), (x + 3, s - 5), (x + 4, s - 2), (x + 6, y + 1), (x + 9, y + 2)])

    def tail_sitting(self, c, tip): self.rings(c, [(3, 16 - tip), (3, 19 - tip), (4, 22 - tip // 2), (6, 25), (10, 26)])
    def tail_asleep(self, c): self.rings(c, [(21, 27), (18, 27), (15, 27), (12, 27), (9, 26), (6, 25)])
    def tail_hanging(self, c, s): self.rings(c, [(4 - s, 27), (6 - s, 25), (8 - s, 23), (12, 22)])

    def ears(self, c, x, y, droop):
        for ex in (x - 1, x + 10):
            top = y + 1 if droop else y - 3
            c.oval((ex, top, ex + 4, top + 5), self.fur)
            c.box((ex + 1, top + 1, ex + 3, top + 3), self.mask)

    def face(self, c, x, y):
        c.poly([(x + 6, y + 4), (x + 3, y + 2), (x, y + 5), (x + 1, y + 7), (x + 5, y + 7)], self.mask)
        c.poly([(x + 8, y + 4), (x + 11, y + 2), (x + 13, y + 5), (x + 13, y + 7), (x + 9, y + 7)], self.mask)
        c.box((x + 3, y + 2, x + 5, y + 2), self.pale); c.box((x + 9, y + 2, x + 11, y + 2), self.pale)

    def coat(self, c, shape):
        """The cape, fastened with a gold button."""
        up = self.cape_up
        if shape == "stand":
            c.poly([(22, 13), (14, 12 - up), (6 - up, 15 - up), (5 - up, 21 - up), (11, 22 - up // 2), (18, 19)], self.cape)
            c.d.line([(5 - up, 21 - up), (11, 22 - up // 2), (18, 19)], fill=self.gold)
        if shape == "sit":
            c.poly([(20, 14), (14, 14), (8 - up, 20 - up), (6 - up, 27 - up), (14, 27 - up // 2), (18, 21)], self.cape)
            c.d.line([(6 - up, 27 - up), (14, 27 - up // 2)], fill=self.gold)
            c.box((21, 18, 22, 19), self.gold)
        if shape == "land":
            c.poly([(22, 17), (13, 15), (6, 18), (5, 24), (12, 24), (19, 22)], self.cape); c.d.line([(5, 24), (12, 24)], fill=self.gold)
        if shape == "sleep":
            c.poly([(20, 19), (12, 18), (6, 22), (6, 27), (18, 27)], self.cape); c.d.line([(6, 27), (18, 27)], fill=self.gold)
        if shape == "stretch":
            c.poly([(21, 18), (13, 13), (7, 16), (7, 21), (14, 22)], self.cape); c.d.line([(7, 21), (14, 22)], fill=self.gold)
        if shape == "dangle":
            c.poly([(11, 14), (8, 25), (12, 26), (13, 15)], self.cape); c.poly([(23, 14), (26, 25), (22, 26), (21, 15)], self.cape)
            c.box((16, 16, 17, 17), self.gold)
        if shape == "ball":
            c.d.arc((8, 8, 27, 27), 100, 260, fill=self.cape, width=5)


class Benny(Fox):
    """A child who explores the world, with a big backpack. Stands on two legs."""
    name = "Benny"
    fur, shade, light = (206, 146, 104, 255), (170, 112, 78, 255), (206, 146, 104, 255)
    pale, hand = fur, fur
    paw = (238, 236, 230, 255)  # shoes
    cheek = (226, 124, 96, 255)
    hair, curl = (58, 40, 44, 255), (92, 64, 62, 255)
    jumper, sleeve, trousers = (42, 150, 150, 255), (30, 118, 124, 255), (66, 74, 112, 255)
    wool = (206, 62, 72, 255), (150, 40, 56, 255)
    pack, flap, mat = (232, 146, 52, 255), (190, 104, 36, 255), (150, 196, 92, 255)

    def ears(self, c, x, y, droop):
        for ex, ey, r in ((x + 2, y, 3), (x + 6, y - 2, 3), (x + 10, y - 1, 3), (x, y + 3, 2), (x + 13, y + 3, 2)):
            c.oval((ex - r, ey - r, ex + r, ey + r), self.hair)

    def face(self, c, x, y):
        c.box((x + 2, y, x + 11, y + 1), self.hair)
        for ex, ey in ((x + 1, y + 2), (x + 4, y + 2), (x + 8, y + 2), (x + 12, y + 2)):
            c.box((ex, ey, ex + 1, ey), self.hair)
        for ex, ey in ((x + 3, y - 2), (x + 7, y - 4), (x + 11, y - 2), (x + 6, y - 1)):
            c.px(ex, ey, self.curl)

    def nose(self, c, x, y):
        c.box((x + 7, y + 7, x + 8, y + 7), self.shade)
        if c.at(x + 7, y + 9) != N:
            c.box((x + 6, y + 9, x + 8, y + 9), self.shade)  # a small smile

    def backpack(self, c, x, y):
        """x, y: its top left; 10 wide, 11 high."""
        c.oval((x, y - 3, x + 8, y + 1), self.mat); c.d.line([(x + 2, y - 2), (x + 6, y - 2)], fill=PALE)
        c.box((x, y, x + 9, y + 10), self.pack)
        c.box((x, y, x + 9, y + 3), self.flap); c.box((x + 4, y + 3, x + 5, y + 5), PALE_GOLD)

    def stand(self, bob=0, eye="open", sway=0, legs=((0, 0),) * 4, nod=0, mouth=False):
        c, b = Canvas(), bob
        self.backpack(c, 9, 14 + b)
        for x, (shift, lift), dark in ((24, legs[1], True), (20, legs[0], False)):
            c.box((x + shift // 2, 23, x + 2 + shift // 2, 26 - lift), self.trousers)
            c.box((x + shift, 27 - lift, x + 3 + shift, 28 - lift), self.shade if dark else self.paw)
            if dark:
                c.box((x + shift, 27 - lift, x + 3 + shift, 28 - lift), SILVER)
        c.box((18, 17 + b, 28, 23 + b), self.jumper)
        head(c, 19, 8 + b + nod, eye, mouth)
        c.d.line([(21, 20 + b), (21 - sway, 23 + b)], fill=self.sleeve, width=3)
        c.box((20 - sway, 23 + b, 21 - sway, 24 + b), self.hand)
        return c.outline()

    def sit(self, breath=0, eye="open", tip=0, paw=None, mouth=False, nod=0, droop=False):
        """Cross-legged, with the backpack beside it."""
        c = Canvas()
        self.backpack(c, 6, 18)
        c.box((17, 17 - breath, 27, 26), self.jumper)
        c.poly([(13, 26), (17, 23), (28, 23), (32, 26), (31, 28), (14, 28)], self.trousers)
        c.box((12, 27 - max(0, tip), 15, 28 - max(0, tip)), self.paw); c.box((28, 27, 31, 28), self.paw)
        c.d.line([(20, 20), (19, 24)], fill=self.sleeve, width=3); c.box((19, 24, 21, 25), self.hand)
        if paw is None:
            c.d.line([(26, 20), (26, 23)], fill=self.sleeve, width=3); c.box((25, 24, 27, 25), self.hand)
        head(c, 17, 7 - breath + nod, eye, mouth)
        if paw is not None:
            c.box((27, 19 - paw, 29, 22), self.sleeve); c.box((27, 16 - paw, 29, 18 - paw), self.hand)
        return c.outline()

    def sleep(self, breath, z=None, eye="shut", nod=0):
        """In a sleeping bag."""
        c = Canvas()
        c.oval((3, 19 - breath, 27, 28), self.pack); c.box((8, 24, 27, 28), self.pack)
        c.d.line([(8, 22 - breath), (20, 22 - breath)], fill=PALE_GOLD); c.d.line([(6, 25), (20, 25)], fill=self.flap)
        head(c, 18, 18 + nod, eye)
        c.outline()
        return c if z is None else snore(c, 26 + z, 9 - 2 * z)

    def dangle(self, s, kick):
        c = Canvas()
        c.box((10 - s, 17, 13 - s, 25), self.pack); c.box((22 - s, 17, 25 - s, 25), self.pack)
        for x, k in ((13, kick), (19, -kick)):
            c.box((x + s, 23, x + 2 + s, 26), self.trousers); c.box((x + s + k, 27, x + 3 + s + k, 28), self.paw)
        c.box((13, 15, 22, 23), self.jumper)
        for x in (11, 22):
            c.box((x, 16, x + 2, 20), self.sleeve); c.box((x, 21, x + 2, 22), self.hand)
        head(c, 11, 5, "wide")
        return c.outline()

    def land(self, squash):
        c, s = Canvas(), squash
        self.backpack(c, 8, 16 + s)
        c.box((17, 20 + s, 28, 27), self.jumper)
        c.box((18, 25, 28, 27), self.trousers); c.box((16, 27, 21, 28), self.paw); c.box((25, 27, 30, 28), self.paw)
        head(c, 19, 11 + s, "shut")
        c.box((15, 24, 17, 26), self.hand)
        return c.outline()

    def stretch(self, i, eye=None):
        """Hands on the floor and up on its toes."""
        c, low = Canvas(), (2, 5, 5)[i]
        c.poly([(9, 27), (10, 18), (15, 15), (16, 20), (13, 27)], self.trousers); c.box((8, 27, 13, 28), self.paw)
        c.poly([(11, 14), (17, 12), (26, 18 + low), (24, 25), (15, 22)], self.jumper)
        c.poly([(10, 9), (17, 8), (21, 13 + low // 2), (15, 17)], self.pack); c.d.line([(12, 11), (18, 12)], fill=self.flap)
        c.d.line([(24, 20 + low // 2), (30, 26)], fill=self.sleeve, width=3); c.box((29, 26, 33, 28), self.hand)
        head(c, 19, 10 + low, eye or ("shut" if i else "half"))
        return c.outline()

    def ball(self, turn):
        """A somersault."""
        c = Canvas()
        c.oval((7, 7, 28, 28), self.jumper)
        c.d.arc((7, 7, 28, 28), 100, 250, fill=self.pack, width=5)
        c.box((13, 22, 24, 25), self.trousers); c.box((10, 24, 14, 27), self.paw); c.box((21, 24, 25, 27), self.paw)
        head(c, 12, 9, "shut")
        return rolled(c, turn)

    def scratch(self, i):
        """Wonders about something."""
        c = sit(0, "up", nod=i, tip=i)
        c.d.line([(20, 21), (15, 9 + 2 * i)], fill=N, width=5); c.d.line([(20, 21), (15, 9 + 2 * i)], fill=self.sleeve, width=3)
        c.box((13, 5 + 2 * i, 17, 9 + 2 * i), N); c.box((14, 6 + 2 * i, 16, 8 + 2 * i), self.hand)
        return c


class Clover(Fox):
    """A white rabbit: a round back, long ears, large hind feet, and it hops."""
    name = "Clover"
    fur, shade, light = (247, 246, 250, 255), (196, 196, 216, 255), (255, 255, 255, 255)
    pale, paw = (255, 255, 255, 255), (232, 230, 242, 255)
    eye, glint, eye_ring = (176, 24, 66, 255), (255, 150, 178, 255), (222, 220, 236, 255)
    cheek, inner = (255, 178, 196, 255), (255, 158, 182, 255)
    wool = (196, 96, 122, 255), (154, 66, 94, 255)

    def ear(self, c, outside, inside):
        c.poly(outside, self.fur)
        c.d.line([*outside, outside[0]], fill=self.shade)
        c.d.line(inside, fill=self.inner, width=2)

    def ears(self, c, x, y, droop):
        if self.ears_back:
            for dy in (-1, 3):
                self.ear(c, [(x + 4, y + dy), (x - 3, y - 3 + dy), (x - 8, y - 2 + dy), (x - 7, y + dy), (x + 1, y + 4 + dy)],
                         [(x - 5, y - 1 + dy), (x, y + 1 + dy)])
        elif droop:  # out to the sides, with hanging tips
            for ex, side in ((x + 3, -1), (x + 10, 1)):
                self.ear(c, [(ex, y), (ex + 5 * side, y - 3), (ex + 9 * side, y), (ex + 9 * side, y + 5), (ex + 6 * side, y + 2), (ex + side, y + 4)],
                         [(ex + 3 * side, y), (ex + 7 * side, y)])
        else:
            top = max(1 - TOP, y - 14)
            for ex, lean in ((x + 1, -1), (x + 8, 1)):
                self.ear(c, [(ex, y + 3), (ex + lean, top + 3), (ex + 1 + lean, top), (ex + 3 + lean, top), (ex + 4 + lean, top + 3), (ex + 4, y + 3)],
                         [(ex + 2 + lean, top + 3), (ex + 2, y)])

    def behind_head(self, c, x, y):
        """A soft shadow on the body, as both are white."""
        for px, py in c.dots():
            if ((px - x - 5) / 8) ** 2 + ((py - y - 6) / 6.5) ** 2 <= 1 and c.at(px, py)[3]:
                c.px(px, py, self.shade)

    def face(self, c, x, y):
        """Full cheeks, whiskers, and a mouth like a small y upside down."""
        c.oval((x - 1, y + 5, x + 5, y + 10), self.pale); c.oval((x + 9, y + 5, x + 14, y + 10), self.pale)
        for wx in (x, x + 12):
            c.box((wx, y + 7, wx + 1, y + 7), self.shade)
        c.px(x + 7, y + 8, self.shade); c.px(x + 8, y + 8, self.shade)
        c.px(x + 6, y + 9, self.shade); c.px(x + 9, y + 9, self.shade)

    def nose(self, c, x, y): c.box((x + 7, y + 7, x + 8, y + 7), (236, 92, 124, 255))

    def puff(self, c, x, y):
        """The tail."""
        c.oval((x, y, x + 6, y + 6), self.pale)
        c.d.arc((x, y, x + 6, y + 6), 20, 130, fill=self.shade)

    def foot(self, c, x, y, long=10):
        """A hind foot, flat on the floor; y is its sole."""
        c.oval((x, y - 3, x + long, y), self.paw)
        c.d.line([(x + 1, y - 3), (x + long - 2, y - 3)], fill=self.shade)

    def front_paw(self, c, x, top, bottom, far=False):
        c.box((x, top, x + 2, bottom), self.shade if far else self.fur)
        c.box((x, bottom - 1, x + 2, bottom), self.shade if far else self.paw)

    def rump(self, c, box):
        """The round back, with the thigh drawn in it."""
        x0, y0, x1, y1 = box
        c.oval(box, self.fur)
        c.d.arc((x0 + 3, y0 + 5, x1 - 1, y1 + 2), 200, 350, fill=self.shade)

    def stand(self, bob=0, eye="open", sway=0, legs=((0, 0),) * 4, nod=0, mouth=False):
        """On all fours, crouched. Of the legs only the first two count: the hind and the front ones."""
        c, b = Canvas(), bob
        (hind, hind_up), (front, front_up) = legs[:2]
        self.puff(c, 1, 17 + b + sway // 2)
        self.front_paw(c, 24 + front, 21 + b, 28 - front_up, True)
        c.oval((13, 14 + b, 27, 26 + b), self.fur)
        self.front_paw(c, 21 + front, 21 + b, 28 - front_up)
        self.rump(c, (4, 11 + b, 20, 27 + b))
        self.foot(c, 6 + hind, 28 - hind_up)
        head(c, 19, 8 + b + nod, eye, mouth)
        return c.outline()

    def hop(self, height, hind, front, eye):
        return self.stand(-height, eye, height, ((hind, max(0, height - abs(hind) // 3)), (front, height)))

    def walk(self, i):
        """Hops, two for each round."""
        return self.hop(*((0, 0, 0), (2, -3, 2), (3, -4, 3), (1, 2, 1))[i % 4], "open")

    def run(self, i):
        """Long leaps with its ears back."""
        return in_the_air(lambda: self.hop(*((1, 3, -2), (4, -4, 3), (5, -5, 4), (2, 0, 2))[i], "glad"))

    def sit(self, breath=0, eye="open", tip=0, paw=None, mouth=False, nod=0, droop=False):
        c = Canvas()
        self.puff(c, 3, 21 - max(0, tip))
        c.poly([(10, 20), (17, 12), (26, 14), (26, 27), (14, 27)], self.fur)
        self.front_paw(c, 24, 21, 28, True) if paw is None else None
        self.rump(c, (5, 14 - breath, 21, 28))
        self.front_paw(c, 21, 20, 28)
        c.d.line([(20, 21), (20, 25)], fill=self.shade)
        self.foot(c, 9, 28, 11)
        head(c, 17, 7 - breath + nod, eye, mouth, droop)
        if paw is not None:
            c.box((26, 19 - paw, 28, 21), self.fur); c.box((26, 16 - paw, 28, 18 - paw), self.paw)
            c.d.line([(25, 17 - paw), (25, 21)], fill=self.shade)
        return c.outline()

    def sleep(self, breath, z=None, eye="shut", nod=0):
        """Like a loaf of bread, with its ears along its back."""
        c = Canvas()
        self.puff(c, 0, 21)
        self.rump(c, (3, 14 - breath, 23, 28)); c.oval((12, 19, 30, 28), self.fur)
        in_the_air(lambda: head(c, 18, 18 + nod, eye))
        c.outline()
        return c if z is None else snore(c, 26 + z, 9 - 2 * z)

    def dangle(self, s, kick):
        """Held up, it is much longer than one would think."""
        c = Canvas()
        self.puff(c, 7 - s, 19)
        c.oval((11, 12, 24, 26), self.fur); c.oval((14, 15, 21, 24), self.pale)
        for x, k in ((11, kick), (20, -kick)):
            c.oval((x + s + k, 23, x + 4 + s + k, 28), self.paw); c.d.arc((x + s + k, 22, x + 4 + s + k, 27), 180, 360, fill=self.shade)
            c.box((x + 2 - s, 17, x + 3 - s, 20), self.shade)
        head(c, 11, 5, "wide")
        return c.outline()

    def land(self, squash):
        c, s = Canvas(), squash
        self.puff(c, 0, 19 + s)
        c.oval((13, 18 + s, 28, 28), self.fur)
        self.front_paw(c, 23, 25, 28); self.front_paw(c, 27, 25, 28, True)
        self.rump(c, (3 - s // 3, 14 + s, 21, 28)); self.foot(c, 6, 28, 12)
        head(c, 19, 11 + s, "shut")
        return c.outline()

    def stretch(self, i, eye=None):
        """The front low, and its tail in the air."""
        c, low = Canvas(), (2, 5, 5)[i]
        self.puff(c, 2, 11 - (i == 2))
        c.poly([(12, 13), (19, 15 + low), (27, 21 + low // 2), (26, 27), (12, 26)], self.fur)
        self.rump(c, (5, 11, 20, 27)); self.foot(c, 6, 28)
        c.box((22, 26, 31 + low // 2, 28), self.paw)
        head(c, 19, 10 + low, eye or ("shut" if i else "half"))
        return c.outline()

    def ball(self, turn):
        """A snowball with ears."""
        c = Canvas()
        self.puff(c, 5, 20)
        self.rump(c, (7, 7, 28, 28)); self.foot(c, 11, 28)
        in_the_air(lambda: head(c, 14, 10, "shut"))
        return rolled(c, turn)


ANIMALS = {"fox": Fox(), "panda": Panda(), "lion": Lion(), "stormy": Stormy(), "ember": Ember(), "rusty": Rusty(),
           "gizmo": Gizmo(), "tocky": Tocky(), "pockets": Pockets(), "benny": Benny(),
           "clover": Clover()}
A = ANIMALS["fox"]  # the one being drawn


def pose(drawn):
    """An animal can have a pose of its own, as a method with the same name."""
    def either(*args, **options):
        return getattr(A, drawn.__name__, drawn)(*args, **options)
    return either


def in_the_air(drawn):
    """With its ears flying behind it."""
    A.ears_back = True
    try:
        return drawn()
    finally:
        A.ears_back = False


def head(c, x, y, eye="open", mouth=False, droop=False):
    """x, y: top left of the 14 x 11 face."""
    c.head = (x, y)
    A.behind_head(c, x, y)
    A.ears(c, x, y, droop)
    c.oval((x, y, x + 13, y + 10), A.fur)
    if droop:
        c.d.line([(x, y + 2), (x, y + 5)], fill=A.shade); c.d.line([(x + 13, y + 2), (x + 13, y + 5)], fill=A.shade)
    c.d.line([(x + 4, y + 1), (x + 9, y + 1)], fill=A.light)
    c.oval((x + 1, y + 6, x + 6, y + 10), A.pale)
    c.oval((x + 8, y + 6, x + 13, y + 10), A.pale)
    c.box((x + 5, y + 7, x + 10, y + 10), A.pale)
    A.face(c, x, y)
    if mouth:
        c.box((x + 6, y + 8, x + 9, y + 10), N); c.box((x + 7, y + 10, x + 8, y + 10), P)
    A.nose(c, x, y)
    c.px(x + 2, y + 8, A.cheek); c.px(x + 12, y + 8, A.cheek)
    for ex in (x + 4, x + 10):
        if eye == "open":
            c.box((ex, y + 4, ex + 1, y + 6), A.eye); c.px(ex + 1, y + 4, A.glint)
        elif eye == "shut":
            c.box((ex - 1, y + 6, ex + 1, y + 6), A.lash)
        elif eye == "half":
            c.box((ex, y + 5, ex + 1, y + 6), A.lash)
        elif eye == "glad":
            c.px(ex - 1, y + 6, A.lash); c.px(ex, y + 5, A.lash); c.px(ex + 1, y + 6, A.lash)
        elif eye == "dizzy":
            for dx, dy in ((-1, 4), (1, 4), (0, 5), (-1, 6), (1, 6)):
                c.px(ex + dx, y + dy, A.lash)
        elif eye == "up":
            c.box((ex, y + 3, ex + 1, y + 5), A.eye); c.px(ex, y + 3, A.glint)
        else:  # wide
            c.box((ex - 1, y + 3, ex + 1, y + 6), A.eye_ring); c.box((ex, y + 4, ex + 1, y + 5), A.eye)


def leg(c, x, top, bottom, far=False, shift=0):
    mid = (top + bottom) // 2
    c.box((x, top, x + 2, mid), A.shade if far and A.leg == A.fur else A.leg)
    c.box((x + shift, mid, x + 2 + shift, bottom), A.paw)


@pose
def stand(bob=0, eye="open", sway=0, legs=((0, 0),) * 4, nod=0, mouth=False):
    c, b = Canvas(), bob
    A.tail(c, 18 + b, sway)
    for (x, far), (shift, lift) in zip(A.feet, legs):
        leg(c, x, 21, 28 - lift, far, shift)
    c.oval((8, 14 + b, 25, 24 + b), A.fur)
    c.oval((12, 20 + b, 23, 24 + b), A.pale)
    A.coat(c, "stand")
    head(c, 19, 8 + b + nod, eye, mouth)
    return c.outline()


@pose
def walk(i, n=8):
    def step(phase):
        a = 2 * math.pi * (i / n + phase)
        return round(2.4 * math.cos(a)), round(2 * max(0, math.sin(a)))
    a, b = step(0), step(0.5)
    bob = -1 if i % 4 in (2, 3) else 0
    return stand(bob, sway=round(1.4 * math.sin(2 * math.pi * i / n)), legs=(b, a, a, b))


@pose
def run(i):
    reach = ((-3, 0), (-1, 2), (3, 1), (1, 0))
    back, front = reach[i], reach[(i + 2) % 4]
    return stand((0, -2, -1, 0)[i], "glad", (2, 0, -1, 1)[i], (back, front, back, front))


@pose
def sleep(breath, z=None, eye="shut", nod=0):
    c = Canvas()
    c.oval((5, 18 - breath, 28, 28), A.fur)
    c.d.arc((8, 19 - breath, 26, 28), 190, 330, fill=A.light)
    A.coat(c, "sleep")
    head(c, 18, 18 + nod, eye)
    A.tail_asleep(c)
    c.outline()
    return c if z is None else snore(c, 26 + z, 9 - 2 * z)


def snore(c, x, y):
    for dx, dy in ((0, 0), (1, 0), (2, 0), (3, 0), (2, 1), (1, 2), (0, 3), (1, 3), (2, 3), (3, 3)):
        c.px(x + dx, y + dy, Z)
    return c


@pose
def dangle(s, kick):
    c = Canvas()
    A.tail_hanging(c, s)
    c.oval((12, 12, 23, 25), A.fur)
    c.oval((15, 14, 21, 24), A.pale)
    for x, k in ((13, kick), (20, -kick)):
        c.box((x + s, 23, x + 2 + s, 25), A.fur); c.box((x + s + k, 26, x + 2 + s + k, 28), A.paw)
        c.box((x - s, 15, x + 1 - s, 19), A.paw)
    A.coat(c, "dangle")
    head(c, 11, 5, "wide")
    return c.outline()


def fall(i):
    legs = ((-2, 2), (2, 2), (-2, 1), (2, 1)) if i else ((-1, 1), (3, 1), (-3, 2), (1, 2))
    return stand(-2, "wide", -2 + i, legs)


@pose
def land(squash):
    c, s = Canvas(), squash
    A.tail(c, 20 + s, 2)
    for x in (8, 13, 21, 25):
        c.box((x, 26, x + 3, 28), A.paw)
    c.oval((7 - s // 3, 15 + s, 26 + s // 3, 26 + s // 3), A.fur)
    c.oval((11, 21 + s // 2, 23, 26 + s // 3), A.pale)
    A.coat(c, "land")
    head(c, 19, 11 + s, "shut")
    return c.outline()


@pose
def sit(breath=0, eye="open", tip=0, paw=None, mouth=False, nod=0, droop=False):
    """Sitting upright. paw: how far a front paw is raised, for washing."""
    c = Canvas()
    A.tail_sitting(c, tip)
    c.oval((8, 17 - breath, 21, 28), A.fur)          # haunch
    c.poly([(12, 18), (18, 12), (25, 14), (25, 27), (14, 27)], A.fur)
    c.poly([(20, 16), (25, 16), (25, 23), (22, 24)], A.pale)
    c.d.arc((9, 19, 18, 28), 200, 330, fill=A.shade)
    A.coat(c, "sit")
    if len(A.feet) == 4:
        c.box((13, 27, 18, 28), A.paw)               # hind paw
    c.box((21, 21, 23, 25), A.fur); c.box((21, 26, 23, 28), A.paw)
    if paw is None:
        c.box((24, 21, 26, 25), A.shade); c.box((24, 26, 26, 28), A.paw)
    head(c, 17, 7 - breath + nod, eye, mouth, droop)
    if paw is not None:
        c.box((26, 19 - paw, 28, 21), A.fur); c.box((26, 16 - paw, 28, 18 - paw), A.hand or A.paw)
    return c.outline()


def eat(bite):
    """Sitting with a small battery between the paws, a bite gone at a time."""
    c = sit(0, "glad" if bite else "half", mouth=not bite, nod=1)
    x, y = 24, 18 + bite
    c.box((x, y, x + 6, y + 9), N)
    c.box((x + 2, y - 1, x + 4, y - 1), N)
    c.box((x + 1, y + 1, x + 5, y + 8), GREEN)
    c.box((x + 1, y + 1, x + 2, y + 8), PALE)
    c.box((x - 1, y + 5, x + 1, y + 7), A.hand or A.paw)
    return c


def photo(flash):
    """Sitting and looking through a small camera, which flashes."""
    c = sit(1, "glad" if flash else "half", nod=1, tip=2 if flash else 0)
    x, y = 25, 14
    c.box((x - 1, y, x + 9, y + 7), N)
    c.box((x + 1, y - 1, x + 3, y - 1), N)
    c.box((x, y + 1, x + 8, y + 6), STRAP)
    c.box((x, y + 1, x + 8, y + 2), SILVER)
    c.box((x + 3, y + 2, x + 6, y + 6), N)
    c.box((x + 4, y + 3, x + 5, y + 5), Z)
    c.px(x + 4, y + 3, WHITE)
    c.box((x - 1, y + 7, x + 2, y + 9), A.hand or A.paw)  # paw under it
    c.px(x + 1, y + 1, (232, 60, 60, 255))
    if flash:
        for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2), (0, -3), (0, 3),
                       (3, 0), (-3, 0), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            c.px(x + 7 + dx, y - 3 + dy, WHITE if abs(dx) + abs(dy) < 2 else PALE_GOLD)
    return c


@pose
def stretch(i, eye=None):
    """Front low, rump up: 0 eases in, 1 is the full stretch, 2 wags."""
    c, low = Canvas(), (2, 5, 5)[i]
    A.tail(c, 16, (0, -2, 0)[i])
    leg(c, 13, 20, 28, True); leg(c, 10, 20, 28)
    c.poly([(8, 16), (13, 13), (19, 15 + low), (26, 20 + low // 2), (25, 26), (18, 25), (9, 23)], A.fur)
    c.poly([(13, 23), (20, 23 + low // 3), (24, 26), (18, 25)], A.pale)
    A.coat(c, "stretch")
    c.box((22, 26, 30 + low // 2, 28), A.paw)
    head(c, 19, 10 + low, eye or ("shut" if i else "half"))
    return c.outline()


def frames():
    return [
        # 0-5 idle: rest, tail up, tail down, breathe, breathe with tail, blink
        stand(), stand(sway=-1), stand(sway=1), stand(1), stand(1, sway=1), stand(eye="shut"),
        *[walk(i) for i in range(8)],                                                   # 6-13
        *[run(i) for i in range(4)],                                                    # 14-17
        sleep(0, 0), sleep(1, 1), sleep(2, 2), sleep(1, 3),                             # 18-21
        dangle(-1, 0), dangle(0, 1), dangle(1, 0), dangle(0, -1),                       # 22-25
        fall(0), fall(1), land(3), land(1),                                             # 26-29
        sit(), sit(1), sit(1, tip=1), sit(eye="shut"),                                  # 30-33
        sit(paw=0, eye="half"), sit(paw=3, eye="shut"), sit(paw=5, eye="shut", nod=1),  # 34-36
        *[stretch(i) for i in range(3)],                                                # 37-39
        sit(eye="half"), sit(1, eye="shut", mouth=True),                                # 40-41 yawn
        stand(0, "glad", -1), stand(-1, "glad", 1),                                     # 42-43 happy
        stand(eye="half", sway=3, nod=1), stand(1, "half", 3, nod=1),                   # 44-45 grumpy
        eat(0), eat(1),                                                                 # 46-47
        sit(eye="half", tip=-2, nod=3, droop=True), sit(1, "shut", -2, nod=4, droop=True),  # 48-49 tired
        sit(1, nod=-1, tip=1), sit(1, nod=-2, tip=2),                                   # 50-51 watch
        photo(False), photo(True),                                                      # 52-53 camera
    ]


# What the animals do for fun. ------------------------------------------------

RED, YELLOW, ORANGE, BLUE = (226, 62, 72, 255), (255, 222, 90, 255), (255, 150, 50, 255), (92, 150, 240, 255)
BROWN, EARTH, BONE = (128, 80, 48, 255), (150, 108, 72, 255), (250, 244, 226, 255)
PINK, VIOLET, DUST = (250, 110, 170, 255), (150, 96, 210, 255), (214, 204, 190, 255)
INK = {"n": N, "r": RED, "y": YELLOW, "o": ORANGE, "b": BLUE, "w": WHITE, "g": GREEN, "l": PALE, "e": EARTH,
       "d": BROWN, "p": PINK, "v": VIOLET, "c": BONE, "s": SILVER, "z": Z, "t": DUST}

CARROT = """
.gg.g.gg.
..gggg...
..nggnn..
.noooyon.
.nooooon.
..nyoon..
..nooon..
...non...
...nyn...
....n....
"""

# Each animal's food, eaten from the top.
FOOD = {
    "Fox": """
...gg....
..nggnn..
.nrrnbbn.
nrwrrbwbn
nrrrrbbbn
.nrrnrrn.
..nrwrrn.
...nrrn..
....nn...
""", "Panda": """
.nnn..gg.
.nlnggg..
.nlgn....
.nnnn....
.nlgn.gg.
.nlgggg..
.nnnn....
.nlgn....
.nlgn....
.nnnn....
""", "Lion": """
...nnnn..
..nrrrrn.
.nrprrrrn
.nrrrrrrn
.nrrrrrn.
..nrrrn..
...ncn...
...ncn...
..nccccn.
..nnnnnn.
""", "Stormy": """
....n....
..nnnnn..
.nddeddn.
nddeddedn
nnnnnnnnn
.neyeeen.
.neyeeen.
..neeen..
...nnn...
""", "Ember": """
.....gg..
....gg...
..nngnn..
.nryrrrn.
.nryrrrn.
..nrrrn..
..nrrrn..
...nrn...
...nn....
""", "Rusty": """
...nnn...
.nnsssnn.
.nswsssn.
nnssnssnn
nssnynssn
nnssnssnn
.nsssssn.
.nnsssnn.
...nnn...
""", "Gizmo": """
...nnn...
.nneeenn.
.needeen.
neeeeeden
nedeeeeen
neeeedeen
.needeen.
.nneeenn.
...nnn...
""", "Tocky": """
..nn.nn..
.nggnggn.
nglgglgln
nggllgggn
nglgllggn
.ngglggn.
.nlgglgn.
..nlgln..
...nnn...
""", "Pockets": """
..nn.nn..
.nccnwcn.
nccwccccn
nwccccwcn
nnnnnnnnn
nrwrwrwrn
.nwrwrwn.
.nwrwrwn.
.nwrwrwn.
..nnnnn..
""", "Benny": """
..nnnnn..
.neeeeen.
neeeeeeen
nyyyyyyyn
nyrryyyn.
.nrryryn.
.nyyyrn..
..nyyn...
..nyn....
...n.....
""", "Clover": CARROT}
NOTE = """
..nnn
..n.n
..n.n
nnn.n
nn.nn
"""


def snack(bite):
    """Three frames: whole, half and nearly gone."""
    c = sit(0, "half" if bite == 0 else "glad", mouth=bite == 1, nod=1)
    rows = FOOD[A.name].split()
    left = rows[bite * 3:]
    c.art(25, 29 - len(left), "\n".join(left), INK)
    c.box((24, 25, 26, 27), A.paw)
    return c


def sparks(c, points, colour):
    for x, y in points:
        c.px(x, y, colour)
    return c


@pose
def ball(turn):
    """Curled up and rolling: a quarter turn per frame."""
    c = Canvas()
    c.oval((7, 7, 28, 28), A.fur)
    c.oval((9, 15, 21, 27), A.pale)
    A.coat(c, "ball")
    c.box((8, 21, 11, 24), A.paw); c.box((14, 25, 17, 28), A.paw); c.box((21, 24, 24, 27), A.paw)
    head(c, 12, 9, "shut")
    return rolled(c, turn)


def rolled(c, turn):
    c.head = None
    box = (3, 3, 33, 33)
    c.im.paste(c.im.crop(in_cell(box)).rotate(-90 * turn), in_cell(box)[:2])
    lowest = max(y for x, y in c.dots() if c.at(x, y)[3])
    return c.moved(0, H - 2 - lowest).outline()


def dizzy(i):
    c = sit(i % 2, "dizzy", nod=1 + i % 2, droop=True)
    for k in range(3):
        a = 2 * math.pi * (k / 3 + i / 6)
        x, y = round(24 + 9 * math.cos(a)), round(5 + 2 * math.sin(a))
        sparks(c, ((x, y), (x + 1, y), (x - 1, y), (x, y - 1), (x, y + 1)), YELLOW)
    return c


def dance(i):
    paws_up = lambda: arm(sit(1, "glad", tip=2).moved(-3), 31, 9)
    c = (paws_up(), stand(-1, "glad", -2, nod=-1), paws_up().mirrored(),
         stand(0, "glad", 2).mirrored())[i]
    x = 0 if i < 2 else 30
    return c.art(x, 2 + i % 2 * 2, NOTE, {"n": (VIOLET, PINK, BLUE, ORANGE)[i]})


def play(i):
    """Tossing a ball up and catching it."""
    height = (18, 9, 2, 9)[i]
    c = arm(sit(0, ("glad", "open", "up", "up")[i], nod=(1, 0, -1, 0)[i], tip=i % 2).moved(-3), 31, (22, 15, 17, 15)[i])
    x, y = 30, height
    c.oval((x, y, x + 5, y + 5), N); c.oval((x + 1, y + 1, x + 4, y + 4), RED); c.px(x + 1, y + 2, WHITE)
    return c


def butterfly(i):
    x, y = ((3, 6), (9, 2), (16, 1), (27, 0))[i]
    c = sit(1, "up", nod=1, tip=i % 2)
    if i < 2:
        c.mirrored()
        x = (2, 9)[i]
    wings = """
pp.pp
ppnpp
.pnp.
""" if i % 2 else """
.p.p.
..n..
.pnp.
"""
    return c.art(x, y, wings, INK)


def sneeze(i):
    if i == 0:
        return sit(1, "half", nod=-1, tip=1)
    if i == 1:
        return sit(2, "shut", nod=-2, tip=2, mouth=True)
    return sparks(sit(0, "shut", nod=3, tip=-2, mouth=True), ((33, 17), (35, 15), (34, 19), (35, 21), (32, 21), (33, 23)), Z)


@pose
def scratch(i):
    """A hind paw at the ear."""
    c = sit(0, "shut", nod=2, droop=True, tip=i)
    y = 14 + 2 * i
    c.box((11, y, 16, 24), N); c.box((12, y + 1, 15, 25), A.fur)
    c.box((12, y - 2, 18, y + 2), N); c.box((13, y - 1, 17, y + 1), A.paw)
    return c


def shake(i):
    """The whole coat, from side to side."""
    c = stand(0, "shut", (3, -3)[i], nod=(1, 0)[i]).moved((-1, 1)[i])
    return sparks(c, (((3, 5), (9, 8), (16, 5), (33, 4)), ((1, 8), (7, 4), (14, 8), (35, 7)))[i], Z)


def arm(c, x, y):
    """A front leg stretched out beside the face, with its paw at x, y."""
    c.d.line([(25, 21), (x + 1, y + 2)], fill=N, width=5)
    c.d.line([(25, 21), (x + 1, y + 2)], fill=A.sleeve or A.fur, width=3)
    c.box((x - 1, y - 1, x + 3, y + 3), N); c.box((x, y, x + 2, y + 2), A.hand or A.paw)
    return c


def wave(i):
    return arm(sit(1, "glad", tip=1 + i).moved(-3), (32, 30)[i], (9, 6)[i])


def crouch(i):
    """Low, with the rump up, ready to jump; it wiggles."""
    return stretch(2 if i else 1, "open").moved((0, 1)[i])


def leap(down):
    """In the air: up nose first, or down nose first."""
    c = in_the_air(lambda: stand(-2, "glad", 1, ((-3, 1), (3, 1), (-3, 1), (3, 1))))
    angle = -28 if down else 24
    c.show(c.im.rotate(angle, Image.NEAREST, center=in_cell((18, 17)))).head = None
    return c


# Tricks only one of them knows.

def chase(i):
    """After its own tail."""
    c = run(i)
    return c.mirrored() if i % 2 else c


def dig(i):
    c = stretch(1, "glad")
    c.oval((24, 26, 35, 31), EARTH)
    dirt = ((4, 20), (7, 14), (2, 12), (10, 10)), ((2, 24), (5, 17), (9, 12), (3, 8))
    for x, y in dirt[i]:
        c.box((x, y, x + 1, y + 1), BROWN)
    return c


def found(i):
    c = sit(i, "glad", nod=1, tip=1 + i)
    c.art(26, 20, FOOD[A.name], INK)
    return c


def snuggle(breath):
    """Curled up under its own fluffy tail."""
    c = sleep(breath, eye="shut")
    c.poly([(4, 25), (6, 29), (24, 29), (29, 26), (26, 22), (18, 25), (9, 23)], N)
    c.poly([(5, 25), (7, 28), (23, 28), (25, 24), (18, 26), (9, 24)], A.fur)
    c.poly([(23, 28), (28, 26), (26, 23), (24, 24)], A.pale)
    return c


def flop(i):
    """On its back, with its paws in the air."""
    c = Canvas()
    c.oval((5, 16, 24, 28), A.fur)
    c.oval((8, 16, 21, 25), A.pale)
    for x, k in ((7, 1 - i), (12, i), (18, 1 - i)):
        c.box((x, 13 - k, x + 3, 18), A.paw)
    head(c, 20, 17, ("glad", "shut")[i])
    return c.outline()


def startled(i):
    c = fall(i)
    for x in (30, 33):
        c.box((x, 0, x + 1, 4), RED); c.box((x, 6, x + 1, 6), RED)
    return c


def roar(i):
    if i == 0:
        return stand(1, "shut", 2, nod=-2).moved(-4)
    c = stand(-1, "shut", -2, nod=-1 + i % 2, mouth=True).moved(-4)
    x = 30 + i % 2
    c.d.arc((x - 8, 6, x, 24), -50, 50, fill=ORANGE)
    c.d.arc((x - 6, 3, x + 4, 27), -50, 50, fill=YELLOW)
    return c


def stalk(i):
    """Very low and very slow."""
    lift = ((0, 1), (0, 0), (0, 0), (0, 1)) if i else ((0, 0), (0, 1), (0, 1), (0, 0))
    return stand(3, "half", 1 + i, lift, nod=2)


def king(i):
    c = sleep(i, eye=("half", "shut")[i], nod=-3)
    x, y = c.head
    c.art(x + 3, y - 6, """
n..n..nn
yn.yn.yn
yynyynyn
yryyryyn
nnnnnnnn
""", INK)
    return c


BOLT = """
..yy
.yy.
yyyy
..yy
.yy.
.y..
"""


def spark(i):
    """The tail lets go of its light."""
    c = sit(1, ("shut", "wide", "glad", "wide")[i], tip=(0, 2, 2, 1)[i])
    if i:
        for x, y in (((1, 0), (13, 4)), ((9, 0), (0, 5)), ((13, 0), (4, 1)))[i - 1]:
            c.art(x, y, BOLT, INK)
        sparks(c, (((0, 9), (14, 12)), ((13, 11), (6, 6)), ((0, 11), (11, 7)))[i - 1], WHITE)
    return c


def bury(i):
    c = stretch(1, "half" if i else "glad")
    c.oval((25, 25 + i, 35, 31), EARTH)
    if not i:
        c.art(27, 18, FOOD[A.name], INK)
    return c


def forgot(i):
    c = sit(0, "open", tip=i)
    if i:
        c.mirrored()
    return c.art(1 if not i else 29, 3, """
.vvv.
v...v
...v.
..v..
.....
..v..
""", INK)


def zoom(i):
    c = run(i)
    return sparks(c, (((0, 14), (2, 24), (5, 27)), ((1, 26), (4, 12), (0, 20)), ((3, 27), (0, 23), (2, 11)), ((0, 27), (5, 25), (1, 17)))[i], YELLOW)


def flame(i):
    c = sit(1, ("shut", "glad", "glad", "half")[i], nod=(-1, 0, 0, 0)[i], mouth=i > 0, tip=i % 2).moved(-5)
    if i in (1, 2):
        n = 3 if i == 1 else 4
        c.poly([(25, 16), (30 + n - 2, 12), (32 + n - 1, 16), (30 + n, 20)], RED)
        c.poly([(25, 16), (29 + n - 2, 14), (30 + n - 1, 16), (29 + n - 1, 18)], ORANGE)
        c.poly([(26, 16), (30, 15), (31, 16), (30, 17)], YELLOW)
    if i == 3:
        c.oval((28, 12, 31, 15), DUST); c.oval((31, 8, 33, 10), DUST)
    return c


def flutter(i):
    A.wings_up = (3, -4)[i]
    c = stand((-3, -2)[i], "glad", (1, -1)[i], ((-1, 2), (1, 2), (-1, 2), (1, 2)))
    A.wings_up = 0
    return c


def smoke(i):
    c = sit(i % 2, ("wide", "half", "up")[i], mouth=i == 0, tip=i)
    if i:
        r = 2 + i
        c.d.ellipse((32 - r, 9 - 4 * i, 32 + r, 9 - 4 * i + 2 * r - 1), outline=DUST, width=1)
    return c


def treasure(i):
    c = sleep(i, eye=("half", "shut")[i])
    for x, y in ((0, 26), (4, 25), (9, 27), (14, 26), (20, 27), (30, 26), (26, 28)):
        c.oval((x, y, x + 5, y + 3), N); c.box((x + 1, y + 1, x + 4, y + 2), YELLOW)
    c.px((3, 27)[i], (27, 24)[i], WHITE); c.px((22, 11)[i], 26, WHITE)
    return c


def springs(i):
    """Its legs are springs."""
    up = (0, 4, 7, 4)[i]
    c = stand(0, "glad", 0, nod=0).moved(0, -up)
    c.box((-SIDE, 29 - up, W + SIDE, H), CLEAR)
    for x in (10, 13, 20, 23):
        for y in range(29 - up, 29):
            c.box((x + y % 2, y, x + 1 + y % 2, y), SILVER if y % 2 else A.shade)
    if up:
        for x in (10, 20):
            c.box((x - 1, 28, x + 6, 28), N)
    return c


def scan(i):
    """A beam from its eyes looks over the floor."""
    c = stand(0, "half", nod=1).moved(-5)
    x = (24, 27, 30)[i]
    c.glaze("polygon", [(26, 14), (x, 28), (x + 5, 28)], (140, 236, 120, 130))
    return c


def bubbles(i):
    c = sit(0, ("glad", "up", "up")[i], tip=i % 2)
    for x, y, r in (((27, 1, 2),), ((29, 0, 3), (19, 0, 1)), ((31, 1, 3), (13, 2, 2), (8, 7, 1)))[i]:
        c.d.ellipse((x - r, y, x + r, y + 2 * r), outline=Z)
        c.px(x - 1, y + 1, WHITE)
    return c


def reboot(i):
    """Off, then its eyes fill up like a loading bar."""
    c = sit(0, "shut", nod=(3, 1, 0)[i], droop=i == 0)
    x, y = c.head
    if i == 0:
        c.box((x + 6, y - 5, x + 8, y - 3), A.shade)
        return c
    c.box((x + 2, y + 3, x + 12, y + 6), N)
    c.box((x + 3, y + 4, x + (6, 11)[i - 1], y + 5), A.bulb)
    return c


# Gizmo's gadgets

def gadget(i):
    """Reaches for its belt, then: an umbrella, a hand fan, a jetpack."""
    if i == 0:
        c = sit(0, "half", nod=2, tip=1)
        c.box((20, 22, 24, 25), N); c.box((21, 23, 23, 24), A.hand)
        return sparks(c, ((26, 20), (28, 23), (27, 17)), YELLOW)
    if i == 1:
        c = arm(sit(1, "glad", nod=1, tip=2).moved(-6, 1), 26, 12)
        c.d.line([(27, 13), (27, 5)], fill=N)
        c.d.pieslice((18, 0, 35, 15), 180, 360, fill=RED, outline=N)
        c.d.pieslice((23, 0, 31, 15), 180, 360, fill=PALE_GOLD, outline=N)
        return c
    if i in (2, 3):
        c = arm(sit(0, "shut", tip=2).moved(-6), 27, 15)
        c.box((28, 14, 29, 18), STRAP)
        c.d.ellipse((24, 5, 34, 14), fill=SILVER, outline=N)
        for a in range(3):
            turn = math.pi * (a / 1.5 + i / 3)
            c.d.line([(29, 10), (round(29 + 3 * math.cos(turn)), round(10 + 3 * math.sin(turn)))], fill=BLUE, width=2)
        return sparks(c, ((22, 7 + i), (20, 11 - i), (23, 3)), Z)
    c = stand(0, "glad", 1, ((-1, 1), (1, 1))).moved(0, (-3, -4)[i - 4])
    y = (10, 9)[i - 4]
    c.box((3, y, 9, y + 9), N); c.box((4, y + 1, 8, y + 8), SILVER); c.box((4, y + 3, 8, y + 4), RED)
    n = (3, 5)[i - 4]
    c.poly([(4, y + 10), (8, y + 10), (6, y + 11 + n)], ORANGE); c.box((5, y + 10, 7, y + 10 + n // 2), YELLOW)
    return c


def repair(i):
    """Turns a nut with a big spanner."""
    c = arm(sit(i % 2, ("half", "glad")[i], nod=2).moved(-6), 25, (15, 18)[i])
    x, y = 28, 23
    c.d.line([(27, (16, 19)[i]), (x + 2, y)], fill=N, width=4); c.d.line([(27, (16, 19)[i]), (x + 2, y)], fill=SILVER, width=2)
    c.oval((x - 1, y - 1, x + 6, y + 6), N); c.oval((x, y, x + 5, y + 5), A.brass); c.box((x + 2, y + 2, x + 3, y + 3), N)
    return sparks(c, ((34, 19), (32, 17), (35, 22)) if i else (), YELLOW)


def nap_standing(i):
    c = stand(i, "shut", 1 + i, nod=1)
    x, y = 31 + i, 5 - 3 * i
    for dx, dy in ((0, 0), (1, 0), (2, 0), (1, 1), (0, 2), (1, 2), (2, 2)):
        c.px(x + dx, y + dy, Z)
    return c


# Tocky's time

def faded(c, share):
    """Fewer and fewer of its dots, with the clock's sparkle in their place."""
    for x, y in c.dots():
        if (x * 7 + y * 11) % 10 >= share:
            c.px(x, y, CLEAR)
    return c


TWINKLE = """
..y..
..y..
yywyy
..y..
..y..
"""


def time_hop(i):
    """Its clock races, and it is gone."""
    A.hands = i * 3
    c = sit(i % 2, "glad" if i < 3 else "shut", tip=1)
    A.hands = 0
    if i < 3:
        return sparks(c, ((2, 9), (22, 1), (31, 10)) if i % 2 else ((1, 13), (27, 1), (33, 7)), YELLOW)
    c = faded(c, (7, 3, 0)[i - 3])
    c.head = None
    c.art((4, 20, 14)[i - 3], (6, 14, 16)[i - 3], TWINKLE, INK)
    if i < 5:
        c.art((24, 8)[i - 3], (4, 20)[i - 3], TWINKLE, INK)
    return c


def time_back(i):
    if i < 2:
        return time_hop(5 - i)
    return c_with_stars(stand(-1, "wide", -1, mouth=True))


def c_with_stars(c): return sparks(c, ((3, 4), (10, 1), (15, 4), (34, 5)), YELLOW)


def in_shell(i):
    """Gone inside: only the shell, then a pair of eyes, then half a head."""
    c = Canvas()
    if i == 2:
        head(c, 19, 14, "wide")
        c.head = None
    c.oval((5, 23, 27, 28), A.pale)
    A.clock(c, 16, 18, 10)
    c.outline()
    if i == 1:
        c.box((21, 23, 29, 27), N)
        for x in (23, 26):
            c.box((x, 24, x + 1, 26), WHITE); c.px(x + 1, 25, N)
    return c


def slowly(i):
    A.hands = i
    c = stand(1, "half", nod=1, legs=(((0, 0), (1, 1), (1, 1), (0, 0)), ((-1, 1), (0, 0), (0, 0), (-1, 1)))[i])
    A.hands = 0
    return c


def alarm(i):
    A.hands = 6
    c = sit(1, "wide", nod=-1, mouth=True, tip=i).moved((-1, 1)[i])
    A.hands = 0
    for x0, x1, y in ((13, 11, 1), (12, 10, 4), (33, 35, 1), (33, 35, 5)):
        c.d.line([(x0 + (1, -1)[i], y), (x1 + (1, -1)[i], y - 1)], fill=YELLOW)
    return c


# Pockets' magic

DUCK = """
..nnn..
.nyynn.
.nyyyoo
nnyynn.
nyyyyyn
nyyyyyn
.nnnnn.
"""
FLOWERS = """
.pp.vv.yy
pywpvyvyo
.pp.vv.yy
..g..g.g.
..gg.ggg.
...gggg..
...rrrr..
....rr...
"""
FISH = """
...nnnn..n
..nbbbbnnb
.nbnbbbbbb
.nbbbbbbbb
..nbbbbnnb
...nnnn..n
"""


def from_cape(i):
    """A swish of the cape, then a duck, flowers, a fish."""
    A.cape_up = (4, 1)[i > 0]
    c = sit(1, ("shut", "wide", "glad", "wide")[i], tip=i % 2, nod=-1 if i else 1).moved(-5)
    A.cape_up = 0
    if i == 0:
        return sparks(c, ((26, 5), (30, 9), (28, 14), (33, 4), (32, 18)), YELLOW)
    c = arm(c, 26, 16)
    c.art(26, (9, 8, 9)[i - 1], (DUCK, FLOWERS, FISH)[i - 1], INK)
    return sparks(c, ((25, 5), (34, 4), (32, 22)), YELLOW)


def cards(i):
    """Holds a fan of cards, and turns one round."""
    c = arm(sit(i % 2, ("half", "glad", "glad")[i], tip=i).moved(-6), 25, 17)
    for k in range(3 if i < 2 else 1):
        x, y = 24 + 3 * k, 9 + (2, 0, 2)[k] - (3 if i == 1 and k == 1 else 0) - (2 if i == 2 else 0)
        if i == 2:
            x = 26
        c.box((x, y, x + 6, y + 9), N)
        front = i == 2 or i == 1 and k == 1
        c.box((x + 1, y + 1, x + 5, y + 8), WHITE if front else A.cape)
        if front:
            c.art(x + 1, y + 2, "r.r.r\nrrrrr\n.rrr.\n..r..".replace("r.r.r", ".r.r."), INK)
        else:
            c.box((x + 3, y + 4, x + 3, y + 5), A.gold)
    return c


def puff(i):
    """A cloud of smoke, with nobody behind it."""
    c = sit(1, "glad", tip=1) if i == 0 else Canvas()
    if i == 2:
        head(c, 11, 12, "wide")
        c.outline()
    size = (1, 3, 1)[i]
    for x, y, r in ((6, 25, 4), (13, 23, 5), (21, 24, 5), (28, 25, 4)):
        c.oval((x - r, y - r - size, x + r, 28), N)
    for x, y, r in ((6, 25, 4), (13, 23, 5), (21, 24, 5), (28, 25, 4)):
        c.oval((x - r + 1, y - r - size + 1, x + r - 1, 27), DUST)
        c.oval((x - r + 2, y - r - size + 2, x, y - size), WHITE)
    if i == 1:
        for x, y, r in ((11, 12, 4), (19, 10, 5), (25, 15, 3)):
            c.oval((x - r, y - r, x + r, y + r), DUST); c.oval((x - r + 1, y - r + 1, x, y), WHITE)
    return sparks(c, ((3, 9), (31, 7), (16, 2)), YELLOW)


def juggle(i):
    c = arm(sit(i % 2, "up", nod=-1 + i % 2, tip=i % 2).moved(-6), 26, (17, 15)[i % 2])
    for k, colour in enumerate((RED, YELLOW, BLUE)):
        a = math.pi * (k / 3 + i / 12) * 2
        x, y = round(27 + 6 * math.cos(a)), round(8 + 6 * math.sin(a))
        c.oval((x - 2, y - 2, x + 2, y + 2), N); c.box((x - 1, y - 1, x + 1, y + 1), colour)
    return c


# Benny's adventures

def skate(i):
    c = stand((0, -1, 0, 1)[i], "glad", (2, 3, 2, 1)[i], ((-3, 0), (2, 0), (2, 0), (-3, 0))).moved(0, -4)
    c.box((12, 24, 32, 26), N); c.box((13, 25, 31, 25), RED); c.px(11, 23, N); c.px(33, 23, N)
    for x in (15, 27):
        c.oval((x, 26, x + 3, 29), N); c.px(x + 1 + i % 2, 27 + i // 2, WHITE)
    for y, x in ((9, 1), (16, 0), (22, 3)):
        c.d.line([(x + i, y), (x + 3 + i, y)], fill=WHITE)
    return c


def guitar(i):
    c = sit(0, ("glad", "shut")[i], nod=1 + i, tip=i).moved(-3)
    c.d.line([(22, 22), (34, 15)], fill=N, width=4); c.d.line([(22, 22), (33, 16)], fill=EARTH, width=2)
    c.box((32, 12, 35, 15), N); c.box((33, 13, 34, 14), BROWN)
    c.oval((12, 18, 21, 27), N); c.oval((17, 18, 24, 25), N)
    c.oval((13, 19, 20, 26), ORANGE); c.oval((18, 19, 23, 24), ORANGE); c.oval((16, 21, 19, 24), N)
    c.box((18, 20 + 2 * i, 20, 22 + 2 * i), A.hand); c.box((27, 18, 29, 20), A.hand)
    return c.art((29, 31)[i], (4, 1)[i], NOTE, {"n": (VIOLET, PINK)[i]})


PLANE = """
nn......
nwnnn...
.nwwwnnn
..nzzwwn
...nnnnn
"""


def paper_plane(i):
    """Aims, throws, and watches it go."""
    c = arm(sit(i % 2, ("half", "glad", "up", "up")[i], nod=-(i > 1), tip=i % 2).moved(-7), (17, 26, 25, 25)[i], (6, 9, 13, 13)[i])
    x, y = ((14, 1), (28, 5), (27, 0), (0, 0))[i]
    if i < 3:
        c.art(x, y, PLANE, INK)
    if i in (1, 2):
        for k in range(3):
            c.px(x - 2 - 2 * k, y + 5 + k, WHITE)
    return c


def chai(i):
    """Holds a hot cup, and drinks."""
    c = sit(i % 2, ("open", "glad", "shut")[i], nod=1).moved(-3)
    x, y = 24, (17, 17, 13)[i]
    c.box((x, y, x + 6, y + 6), N); c.box((x + 1, y + 1, x + 5, y + 5), (244, 240, 232, 255)); c.box((x + 1, y + 1, x + 5, y + 1), EARTH)
    c.box((x + 7, y + 2, x + 8, y + 4), N); c.px(x + 7, y + 3, CLEAR)
    c.box((x - 1, y + 3, x + 1, y + 5), A.hand)
    for k in range(3) if i < 2 else ():
        c.px(x + 2 + (k + i) % 2, y - 2 - 2 * k, WHITE); c.px(x + 5 - (k + i) % 2, y - 3 - 2 * k, WHITE)
    return c


# More of everyday life, for everyone.

def holding(i, eye="glad", y=16, **options):
    """Sits a little to the left, with one arm out for whatever it holds at 26, y."""
    return arm(sit(i % 2, eye, tip=i % 2, **options).moved(-6), 25, y)


def book(i):
    """Reads, turns a page, and is surprised."""
    c = sit(i % 2, ("half", "half", "wide")[i], nod=(2, 2, 0)[i], tip=i % 2).moved(-5)
    c.poly([(20, 20), (27, 22), (34, 20), (34, 27), (27, 29), (20, 27)], N)
    c.poly([(21, 21), (26, 23), (26, 27), (21, 26)], WHITE); c.poly([(33, 21), (28, 23), (28, 27), (33, 26)], WHITE)
    for y in (23, 25):
        c.d.line([(22, y), (25, y + 1)], fill=SILVER); c.d.line([(29, y + 1), (32, y)], fill=SILVER)
    if i == 1:
        c.poly([(27, 22), (28, 16), (32, 17), (30, 23)], N); c.poly([(28, 21), (29, 17), (31, 18), (29, 22)], WHITE)
    c.box((26, 21, 28, 21), RED)
    return c


def coding(i):
    """Types on a small laptop, line after line, until it works."""
    c = sit(i % 2, ("half", "open", "half", "glad")[i], nod=(2, 1, 2, 0)[i], tip=i % 2).moved(-6)
    c.poly([(20, 25), (32, 25), (34, 28), (20, 28)], N); c.d.line([(21, 26), (32, 26)], fill=SILVER)
    for x in range(21, 32, 2):
        c.px(x, 27, STRAP)
    # The screen leans back, half turned to whoever looks on.
    c.poly([(30, 25), (32, 12), (41, 12), (39, 25)], N); c.poly([(32, 24), (33, 13), (40, 13), (38, 24)], (38, 44, 72, 255))
    lines = ((34, 4, GREEN), (35, 3, YELLOW), (34, 3, PINK), (34, 4, Z))
    for k, (x, long, colour) in enumerate(lines[:i + 2]):
        c.box((x - k // 3, 15 + 2 * k, x - k // 3 + long - 1, 15 + 2 * k), colour)
    for x, y in ((22, 24 - i % 2), (27, 23 + i % 2)):
        c.box((x - 1, y - 1, x + 3, y + 2), N); c.box((x, y, x + 2, y + 1), A.hand or A.paw)
    return sparks(c, ((29, 9), (36, 8), (41, 9), (32, 6)), YELLOW) if i == 3 else c


def gum(i):
    """A pink bubble that grows, and bursts."""
    c = sit(i % 2, ("half", "half", "up", "wide", "glad")[i], nod=-(i == 2), tip=i % 2).moved(-5)
    x, y = c.head[0] + 13, c.head[1] + 8
    if i < 3:
        r = (2, 4, 6)[i]
        c.oval((x - 1, y - r, x + 2 * r - 1, y + r), N); c.oval((x, y - r + 1, x + 2 * r - 2, y + r - 1), PINK)
        c.box((x + r - 1, y - r + 2, x + r, y - r + 2), WHITE)
    elif i == 3:
        sparks(c, ((x + 2, y - 6), (x + 7, y - 4), (x + 10, y), (x + 7, y + 5), (x + 1, y + 6), (x + 5, y - 1), (x + 4, y + 2)), PINK)
    else:
        c.box((x - 5, y - 1, x - 1, y), PINK); c.px(x - 7, y - 3, PINK)
    return c


def kite(i):
    """Holds on to a kite in the wind."""
    c = holding(i, "up", 14, nod=-1)
    x, y = ((31, -4), (33, -3), (32, -5), (30, -3))[i]
    c.d.line([(27, 14), (30, 9), (x, y + 6)], fill=WHITE)
    c.poly([(x, y - 1), (x + 5, y + 3), (x, y + 9), (x - 5, y + 3)], N)
    for corner, colour in (((x - 4, y + 3), RED), ((x + 4, y + 3), YELLOW)):
        c.poly([(x, y), (x, y + 3), corner], colour)
        c.poly([(x, y + 7), (x, y + 3), corner], BLUE if colour == RED else GREEN)
    sway = (0, 1, 0, -1)[i]
    for k in range(3):
        c.px(x + sway * (k % 2), y + 10 + 2 * k, (RED, YELLOW, BLUE)[k])
    return c


def garden(i):
    """Waters a pot, until a flower opens."""
    c = holding(i, "half" if i < 3 else "glad", 12, nod=1 if i < 3 else 0)
    c.box((28, 25, 34, 28), N); c.box((29, 25, 33, 27), (206, 112, 70, 255)); c.box((28, 24, 34, 24), N)
    tall = (0, 3, 6, 8)[i]
    if tall:
        c.box((31, 24 - tall, 31, 24), GREEN)
    if i > 0:
        c.px(30, 23 - tall // 2, GREEN); c.px(32, 22 - tall // 2, GREEN)
    if i == 2:
        c.box((30, 16, 32, 18), PINK)
    if i == 3:
        for dx, dy in ((-2, 0), (2, 0), (0, -2), (0, 2)):
            c.box((30 + dx, 15 + dy, 32 + dx, 17 + dy), PINK)
        c.box((30, 15, 32, 17), YELLOW)
        return sparks(c, ((25, 8), (36, 9), (37, 20)), YELLOW)
    c.box((24, 7, 30, 12), N); c.box((25, 8, 29, 11), BLUE); c.d.line([(30, 9), (33, 7)], fill=N)
    return sparks(c, ((33, 10 + i), (34, 13 + i), (32, 15 + i)), Z)


def stargaze(i):
    """Looks at the stars through a telescope."""
    c = sit(i % 2, ("half", "half", "wide")[i], nod=-1, tip=i % 2).moved(-6)
    x, y = c.head[0] + 12, c.head[1] + 4
    c.d.line([(x + 5, y + 2), (x + 2, 28)], fill=N); c.d.line([(x + 5, y + 2), (x + 9, 28)], fill=N)
    c.d.line([(x + 1, y + 2), (x + 11, y - 4)], fill=N, width=5); c.d.line([(x + 2, y + 2), (x + 10, y - 3)], fill=(222, 172, 74, 255), width=3)
    c.box((x + 10, y - 5, x + 12, y - 1), N); c.box((x + 11, y - 4, x + 11, y - 2), Z)
    stars = ((2, 3), (11, 0), (24, -4), (36, 12)), ((4, 8), (14, -3), (30, -5), (38, 9)), ((2, 3), (14, -3), (24, -4), (38, 9))
    sparks(c, stars[i], YELLOW)
    if i == 2:
        c.d.line([(-3, -3), (3, 0)], fill=PALE_GOLD); c.px(4, 1, WHITE)
    return c


def cheer(i):
    """Both arms up, in a shower of paper."""
    c = (wave(0), in_the_air(lambda: wave(1)).moved(0, -2).mirrored())[i]
    bits = ((1, 1, RED), (6, -3, YELLOW), (12, 2, BLUE), (3, 12, GREEN), (35, 0, PINK), (38, 11, YELLOW), (28, -4, GREEN), (9, 7, PINK), (37, 20, BLUE))
    for x, y, colour in bits:
        c.box((x, y + 3 * i, x + 1, y + 3 * i + i % 2), colour)
    return c


# What the season brings.

SNOW, SHADOW, WOOD = (250, 252, 255, 255), (196, 214, 238, 255), (222, 172, 74, 255)
WATER, SICK = (120, 184, 250, 255), (150, 196, 74, 255)


def snowfall(c, i, count=7):
    """Flakes that sink from cell to cell, over snow on the ground."""
    for k in range(count):
        c.px(-4 + 6 * k + (i + k) % 2, -4 + (k * 7 + 3 * i) % 26, SNOW)
    return c


def drift(c, x0, x1):
    c.box((x0, 27, x1, 28), SNOW); c.d.line([(x0 + 1, 26), (x1 - 2, 26)], fill=SNOW); c.d.line([(x0, 28), (x1, 28)], fill=SHADOW)
    return c


def sphere(c, x, y, size, colour=SNOW, shade=SHADOW):
    c.oval((x, y, x + size, y + size), N); c.oval((x + 1, y + 1, x + size - 1, y + size - 1), colour)
    c.d.arc((x + 1, y + 1, x + size - 1, y + size - 1), 10, 110, fill=shade)


def snowball(i):
    """Packs one, throws it, and it bursts."""
    c = drift(holding(i, ("half", "open", "glad", "glad")[i], (20, 5, 15, 12)[i], nod=(2, 0, 0, 0)[i]), 27, 39)
    if i < 2:
        sphere(c, 25, (16, 1)[i], 6)
    elif i == 2:
        sphere(c, 34, 7, 6); c.d.line([(29, 9), (32, 9)], fill=SHADOW); c.d.line([(30, 12), (32, 12)], fill=SHADOW)
    else:
        sparks(c, ((38, 6), (40, 9), (37, 11), (39, 13), (34, 8), (35, 5), (40, 4), (36, 14)), SNOW)
    return snowfall(c, i)


def snowman(i):
    """Grows from cell to cell, until it has a hat and a carrot."""
    c = holding(i, ("half", "open", "glad", "glad")[i], (18, 13, 9, 6)[i])
    sphere(c, 27, 17, 11)
    if i:
        sphere(c, 29, 10, 8)
    if i > 1:
        sphere(c, 30, 4, 7)
        c.px(32, 7, N); c.px(35, 7, N); c.box((34, 8, 37, 8), ORANGE)
        c.box((30, 11, 36, 12), RED); c.px(33, 14, N); c.px(33, 20, N); c.px(33, 23, N)
        c.box((29, 4, 38, 4), N); c.box((31, 0, 36, 4), N); c.box((31, 3, 36, 3), RED)
    return snowfall(drift(c, 26, 40), i)


def shiver(i):
    """Teeth chattering, with its breath in the cold air."""
    c = sit(0, "shut", (0, 1)[i], nod=2 + i, droop=True).moved((-1, 0)[i])
    x, y = c.head
    c.box((x + 5, y + 9, x + 10, y + 10), WHITE); c.d.line([(x + 6 + i, y + 9), (x + 6 + i, y + 10)], fill=N); c.d.line([(x + 9 - i, y + 9), (x + 9 - i, y + 10)], fill=N)
    c.px(x + 2, y + 8, WATER); c.px(x + 12, y + 8, WATER)
    puff = ((34, 15), (35, 14), (36, 15), (37, 16)) if i else ((34, 16), (36, 14), (38, 13), (37, 15), (39, 15))
    sparks(c, puff, SILVER)
    return sparks(c, ((3, 10 + i), (4, 14 - i), (36, 21 + i), (38, 24 - i)), Z)


def cocoa(i):
    """A mug that steams, a sip, and a warm belly."""
    c = holding(i, ("half", "shut", "glad")[i], (18, 13, 18)[i], nod=(1, 0, 0)[i])
    x, y = (27, 15) if i != 1 else (26, 10)
    c.box((x, y, x + 7, y + 8), N); c.box((x + 1, y + 1, x + 6, y + 7), RED); c.box((x + 1, y + 1, x + 6, y + 1), BROWN)
    c.box((x + 1, y + 4, x + 6, y + 4), WHITE); c.d.line([(x + 8, y + 2), (x + 9, y + 3), (x + 9, y + 5), (x + 8, y + 6)], fill=N)
    if i != 1:
        for k, dx in enumerate((1, 4, 6)):
            sparks(c, ((x + dx, y - 2 - (k + i) % 2), (x + dx + 1, y - 4 - (k + i) % 2), (x + dx, y - 6)), WHITE)
    if i == 2:
        sparks(c, ((25, 5), (24, 4), (26, 4), (24, 5), (26, 5), (25, 6)), PINK)
    return c


def sweat(i):
    """Tongue out in the heat, and a wipe over the forehead."""
    c = sit(i % 2, ("half", "half", "shut")[i], -1, nod=2 + i % 2, droop=True, mouth=True)
    x, y = c.head
    c.box((x + 7, y + 10, x + 9, y + 12), N); c.box((x + 7, y + 10, x + 8, y + 11 + i % 2), P)
    if i == 2:
        arm(c, x + 10, y - 1)
    c.glaze("ellipse", (x + 1, y + 6, x + 4, y + 9), (255, 90, 70, 110)); c.glaze("ellipse", (x + 10, y + 6, x + 13, y + 9), (255, 90, 70, 110))
    for k, (dx, dy) in enumerate(((-3, 0), (16, -1), (18, 5), (-5, 6))):
        dy += 2 * ((i + k) % 3)
        c.box((x + dx, y + dy, x + dx + 1, y + dy + 1), WATER); c.px(x + dx, y + dy - 1, WATER)
    return c


def fan(i):
    """Cools its face in front of a small fan."""
    c = sit(1, "glad", i % 2, nod=-1).moved(-6)
    c.box((32, 20, 34, 27), N); c.box((28, 27, 38, 28), N); c.box((29, 27, 37, 27), BLUE)
    c.oval((26, 6, 40, 20), N); c.oval((27, 7, 39, 19), (214, 232, 250, 255))
    for k in range(3):
        a = 2 * math.pi * (k / 3 + i / 9)
        x, y = 33 + 4 * math.cos(a), 13 + 4 * math.sin(a)
        c.d.line([(33, 13), (round(x), round(y))], fill=BLUE, width=3)
    c.box((32, 12, 34, 14), YELLOW)
    for y in (9, 13, 17):
        c.d.line([(22 + (i + y) % 3, y), (24 + (i + y) % 3, y)], fill=WHITE)
    return c


def ice_cream(i):
    """A lick, another one, and it goes to the head."""
    c = holding(i, ("open", "shut", "wide")[i], 17, nod=(0, 1, 0)[i])
    c.poly([(25, 13), (33, 13), (29, 22)], N); c.poly([(27, 14), (31, 14), (29, 20)], WOOD)
    for x, y, colour in ((25, 7, PINK), (28, 4 + 2 * (i > 0), BONE))[:3 - (i == 2)][: 2 if i < 2 else 1]:
        sphere(c, x, y, 7, colour, (220, 150, 150, 255) if colour == PINK else DUST)
    if i == 1:
        c.px(24, 11, P); c.px(25, 11, P)
    if i == 2:
        x, y = c.head
        sparks(c, ((x + 2, y - 5), (x + 3, y - 4), (x + 7, y - 6), (x + 7, y - 5), (x + 12, y - 5), (x + 11, y - 4)), Z)
    return c


def puddle(i):
    """Jumps in with all four, and it splashes."""
    c = (stand(1, "glad"), in_the_air(lambda: stand(-1, "glad", -1, ((-2, 2), (2, 2), (-2, 2), (2, 2)))).moved(0, -4), stand(1, "shut", 1), stand(0, "glad", -1))[i]
    c.box((2, 28, 35, 28), WATER)
    c.d.line([(5, 28), (9, 28)], fill=WHITE); c.d.line([(25, 28), (28, 28)], fill=WHITE)
    drops = (), (), ((0, 22), (3, 17), (-3, 25), (6, 13), (35, 21), (38, 17), (36, 25), (33, 12), (40, 23)), ((-3, 20), (1, 13), (38, 22), (36, 14))
    for x, y in drops[i]:
        c.box((x, y, x + 1, y + 1), WATER); c.px(x, y - 1, WHITE)
    return c


def boat(i):
    """A paper boat sets sail on the rain water."""
    c = holding(i, ("half", "open", "glad", "glad")[i], (20, 21, 14, 10)[i], nod=(2, 2, 1, 0)[i])
    c.box((22, 27, 41, 28), WATER); c.d.line([(24 + i, 27), (27 + i, 27)], fill=WHITE); c.d.line([(35 - i, 28), (38 - i, 28)], fill=WHITE)
    x, y = (26, 27, 29, 31)[i], (21, 22, 21, 22)[i]
    c.poly([(x, y), (x + 9, y), (x + 7, y + 4), (x + 2, y + 4)], N); c.poly([(x + 2, y + 1), (x + 7, y + 1), (x + 6, y + 3), (x + 3, y + 3)], WHITE)
    c.poly([(x + 5, y - 6), (x + 1, y), (x + 8, y)], N); c.poly([(x + 5, y - 4), (x + 3, y - 1), (x + 6, y - 1)], RED)
    for k in range(5):
        c.d.line([(-3 + 9 * k, -4 + (k + i) % 3 * 3), (-4 + 9 * k, -2 + (k + i) % 3 * 3)], fill=WATER)
    return c


def falling_leaf(i):
    """Watches a leaf come down, right onto its head."""
    c = sit(i % 2, ("up", "up", "up", "glad")[i], i % 2, nod=(-1, -1, 0, 1)[i])
    x, y = ((4, -4), (30, -2), (12, 0), (c.head[0] + 4, c.head[1] - 4))[i]
    leaf = ("..oo.\n.oror\norro.\n.do..", ".oo..\noroo.\n.orro\n..od.")[i % 2]
    c.art(x, y, leaf, INK)
    for px, py, colour in ((1, 27, RED), (4, 28, YELLOW), (33, 27, ORANGE), (36, 28, RED), (30, 28, YELLOW)):
        c.box((px, py, px + 1, py), colour)
    return c


# For the festivals.

def present(i):
    """Shakes it, listens, and a star comes out."""
    c = holding(i, ("open", "wide", "glad")[i], (20, 19, 12)[i])
    y = (17, 15, 17)[i]
    c.box((27, y, 38, y + 11), N); c.box((28, y + 1, 37, y + 10), GREEN); c.box((32, y, 33, y + 10), RED); c.box((28, y + 5, 37, y + 6), RED)
    if i < 2:
        c.box((29, y - 2, 31, y - 1), RED); c.box((34, y - 2, 36, y - 1), RED); c.box((32, y - 1, 33, y - 1), YELLOW)
        return c if i == 0 else sparks(c, ((25, 14), (24, 18), (40, 14), (41, 18)), WHITE)
    c.box((26, 15, 39, 17), N); c.box((27, 16, 38, 16), BROWN)
    c.poly([(33, 2), (35, 6), (39, 7), (36, 10), (37, 14), (33, 12), (29, 14), (30, 10), (27, 7), (31, 6)], N)
    c.poly([(33, 4), (34, 7), (37, 8), (35, 10), (35, 12), (33, 11), (31, 12), (31, 10), (29, 8), (32, 7)], YELLOW)
    return sparks(c, ((25, 3), (40, 3), (41, 11), (24, 9)), PALE_GOLD)


def sparkler(i):
    """Holds a stick that rains light."""
    c = holding(i, "glad", 15)
    c.d.line([(27, 15), (33, 6)], fill=SILVER)
    for k in range(10):
        a, far = 2 * math.pi * (k + i / 3) / 10, 3 + (k + i) % 3 * 2
        sparks(c, ((round(33 + far * math.cos(a)), round(5 + far * math.sin(a))),), (YELLOW, WHITE, ORANGE)[(k + i) % 3])
    c.box((32, 4, 34, 6), WHITE)
    return sparks(c, ((31 + i, 17), (35, 19 + i), (38 - i, 15 + i)), YELLOW)


def powder(i):
    """Throws colours into the air."""
    c = holding(i, ("open", "glad", "glad")[i], (19, 6, 9)[i])
    if i == 0:
        c.oval((25, 14, 35, 22), N); c.oval((26, 15, 34, 21), WOOD); c.oval((26, 13, 34, 17), PINK)
        return c
    for k in range(30 if i == 1 else 40):
        a, far = k * 2.4, (2 + k / 5, 3 + k / 4.2)[i - 1]
        x, y = round((32, 27)[i - 1] + far * 1.1 * math.cos(a)), round((4, 5)[i - 1] + far * math.sin(a) * 0.8)
        if -6 < x < 40 and -6 < y < 28:
            c.box((x, y, x + 1, y + (k % 3 == 0)), (PINK, YELLOW, GREEN, BLUE, VIOLET)[k % 5])
    return c


def flag(i):
    """Waves a small flag in three colours."""
    c = holding(i, "glad", 14)
    c.d.line([(26, 20), (26, -4)], fill=N, width=2)
    for x in range(28, 41):
        y = -3 + round(math.sin((x - 28) / 2.2 + i * 2.1))
        c.box((x, y - 1, x, y + 10), N)
        for k, colour in enumerate(((255, 153, 51, 255), WHITE, (36, 138, 60, 255))):
            if x < 40:
                c.box((x, y + 3 * k, x, y + 3 * k + 2), colour)
        if x in (33, 34):
            c.box((x, y + 4, x, y + 5), (40, 60, 160, 255))
    return c


def sick(i):
    """Shaken too much: turns green, and it all comes up again."""
    c = sit((0, 1, 0, 1, 0, 1)[i], ("dizzy", "wide", "shut", "shut", "half", "glad")[i], -1, nod=(2, 1, 4, 5, 3, 0)[i], droop=i < 5, mouth=i in (2, 3))
    c.moved(-5)
    x, y = c.head
    if i < 5:
        c.glaze("ellipse", (x, y + 1, x + 13, y + 10), (*SICK[:3], (120, 170, 130, 130, 80)[i]))
    if i == 0:
        sparks(c, ((x + 3, y - 5), (x + 5, y - 6), (x + 8, y - 5), (x + 10, y - 6)), SICK)
    if i == 1:  # it holds its breath
        for ex in (x - 1, x + 10):
            c.oval((ex, y + 6, ex + 4, y + 10), SICK)
    if i > 1:
        wide = (4, 7, 7, 7)[i - 2]
        c.oval((31 - wide, 26, 31 + wide, 29), SICK); c.d.line([(29, 27), (32, 27)], fill=PALE)
        c.px(28, 27, ORANGE); c.px(34, 28, ORANGE)
    if i in (2, 3):
        c.poly([(x + 7, y + 9), (x + 11, y + 9), (33, 27), (28, 27)], SICK); c.d.line([(x + 9, y + 10), (30, 26)], fill=PALE)
        sparks(c, ((34, 20 + i), (36, 23), (25, 24)), SICK)
    return c


# On the road. They face to the right, and their wheels turn from cell to cell.

TYRE, STEEL = (52, 48, 62, 255), (170, 178, 196, 255)


def wheel(c, x, y, r, i):
    c.oval((x - r, y - r, x + r, y + r), N); c.oval((x - r + 1, y - r + 1, x + r - 1, y + r - 1), STEEL)
    a = math.pi * i / 3
    for k in range(2):
        dx, dy = round((r - 1) * math.cos(a + k * math.pi / 2)), round((r - 1) * math.sin(a + k * math.pi / 2))
        c.d.line([(x - dx, y - dy), (x + dx, y + dy)], fill=TYRE)
    c.px(x, y, YELLOW)


def rider(i, x, y):
    """Sits on whatever it drives, and bobs a little."""
    return in_the_air(lambda: sit(0, "glad", i % 2)).moved(x, y - (i == 1))


def gust(c, i, *rows):
    for k, y in enumerate(rows):
        c.d.line([(-6 + (i + k) % 3 * 2, y), (-2 + (i + k) % 3 * 2, y)], fill=WHITE)
    return c


def bicycle(i):
    c = rider(i, -3, -5)
    for x in (7, 29):
        wheel(c, x, 23, 5, i)
    for points in ([(7, 23), (13, 18), (25, 18), (29, 23)], [(13, 18), (17, 24), (25, 18)], [(25, 18), (24, 14), (28, 13)]):
        c.d.line(points, fill=N, width=3); c.d.line(points, fill=BLUE)
    foot = ((17, 26), (15, 24), (19, 24))[i]
    c.box((foot[0] - 1, foot[1] - 1, foot[0] + 2, foot[1] + 1), N); c.box((foot[0], foot[1], foot[0] + 1, foot[1]), A.paw)
    c.box((25, 13, 28, 15), N); c.box((26, 14, 27, 14), A.hand or A.paw)
    return gust(c, i, 8, 14)


def motorcycle(i):
    c = rider(i, -4, -5)
    c.poly([(3, 17), (18, 18), (24, 16), (29, 13), (31, 17), (28, 23), (9, 24), (3, 21)], N)
    c.poly([(4, 18), (18, 19), (25, 17), (28, 15), (29, 17), (27, 22), (10, 23), (4, 20)], RED)
    c.d.line([(5, 18), (17, 19)], fill=TYRE, width=2); c.d.line([(11, 22), (26, 21)], fill=PALE_GOLD)
    c.d.line([(29, 13), (25, 11)], fill=N, width=2); c.box((23, 10, 26, 12), N); c.box((24, 11, 25, 11), A.hand or A.paw)
    c.oval((29, 13, 34, 18), N); c.oval((30, 14, 33, 17), YELLOW)
    c.box((0, 23, 10, 25), N); c.box((1, 24, 10, 24), SILVER)
    for x in (8, 30):
        wheel(c, x, 23, 5, i)
    c.oval((-4 - i, 22 - i % 2, -1 - i, 25 - i % 2), DUST)
    return gust(c, i, 6, 13)


def car(i):
    """Open at the top, for the wind in its ears."""
    c = rider(i, -6, -4)
    c.poly([(-3, 16), (0, 14), (22, 15), (25, 15), (33, 17), (39, 19), (40, 25), (-4, 25), (-4, 18)], N)
    c.poly([(-2, 17), (1, 15), (22, 16), (32, 18), (38, 20), (39, 24), (-3, 24), (-3, 18)], (255, 178, 58, 255))
    c.d.line([(-2, 20), (38, 21)], fill=WHITE); c.d.line([(8, 17), (8, 23)], fill=(214, 128, 34, 255)); c.d.line([(21, 17), (21, 23)], fill=(214, 128, 34, 255))
    c.d.line([(25, 15), (29, 8)], fill=N, width=2); c.d.line([(26, 15), (30, 9)], fill=Z)
    c.box((36, 20, 39, 22), PALE_GOLD); c.box((-4, 20, -3, 22), RED); c.box((18, 18, 20, 18), N)
    for x in (4, 32):
        wheel(c, x, 24, 4, i)
    return gust(c, i, 5, 11)


def drink(i):
    """A tall glass of water, and then an empty one."""
    c = holding(i, ("open", "shut", "shut", "glad")[i], (18, 13, 11, 18)[i], nod=(0, 0, -1, 0)[i])
    x, y = ((27, 12), (26, 8), (26, 6), (27, 12))[i]
    c.box((x, y, x + 7, y + 11), N); c.box((x + 1, y, x + 6, y + 10), (226, 240, 252, 255))
    c.box((x + 1, y + (2, 4, 7, 10)[i], x + 6, y + 10), WATER)
    if i < 3:
        c.box((x + 1, y + (2, 4, 7)[i], x + 6, y + (2, 4, 7)[i]), WHITE)
    else:
        sparks(c, ((25, 6), (38, 8), (36, 5), (39, 14)), YELLOW)
    return c


def dazzled(i):
    """The light is too bright: paws over the eyes, and a careful look."""
    c = sit(i % 2, "shut", nod=1 + i % 2, droop=True)
    x, y = c.head
    for px in (x + 2, x + 9) if i < 2 else (x + 2,):
        c.d.line([(px + 1, y + 13), (px + 1, y + 7)], fill=N, width=5); c.d.line([(px + 1, y + 13), (px + 1, y + 7)], fill=A.sleeve or A.fur, width=3)
        c.box((px - 1, y + 3, px + 4, y + 8), N); c.box((px, y + 4, px + 3, y + 7), A.hand or A.paw)
    if i == 2:
        c.box((x + 9, y + 3, x + 12, y + 6), WHITE); c.box((x + 10, y + 4, x + 11, y + 5), N)
    for k in range(6):
        a = math.pi * (0.55 + k * 0.16) + math.pi * 0.35
        far = 14 + (i + k) % 2 * 2
        px, py = round(x + 6 + far * math.cos(a)), round(y + 5 + far * 0.8 * math.sin(a))
        c.px(px, py, YELLOW); c.px(px + 1, py, PALE_GOLD)
    return c


# One more that only each of them knows.

LEAVES = (214, 110, 40, 255), (232, 168, 58, 255), (178, 66, 42, 255)


def leaf_pile(i):
    """A heap of leaves, then ears, then the whole head."""
    c = Canvas()
    if i:
        head(c, 12, (13, 5)[i - 1], ("wide", "glad")[i - 1])
        c.outline()
    heap = Canvas()
    for y in range(17, 29):
        half = round(17 * math.sqrt(1 - ((28.5 - y) / 12) ** 2))
        for x in range(18 - half, 18 + half):
            leaf = (x + 2 * (y // 3)) // 4 + 2 * (y // 3)
            heap.px(x, y, LEAVES[leaf * 7 % 3])
            if (x + 2 * (y // 3)) % 4 == y % 3:
                heap.px(x, y, BROWN)
    c.im.alpha_composite(heap.outline().im)
    if i == 2:
        for k, (x, y) in enumerate(((4, 6), (9, 0), (29, 2), (33, 9), (31, 15))):
            c.box((x, y, x + 1, y + 1), LEAVES[k % 3])
    return c


def flute(i):
    c = sit(i, ("shut", "glad")[i], nod=1, tip=i).moved(-5)
    x, y = c.head[0] + 9, c.head[1] + 9
    c.d.line([(x, y), (x + 14, y + 3)], fill=N, width=4); c.d.line([(x + 1, y), (x + 13, y + 3)], fill=PALE, width=2)
    for k in range(3):
        c.px(x + 5 + 3 * k, y + 1 + k // 2, GREEN)
    c.box((x + 4 + 3 * i, y + 2, x + 7 + 3 * i, y + 4), A.paw)
    return c.art((30, 33)[i], (2, 0)[i], NOTE, {"n": (GREEN, BLUE)[i]})


def groom_mane(i):
    """Combs its mane before a mirror, and likes what it sees."""
    c = holding(i, ("half", "glad", "wide")[i], 17)
    c.oval((26, 5, 36, 17), N); c.oval((27, 6, 35, 16), (222, 172, 74, 255)); c.oval((28, 7, 34, 15), Z)
    c.d.line([(30, 9 + i), (32, 7 + i)], fill=WHITE)
    x, y = c.head
    if i < 2:
        c.box((x - 4, y - 1 + 4 * i, x + 1, y + 4 * i), RED); [c.px(x - 4 + 2 * k, y + 1 + 4 * i, RED) for k in range(3)]
        return c
    return sparks(c, ((x - 5, y - 3), (x + 4, y - 6), (24, 3), (37, 4), (37, 18)), YELLOW)


def light_bulb(i):
    """Lets a bulb shine in its paw."""
    c = holding(i, ("half", "shut", "glad")[i], 15)
    if i == 2:
        c.glaze("ellipse", (21, -1, 37, 15), (255, 240, 120, 110))
    c.oval((25, 3, 33, 11), N); c.oval((26, 4, 32, 10), SILVER if i < 2 else YELLOW)
    c.box((27, 11, 31, 14), N); c.box((28, 12, 30, 13), SILVER)
    if i == 1:
        c.art(28, 4, BOLT, INK)
    if i == 2:
        c.box((28, 5, 29, 6), WHITE)
        sparks(c, ((20, 6), (29, -4), (38, 6), (22, -1), (36, -1)), YELLOW)
    return c


def campfire(i):
    """Roasts a marshmallow on a stick."""
    c = holding(i, ("half", "half", "glad")[i], 17)
    c.d.line([(26, 25), (36, 28)], fill=BROWN, width=2); c.d.line([(36, 25), (26, 28)], fill=EARTH, width=2)
    lean = (0, 1, 0)[i]
    c.poly([(27, 25), (30 + lean, 17 + lean), (35, 25)], RED); c.poly([(28, 25), (31 - lean, 20), (34, 25)], ORANGE); c.box((30, 23, 32, 25), YELLOW)
    c.d.line([(26, 18), (31, 13)], fill=BROWN)
    x, y = 30, 9
    c.box((x, y, x + 5, y + 5), N); c.box((x + 1, y + 1, x + 4, y + 4), (WHITE, (250, 228, 190, 255), (226, 170, 104, 255))[i])
    return sparks(c, ((30, 6), (34, 5)), DUST) if i == 2 else c


def disco(i):
    """A mirror ball, and light all around."""
    c = sit(i % 2, ("glad", "shut")[i % 2], nod=i % 2, tip=i % 2).moved(-6)
    beams = (RED, BLUE, YELLOW, GREEN)
    for k, end in enumerate(((22, 28), (29, 28), (36, 28), (38, 14))):
        c.glaze("polygon", [(33, 6), (end[0] - 2, end[1]), (end[0] + 2, end[1])], (*beams[(k + i) % 4][:3], 110))
    c.d.line([(33, -5), (33, 0)], fill=N)
    c.oval((28, 0, 38, 10), N); c.oval((29, 1, 37, 9), SILVER)
    for x in range(30, 37, 2):
        for y in range(2, 9, 2):
            c.px(x + (y // 2 + i) % 2, y, WHITE if (x + y + i) % 3 else Z)
    return c


def potion(i):
    """Mixes something that changes its colour, and then goes off."""
    c = holding(i, ("half", "half", "wide", "shut")[i], 21)
    colour = (BLUE, GREEN, PINK, DUST)[i]
    c.box((29, 11, 33, 17), N); c.poly([(29, 16), (33, 16), (37, 25), (25, 25)], N); c.box((25, 25, 37, 27), N)
    c.box((30, 12, 32, 17), WHITE); c.poly([(30, 18), (32, 18), (35, 25), (27, 25)], colour); c.box((28, 26, 34, 26), colour)
    if i < 3:
        return sparks(c, (((29, 22), (32, 20)), ((31, 22), (31, 8)), ((30, 20), (30, 7), (33, 4), (29, 2)))[i], WHITE if i < 2 else PINK)
    for x, y, r in ((31, 7, 4), (26, 4, 3), (35, 3, 3), (30, 0, 3)):
        c.oval((x - r, y - r, x + r, y + r), DUST); c.oval((x - r + 1, y - r + 1, x, y), WHITE)
    return c


def hourglass(i):
    """The sand runs down, then the glass is turned."""
    c = holding(i, ("half", "half", "glad")[i], 23, nod=1)
    sand = (240, 200, 110, 255)
    if i == 2:  # on its side
        c.box((24, 14, 26, 24), N); c.box((36, 14, 38, 24), N)
        c.poly([(27, 15), (31, 19), (27, 23)], Z); c.poly([(35, 15), (31, 19), (35, 23)], Z); c.poly([(27, 20), (29, 21), (27, 23)], sand)
        return sparks(c, ((29, 10), (34, 11)), YELLOW)
    c.box((26, 8, 36, 10), N); c.box((26, 24, 36, 26), N); c.box((27, 9, 35, 9), A.brass if hasattr(A, "brass") else YELLOW); c.box((27, 25, 35, 25), YELLOW)
    c.poly([(27, 11), (35, 11), (31, 17)], Z); c.poly([(27, 23), (35, 23), (31, 17)], Z)
    if i == 0:
        c.poly([(28, 12), (34, 12), (31, 16)], sand); c.box((29, 23, 33, 23), sand)
    else:
        c.box((30, 14, 32, 15), sand); c.poly([(28, 23), (34, 23), (31, 19)], sand)
    c.box((31, 16, 31, 22), sand)
    return c


def levitate(i):
    """Sits on nothing but air."""
    up = (0, 3, 5, 4)[i]
    c = sit(0, ("half", "shut", "shut", "glad")[i], tip=2 if i else 0).moved(0, -up)
    if up:
        c.glaze("ellipse", (9, 26, 26, 29), (0, 0, 0, 70))
        ring = ((3, 24), (10, 27), (20, 27), (30, 24), (33, 18), (1, 17))
        sparks(c, [(x, y - up // 2) for k, (x, y) in enumerate(ring) if (k + i) % 2], YELLOW)
        sparks(c, [(x, y - up // 2) for k, (x, y) in enumerate(ring) if (k + i + 1) % 2], VIOLET)
    return c


def cricket(i):
    """Waits, hits, and shades its eyes to see how far it goes."""
    c = arm(sit(i % 2, ("half", "wide", "up")[i]).moved(-6), 25, (18, 14, 9)[i])
    ends = ((27, 19), (33, 28)), ((27, 15), (37, 10)), ((27, 20), (30, 28))
    (x0, y0), (x1, y1) = ends[i]
    c.d.line([(x0, y0), (x1, y1)], fill=N, width=6); c.d.line([(x0 + 1, y0), (x1, y1)], fill=(232, 196, 130, 255), width=3)
    x, y = ((36, 8), (39, 5), (33, -4))[i]
    c.box((x - 1, y - 1, x + 2, y + 2), N); c.box((x, y, x + 1, y + 1), RED)
    if i:
        sparks(c, ((x - 4, y + 3), (x - 6, y + 5), (x - 2, y + 5)), WHITE)
    return c


# For everyone, while music plays: the headset comes with it.

def groove(i):
    return sit((0, 1, 0, 1)[i], "glad", nod=(2, 0, 2, 0)[i], tip=(0, 2, 0, -1)[i]).moved((0, -1, 0, 1)[i])


def binky(i):
    """What rabbits do when they are happy: a jump with a twist in it."""
    if i in (0, 3):
        return crouch(0) if i == 0 else land(1)
    c = in_the_air(lambda: stand(-2, "glad", 1, ((-3, 1), (3, 1), (-3, 1), (3, 1))))
    c.show(c.im.rotate(22 if i == 1 else -26, Image.NEAREST, center=in_cell((18, 17)))).head = None
    c = c.moved(0, -4)
    if i == 2:
        c.mirrored()
    for x in (10, 18, 26):
        c.box((x, 28, x + 2, 28), DUST)
    return c


def carrot_patch(i):
    """Tugs at some leaves until a carrot comes out, which is larger than expected."""
    if i < 2:
        c = holding(i, ("half", "shut")[i], 20, nod=(1, 2)[i]).moved(-i)
        c.art(25, 15 - i, ".g.g.g.\nggggggg\n.ggggg.\n..ggg..\n..ggg..", INK)
        c.box((26, 20 - i, 30, 24), N); c.box((27, 20 - i, 29, 24), ORANGE)
    else:
        c = holding(i, ("wide", "glad")[i - 2], 13).moved(-3)
        c.poly([(23, 7), (32, 7), (31, 15), (28, 23), (26, 23), (24, 15)], N)
        c.poly([(24, 8), (31, 8), (30, 15), (27, 22), (25, 15)], ORANGE)
        c.d.line([(24, 11), (27, 11)], fill=YELLOW); c.d.line([(28, 15), (30, 15)], fill=YELLOW)
        c.art(24, 1, "g..g..g.\ngg.gg.gg\n.gggggg.\n..gggg..\n..gggg..\n...gg...", INK)
        if i == 3:
            sparks(c, ((21, 3), (35, 5), (34, 18), (20, 9)), YELLOW)
    c.oval((21, 24, 36, 31), BROWN); c.oval((24, 24, 33, 27), EARTH)
    return c


def burrow(i):
    """In its hole: only the ears, then the eyes, and then all of its head."""
    c = Canvas()
    c.oval((4, 23, 33, 33), BROWN); c.oval((9, 24, 28, 30), N)
    face = Canvas()
    head(face, 12, (24, 19, 13)[i], ("shut", "open", "glad")[i])
    if i == 2:
        for x in (11, 23):
            face.box((x, 24, x + 3, 26), A.paw)
    face.outline()
    # The edge of the hole hides what is still inside.
    c.im.alpha_composite(face.im.crop((0, 0, CELL_W, TOP + 27)))
    c.d.arc((4, 23, 33, 33), 0, 180, fill=EARTH, width=2)
    c.head = face.head if i == 2 else None
    return c.outline()


def thump(i):
    """Drums on the floor with one foot."""
    c = sit(i, ("half", "glad")[i], nod=i, tip=i)
    lift = 0 if i else 4
    c.box((24, 25 - lift, 33, 28 - lift), N); c.box((24, 26 - lift, 32, 27 - lift), A.paw)
    if i:
        for x, y in ((35, 24), (37, 27), (34, 21)):
            c.box((x, y, x + 1, y), DUST)
        c.art(33, 4, NOTE, {"n": VIOLET})
    return c


def flower_crown(i):
    """Picks a flower, ties a wreath, and wears it."""
    blossoms = RED, YELLOW, PINK, WHITE
    def flower(c, x, y, colour):
        sparks(c, ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)), colour)
        c.px(x, y, ORANGE if colour == YELLOW else YELLOW)
    if i == 0:
        c = holding(0, "glad", 17)
        c.d.line([(27, 7), (27, 18)], fill=GREEN); c.box((28, 13, 29, 13), GREEN)
        c.oval((24, 3, 30, 9), N); c.oval((25, 4, 29, 8), PINK); c.box((27, 6, 27, 6), YELLOW)
        return c
    if i == 1:
        c = holding(1, "half", 18, nod=2)
        c.d.ellipse((23, 11, 34, 19), outline=GREEN, width=2)
        for k, (x, y) in enumerate(((24, 13), (33, 13), (28, 11), (29, 19))):
            flower(c, x, y, blossoms[k])
        return c
    c = sit(i % 2, "glad", nod=1, tip=i % 2)
    x, y = c.head
    c.d.line([(x, y + 2), (x + 3, y), (x + 10, y), (x + 13, y + 2)], fill=GREEN, width=2)
    for k, (dx, dy) in enumerate(((1, 1), (5, 0), (9, 0), (13, 2))):
        flower(c, x + dx, y + dy, blossoms[(k + i) % 4])
    return sparks(c, (((x - 5, y - 2), (x + 19, y + 3)), ((x - 4, y + 4), (x + 18, y - 4)))[i % 2], YELLOW)


class Move:
    """cells: what to draw. order: which of them, one after the other, each with its milliseconds.

    motion: jump, leap, roll, dash, ride, creep or vanish, which ends somewhere else; otherwise it stays where it is. follow: the move after it.
    called: what to say to see it. says: what it answers then.
    """
    def __init__(self, cells, order, called, says=None, motion=None, follow=None):
        self.cells, self.order, self.called = cells, order, called
        self.says, self.motion, self.follow = says, motion, follow

    def toml(self, name, first):
        text = lambda words: '"' + words + '"'
        lines = [f"[animations.{name}]", f"frames = {[first + i for i, _ in self.order]}", f"ms = {[ms for _, ms in self.order]}"]
        if self.called:
            lines.append(f"called = [{', '.join(map(text, self.called))}]")
        for key, value in (("says", self.says), ("motion", self.motion), ("follow", self.follow)):
            if value:
                lines.append(f"{key} = {text(value)}")
        return "\n".join(lines) + "\n"


def each(count, ms, times=1): return [(i, ms) for _ in range(times) for i in range(count)]


def draw(pose, count): return [pose(i) for i in range(count)]


def signature():
    trick = ["do your trick", "show me a trick", "do a trick", "trick", "special move"]
    return {
        "Fox": lambda: Move(draw(crouch, 2), each(2, 130, 4), trick, motion="leap"),
        "Panda": lambda: Move(draw(ball, 4), each(4, 90, 4), trick, motion="roll", follow="dizzy"),
        "Lion": lambda: Move(draw(roar, 3), [(0, 450)] + [(1, 110), (2, 110)] * 6 + [(0, 250)], trick + ["roar", "roar for me", "lion roar"]),
        "Stormy": lambda: Move(draw(spark, 4), [(0, 400)] + [(1, 90), (2, 90), (3, 90)] * 4, trick + ["spark", "lightning", "make a spark"]),
        "Ember": lambda: Move(draw(flame, 4), [(0, 450)] + [(1, 110), (2, 110)] * 5 + [(3, 700)],
                              trick + ["breathe fire", "fire", "flame", "spit fire"]),
        "Rusty": lambda: Move(draw(springs, 4), each(4, 110, 5), trick + ["bounce", "springs", "spring up"]),
        "Gizmo": lambda: Move(draw(gadget, 6), [(0, 500), (1, 1100), (0, 400)] + [(2, 80), (3, 80)] * 7 + [(0, 400)] + [(4, 110), (5, 110)] * 7,
                              trick + ["gadget", "show me a gadget", "use a gadget", "invent something", "jetpack"]),
        "Tocky": lambda: Move(draw(time_hop, 6), [(0, 160), (1, 140), (2, 120)] * 3 + [(3, 170), (4, 170), (5, 300)],
                              trick + ["time travel", "travel in time", "vanish"], motion="vanish", follow="appear"),
        "Pockets": lambda: Move(draw(from_cape, 4), [(0, 450), (1, 900), (0, 450), (2, 900), (0, 450), (3, 1000)],
                                trick + ["magic", "do some magic", "magic trick", "abracadabra"]),
        "Benny": lambda: Move(draw(skate, 4), each(4, 90, 7), trick + ["skateboard", "ride your skateboard", "go skating"], "Woohoo!", motion="dash"),
        "Clover": lambda: Move(draw(binky, 4), [(0, 300), (1, 170), (2, 190), (3, 150)] * 5, trick + ["binky", "do a binky", "happy jump"], "Binky!"),
    }[A.name]()


def own_tricks():
    return {
        "Fox": lambda: [
            Move(draw(chase, 4), each(4, 110, 4), ["chase your tail", "spin", "turn around"], "Almost got it!", follow="dizzy"),
            Move(draw(dig, 2) + draw(found, 2), each(2, 140, 6) + [(2, 700), (3, 700), (2, 700)], ["dig", "dig a hole"], "Found a berry!"),
            Move(draw(snuggle, 2), each(2, 1100, 4), ["curl up", "snuggle"]),
            Move(draw(leaf_pile, 3), [(0, 900), (1, 700), (0, 400), (1, 300), (2, 1500)], ["jump into the leaves", "hide in the leaves", "leaves"], "Boo!"),
        ],
        "Panda": lambda: [
            Move(draw(flop, 2), each(2, 600, 4), ["lie down", "fall over", "be lazy"], "Too lazy to stand"),
            Move([sneeze(1), sneeze(2), *draw(startled, 2)], [(0, 500), (1, 300), (2, 160), (3, 160), (2, 160), (3, 160), (2, 160), (3, 400)],
                 ["scare yourself", "get scared"], "What was that?!"),
            Move(draw(flute, 2), each(2, 330, 8), ["play the flute", "flute", "play something nice"], "La li la..."),
        ],
        "Lion": lambda: [
            Move(draw(stalk, 2), each(2, 330, 6), ["hunt", "stalk", "sneak"], motion="creep", follow="pounce"),
            Move(draw(king, 2), each(2, 1200, 4), ["be a king", "who is the king", "king"], "I am the king!"),
            Move(draw(groom_mane, 3), [(0, 350), (1, 350)] * 4 + [(2, 1400)], ["comb your mane", "look in the mirror", "do your hair"], "Looking good!"),
        ],
        "Stormy": lambda: [
            Move(draw(bury, 2) + draw(forgot, 2), [(0, 600), (1, 220), (0, 220), (1, 500), (2, 700), (3, 700), (2, 700), (3, 700)],
                 ["hide your acorn", "hide the acorn", "where is your acorn"], "Now, where did I put it?"),
            Move(draw(zoom, 4), each(4, 60, 8), ["zoom", "run fast", "zoomies"], "Wheee!", motion="dash"),
            Move(draw(light_bulb, 3), [(0, 700), (1, 250), (0, 200), (1, 250), (2, 1800)], ["light the bulb", "make a bulb shine", "have an idea", "light bulb"], "Bright idea!"),
        ],
        "Ember": lambda: [
            Move(draw(flutter, 2), each(2, 110, 10), ["fly", "flap your wings", "flutter"], "Look, I'm flying!"),
            Move(draw(smoke, 3), [(0, 350), (1, 600), (2, 900)] * 2, ["hiccup", "make a smoke ring", "smoke ring"], "Hic!"),
            Move(draw(treasure, 2), each(2, 1100, 4), ["guard your treasure", "show your treasure", "treasure"], "Mine, all mine!"),
            Move(draw(campfire, 3), [(0, 350), (1, 350)] * 3 + [(2, 1500)], ["roast a marshmallow", "make a campfire", "campfire", "marshmallow"], "Smells good!"),
        ],
        "Rusty": lambda: [
            Move(draw(scan, 3), [(0, 260), (1, 260), (2, 260), (1, 260)] * 3, ["scan", "scan the floor", "look for something"], "Scanning... all clear!"),
            Move(draw(bubbles, 3), [(0, 400), (1, 600), (2, 800)] * 2, ["bubbles", "blow bubbles", "make bubbles"]),
            Move(draw(reboot, 3), [(0, 900), (1, 500), (2, 900)], ["restart yourself", "reboot"], "Good as new!"),
            Move(draw(disco, 4), each(4, 230, 6), ["disco", "party", "lets party", "have a party"], "Party time!"),
        ],
        "Gizmo": lambda: [
            Move(draw(repair, 2), each(2, 240, 7), ["fix it", "fix something", "repair something"], "Good as new!"),
            Move(draw(flutter, 2), each(2, 110, 10), ["hover", "fly", "flap your wings"], "Up we go!"),
            Move(draw(nap_standing, 2), each(2, 1000, 4), ["nap standing up", "take a power nap", "power nap"]),
            Move(draw(potion, 4), [(0, 600), (1, 600), (2, 700), (3, 1300)], ["mix a potion", "do an experiment", "experiment", "potion"], "Oops!"),
        ],
        "Tocky": lambda: [
            Move(draw(in_shell, 3), [(2, 250), (0, 1100), (1, 900), (0, 700), (1, 900), (2, 700)],
                 ["hide in your shell", "go in your shell", "shell"], "Nobody home!"),
            Move(draw(slowly, 2), each(2, 700, 5), ["slow motion", "go slow", "slow down"], "Slooow motion...", motion="creep"),
            Move(draw(alarm, 2), each(2, 70, 16), ["ring", "ring the bell", "ring your bells"], "Ring ring!"),
            Move(draw(hourglass, 3), [(0, 1100), (1, 1100), (2, 400), (0, 1100)], ["turn the hourglass", "hourglass", "show me the sand"], "Time flies!"),
        ],
        "Pockets": lambda: [
            Move(draw(cards, 3), [(0, 700), (1, 700), (0, 300), (1, 600), (2, 1400)], ["card trick", "pick a card", "show me a card"], "Is this your card?"),
            Move(draw(puff, 3), [(0, 220), (1, 900), (2, 900), (1, 400), (0, 260)], ["disappear", "smoke", "smoke bomb"], "Now you see me..."),
            Move(draw(juggle, 4), each(4, 130, 7), ["juggle", "juggle the balls", "can you juggle"], "Don't drop it..."),
            Move(draw(levitate, 4), [(0, 400), (1, 300)] + [(2, 350), (3, 350)] * 5 + [(1, 250)], ["levitate", "float", "float in the air"], "No strings!"),
        ],
        "Benny": lambda: [
            Move(draw(guitar, 2), each(2, 230, 10), ["play the guitar", "play guitar", "guitar"], "This one is for you!"),
            Move(draw(paper_plane, 4), [(0, 900), (1, 180), (2, 260), (3, 1400)], ["throw a paper plane", "paper plane"], "There it goes!"),
            Move(draw(chai, 3), [(0, 700), (1, 700), (2, 900)] * 2 + [(1, 600)], ["drink chai", "drink tea", "have some chai", "chai"], "Chai time!"),
            Move(draw(cricket, 3), [(0, 900), (1, 220), (2, 1600)], ["play cricket", "cricket", "hit a six"], "That's a six!"),
        ],
        "Clover": lambda: [
            Move(draw(carrot_patch, 4), [(0, 350), (1, 350)] * 4 + [(2, 900), (3, 1700)], ["pull a carrot", "pick a carrot", "carrot"], "What a big one!"),
            Move(draw(burrow, 3), [(0, 1300), (1, 900), (0, 700), (1, 700), (2, 1600)], ["hide in your burrow", "go in your burrow", "burrow"], "Peekaboo!"),
            Move(draw(thump, 2), [(0, 130), (1, 170)] * 9, ["thump your foot", "thump", "play the drums"], "Thump thump!"),
            Move(draw(flower_crown, 4), [(0, 1000), (1, 1300)] + [(2, 450), (3, 450)] * 3, ["make a flower crown", "flower crown", "wear some flowers"], "How do I look?"),
        ],
    }[A.name]()


def moves():
    """The names that character.toml uses, in the order they are drawn."""
    return {
        "signature": signature(),
        "snack": Move(draw(snack, 3), [(0, 700), (1, 260), (0, 260), (1, 260), (1, 500), (2, 260), (1, 260), (2, 700)],
                      ["eat", "eat something", "have a snack", "snack time", "are you hungry"], "Yum!"),
        **{f"trick{i + 1}": move for i, move in enumerate(own_tricks())},
        "pounce": Move(draw(crouch, 2), each(2, 130, 3), ["pounce", "attack"], motion="leap"),
        "leap": Move([leap(False), leap(True)], [(0, 230), (1, 3000)], []),
        "jump": Move([land(2)], [(0, 260)], ["jump", "hop", "jump up"], motion="jump"),
        "roll": Move(draw(ball, 4), each(4, 90, 3), ["roll", "roll over", "do a roll"], motion="roll", follow="dizzy"),
        "dizzy": Move(draw(dizzy, 6), each(6, 160, 2), []),
        "dance": Move(draw(dance, 4), each(4, 260, 5), ["dance", "dance for me", "lets dance", "do a dance"], "La la la!"),
        "ball": Move(draw(play, 4), each(4, 170, 5), ["play", "play with your ball", "play ball", "catch the ball"], "Catch!"),
        "butterfly": Move(draw(butterfly, 4), each(4, 380, 3), ["catch the butterfly", "butterfly"]),
        "sneeze": Move(draw(sneeze, 3), [(0, 500), (1, 500), (2, 600)], ["sneeze"], "Achoo!"),
        "scratch": Move(draw(scratch, 2), each(2, 120, 8), ["scratch", "scratch your ear"]),
        "shake": Move(draw(shake, 2), each(2, 70, 9), ["shake", "shake it", "shake yourself"]),
        "wave": Move(draw(wave, 2), each(2, 200, 5), ["wave", "say hi", "say hello", "wave at me"], "Hi!"),
        "book": Move(draw(book, 3), [(0, 1500), (1, 200), (0, 1500), (1, 200), (2, 900), (0, 900)], ["read a book", "read your book", "do your homework"], "What a story!"),
        "code": Move(draw(coding, 4), [(0, 170), (1, 170)] * 7 + [(2, 170), (1, 170)] * 7 + [(3, 900)],
                     ["write some code", "do some coding", "open your laptop", "program something"], "It works!"),
        "gum": Move(draw(gum, 5), [(0, 500), (1, 500), (2, 900), (3, 180), (4, 1100)], ["blow a bubble", "chew gum", "bubble gum"], "Pop!"),
        "kite": Move(draw(kite, 4), each(4, 300, 4), ["fly a kite", "kite"], "So high!"),
        "garden": Move(draw(garden, 4), [(0, 800), (1, 800), (2, 800), (3, 1700)], ["water the plant", "grow a flower", "plant a flower"], "It is growing!"),
        "stargaze": Move(draw(stargaze, 3), [(0, 900), (1, 900), (0, 700), (2, 1300)], ["look at the stars", "use your telescope", "telescope"], "Make a wish!"),
        "cheer": Move(draw(cheer, 2), each(2, 200, 7), ["cheer", "celebrate", "hooray"], "Hooray!"),
        "snowball": Move(draw(snowball, 4), [(0, 700), (1, 350), (2, 180), (3, 900)] * 2, ["throw a snowball", "play in the snow", "snowball fight", "snowball"], "Snowball!"),
        "snowman": Move(draw(snowman, 4), [(0, 1000), (1, 1000), (2, 1200), (3, 1800)], ["build a snowman", "make a snowman", "snowman"], "Do you like it?"),
        "shiver": Move(draw(shiver, 2), each(2, 80, 18), ["shiver", "are you cold", "are you feeling cold"], "Brrr!"),
        "cocoa": Move(draw(cocoa, 3), [(0, 1000), (1, 900), (0, 700), (1, 900), (2, 1500)], ["drink hot chocolate", "have a hot drink", "hot chocolate", "cocoa"], "So warm!"),
        "sweat": Move(draw(sweat, 3), [(0, 350), (1, 350)] * 4 + [(2, 900), (0, 350), (1, 350)], ["sweat", "are you hot", "are you feeling hot"], "Phew, so hot!"),
        "fan": Move(draw(fan, 3), each(3, 110, 13), ["cool down", "sit by the fan"], "Aaah, better!"),
        "ice_cream": Move(draw(ice_cream, 3), [(0, 700), (1, 400)] * 3 + [(2, 1300)], ["eat ice cream", "have an ice cream", "ice cream"], "Brain freeze!"),
        "puddle": Move(draw(puddle, 4), [(0, 400), (1, 260), (2, 220), (3, 450)] * 3, ["jump in the puddle", "splash around", "puddle"], "Splash!"),
        "boat": Move(draw(boat, 4), [(0, 900), (1, 700), (2, 700), (3, 1000), (2, 500), (3, 1000)], ["make a paper boat", "sail your boat", "paper boat"], "Ahoy!"),
        "falling_leaf": Move(draw(falling_leaf, 4), [(0, 600), (1, 600), (2, 600), (3, 1600)], ["catch a leaf", "falling leaf"]),
        "present": Move(draw(present, 3), [(0, 900)] + [(1, 160), (0, 160)] * 4 + [(1, 700), (2, 1900)], ["open your present", "open a gift", "present"], "For me?"),
        "sparkler": Move(draw(sparkler, 3), each(3, 110, 12), ["light a sparkler", "sparkler", "phuljhadi"], "So bright!"),
        "powder": Move(draw(powder, 3), [(0, 800), (1, 300), (2, 1300)] * 2, ["play holi", "throw some colours", "throw colours"], "Colours for everyone!"),
        "flag": Move(draw(flag, 3), each(3, 180, 9), ["wave the flag", "wave your flag"], "Hip hip hooray!"),
        "bicycle": Move(draw(bicycle, 3), each(3, 110, 9), ["ride your bicycle", "ride your cycle", "go cycling"], "Ring ring!", motion="ride"),
        "motorcycle": Move(draw(motorcycle, 3), each(3, 70, 14), ["ride your motorcycle", "ride your motorbike", "ride your bike"], "Vroom!", motion="dash"),
        "car": Move(draw(car, 3), each(3, 70, 14), ["drive your car", "go for a drive"], "Beep beep!", motion="dash"),
        "drink": Move(draw(drink, 4), [(0, 700), (1, 600), (2, 900), (1, 300), (2, 700), (3, 1500)], ["drink water", "drink some water", "have some water"], "So fresh!"),
        "dazzled": Move(draw(dazzled, 3), [(0, 450), (1, 450)] * 3 + [(2, 900), (0, 450), (1, 450)], ["cover your eyes", "close your eyes"], "Too bright!"),
        "sick": Move(draw(sick, 6), [(0, 900), (1, 600)] + [(2, 170), (3, 170)] * 4 + [(4, 1300), (5, 900)], ["throw up", "are you sick", "vomit"], "Bleurgh! Not so fast..."),
        "groove": Move(draw(groove, 4), each(4, 270, 6), ["vibe", "groove", "listen to music", "nod your head"]),
        **({"appear": Move(draw(time_back, 3), [(0, 200), (1, 200), (2, 900)], [])} if A.name == "Tocky" else {}),
    }


# Clothes, a sheet of the same cells each, in the order of Outfit in the core.

def nightcap(c, x, y):
    c.poly([(x + 1, y + 1), (x + 12, y + 1), (x + 7, y - 6), (x + 2, y - 5)], BLUE)
    c.poly([(x + 6, y - 6), (x - 3, y - 4), (x - 2, y - 1), (x + 3, y - 2)], BLUE)
    c.oval((x - 5, y - 2, x - 2, y + 1), WHITE)
    c.outline()
    c.box((x + 1, y, x + 12, y + 1), WHITE)
    for dx, dy in ((5, -3), (9, -2), (1, -4)):
        c.px(x + dx, y + dy, YELLOW)


def santa_hat(c, x, y):
    c.poly([(x + 1, y + 1), (x + 12, y + 1), (x + 8, y - 5), (x + 3, y - 5)], RED)
    c.poly([(x + 7, y - 5), (x + 15, y - 4), (x + 14, y - 1), (x + 9, y - 2)], RED)
    c.oval((x + 13, y - 2, x + 16, y + 1), WHITE)
    c.outline()
    c.box((x, y, x + 13, y + 2), WHITE)


def colours(c, x, y):
    """Holi powder on the face, and in the air."""
    for dx, dy, colour in ((1, 2, PINK), (10, 1, YELLOW), (4, 9, GREEN), (11, 8, VIOLET), (5, 0, BLUE)):
        c.box((x + dx, y + dy, x + dx + 1, y + dy + 1), colour); c.px(x + dx + 2, y + dy, colour)
    for px, py, colour in ((3, 5, PINK), (8, 2, YELLOW), (33, 3, GREEN), (1, 13, VIOLET), (34, 25, BLUE)):
        c.box((px, py, px + 1, py + 1), colour)


def diyas(c, _x, _y):
    """Small oil lamps at its feet."""
    for x in (1, 29):
        c.art(x, 23, """
..y...
.yo...
.yo...
nnnnnn
.nrrn.
..nn..
""", INK)


def rain_hat(c, x, y):
    c.oval((x + 2, y - 5, x + 11, y + 5), YELLOW)
    c.box((x - 1, y + 1, x + 14, y + 2), YELLOW); c.box((x - 3, y + 2, x, y + 3), YELLOW)
    c.box((x + 1, y + 3, x + 12, y + 6), CLEAR)
    c.box((x + 2, y + 11, x + 11, y + 12), YELLOW)
    c.outline()
    c.d.line([(x + 1, y + 1), (x + 12, y + 1)], fill=ORANGE); c.d.line([(x + 4, y - 3), (x + 6, y - 4)], fill=WHITE)
    c.box((x + 1, y + 3, x + 12, y + 3), CLEAR); c.px(x + 7, y + 11, ORANGE)


def winter_wear(c, x, y):
    c.oval((x + 1, y - 4, x + 12, y + 6), BLUE); c.box((x, y + 2, x + 13, y + 7), CLEAR)
    c.oval((x + 5, y - 7, x + 8, y - 4), WHITE)
    c.box((x + 1, y + 11, x + 12, y + 12), RED); c.box((x + 3, y + 12, x + 5, y + 15), RED)
    c.outline()
    c.box((x, y, x + 13, y + 1), WHITE); c.box((x + 1, y + 2, x + 12, y + 2), CLEAR)
    for dx in (3, 7, 11):
        c.px(x + dx, y - 2, WHITE)
    c.px(x + 4, y + 14, WHITE); c.px(x + 8, y + 11, WHITE)


def sun_wear(c, x, y):
    straw, band = (246, 220, 150, 255), (214, 92, 70, 255)
    c.box((x + 3, y - 4, x + 10, y), straw); c.box((x - 2, y, x + 15, y + 1), straw)
    c.outline()
    c.box((x + 3, y - 1, x + 10, y - 1), band); c.box((x - 1, y + 2, x + 14, y + 2), CLEAR)
    for ex in (x + 3, x + 9):  # sunglasses
        c.box((ex, y + 4, ex + 3, y + 6), N); c.px(ex + 1, y + 4, Z)
    c.box((x + 7, y + 4, x + 8, y + 4), N); c.px(x + 13, y + 4, N); c.px(x + 2, y + 4, N)


def sweater(c, x, y):
    """Knitted over whatever can be seen of the body between the head and the legs."""
    (wool, dark), light = A.wool, (240, 238, 226, 255)
    is_curled_up = y > 15
    body = {A.fur, A.shade, A.light, A.pale, *(getattr(A, part, A.fur) for part in ("jumper", "shoulders"))}
    for px, py in c.dots():
        dx, dy = px - x, py - y
        is_face = -1 <= dx <= 14 and dy <= 10
        is_covered = dx <= 1 and py <= 24 if is_curled_up else -9 <= dx <= 9 and 4 <= dy <= 15 and py <= 25
        if is_covered and not is_face and c.under.at(px, py) in body:
            c.px(px, py, light if dy % 5 == 1 or dy % 5 == 2 and px % 2 else dark if dy == 15 or py == 25 else wool)
    for dx in range(3, 11):  # the collar
        if c.under.at(x + dx, y + 11)[3]:
            c.px(x + dx, y + 11, light if dx % 2 else dark)


OUTFITS = nightcap, santa_hat, colours, diyas, rain_hat, winter_wear, sun_wear, sweater


def dressed(frame, wear):
    c = Canvas()
    c.under = frame
    if frame.head:
        wear(c, *frame.head)
    return c



def lamp(frame, level):
    """A headlamp for this frame, in a glow that grows with the level."""
    c = Canvas()
    if not frame.head:
        return c
    x, y = frame.head
    mx, my = x + 6, y + 1
    for r, alpha in ((4 + level, 70), (2 + level, 120)):
        c.glaze("ellipse", (mx - r + 1, my - r + 1, mx + r, my + r), (255, 226, 110, alpha))
    c.d.line([(x + 1, y + 2), (x + 12, y + 2)], fill=STRAP)
    c.box((mx - 1, my - 1, mx + 2, my + 2), N)
    c.box((mx, my, mx + 1, my + 1), (255, 244, 170, 255) if level < 3 else WHITE)
    return c


def headset(frame):
    """Headphones with a microphone, worn while the pet listens."""
    c = Canvas()
    if not frame.head:
        return c
    x, y = frame.head
    c.d.line([(x, y + 3), (x, y + 1), (x + 2, y - 1), (x + 11, y - 1), (x + 13, y + 1), (x + 13, y + 3)], fill=N)
    c.d.line([(x + 2, y - 1), (x + 11, y - 1)], fill=SILVER)
    for ex in (x - 2, x + 13):
        c.box((ex, y + 3, ex + 2, y + 7), N)
        c.box((ex + 1, y + 4, ex + 1, y + 6), CUSHION)
    c.d.line([(x, y + 8), (x + 1, y + 10), (x + 4, y + 10)], fill=N)
    c.box((x + 4, y + 10, x + 5, y + 11), N)
    return c


def lay_out(cells):
    rows = math.ceil(len(cells) / COLS)
    sheet = Image.new("RGBA", (CELL_W * COLS, CELL_H * rows), CLEAR)
    for i, cell in enumerate(cells):
        assert not cell.is_cut(), f"{A.name}: cell {i} needs more room"
        sheet.paste(cell.im, (i % COLS * CELL_W, i // COLS * CELL_H))
    return sheet


def coin(heads_art, tails_art, metal):
    """Seven cells that turn it from heads (0) over its edge (3) to tails (6)."""
    face, shine, dark, picture = metal

    def side(art):
        im = Image.new("RGBA", (COIN, COIN))
        d = ImageDraw.Draw(im)
        d.ellipse((0, 0, COIN - 1, COIN - 1), fill=N)
        d.ellipse((1, 1, COIN - 2, COIN - 2), fill=face)
        d.arc((1, 1, COIN - 2, COIN - 2), 150, 300, fill=shine)
        d.arc((1, 1, COIN - 2, COIN - 2), -30, 120, fill=dark)
        rows = art.split()
        for y, row in enumerate(rows):
            for x, dot in enumerate(row):
                if dot != ".":
                    im.putpixel((x + 3, (COIN - len(rows)) // 2 + y), {"x": picture, "o": dark, "+": shine}[dot])
        return im

    def turned(im, width):
        cell = Image.new("RGBA", (COIN, COIN))
        cell.paste(im.resize((width, COIN), Image.NEAREST), ((COIN - width) // 2, 0))
        return cell

    edge = Image.new("RGBA", (COIN, COIN))
    ImageDraw.Draw(edge).rectangle((7, 0, 10, COIN - 1), fill=N)
    ImageDraw.Draw(edge).rectangle((8, 1, 9, COIN - 2), fill=shine)
    heads, tails = side(heads_art), side(tails_art)
    cells = [heads, turned(heads, 14), turned(heads, 8), edge, turned(tails, 8), turned(tails, 14), tails]
    out = Image.new("RGBA", (COIN * len(cells), COIN))
    for i, cell in enumerate(cells):
        out.paste(cell, (i * COIN, 0))
    return out


COIN = 18
GOLD = (246, 190, 60, 255), (255, 226, 130, 255), (196, 132, 30, 255)
# Heads, tails (12 dots wide: x picture, o dark, + shine) and the metal with the picture's colour.
COINS = {
    "fox": ("""
..x......x..
.xxx....xxx.
.xxxxxxxxxx.
.xxxxxxxxxx.
.xx.xxxx.xx.
.xxxxxxxxxx.
..xxx..xxx..
...xxxxxx...
.....xx.....
""", """
...oo..oo...
...oo..oo...
.oo......oo.
.oo.oooo.oo.
...oooooo...
..oooooooo..
..oooooooo..
...oo..oo...
""", (*GOLD, (190, 84, 32, 255))),
    "panda": ("""
.xx......xx.
xxxx++++xxxx
xx++++++++xx
..++++++++..
.+xxx++xxx+.
.+x+x++x+x+.
.+xx++++xx+.
.++++xx++++.
..++++++++..
...++++++...
""", """
.......xx...
..x...xxx...
..xx..xx....
..xxx.x.....
...xx.x.xx..
.....xxxxx..
.....x.xx...
.....x......
.....x......
.....x......
""", ((126, 200, 150, 255), (226, 250, 228, 255), (70, 146, 98, 255), (38, 62, 56, 255))),
    "lion": ("""
...xxxxxx...
.xxxxxxxxxx.
.xx++++++xx.
xx++++++++xx
xx+x+++x++xx
xx++++++++xx
xx+++xx+++xx
.xx++++++xx.
.xxxx++xxxx.
...xxxxxx...
""", """
.....xx.....
.x...xx...x.
.xx.xxxx.xx.
.xxxxxxxxxx.
.xx+xxxx+xx.
.xxxxxxxxxx.
............
.xxxxxxxxxx.
""", ((240, 160, 54, 255), (255, 216, 122, 255), (184, 104, 24, 255), (120, 58, 28, 255))),
    "ember": ("""
.x........x.
.xx......xx.
..xxxxxxxx..
.xxxxxxxxxx.
.xx+xxxx+xx.
.xxxxxxxxxx.
..x++++++x..
..++x++x++..
...++++++...
""", """
.....x......
.....xx.....
..x..xxx....
..xx.xxxx.x.
.xxxxx+xxxx.
.xxxx+++xxx.
.xxx+++++xx.
..xx+++++x..
...xxxxxx...
""", ((250, 168, 96, 255), (255, 226, 160, 255), (196, 100, 48, 255), (34, 108, 98, 255))),
    "rusty": ("""
.....++.....
.....xx.....
..xxxxxxxx..
xxxxxxxxxxxx
xxx+xxxx+xxx
xxxxxxxxxxxx
xxx++++++xxx
.xx++xx++xx.
...++++++...
""", """
.....xx.....
.xx.xxxx.xx.
.xxxxxxxxxx.
..xxx..xxx..
xxxx....xxxx
xxxx....xxxx
..xxx..xxx..
.xxxxxxxxxx.
.xx.xxxx.xx.
.....xx.....
""", ((206, 214, 224, 255), (250, 252, 255, 255), (140, 150, 166, 255), (166, 88, 54, 255))),
    "gizmo": ("""
.x........x.
.xxx....xxx.
.xxxxxxxxxx.
.x++++++++x.
.+oo+++oo++.
.+oo+++oo++.
.x++++x+++x.
.xx++xxx+xx.
..xxxxxxxx..
...xxxxxx...
""", """
...x....x...
..xx....xx..
..xx+..+xx..
..xxxxxxxx..
...xxxxxx...
.....xx.....
.....xx.....
.....xx.....
....xxxx....
....xxxx....
""", ((214, 168, 214, 255), (246, 222, 246, 255), (150, 104, 158, 255), (84, 50, 108, 255))),
    "tocky": ("""
..xx....xx..
.xxxx..xxxx.
..xxxxxxxx..
.xx++++++xx.
.x+++o++++x.
.x+++o++++x.
.x+++ooo++x.
.x++++++++x.
.xx++++++xx.
..xxxxxxxx..
""", """
.xxxxxxxxxx.
..x++++++x..
..xx++++xx..
...xx++xx...
....x++x....
....x++x....
...xx+oxx...
..xx+oo+xx..
..xoooooox..
.xxxxxxxxxx.
""", ((156, 220, 176, 255), (222, 250, 226, 255), (92, 158, 116, 255), (118, 54, 62, 255))),
    "pockets": ("""
.xx......xx.
.xxx....xxx.
..xxxxxxxx..
.xxxxxxxxxx.
.oooo++oooo.
.oo+o++o+oo.
.+ooo++ooo+.
..++++++++..
...+++x++...
....+++.....
""", """
.....xx.....
.....xx.....
....x++x....
xxxxx++xxxxx
.xx++++++xx.
..xx++++xx..
..x++++++x..
.xx++xx++xx.
.xxxx..xxxx.
.x........x.
""", ((228, 196, 110, 255), (255, 240, 180, 255), (120, 100, 90, 255), (126, 34, 62, 255))),
    "benny": ("""
...xx.xx....
..xxxxxxxx..
.xxxxxxxxxx.
.xx++++++xx.
.x++++++++x.
..+x++++x+..
..++++++++..
..++x++x++..
...++xx++...
....++++....
""", """
.....xx.....
....x+xx....
...x++xxx...
...x+++xx...
..xx+oo+xx..
..x++oo++x..
...x++++x...
...xx++xx...
....xxxx....
.....xx.....
""", ((94, 190, 190, 255), (206, 246, 240, 255), (40, 124, 130, 255), (58, 40, 44, 255))),
    "stormy": ("""
..+......+..
..xx....xx..
.xxxx..xxxx.
.xxxxxxxxxx.
.xxxx++xxxx.
.xx+xxxx+xx.
.xxxxxxxxxx.
..x++++++x..
..+++xx+++..
...++++++...
""", """
...xxxxxx...
..xxxxxxxx..
.xxx....xxx.
.xx..++..xx.
.xx.+++..xx.
.xx.++..xxx.
.xx....xxx..
.xxx........
..xxxxxxxx..
...xxxxxxx..
""", ((146, 206, 240, 255), (232, 252, 255, 255), (84, 140, 196, 255), (58, 68, 142, 255))),
}

COINS["clover"] = ("""
..xx....xx..
..xx....xx..
..x+....+x..
..x+....+x..
..xxxxxxxx..
.xxxxxxxxxx.
.xx+xxxx+xx.
.xxxxooxxxx.
..x++++++x..
...++++++...
""", """
...xx..xx...
..xxxxxxxx..
...xxxxxx...
.xx..xx..xx.
xxxx.xx.xxxx
.xxxxxxxxxx.
..xx.xx.xx..
.....xx.....
....xx......
""", ((244, 176, 190, 255), (255, 226, 230, 255), (200, 112, 138, 255), (110, 66, 62, 255)))

HANDS = """
............
..nnnnnnn...
.nwnwnwnwn..
nwwnwwnwwnn.
nwwnwwnwwnwn
nwwnwwnwwnwn
nwwwwwwwwwwn
nnnnnnwwwwwn
.nwwwwnwwwn.
.nnnnnwwwwn.
...nwwwwwn..
...nnnnnnn..
""", """
...nn.nn....
.nnwnnwnnn..
.nwwnwwnwwn.
.nwwnwwnwwnn
.nwwnwwnwwnw
.nwwnwwnwwnw
.nwwwwwwwwww
nnwwwwwwwwwn
nwwwwwwwwwwn
.nwwwwwwwwn.
..nwwwwwwn..
..nnnnnnnn..
""", """
.nn......nn.
nwwn....nwwn
nwwn....nwwn
.nwwn..nwwn.
.nwwn..nwwn.
..nwwnnwwn..
..nwwwwwwnn.
..nwnwnwwwwn
..nwnwnwwwwn
..nwwwwwwwn.
...nwwwwwn..
...nnnnnnn..
"""
PIPS = (((8, 8),), ((5, 5), (11, 11)), ((5, 5), (8, 8), (11, 11)), ((5, 5), (11, 5), (5, 11), (11, 11)),
        ((5, 5), (11, 5), (8, 8), (5, 11), (11, 11)), ((5, 4), (5, 8), (5, 12), (11, 4), (11, 8), (11, 12)))


def toys():
    """A row of cells: six faces of a die, four of it tumbling, rock, paper, scissors, and a crystal ball that glows twice."""
    ivory = (250, 246, 236, 255)

    def cell(): return (im := Image.new("RGBA", (COIN, COIN))), ImageDraw.Draw(im)

    def typed(rows):
        im, _ = cell()
        rows = rows.split()
        for y, row in enumerate(rows):
            for x, dot in enumerate(row):
                if dot != ".":
                    im.putpixel((x + 3, (COIN - len(rows)) // 2 + y), {"n": N, "w": (255, 224, 178, 255)}[dot])
        return im

    cells = []
    for pips in PIPS:
        im, d = cell()
        d.rounded_rectangle((1, 1, 16, 16), 3, fill=N); d.rounded_rectangle((2, 2, 15, 15), 2, fill=ivory)
        d.line([(3, 15), (15, 15), (15, 3)], fill=SILVER)
        for x, y in pips:
            d.rectangle((x, y, x + 1, y + 1), fill=RED if len(pips) == 1 else N)
        cells.append(im)
    for turn in range(4):
        im, d = cell()
        a = math.pi / 8 * (turn + .5)
        def corners(r): return [(8.5 + r * math.cos(a + k * math.pi / 2), 8.5 + r * math.sin(a + k * math.pi / 2)) for k in range(4)]
        d.polygon(corners(8.4), fill=N); d.polygon(corners(6.8), fill=ivory)
        for k in range(turn + 1):
            x, y = corners(3)[k]
            d.rectangle((round(x), round(y), round(x) + 1, round(y) + 1), fill=N)
        cells.append(im)
    cells += map(typed, HANDS)
    for glow in ((126, 92, 200, 255), (196, 150, 255, 255)):
        im, d = cell()
        d.polygon([(4, 17), (13, 17), (11, 13), (6, 13)], fill=N); d.line([(6, 16), (11, 16)], fill=YELLOW)
        d.ellipse((2, 0, 15, 14), fill=N); d.ellipse((3, 1, 14, 13), fill=glow)
        d.ellipse((5, 5, 11, 11), fill=(90, 60, 160, 255) if glow[0] < 150 else (240, 220, 255, 255)); d.rectangle((5, 3, 6, 4), fill=WHITE)
        cells.append(im)
    out = Image.new("RGBA", (COIN * len(cells), COIN))
    for i, im in enumerate(cells):
        out.paste(im, (i * COIN, 0))
    return out


root = Path(__file__).resolve().parent.parent
MARK = "# What it does for fun. Written by tools/make_animals.py; the lines above are not."
manifest = (root / "characters/fox/character.toml").read_text().split(MARK)[0].rstrip()
for key, size in (("frame_width", CELL_W), ("frame_height", CELL_H), ("room_above", TOP), ("room_beside", SIDE)):
    manifest = re.sub(rf"(?m)^{key} = .*$", f"{key} = {size}", manifest)
for folder, A in ANIMALS.items():
    out = root / "characters" / folder
    out.mkdir(exist_ok=True)
    cells, for_fun = frames(), []
    for name, move in moves().items():
        for_fun.append(move.toml(name, len(cells)))
        cells += move.cells
    sheet = lay_out(cells)
    sheet.quantize(128).save(out / "sheet.png", optimize=True)
    # The same cells again for each brightness, one block below the other.
    glow = Image.new("RGBA", (sheet.width, sheet.height * 3), CLEAR)
    for level in (1, 2, 3):
        glow.paste(lay_out([lamp(f, level) for f in cells]), (0, (level - 1) * sheet.height))
    glow.save(out / "lamp.png", optimize=True)
    lay_out([headset(f) for f in cells]).save(out / "headset.png", optimize=True)
    heads, tails, metal = COINS[folder]
    coin(heads, tails, metal).save(out / "coin.png", optimize=True)
    # One file each, as only what the pet wears is kept in memory.
    for i, wear in enumerate(OUTFITS):
        lay_out([dressed(f, wear) for f in cells]).save(out / f"clothes{i + 1}.png", optimize=True)
    # The poses are the same for all, so their timing is too.
    (out / "character.toml").write_text("\n".join(
        [manifest.replace('name = "Fox"', f'name = "{A.name}"', 1), "", MARK, "", *for_fun]))
    print(f"{A.name}: {len(cells)} frames")

toys().save(root / "android/app/src/main/assets/toys.png", optimize=True)
A = ANIMALS["fox"]
icon = Image.new("RGBA", (256, 256), CLEAR)
big = stand().im.crop(in_cell((0, 0, W, H))).resize((W * 7, H * 7), Image.NEAREST)
icon.paste(big, ((256 - W * 7) // 2, (256 - H * 7) // 2))
icon.save(root / "packaging/deskpet.png", optimize=True)
