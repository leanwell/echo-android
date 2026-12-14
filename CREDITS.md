# Echo — Credits & Open-Source Attributions

Echo for Android is built on top of open-source Kotlin/Android libraries, Rust crates, machine-learning models, lyrics APIs, and community design inspirations. We gratefully acknowledge all authors, maintainers, and contributors below.

---

## Android & Kotlin Dependencies

| Library | Version | Authors / Maintainers | License | Purpose in Echo |
| --- | --- | --- | --- | --- |
| [Jetpack Compose](https://developer.android.com/compose) | BOM `2026.02.01` | Google / Android Open Source Project | Apache-2.0 | Declarative native Android UI and Material 3 components |
| [liquid](https://github.com/fletchmckee/liquid) | `1.1.1` | Fletcher McKee (`fletchmckee`) | Apache-2.0 | Real-time refracting liquid glass surfaces and backdrop effects |
| [AndroidX Media3](https://developer.android.com/media/media3) | `1.6.1` | Google / Android Open Source Project | Apache-2.0 | `MediaSessionService`, lock-screen & Bluetooth controls, playback notifications |
| [Coil 3](https://coil-kt.github.io/coil/) | `3.1.0` | Coil Contributors | Apache-2.0 | Asynchronous album artwork loading and image transformations |
| [ONNX Runtime Android](https://onnxruntime.ai/) | `1.20.0` | Microsoft | MIT | On-device AI instrumental vocal separation (`UVR-MDX-NET`) |
| [JNA](https://github.com/java-native-access/jna) | `5.15.0` | Java Native Access Contributors | Apache-2.0 / LGPL-2.1 | Native FFI bridge backing UniFFI Kotlin bindings |
| [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | `1.10.1` | JetBrains | Apache-2.0 | Structured concurrency and reactive state flows |
| [Inter](https://rsms.me/inter/) | — | Rasmus Andersson | SIL OFL 1.1 | Bundled UI and lyrics typography |

---

## Core Rust Dependencies (`echo-core`)

| Crate | Version | Authors / Maintainers | License | Purpose in Echo |
| --- | --- | --- | --- | --- |
| [uniffi](https://mozilla.github.io/uniffi-rs/) | `0.28` | Mozilla & contributors | MPL-2.0 | Rust-to-Kotlin FFI code generation and bindings |
| [rustypipe](https://crates.io/crates/rustypipe) | `0.11` | ThetaDev | GPL-3.0 | Pure-Rust YouTube / YouTube Music InnerTube client |
| [rodio](https://crates.io/crates/rodio) | `0.23` | RustAudio / Pierre Krieger & contributors | MIT / Apache-2.0 | Audio decoding, EQ, crossfade, and mixing pipeline |
| [oboe](https://crates.io/crates/oboe) | `0.6` | Katyo & contributors | Apache-2.0 | Low-latency native Android C++ Oboe audio output |
| [rustfft](https://crates.io/crates/rustfft) | `6` | Elliott Mahler | MIT / Apache-2.0 | Fast Fourier Transform for STFT/ISTFT audio DSP & stem separation |
| [ringbuf](https://crates.io/crates/ringbuf) | `0.4` | Alexey Gerasev | MIT / Apache-2.0 | Lock-free ring buffer for audio streaming & beat analysis |
| [rusqlite](https://crates.io/crates/rusqlite) | `0.43` | rusqlite contributors (bundles SQLite, Public Domain) | MIT | Local SQLite persistence for saved items, history, and caches |
| [tokio](https://crates.io/crates/tokio) | `1` | Tokio Contributors | MIT | Asynchronous runtime and background task scheduling |
| [reqwest](https://crates.io/crates/reqwest) | `0.12` | Sean McArthur | MIT / Apache-2.0 | Rustls HTTP client for streaming, artwork, and lyrics APIs |
| [image](https://crates.io/crates/image) | `0.25` | image-rs contributors | MIT / Apache-2.0 | Album artwork decoding, letterbox cropping, and palette extraction |
| [quick-xml](https://crates.io/crates/quick-xml) | `0.37` | Johann Tuffe & contributors | MIT | TTML / XML lyrics parsing |
| [rquickjs-sys](https://crates.io/crates/rquickjs-sys) | `0.9` | DelSkayn & contributors | MIT | Embedded QuickJS runtime for YouTube player signature evaluation |
| [serde](https://crates.io/crates/serde) & [serde_json](https://crates.io/crates/serde_json) | `1` | Erick Tryzelaar & David Tolnay | MIT / Apache-2.0 | Preferences and cache serialization |
| [thiserror](https://crates.io/crates/thiserror) | `2` | David Tolnay | MIT / Apache-2.0 | Typed library error handling |
| [tracing](https://crates.io/crates/tracing) & [android_logger](https://crates.io/crates/android_logger) | `0.1` / `0.14` | Tokio Contributors / rust-mobile | MIT / Apache-2.0 | Structured diagnostic logging to Android Logcat |
| [parking_lot](https://crates.io/crates/parking_lot) | `0.13` | Amanieu d'Antras | MIT / Apache-2.0 | Fast synchronization primitives |

---

## AI Models & Runtimes

- **[UVR-MDX-NET-Inst_HQ_3.onnx](https://github.com/TRvlvr/model_repo)** — Ultimate Vocal Remover MDX-Net model by Anjok07 / TRvlvr (also mirrored via [`seanghay/uvr_models`](https://huggingface.co/seanghay/uvr_models) on HuggingFace), used for optional on-device AI instrumental stem separation.
- **[ONNX Runtime Android](https://mvnrepository.com/artifact/com.microsoft.onnxruntime/onnxruntime-android/1.20.0)** (`1.20.0`, MIT, Microsoft) — Native Android ONNX Runtime inference engine.

---

## Lyrics APIs, Design Inspirations & Sibling Project

- **[Echo for Windows](https://github.com/leanwell/echo-windows)** — Original Windows desktop YouTube Music client built with Rust + GPUI.
- **[Better Lyrics](https://github.com/boidushya/better-lyrics)** (boidushya) & **[Unison](https://unison.betterlyrics.org)** — Inspiration for Echo's synchronized lyrics UX, shader controls, and TTML/word-sync API support. All rendering, AGSL shaders, and animation logic in Echo Android are implemented cleanly from scratch in Kotlin, Jetpack Compose, and Rust.
- **[Better Lyrics Shaders](https://github.com/better-lyrics/shaders)** & **[artwork.boidu.dev](https://github.com/boidushya/artwork.boidu.dev)** (boidushya, GPL-3.0) — Inspiration and public API for optional Apple Music animated album artwork lookup.
- **Featured Theme Inspirations**:
  - `BetterLyrics` (`Default`, `HDR`, `Spotlight`)
  - `Semicolonhope` (`Minimal`)
  - `tposejank` (`Apple Music`)
  - `chengggit` (`Dynamic Background`)
  - `drago-oo` (`Lucid`)
- **[LRCLIB](https://lrclib.net)** — Open synchronized and plain lyrics library.
- **NetEase Cloud Music** & **YouTube Music** — Additional lyrics and catalog sources.
