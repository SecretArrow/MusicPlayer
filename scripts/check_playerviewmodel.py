#!/usr/bin/env python3
"""Sanity checks for the rewritten PlayerViewModel.kt (no kotlinc available)."""
import re
import sys

PATH = "/home/z/my-project/android/app/src/main/java/com/musicplayer/app/viewmodel/PlayerViewModel.kt"
src = open(PATH, encoding="utf-8").read()

errors = []

# 1. Balanced braces/parens/brackets (strings and comments are conservative:
#    scan a code-only approximation by stripping // comments and block comments)
code = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
code = re.sub(r"//[^\n]*", "", code)
for a, b in [("{", "}"), ("(", ")"), ("[", "]")]:
    if code.count(a) != code.count(b):
        errors.append(f"unbalanced {a}{b}: {code.count(a)} vs {code.count(b)}")

# 2. No demo references remain
for bad in ["DemoTracks", "allTrackIds", "findTrackById", "soundhelix", "SoundHelix", "web demo", "simulated", "simulates"]:
    if bad.lower() in src.lower():
        errors.append(f"demo/simulation leftover: {bad}")

# 3. Imports referenced in code body
imported = re.findall(r"^import\s+([\w.]+)", code, flags=re.M)
for imp in imported:
    short = imp.split(".")[-1]
    # count usages excluding the import line itself
    uses = len(re.findall(r"\b" + re.escape(short) + r"\b", code)) - 1
    if uses < 1:
        errors.append(f"unused import: {imp}")

# 4. Required public API present
required = [
    "val queue", "val isPlaying", "val position", "val duration", "val shuffle",
    "val repeat", "val volume", "val playbackSpeed", "val eq", "val crossfade",
    "val audioQuality", "val likedIds", "val playCounts", "val recentPlayed",
    "val controllerConnected", "val currentTrack", "val currentTrackId",
    "val library", "val playlists", "val scanProgress", "val permissionNeeded",
    "fun playTrack", "fun togglePlayPause", "fun next", "fun prev", "fun seek",
    "fun setShuffle", "fun toggleShuffle", "fun setRepeat", "fun cycleRepeat",
    "fun setVolume", "fun setPlaybackSpeed", "fun setCrossfade", "fun setAudioQuality",
    "fun setEqEnabled", "fun toggleEq", "fun setEqBand", "fun applyEqPreset",
    "fun applyEqPresetAndEnable", "fun toggleLike", "fun moveQueueItem", "fun selectTheme",
    "fun trackById", "fun hasAudioPermission", "fun requestPermission",
    "fun scanDeviceMusic", "fun importFromFolder", "fun importFiles", "fun removeTrack",
    "fun createPlaylist", "fun renamePlaylist", "fun deletePlaylist",
    "fun addTrackToPlaylist", "fun removeTrackFromPlaylist", "fun reorderPlaylist",
    "object EqBus", "class PlayerViewModel",
]
for req in required:
    if req not in src:
        errors.append(f"missing required API: {req}")

# 5. Contract references
for need in ["SharedLibraryState", "LibraryRepository", "PlaylistRepository", "EqBus.current"]:
    if need not in src:
        errors.append(f"missing contract ref: {need}")

# 6. positionPoller must have no simulation else-branch
if "Simulated clock" in src or "dur > 0f && next >= dur" in src:
    errors.append("positionPoller still contains simulation")

print(f"file lines: {src.count(chr(10)) + 1}")
if errors:
    print("FAIL")
    for e in errors:
        print(" -", e)
    sys.exit(1)
print("OK: braces balanced, no demo leftovers, all required API present")
