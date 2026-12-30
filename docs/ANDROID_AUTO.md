# Android Auto Integration

## Overview

The Android app provides **proper** Android Auto support via AndroidX Media3's
`MediaLibraryService`. This is not a simulated projection — it uses the
platform's real MediaBrowserService2 protocol that Auto head units connect
to. The browse tree is built from the **real on-device library**
(`SharedLibraryState`, populated by `LibraryRepository`'s MediaStore scan and
SAF imports — no demo tracks).

## Implementation

### Service declaration (AndroidManifest.xml)

```xml
<service
    android:name=".media.MusicPlayerMediaService"
    android:exported="true"
    android:foregroundServiceType="mediaPlayback">
    <intent-filter>
        <action android:name="androidx.media3.session.MediaLibraryService" />
        <action android:name="android.media.browse.MediaBrowserService" />
    </intent-filter>
</service>
```

### Automotive descriptor (res/xml/automotive_app_desc.xml)

```xml
<automotiveApp>
    <uses name="media" />
</automotiveApp>
```

This declares to Android Auto that the app provides media content.

### Service implementation

`MusicPlayerMediaService` extends `MediaLibrarySession.Callback`:

1. **`onGetLibraryRoot`** — returns the root MediaItem (the app itself, browsable, not playable).
2. **`onGetChildren`** — for `root`, returns the top-level categories (via `MediaLibraryTree` + `SharedLibraryState`):
   - `albums` — Album folder
   - `artists` — Artist folder
   - `genres` — Genre folder (genre falls back to `"Music"` where MediaStore's `GENRE` column is unreliable)
   - `tracks` — Flat track list
   - `playlists` — User playlists folder (only when playlists exist)
3. For each category folder, returns the appropriate items (album covers, artist names, etc.) — all derived from the real persisted library, never from fixtures.

### MediaSession

Built via `MediaLibrarySession.Builder(this, player, callback)`:

- Audio attributes: `USAGE_MEDIA` + `AUDIO_CONTENT_TYPE_MUSIC`
- Audio focus handling: enabled (pauses on calls, ducking on notifications)
- Becoming-noisy handling: enabled (pauses on headphone disconnect)
- Session activity: `MainActivity` (so tapping the notification opens the app)

### Foreground playback

The service runs as a foreground service with type `mediaPlayback`, which
allows it to continue playing when the screen is off and the app is
backgrounded.

Required permissions:
```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
```

### Android Auto features supported

| Feature | Status |
| --- | --- |
| Media browsing (root → albums/artists/genres/tracks/playlists) | ✅ (sections configurable in Settings > Android Auto) |
| Play / Pause | ✅ |
| Next / Previous | ✅ |
| Seek forward / backward | ✅ |
| Track title, artist, album display | ✅ |
| Artwork display | ⚠️ gradient fallback (embedded-artwork loader not wired in yet) |
| Queue management | ✅ |
| Shuffle | ✅ |
| Repeat (off/all/one) | ✅ |
| Voice-assisted media selection | ✅ (`onSearch`/`onGetSearchResult` + `onSetMediaItems` query fallback — title/artist/album matching; toggleable in settings) |
| Bluetooth media controls | ✅ (via MediaSession) |
| Lock-screen controls | ✅ (via MediaSession notification) |
| Connection/disconnection handling | ✅ (MediaSession lifecycle) |
| Playback state preservation (phone ↔ car) | ✅ (MediaController reconnects) |
| Content style hint (list / grid) | ✅ (Settings > Android Auto > Content style) |

## Settings (Settings > Android Auto)

All preferences live in the `player_auto_prefs` DataStore and are read live by
the media service, so a change is reflected the next time the car browses —
even when Android Auto cold-starts the service with no UI in the process
(`MusicPlayerMediaService.onCreate` loads them synchronously).

| Setting | Effect |
| --- | --- |
| Android Auto (master switch) | Off → the root is served non-browsable, children return empty and voice search returns nothing; the car skips the app. Phone playback/notification unaffected. |
| Browse sections (Albums / Artists / Genres / Tracks / Playlists) | Filters which folders appear at the root of the car browse tree. Playlists additionally require ≥1 playlist. |
| Content style (default / list / grid) | Sends the platform `CONTENT_STYLE_*_HINT` extras on every browsable and playable item (frozen `android.media.browse` contract; unsupported head units ignore it). |
| Voice search | Gates the car/voice search callbacks — `onSearch`, `onGetSearchResult` and the `onSetMediaItems` raw-query fallback — off returns no results so the assistant falls through to other apps. |

The service loads the same store the ViewModel writes, so phone-side changes
reach the car without a restart of either process.


## Testing

### Emulator

```bash
# Install Android Auto emulator (Head Unit Server, DHU)
# https://developer.android.com/training/cars/testing

# Start the Desktop Head Unit
adb forward tcp:5277 tcp:5277
desktop-head-unit
```

### Automated tests

`android/app/src/androidTest/java/com/musicplayer/app/MediaServiceTest.kt`:
- Service starts and exposes a MediaLibrarySession
- Root item is browsable
- Browsing root returns the top-level categories (albums / artists / genres / tracks, plus playlists when they exist)
- Play/pause/seek work via MediaController

## Limitations

- The Rust audio engine is wired to ExoPlayer's pipeline for now (ExoPlayer
  handles platform integration; Rust handles decoding + queue + EQ). A
  future refactor can replace ExoPlayer's `MediaSource` with a custom one
  that pulls samples from the Rust ring buffer.
- Android Auto voice search is implemented via the Media3 search callbacks
  (`onSearch` + `onGetSearchResult`, plus the `onSetMediaItems` raw-query
  fallback for hands-free "play …" commands); custom voice intents beyond
  media search are not implemented.
- Artwork on Auto head units is a gradient fallback — the Android UI has no
  embedded-artwork loader yet (desktop decodes embedded covers natively).
- Genre grouping falls back to `"Music"` on devices where MediaStore's
  `GENRE` column is unreliable.
- Crossfade is a stored preference only — a single ExoPlayer instance
  cannot crossfade between two MediaItems.
- EQ goes through the platform `android.media.audiofx.Equalizer` and
  depends on the device's band count (commonly 5 bands); the Rust 10-band
  math is mapped onto whatever the device exposes.
