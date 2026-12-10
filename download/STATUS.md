# STATUS — MusicPlayer (update final, 2026-12-10)

## Rilis TERPUBLISH (standing rule terpenuhi)
- **edge** (desktop): https://github.com/SecretArrow/MusicPlayer/releases/tag/edge
  - musicplayer-desktop-x86_64-windows.zip (5.3 MB)
  - musicplayer-desktop-x86_64-linux.tar.gz (7.8 MB)
  - musicplayer-desktop-aarch64-macos.tar.gz (4.3 MB)
  - Body: "Built from commit 22137f5d" — verified 10:36Z.
- **edge-android**: https://github.com/SecretArrow/MusicPlayer/releases/tag/edge-android
  - musicplayer-arm64-v8a-signed.apk, musicplayer-armeabi-v7a-signed.apk,
    musicplayer-x86-signed.apk, musicplayer-x86_64-signed.apk + app-release.aab
  - Body: "Built from commit 22137f5d" — verified 09:58Z.

## Commit yang dipush ke main (SecretArrow/MusicPlayer)
1. d7e6bf8 — fitur nyata: data+playback asli kedua app (detail di bawah)
2. 858e909/2f81305/c22be4a — untrack artefak lokal (.env, skills/, upload/, kotlinc-check 173MB) + .gitignore
3. 0b6f96b — cargo fmt semua workspace (fix CI gate fmt)
4. ae7117d — fix Kotlin "Unclosed comment": KDoc berisi literal `audio/*` membuka komentar bersarang
5. 22137f5 — fix EqSettings? null-safety di MusicPlayerMediaService (EqBus)
6. ca35adc — chore: ignore __pycache__ — CI hijau, rilis ter-update ke ca35adc5.
7. ce6441c — docs: STATUS.md final — CI hijau penuh, rilis edge ter-update.
8. 5da719a — CI android + desktop (3 OS) hijau penuh TANPA rerun, kedua rilis ter-update ke 5da719ac @ 11:19-11:26Z.
9. 2e582df — docs: verifikasi 5da719a — CI android + desktop 3 OS hijau TANPA rerun, kedua rilis ter-update ke 2e582df @ 11:37-11:48Z; asset terverifikasi downloadable (HTTP 200, content-length cocok).
10. 2461876 (audit 12-10) fix(ci): rename workflow ke nama glob-safe — ROOT CAUSE loop smoke-test dormant 24 hari: nilai `on.workflow_run.workflows` dicocokkan sebagai GLOB PATTERN (github/docs#12572), nama lama ber-em-dash/kurung/'+' TIDAK PERNAH match → 0 trigger dari 63 CI run completed. Rename "CI Desktop native app" / "CI Android native app" + hapus `|| true` di gate lint/test android.
    VERIFIKASI: CI android+desktop 3 OS hijau penuh; kedua rilis ter-update ke 2461876 (13:07/13:13Z); smoke-test terpicu OTOMATIS 2x via workflow_run (event=workflow_run, desktop binary smoke + APK aapt badging hijau) — loop auto-ujilah yang hidup kembali setelah 24 hari mati.

## Perjalanan CI (untuk transparansi)
- c22be4a: 3 workflow merah (cargo fmt gate) → fixed.
- 0b6f96b: android merah (Unclosed comment, cascade ~60 error) → fixed.
- ae7117d: android merah (1 error EqSettings? mismatch) → fixed.
- 22137f5: android HIJAU + rilis edge-android published; desktop: linux+windows hijau, macOS CANCELLED oleh GitHub (kapasitas runner arm64, bukan kode) → rerun via API → attempt 3 semua hijau → rilis edge published.
- Token GitHub dipakai ephemeral via GIT_ASKPASS; file temp dihapus; tidak ada jejak token di repo/working tree (diverifikasi grep).

## Fitur yang rilis (detail)
Android: MediaStore scan + persist DataStore, SAF import folder/file multi, permission flow, ExoPlayer content-URI nyata, EQ platform 10-band via EqBus→RealEqEffect, Android Auto browse tree nyata, playlist CRUD persist.
Desktop: drag-drop file/folder, ImportFile multi-select (rfd, shortcut O), add_file idempoten + test, cover art asli (image crate→peniko cache→rounded-clip draw) di 5 layout.
Catatan jujur: crossfade Android = preferensi saja; artwork Android = gradient fallback; genre fallback "Music"; EQ platform tergantung dukungan perangkat.

## Verifikasi lokal terakhir
audio-core 58 test hijau; desktop check+clippy -D warnings hijau; android/rust check hijau; script konsistensi Android PASS 14/0.
