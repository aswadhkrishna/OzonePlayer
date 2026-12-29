# Optional Promo Video Media Assets

Drop real Android screen recordings or screenshots into this directory (`promo-video/public/`).
`scripts/scan-assets.mjs` runs automatically before typecheck & render and swaps animated Ozone UI mockups for your real captures whenever matching files exist.

| Slot Filename (preferred `.mp4` or `.png` / `.webp`) | Used In |
| :--- | :--- |
| `onboarding.mp4` (or `onboarding.png`) | Scene 2 & Finale left phone — 8-row cinematic album wall |
| `now-playing.mp4` (or `now-playing.png`) | Scene 3 & Finale center phone — Now Playing + cover glow + wavy seekbar |
| `lyrics.mp4` (or `lyrics.png`) | Scene 3 & Finale right phone — word-by-word kinetic TTML lyrics |
| `language-switch.mp4` (or `language-switch.png`) | Scene 4 — 1-click `ML / TA / TE / HI / KN` switcher sheet |
| `dual-play.mp4` (or `dual-play.png`) | Scene 5 — Dual Play L/R earbud split & Rust 15-band EQ |
| `together.mp4` (or `together.png`) | Scene 5 — Listen Together / LAN radar discovery |
| `bgm.mp3` | Optional ~22-second background music track (enables audio-reactive pulse) |

> Keep recordings portrait (`9:19.5` / `9:20`), muted, and under ~10 MB each for fast CI renders.
