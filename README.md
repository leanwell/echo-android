<div align="center">
  <img src="assets/readme-logo.svg" width="320" alt="Echo" />
  <p>
    <strong>A lightweight, native Android YouTube Music client built with Kotlin, Jetpack Compose, and Rust.</strong>
  </p>
  <p>
    <a href="https://github.com/leanwell/echo-android/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/leanwell/echo-android/ci.yml?branch=main&amp;label=CI&amp;logo=githubactions&amp;logoColor=white&amp;style=flat" alt="CI" /></a>
    <a href="https://github.com/leanwell/echo-android/actions/workflows/release-apk.yml"><img src="https://img.shields.io/github/actions/workflow/status/leanwell/echo-android/release-apk.yml?label=Release%20APK&amp;logo=githubactions&amp;logoColor=white&amp;style=flat" alt="Release APK" /></a>
    <a href="https://github.com/leanwell/echo-android/releases/latest"><img src="https://img.shields.io/github/v/release/leanwell/echo-android?label=Release&amp;color=8A33D8&amp;style=flat" alt="Latest Release" /></a>
    <a href="https://github.com/leanwell/echo-android/releases"><img src="https://img.shields.io/github/downloads/leanwell/echo-android/total?label=Downloads&amp;color=8A33D8&amp;style=flat" alt="Total Downloads" /></a>
    <a href="#getting-started-android"><img src="https://img.shields.io/badge/Android-13%2B%20(API%2033)-3DDC84?logo=android&amp;logoColor=white&amp;style=flat" alt="Android 13+ (API 33)" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/leanwell/echo-android?label=License&amp;color=blue&amp;style=flat" alt="License" /></a>
  </p>
  <p>
    <a href="https://github.com/leanwell/echo-android/releases/latest">
      <img src="assets/download-apk-button.svg" width="236" alt="Download Latest APK" />
    </a>
    <br />
    <sub>Opens the latest release — expand <strong>Assets</strong> and tap the <code>.apk</code> file to install (Android 13+).</sub>
  </p>
</div>

---

