# MusicPlayer — repo rules for agents & contributors

## INVARIANT: always publish binaries + signed APKs at the end of every task

**User's standing rule (verbatim): "ingat ini! selalu rilis publish binary dan apk split per abi signed di setiap akhir"**

Every session/task in this repo MUST end with a fresh release publish. No
exceptions. Concretely, after any change lands on `main`, the CI must have
published (and you must verify, not assume):

| Release | Required assets |
| --- | --- |
| `edge` (desktop) | `musicplayer-desktop-x86_64-windows.zip`, `musicplayer-desktop-x86_64-linux.tar.gz`, `musicplayer-desktop-aarch64-macos.tar.gz` |
| `edge-android` (android) | `musicplayer-arm64-v8a-signed.apk`, `musicplayer-armeabi-v7a-signed.apk`, `musicplayer-x86-signed.apk`, `musicplayer-x86_64-signed.apk`, `app-release.aab` |

Rules that keep this invariant true:

1. **No gating on release.** The `release` jobs in `ci-desktop.yml` and
   `ci-android.yml` run on every non-PR event (`if: github.event_name != 'pull_request'`).
   Never re-add event-type, signing, or schedule gates.
2. **No `paths:` filters on `push:`** — every push to `main` builds and
   publishes. (A paths filter once caused a push to publish nothing.)
3. **No prerelease, no draft.** `prerelease: false` hardcoded;
   `make_latest: true` so the edge release is the repo's Latest release.
4. **Always upload APKs** — the per-ABI APK upload step is unconditional
   (signed when the keystore is present, unsigned fallback otherwise) so
   the android release always contains APKs.
5. **Verify after every push**: both CI runs green, both `release` jobs
   `success`, both edge releases' assets updated to the pushed SHA. If any
   of this fails, the task is NOT done — fix the workflow and re-push.

## Repo scope

Native apps only: `desktop/` (Rust + Vello/Winit/CPAL/Symphonia) and
`android/` (Kotlin + Compose + Media3 + Rust via UniFFI), sharing
`shared/audio-core`. The Next.js web UI was removed (commit 165fb35) — do
not reintroduce web layers, web CI, or web tooling.
