### ✨ What's New in This Release

#### 🎛️ Audio & DSP
- **Native Rust DSP Core (`ozone-dsp`) & Loudness Boost**: 32-bit float PCM engine via UniFFI with 15-band EQ, presets, native stereo balance, Bit-Perfect bypass, live DSP diagnostics, and a 100%–200% Loudness Maximizer with safety guards.
- **JioSaavn 320 kbps & YouTube HD Auto-Upgrade**: Strict 320 kbps auto-upgrade with fast mobile-data fallback, fixed peak-bitrate caps, cleaner artist credits, and live stream source details in Signal Path.
- **Dual Play Stereo Split**: Play two different songs simultaneously (Left earbud / Right earbud) with unified deck sheets, Swap Ears, live isolation telemetry, and zero float-output bypass.

#### 🎤 Lyrics & Now Playing
- **10 Kinetic Lyrics Styles & Lyrics-Over-Artwork**: 1 Classic + 9 Kinetic word-synced styles (Type Garden, Sakura Garden, Constellation, Kinetic 3D, Polarity Cut, Sonic Glitch, and more) directly over full-bleed artwork, plus Event Horizon & Sonic Impact beat-synced sanctuaries with Hold-to-Feel haptics.
- **Live Song Language Switcher**: Switch dubbed versions (ML / TA / TE / HI / KN) mid-song without losing your exact timestamp or synced lyrics, with phonetic matching and duration lock.
- **Natural Phonetic Romanizer & Script Guard**: Syllable-aware romanizer for ML / TA / HI / TE / KN, 1-tap script toggle beside Like, millisecond TTML word-sync parsing, and tiered language guard blocking conflicting scripts.
- **Hanabira Wave Seekbar & Living Artwork**: Continuous Kyoto sakura waveform seekbar (including calm breathing while paused) with 7 artwork-adaptive flavors, orbiting blossoms, burst Like animation, word-chunked mini lyrics, and face-locked Living Artwork motion.
- **Beat-Sync Artwork & Glitch Fixes**: Kept beat-sync artwork pulse, Sonic Impact, and Sonic Glitch fully active with Lyrics-Over-Artwork, restored animated profile header side-wave glow, and eliminated stuck `"Loading lyrics..."` states on fetch timeout/failure.
- **Instant HD Artwork Sync**: Crisp upgraded album covers synced across Now Playing, Dynamic Background, Home Hero, and Mini Player pill.

#### 🏠 Discovery, Social & Redesign
- **Home & Spotify Hero Carousel**: Full-bleed Hero Carousel with `Good afternoon` scroll-linked parallax header, artist affinity pill, Play button, pagination dots, and Roll card across **both YouTube Music and Spotify** Home screens (display mode locked to Hero while keeping the Settings picker row hidden).
- **Universal Vibe-Matched Infinity Queue**: Seeded Auto-Smart queue locked to your first song's mood, energy, and language with pure radio, live steering, and rotating fresh suggestions.
- **Redesigned Home, Explore & Voice Song Finder**: Glass header parallax, 5-cover folding fan showcase, tilted Mood grid, and custom OLED Voice Search & Song Finder with 7-bar reactive waveform.
- **Library, Artist & Playlist Overhaul**: Pinned animated Library tabs, compact Vault Bento, parallax ambient Playlist headers, swipe-to-play-next gesture, and Liquid Glass controls.
- **Listen Together LAN Radar & Chat**: Automatic Wi-Fi LAN radar discovery, inline code fallback, and unified warm tonal Chat & Inbox with a live Now Synced bar.
- **Editorial Glass Onboarding & Settings**: 3D Spatial Vinyl Arc welcome, 8-row blurred album wall, circular artist picker, Material You Expressive Settings with List/Grid toggle, grouped Kemo sub-page, and zero-AGSL blurred tab backdrop.

#### 🛡️ Performance, Security & Stability
- **Removed Battery Saver Throttling & Kept AGSL Crash Safety**: Removed `CINEMA_LITE` / `PowerManager.isPowerSaveMode` throttling so animations stay full 60–120fps across Android 8–16 while keeping `runCatching` + zero-size AGSL shader crash guards and WebP-optimized TypeGarden assets (~34 MB signed universal APK).
- **Play Protect & Signing Hardening**: Removed `SYSTEM_ALERT_WINDOW`, `BIND_NOTIFICATION_LISTENER_SERVICE`, `UPDATE_PACKAGES_WITHOUT_USER_ACTION`, and `USER_ACTION_NOT_REQUIRED`; added `neverForLocation` on `BLUETOOTH_SCAN`; scoped `REQUEST_INSTALL_PACKAGES` + `AppUpdateInstallReceiver` strictly to the `gms` flavor; enabled V2 & V3 release signing.
- **Hardened In-App Updater**: Permission check before download, SHA-256 cached APK reuse, atomic `.part` downloads, and background-safe deferred confirmation notifications (never silently drops the watchdog).
- **What's New, 4-Step Feature Guide & Audit Fixes (`B-01`–`B-10`)**: Version-gated release highlights, interactive 4-step Feature Guide, clamped coach-tip bounds, non-overlapping modal scheduling, explicit receiver export flags, bounded LRU language hint cache, and cancellation-safe updater coroutines.

---
