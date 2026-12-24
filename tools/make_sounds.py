#!/usr/bin/env python3
"""Makes the sound of each animal's special move, signature.wav in characters/. Needs only Python."""
import array
import math
import random
import wave
from pathlib import Path

RATE = 22_050
LOUDEST = 0.35  # soft, next to other sounds of the phone
TAU = 2 * math.pi


def render(seconds, tone):
    """tone(t, noise) gives the sample at time t; its peak is brought to LOUDEST."""
    noise = random.Random(7)
    samples = [tone(i / RATE, noise.uniform(-1, 1)) for i in range(int(seconds * RATE))]
    peak = max(map(abs, samples))
    fade = int(0.02 * RATE)
    for i in range(fade):
        samples[-1 - i] *= i / fade
    return array.array("h", (int(s / peak * LOUDEST * 32767) for s in samples))


def smooth(tone, amount):
    """Takes the hiss off."""
    last = 0.0

    def smoothed(t, noise):
        nonlocal last
        last += (tone(t, noise) - last) * amount
        return last
    return smoothed


def hump(t, start, end):
    """Swells from start to end and dies away."""
    return math.sin(math.pi * (t - start) / (end - start)) if start < t < end else 0.0


def yip(t, _):
    out = 0.0
    for start in (0.05, 0.3):
        age = t - start
        if 0 < age < 0.16:
            out += hump(age, 0, 0.16) * math.sin(TAU * (620 * age + 1900 * age * age))
    return out


def tumble(t, noise):
    out = 0.0
    for i in range(6):
        age = t - 0.05 - i * 0.24
        if age > 0:
            out += math.exp(-age * 22) * (math.sin(TAU * (150 - 10 * i) * age) + 0.25 * noise)
    return out


def roar(t, noise):
    swell = hump(t, 0.35, 1.9) ** 0.6 if 0.35 < t < 1.9 else 0.0
    pitch = 95 - 22 * t
    growl = sum(math.sin(TAU * pitch * k * t) / k for k in range(1, 9))
    return swell * (growl * (0.65 + 0.35 * math.sin(TAU * 27 * t)) + 0.8 * noise)


def crackle(t, noise):
    out = 0.0
    for i, start in enumerate((0.4, 0.55, 0.62, 0.85, 1.0, 1.15, 1.3)):
        age = t - start
        if age > 0:
            out += math.exp(-age * 45) * (noise + 0.6 * math.sin(TAU * (900 + 170 * i) * age))
    return out


def whoosh(t, noise):
    flicker = 0.8 + 0.2 * math.sin(TAU * 13 * t)
    return hump(t, 0.4, 1.7) * flicker * noise


def boing(t, _):
    age = t % 0.44
    wobble = 240 + 260 * age + 60 * math.sin(TAU * 17 * age)
    return math.exp(-age * 7) * math.sin(TAU * wobble * age)


def contraption(t, noise):
    """A few ratchet clicks, then a small motor starting up."""
    out = 0.0
    for start in (0.1, 0.2, 0.3, 0.4):
        age = t - start
        if age > 0:
            out += math.exp(-age * 70) * (0.8 * noise + math.sin(TAU * 1400 * age))
    if t > 0.6:
        age = t - 0.6
        out += 0.5 * hump(age, 0, 1.3) * math.sin(TAU * (140 * age + 160 * age * age) + 2 * math.sin(TAU * 32 * age))
    return out


def ticking(t, _):
    """Ticks that come faster and faster, then a rising chime."""
    out, start = 0.0, 0.05
    for i in range(9):
        age = t - start
        if age > 0:
            out += math.exp(-age * 60) * math.sin(TAU * (1500 if i % 2 else 1150) * age)
        start += 0.2 * 0.86 ** i
    for i, pitch in enumerate((523, 784, 1175)):
        age = t - 1.2 - i * 0.09
        if age > 0:
            out += 0.6 * math.exp(-age * 7) * math.sin(TAU * pitch * age)
    return out


def shimmer(t, _):
    """A run of small bells, as when a wand is waved."""
    out = 0.0
    for i, pitch in enumerate((880, 1109, 1319, 1661, 1976, 2217, 2637)):
        age = t - 0.1 - i * 0.07
        if age > 0:
            out += math.exp(-age * 6) * (math.sin(TAU * pitch * age) + 0.3 * math.sin(TAU * 2.76 * pitch * age))
    return out


def whistle(t, noise):
    """Whistles three notes, sliding from one to the next."""
    out, notes = 0.0, ((0.0, 0.28, 1050, 1320), (0.34, 0.26, 1320, 1180), (0.68, 0.6, 1180, 1580))
    for start, length, low, high in notes:
        age = t - start
        if 0 < age < length:
            pitch = low + (high - low) * min(1, age / length * 1.6)
            out += hump(age, 0, length) * (math.sin(TAU * pitch * age + 0.3 * math.sin(TAU * 6 * age)) + 0.06 * noise)
    return out


def binky(t, _):
    """Hops on soft ground, each a little higher, with a happy squeak on top."""
    out = 0.0
    for i, start in enumerate((0.05, 0.35, 0.65, 0.95)):
        age = t - start
        if age > 0:
            out += math.exp(-age * 26) * math.sin(TAU * (90 + 12 * i) * age)
        if 0.06 < age < 0.2:
            out += 0.45 * hump(age - 0.06, 0, 0.14) * math.sin(TAU * (1300 + 170 * i + 2600 * (age - 0.06)) * (age - 0.06))
    return out


SOUNDS = {
    "fox": (0.6, yip),
    "panda": (1.5, tumble),
    "lion": (2.0, smooth(roar, 0.25)),
    "stormy": (1.6, crackle),
    "ember": (1.8, smooth(whoosh, 0.18)),
    "rusty": (2.2, boing),
    "gizmo": (2.0, contraption),
    "tocky": (1.9, ticking),
    "pockets": (1.5, shimmer),
    "benny": (1.5, whistle),
    "clover": (1.4, binky),
}

for animal, (seconds, tone) in SOUNDS.items():
    out = Path(__file__).resolve().parent.parent / "characters" / animal / "signature.wav"
    with wave.open(str(out), "wb") as file:
        file.setparams((1, 2, RATE, 0, "NONE", ""))
        file.writeframes(render(seconds, tone).tobytes())
    print(out.name, animal, out.stat().st_size)
