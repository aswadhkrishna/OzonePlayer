#!/usr/bin/env python3
# Usage: pip install pillow && python3 scripts/frame_screenshots.py
# Drop raw Android screenshots in docs/assets/raw/ to generate framed cards in docs/assets/showcase/
# plus a wide 3-phone fanned hero-collage.png (override paths with --input / --output / --no-text).
"""Termux-friendly Awwwards screenshot framer for Ozone Player."""

from __future__ import annotations

import argparse
import colorsys
import json
import sys
from pathlib import Path
from typing import Iterable

try:
    from PIL import Image, ImageDraw, ImageFilter, ImageFont
except ImportError:
    sys.stderr.write(
        "Error: Pillow is required. Install it in Termux with:\n"
        "  pip install pillow\n"
    )
    sys.exit(1)

# Ozone Player palette
BG_OBSIDIAN = (10, 8, 7)          # #0A0807
SURFACE_CARD = (20, 18, 16)       # #141210
TEXT_IVORY = (245, 241, 235)      # #F5F1EB
TEXT_STONE = (158, 150, 142)      # #9E968E
ACCENT_LIME = (200, 255, 61)      # #C8FF3D

SUPPORTED_EXTS = {".png", ".jpg", ".jpeg", ".webp"}

DEFAULT_CAPTIONS: dict[str, tuple[str, str]] = {
    "fullplayer": ("Full Player", "Lossless FLAC & Liquid Glass"),
    "lyrics_screen": ("Kinetic Lyrics", "Millisecond Word-by-Word Sync"),
    "main_screen": ("Home", "Quick Picks & Ambient Glass"),
    "queue": ("Smart Queue", "Dual-Deck Orchestration"),
    "artist_screen": ("Artist Stage", "Immersive Editorial Poster"),
    "artist_screen2": ("Fluid Header", "Morphing Collapse Physics"),
    "spotify": ("Spotify Mode", "Unified Feed & Library Sync"),
    "spotify_radio": ("Radio & Mixes", "Curated Discovery Streams"),
    "spotify_dailymix": ("Daily Mixes", "Cross-Script Deduplicated Lists"),
}

FONT_CANDIDATES = (
    "/system/fonts/Roboto-Bold.ttf",
    "/system/fonts/RobotoFlex-Regular.ttf",
    "/system/fonts/Roboto-Regular.ttf",
    "/system/fonts/RobotoStatic-Regular.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf",
)


def load_font(size: int, bold: bool = False) -> ImageFont.ImageFont:
    preferred = FONT_CANDIDATES if bold else FONT_CANDIDATES[1:] + FONT_CANDIDATES[:1]
    for path in preferred:
        if Path(path).is_file():
            try:
                font = ImageFont.truetype(path, size=size)
                # Set axes safely by name for variable RobotoFlex when supported
                if "Flex" in path and hasattr(font, "get_variation_axes") and hasattr(font, "set_variation_by_axes"):
                    try:
                        axes = font.get_variation_axes()
                        vals = []
                        for ax in axes:
                            name = ax.get("name", b"").decode("ascii", errors="ignore").lower()
                            if name == "optical size":
                                vals.append(max(ax["minimum"], min(ax["maximum"], size)))
                            elif name == "weight":
                                vals.append(700 if bold else 400)
                            elif name == "width":
                                vals.append(102 if bold else 100)
                            else:
                                vals.append(ax["default"])
                        font.set_variation_by_axes(vals)
                    except Exception:
                        pass
                return font
            except OSError:
                continue
    return ImageFont.load_default()


