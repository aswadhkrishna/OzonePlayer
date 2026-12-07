<div align="center">

<p align="center">
  <img src="docs/assets/ozone-icon.svg" width="128" alt="Ozone Player icon">
</p>

<h1 align="center">Ozone Player</h1>

  <p>
    <em>A modern, high-performance Android music player based on ArchiveTune, licensed under GNU GPL v3.0</em>
  </p>

   <p align="center">
    <a href="https://aswadhkrishna.github.io/OzonePlayer/">
      <img src="https://img.shields.io/badge/🌐%20Website-ozoneplayer.github.io-00f2fe?style=for-the-badge&labelColor=1e1e2e" alt="Official Website" />
    </a>
    <a href="README.md">
      <img src="https://img.shields.io/badge/🇺🇸%20English-6366f1?style=for-the-badge&labelColor=1e1e2e" alt="English" />
    </a>
    <a href="README_RU.md">
      <img src="https://img.shields.io/badge/🇷🇺%20Русский-6366f1?style=for-the-badge&labelColor=1e1e2e" alt="Russian" />
    </a>
  </p>

  <p>
    <strong>A hybrid music client for Android focused on usability, clean aesthetics, and audiophile-grade sound.</strong><br>
    <em>Spotify Library Import + YouTube Music Catalog + Hi-Res Lossless (FLAC) + Dual Play & Smart Automix.</em>
  </p>

  <p>
    <a href="https://aswadhkrishna.github.io/OzonePlayer/">🌐 <strong>Official Website</strong></a> •
    <a href="#-showcase">Showcase</a> •
    <a href="#-key-features">Features</a> •
    <a href="#-architecture--tech-stack">Architecture</a> •
    <a href="#-download--installation">Download</a> •
    <a href="#-contributing">Contributing</a> •
    <a href="#-support-the-project">Support</a>
  </p>

 <div>
      <img src="https://img.shields.io/github/v/release/aswadhkrishna/OzonePlayer?style=for-the-badge&color=6366f1&labelColor=1e1e2e&logo=github" alt="Latest Release" />
      <img src="https://img.shields.io/github/stars/aswadhkrishna/OzonePlayer?style=for-the-badge&color=6366f1&labelColor=1e1e2e&logo=github" alt="GitHub Stars" />
      <img src="https://img.shields.io/badge/License-GPLv3-6366f1?style=for-the-badge&logo=gnu&logoColor=white&labelColor=1e1e2e" alt="License: GPLv3" />
      <img src="https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white&labelColor=1e1e2e" alt="Android 8.0+" />
    </div>
  
  </div>

---

## 🌟 About the Project

**Ozone Player** is an independent, open-source Android music player that unites the libraries and recommendation features of two leading streaming services alongside standalone local playback in Hi-Res quality.

The project is built on **ArchiveTune** and **YumaPlayer** (with foundations from **InnerTune**, **Metrolist**, and **SimpMusic**), incorporates ported or adapted components from **Stash**, **QBDLX**, **Mochy-Music**, **Orchard**, **Morphe**, and **NewPipeExtractor**, and draws inspiration from **Meld** and **PixelPlayer**. On top of this base, Ozone Player implements a modular 20-module architecture, a dedicated low-level audio DSP engine, the custom **Ozone Design System**, and hardware-accelerated fluid gesture physics.

No subscriptions. No advertisements. Zero telemetry, crash reporters, or third-party trackers. All credentials live exclusively on your device in Android private sandbox storage (Jetpack DataStore), and the codebase is completely open under the GNU General Public License v3.0.

---

## 📸 Showcase
<div align="center">
  <table>
    <tr>
      <td width="33%" align="center">
        <img src="assets/screenshots/fullplayer.png" alt="Full Player" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>Main Player (FLAC & Glass)</b></sub>
      </td>
      <td width="33%" align="center">
        <img src="assets/screenshots/lyrics_screen.png" alt="3-Tier Lyrics" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>3-Tier Synced Lyrics</b></sub>
      </td>
      <td width="33%" align="center">
        <img src="assets/screenshots/queue.png" alt="Queue Management" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>Queue</b></sub>
      </td>
    </tr>
    <tr>
      <td width="33%" align="center">
        <img src="assets/screenshots/artist_screen.png" alt="Artist Header" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>Immersive Artist Poster</b></sub>
      </td>
      <td width="33%" align="center">
        <img src="assets/screenshots/artist_screen2.png" alt="Morphing Collapse" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>Telegram-Style Morphing</b></sub>
      </td>
      <td width="33%" align="center">
        <img src="assets/screenshots/main_screen.png" alt="Home Screen" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>Home (Quick Picks & Glass UI)</b></sub>
      </td>
    </tr>
    <tr>
      <td width="33%" align="center">
        <img src="assets/screenshots/spotify.png" alt="Spotify Screen" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>Spotify Feed & Recommendations</b></sub>
      </td>
      <td width="33%" align="center">
        <img src="assets/screenshots/spotify_radio.png" alt="Spotify Radio" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>Spotify Radio & Mixes</b></sub>
      </td>
      <td width="33%" align="center">
        <img src="assets/screenshots/spotify_dailymix.png" alt="Spotify Daily" width="100%" style="border-radius: 16px;" /><br />
        <sub><b>Spotify Daily Mixes</b></sub>
      </td>
    </tr>
  </table>
