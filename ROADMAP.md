# Navora Roadmap

Decided future work, recorded so it is not forgotten. Items move here only
after a decision; open questions stay out until decided.

## Planned for later updates

- External layout skins: user-installable skin files beyond the four
  built-in layout presets (Classic, Compact, Immersive, Minimal).
  Decided 2027-01-01: postponed to a later update, not in the current scope.
- Windows version rewritten in Rust. Decided 2026-12-27: Android stays
  Kotlin; the Rust Windows architecture is designed separately later,
  after Android is stable.
- Release line: take the current beta (0.7.0 test builds) to a
  signed public release — release signing, store/listing basics
  and the stability bar for calling it stable. Planned; no date
  decided.
- Language packs completion: grow the seeded starter packs
  (ar/de/es/fr/ru/tr) toward full coverage with real translations
  and keep the template in sync as strings change. Planned; no
  date decided, and no machine-translated filler.

- Architecture follow-ups (decided 2027-01-01, after the giant-file
  splits and tools/check_architecture.py guard): interface contracts
  where feature coupling is still direct, one source of truth per
  domain (playback/library state), repository boundaries for
  database/file/network access, and typed errors replacing silent
  runCatching (budget in the guard may only shrink). Incremental,
  each step tested; no big-bang rewrite.
- Remaining allowlisted large files (see tools/check_architecture.py):
  NowPlayingScreen/Menus, LibraryRepository; EnStrings is generated.
  Split when their areas are next touched with phone verdicts.

## Done

- Character of the app, identity, phases 1-8 and the UI/UX overhaul are
  implemented; see git history.
- Exotic formats (APE, DSD, tracker): not required for a professional
  player; postponed to a later update. Decided 2027-01-01.
