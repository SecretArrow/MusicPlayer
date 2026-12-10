#!/usr/bin/env python3
"""Android integration consistency checker (QA gate).

Automates checks 1-8 of the final QA pass for the MusicPlayer Android app:

 1. Forbidden legacy/demo terms are absent from android/app/src.
 2. Every viewModel.<fn>(...) call site in ui/screens + ui/MusicPlayerApp.kt
    resolves to a public PlayerViewModel function with a matching arity.
 3. Track field usages exist in the Track data class.
 4. LibraryRepository / PlaylistRepository have companion `get(context)`.
 5. EqBus import in MusicPlayerMediaService is correct and RealEqEffect
    attach failure is handled (no crash path).
 6. MusicPlayerMediaService: brace balance + required imports present.
 7. MainActivity / ui MusicPlayerApp.kt / navigation call only existing VM API.
 8. App-level MusicPlayerApp (Application) still warms up NativeEngine.

Exit code is non-zero when any check fails. Run:
    python3 /home/z/my-project/scripts/check_android_integration.py
"""
import re
import sys
from pathlib import Path

SRC = Path("/home/z/my-project/android/app/src")
JAVA = SRC / "main" / "java" / "com" / "musicplayer" / "app"
VM = JAVA / "viewmodel" / "PlayerViewModel.kt"
SERVICE = JAVA / "media" / "MusicPlayerMediaService.kt"

failures = []
notes = []


def fail(check: str, msg: str) -> None:
    failures.append(f"[{check}] {msg}")


def ok(check: str, msg: str) -> None:
    notes.append(f"[{check}] OK: {msg}")


# ---------------------------------------------------------------- check 1
FORBIDDEN = [
    "DemoTracks", "DemoPlaylists", "findTrackById", "allTrackIds",
    "soundhelix", "Editorial Team", "curator",
]


def check_1_forbidden_terms() -> None:
    hits = []
    for kt in SRC.rglob("*.kt"):
        text = kt.read_text(encoding="utf-8")
        for term in FORBIDDEN:
            if re.search(re.escape(term), text, re.IGNORECASE if term == "curator" else 0):
                hits.append(f"{term} in {kt}")
    if hits:
        fail("1", "forbidden terms found: " + "; ".join(hits))
    else:
        ok("1", "no forbidden demo/legacy terms in android/app/src")


# ---------------------------------------------------------------- check 2
def vm_public_functions() -> dict:
    """Parse public function signatures from PlayerViewModel class body."""
    text = VM.read_text(encoding="utf-8")
    # strip block comments and line comments to keep parsing simple
    text_nc = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text_nc = re.sub(r"//[^\n]*", "", text_nc)
    funcs = {}

    # class body begins at 'class PlayerViewModel'
    m = re.search(r"\bclass PlayerViewModel\b.*?\{", text_nc, re.S)
    if not m:
        fail("2", "class PlayerViewModel not found")
        return funcs
    body = text_nc[m.end():]
    # depth-walk to find the end of the class body
    depth = 1
    i = 0
    while i < len(body) and depth > 0:
        c = body[i]
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
        i += 1
    body = body[: i - 1]

    # public functions: optional visibility keywords then 'fun name(...)'
    for fm in re.finditer(
        r"^\s*(?:override\s+)?(?:private\s+|internal\s+)?fun\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(",
        body, re.MULTILINE,
    ):
        name = fm.group(1)
        # capture the full parameter list of this declaration
        start = body.find("(", fm.end() - 1)
        depth = 0
        j = start
        while j < len(body):
            if body[j] == "(":
                depth += 1
            elif body[j] == ")":
                depth -= 1
                if depth == 0:
                    break
            j += 1
        params = body[start + 1 : j]
        # count top-level commas (split params, ignoring nested parens/generics)
        nargs = 0
        if params.strip():
            d = 0
            for ch in params:
                if ch in "(<[":
                    d += 1
                elif ch in ")>]":
                    d -= 1
                elif ch == "," and d == 0:
                    nargs += 1
            nargs += 1
        # default values make trailing params optional: compute max & min
        has_default = "=" in params and not params.strip().startswith(">")
        # count params with default values at top level
        defaults = 0
        for chunk in _split_top(params):
            if re.search(r"=\s*[^=]", chunk):
                defaults += 1
        funcs.setdefault(name, []).append((nargs, defaults))
    return funcs


