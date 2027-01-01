# Changelog

All notable changes to Navora are recorded here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Navora is
in beta: version numbers move when a test/release line is cut, and
entries land under *Unreleased* until then.

## [Unreleased]

### Added

- Internet cover art: online artwork lookup for tracks without an
  embedded cover, with the same opt-in, cache-first behaviour as
  online lyrics.

### Changed

- Animations pass across the library, now-playing and settings
  surfaces (transitions and micro-interactions), kept consistent
  with the reduced-motion setting.

### Fixed

- Scroll and interaction lag in large libraries: work moved off
  the main thread, list rendering and artwork loading tightened.
- Stability fixes from the beta test rounds (crashes, stuck
  states and edge cases found on real devices).

## [0.7.0] - test builds

Beta test line (versionName 0.7.0). Test builds of this line were
shared for on-device testing before a public release; they are not
a stable release. The feature set is the one described in
[README.md](README.md): library, playlists and queue, full DSP,
files and network sources (SMB/WebDAV/FTP), internet radio, tags
and lyrics (local and online), themes, widget/Tile/shortcuts,
Android Auto, backup/restore, GitHub-release updates, Persian and
English built in with downloadable language packs, and the
Windows/desktop companion on the shared Kotlin core.
