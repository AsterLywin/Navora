#!/usr/bin/env python3
"""Architecture guard: file size + module dependency direction.

Rules
1. No Kotlin main-source file over 1500 lines, except the documented
   allowlist below. Allowlisted files carry a hard cap (their size when
   listed) so they can shrink but never grow; split them and remove the
   entry instead of raising the cap.
2. Dependencies flow one way: feature -> core/player-api/sources,
   core -> core, player:service -> player:api/core/sources,
   sources -> core, app/desktop -> anything. In particular no
   feature->feature and no core->feature edges.
3. Every rememberSaveable carries an explicit stable key. Auto keys
   depend on the composition group, so moving code into a helper
   composable (or updating the app) silently loses saved state.

Run: python3 tools/check_architecture.py  (exit 1 on violation)
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAX_LINES = 1500

# path -> (cap, reason). Caps are the size when listed: shrink-only.
ALLOWLIST = {
    "core/media/src/main/kotlin/io/github/asterlywin/navora/core/media/EnStrings.kt":
        (1614, "generated from strings.xml by tools/export_translations.py"),
    "feature/nowplaying/src/main/kotlin/io/github/asterlywin/navora/feature/nowplaying/NowPlayingScreen.kt":
        (1749, "player screen; split pending phone verdict on animation batch"),
    "feature/nowplaying/src/main/kotlin/io/github/asterlywin/navora/feature/nowplaying/NowPlayingMenus.kt":
        (1564, "player menus; split with NowPlayingScreen"),
    "core/database/src/main/kotlin/io/github/asterlywin/navora/core/database/LibraryRepository.kt":
        (1718, "single repository over Room DAOs; split by aggregate pending"),
}

# module -> prefixes it may depend on (its own group always allowed for core)
def allowed(src: str, dst: str) -> bool:
    if src in ("app", "desktop"):
        return True
    if src.startswith("feature/"):
        return dst.startswith(("core/", "player/api", "sources/"))
    if src.startswith("core/"):
        return dst.startswith("core/")
    if src == "player/service":
        return dst.startswith(("player/api", "core/", "sources/"))
    if src == "player/api":
        return dst.startswith("core/")
    if src.startswith("sources/"):
        return dst.startswith(("sources/", "core/"))
    return False


def main() -> int:
    errors = []
    for kt in sorted(ROOT.rglob("src/main/**/*.kt")):
        if "build" in kt.parts:
            continue
        rel = kt.relative_to(ROOT).as_posix()
        lines = sum(1 for _ in kt.open(encoding="utf-8", errors="replace"))
        if rel in ALLOWLIST:
            cap, reason = ALLOWLIST[rel]
            if lines > cap:
                errors.append(f"{rel}: {lines} lines exceeds allowlist cap {cap} ({reason})")
        elif lines > MAX_LINES:
            errors.append(f"{rel}: {lines} lines exceeds {MAX_LINES}; split it "
                          f"(or allowlist with reason in tools/check_architecture.py)")
    for gradle in sorted(ROOT.rglob("build.gradle.kts")):
        if "build" in gradle.parts or gradle.parent == ROOT:
            continue
        src = gradle.parent.relative_to(ROOT).as_posix()
        for m in re.finditer(r'project\(":([^"]+)"\)', gradle.read_text(encoding="utf-8")):
            dst = m.group(1).replace(":", "/")
            if not allowed(src, dst):
                errors.append(f"{src} -> {dst}: reverse/forbidden module dependency")
    # Silent-error budget: runCatching in main sources may only shrink.
    # New code should use typed results / explicit error surfacing instead.
    budget = 458
    count = 0
    for kt in ROOT.rglob("src/main/**/*.kt"):
        if "build" in kt.parts:
            continue
        count += kt.read_text(encoding="utf-8", errors="replace").count("runCatching")
    if count > budget:
        errors.append(f"runCatching count {count} exceeds budget {budget}; "
                      f"use a typed result or surface the error")
    # Explicit saved-state keys (rule 3).
    for kt in sorted(ROOT.rglob("src/main/**/*.kt")):
        if "build" in kt.parts:
            continue
        text = kt.read_text(encoding="utf-8", errors="replace")
        for m in re.finditer(r"rememberSaveable\(", text):
            window = text[m.start():m.start() + 300]
            if "key =" not in window and "key=" not in window:
                line = text[:m.start()].count("\n") + 1
                rel = kt.relative_to(ROOT).as_posix()
                errors.append(f"{rel}:{line}: rememberSaveable without explicit key")
    if errors:
        print("Architecture guard FAILED:")
        for e in errors:
            print(" -", e)
        return 1
    print("Architecture guard OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