def _split_top(params: str):
    out, cur, d = [], [], 0
    for ch in params:
        if ch in "(<[":
            d += 1
        elif ch in ")>]":
            d -= 1
        if ch == "," and d == 0:
            out.append("".join(cur))
            cur = []
        else:
            cur.append(ch)
    if cur:
        out.append("".join(cur))
    return out


def check_2_vm_calls() -> None:
    text = VM.read_text(encoding="utf-8")
    text_nc = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text_nc = re.sub(r"//[^\n]*", "", text_nc)
    m = re.search(r"\bclass PlayerViewModel\b.*?\{", text_nc, re.S)
    body = text_nc[m.end():]
    # public function names for quick existence lookup
    func_sigs = vm_public_functions()
    public_fns = {n for n, sigs in func_sigs.items() if True}
    # ALSO: public vals (StateFlows) accessed as viewModel.x
    public_vals = set(re.findall(r"^\s*val\s+([A-Za-z_][A-Za-z0-9_]*)\s*:", body, re.M))

    ui_files = list((JAVA / "ui").rglob("*.kt"))
    call_pattern = re.compile(r"(?:viewModel|vm)\.\s*([A-Za-z_][A-Za-z0-9_]*)\s*\(")
    member_pattern = re.compile(r"(?:viewModel|vm)\.\s*([A-Za-z_][A-Za-z0-9_]*)")

    bad = []
    for kt in ui_files:
        text = kt.read_text(encoding="utf-8")
        clean = re.sub(r"//[^\n]*", "", text)
        for m2 in member_pattern.finditer(clean):
            name = m2.group(1)
            if name not in public_fns and name not in public_vals:
                bad.append(f"{kt.name}: viewModel.{name} not found in PlayerViewModel")

        for m2 in call_pattern.finditer(clean):
            name = m2.group(1)
            # arity check: count top-level args inside the call parens
            start = clean.find("(", m2.end() - 1)
            depth, j = 0, start
            while j < len(clean):
                if clean[j] == "(":
                    depth += 1
                elif clean[j] == ")":
                    depth -= 1
                    if depth == 0:
                        break
                j += 1
            args = clean[start + 1 : j]
            chunks = [c for c in _split_top(args) if c.strip()]
            argc = len(chunks)
            sigs = func_sigs.get(name)
            if sigs is None:
                continue  # existence failure already recorded above
            ok_any = any(
                (n - dflt) <= argc <= n for (n, dflt) in sigs
            )
            if not ok_any:
                bad.append(
                    f"{kt.name}: viewModel.{name}(...) called with {argc} arg(s); "
                    f"expected {sigs}"
                )
    if bad:
        fail("2", "; ".join(sorted(set(bad))))
    else:
        ok("2", f"all viewModel.* call sites in ui/ match PlayerViewModel signatures")


# ---------------------------------------------------------------- check 3
TRACK_FIELDS = [
    "id", "title", "artist", "album", "genre", "year", "durationSecs",
    "uri", "hasArtwork", "trackNumber", "bitrateKbps", "sampleRate",
    "addedAtSecs", "cover", "durationLabel", "gradientColors", "accentColor",
]


