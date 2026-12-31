<div align="center">

<p align="center">
  <img src="docs/assets/readme/hero-banner.svg" width="100%" alt="Ozone Player — Your music, untamed." />
</p>

<p align="center">
  <a href="https://github.com/aswadhkrishna/OzonePlayer/releases/latest">
    <img src="https://img.shields.io/github/v/release/aswadhkrishna/OzonePlayer?style=for-the-badge&color=C8FF3D&labelColor=141210&logo=github&logoColor=F5F1EB&label=Release" alt="Latest Release" />
  </a>
  <a href="https://github.com/aswadhkrishna/OzonePlayer/stargazers">
    <img src="https://img.shields.io/github/stars/aswadhkrishna/OzonePlayer?style=for-the-badge&color=1F1C18&labelColor=141210&logo=github&logoColor=C8FF3D&label=Stars" alt="GitHub Stars" />
  </a>
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPLv3-1F1C18?style=for-the-badge&labelColor=141210&logo=gnu&logoColor=C8FF3D" alt="License: GPLv3" />
  </a>
  <a href="#download">
    <img src="https://img.shields.io/badge/Android-8.0%2B-1F1C18?style=for-the-badge&labelColor=141210&logo=android&logoColor=C8FF3D" alt="Android 8.0+" />
  </a>
  <a href="https://aswadhkrishna.github.io/OzonePlayer/">
    <img src="https://img.shields.io/badge/Website-OzonePlayer-C8FF3D?style=for-the-badge&labelColor=141210&logo=googlechrome&logoColor=F5F1EB" alt="Official Website" />
  </a>
  <a href="README_RU.md">
    <img src="https://img.shields.io/badge/Lang-English%20%7C%20Русский-1F1C18?style=for-the-badge&labelColor=141210" alt="Language: English | Русский" />
  </a>
</p>

<p>
  <strong>An open-source Android music player pairing a native Rust DSP engine, Dual Play L/R isolation, kinetic word-by-word lyrics, and live listening rooms.</strong><br />
  <sub>YouTube Music &middot; Spotify Library &middot; JioSaavn Studio Routing &middot; Lossless FLAC &middot; Zero Ads &middot; Zero Telemetry</sub>
</p>

<p>
  <a href="#motion-preview">Demo</a> &nbsp;&middot;&nbsp;
  <a href="#showcase">Showcase</a> &nbsp;&middot;&nbsp;
  <a href="#features">Features</a> &nbsp;&middot;&nbsp;
  <a href="#download">Download</a> &nbsp;&middot;&nbsp;
  <a href="#architecture">Architecture</a> &nbsp;&middot;&nbsp;
  <a href="#acknowledgments">Credits</a>
</p>

</div>

<p align="center">
  <img src="docs/assets/readme/wave-divider.svg" width="100%" alt="" />
</p>

## Motion Preview

<p align="center">
  <img width="800" alt="Ozone Player Promo Preview" src="https://github.com/user-attachments/assets/c5a7cd80-da95-4fb5-914b-8de0882ae9da" />
</p>

<p align="center">
  <sub><strong>SHOWREEL &nbsp;&middot;&nbsp; 1080P 60 FPS</strong> &nbsp;&mdash;&nbsp; <a href="https://github.com/user-attachments/assets/cb4e6e84-5d46-48c3-bb7a-b525fdac8208">Watch Full HD Video with Audio</a> &nbsp;&middot;&nbsp; <a href="https://aswadhkrishna.github.io/OzonePlayer/">Interactive Preview</a></sub>
</p>

<p align="center">
  <img src="docs/assets/readme/wave-divider.svg" width="100%" alt="" />
</p>

## Features

