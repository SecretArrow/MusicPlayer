//! App state — shared between the render thread and event handlers.

use audio_core::{EqSettings, PlaybackController};
use parking_lot::RwLock;
use std::collections::HashMap;
use std::sync::Arc;

use crate::theme::Theme;
use crate::ui::HitRegion;

/// Shared play queue handle (same instance the controller holds).
pub type SharedQueue = Arc<RwLock<TrackQueue>>;

use audio_core::TrackQueue;

/// Decoded cover art cache — runtime only (never persisted).
///
/// Key: library entry id. `Some(Some(img))` = decoded + ready to draw;
/// `Some(None)` = checked, this track has no embedded artwork (draw the
/// gradient fallback); missing key = not checked yet → call
/// [`AppState::load_cover`] once, then draw the fallback this frame.
pub type CoverCache = Arc<RwLock<HashMap<String, Option<vello::peniko::Image>>>>;

/// Global app state.
pub struct AppState {
    pub controller: Arc<PlaybackController>,
    /// Play queue (shuffle/repeat/current selection live here).
    pub queue: SharedQueue,
    /// Scanned library (track metadata for display + path lookups).
    pub library: Arc<RwLock<Library>>,
    /// Optional handle to the live CPAL output stream (None when built
    /// without the `audio` feature). UI volume / mute / EQ changes are
    /// pushed to this handle so they reach the audio thread.
    #[cfg(feature = "audio")]
    pub audio_output: Option<Arc<audio_core::audio_output::AudioOutput>>,
    /// Playlist store (user-created playlists). Persisted to disk on
    /// every mutation via [`AppState::persist_playlists`] so the user's
    /// playlists survive across app restarts.
    pub playlists: Arc<RwLock<audio_core::PlaylistStore>>,
    pub theme: RwLock<Theme>,
    /// Current view: home / library / playlists / now playing.
    pub view: RwLock<View>,
    /// Whether the EQ panel is open.
    pub show_eq: RwLock<bool>,
    /// Whether the queue panel is open (panel UI pending).
    #[allow(dead_code)]
    pub show_queue: RwLock<bool>,
    /// Logical window size (DPI-independent).
    pub window_size: RwLock<(f32, f32)>,
    /// DPI scale factor.
    pub scale: RwLock<f32>,
    /// UI volume 0..1 (visual state + pushed to audio backend on change).
    pub volume: RwLock<f32>,
    pub muted: RwLock<bool>,
    /// EQ state (preset name, bands, preamp dB, enabled flag).
    /// Pushed to controller + audio_output whenever it changes.
    pub eq: RwLock<EqSettings>,
    /// Hit regions produced by the last `ui::render` — rebuilt every frame.
    pub hit_zones: RwLock<Vec<HitRegion>>,
    /// Last cursor position in window (physical) coordinates.
    pub mouse_pos: RwLock<(f64, f64)>,
    /// Left mouse button currently held down?
    pub mouse_down: RwLock<bool>,
    /// Monotonic elapsed seconds (for blink/pulse animations).
    pub elapsed: RwLock<f64>,
    /// Decoded cover-art cache (see [`CoverCache`]).
    pub covers: CoverCache,
}

/// Top-level view enum — mirrors the web app's `View`.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
#[allow(dead_code)] // mirrors the full web app view set; more views land later
pub enum View {
    #[default]
    Home,
    Library,
    Playlists,
    NowPlaying,
    Queue,
    Lyrics,
    Search,
    Recent,
    Genre,
    Stats,
    Settings,
}

impl AppState {
    pub fn new(
        controller: Arc<PlaybackController>,
        queue: SharedQueue,
        library: Arc<RwLock<Library>>,
        playlists: Arc<RwLock<audio_core::PlaylistStore>>,
        #[cfg(feature = "audio")] audio_output: Option<Arc<audio_core::audio_output::AudioOutput>>,
    ) -> Self {
        let eq = EqSettings::default();
        let s = Self {
            controller,
            queue,
            library,
            #[cfg(feature = "audio")]
            audio_output,
            playlists,
            theme: RwLock::new(Theme::default()),
            view: RwLock::new(View::default()),
            show_eq: RwLock::new(false),
            show_queue: RwLock::new(false),
            window_size: RwLock::new((1280.0, 800.0)),
            scale: RwLock::new(1.0),
            volume: RwLock::new(0.8),
            muted: RwLock::new(false),
            eq: RwLock::new(eq.clone()),
            hit_zones: RwLock::new(Vec::new()),
            mouse_pos: RwLock::new((0.0, 0.0)),
            mouse_down: RwLock::new(false),
            elapsed: RwLock::new(0.0),
            covers: Arc::new(RwLock::new(HashMap::new())),
        };
        // Apply initial volume + EQ to the audio backend.
        s.apply_volume();
        s.apply_eq(&eq);
        s
    }