</div>

---

## ✨ Key Features

### 🎛️ Audio Engine & Smart Automix 
- **Dual Play (Beta):** Play two independent audio streams simultaneously with atomic deck controls, channel split (L/R isolation) or combined mix, and individual volume sliders.
- **Dual-Deck Continuous Crossfade:** True gapless and overlapping playback using two independent, synchronized audio deck controllers with atomic role swapping. Zero silence between tracks.
- **DJ Transition Intelligence:** Automated outro/intro cue detection, energy cliff analysis, BPM matching, and complementary bass-swap filters (0.45–0.55 window).
- **Audiophile Codec Pipeline:** Dedicated 24-bit packed PCM processing, Kopus-first Opus decoding with MediaCodec fallback, and native FLAC length resolution.
- **Smart Stall Recovery:** Automatic degradation to hard cut on buffer underruns, automated stream revival upon network reconnection, and strict source-scoped cache identities.
- **N+1 Prefetching:** Seamless background caching of upcoming tracks into the local download cache.

### 🔄 Dual Mode (Spotify + YouTube Music)
- **Spotify Catalog:** In-app browsing of Spotify albums, Daily Mixes, Discover Weekly, and playlists with cross-script deduplication and locale-aware metadata.
- **YouTube Music Catalog:** Full-catalog search across YouTube Music, charts, mood & genre categories, radio stations, and fast channel switching.
- **SponsorBlock Integration:** Configurable in-app segment skipping for sponsor messages, music hooks, fillers, and subscription reminders.

### 🎧 Lossless Playback & Local Audio
- **Lossless FLAC:** Stream and download true lossless FLAC tracks (via Qobuz / QBDLX backbone integration) using your own credentials or open community resolvers.
- **Seamless Fallback:** If a track is unavailable in lossless catalogs, playback instantly routes through YouTube Music's high-bitrate stream (Opus / AAC).
- **Local Audio Engine:** Built-in player for standalone files stored on your device (FLAC, MP3, AAC, OGG, WAV).
- **Audio Tuning:** Built-in 5-band equalizer, EBU R128 loudness normalization, tempo and pitch adjustment, and a sleep timer.

### 🎨 Ozone Design System & Fluid Motion
- **Draggable Navigation Island:** Compact floating navigation dock featuring dynamic corner morphing, scroll-hide sync, and local haptic feedback.
- **Unified Player Sheet V2:** Re-engineered gesture physics with GPU-accelerated backdrop blur (`Haze`), isolated drag layers, and independent artwork scaling.
- **Canvas Video Backdrops:** Hardware-accelerated background video loops supporting up to 4K resolution with an isolated cache.
- **Spoiler Veil:** Interactive particle engine to obscure tokens and sensitive settings.
- **Dynamic Monet Theming:** Adaptive palette extraction powered by the currently playing track's artwork, tuned for strict WCAG contrast compliance.

### 🎤 Synchronized Lyrics & AI Translation
- **3-Tier Synchronized Display:** Simultaneous live display of original lyrics (Kanji / Hangul), pronunciation guide (Romaji), and translated lines.
- **Live Karaoke Scrolling:** Word-by-word and line-by-line sync pulled from 6+ providers (LRCLIB, Kugou, BetterLyrics, SimpMusic, Unison, YouLyPlus) with bounded memory allocation to prevent OOM.
- **On-the-Fly AI Translation:** Instant translation of lyrics into your preferred language right inside the player.
- **Lyrics Card Sharing:** Export and share formatted lyrics quote cards as clean images.

---

## 📥 Download & Installation

