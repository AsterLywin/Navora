# Navora architecture

[فارسی](ARCHITECTURE-fa.md) · [README](../README.md) ·
[Contributing](../CONTRIBUTING.md)

Kotlin + Jetpack Compose + Media3 + Room. A pure-Kotlin shared core
has no Android dependency, so the desktop version (and the planned
Rust Windows rewrite, designed separately) can reuse the same logic,
formats and settings schema. Android lives in the database/media/ui
core modules, the player service, the local/network sources and the
feature UI modules.

## Module map (22 modules)

Shared Kotlin core — no Android dependency:

| Module | Responsibility |
| --- | --- |
| `:core:model` | Domain models (tracks, playlists, queue, settings values) |
| `:core:json` | Small JSON reader/writer used by formats and themes |
| `:core:domain` | Library/queue/playback business logic |
| `:core:dsp-math` | Equalizer/DSP math, crossfade rules |
| `:core:playlist-format` | m3u/xspf import and export |
| `:core:lyrics` | LRC/TTML parsing, synced lyrics, translations |
| `:core:settings-schema` | Typed settings schema shared with desktop |
| `:player:api` | Playback contracts the UI and service share |
| `:sources:api` | Source contracts (local, network, radio) |
| `:desktop` | Pure-JVM desktop app (Swing + Java Sound) |

Android layer:

| Module | Responsibility |
| --- | --- |
| `:core:database` | Room database, DAOs, library repository |
| `:core:media` | Tag reading/writing, cover art, lyrics sidecars, ReplayGain analysis, MusicBrainz/Cover Art Archive clients |
| `:core:ui` | Shared Compose components, motion, track rows |
| `:player:service` | Foreground playback service, MediaSession, DSP chain, audio offload, crossfader, notification, Android Auto browse |
| `:sources:local` | MediaStore and SAF folder sources |
| `:sources:network` | SMB, WebDAV, FTP/FTPS and internet radio |
| `:feature:library` | Library screens, search, sort/filter, groups |
| `:feature:nowplaying` | Player screen, lyrics, menus, carousel, transport |
| `:feature:playlists` | Playlists, smart playlists, detail, dialogs |
| `:feature:dsp` | Equalizer and DSP screens |
| `:feature:settings` | Sectioned settings, themes, language, backup, update |
| `:feature:files` | SAF file browser, file info, tag editor |
| `:app` | Application shell, navigation, widget, tile, diagnostics, language packs, updater |

## Dependency rules and the guard

Dependencies flow one way: `feature → core / player:api / sources`,
`core → core`, `player:service → player:api / core / sources`,
`sources → sources / core`, and `app`/`desktop` may depend on
anything. In particular there are no feature→feature and no
core→feature edges.

`tools/check_architecture.py` runs in CI and enforces:

1. No Kotlin main-source file over 1500 lines, except a documented
   allowlist whose caps only shrink (generated `EnStrings.kt`,
   `NowPlayingScreen`/`NowPlayingMenus`, `LibraryRepository`).
2. The one-way module dependency direction above, read from every
   `build.gradle.kts`.
3. Every `rememberSaveable` carries an explicit stable key (below).
4. A silent-error budget: the `runCatching` count in main sources
   may only shrink; new code uses typed results or surfaces errors.

## Playback pipeline

Playback runs in a foreground `mediaPlayback` service with a
MediaSession (notification, headset, Bluetooth, Android Auto,
playback resumption after process death). Closing the app from
Recents keeps playing.

Two audio paths, chosen by `AudioOffloadPolicy`:

- **Offload path.** When every effect is off/flat, ReplayGain is off
  and speed is 1 with no pitch shift, the player is built with no
  DSP processors and Media3 audio-offload preferences enabled, so
  decoding runs on the phone's low-power audio chip and the CPU can
  sleep between buffers.
- **DSP path.** Enabling an effect, speed/pitch or crossfade rebuilds
  the player with the DSP chain, preserving queue, position and
  session, with a short rebuffer. Incompatible formats fall back to
  normal decoding silently; an offload error falls back without
  skipping the track.

The DSP chain is a single-pass processor (equalizer → gain →
dynamics in one float conversion), proven byte-equivalent to the
previous three-processor chain by an equivalence test. The 20-band
equalizer math lives in `:core:dsp-math`.

Crossfade is rule-based (never into a gapless album continuation),
uses a second player only during the fade, releases it afterwards,
and falls back to gapless in battery saver and after long screen-off
periods.

Background economy: position publishing drops from every 500 ms to
every 5 s with no UI subscriber, and database persistence (queue
metadata, auto-bookmark) is at most ~180 write pairs per hour instead
of ~720, with immediate exact saves on pause, track change and
close. ReplayGain analysis and automatic library scans are deferred
away from active playback/buffering.

