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

`shared/audio-core` is the heart of the ecosystem. Pure Rust, fully unit-tested (54 tests pass: 38 unit + 16 integration, includes `library::add_file` idempotent import).

- **Decoder**: Symphonia-backed. Supports MP3, FLAC, WAV, OGG Vorbis, Opus, AAC, M4A.
- **Queue**: Play queue with shuffle/repeat/play-next/play-next/move/remove.
- **Playlist**: User playlists CRUD with deduplication.
- **Metadata**: lofty-backed ID3 / Vorbis / MP4 tag reading + embedded artwork.
- **Effects**: 10-band biquad EQ (RBJ cookbook) + preamp + soft-clip — 23 presets.
- **Library**: Local filesystem scanner with progress events, deduplication by path hash, search, sort by title/artist/genre, most-played, recently-added, and `add_file` / `scan_dir_into` for incremental imports.
- **Playback controller**: Background decoder thread feeding a bounded ring buffer; realtime audio callback drains samples. EQ applied in the realtime path.

## Features — real data, real playback

### Android (Kotlin + Compose + Media3 + UniFFI)

- **Real data layer**: `LibraryRepository` scans on-device audio via **MediaStore** (API-24-safe columns only) and persists the user library as JSON in **DataStore**; `PlaylistRepository` does full playlist CRUD (create / rename / delete / add / remove / reorder) with persistence. The old `DemoTracks`/SoundHelix fixtures are gone entirely — no hardcoded demo content remains.
- **Real media layer**: `MediaLibraryTree` + `SharedLibraryState` build a genuine Android Auto browse tree (albums / artists / genres / tracks / playlists) from the live library. `RealEqEffect` attaches the platform `android.media.audiofx.Equalizer` (10-band when the device supports it) to the ExoPlayer audio session; the media service collects `EqBus` and applies EQ changes live.
- **Real PlayerViewModel**: `scanDeviceMusic()` device scan, `importFromFolder()` / `importFiles()` via DocumentsContract SAF (`OpenDocumentTree` / `OpenMultipleDocuments` + `takePersistableUriPermission`) with `MediaMetadataRetriever` metadata extraction; runtime permission flow for `READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE`; playback resolves real content URIs through the `MediaController`; the position poller only reports real controller positions (no simulated clock); playlist CRUD, likes, history and last-played position are persisted.
- **Real screens**: Home / Library / Queue / Player / Settings all consume `vm.library`; SAF launchers for folder/file import; long-press actions (remove, add-to-playlist); playlist detail with reordering; permission card and empty states.
- **minSdk 24**.

### Desktop (Rust + Vello + Winit + CPAL + Symphonia)

- **Drag-and-drop import**: drop files or a folder onto the window — `DroppedFile` / `DroppedFiles` events feed `audio_core::library::add_file` / `scan_dir_into`, persist the library, and flag `LIBRARY_DIRTY` (atomic) so the next frame redraws.
- **File-picker import**: `ImportFile` via `rfd` multi-select dialog with an audio-extension filter (MP3/FLAC/WAV/OGG/M4A/AAC/Opus), bound to shortcut `O`.
- **Incremental library**: `add_file` indexes idempotently (dedup by path via `find_by_path`) with unit coverage.
- **Real cover art**: `AppState.covers` cache + `load_cover` decode path (image crate, Triangle-filter resize to ≤512 px, `peniko::Image` RGBA8) and `Painter::draw_cover_art` (aspect-cover crop + rounded-rect clip via `push_layer` `Mix::Clip`), consumed by the layouts.

### Known limitations (documented honestly)

- **Android crossfade** is a stored preference only — a single ExoPlayer instance cannot crossfade between two `MediaItem`s.
- **Android album artwork** is rendered as a gradient fallback; an embedded-artwork loader is not wired into the Android UI yet (desktop already decodes embedded covers).
- **Android genre**: the MediaStore `GENRE` column is unstable across devices/OEMs, so genre falls back to `"Music"` at scan time (Media3 voice/tag metadata can refine it later).
- **Android EQ** goes through the platform `android.media.audiofx.Equalizer` and depends on the device's supported band count (commonly 5 bands); the Rust 10-band math is mapped onto whatever the device exposes.

## CI/CD — no local builds

All release builds happen in GitHub Actions:

- `ci-linux.yml` — Lint, clippy, format, test, doc for `audio-core`.
- `ci-desktop.yml` — Cross-platform build matrix (Windows / Linux / macOS), packaging (ZIP / tar.gz), Wine smoke-test, GitHub Release on **every push to main** (a new versioned `vX.Y.Z` tag) and on tags.
- `ci-android.yml` — Gradle build with NDK + Rust Android targets, signed split-per-ABI APKs, AAB, GitHub Release on **every push to main** (a new versioned `vX.Y.Z-android` tag) and on tags.

**Standing rule: every push to `main` publishes a fresh versioned release** — desktop binaries for Windows/Linux/macOS plus signed split-per-ABI APKs (arm64-v8a, armeabi-v7a, x86_64, x86) and AAB for Android. No prerelease, no draft, no paths filter, no schedule, no rolling `edge` tags: each push bumps and publishes a new permanent versioned tag (`vX.Y.Z` for desktop, `vX.Y.Z-android` for android, both from the same push), and the newest one is marked as the repo's Latest release. See `AGENTS.md` for the full invariant.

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

- ✅ Shared Rust audio engine: 54 tests pass (38 unit + 16 integration)
- ✅ Desktop: Vello + Winit + CPAL + Symphonia; drag-and-drop + picker import; embedded cover art; CI builds for Win/Linux/macOS
- ✅ Android: Kotlin + Compose + Media3 + UniFFI bridge; MediaStore library + SAF import + persisted playlists; Android Auto browse tree; platform EQ; CI builds signed APK + AAB
- ✅ CI/CD workflows for both native platforms

## License

MIT
