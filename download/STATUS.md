# STATUS — MusicPlayer: Implementasi Data & Playback Nyata

Tanggal: 2026-12-10 · Cabang: `main` (perubahan di working tree, belum di-commit)

## Ringkasan Pekerjaan

Sesi ini menjadikan kedua platform native pemutar musik sungguhan: menghapus
seluruh data demo (DemoTracks/SoundHelix), menggantinya dengan data perangkat
nyata (MediaStore, SAF), playback dari URI konten asli, browse tree Android
Auto dari library live, EQ platform yang menempel pada audio session ExoPlayer,
serta import drag-and-drop dan cover art embedded di desktop. Pekerjaan
dikerjakan oleh 10 subagent yang diorkestrasi:

1. **Data layer Android** — `LibraryRepository` (scan MediaStore + persist
   JSON manual via DataStore) dan `PlaylistRepository` (CRUD playlist dengan
   persistensi); `DemoTracks`/SoundHelix dihapus total.
2. **Media layer Android** — `MediaLibraryTree` + `SharedLibraryState`
   (browse tree asli untuk Android Auto: albums/artists/genres/tracks/
   playlists).
3. **EQ Android** — `RealEqEffect`: `android.media.audiofx.Equalizer`
   platform 10-band (bila perangkat mendukung) menempel di audio session
   ExoPlayer; service men-collect `EqBus` dan menerapkan perubahan EQ live.
4. **PlayerViewModel Android** — scanDeviceMusic, importFromFolder/
   importFiles via DocumentsContract SAF + MediaMetadataRetriever, alur
   permission READ_MEDIA_AUDIO/READ_EXTERNAL_STORAGE, playback dari content
   URI asli melalui MediaController, positionPoller hanya membaca posisi
   controller nyata (tanpa simulasi jam), playlist CRUD, likes/history/
   lastPlayed dipersist.
5. **Screens Android** — Home/Library/Queue/Player/Settings memakai
   `vm.library`; launcher SAF OpenDocumentTree/OpenMultipleDocuments +
   `takePersistableUriPermission`; long-press remove/add-to-playlist;
   playlist detail dengan reorder; permission card + empty states.
6. **minSdk Android** — diturunkan ke 24.
7. **Desktop drag-and-drop** — DroppedFile → `add_file`/`scan_dir_into` +
   persist + redraw via `LIBRARY_DIRTY` (atomic).
8. **Desktop ImportFile** — `rfd` pick_files multi-select + filter audio,
   shortcut `KeyO`.
9. **Desktop add_file audio-core** — import idempoten via `find_by_path` +
   unit test.
10. **Desktop cover art** — `AppState.covers` cache + `load_cover` (decode
    via crate image, resize ≤512 px Triangle, `peniko::Image` RGBA8) +
    `Painter::draw_cover_art` (aspect-cover crop + rounded clip push_layer
    `Mix::Clip`), dipasang di layouts (subagent pemasang layouts sedang
    berjalan; primitif dan cache sudah tersedia).

Orchestrator memverifikasi hasil antar-subagent, menjahit integration
(seperti EqBus service-side), dan menjalankan verifikasi lokal di bawah.

## Fitur Nyata per Platform

### Android

- **Library nyata**: scan audio di perangkat via MediaStore (kolom aman
  API 24) + persistensi library sebagai JSON di DataStore Preferences.
- **Import nyata**: pilih folder (OpenDocumentTree) atau beberapa file
  (OpenMultipleDocuments) via SAF; tree folder ditelusuri lewat
  DocumentsContract; metadata tiap file dibaca dengan MediaMetadataRetriever;
  URI persistable diambil dengan `takePersistableUriPermission`.
- **Permission nyata**: alur runtime READ_MEDIA_AUDIO (API 33+) /
  READ_EXTERNAL_STORAGE (legacy), dengan permission card di UI.
- **Playback nyata**: memutar dari content URI asli melalui MediaController
  ke MediaLibraryService/ExoPlayer; positionPoller hanya melaporkan posisi
  controller nyata — tidak ada fallback jam simulasi.
- **Playlist nyata**: CRUD lengkap (create/rename/delete/add/remove/reorder)
  dengan persistensi; detail playlist dengan tombol reorder.
- **Persistensi nyata**: likes, history, lastPlayed (posisi terakhir),
  theme, EQ — semuanya bertahan antar sesi.
