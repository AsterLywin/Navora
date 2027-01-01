# Navora — ناوُرا

**English** | [فارسی](README-fa.md)

[![Build](https://github.com/AsterLywin/Navora/actions/workflows/build.yml/badge.svg)](https://github.com/AsterLywin/Navora/actions/workflows/build.yml)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)

A classic, professional music player for Android — built for people who
own their music files and want control over everything: a strong
library, separate playlists and queue, full DSP, files and network
sources, tags and lyrics, and deep, sectioned settings. Persian and
RTL are first-class from day one.

Navora is free and open source under **GPL-3.0**. No account, no
analytics, no ads. Your files stay on your phone.

## Status

Beta 0.7.0 — all eight planned phases are implemented and the features
below are in the app; polish, stability and the release line are
ongoing. There is no signed public release yet, so there is no
download button to offer honestly; see [Install](#install),
[ROADMAP.md](ROADMAP.md) and [CHANGELOG.md](CHANGELOG.md).

## Features

- **Library** from MediaStore: songs / albums / artists / genres /
  years / folders / favorites, full-text and voice search, eight sort
  orders with direction, folder include/exclude, star rating and play
  statistics; one-file albums split by CUE sheet.
- **Playback:** background playback with MediaSession (notification,
  headset, Bluetooth), gapless, separate persistent queue with resume,
  shuffle with original-order restore, anti-repeat smart shuffle,
  repeat, sleep timer, A–B repeat, resume bookmarks, configurable
  cover gestures, and low-power audio offload when every effect is
  off.
- **Playlists:** create / rename / delete / reorder / duplicate,
  rule-based smart playlists with auto-update, m3u/xspf import and
  export.
- **DSP:** 20-band equalizer (31.5 Hz–22 kHz, ±15 dB) with preamp,
  user presets and four processing-quality levels, ReplayGain from
  file tags, playback limiter, peak normalizer with online analysis,
  balance/mono, separate speed and pitch, rule-based crossfade (never
  into a gapless album continuation), level meter/waveform, and
  bit-perfect USB-DAC output on Android 14+ with a real output-path
  report.
- **Files and tags:** SAF folder browser (internal storage / SD) with
  persisted permission and recursive scan; independent tag reading
  (ID3, FLAC/Vorbis, Ogg, MP4, WAV); file-info page with
  tag/lyrics/file tabs; atomic tag/cover/lyrics editing for MP3, FLAC
  and WAV with backup-and-restore on failure — other formats are
  refused explicitly, never corrupted. Internet cover search and
  MusicBrainz suggestions for empty fields, only on your tap.
- **Lyrics:** embedded LRC/USLT and sidecar .lrc/.txt, synced and
  word-by-word highlighting with tap-to-seek, .lrc import, paste
  plain or timed lyrics, a sync editor, line-by-line translation
  that can be embedded in the file, and opt-in online lyrics from
  LRCLIB that refuse the wrong song and never overwrite local lyrics.
- **Network and radio:** browse and play from SMB, WebDAV and
  FTP/FTPS servers like a local folder and scan a network folder into
  the library; server passwords are stored encrypted in the Android
  Keystore and never enter backups. Internet radio by stream URL or
  m3u/pls import, live ICY titles, configurable buffer and bounded
  auto-reconnect with backoff.
- **Look and language:** ready themes, light/dark/system, accent
  colors, four layout skins (Classic, Compact, Immersive, Minimal),
  installable file themes in Navora's own open JSON format, font
  choice and text size, settings search, landscape/tablet navigation
  rail. Persian and English are built in; other languages download
  as verified starter packs (about 9% translated) only when you tap.
- **System integration:** home-screen widget with per-widget
  configuration, quick-settings tile, launcher shortcuts, Android
  Auto browse/search/resumption (not yet tested on a real car),
  headset/Bluetooth behaviour settings and extended remote commands.
- **Backup and updates:** full backup/restore in one versioned,
  checksummed file with validation and confirmation before anything
  is replaced, plus settings export/import. Updates from GitHub
  releases download only on your tap, after SHA-256 and
  signing-certificate verification.
- **Diagnostics:** a local diagnostic report you can share manually;
  nothing is sent automatically.

A light pure-JVM desktop version on the shared Kotlin core (Swing +
Java Sound — no native code, no GPU/AVX needed) plays MP3, WAV and
AIFF with the same settings/backup/theme/m3u/xspf formats, in Persian
(RTL) and English. The Windows version will later be rewritten in
Rust; Android stays Kotlin (see [ROADMAP.md](ROADMAP.md)).

Honest boundary: exotic formats that need a native engine (APE, DSD,
WavPack, TTA, MPC, tracker formats) are declared unsupported in the
app instead of faked. ALAC has no bundled decoder — on Android it may
play only if the device itself ships an ALAC codec.

## Install

Requires Android 10 (API 29) or newer. No signed public release
exists yet; build from source:

Requirements: JDK 21 and the Android SDK (compileSdk 37, preview
channel — see `.github/workflows/build.yml` for the exact
`sdkmanager` line CI uses).

```
./gradlew :app:assembleDebug
```

Release builds are unsigned unless a keystore is configured via
environment variables / Gradle properties (`NAVORA_RELEASE_*`, see
`app/build.gradle.kts`); never commit a keystore or passwords.

## Documentation

- [User guide](docs/USER-GUIDE.md) — [راهنمای کاربر](docs/USER-GUIDE-fa.md)
- [Architecture](docs/ARCHITECTURE.md) — [معماری](docs/ARCHITECTURE-fa.md)
- [Roadmap](ROADMAP.md) · [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md) · [Security policy](SECURITY.md)
- [Language packs](translations/README.md)

## Building and testing

```
./gradlew :core:domain:test :core:dsp-math:test :core:playlist-format:test :core:settings-schema:test :player:api:test :desktop:test testDebugUnitTest lintDebug
python3 tools/check_translations.py
python3 tools/check_architecture.py
```

## License

GPL-3.0 — see [LICENSE](LICENSE). Parts of the DSP and queue design
are adapted from [Podium](https://github.com/GHOSTxASR/podium-music-player)
(GPL-3.0); see [NOTICE](NOTICE).