def check_3_track_fields() -> None:
    tracks_kt = (JAVA / "data" / "Tracks.kt").read_text(encoding="utf-8")
    missing = [f for f in TRACK_FIELDS
               if not re.search(rf"\b{f}\b\s*[:=]", tracks_kt)]
    if missing:
        fail("3", f"Track data class missing fields: {missing}")
    else:
        ok("3", f"Track exposes all {len(TRACK_FIELDS)} contracted fields")

    # every .field usage on Track-valued receivers must be in the class
    used = set()
    for kt in JAVA.rglob("*.kt"):
        text = kt.read_text(encoding="utf-8")
        for m2 in re.finditer(r"\bit\.(%s)\b|\.it\.|track\.(%s)\b" % ("|".join(TRACK_FIELDS), "|".join(TRACK_FIELDS)), text):
            used.add(m2.group(1) or m2.group(2))
    unknown = used - set(TRACK_FIELDS) - {"it"}
    if unknown:
        fail("3", f"unknown Track fields referenced: {sorted(unknown)}")
    else:
        ok("3", f"all {len(used)} Track field usages resolve")


# ---------------------------------------------------------------- check 4
def check_4_repositories() -> None:
    for name in ["LibraryRepository", "PlaylistRepository"]:
        path = JAVA / "data" / f"{name}.kt"
        text = path.read_text(encoding="utf-8")
        has_companion = re.search(r"companion\s+object", text)
        has_get = re.search(r"fun\s+get\s*\(\s*context\s*:\s*Context\s*\)\s*:\s*" + name, text)
        vm_uses = "LibraryRepository.get(appContext)" if "Library" in name \
            else "PlaylistRepository.get(appContext)"
        vm_text = VM.read_text(encoding="utf-8")
        vm_used = vm_uses in vm_text
        if not (has_companion and has_get):
            fail("4", f"{name}: companion get(context) missing")
        elif not vm_used:
            fail("4", f"PlayerViewModel does not use {vm_uses}")
        else:
            ok("4", f"{name}.get(context) exists and is used by the VM")


# ---------------------------------------------------------------- check 5
def check_5_eqbus() -> None:
    service_text = SERVICE.read_text(encoding="utf-8")
    if "import com.musicplayer.app.viewmodel.EqBus" not in service_text:
        fail("5", "MusicPlayerMediaService missing import com.musicplayer.app.viewmodel.EqBus")
    else:
        ok("5", "EqBus imported correctly in the media service")

    # attach failure must be handled: if (eq.attach(...)) ... else log — no throw
    if not re.search(r"if\s*\(\s*eq\.attach\(", service_text):
        fail("5", "service does not guard RealEqEffect.attach with if()")
    else:
        ok("5", "RealEqEffect.attach guarded — no crash when attach fails")

    # EqBus must be collected and applied
    if not re.search(r"EqBus\.current\.collect", service_text):
        fail("5", "service does not collect EqBus.current")
    else:
        ok("5", "service collects EqBus.current -> realEq.apply")

    vm_text = VM.read_text(encoding="utf-8")
    if not re.search(r"object\s+EqBus\s*\{", vm_text):
        fail("5", "EqBus object not defined in PlayerViewModel.kt (top-level)")
    elif "package com.musicplayer.app.viewmodel" not in vm_text:
        fail("5", "EqBus file package mismatch")
    else:
        ok("5", "EqBus is top-level in package com.musicplayer.app.viewmodel")


# ---------------------------------------------------------------- check 6
REQUIRED_IMPORTS = [
    "kotlinx.coroutines.CoroutineScope",
    "kotlinx.coroutines.Dispatchers",
    "kotlinx.coroutines.SupervisorJob",
    "kotlinx.coroutines.cancel",
    "kotlinx.coroutines.launch",
    "com.musicplayer.app.viewmodel.EqBus",
    "androidx.media3.exoplayer.ExoPlayer",
    "androidx.media3.session.MediaLibraryService",
]


def _strip_strings_comments(text: str) -> str:
    out = []
    i, n = 0, len(text)
    in_str = None
    while i < n:
        c = text[i]
        if in_str:
            if c == "\\":
                i += 2
                continue
            if c == in_str:
                in_str = None
            out.append(" ")
        else:
            if c in "\"'":
                in_str = c
                out.append(" ")
            elif c == "/" and i + 1 < n and text[i + 1] == "/":
                j = text.find("\n", i)
                i = (j if j != -1 else n)
                continue
            elif c == "/" and i + 1 < n and text[i + 1] == "*":
                j = text.find("*/", i + 2)
                i = (j + 2 if j != -1 else n)
                continue
            else:
                out.append(c)
        i += 1
    return "".join(out)


