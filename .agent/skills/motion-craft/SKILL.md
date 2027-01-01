---
name: motion-craft
description: After Effects-grade motion direction rules and OzonePlayer visual tokens for Remotion promotional videos.
---

# OzonePlayer Motion Craft Rules

Use these exact visual tokens and animation principles for all Remotion promo videos, teasers, and motion previews in `promo-video/`.

## Aesthetic Tokens
- **Obsidian Canvas:** `#0A0807` -> `#14110F` subtle radial warmth
- **Surface Glass:** `#141210` / `rgba(20, 18, 16, 0.78)`
- **Warm Ivory Ink:** `#F5F1EB`
- **Warm Stone Muted Ink:** `#9E968E`
- **Ozone Lime Accent:** `#C8FF3D` (used sparingly for active audio/status focal points — never harsh neon sprawl)
- **Glass Specular Rim:** `rgba(255, 255, 255, 0.14)` to `rgba(255, 255, 255, 0.28)`

## Motion Discipline
1. **No flat linear entrances.** Drive entrances with `spring()` (`damping: 13–16`, `stiffness: 120–160`) or `Easing.bezier(0.22, 1, 0.36, 1)`.
2. **Stagger choreography.** Offset title, subtitle, device, and badge reveals by `4–8` frames (scaled proportionally when rendering at 30fps vs 60fps).
3. **Never freeze a frame.** Apply subtle micro camera drift (`scale: 1.0 -> 1.035` or gentle `rotateY` sweep) throughout every hold segment.
4. **Overlapping transitions.** Connect scenes via `<TransitionSeries>` with `8–12` frame overlaps (`~0.2s`) using subtle fades and directional slides.
5. **Anti-banding film grain.** Layer a subtle `3.5%` opacity SVG `feTurbulence` noise overlay above dark gradients so H.264 / `yuv420p` output stays silky smooth.
6. **Typography restraint.** Keep headlines to **2–5 words**, tight tracking (`-0.04em`), generous negative space, and crisp sans-serif fallbacks (`Plus Jakarta Sans`, `Inter`, system sans).
7. **Zero AI slop.** No purple/cyan generic gradients, no spinning emojis, no walls of bullet points, no static unstyled templates.
8. **FPS-agnostic timing.** Derive all keyframes from normalized seconds (`t = frame / fps`) or `useVideoConfig().fps` so `60fps` and `30fps` renders produce identical pacing.
