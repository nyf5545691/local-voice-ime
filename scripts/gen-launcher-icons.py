#!/usr/bin/env python3
"""Generate the legacy launcher PNGs from the same geometry as the adaptive
icon vectors (ic_launcher_foreground.xml), so both stay consistent.

Design: diagonal teal gradient background; a white capsule microphone over a
cradle arc, with sound-wave arcs on both sides (classic voice-assistant look).
The debug variant uses a yellow microphone.

Usage: python scripts/gen-launcher-icons.py
Writes mipmap-*/ic_launcher*.png for mdpi..xxxhdpi.
"""

import math
from pathlib import Path

from PIL import Image, ImageDraw

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
SS = 4  # supersampling factor for antialiasing

# background gradient corners
C0 = (0x00, 0x89, 0x7B)  # top-left teal
C1 = (0x00, 0x4D, 0x40)  # bottom-right dark teal

WHITE = (255, 255, 255, 255)
WHITE_60 = (255, 255, 255, 153)
YELLOW = (0xFF, 0xD5, 0x4F, 255)
YELLOW_60 = (0xFF, 0xD5, 0x4F, 153)

# geometry in the 108x108 adaptive-icon viewport: capsule microphone with
# sound-wave bars on both sides (classic voice-assistant look)
MIC = (44, 28, 64, 56)  # capsule bounds, corner radius 10
WAVES = [(20, 18), (26, 10)]  # (center offset from x=54, bar height), centered on y=42
WAVE_W = 3.6  # sound-wave bar width


def rounded_gradient(size, radius_frac, inset_frac):
    """Diagonal teal gradient clipped to a rounded rectangle."""
    s = size * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    # gradient: project (x, y) on the diagonal
    grad = Image.new("RGB", (256, 256))
    px = grad.load()
    for y in range(256):
        for x in range(256):
            t = (x + y) / 510
            px[x, y] = tuple(round(a + (b - a) * t) for a, b in zip(C0, C1))
    grad = grad.resize((s, s), Image.BILINEAR)
    img.paste(grad, (0, 0))
    inset = round(s * inset_frac)
    radius = round(s * radius_frac)
    mask = Image.new("L", (s, s), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [inset, inset, s - 1 - inset, s - 1 - inset], radius=radius, fill=255
    )
    img.putalpha(mask)
    return img


def draw_fg(draw, scale, mic_color, wave_color):
    """Capsule microphone with sound-wave bars on both sides."""
    # microphone capsule
    draw.rounded_rectangle(
        [MIC[0] * scale, MIC[1] * scale, MIC[2] * scale, MIC[3] * scale],
        radius=10 * scale, fill=mic_color,
    )
    # sound-wave bars, fading towards the outside
    cy = 42
    ww = WAVE_W * scale
    for i, (dx, height) in enumerate(WAVES):
        color = wave_color if i == 0 else (
            wave_color[0], wave_color[1], wave_color[2], wave_color[3] * 2 // 3
        )
        for sign in (-1, 1):
            x = (54 + sign * dx) * scale
            y0, y1 = (cy - height / 2) * scale, (cy + height / 2) * scale
            draw.rounded_rectangle([x - ww / 2, y0, x + ww / 2, y1], radius=ww / 2, fill=color)


def make_icon(size, mic_color, wave_color, round_shape=False):
    img = rounded_gradient(size, radius_frac=0.0 if round_shape else 0.20, inset_frac=0.05)
    s = size * SS
    fg = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    draw_fg(ImageDraw.Draw(fg), s / 108, mic_color, wave_color)
    img.alpha_composite(fg)
    return img.resize((size, size), Image.LANCZOS)


def main():
    for density, size in DENSITIES.items():
        out = RES / f"mipmap-{density}"
        out.mkdir(exist_ok=True)
        variants = {
            "ic_launcher.png": (WHITE, WHITE_60, False),
            "ic_launcher_debug.png": (YELLOW, YELLOW_60, False),
            "ic_launcher_round.png": (WHITE, WHITE_60, True),
            "ic_launcher_round_debug.png": (YELLOW, YELLOW_60, True),
        }
        for name, (mic, wave, rnd) in variants.items():
            make_icon(size, mic, wave, rnd).save(out / name)
        print(f"{density}: {size}px done")


if __name__ == "__main__":
    main()