Built on a **21-module Clean Architecture** with a custom **Rust DSP core (`ozone-dsp`)**, Ozone Player turns everyday streaming into an audiophile instrument &mdash; with zero subscriptions, zero ads, and zero trackers.

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>&#127911; Native Rust DSP &amp; Audiophile Engine</h3>
      <p>
        Powered by <code>ozone-dsp</code> via UniFFI for glitch-free, low-latency processing directly inside the <strong>24-bit PCM pipeline</strong>:
      </p>
      <ul>
        <li><strong>15-Band ISO Equalizer</strong> (25 Hz &ndash; 16 kHz) with shelf &amp; peaking filters and preamp control</li>
        <li><strong>Space3D Spatial Audio</strong> (including dynamic Atmos-inspired spatialization) &amp; live 16-band FFT</li>
        <li><strong>Hi-Res Lossless FLAC</strong> streaming &amp; local playback with seamless Opus/AAC fallback</li>
        <li><strong>EBU R128 Loudness Normalization</strong>, Kopus Opus decoding, and <strong>gapless dual-deck automix</strong> with BPM &amp; bass-swap transitions</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>&#128266; Dual Play (True L/R Channel Isolation)</h3>
      <p>
        Run <strong>two independent audio tracks simultaneously</strong> from a single device with atomic dual-deck controls:
      </p>
      <ul>
        <li><strong>True Left / Right Earbud Split</strong> &mdash; route deck A solely to the left channel and deck B to the right</li>
        <li><strong>Blended Mix Mode</strong> with independent volume &amp; seek sliders per deck</li>
        <li><strong>Independent Source Routing</strong> across streaming catalogs and local storage</li>
        <li><strong>Smart Stall Recovery</strong> &amp; N+1 background track prefetching</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>&#127760; 1-Click Dubbed Language Switcher</h3>
      <p>
        Switch pan-Indian movie tracks mid-song without losing the moment:
      </p>
      <ul>
        <li>Instant switching across <strong>ML / TA / TE / HI / KN</strong> editions</li>
        <li><strong>Exact-timestamp continuation</strong> with strict duration-lock &amp; phonetic matching</li>
        <li><strong>Clean JioSaavn Studio Routing</strong> for crisp 320 kbps fallback &amp; language-locked metadata</li>
        <li>Cross-script deduplication across Spotify &amp; YouTube Music libraries</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>&#127908; Kinetic Word-by-Word Lyrics</h3>
      <p>
        Expressive, millisecond-accurate lyric choreography tuned for OLED screens:
      </p>
      <ul>
        <li><strong>Apple Music TTML</strong> millisecond sync, Enhanced LRC &amp; 3-tier display (original, pronunciation, translation)</li>
        <li>Multiple kinetic renderers: <code>TypeGarden</code>, <code>BookHighlight</code>, <code>SakuraGarden</code> &amp; <code>Kinetic3D</code></li>
        <li>6+ open providers: <strong>LRCLIB</strong>, <strong>BetterLyrics</strong>, <strong>Kugou</strong>, <strong>SimpMusic</strong>, <strong>Unison</strong> &amp; <strong>YouLyPlus</strong></li>
        <li><strong>Live AI Translation</strong>, tiered language &amp; script guards, plus shareable lyric quote cards</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>&#128225; Listen Together + LAN Radar</h3>
      <p>
        Share real-time listening sessions across the globe or across the living room:
      </p>
      <ul>
        <li><strong>Global Synced Rooms</strong> with 6-digit codes powered by <strong>Cloudflare Workers &amp; SQLite Durable Objects</strong> (WebSocket hibernation)</li>
        <li><strong>Instant Local Wi-Fi Radar</strong> discovery via Android <code>NsdManager</code> (mDNS) + UDP beacon fallback</li>
        <li>Synchronized playback state, host controls, queue additions &amp; live room inbox</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>&#10024; Ozone Liquid Glass Design</h3>
      <p>
        Obsidian minimalism paired with hardware-accelerated gesture physics:
      </p>
      <ul>
        <li><strong>8-Row Cinematic Infinite Onboarding Wall</strong> &amp; pure-black OLED frosted glass surfaces</li>
        <li>GPU-accelerated <strong>Haze backdrop blur</strong>, floating navigation island &amp; dynamic Monet contrast palettes</li>
        <li>Up to <strong>4K Canvas video backdrops</strong>, Spoiler Veil particles &amp; interactive gesture skins</li>
        <li>Built-in <strong>SponsorBlock</strong>, zero telemetry, zero crash reporters &amp; sandboxed local credentials</li>
      </ul>
    </td>
  </tr>
</table>

<p align="center">
  <img src="docs/assets/readme/wave-divider.svg" width="100%" alt="" />
</p>

## Showcase

<p align="center">
  <img src="docs/assets/showcase/hero-collage.png" width="100%" alt="Ozone Player Showcase — Full Player, TypeGarden Lyrics, and Home" />
</p>