## State and saved-state keys

UI state is hoisted per screen; playback state has one publisher in
the service. Every `rememberSaveable` in the app and destination
screens carries an explicit stable key (for example
`navora.app.NavoraApp.destination`); per-instance state (track,
playlist, network source) includes the instance id in the key, and
multi-instance lists (library songs/detail/favorites, queue, each
playlist detail) have separate list and scroll keys.

This matters because Compose's automatic keys depend on the
composition group: moving code into a helper composable — or updating
the app — would silently lose saved state. The architecture guard
rejects keyless `rememberSaveable`. One honest limit: state saved by
older versions under automatic keys cannot be recovered under the new
keys, so the first update loses the open destination/tab once.

## Data layer

Room (`:core:database`) holds the library, playlists, queue,
favorites, ratings, statistics, bookmarks, lyrics translations and
user lyrics. Tag reading/writing is Navora's own code in
`:core:media` (ID3, FLAC/Vorbis, Ogg, MP4, WAV); tag/cover/lyrics
writes are atomic with backup-and-restore on failure, and unsupported
formats are refused explicitly. Backup is one versioned, checksummed
file, validated before restore replaces anything.

Planned follow-ups (recorded in [ROADMAP.md](../ROADMAP.md)):
interface contracts where feature coupling is still direct, one
source of truth per domain, repository boundaries for
database/file/network access, and typed errors replacing silent
`runCatching` — incremental, each step tested, no big-bang rewrite.

## Security model

- **No account, no analytics, no ads.** Network access happens only
  on explicit user action (online lyrics, internet cover, language
  pack download, update check) or for sources/stations the user
  added.
- **Updater:** checks GitHub releases, downloads only on tap, and
  verifies the SHA-256 digest and the signing certificate against
  the installed app before offering the system installer
  (`REQUEST_INSTALL_PACKAGES` exists for this).
- **Language packs:** downloaded only from the pinned official
  repository host over HTTPS with no redirects, SHA-256 verified
  before install, strict schema, bidi/control characters stripped,
  atomic install, and automatic recovery to the built-in language if
  a pack is damaged. The hash is integrity, not a publisher
  signature.
- **Server passwords** (SMB/WebDAV/FTP) are stored encrypted with
  the Android Keystore and are excluded from backups and cloud
  backup; server definitions do not travel in cloud backup either.
- **Cleartext HTTP** is enabled app-wide only because user-added
  radio stations and WebDAV/FTP servers may be plain HTTP with
  arbitrary hosts that cannot be allowlisted in advance; everything
  Navora contacts on its own is HTTPS-only. This trade-off is
  documented in [SECURITY.md](../SECURITY.md).
- **Diagnostics** are a local file the user shares manually; paths,
  hosts, emails, passwords and titles are stripped, and nothing is
  sent automatically. There is no crash-reporting upload.
- **File themes** are strictly validated JSON with preview before
  applying; a corrupt file is refused.

## Testing strategy

- Pure-Kotlin core modules have JVM unit tests; Android modules use
  Robolectric end-to-end tests (real ViewModels, navigation, import
  and error paths) in addition to unit tests, because test-green on
  the JVM is not the same as correct on a real phone.
- Robolectric's `android-all` jars are resolved by Gradle and run
  offline (`robolectric.offline`), so CI does not download them at
  test time.
- CI (`.github/workflows/build.yml`) runs the architecture guard, the
  translation-sync check, unit tests, `lintDebug`, an unsigned
  `assembleRelease` (R8/shrink/lint-release), and desktop tests.
- Known gaps, honestly: no instrumented/device tests, no coverage
  gate, no Baseline Profile or macrobenchmark yet, and Android Auto
  is not yet tested on a real car.

## Release line

Beta 0.7.0 (versionCode 7), minSdk 29, targetSdk 36, compileSdk 37
(preview channel). Release signing is read from environment
variables / Gradle properties (`NAVORA_RELEASE_*`) and applied only
when a keystore is configured; without it, release builds are
unsigned so CI still builds. No keystore or passwords are ever
committed. ABI splits (arm64, armeabi-v7a, universal) are configured.
The remaining release work — real keystore, first signed GitHub
release, a full in-app update cycle and backup restore on a fresh
install — is tracked in [ROADMAP.md](../ROADMAP.md).

Parts of the DSP and queue design are adapted from Podium (GPL-3.0);
see [NOTICE](../NOTICE). Navora itself is GPL-3.0; see
[LICENSE](../LICENSE).
