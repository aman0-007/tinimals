#!/usr/bin/env python3
"""Draws characters/fox/sheet.png and the app icon. Needs Pillow.

Edit and re-run to change the fox. FRAMES at the bottom gives the order that
characters/fox/character.toml refers to.
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

W, H, COLS = 36, 30, 8
O, D, L = (232, 119, 46, 255), (190, 84, 32, 255), (250, 158, 84, 255)
C, K, N = (255, 240, 220, 255), (62, 36, 38, 255), (30, 20, 28, 255)
P, Z, WHITE = (244, 150, 150, 255), (150, 190, 255, 255), (255, 255, 255, 255)
SILVER, PALE_GOLD = (206, 212, 224, 255), (255, 240, 150, 255)
STRAP = (70, 84, 120, 255)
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


def tail(c, y, sway=0, x=0):
    """sway moves the tip down (+) or up (-)."""
    s = y + sway
    c.poly([(x + 11, y + 3), (x + 6, y + 2), (x + 2, s - 3), (x + 3, s - 7),
            (x + 7, s - 5), (x + 9, y - 1), (x + 13, y)], O)
    c.poly([(x + 2, s - 3), (x + 3, s - 7), (x + 7, s - 5), (x + 5, s - 2)], C)
    c.d.line([(x + 6, y + 2), (x + 11, y + 3)], fill=D)


def sorted_box(x0, y0, x1, y1): return min(x0, x1), y0, max(x0, x1), y1


def head(c, x, y, eye="open", mouth=False, droop=False):
    """x, y: top left of the 14 x 11 face."""
    c.head = (x, y)
    for ex, side in ((x + 1, -1), (x + 12, 1)) if droop else ():  # ears out to the sides
        c.poly([(ex, y + 1), (ex + 4 * side, y + 1), (ex + 5 * side, y + 5), (ex, y + 5)], O)
        c.box(sorted_box(ex + 4 * side, y + 3, ex + 5 * side, y + 5), K)
        c.px(ex + 2 * side, y + 3, P); c.px(ex + 3 * side, y + 3, P)
    for ex in () if droop else (x + 1, x + 9):  # ears
        c.poly([(ex, y + 3), (ex + 1, y - 4), (ex + 4, y + 2)], O)
        c.px(ex + 1, y - 4, K); c.px(ex + 1, y - 3, K)
        c.px(ex + 2, y - 1, P); c.px(ex + 2, y, P)
    c.oval((x, y, x + 13, y + 10), O)
    if droop:
        c.d.line([(x, y + 2), (x, y + 5)], fill=D); c.d.line([(x + 13, y + 2), (x + 13, y + 5)], fill=D)
    c.d.line([(x + 4, y + 1), (x + 9, y + 1)], fill=L)
    c.oval((x + 1, y + 6, x + 6, y + 10), C)
    c.oval((x + 8, y + 6, x + 13, y + 10), C)
    c.box((x + 5, y + 7, x + 10, y + 10), C)
    c.box((x + 7, y + 7, x + 8, y + 7), N)
    if mouth:
        c.box((x + 6, y + 8, x + 9, y + 10), N); c.box((x + 7, y + 10, x + 8, y + 10), P)
    c.px(x + 2, y + 8, P); c.px(x + 12, y + 8, P)
    for ex in (x + 4, x + 10):
        if eye == "open":
            c.box((ex, y + 4, ex + 1, y + 6), N); c.px(ex + 1, y + 4, WHITE)
        elif eye == "shut":
            c.box((ex - 1, y + 6, ex + 1, y + 6), N)
        elif eye == "half":
            c.box((ex, y + 5, ex + 1, y + 6), N)
        elif eye == "glad":
            c.px(ex - 1, y + 6, N); c.px(ex, y + 5, N); c.px(ex + 1, y + 6, N)
        else:  # wide
            c.box((ex - 1, y + 3, ex + 1, y + 6), WHITE); c.box((ex, y + 4, ex + 1, y + 5), N)


def leg(c, x, top, bottom, far=False, shift=0):
    mid = (top + bottom) // 2
    c.box((x, top, x + 2, mid), D if far else O)
    c.box((x + shift, mid, x + 2 + shift, bottom), K)


def stand(bob=0, eye="open", sway=0, legs=((0, 0),) * 4, nod=0):
    c, b = Canvas(), bob
    tail(c, 18 + b, sway)
    for (x, far), (shift, lift) in zip(((13, 1), (23, 1), (10, 0), (20, 0)), legs):
        leg(c, x, 21, 28 - lift, far, shift)
    c.oval((8, 14 + b, 25, 24 + b), O)
    c.oval((12, 20 + b, 23, 24 + b), C)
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
    c.oval((5, 18 - breath, 28, 28), O)
    c.d.arc((8, 19 - breath, 26, 28), 190, 330, fill=L)
    head(c, 18, 18, "shut")
    c.poly([(5, 24), (7, 28), (20, 28), (20, 26), (12, 24)], D)
    c.poly([(16, 26), (16, 28), (21, 28), (21, 27)], C)
    c.outline()
    x, y = 26 + z, 9 - 2 * z
    for dx, dy in ((0, 0), (1, 0), (2, 0), (3, 0), (2, 1), (1, 2), (0, 3), (1, 3), (2, 3), (3, 3)):
        c.px(x + dx, y + dy, Z)
    return c


def dangle(s, kick):
    c = Canvas()
    c.poly([(14, 21), (8 - s, 23), (5 - s, 28), (9 - s, 28), (13, 25)], O)
    c.poly([(6 - s, 26), (5 - s, 28), (9 - s, 28), (9 - s, 26)], C)
    c.oval((12, 12, 23, 25), O)
    c.oval((15, 14, 21, 24), C)
    for x, k in ((13, kick), (20, -kick)):
        c.box((x + s, 23, x + 2 + s, 25), O); c.box((x + s + k, 26, x + 2 + s + k, 28), K)
        c.box((x - s, 15, x + 1 - s, 19), K)
    head(c, 11, 5, "wide")
    return c.outline()


def fall(i):
    legs = ((-2, 2), (2, 2), (-2, 1), (2, 1)) if i else ((-1, 1), (3, 1), (-3, 2), (1, 2))
    return stand(-2, "wide", -2 + i, legs)


def land(squash):
    c, s = Canvas(), squash
    tail(c, 20 + s, 2)
    for x in (8, 13, 21, 25):
        c.box((x, 26, x + 3, 28), K)
    c.oval((7 - s // 3, 15 + s, 26 + s // 3, 26 + s // 3), O)
    c.oval((11, 21 + s // 2, 23, 26 + s // 3), C)
    head(c, 19, 11 + s, "shut")
    return c.outline()


def sit(breath=0, eye="open", tip=0, paw=None, mouth=False, nod=0, droop=False):
    """Sitting upright. paw: how far a front paw is raised, for washing."""
    c = Canvas()
    c.poly([(12, 28), (5, 28), (1, 25 - tip), (2, 21 - tip), (6, 22 - tip), (7, 24), (13, 23)], O)
    c.poly([(1, 25 - tip), (2, 21 - tip), (6, 22 - tip), (5, 25 - tip)], C)
    c.oval((8, 17 - breath, 21, 28), O)          # haunch
    c.poly([(12, 18), (18, 12), (25, 14), (25, 27), (14, 27)], O)
    c.poly([(20, 16), (25, 16), (25, 23), (22, 24)], C)
    c.d.arc((9, 19, 18, 28), 200, 330, fill=D)
    c.box((13, 27, 18, 28), K)                   # hind paw
    c.box((21, 21, 23, 25), O); c.box((21, 26, 23, 28), K)
    if paw is None:
        c.box((24, 21, 26, 25), D); c.box((24, 26, 26, 28), K)
    head(c, 17, 7 - breath + nod, eye, mouth, droop)
    if paw is not None:
        c.box((26, 19 - paw, 28, 21), O); c.box((26, 16 - paw, 28, 18 - paw), K)
    return c.outline()


def eat(bite):
    """Sitting with a small battery between the paws, a bite gone at a time."""
    c = sit(0, "glad" if bite else "half", mouth=not bite, nod=1)
    x, y = 24, 18 + bite
    c.box((x, y, x + 6, y + 9), N)
    c.box((x + 2, y - 1, x + 4, y - 1), N)
    c.box((x + 1, y + 1, x + 5, y + 8), GREEN)
    c.box((x + 1, y + 1, x + 2, y + 8), PALE)
    c.box((x - 1, y + 5, x + 1, y + 7), K)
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
    c.box((x - 1, y + 7, x + 2, y + 9), K)       # paw under it
    c.px(x + 1, y + 1, (232, 60, 60, 255))
    if flash:
        for dx, dy in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2), (0, -3), (0, 3),
                       (3, 0), (-3, 0), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            c.px(x + 7 + dx, y - 3 + dy, WHITE if abs(dx) + abs(dy) < 2 else PALE_GOLD)
    return c


def stretch(i):
    """Front low, rump up: 0 eases in, 1 is the full stretch, 2 wags."""
    c, low = Canvas(), (2, 5, 5)[i]
    tail(c, 16, (0, -2, 0)[i])
    leg(c, 13, 20, 28, True); leg(c, 10, 20, 28)
    c.poly([(8, 16), (13, 13), (19, 15 + low), (26, 20 + low // 2), (25, 26), (18, 25), (9, 23)], O)
    c.poly([(13, 23), (20, 23 + low // 3), (24, 26), (18, 25)], C)
    c.box((22, 26, 30 + low // 2, 28), K)
    head(c, 19, 10 + low, "shut" if i else "half")
    return c.outline()


FRAMES = [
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


def lay_out(cells):
    rows = math.ceil(len(cells) / COLS)
    sheet = Image.new("RGBA", (W * COLS, H * rows), CLEAR)
    for i, cell in enumerate(cells):
        sheet.paste(cell.im, (i % COLS * W, i // COLS * H))
    return sheet


sheet = lay_out(FRAMES)
root = Path(__file__).resolve().parent.parent
sheet.quantize(64).save(root / "characters/fox/sheet.png", optimize=True)
# The same cells again for each brightness, one block below the other.
lamps = [lay_out([lamp(f, level) for f in FRAMES]) for level in (1, 2, 3)]
glow = Image.new("RGBA", (sheet.width, sheet.height * 3), CLEAR)
for i, block in enumerate(lamps):
    glow.paste(block, (0, i * sheet.height))
glow.save(root / "characters/fox/lamp.png", optimize=True)

icon = Image.new("RGBA", (256, 256), CLEAR)
big = FRAMES[0].im.resize((W * 7, H * 7), Image.NEAREST)
icon.paste(big, ((256 - W * 7) // 2, (256 - H * 7) // 2))
icon.save(root / "packaging/deskpet.png", optimize=True)
print(len(FRAMES), "frames,", (root / "characters/fox/sheet.png").stat().st_size, "bytes")