<div align="center">
  <table>
    <tr>
      <td width="50%" align="center">
        <img src="docs/assets/showcase/fullplayer.png" alt="Full Player — Warm Glass & Live Synced Controls" width="94%" /><br />
        <sub><strong>Full Player &nbsp;&middot;&nbsp; Warm Glass &amp; Live Synced Controls</strong></sub>
      </td>
      <td width="50%" align="center">
        <img src="docs/assets/showcase/typegarden_lyrics.png" alt="TypeGarden — Botanical Word-by-Word Kinetic Lyrics" width="94%" /><br />
        <sub><strong>TypeGarden &nbsp;&middot;&nbsp; Botanical Word-by-Word Kinetic Lyrics</strong></sub>
      </td>
    </tr>
    <tr>
      <td width="50%" align="center">
        <img src="docs/assets/showcase/home.png" alt="Home — Hero Picks & Floating Glass Island" width="94%" /><br />
        <sub><strong>Home &nbsp;&middot;&nbsp; Hero Picks &amp; Floating Glass Island</strong></sub>
      </td>
      <td width="50%" align="center">
        <img src="docs/assets/showcase/synced_lyrics.png" alt="Synced Lyrics — Native Script & Pronunciation Guide" width="94%" /><br />
        <sub><strong>Synced Lyrics &nbsp;&middot;&nbsp; Native Script &amp; Pronunciation Guide</strong></sub>
      </td>
    </tr>
    <tr>
      <td width="50%" align="center">
        <img src="docs/assets/showcase/queue.png" alt="Smart Queue — Backdrop Blur & Drag Orchestration" width="94%" /><br />
        <sub><strong>Smart Queue &nbsp;&middot;&nbsp; Backdrop Blur &amp; Drag Orchestration</strong></sub>
      </td>
      <td width="50%" align="center">
        <img src="docs/assets/showcase/explore.png" alt="Explore — Quick Vibes, Moods & Trending" width="94%" /><br />
        <sub><strong>Explore &nbsp;&middot;&nbsp; Quick Vibes, Moods &amp; Trending</strong></sub>
      </td>
    </tr>
    <tr>
      <td width="50%" align="center">
        <img src="docs/assets/showcase/library.png" alt="Library — Offline, Cached & Local Collections" width="94%" /><br />
        <sub><strong>Library &nbsp;&middot;&nbsp; Offline, Cached &amp; Local Collections</strong></sub>
      </td>
      <td width="50%" align="center">
        <img src="docs/assets/showcase/artist.png" alt="Artist Stage — Immersive Full-Bleed Poster" width="94%" /><br />
        <sub><strong>Artist Stage &nbsp;&middot;&nbsp; Immersive Full-Bleed Poster</strong></sub>
      </td>
    </tr>
  </table>
</div>

<p align="center">
  <img src="docs/assets/readme/wave-divider.svg" width="100%" alt="" />
</p>

## Download

Ozone Player requires **Android 8.0+ (API 26)** and ships in two clean build flavors so you stay in control of dependencies.

<div align="center">

| Channel | Link | Notes |
| :--- | :---: | :--- |
| **GitHub Releases** | <a href="https://github.com/aswadhkrishna/OzonePlayer/releases/latest"><img src="https://img.shields.io/badge/Download_APK-Latest_Release-C8FF3D?style=for-the-badge&labelColor=141210&logo=github&logoColor=F5F1EB" alt="GitHub Releases" /></a> | Signed APKs &amp; release changelogs |
| **Obtainium** | <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/aswadhkrishna/OzonePlayer"><img src="https://img.shields.io/badge/Obtainium-Auto_Updates-1F1C18?style=for-the-badge&labelColor=141210&logo=android&logoColor=C8FF3D" alt="Add to Obtainium" /></a> | One-tap automatic GitHub update tracking |
| **FOSS Variant** | `OzonePlayer-v*-foss-arm64-v8a.apk` | Zero Google Play Services; no self-updater; pure-Android mDNS Cast discovery |
| **GMS Variant** | `OzonePlayer-v*-gms-universal.apk` | Universal ABI; includes Media3 Cast, MediaRouter &amp; in-app updater |

</div>

### Install &amp; Auto-Update

#### Option 1: F-Droid / Droid-ify / Neo Store (FOSS arm64-v8a)
Add the self-hosted repository in your F-Droid client:
- **Repository URL:** `https://aswadhkrishna.github.io/OzonePlayer/fdroid/repo`
- **SHA-256 Fingerprint:** `F0952CF2AB89CCB4AF24D67497363EF81FA742E76B4E00B4E1B6C7E975E0FF98`