def sample_ambient_color(img: Image.Image) -> tuple[int, int, int]:
    """Sample a tasteful ambient glow color from the screenshot's dominant tones."""
    small = img.convert("RGB").resize((48, 96), Image.Resampling.BILINEAR)
    pixels = list(small.get_flattened_data() if hasattr(small, "get_flattened_data") else small.getdata())

    best_score = 0.0
    total_r = total_g = total_b = weight_sum = 0.0

    for r, g, b in pixels:
        rf, gf, bf = r / 255.0, g / 255.0, b / 255.0
        _, s, v = colorsys.rgb_to_hsv(rf, gf, bf)
        # Skip near-black, pure-white, and flat gray pixels
        if v < 0.14 or v > 0.96 or s < 0.16:
            continue
        w = (s ** 1.4) * (0.4 + v * 0.6)
        total_r += r * w
        total_g += g * w
        total_b += b * w
        weight_sum += w
        if w > best_score:
            best_score = w

    if weight_sum < 1.0:
        return ACCENT_LIME

    avg_r = total_r / weight_sum
    avg_g = total_g / weight_sum
    avg_b = total_b / weight_sum

    # Clamp saturation & brightness so the radial halo stays refined, never harsh neon
    h, s, v = colorsys.rgb_to_hsv(avg_r / 255.0, avg_g / 255.0, avg_b / 255.0)
    s = min(max(s, 0.32), 0.72)
    v = min(max(v, 0.55), 0.88)
    cr, cg, cb = colorsys.hsv_to_rgb(h, s, v)
    return (int(cr * 255), int(cg * 255), int(cb * 255))


def make_rounded_mask(size: tuple[int, int], radius: int, scale: int = 3) -> Image.Image:
    w, h = size
    hi = Image.new("L", (w * scale, h * scale), 0)
    draw = ImageDraw.Draw(hi)
    draw.rounded_rectangle(
        (0, 0, w * scale - 1, h * scale - 1),
        radius=radius * scale,
        fill=255,
    )
    return hi.resize((w, h), Image.Resampling.LANCZOS)


