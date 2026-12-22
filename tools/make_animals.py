#!/usr/bin/env python3
"""Draws every animal in characters/ and the app icon. Needs Pillow.

The poses are shared. An animal is a class with its colours and the parts that
make it look different: tail, ears, face, mane. To add one, write such a class
and append it to ANIMALS. FRAMES gives the order that character.toml refers to.
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

W, H, COLS = 36, 30, 8
N = (30, 20, 28, 255)
P, Z, WHITE = (244, 150, 150, 255), (150, 190, 255, 255), (255, 255, 255, 255)
SILVER, PALE_GOLD = (206, 212, 224, 255), (255, 240, 150, 255)
STRAP = (70, 84, 120, 255)
CUSHION = (255, 92, 120, 255)
GREEN, PALE = (92, 184, 92, 255), (168, 226, 150, 255)
CLEAR = (0, 0, 0, 0)


class Canvas:
    def __init__(self):
        self.im = Image.new("RGBA", (W, H), CLEAR)
        self.d = ImageDraw.Draw(self.im)
        self.head = None

    def poly(self, pts, c): self.d.polygon(pts, fill=c)
    def oval(self, box, c): self.d.ellipse(box, fill=c)
    def box(self, box, c): self.d.rectangle(box, fill=c)
    def px(self, x, y, c):
        if 0 <= x < W and 0 <= y < H:
            self.im.putpixel((x, y), c)

    def outline(self):
        src = self.im.copy()
        for y in range(H):
            for x in range(W):
                if src.getpixel((x, y))[3] == 0 and any(
                    0 <= x + a < W and 0 <= y + b < H and src.getpixel((x + a, y + b))[3]
                    for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))
                ):
                    self.im.putpixel((x, y), N)
        return self


def sorted_box(x0, y0, x1, y1): return min(x0, x1), y0, max(x0, x1), y1


class Fox:
    name = "Fox"
    fur, shade, light = (232, 119, 46, 255), (190, 84, 32, 255), (250, 158, 84, 255)
    pale, paw = (255, 240, 220, 255), (62, 36, 38, 255)
    leg = fur        # the upper half of the legs
    cheek = P
    lash = N         # closed eyes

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
    def coat(self, c, shape):
        """Markings on the body. shape: the pose's name."""


class Panda(Fox):
    name = "Panda"
    fur, shade, light = (240, 240, 236, 255), (190, 194, 206, 255), (255, 255, 255, 255)
    pale, paw = (255, 255, 255, 255), (48, 46, 58, 255)
    leg = paw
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


ANIMALS = {"fox": Fox(), "panda": Panda(), "lion": Lion(), "stormy": Stormy()}
A = ANIMALS["fox"]  # the one being drawn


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
    c.box((x + 7, y + 7, x + 8, y + 7), N)
    if mouth:
        c.box((x + 6, y + 8, x + 9, y + 10), N); c.box((x + 7, y + 10, x + 8, y + 10), P)
    c.px(x + 2, y + 8, A.cheek); c.px(x + 12, y + 8, A.cheek)
    for ex in (x + 4, x + 10):
        if eye == "open":
            c.box((ex, y + 4, ex + 1, y + 6), N); c.px(ex + 1, y + 4, WHITE)
        elif eye == "shut":
            c.box((ex - 1, y + 6, ex + 1, y + 6), A.lash)
        elif eye == "half":
            c.box((ex, y + 5, ex + 1, y + 6), A.lash)
        elif eye == "glad":
            c.px(ex - 1, y + 6, A.lash); c.px(ex, y + 5, A.lash); c.px(ex + 1, y + 6, A.lash)
        else:  # wide
            c.box((ex - 1, y + 3, ex + 1, y + 6), WHITE); c.box((ex, y + 4, ex + 1, y + 5), N)