1. Open **F-Droid**, **Droid-ify**, or **Neo Store** &rarr; **Repositories** &rarr; **Add repository**.
2. Paste the URL and SHA-256 fingerprint above, save, and refresh.
3. Install **OzonePlayer** (`com.ozone.player`, FOSS arm64-v8a build).

#### Option 2: Obtainium (GitHub Releases)
1. Open **Obtainium** &rarr; **Add App** (or tap the **Obtainium** badge above).
2. **App source URL:** `https://github.com/aswadhkrishna/OzonePlayer`
3. **APK filter regular expression:**
   - **FOSS (arm64-v8a, de-Googled):** `-foss-arm64-v8a\.apk$`
   - **GMS (universal, includes Cast &amp; in-app updater):** `-gms-universal\.apk$`
4. Tap **Add** and install.

<sub><em>Official Website &amp; Documentation: <a href="https://aswadhkrishna.github.io/OzonePlayer/">aswadhkrishna.github.io/OzonePlayer</a> &nbsp;&middot;&nbsp; <a href="PRIVACY.md">Privacy Policy</a></em></sub>

<p align="center">
  <img src="docs/assets/readme/wave-divider.svg" width="100%" alt="" />
</p>

## Architecture

<p align="center">
  <img src="docs/assets/readme/dsp-pipeline.svg" width="100%" alt="Audio Signal Chain: Multi-Source Streams -> Rust DSP Core (ozone-dsp) -> Dual Play L/R Split -> Hi-Res Audio Output" />
</p>

Ozone Player separates UI, domain logic, playback orchestration, and native DSP into **21 Gradle modules** plus the standalone **`rust/ozone-dsp`** crate, enforcing strict **Clean Architecture** and **Unidirectional Data Flow (UDF)**:

- **Presentation:** Jetpack Compose, Ozone Glass Design System (`:designsystem`), GPU-accelerated Haze blur &amp; gesture physics
- **Playback &amp; Native DSP:** Media3 ExoPlayer, `:core:audio-dsp`, and native Rust `ozone-dsp` (UniFFI bridge, 15-band ISO EQ, Space3D, FFT spectrum)
- **Ingestion &amp; Metadata:** `:core:innertube`, `:spotifycore`, `:flaccore`, `:lyrics/*` (6 providers), `:canvas`, `:shazamkit`, `:lastfm`, SOCKS5 proxy support
- **Realtime Sync &amp; Storage:** Cloudflare Workers + SQLite Durable Objects relay (`server/cloudflare-worker`), Room ORM (`:database`), sandboxed Jetpack DataStore

<details>
<summary><strong>&#128295; Building from Source</strong></summary>

<br />

*Prerequisites:* Android Studio with AGP support, JDK 21, Android SDK 37 (`compileSdk` / `targetSdk` 37, `minSdk` 26), and Rust toolchain (for `rust/ozone-dsp` native builds).

```bash
git clone https://github.com/aswadhkrishna/OzonePlayer.git
cd OzonePlayer
./gradlew assembleGmsRelease
# Or for the Google-free flavor:
./gradlew assembleFossRelease
# Built APKs are written to: app/build/outputs/apk/<flavor>/release/
```

</details>

<details>
<summary><strong>&#9881;&#65039; Account Setup (Spotify / YouTube Music)</strong></summary>

<br />

Ozone Player is fully functional out of the box without signing in. Logging in is optional and only required to sync personal playlists, likes, and recommendations. All credentials remain exclusively on your device inside encrypted/sandboxed storage.

**Connecting Spotify**
1. Open **Settings** &rarr; **Account** &rarr; **Spotify** &rarr; tap **Log In**.
2. Sign in with your standard Spotify credentials inside the secure in-app browser window.
3. Your session cookie (`sp_dc`) is captured automatically and stored locally on your device.

**Connecting YouTube Music**
- **Method 1 (Google Account):** Open **Settings** &rarr; **Account** &rarr; **YouTube** and sign in using the secure in-app authentication sheet.
- **Method 2 (Token / Cookie Input):** If you use two-factor authentication or prefer manual setup, navigate to **Settings** &rarr; **Account** &rarr; **Token Editor** and paste your session cookies directly.