def make_radial_glow(
    size: tuple[int, int],
    center: tuple[float, float],
    radius_xy: tuple[float, float],
    color: tuple[int, int, int],
    peak_alpha: int = 92,
) -> Image.Image:
    """Fast radial glow rendered at 1/4 resolution and smoothly upscaled."""
    w, h = size
    sw, sh = max(1, w // 4), max(1, h // 4)
    cx, cy = center[0] / 4.0, center[1] / 4.0
    rx, ry = max(1.0, radius_xy[0] / 4.0), max(1.0, radius_xy[1] / 4.0)

    glow = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    px = glow.load()
    r, g, b = color
    for y in range(sh):
        dy = (y - cy) / ry
        dy2 = dy * dy
        for x in range(sw):
            dx = (x - cx) / rx
            d2 = dx * dx + dy2
            if d2 >= 1.0:
                continue
            falloff = (1.0 - d2) ** 2.2
            px[x, y] = (r, g, b, int(peak_alpha * falloff))
    return glow.resize((w, h), Image.Resampling.BICUBIC)


def build_device_mockup(
    screenshot: Image.Image,
    target_screen_height: int,
    screen_radius: int = 48,
    bezel: int = 16,
) -> Image.Image:
    """Return an RGBA image of the screenshot framed in obsidian/titanium glass."""
    src = screenshot.convert("RGBA")
    aspect = src.width / max(1, src.height)
    sw = max(1, int(round(target_screen_height * aspect)))
    sh = max(1, int(target_screen_height))
    screen = src.resize((sw, sh), Image.Resampling.LANCZOS)

    # Scale corner radius proportionally when building smaller collage phones
    scaled_radius = max(12, int(round(screen_radius * (sh / 1180.0))))
    screen_mask = make_rounded_mask((sw, sh), scaled_radius)

    outer_w = sw + bezel * 2
    outer_h = sh + bezel * 2
    outer_radius = scaled_radius + bezel

    # Shadow padding
    pad = max(40, bezel * 4)
    canvas = Image.new("RGBA", (outer_w + pad * 2, outer_h + pad * 2), (0, 0, 0, 0))

    # Deep soft drop shadow
    shadow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle(
        (pad, pad + 18, pad + outer_w, pad + outer_h + 18),
        radius=outer_radius,
        fill=(0, 0, 0, 175),
    )
    shadow = shadow.filter(ImageFilter.GaussianBlur(radius=max(16, bezel * 2)))
    canvas.alpha_composite(shadow)

    # Titanium / obsidian chassis body (supersampled 2x for razor-clean edges)
    scale = 2
    body_hi = Image.new("RGBA", (outer_w * scale, outer_h * scale), (0, 0, 0, 0))
    bd = ImageDraw.Draw(body_hi)

    # Outer titanium edge
    bd.rounded_rectangle(
        (0, 0, outer_w * scale - 1, outer_h * scale - 1),
        radius=outer_radius * scale,
        fill=(32, 29, 27, 255),
        outline=(92, 86, 80, 190),
        width=max(2, scale * 2),
    )
    # Inner obsidian bezel recess
    inset = 3 * scale
    bd.rounded_rectangle(
        (inset, inset, outer_w * scale - 1 - inset, outer_h * scale - 1 - inset),
        radius=max(4, (outer_radius - 3) * scale),
        fill=(11, 10, 9, 255),
        outline=(255, 255, 255, 26),
        width=scale,
    )

    # 2px top-left specular glass rim highlight
    rim_hi = Image.new("RGBA", body_hi.size, (0, 0, 0, 0))
    rd = ImageDraw.Draw(rim_hi)
    rd.rounded_rectangle(
        (scale, scale, outer_w * scale - 1 - scale, outer_h * scale - 1 - scale),
        radius=max(4, (outer_radius - 1) * scale),
        outline=(255, 255, 255, 130),
        width=2 * scale,
    )
    # Fade the rim highlight diagonally from top-left (bright) to bottom-right (gone)
    rw, rh = body_hi.size
    grad = Image.new("L", (rw // 4, rh // 4), 0)
    gpx = grad.load()
    for y in range(grad.height):
        yn = y / max(1, grad.height - 1)
        for x in range(grad.width):
            xn = x / max(1, grad.width - 1)
            strength = max(0.0, 1.0 - (xn * 0.62 + yn * 0.62)) ** 1.7
            gpx[x, y] = int(255 * strength)
    grad = grad.resize((rw, rh), Image.Resampling.BILINEAR)
    rim_hi.putalpha(Image.composite(rim_hi.split()[3], Image.new("L", (rw, rh), 0), grad))
    body_hi.alpha_composite(rim_hi)

    body = body_hi.resize((outer_w, outer_h), Image.Resampling.LANCZOS)
    canvas.alpha_composite(body, (pad, pad))

    # Paste rounded screenshot inside bezel
    canvas.paste(screen, (pad + bezel, pad + bezel), screen_mask)

    # Subtle inner glass lip around the screen cutout
    lip = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(lip)
    ld.rounded_rectangle(
        (pad + bezel, pad + bezel, pad + bezel + sw - 1, pad + bezel + sh - 1),
        radius=scaled_radius,
        outline=(255, 255, 255, 36),
        width=1,
    )
    canvas.alpha_composite(lip)
    return canvas


def draw_editorial_header(
    canvas: Image.Image,
    title: str,
    subtitle: str,
    accent: tuple[int, int, int],
    top_y: int = 74,
) -> None:
    draw = ImageDraw.Draw(canvas)
    w = canvas.width
    title_font = load_font(54, bold=True)
    sub_font = load_font(26, bold=False)

    # Small accent indicator dot
    dot_r = 5
    sub_bbox = draw.textbbox((0, 0), subtitle, font=sub_font)
    title_bbox = draw.textbbox((0, 0), title, font=title_font)

    title_w = title_bbox[2] - title_bbox[0]
    title_h = title_bbox[3] - title_bbox[1]
    sub_w = sub_bbox[2] - sub_bbox[0]

    draw.text(((w - title_w) / 2, top_y - title_bbox[1]), title, font=title_font, fill=TEXT_IVORY)

    sub_y = top_y + title_h + 24
    gap = 14
    total_sub_w = dot_r * 2 + gap + sub_w
    start_x = (w - total_sub_w) / 2
    sub_h = sub_bbox[3] - sub_bbox[1]
    sub_mid_y = sub_y + sub_h / 2
    draw.ellipse(
        (start_x, sub_mid_y - dot_r, start_x + dot_r * 2, sub_mid_y + dot_r),
        fill=accent,
    )
    draw.text((start_x + dot_r * 2 + gap, sub_y - sub_bbox[1]), subtitle, font=sub_font, fill=TEXT_STONE)


def frame_single(
    path: Path,
    out_path: Path,
    title: str | None,
    subtitle: str | None,
    screen_radius: int,
    show_text: bool,
) -> tuple[int, int, int]:
    """Frame one raw screenshot into a 1280x1600 Warm Obsidian card."""
    raw = Image.open(path)
    ambient = sample_ambient_color(raw)

    canvas_w, canvas_h = 1280, 1600
    canvas = Image.new("RGBA", (canvas_w, canvas_h), (*BG_OBSIDIAN, 255))

    # Ambient radial glow sampled from the screenshot
    glow = make_radial_glow(
        (canvas_w, canvas_h),
        center=(canvas_w * 0.5, canvas_h * 0.56),
        radius_xy=(canvas_w * 0.62, canvas_h * 0.52),
        color=ambient,
        peak_alpha=106,
    )
    canvas.alpha_composite(glow)

    # Subtle outer vignette border
    border = Image.new("RGBA", (canvas_w, canvas_h), (0, 0, 0, 0))
    bd = ImageDraw.Draw(border)
    bd.rounded_rectangle(
        (2, 2, canvas_w - 3, canvas_h - 3),
        radius=36,
        outline=(255, 255, 255, 24),
        width=2,
    )
    canvas.alpha_composite(border)

    target_h = 1170 if show_text else 1360
    device = build_device_mockup(raw, target_screen_height=target_h, screen_radius=screen_radius, bezel=15)

    if show_text and title:
        draw_editorial_header(canvas, title, subtitle or "Ozone Player", ACCENT_LIME, top_y=84)
        dy = 228
    else:
        dy = (canvas_h - device.height) // 2

    dx = (canvas_w - device.width) // 2
    canvas.alpha_composite(device, (dx, dy))

    out_path.parent.mkdir(parents=True, exist_ok=True)
    canvas.convert("RGB").save(out_path, format="PNG", optimize=True)
    return ambient


def build_hero_collage(
    paths: list[Path],
    out_path: Path,
    screen_radius: int,
) -> bool:
    """Create a wide 1920x1080 3-phone fanned hero collage."""
    if not paths:
        return False

    # Prefer signature screens if present
    preferred_order = ["lyrics_screen", "fullplayer", "main_screen", "artist_screen", "queue"]
    by_stem = {p.stem.lower(): p for p in paths}
    picked: list[Path] = []
    for key in preferred_order:
        if key in by_stem and by_stem[key] not in picked:
            picked.append(by_stem[key])
        if len(picked) == 3:
            break
    for p in paths:
        if len(picked) == 3:
            break
        if p not in picked:
            picked.append(p)
    while len(picked) < 3:
        picked.append(picked[0])

    left_path, center_path, right_path = picked[0], picked[1], picked[2]
    left_raw = Image.open(left_path)
    center_raw = Image.open(center_path)
    right_raw = Image.open(right_path)

    cw, ch = 1920, 1080
    canvas = Image.new("RGBA", (cw, ch), (*BG_OBSIDIAN, 255))

    # Multi-point ambient glow wash from the three screens
    canvas.alpha_composite(
        make_radial_glow((cw, ch), (cw * 0.25, ch * 0.56), (540, 480), sample_ambient_color(left_raw), peak_alpha=68)
    )
    canvas.alpha_composite(
        make_radial_glow((cw, ch), (cw * 0.50, ch * 0.52), (620, 520), sample_ambient_color(center_raw), peak_alpha=92)
    )
    canvas.alpha_composite(
        make_radial_glow((cw, ch), (cw * 0.75, ch * 0.56), (540, 480), sample_ambient_color(right_raw), peak_alpha=68)
    )

    # Render side phones tilted ±10° behind center hero phone
    side_h = 760
    center_h = 880

    left_dev = build_device_mockup(left_raw, target_screen_height=side_h, screen_radius=screen_radius, bezel=11)
    left_rot = left_dev.rotate(10, resample=Image.Resampling.BICUBIC, expand=True)

    right_dev = build_device_mockup(right_raw, target_screen_height=side_h, screen_radius=screen_radius, bezel=11)
    right_rot = right_dev.rotate(-10, resample=Image.Resampling.BICUBIC, expand=True)

    center_dev = build_device_mockup(center_raw, target_screen_height=center_h, screen_radius=screen_radius, bezel=13)

    canvas.alpha_composite(left_rot, (int(cw * 0.28 - left_rot.width / 2), int(ch * 0.56 - left_rot.height / 2)))
    canvas.alpha_composite(right_rot, (int(cw * 0.72 - right_rot.width / 2), int(ch * 0.56 - right_rot.height / 2)))
    canvas.alpha_composite(center_dev, (int(cw * 0.50 - center_dev.width / 2), int(ch * 0.52 - center_dev.height / 2)))

    out_path.parent.mkdir(parents=True, exist_ok=True)
    canvas.convert("RGB").save(out_path, format="PNG", optimize=True)
    return True


def humanize_stem(stem: str) -> tuple[str, str]:
    key = stem.lower()
    if key in DEFAULT_CAPTIONS:
        return DEFAULT_CAPTIONS[key]
    title = stem.replace("_", " ").replace("-", " ").strip().title()
    return (title, "Ozone Player")


def load_captions(path: Path | None) -> dict[str, tuple[str, str]]:
    if not path or not path.is_file():
        return {}
    data = json.loads(path.read_text(encoding="utf-8"))
    out: dict[str, tuple[str, str]] = {}
    for k, v in data.items():
        if isinstance(v, dict):
            out[k.lower()] = (str(v.get("title", k)), str(v.get("subtitle", "Ozone Player")))
        elif isinstance(v, list) and len(v) >= 2:
            out[k.lower()] = (str(v[0]), str(v[1]))
    return out


def iter_screenshots(folder: Path) -> list[Path]:
    if not folder.is_dir():
        return []
    return sorted(
        p for p in folder.iterdir()
        if p.is_file() and p.suffix.lower() in SUPPORTED_EXTS
    )


def main(argv: Iterable[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Frame raw Android screenshots into Awwwards-style Obsidian cards + 3-phone hero collage."
    )
    parser.add_argument("--input", type=Path, default=Path("docs/assets/raw"), help="Input folder of raw screenshots")
    parser.add_argument("--output", type=Path, default=Path("docs/assets/showcase"), help="Output folder for framed PNGs")
    parser.add_argument("--radius", type=int, default=48, help="Rounded screen corner radius in px (default: 48)")
    parser.add_argument("--no-text", action="store_true", help="Omit title/subtitle header above each device")
    parser.add_argument("--captions", type=Path, default=None, help="Optional JSON mapping filename stem -> {title, subtitle}")
    parser.add_argument("--collage-only", action="store_true", help="Only generate hero-collage.png")
    args = parser.parse_args(list(argv) if argv is not None else None)

    args.input.mkdir(parents=True, exist_ok=True)
    args.output.mkdir(parents=True, exist_ok=True)

    files = iter_screenshots(args.input)
    if not files:
        print(f"No screenshots found in '{args.input}'.")
        print(f"Place .png/.jpg/.webp files in '{args.input}' and re-run:")
        print("  python3 scripts/frame_screenshots.py")
        return 0

    custom_captions = load_captions(args.captions)

    if not args.collage_only:
        for src in files:
            title, subtitle = custom_captions.get(src.stem.lower(), humanize_stem(src.stem))
            dst = args.output / f"{src.stem}.png"
            rgb = frame_single(
                src,
                dst,
                title=title,
                subtitle=subtitle,
                screen_radius=args.radius,
                show_text=not args.no_text,
            )
            print(f"Framed {src.name} -> {dst} (ambient rgb{rgb})")

    collage_path = args.output / "hero-collage.png"
    if build_hero_collage(files, collage_path, screen_radius=args.radius):
        print(f"Created collage -> {collage_path}")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