def leg(c, x, top, bottom, far=False, shift=0):
    mid = (top + bottom) // 2
    c.box((x, top, x + 2, mid), A.shade if far and A.leg == A.fur else A.leg)
    c.box((x + shift, mid, x + 2 + shift, bottom), A.paw)


def stand(bob=0, eye="open", sway=0, legs=((0, 0),) * 4, nod=0):
    c, b = Canvas(), bob
    A.tail(c, 18 + b, sway)
    for (x, far), (shift, lift) in zip(((13, 1), (23, 1), (10, 0), (20, 0)), legs):
        leg(c, x, 21, 28 - lift, far, shift)
    c.oval((8, 14 + b, 25, 24 + b), A.fur)
    c.oval((12, 20 + b, 23, 24 + b), A.pale)
    A.coat(c, "stand")
    head(c, 19, 8 + b + nod, eye)
    return c.outline()


def walk(i, n=8):
    def step(phase):
        a = 2 * math.pi * (i / n + phase)
        return round(2.4 * math.cos(a)), round(2 * max(0, math.sin(a)))
    a, b = step(0), step(0.5)
    bob = -1 if i % 4 in (2, 3) else 0
    return stand(bob, sway=round(1.4 * math.sin(2 * math.pi * i / n)), legs=(b, a, a, b))


def run(i):
    reach = ((-3, 0), (-1, 2), (3, 1), (1, 0))
    back, front = reach[i], reach[(i + 2) % 4]
    return stand((0, -2, -1, 0)[i], "glad", (2, 0, -1, 1)[i], (back, front, back, front))


def sleep(breath, z):
    c = Canvas()
    c.oval((5, 18 - breath, 28, 28), A.fur)
    c.d.arc((8, 19 - breath, 26, 28), 190, 330, fill=A.light)
    A.coat(c, "sleep")
    head(c, 18, 18, "shut")
    A.tail_asleep(c)
    c.outline()
    x, y = 26 + z, 9 - 2 * z
    for dx, dy in ((0, 0), (1, 0), (2, 0), (3, 0), (2, 1), (1, 2), (0, 3), (1, 3), (2, 3), (3, 3)):
        c.px(x + dx, y + dy, Z)
    return c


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


def sit(breath=0, eye="open", tip=0, paw=None, mouth=False, nod=0, droop=False):
    """Sitting upright. paw: how far a front paw is raised, for washing."""
    c = Canvas()
    A.tail_sitting(c, tip)
    c.oval((8, 17 - breath, 21, 28), A.fur)          # haunch
    c.poly([(12, 18), (18, 12), (25, 14), (25, 27), (14, 27)], A.fur)
    c.poly([(20, 16), (25, 16), (25, 23), (22, 24)], A.pale)
    c.d.arc((9, 19, 18, 28), 200, 330, fill=A.shade)
    A.coat(c, "sit")
    c.box((13, 27, 18, 28), A.paw)                   # hind paw
    c.box((21, 21, 23, 25), A.fur); c.box((21, 26, 23, 28), A.paw)
    if paw is None:
        c.box((24, 21, 26, 25), A.shade); c.box((24, 26, 26, 28), A.paw)
    head(c, 17, 7 - breath + nod, eye, mouth, droop)
    if paw is not None:
        c.box((26, 19 - paw, 28, 21), A.fur); c.box((26, 16 - paw, 28, 18 - paw), A.paw)
    return c.outline()


def eat(bite):
    """Sitting with a small battery between the paws, a bite gone at a time."""
    c = sit(0, "glad" if bite else "half", mouth=not bite, nod=1)
    x, y = 24, 18 + bite
    c.box((x, y, x + 6, y + 9), N)
    c.box((x + 2, y - 1, x + 4, y - 1), N)
    c.box((x + 1, y + 1, x + 5, y + 8), GREEN)
    c.box((x + 1, y + 1, x + 2, y + 8), PALE)
    c.box((x - 1, y + 5, x + 1, y + 7), A.paw)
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
    c.box((x - 1, y + 7, x + 2, y + 9), A.paw)       # paw under it
    c.px(x + 1, y + 1, (232, 60, 60, 255))
    if flash:
        for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2), (0, -3), (0, 3),
                       (3, 0), (-3, 0), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            c.px(x + 7 + dx, y - 3 + dy, WHITE if abs(dx) + abs(dy) < 2 else PALE_GOLD)
    return c