</details>

<details>
<summary><strong>&#128214; Detailed Module Graph &amp; Developer Docs</strong></summary>

<br />

**Project Modules (`settings.gradle.kts`):**
- Core: `:app`, `:designsystem`, `:database`, `:core`, `:core:innertube`, `:core:audio-dsp`
- Lyrics Providers: `:lyrics:kugou`, `:lyrics:lrclib`, `:lyrics:simpmusic`, `:lyrics:betterlyrics`, `:lyrics:unison`, `:lyrics:youlyplus`
- Integrations &amp; Media: `:lastfm`, `:canvas`, `:shazamkit`, `:spotifycore`, `:flaccore`
- Extraction &amp; Utilities: `:moriextractor`, `:morideobfuscator`, `:morideobfuscator-quickjs`, `:cipher-api`
- Native DSP &amp; Relay: `rust/ozone-dsp/`, `server/cloudflare-worker/`, `server/node-relay/`

**Documentation:**
- [Architecture Overview &amp; Layer Rules](docs/architecture/ARCHITECTURE.md)
- [Full Module Catalog &amp; Graph](docs/architecture/MODULES.md)
- [Architectural Decision Records (ADRs)](docs/architecture/DECISIONS.md)
- [Design Component Guide](docs/design/COMPONENT_GUIDE.md)
- [Coding Standards &amp; Rules](docs/development/CODING_STANDARD.md)
- [Contribution Guidelines](CONTRIBUTING.md)

</details>

<p align="center">
  <img src="docs/assets/readme/wave-divider.svg" width="100%" alt="" />
</p>

## Contributing &amp; Support

Ozone Player is free, open source, and community-driven. Contributions across code, translations, documentation, and bug reports are welcome:

- Star the repository on [GitHub](https://github.com/aswadhkrishna/OzonePlayer) to support visibility
- Read our [Contribution Guidelines](CONTRIBUTING.md) before opening a PR
- Report bugs or suggest features via the [Issue Tracker](https://github.com/aswadhkrishna/OzonePlayer/issues) or the in-app **Report an issue** sheet
- Help localize Ozone Player into additional languages via pull request

<p align="center">
  <img src="docs/assets/readme/wave-divider.svg" width="100%" alt="" />
</p>

## Acknowledgments

Ozone Player is based on **[ArchiveTune](https://github.com/rukamori/ArchiveTune)** by Rukamori and contributors, and is built on the shoulders of the open-source community:

- **[ArchiveTune](https://github.com/rukamori/ArchiveTune)** — by Rukamori and contributors, providing the solid playback foundations, rich settings base, and core architecture.
- **[Meld](https://github.com/FrancescoGrazioso/Meld)** — for the conceptual breakthrough and implementation of the Spotify hybrid integration.
- **[Stash](https://github.com/rawnaldclark/Stash)** — for inspiration in organizing lossless FLAC streaming and download pipelines.
- **[Metrolist](https://github.com/mostafaalagamy/Metrolist)** &amp; **[SimpMusic](https://github.com/maxrave-dev/SimpMusic)** — for early lyrics parsing and interface inspirations.
- **[PixelPlayer](https://github.com/theovilardo/PixelPlayer)** — for swipe kinematics ideas and queue structure.
- **[QBDLX](https://github.com/ImAiiR/QobuzDownloaderX)** — for the lossless audio streaming infrastructure.
- **[LRCLIB](https://lrclib.net/)** &amp; **[BetterLyrics](https://better-lyrics.boidu.dev/)** — for the open synchronized lyrics databases.

---

## License &amp; Legal Disclaimer

### License
Ozone Player is free software licensed under the **GNU General Public License v3.0 (GPLv3)**.  
You may freely copy, modify, and redistribute the source code provided you preserve copyright notices and distribute derivative works under the same GPL-3.0 license. See [LICENSE](LICENSE) for the full text.

### Disclaimer
Ozone Player is an independent third-party client. It is **not affiliated with, endorsed by, or sponsored by Google LLC, YouTube Music, Spotify AB, Apple Inc., or JioSaavn**. The application is provided for personal use only as a tool for managing your own library.

---

<div align="center">
  <sub>Crafted with obsession over every frame &amp; sample &nbsp;&middot;&nbsp; Enjoy the music.</sub>
</div>
