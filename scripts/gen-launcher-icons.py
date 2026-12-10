#!/usr/bin/env python3
"""Generate the legacy launcher PNGs from the same geometry as the adaptive
icon vectors (ic_launcher_foreground.xml), so both stay consistent.

Design (iFlytek-inspired): a diagonal tech-blue gradient background, a white
speech bubble with a tail in the lower left, and a blue capsule microphone
with sound-wave bars inside the bubble. The debug variant uses a yellow bubble.

Usage: python scripts/gen-launcher-icons.py
Writes mipmap-*/ic_launcher*.png for mdpi..xxxhdpi.
"""

from pathlib import Path

from PIL import Image, ImageDraw

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
SS = 4  # supersampling factor for antialiasing

# background gradient corners (tech blue, iFlytek-inspired)
C0 = (0x2F, 0xA7, 0xFF)  # top-left light blue
C1 = (0x0A, 0x5A, 0xDB)  # bottom-right deep blue

BLUE = (0x0A, 0x5A, 0xDB, 255)  # microphone inside the bubble
BLUE_60 = (0x0A, 0x5A, 0xDB, 153)
BUBBLE = (255, 255, 255, 255)
BUBBLE_DEBUG = (0xFF, 0xD5, 0x4F, 255)

# geometry in the 108x108 adaptive-icon viewport
BUBBLE_RECT = (22, 26, 86, 70)  # speech bubble, corner radius 14
MIC = (48, 36, 60, 56)  # microphone capsule, corner radius 6
WAVES = [(11, 14)]  # (center offset from x=54, bar height), centered on y=46
WAVE_W = 3.2


def rounded_gradient(size, radius_frac, inset_frac):
    """Diagonal blue gradient clipped to a rounded rectangle."""
    s = size * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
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


def draw_fg(draw, scale, bubble_color, mic_color, wave_color):
    """Speech bubble with a blue microphone and sound-wave bars inside."""
    x0, y0, x1, y1 = (v * scale for v in BUBBLE_RECT)
    r = 14 * scale
    # tail: drawn first, the bubble covers its top edge
    draw.polygon(
        [(33 * scale, 66 * scale), (29 * scale, 82 * scale), (52 * scale, 69 * scale)],
        fill=bubble_color,
    )
    # bubble body
    draw.rounded_rectangle([x0, y0, x1, y1], radius=r, fill=bubble_color)
    # microphone capsule
    draw.rounded_rectangle(
        [MIC[0] * scale, MIC[1] * scale, MIC[2] * scale, MIC[3] * scale],
        radius=6 * scale, fill=mic_color,
    )
    # sound-wave bars on both sides of the capsule
    ww = WAVE_W * scale
    cy = 46
    for dx, height in WAVES:
        for sign in (-1, 1):
            x = (54 + sign * dx) * scale
            yy0, yy1 = (cy - height / 2) * scale, (cy + height / 2) * scale
            draw.rounded_rectangle(
                [x - ww / 2, yy0, x + ww / 2, yy1], radius=ww / 2, fill=wave_color
            )


def make_icon(size, bubble_color, round_shape=False):
    img = rounded_gradient(size, radius_frac=0.0 if round_shape else 0.20, inset_frac=0.05)
    s = size * SS
    fg = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    draw_fg(
        ImageDraw.Draw(fg), s / 108,
        bubble_color, BLUE, BLUE_60,
    )
    img.alpha_composite(fg)
    return img.resize((size, size), Image.LANCZOS)


def main():
    for density, size in DENSITIES.items():
        out = RES / f"mipmap-{density}"
        out.mkdir(exist_ok=True)
        variants = {
            "ic_launcher.png": (BUBBLE, False),
            "ic_launcher_debug.png": (BUBBLE_DEBUG, False),
            "ic_launcher_round.png": (BUBBLE, True),
            "ic_launcher_round_debug.png": (BUBBLE_DEBUG, True),
        }
        for name, (bubble, rnd) in variants.items():
            make_icon(size, bubble, rnd).save(out / name)
        print(f"{density}: {size}px done")


if __name__ == "__main__":
    main()
