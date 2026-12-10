# Catatan push — MusicPlayer

## Status
Commit d7e6bf8 SUDAH dibuat lokal (semua perubahan fitur nyata lengkap),
tetapi BELUM BISA dipush: sandbox ini tidak punya kredensial GitHub
(no gh CLI, no credential helper, no token). `git push origin main` gagal
dengan "could not read Username for 'https://github.com'".

## Yang harus dilakukan user (1 menit)
1. Buka terminal di repo ini, jalankan:
   git push origin main
   (atau push dari mesin dengan kredensial GitHub yang terpasang)
2. Push memicu CI otomatis (no gating, no paths filter):
   - ci-desktop.yml → release `edge` (3 binary desktop)
   - ci-android.yml → release `edge-android` (4 APK signed per-ABI + aab)
3. Verifikasi kedua release assets ter-update ke SHA d7e6bf8.

## Ringkasan commit d7e6bf8 (fitur nyata, semua demo dihapus)
Android: MediaStore scan + persist, SAF import file/folder, permission flow,
real content-URI playback, real 10-band EQ (platform Equalizer + EqBus),
Android Auto browse tree nyata, playlist CRUD persist, DemoTracks dihapus.
Desktop: drag-drop import, ImportFile multi-select (shortcut O), add_file
idempoten, cover art asli (image crate -> peniko cache -> rounded-clip draw).
Verifikasi lokal: audio-core 54 test OK; desktop check+clippy -D warnings OK;
script konsistensi Android PASS 14/0. Detail: download/STATUS.md.