Echo brings native AGSL audio-reactive shaders, liquid glass surfaces, and syllable-synced karaoke lyrics to YouTube Music on Android — powered by a shared pure-Rust audio and catalog engine ([`echo-core`](rust/echo-core)) ported from [Echo for Windows](https://github.com/leanwell/echo-windows).

## Architecture Overview

| Layer | Stack | Responsibility |
| --- | --- | --- |
| **UI & Motion** | Kotlin + Jetpack Compose + [`fletchmckee/liquid`](https://github.com/fletchmckee/liquid) | Responsive phone/landscape UI, liquid glass surfaces, AGSL ambient backdrop shaders, custom cover transitions |
| **System Media** | AndroidX Media3 (`MediaSessionService`) + Foreground Service | Lock-screen artwork, notification transport controls, Bluetooth/headset media keys |
| **Native Core** | Rust (`echo-core`) via UniFFI (`16 KB` page-aligned `.so`) | Pure-Rust InnerTube/`rustypipe` catalog & stream resolution, SQLite library/cache, lyrics sync, FFT beat analysis |
| **Audio & AI** | `rodio` + `oboe` + ONNX Runtime Android | Low-latency native Oboe output, 10-band EQ, equal-power crossfade, on-device MDX-Net stem separation |

## Features

### Game Mode (Minimal AMOLED & Ultra-Low Footprint)
- **Audio-Only Pure-Black Mode**: Switches Echo to a flat `#000000` text-only AMOLED player with Echo's purple accent, keeping playback, queue, search, saved tracks, and Media3 controls active while eliminating shaders, images, gradients, shadows, and Compose spring animations.
- **Burn-In Protection & Screen Keep-Awake**: Subtly shifts UI content by `±2 dp` every 45 seconds and sets `FLAG_KEEP_SCREEN_ON` while Game Mode is active.
- **Instant Cache & Resource Reclamation**: Drops image/motion-art overhead and streamlines playback so Echo stays ultra-responsive alongside games or low-power sessions.

### Discovery & Library
- **Home & Discover**: Responsive sections for personalized top picks, playlists, new releases, and top artists, with glass context menus to save, queue, add to playlists, or dismiss items from Home.
- **Instant & Full Search**: Live search bar with sanitized queries and categorized results across songs, albums, playlists, artists, and optional YouTube videos.
- **Saved Collection & Custom Playlists**: Local SQLite persistence (`rusqlite`) for saved tracks, albums, recently played history, and custom playlists (create, rename, custom/collage covers, add/remove tracks).

### Playback, 10-Band EQ, Crossfade & Media3
- **Pure-Rust Streaming**: Resolves M4A/AAC streams using pure-Rust InnerTube extraction, `rustypipe`, and embedded QuickJS signature evaluation with automatic chunked range retries and LRU disk caching.
- **10-Band Equalizer**: Real-time biquad EQ (`32 Hz` to `16 kHz`) with adjustable overall intensity (`0%–150%`) and presets (`Flat`, `Bass Boost`, `Vocal`, `Treble`, `Acoustic`, `Electronic`, `Custom`).
- **Equal-Power Crossfade & Sleep Timer**: Smoothly overlaps outgoing and incoming tracks (`2.1s` to `12.0s` / `10%–100%`), supports Auto-Radio continuous queueing, shuffle, repeat (`Off`, `All`, `One`), audio output device switching, and a countdown / end-of-track sleep timer.
- **Android Media3 Integration**: Foreground playback service with lock-screen artwork, notification controls, and Bluetooth/hardware media key support.

### Maximized Player & Animated Artwork
- **Adaptive Layouts**: Supports portrait square cover, full-bleed cover, and split landscape layouts with customizable cover transition styles (`Card Swap`, `Depth Flip`, etc.) and interactive `UP NEXT` / `LYRICS` panels.
- **720p Motion Artwork**: Optional animated album artwork playback powered by [artwork.boidu.dev](https://github.com/boidushya/artwork.boidu.dev) with local cache management.

### Karaoke Vocal Removal Suite
- **4 Vocal-Removal Methods**: Switch seamlessly between **AI MDX-Net** (`UVR-MDX-NET-Inst_HQ_3.onnx` downloaded on demand ~70 MB via ONNX Runtime Android, with LRU stem caching and optional DSP preview while separating), **YouTube Music Instrumental** (auto-match with configurable duration tolerance), **Spectral STFT DSP**, and **Hard Phase Cancel**.

### Synchronized Lyrics & Featured Themes
- **Multi-Library Lyrics Picker**: Reorderable priority list across **Better Lyrics Unison**, **Better Lyrics API**, **LRCLIB**, **NetEase**, and **YouTube Music**, with per-track refresh and timing sync offset (`-2.00s` to `+2.00s` in `0.25s` steps).
- **Karaoke & Motion**: Sub-pixel word-by-word sweep, glow effect, optional Letter Wave motion, focus depth fade, background vocals, and optional translation/romanization.
- **7 Featured Themes**: `Default`, `HDR`, `Spotlight`, `Minimal`, `Apple Music`, `Dynamic Background`, and `Lucid`.

### Audio-Reactive AGSL Shaders & Liquid Glass UI
- **Dynamic Ambient Backdrop**: Real-time AGSL shader driven by album art dominant colors and live FFT audio beat reactivity, paired with `fletchmckee/liquid` glass navigation bars and overlays.
- **Deep Customization**: Customizable seekbar colors (hue picker + album art matching), 7-tab Settings (`General`, `Look`, `Motion`, `Audio`, `EQ`, `Karaoke`, `Lyrics`) plus a dedicated bottom About & Updates section, and clipboard JSON preferences Import / Export / Reset.

## Getting Started (Android)

### Installing a Release APK

<p>
  <a href="https://github.com/leanwell/echo-android/releases/latest">
    <img src="assets/download-apk-button.svg" width="236" alt="Download Latest APK" />
  </a>
</p>

Open the [latest release](https://github.com/leanwell/echo-android/releases/latest), expand **Assets**, and download the signed `.apk` file — requires **Android 13 / API 33** or newer.

### Prerequisites (Building from Source)
- **Android Studio / Android SDK** with **Compile/Target SDK 37** (`minSdk = 33`) and **Android NDK** (`30.0.16248370` or newer)
- **JDK 17+** (Java 11 bytecode target)
- **Rust toolchain** (`rustup` with Edition 2024 support) and Android targets:
  ```powershell
  rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
  ```
- **Python 3.10+** (invoked automatically by Gradle via `scripts/build_rust_android.py` to cross-compile `echo-core`, verify 16 KB `PT_LOAD` alignment, and generate UniFFI Kotlin bindings)

### Build & Run

```powershell
git clone https://github.com/leanwell/echo-android.git
cd echo-android

# Build debug APK (defaults to arm64-v8a and compiles rust/echo-core automatically)
.\gradlew.bat :app:assembleDebug

# Build release APK across arm64-v8a, armeabi-v7a, and x86_64
.\gradlew.bat :app:assembleRelease -PechoAllAbis=true

# Optional: skip Rust recompilation during Kotlin/Compose-only iterations
.\gradlew.bat :app:assembleDebug -PskipRustBuild=true
```

> **Note:** Point `sdk.dir` in `local.properties` (or set `ANDROID_HOME`) to your Android SDK installation before building.

## Tools, Libraries & Credits

### Core Android & Rust Stack
- **[Jetpack Compose](https://developer.android.com/compose)** & **Material 3** — Native declarative UI & AGSL shader integration
- **[fletchmckee/liquid](https://github.com/fletchmckee/liquid)** (`1.1.1`, Apache-2.0) — Liquid glass surfaces and backdrop refraction
- **[AndroidX Media3](https://developer.android.com/media/media3)** (`1.6.1`, Apache-2.0) — MediaSession & foreground audio service
- **[Coil 3](https://coil-kt.github.io/coil/)** (`3.1.0`, Apache-2.0) — Album art loading and transformations
- **[ONNX Runtime Android](https://onnxruntime.ai/)** (`1.20.0`, MIT) — On-device AI instrumental stem separation
- **[UniFFI](https://mozilla.github.io/uniffi-rs/)** (`0.28`, MPL-2.0) — Rust-to-Kotlin FFI bindings
- **[rustypipe](https://crates.io/crates/rustypipe)** (`0.11`, GPL-3.0) — Pure-Rust YouTube / YouTube Music InnerTube client
- **[rodio](https://crates.io/crates/rodio)** (`0.23`) & **[oboe](https://crates.io/crates/oboe)** (`0.6`) — Audio decoding, mixing, and native Android Oboe output
- **[rustfft](https://crates.io/crates/rustfft)** (`6`) & **[rusqlite](https://crates.io/crates/rusqlite)** (`0.43`) — Audio FFT DSP and bundled SQLite persistence

### AI Models, Lyrics APIs & Design Credits
- **[UVR-MDX-NET](https://github.com/TRvlvr/model_repo)** (`UVR-MDX-NET-Inst_HQ_3.onnx`) — Optional on-device AI instrumental stem separation
- **[Better Lyrics](https://github.com/boidushya/better-lyrics)** & **[Unison](https://unison.betterlyrics.org)** — Inspiration for the lyrics synchronization UI, shader controls, and TTML/word-sync API support
- **[Better Lyrics Shaders](https://github.com/better-lyrics/shaders)** & **[artwork.boidu.dev](https://github.com/boidushya/artwork.boidu.dev)** (boidushya, GPL-3.0) — Inspiration and public API for optional animated album artwork lookup
- **Featured Theme Inspirations**: `BetterLyrics` (`Default`, `HDR`, `Spotlight`), `Semicolonhope` (`Minimal`), `tposejank` (`Apple Music`), `chengggit` (`Dynamic Background`), and `drago-oo` (`Lucid`)
- **[LRCLIB](https://lrclib.net)** & **NetEase** — Synchronized and plain lyrics API sources

See [CREDITS.md](CREDITS.md) for full author, license, and dependency attributions.

## Disclaimer

Echo is an unofficial, non-commercial mobile client created for personal and educational use. It is not affiliated with, endorsed by, or connected to Google LLC, YouTube, or YouTube Music. All trademarks, album artwork, music streams, and lyrics belong to their respective owners and providers.
