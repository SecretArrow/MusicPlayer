# MusicPlayer

A cross-platform music player ecosystem with **2 native targets** sharing one Rust audio engine.

## Project layout

```
MusicPlayer/
├── shared/audio-core/           # Shared Rust audio engine (decoder, queue, EQ, library)
├── desktop/                      # Native Rust desktop app (Vello + Winit + CPAL + Symphonia)
├── android/                      # Native Android app (Kotlin + Compose + Media3 + Rust via UniFFI)
├── .github/workflows/            # CI/CD: ci-linux.yml, ci-desktop.yml, ci-android.yml
└── docs/
    ├── ARCHITECTURE.md           # End-to-end architecture overview
    ├── ANDROID_AUTO.md           # Android Auto integration notes
    └── SECURITY.md               # CI/CD signing & secrets handling
```

## Two native targets

| Target | Stack | CI Workflow |
| --- | --- | --- |
| **Linux x64** | Rust (Vello + Winit + CPAL + Symphonia) | `ci-desktop.yml` (matrix) |
| **Windows x64** | Rust (Vello + Winit + CPAL + Symphonia) | `ci-desktop.yml` (matrix) |
| **macOS arm64** | Rust (Vello + Winit + CPAL + Symphonia) | `ci-desktop.yml` (matrix) |
| **Android (all ABIs)** | Kotlin + Compose + Media3 + Rust (UniFFI) | `ci-android.yml` |

## Shared Rust audio engine

`shared/audio-core` is the heart of the ecosystem. Pure Rust, fully unit-tested (36 tests pass).

- **Decoder**: Symphonia-backed. Supports MP3, FLAC, WAV, OGG Vorbis, Opus, AAC, M4A.
- **Queue**: Play queue with shuffle/repeat/play-next/play-next/move/remove.
- **Playlist**: User playlists CRUD with deduplication.
- **Metadata**: lofty-backed ID3 / Vorbis / MP4 tag reading + embedded artwork.
- **Effects**: 10-band biquad EQ (RBJ cookbook) + preamp + soft-clip — 23 presets.
- **Library**: Local filesystem scanner with progress events, deduplication by path hash, search, sort by title/artist/genre, most-played, recently-added.
- **Playback controller**: Background decoder thread feeding a bounded ring buffer; realtime audio callback drains samples. EQ applied in the realtime path.

## CI/CD — no local builds

All release builds happen in GitHub Actions:

- `ci-linux.yml` — Lint, clippy, format, test, doc for `audio-core`.
- `ci-desktop.yml` — Cross-platform build matrix (Windows / Linux / macOS), packaging (ZIP / tar.gz), Wine smoke-test, GitHub Release on **every push to main** (rolling `edge` tag) and on tags.
- `ci-android.yml` — Gradle build with NDK + Rust Android targets, signed split-per-ABI APKs, AAB, GitHub Release on **every push to main** (rolling `edge-android` tag) and on tags.

**Standing rule: every push to `main` publishes a fresh release** — desktop binaries for Windows/Linux/macOS plus signed split-per-ABI APKs (arm64-v8a, armeabi-v7a, x86_64, x86) and AAB for Android. No prerelease, no draft, no paths filter, no schedule: the latest binaries always live at the `edge` / `edge-android` releases, which are marked as the repo's Latest release. See `AGENTS.md` for the full invariant.

Signing secrets are read from GitHub Secrets only — never committed to the repo. See `docs/SECURITY.md`.

## Local development

### Shared audio engine
```bash
cd shared/audio-core
cargo test --no-default-features --features decoder,metadata,effects
```

### Desktop
```bash
cd desktop
cargo build --release
```

### Android
```bash
cd android
./gradlew assembleDebug                # debug APK
./gradlew assembleRelease --split-per-abi   # signed per-ABI APKs (needs secrets in CI)
```

## Status

- ✅ Shared Rust audio engine: 36 unit tests pass
- ✅ Desktop: Vello + Winit + CPAL + Symphonia; CI builds for Win/Linux/macOS
- ✅ Android: Kotlin + Compose + Media3 + UniFFI bridge; CI builds signed APK + AAB
- ✅ CI/CD workflows for both native platforms

## License

MIT
