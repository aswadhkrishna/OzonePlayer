#!/usr/bin/env python3
"""Prepare OzonePlayer promo video logo assets from public/logo-source.png.

Generates (overwriting):
  - public/logo-icon.png       (512x512 rounded-squircle RGBA icon)
  - public/logo-mark-white.png (512x512 Warm Ivory waveform mark, transparent bg)
  - public/logo-mark-dark.png  (512x512 Obsidian waveform mark, transparent bg)

Includes a strict sanity check that rejects the legacy glossy black music-note icon.
Requires only Pillow (PIL).
"""

from __future__ import annotations

import shutil
import sys
from pathlib import Path
from PIL import Image

ROOT_DIR = Path(__file__).resolve().parent.parent
PUBLIC_DIR = ROOT_DIR / "public"
SOURCE_PATH = PUBLIC_DIR / "logo-source.png"
OUT_ICON = PUBLIC_DIR / "logo-icon.png"
OUT_MARK_WHITE = PUBLIC_DIR / "logo-mark-white.png"
OUT_MARK_DARK = PUBLIC_DIR / "logo-mark-dark.png"

OUT_SIZE = 512
WHITE_RGB = (245, 241, 235)   # Warm Ivory #F5F1EB
DARK_RGB = (7, 7, 9)          # Warm Obsidian #070709


def get_pixels(img: Image.Image) -> list[tuple[int, int, int, int]]:
    if hasattr(img, "get_flattened_data"):
        return list(img.get_flattened_data())
    return list(img.getdata())


def verify_lime_waveform_icon(img: Image.Image) -> tuple[tuple[int, int, int], float]:
    """Ensure source is the bright chartreuse-lime squircle, not the old black icon."""
    w, h = img.size
    crop = img.crop((w // 4, h // 4, (3 * w) // 4, (3 * h) // 4)).resize((96, 96))
    opaque = [p[:3] for p in get_pixels(crop) if p[3] > 180]
    if not opaque:
        raise SystemExit("ERROR: logo-source.png interior is fully transparent.")

    bright_lime = [
        p for p in opaque
        if p[1] >= 190 and p[0] >= 120 and p[2] <= 80
    ]
    lime_ratio = len(bright_lime) / len(opaque)
    if lime_ratio < 0.35:
        avg_r = sum(p[0] for p in opaque) / len(opaque)
        avg_g = sum(p[1] for p in opaque) / len(opaque)
        avg_b = sum(p[2] for p in opaque) / len(opaque)
        raise SystemExit(
            f"ERROR: logo-source.png failed chartreuse-lime sanity check! "
            f"Only {lime_ratio*100:.1f}% lime pixels (avg RGB: {avg_r:.1f}, {avg_g:.1f}, {avg_b:.1f}). "
            f"Expected the bright lime waveform squircle (ozone-icon-lime-512.png), not the old black music-note icon."
        )

    med_r = sorted(p[0] for p in bright_lime)[len(bright_lime) // 2]
    med_g = sorted(p[1] for p in bright_lime)[len(bright_lime) // 2]
    med_b = sorted(p[2] for p in bright_lime)[len(bright_lime) // 2]
    return (med_r, med_g, med_b), lime_ratio


def extract_waveform_mark(src_rgba: Image.Image, target_rgb: tuple[int, int, int]) -> Image.Image:
    """Extract the dark waveform mark cleanly using smooth luminance alpha matting."""
    w, h = src_rgba.size
    px = get_pixels(src_rgba)
    out = Image.new("RGBA", (w, h))
    out_data: list[tuple[int, int, int, int]] = []
    tr, tg, tb = target_rgb

    for r, g, b, a in px:
        if a < 16:
            out_data.append((tr, tg, tb, 0))
            continue
        # Relative luminance; background lime has high lum (~200+), black waveform has low lum (~0..40)
        lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
        # Smooth ramp between 32 (full mark) and 170 (transparent lime background)
        if lum >= 170:
            mark_a = 0
        elif lum <= 32:
            mark_a = a
        else:
            t = (170.0 - lum) / (170.0 - 32.0)
            mark_a = int(round(a * max(0.0, min(1.0, t))))
        out_data.append((tr, tg, tb, mark_a))

    out.putdata(out_data)
    return out


def main() -> None:
    if not SOURCE_PATH.is_file():
        # If invoked before copying, provide a crystal-clear actionable message
        raise SystemExit(
            f"ERROR: {SOURCE_PATH} not found. Copy the real lime waveform icon "
            f"(e.g. ozone-app-icons/branding/ozone-icon-lime-512.png) to {SOURCE_PATH}."
        )

    src = Image.open(SOURCE_PATH).convert("RGBA")
    lime_rgb, lime_ratio = verify_lime_waveform_icon(src)
    lime_hex = f"#{lime_rgb[0]:02X}{lime_rgb[1]:02X}{lime_rgb[2]:02X}"

    if src.size != (OUT_SIZE, OUT_SIZE):
        icon = src.resize((OUT_SIZE, OUT_SIZE), Image.Resampling.LANCZOS)
    else:
        icon = src.copy()

    icon.save(OUT_ICON, format="PNG", optimize=True)

    mark_white = extract_waveform_mark(icon, WHITE_RGB)
    mark_white.save(OUT_MARK_WHITE, format="PNG", optimize=True)

    mark_dark = extract_waveform_mark(icon, DARK_RGB)
    mark_dark.save(OUT_MARK_DARK, format="PNG", optimize=True)

    print(
        f"[prepare-logo] OK: verified bright lime squircle {lime_hex} "
        f"({lime_ratio*100:.1f}% lime interior, source {src.size[0]}x{src.size[1]})"
    )
    for p in (OUT_ICON, OUT_MARK_WHITE, OUT_MARK_DARK):
        print(f"[prepare-logo]   wrote {p.relative_to(ROOT_DIR)} ({p.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