<div align="center">
  <table>
    <thead>
      <tr>
        <th align="center">GitHub Releases</th>
        <th align="center">Obtainium</th>
      </tr>
    </thead>
    <tbody>
      <tr>
        <td align="center">
          <a href="https://github.com/aswadhkrishna/OzonePlayer/releases/latest">
            <img src="https://img.shields.io/badge/GitHub_Releases-Download_APK-7C4DFF?style=for-the-badge&logo=github" height="40" alt="GitHub Releases">
          </a>
        </td>
        <td align="center">
          <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/aswadhkrishna/OzonePlayer">
            <img src="https://img.shields.io/badge/Obtainium-Auto_Updates-purple?style=for-the-badge&logo=android" height="40" alt="Add to Obtainium">
          </a>
        </td>
      </tr>
    </tbody>
  </table>
</div>

### Building from Source
```bash
git clone https://github.com/aswadhkrishna/OzonePlayer.git
cd OzonePlayer
./gradlew assembleRelease
# Built APK will be located at: app/build/outputs/apk/release/
```
*Prerequisites:* Android Studio with AGP support, JDK 21, Android SDK 37 (compileSdk/targetSdk 37, minSdk 26).

---

## 🏛️ Architecture & Tech Stack

Ozone Player is organized as a 20-module Clean Architecture project following Unidirectional Data Flow (UDF):

- **UI & Presentation:** Jetpack Compose, Ozone Glass Design System tokens, GPU-accelerated Haze overlays, fluid gesture physics.
- **Audio Engine:** Media3 (ExoPlayer), `:core:audio-dsp` (Smart Automix, Dual Play engine, dual-deck continuous crossfader, DJ filter cascade).
- **Network & Ingestion:** `:core:innertube` (YouTube Music engine), Ktor/Retrofit, SOCKS5 proxy support with JVM Authenticator.
- **Storage & Security:** Room ORM, Android private sandbox storage via Jetpack DataStore with zero telemetry.

📖 **Detailed Developer Documentation:**
- [Architecture Overview & Module Graph](docs/architecture/ARCHITECTURE.md)
- [Architectural Decision Records (ADRs)](docs/architecture/DECISIONS.md)
- [Design Component Guide](docs/design/COMPONENT_GUIDE.md)
- [Coding Standards & Rules](docs/development/CODING_STANDARD.md)

---

## 🌍 Globalization & Localization

Ozone Player supports multiple languages and continues to expand localization across the globe.

> **Want to help improve localization or report translation errors?** Open an issue or submit a pull request on GitHub.

---

## ⚙️ Account Setup

Ozone Player is fully functional out of the box without signing in. Logging in is optional and only required to sync personal playlists, likes, and recommendations:

### 🎵 Connecting Spotify
1. Open **Settings** → **Account** → **Spotify** → Tap **Log In**.
2. Sign in with your standard Spotify credentials in the secure in-app browser window.
3. Your session cookie (`sp_dc`) will be automatically captured and encrypted on your device.

### 📺 Connecting YouTube Music
Two login methods are supported:
- **Method 1 (Google Account):** Open **Settings** → **Account** → **YouTube** → Sign in using the secure in-app authentication sheet.
- **Method 2 (Token / Cookie Input):** If you use two-factor authentication or prefer manual setup, navigate to **Settings** → **Account** → **Token Editor** and paste your session cookies directly.

---

## ☕ Support the Project

Ozone Player is free, open source, and has no ads or subscriptions. If you enjoy using the player and wish to support ongoing development:

