# Promo Video Assets (`promo-video/public/`)

## Bundled Brand Assets
| File | Description |
| :--- | :--- |
| `logo-source.png` | Official bright chartreuse-lime waveform squircle (`ozone-app-icons/branding/ozone-icon-lime-512.png`, `#B8FB08`) |
| `logo-icon.png` | Verified 512×512 rounded-squircle OzonePlayer icon generated from `logo-source.png` |
| `logo-mark-white.png` | Extracted Warm Ivory (`#F5F1EB`) waveform mark on transparent background |
| `logo-mark-dark.png` | Extracted Warm Obsidian (`#070709`) waveform mark on transparent background |

`scripts/prepare-logo.py` runs automatically in GitHub Actions CI whenever `logo-source.png` is present and rejects legacy dark music-note icons.

## Generated Audio (CI)
`scripts/generate-sfx.py` runs automatically in GitHub Actions CI before asset scanning and generates:
- `generated-sfx.wav` — 28.0s frame-synced stereo 48 kHz SFX bed for `OzonePromo16x9` / `OzonePromo9x16`
- `generated-lyrics-sfx.wav` — 30.0s SFX bed for `OzoneLyricsShowcase16x9` / `OzoneLyricsShowcase9x16`

## Optional Real Captures & Music
Drop real Android screen recordings or screenshots here (portrait `9:19.5` / `9:20`, muted, under ~10 MB each). `<PhoneMediaFrame />` automatically zoom-crops status bars and navigation gesture pills.

| Slot Filename (`.mp4` / `.png` / `.webp`) | Used In |
| :--- | :--- |
| `onboarding.*` | Scene 2 — 8-row cinematic album discovery wall |
| `now-playing.*` | Scene 4 Beat A — Now Playing living artwork glow |
| `lyrics.*` | Scene 4 Beat B — TTML kinetic lyrics fallback |
| `lyrics-01.*` .. `lyrics-10.*` | Scene 4 Beat B rapid-cuts & standalone `OzoneLyricsShowcase` |
| `language-switch.*` | Scene 3 — Audio language switcher card preview |
| `dual-play.*` | Scene 5 Half A — Dual Play L/R split & Rust 15-band EQ |
| `together.*` | Scene 5 Half B — Listen Together LAN radar |
| `bgm.mp3` | Optional royalty-free track (auto-ducked, 0.4s fade-in, 1.6s fade-out) |
