#!/usr/bin/env python3
"""Generate the legacy launcher PNGs from the same geometry as the adaptive
icon vectors (ic_launcher_foreground.xml), so both stay consistent.

Design (iFlytek-inspired, "tech blue & white"): a soft white-to-light-blue
vertical gradient background, a flat microphone with a vertical blue gradient
(capsule head, bowl, stem, base) and sound-wave bars on both sides. The debug
variant uses an amber microphone gradient.

Usage: python scripts/gen-launcher-icons.py
Writes mipmap-*/ic_launcher*.png for mdpi..xxxhdpi.
"""

from pathlib import Path

from PIL import Image, ImageDraw

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
SS = 4  # supersampling factor for antialiasing

# background gradient (white top -> light blue bottom), matches the vector
BG_TOP = (0xFD, 0xFE, 0xFF)
BG_BOTTOM = (0xCF, 0xE1, 0xF7)

# microphone gradient (vertical), matches the vector
MIC_TOP = (0x41, 0xB3, 0xFF)
MIC_BOTTOM = (0x16, 0x68, 0xE4)
MIC_DEBUG_TOP = (0xFF, 0xC2, 0x4D)
MIC_DEBUG_BOTTOM = (0xF5, 0x9E, 0x0B)

# sound-wave gradient
WAVE_TOP = (0x63, 0xC1, 0xFF)
WAVE_BOTTOM = (0x3F, 0x8C, 0xEF)
WAVE_DEBUG_TOP = (0xFF, 0xD3, 0x7A)
WAVE_DEBUG_BOTTOM = (0xF5, 0xA6, 0x23)


def lerp_color(t, c0, c1):
    return tuple(round(a + (b - a) * t) for a, b in zip(c0, c1))


def v_gradient(size, y0, y1, c0, c1):
    """Vertical gradient strip covering [y0, y1] in the 108 viewport."""
    s = size * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    grad = Image.new("RGB", (1, 256))
    px = grad.load()
    for y in range(256):
        px[0, y] = lerp_color(y / 255.0, c0, c1)
    grad = grad.resize((s, s), Image.BILINEAR)
    img.paste(grad, (0, 0))
    return img


def rounded_gradient_background(size, radius_frac, inset_frac):
    """White-to-light-blue vertical gradient clipped to a rounded rectangle."""
    s = size * SS
    img = v_gradient(size, 0, 108, BG_TOP, BG_BOTTOM)
    inset = round(s * inset_frac)
    radius = round(s * radius_frac)
    mask = Image.new("L", (s, s), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [inset, inset, s - 1 - inset, s - 1 - inset], radius=radius, fill=255
    )
    img.putalpha(mask)
    return img


def make_icon(size, debug=False, round_shape=False):
    mic_c0, mic_c1 = (MIC_DEBUG_TOP, MIC_DEBUG_BOTTOM) if debug else (MIC_TOP, MIC_BOTTOM)
    wave_c0, wave_c1 = (WAVE_DEBUG_TOP, WAVE_DEBUG_BOTTOM) if debug else (WAVE_TOP, WAVE_BOTTOM)
    s = size * SS
    unit = s / 108.0

    img = rounded_gradient_background(size, radius_frac=0.0 if round_shape else 0.20, inset_frac=0.05)

    # microphone shape mask
    mask = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(mask)

    # capsule head: x 46..62, y 30..52, fully rounded (r=8)
    d.rounded_rectangle([46 * unit, 30 * unit, 62 * unit, 52 * unit], radius=8 * unit, fill=255)
    # bowl: x 44..64, straight top at y56, semicircular bottom reaching y72
    d.rectangle([44 * unit, 56 * unit, 64 * unit, 62 * unit], fill=255)
    d.pieslice([44 * unit, 52 * unit, 64 * unit, 72 * unit], 0, 180, fill=255)
    # stem: x 52.5..55.5, y 72..78
    d.rectangle([52.5 * unit, 70 * unit, 55.5 * unit, 78 * unit], fill=255)
    # base: x 47.5..60.5, y 78..81, rounded r=1.5
    d.rounded_rectangle([46 * unit, 78 * unit, 62 * unit, 81 * unit], radius=1.5 * unit, fill=255)
    # sound-wave bars (r=2.25 caps)
    bars = [
        (37.75, 42, 42.25, 54),   # inner left
        (65.75, 42, 70.25, 54),   # inner right
        (30.75, 38, 35.25, 58),   # outer left
        (72.75, 38, 77.25, 58),   # outer right
    ]
    for x0, y0, x1, y1 in bars:
        d.rounded_rectangle([x0 * unit, y0 * unit, x1 * unit, y1 * unit], radius=2.25 * unit, fill=255)

    # paint the microphone through its mask
    mic_grad = v_gradient(size, 30, 81, mic_c0, mic_c1)
    img.paste(mic_grad, (0, 0), mask)

    # paint the wave bars through their mask
    wave_mask = Image.new("L", (s, s), 0)
    dw = ImageDraw.Draw(wave_mask)
    for x0, y0, x1, y1 in bars:
        dw.rounded_rectangle([x0 * unit, y0 * unit, x1 * unit, y1 * unit], radius=2.25 * unit, fill=255)
    wave_grad = v_gradient(size, 38, 58, wave_c0, wave_c1)
    img.paste(wave_grad, (0, 0), wave_mask)

    return img.resize((size, size), Image.LANCZOS)


def main():
    for density, size in DENSITIES.items():
        out = RES / f"mipmap-{density}"
        out.mkdir(exist_ok=True)
        variants = {
            "ic_launcher.png": False,
            "ic_launcher_debug.png": True,
        }
        for name, dbg in variants.items():
            make_icon(size, dbg, round_shape=False).save(out / name)
            make_icon(size, dbg, round_shape=True).save(out / name.replace(".png", "_round.png"))
        print(f"{density}: {size}px done")


if __name__ == "__main__":
    main()