- **Android Auto nyata**: browse tree dari library live
  (albums/artists/genres/tracks/playlists) melalui MediaLibraryTree +
  SharedLibraryState; bukan overlay demo.
- **EQ nyata**: platform `android.media.audiofx.Equalizer` menempel pada
  audio session ExoPlayer; service mengumpulkan `EqBus` dan menerapkan
  setting EQ secara live.
- **UI nyata**: Home/Library/Queue/Player/Settings memakai `vm.library`;
  long-press (remove, add-to-playlist); empty states.

### Desktop

- **Drag-and-drop**: jatuhkan file atau folder ke jendela → `DroppedFile`
  / `DroppedFiles` memanggil `audio_core::library::add_file` /
  `scan_dir_into`, library dipersist, dan `LIBRARY_DIRTY` (atomic) memicu
  redraw frame berikutnya.
- **Import via picker**: `rfd::AsyncFileDialog` pick_files multi-select
  dengan filter ekstensi audio (mp3, flac, wav, ogg, m4a, aac, opus),
  shortcut keyboard `O`.
- **Library inkremental**: `add_file` idempoten (dedup via `find_by_path`),
  teruji unit.
- **Cover art asli**: `AppState.covers` cache + `load_cover` decode
  embedded artwork via crate image (resize ≤512 px, filter Triangle, RGBA8),
  digambar `Painter::draw_cover_art` dengan aspect-cover crop + rounded-rect
  clip (`push_layer` `Mix::Clip`); layouts memakainya (pemasangan di
  layouts dilakukan subagent terpisah).

## Catatan Jujur (Batasan yang Disengaja)

- **Crossfade Android** = preferensi tersimpan saja. Satu instance ExoPlayer
  tidak bisa crossfade antar dua MediaItem; itu butuh dua player sekaligus.
- **Artwork Android** ditampilkan sebagai gradient fallback; loader artwork
  embedded (getEmbeddedPicture) belum terpasang di UI Android. Desktop
  sudah decode embedded cover asli.
- **Genre Android**: kolom MediaStore `GENRE` tidak stabil antar
  perangkat/OEM, jadi genre fallback ke `"Music"` saat scan (dapat
  disempurnakan dari metadata/voice nanti).
- **EQ Android** lewat platform `android.media.audiofx.Equalizer`, bergantung
  jumlah band yang didukung perangkat (umumnya 5 band); matematika 10-band
  Rust dipetakan ke band yang tersedia; bila perangkat tidak mendukung,
  efek tidak dipasang (Rust EQ tetap aktif di jalur audio UniFFI).
- **Browse tree Auto**: folder Playlists hanya muncul bila ada playlist.

## Status Verifikasi Lokal

- **audio-core**: `cargo test --no-default-features --features
  decoder,metadata,effects` — **54 test hijau** (38 unit + 16 integrasi,
  termasuk test `add_file` idempoten). Cargo lokal 1.100.1.
- **Desktop**: `cargo check --no-default-features` — **EXIT=0** (hanya
  warning dead-code minor, tidak menghalangi build).
- **CI berikutnya**: setelah perubahan ini di-push ke `main`, CI
  (`ci-linux.yml`, `ci-desktop.yml`, `ci-android.yml`) akan memvalidasi
  penuh lint/test/build lintasan, dan sesuai standing rule rilis, job
  `release` pada `ci-desktop.yml` dan `ci-android.yml` (jalan pada setiap
  event non-PR, tanpa filter paths, tanpa draft/prerelease) akan
  mempublikasikan rilis `edge` (biner desktop Win/Linux/macOS) dan
  `edge-android` (APK split-per-ABI signed + AAB) secara otomatis.
  Rilis edge yang baru akan bertanda SHA push terbaru.

## File yang Diubah/Dibuat (Dokumentasi)

- `README.md` — section fitur diperbarui ke kemampuan nyata (Android &
  Desktop) + section Known limitations; section CI/CD & standing rule rilis
  dibiarkan APA ADANYA.
- `docs/ARCHITECTURE.md` — module list desktop & android diperbarui ke
  file nyata; referensi "demo tracks" dihapus.
- `docs/ANDROID_AUTO.md` — kalimat "web app's demo overlay" diganti
  deskripsi library nyata; kategori browse tree (5 kategori) dan tabel
  status disesuaikan; limitation jujur ditambah.
- `download/STATUS.md` — dokumen ini.