    /// Persist the current library index to disk. Best-effort; logs on
    /// failure. Call after any mutation that changes which tracks the
    /// user has in their library (import, delete, metadata edit).
    pub fn persist_library(&self) {
        let lib = self.library.read().clone();
        crate::persist::save_library(&lib);
    }

    /// Persist the current playlist store to disk. Best-effort; logs on
    /// failure. Call after any playlist mutation (create / delete /
    /// rename / add / remove / reorder).
    pub fn persist_playlists(&self) {
        let store = self.playlists.read().clone();
        crate::persist::save_playlists(&store);
    }

    /// Push current `volume` + `muted` state to the audio backend (if any).
    /// Linear gain: muted → 0, else volume (0..1) so 1.0 = unity.
    pub fn apply_volume(&self) {
        #[cfg(feature = "audio")]
        if let Some(out) = &self.audio_output {
            let muted = *self.muted.read();
            let vol = *self.volume.read();
            out.set_muted(muted);
            out.set_volume(if muted { 0.0 } else { vol });
        }
        // Without the audio feature there's nothing to push; the visual
        // volume/mute state is preserved on AppState for UI display only.
    }

    /// Push EQ settings to the playback controller + audio output EQ chain.
    /// `sample_rate` defaults to the engine rate when not known yet.
    pub fn apply_eq(&self, settings: &EqSettings) {
        self.controller.set_eq(settings.clone());
        #[cfg(feature = "audio")]
        if let Some(out) = &self.audio_output {
            out.update_eq(settings, audio_core::ENGINE_SAMPLE_RATE as f64);
        }
    }

    /// Lazily load + decode the embedded artwork of a library track into the
    /// [`CoverCache`]. Idempotent — already-checked tracks return
    /// immediately. The heavy work (file read + decode + resize) happens on
    /// the caller's thread: layouts call this at most once per track id per
    /// session (only when the id is missing from the cache), so a render
    /// frame pays for it exactly once, never repeatedly.
    pub fn load_cover(&self, id: &str) {
        if self.covers.read().contains_key(id) {
            return;
        }
        // Snapshot what we need under the read lock, then release it before
        // doing I/O — never hold a lock across the decode below.
        let (path, has_artwork) = {
            let lib = self.library.read();
            match lib.get(id) {
                Some(entry) => (entry.path.clone(), entry.has_artwork),
                None => {
                    // Track vanished from the library — remember "no cover"
                    // so we don't retry it every frame.
                    self.covers.write().insert(id.to_string(), None);
                    return;
                }
            }
        };
        let decoded = if !has_artwork {
            None
        } else {
            read_and_decode_artwork(&path)
        };
        self.covers.write().insert(id.to_string(), decoded);
    }
}

/// Decode a track's embedded artwork into a Vello-drawable RGBA image,
/// downscaled so the longest side is at most 512 px (covers are drawn at
/// thumbnail size; decoding at full resolution would just waste memory).
fn read_and_decode_artwork(path: &std::path::Path) -> Option<vello::peniko::Image> {
    let meta = audio_core::metadata::read_from_file(path).ok()?;
    let artwork = meta.artwork?;
    let dynamic = image::load_from_memory(&artwork.data).ok()?;
    let rgba = dynamic.to_rgba8();
    // Aspect-preserving downscale to ≤512 px on the longest side.
    let (w, h) = rgba.dimensions();
    let (tw, th) = if w.max(h) > 512 {
        let scale = 512.0 / w.max(h) as f32;
        (
            (w as f32 * scale).round().max(1.0) as u32,
            (h as f32 * scale).round().max(1.0) as u32,
        )
    } else {
        (w, h)
    };
    let resized = if (tw, th) == (w, h) {
        rgba
    } else {
        image::imageops::resize(&rgba, tw, th, image::imageops::FilterType::Triangle)
    };
    Some(vello::peniko::Image::new(
        vello::peniko::Blob::new(std::sync::Arc::new(resized.into_raw())),
        vello::peniko::Format::Rgba8,
        tw,
        th,
    ))
}

use audio_core::Library;
