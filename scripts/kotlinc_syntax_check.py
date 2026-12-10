#!/usr/bin/env python3
"""Per-file kotlinc syntax check.

Runs the bundled kotlinc on each changed Kotlin file in parse-only fashion:
external (androidx/media3/...) references are unresolvable without the
Android classpath, so ONLY syntax/parse errors are counted as failures.
Unresolved-reference errors are expected and filtered out.
"""
import re
import subprocess
import sys
from pathlib import Path

KOTLINC = Path("/home/z/my-project/scripts/kotlinc-check/kotlinc/bin/kotlinc")
FILES = [
    "viewmodel/PlayerViewModel.kt",
    "media/MusicPlayerMediaService.kt",
    "media/MediaLibraryTree.kt",
    "media/RealEqEffect.kt",
    "media/NativeEngine.kt",
    "media/NativeEqMapper.kt",
    "data/LibraryRepository.kt",
    "data/PlaylistRepository.kt",
    "data/Persistence.kt",
    "data/Tracks.kt",
    "data/Playlists.kt",
    "ui/MusicPlayerApp.kt",
    "ui/screens/Common.kt",
    "ui/screens/HomeScreen.kt",
    "ui/screens/LibraryScreen.kt",
    "ui/screens/PlayerScreen.kt",
    "ui/screens/QueueScreen.kt",
    "ui/screens/SettingsScreen.kt",
    "ui/navigation/MusicPlayerNav.kt",
    "ui/theme/ThemeManager.kt",
    "ui/theme/Themes.kt",
    "MainActivity.kt",
    "MusicPlayerApp.kt",
]
BASE = Path("/home/z/my-project/android/app/src/main/java/com/musicplayer/app")

# Error lines that indicate a real parse/syntax problem, not missing deps.
SYNTAX_PAT = re.compile(
    r"^(?:error: )?(expecting\b|unexpected token|unclosed|too many characters"
    r"|expecting an element|expecting a parameter|expected [a-z ]+"
    r"|resolving is not possible|conflicting (?:overloads|declarations)"
    r"|duplicate|name is already defined|not enough information to infer"
    r"|unsafe operator|call is not allowed|cannot access|redeclaration)",
    re.IGNORECASE,
)


def main() -> int:
    if not KOTLINC.exists():
        print("SKIP: kotlinc not found")
        return 0
    failures = []
    for rel in FILES:
        f = BASE / rel
        if not f.exists():
            failures.append((rel, "FILE MISSING"))
            continue
        # -Xparse-only would be ideal but is a frontend-backend flag combination
        # some builds reject; compiling to a scratch dir still surfaces parse errors first.
        proc = subprocess.run(
            [str(KOTLINC), str(f), "-d", "/tmp/kotlinc-out"],
            capture_output=True, text=True, timeout=300,
        )
        err = (proc.stderr or "") + (proc.stdout or "")
        syntax_errors = [
            line for line in err.splitlines()
            if line.strip().startswith("error:")
            and "unresolved reference" not in line
            and "cannot access" not in line
            and "cannot infer" not in line
            and "unresolved import" not in line
        ]
        if syntax_errors:
            failures.append((rel, "\n".join(syntax_errors[:10])))
            print(f"FAIL {rel}")
            for l in syntax_errors[:10]:
                print("   ", l)
        else:
            print(f"OK   {rel} (parse-clean; unresolved refs ignored)")
    print()
    if failures:
        print(f"{len(failures)} file(s) with syntax errors")
        return 1
    print("ALL FILES PARSE-CLEAN")
    return 0


if __name__ == "__main__":
    sys.exit(main())