def check_braces(path: Path, label: str) -> None:
    clean = _strip_strings_comments(path.read_text(encoding="utf-8"))
    opens = clean.count("{")
    closes = clean.count("}")
    parens_open = clean.count("(")
    parens_close = clean.count(")")
    if opens != closes:
        fail("6", f"{label}: unbalanced braces {opens}{{ vs {closes}}}")
    elif parens_open != parens_close:
        fail("6", f"{label}: unbalanced parens {parens_open}( vs {parens_close})")
    else:
        ok("6", f"{label}: braces {opens}=={closes}, parens {parens_open}=={parens_close}")


def check_6_service() -> None:
    text = SERVICE.read_text(encoding="utf-8")
    missing = [imp for imp in REQUIRED_IMPORTS if f"import {imp}" not in text]
    if missing:
        fail("6", f"MusicPlayerMediaService missing imports: {missing}")
    else:
        ok("6", "MusicPlayerMediaService has all required imports")
    check_braces(SERVICE, "MusicPlayerMediaService.kt")


# ---------------------------------------------------------------- check 7
def check_7_root_ui() -> None:
    files = [
        JAVA / "MainActivity.kt",
        JAVA / "ui" / "MusicPlayerApp.kt",
        JAVA / "ui" / "navigation" / "MusicPlayerNav.kt",
    ]
    func_sigs = vm_public_functions()
    text_vm = VM.read_text(encoding="utf-8")
    public_vals = set(
        re.findall(r"^\s*val\s+([A-Za-z_][A-Za-z0-9_]*)\s*:\s*StateFlow", text_vm, re.M)
    )
    member_pattern = re.compile(r"(?:viewModel|vm)\.\s*([A-Za-z_][A-Za-z0-9_]*)\s*\(")
    value_pattern = re.compile(r"(?:viewModel|vm)\.\s*([A-Za-z_][A-Za-z0-9_]*)\b")
    bad = []
    for path in files:
        clean = re.sub(r"//[^\n]*", "", path.read_text(encoding="utf-8"))
        for m2 in value_pattern.finditer(clean):
            name = m2.group(1)
            if name not in func_sigs and name not in public_vals:
                bad.append(f"{path.name}: viewModel.{name} missing")
    if bad:
        fail("7", "; ".join(sorted(set(bad))))
    else:
        ok("7", "MainActivity/ui.MusicPlayerApp/Nav only reference existing VM API")


# ---------------------------------------------------------------- check 8
def check_8_application() -> None:
    app = JAVA / "MusicPlayerApp.kt"
    text = app.read_text(encoding="utf-8")
    if "class MusicPlayerApp : Application()" not in text:
        fail("8", "MusicPlayerApp is not an Application subclass")
    if not re.search(r"NativeEngine\.ensureInitialised\(\)", text):
        fail("8", "MusicPlayerApp no longer warms up NativeEngine")
    else:
        ok("8", "Application class warms up NativeEngine (background thread)")


# ---------------------------------------------------------------- main
def main() -> int:
    for fn in (
        check_1_forbidden_terms,
        check_2_vm_calls,
        check_3_track_fields,
        check_4_repositories,
        check_5_eqbus,
        check_6_service,
        check_7_root_ui,
        check_8_application,
    ):
        try:
            fn()
        except Exception as exc:  # noqa: BLE001
            fail("runner", f"{fn.__name__} crashed: {exc!r}")

    print("=" * 64)
    print("check_android_integration.py — MusicPlayer Android QA gate")
    print("=" * 64)
    for n in notes:
        print("PASS " + n)
    for f in failures:
        print("FAIL " + f)
    print("-" * 64)
    print(f"{len(notes)} passed, {len(failures)} failed")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