- **GitHub:** Star the repository on [GitHub](https://github.com/aswadhkrishna/OzonePlayer) ⭐
- **Report Bugs & Feedback:** Help by submitting feedback and bug reports through the in-app "Report an issue" sheet or GitHub Issues!

---

## 💡 Contributing

Contributions make open-source projects thrive! Whether you are fixing bugs, proposing new features, or improving docs:

- Read our **[Contribution Guidelines](CONTRIBUTING.md)** before submitting code or PRs.
- Report issues and feature ideas directly on our [Issue Tracker](https://github.com/aswadhkrishna/OzonePlayer/issues).

---

## 🤝 Credits & Acknowledgments

Ozone Player is built on the shoulders of the open-source community.

### Based on
- **[ArchiveTune](https://github.com/rukamori/ArchiveTune)** — by Rukamori (`GPL-3.0`). Fork base providing the `moe.rukamori.archivetune` architecture, core playback engine, settings structure, and `moriextractor`.
- **[YumaPlayer](https://github.com/MuwMx/YumaPlayer)** — by MuwMx (`GPL-3.0`). Merged upstream (`v1.2.0-RC.4`) contributing the unified player sheet (`UnifiedPlayerSheetV2`), addon runtime, InnerTube updates, and Glass UI components.

### Code ported or adapted
- **[Stash](https://github.com/rawnaldclark/Stash)** — by rawnaldclark (`GPL-3.0`). Lossless FLAC track matching, stream registry, and Qobuz candidate/stream resolution ported in `:flaccore`.
- **[QobuzDownloaderX (QBDLX)](https://github.com/ImAiiR/QobuzDownloaderX)** — by ImAiiR. Qobuz signing, credential store, and lossless API client architecture integrated via `:flaccore`.
- **[Mochy-Music](https://github.com/realidkroo/Mochy-Music)** — by Mochy (`GPL-3.0`). Bit-perfect/USB/exclusive audio pass, crossmix planning, hero carousel, `LikeBurst`, and monochrome lossless components.
- **[Orchard](https://github.com/SFG5453/Orchard)** (via BitChord) — by SFG545 & Kushagra Singh (`AGPL-3.0-or-later`). Native C++ audio/tempo analysis and resampler in `app/src/main/cpp/analyzer/`.
- **[Morphe](https://github.com/MorpheApp/morphe-manager)** — by MorpheApp (`GPL-3.0`). Home screen background effects and `LavaBackground` RuntimeShader adaptation.
- **[InnerTune](https://github.com/z-huang/InnerTune)** — by Zion Huang (`GPL-3.0`). Foundational YouTube Music client architecture underlying ArchiveTune, Metrolist, and YumaPlayer.
- **[Metrolist](https://github.com/mostafaalagamy/Metrolist)** — by MO AGAMY (`GPL-3.0`). Base YouTube Music framework, InnerTube patterns, and lyrics/UI foundations.
- **[SimpMusic](https://github.com/maxrave-dev/SimpMusic)** — by maxrave-dev (`GPL-3.0`). SimpMusic lyrics client (`:lyrics:simpmusic`) and lyrics/interface patterns.
- **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** — by TeamNewPipe (`GPL-3.0`). Stream URL extraction and cipher deobfuscation fallback in `:core:innertube`.

### Inspiration
- **[Meld](https://github.com/FrancescoGrazioso/Meld)** — by FrancescoGrazioso (`GPL-3.0`). Inspiration for the hybrid Spotify integration concept.
- **[PixelPlayer](https://github.com/theovilardo/PixelPlayer)** — by theovilardo. Inspiration for swipe kinematics and queue interaction ideas.

### Services and lyrics providers
- **[LRCLIB](https://lrclib.net/)** — by LRCLIB. Open synchronized and plain lyrics API (`:lyrics:lrclib`).
- **[BetterLyrics](https://better-lyrics.boidu.dev/)** — by boidu.dev. Word-synced TTML/QRC lyrics API (`:lyrics:betterlyrics`).
- **[YouLyPlus](https://lyricsplus.binimum.org/)** — by LyricsPlus. Syllable- and word-synced lyrics provider mirrors (`:lyrics:youlyplus`).
- **[Unison](https://unison.boidu.dev/)** — by boidu.dev. Synchronized lyrics API (`:lyrics:unison`).
- **[KuGou](https://www.kugou.com/)** — by KuGou Music (adapted via ViMusic). Search and LRC/KRC lyrics provider (`:lyrics:kugou`).
- **[SponsorBlock](https://github.com/ajayyy/SponsorBlock)** — by ajayyy (`GPL-3.0`). Community-submitted sponsor and non-music segment skipping (`sponsorblock/`).
- **[Return YouTube Dislike](https://github.com/Anarios/return-youtube-dislike)** — by Anarios (`GPL-3.0`). Community dislike and engagement metadata in `:core:innertube`.

Ozone Player is distributed under GPL-3.0. See [LICENSE](LICENSE).

---

## ⚖️ License & Legal Disclaimer

### License
Ozone Player is free software licensed under the **GNU General Public License v3.0 (GPLv3)**.  
You may freely copy, modify, and redistribute the source code provided you preserve copyright notices and distribute derivative works under the same GPL-3.0 license.

### Disclaimer
Ozone Player is an independent third-party client. It is **not affiliated with, endorsed by, or sponsored by Google LLC, YouTube Music, Spotify AB, Apple Inc., or JioSaavn**. The application is provided for personal use only as a tool for managing your own library.

---

<div align="center">
  Crafted with ❤️ and attention to every frame. Enjoy the music! 🎵
</div>