def stretch(i):
    """Front low, rump up: 0 eases in, 1 is the full stretch, 2 wags."""
    c, low = Canvas(), (2, 5, 5)[i]
    A.tail(c, 16, (0, -2, 0)[i])
    leg(c, 13, 20, 28, True); leg(c, 10, 20, 28)
    c.poly([(8, 16), (13, 13), (19, 15 + low), (26, 20 + low // 2), (25, 26), (18, 25), (9, 23)], A.fur)
    c.poly([(13, 23), (20, 23 + low // 3), (24, 26), (18, 25)], A.pale)
    A.coat(c, "stretch")
    c.box((22, 26, 30 + low // 2, 28), A.paw)
    head(c, 19, 10 + low, "shut" if i else "half")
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



def lamp(frame, level):
    """A headlamp for this frame, in a glow that grows with the level."""
    c, (x, y) = Canvas(), frame.head
    mx, my = x + 6, y + 1
    for r, alpha in ((4 + level, 70), (2 + level, 120)):
        halo = Image.new("RGBA", (W, H), CLEAR)
        ImageDraw.Draw(halo).ellipse((mx - r + 1, my - r + 1, mx + r, my + r), fill=(255, 226, 110, alpha))
        c.im.alpha_composite(halo)
    c.d = ImageDraw.Draw(c.im)
    c.d.line([(x + 1, y + 2), (x + 12, y + 2)], fill=STRAP)
    c.box((mx - 1, my - 1, mx + 2, my + 2), N)
    c.box((mx, my, mx + 1, my + 1), (255, 244, 170, 255) if level < 3 else WHITE)
    return c


def headset(frame):
    """Headphones with a microphone, worn while the pet listens."""
    c, (x, y) = Canvas(), frame.head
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
    sheet = Image.new("RGBA", (W * COLS, H * rows), CLEAR)
    for i, cell in enumerate(cells):
        sheet.paste(cell.im, (i % COLS * W, i // COLS * H))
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

root = Path(__file__).resolve().parent.parent
manifest = (root / "characters/fox/character.toml").read_text()
for folder, A in ANIMALS.items():
    out = root / "characters" / folder
    out.mkdir(exist_ok=True)
    cells = frames()
    sheet = lay_out(cells)
    sheet.quantize(64).save(out / "sheet.png", optimize=True)
    # The same cells again for each brightness, one block below the other.
    glow = Image.new("RGBA", (sheet.width, sheet.height * 3), CLEAR)
    for level in (1, 2, 3):
        glow.paste(lay_out([lamp(f, level) for f in cells]), (0, (level - 1) * sheet.height))
    glow.save(out / "lamp.png", optimize=True)
    lay_out([headset(f) for f in cells]).save(out / "headset.png", optimize=True)
    heads, tails, metal = COINS[folder]
    coin(heads, tails, metal).save(out / "coin.png", optimize=True)
    if folder != "fox":  # The poses are the same, so the timing is too.
        (out / "character.toml").write_text(manifest.replace('name = "Fox"', f'name = "{A.name}"', 1))
    print(f"{A.name}: {len(cells)} frames")

A = ANIMALS["fox"]
icon = Image.new("RGBA", (256, 256), CLEAR)
big = stand().im.resize((W * 7, H * 7), Image.NEAREST)
icon.paste(big, ((256 - W * 7) // 2, (256 - H * 7) // 2))
icon.save(root / "packaging/deskpet.png", optimize=True)
