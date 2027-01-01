# Navora user guide

[فارسی](USER-GUIDE-fa.md) · [README](../README.md)

Navora is a classic, professional music player for Android, built for
people who own their music files. It has no account, no analytics and
no ads; your files stay on your phone. Persian and English are built
in, with correct right-to-left layout.

> Status: beta (0.7.0). There is no signed public release yet — see
> [Install](#install) for the honest options.

## Install

Navora requires Android 10 (API 29) or newer.

There is no public release download yet. Until the first signed
release, Navora is built from source (JDK 21 + Android SDK) or
installed from a test build provided by the developer. The in-app
updater checks GitHub releases and only downloads on your tap, after
verifying the SHA-256 digest and the signing certificate; until a
release exists it simply reports that none is available.

## First scan and the library

On first start Navora asks for permission to read your audio files and
builds the library from MediaStore. You can choose which folders are
included or excluded in settings, and add folders manually with the
system folder picker (internal storage or SD card); the permission is
kept, and scanning is recursive.

The library groups your music by songs, albums, artists, genres,
years, folders and favorites, with full-text search (including voice
search), eight sort orders with direction, star ratings and play
statistics. One-file albums with a CUE sheet are split into tracks.

If a new file does not appear, check that its folder is included and
run a rescan from the library or files screen. Automatic scanning is
deliberately deferred while music is buffering or in the first seconds
of playback, so it never competes with the song.

## Playback and gestures

Playback runs in a foreground media service with a MediaSession, so
the notification, headset buttons and Bluetooth controls all work, and
closing the app from Recents does not stop the music. Gapless playback
is supported; crossfade (see DSP) never fades into a gapless album
continuation.

On the now-playing screen:

- Drag vertically on the cover to change the volume (up is louder).
  This never closes the player.
- Drag horizontally on the cover to move between tracks (carousel).
- Drag down, or sideways, anywhere except the cover to close the
  player; release past the threshold or it springs back.
- Tap the lyrics pill for inline lyrics; long-press it for the full
  lyrics section. Tap the info pill for track information.
- Configurable gestures (swipes, double taps, tap and long-press on
  the cover) can be assigned actions such as next track, seek,
  favorite, bookmark or tempo in Settings → Gestures. Gesture
  directions are physical and do not mirror in RTL.

The mini-player stays available while you browse; tapping it reopens
the full player.

## Queue

The queue is separate from playlists and is persistent: it survives
the app being closed, and playback resumes where you left off.
Shuffle keeps the original order so it can be restored; anti-repeat
smart shuffle avoids hearing the same tracks again too soon. Repeat
(off / all / one), a sleep timer and A–B repeat are available from
the player. Long tracks get an automatic resume bookmark; you can
also add a manual bookmark at any point.

## Playlists

Create, rename, delete, reorder and duplicate playlists. Smart
playlists are rule-based and update themselves. Playlists can be
imported and exported as m3u/xspf. A specific playlist can be pinned
in the sidebar and opens directly inside that playlist.

## DSP: equalizer, ReplayGain and more

- **Equalizer:** 20 bands (31.5 Hz–22 kHz, ±15 dB) with preamp, user
  presets and four processing-quality levels. Long-press a band
  label to reset that band.
- **ReplayGain:** applied from file tags. Fresh analysis never
  decodes a file while it is playing; it waits for charging or a
  pause, and the cached gain applies immediately.
- **Limiter and peak normalizer** with online analysis, balance/mono,
  and separate speed and pitch controls.
- **Crossfade:** rule-based; it falls back to gapless in battery
  saver and after the screen has been off for a while, to save power.
- **Level meter / waveform** on the player, and bit-perfect USB-DAC
  output on Android 14+ with a report of the real output path.

When every effect is off and speed is 1, playback uses the phone's
low-power audio offload path instead of the DSP chain, which saves
battery and heat. Turning an effect on rebuilds the player with the
DSP chain from the same second, with a short rebuffer pause.

## Lyrics

Navora reads embedded LRC/USLT lyrics and sidecar `.lrc`/`.txt`
files, with synced highlighting and tap-a-line-to-seek. Word-by-word
highlighting works with enhanced LRC/TTML timing, with line
interpolation otherwise.

You can also:

- **Import an .lrc file** or **paste lyrics** — plain text or timed
  LRC; timestamps are detected automatically. Nothing needs to be
  re-downloaded or re-tagged.
- **Sync editor:** tap a line while it is sung to stamp it, play from
  a line, nudge by ±0.1 s, shift all lines, and undo the last stamp.
- **Translation:** add a line-by-line translation (timed LRC also
  works) and optionally embed it in the file as its own lyrics entry;
  the original lyrics stay untouched.
- **Online lyrics from LRCLIB** (opt-in): precise
  title/artist/duration matching that refuses the wrong song, manual
  candidate picking and a disk cache. Local lyrics and tags are
  never overwritten.

## Tag editor and internet cover

The file-info page has tag, lyrics and file tabs. Tag, cover and
lyrics editing is atomic for MP3, FLAC and WAV, with backup-and-restore
on failure; other formats are refused explicitly rather than risking
corruption. Tag reading covers ID3, FLAC/Vorbis, Ogg, MP4 and WAV.

In the tag editor, **Search internet for a cover** looks the track up
by title and artist and offers front covers to choose from; nothing
is written until you save. Suggestions for empty fields can be
fetched from MusicBrainz, only when you tap.

## Network sources and radio

Browse and play from SMB, WebDAV and FTP/FTPS servers like a local
folder, and scan a network folder into the library. Server passwords
are stored encrypted in the Android Keystore and never enter backups.
SMB share enumeration is not available — the share name is part of
the source's base folder.

Internet radio: add stations by stream URL or import m3u/pls
playlists, with live ICY titles, a configurable buffer and bounded
automatic reconnect with backoff.

## Language packs

Persian and English are built in. Other languages (Arabic, German,
Spanish, French, Russian, Turkish) download as small packs from the
official GitHub repository, only when you tap; each pack is verified
before it is installed, and a damaged pack is removed automatically
with a switch back to the built-in language. The packs are starter
packs (about 9% translated) — untranslated strings fall back to
English. See [translations/README.md](../translations/README.md).

## Themes and layout skins

Ready themes (Shadow mask, Midnight navy, Crimson black, Graphite,
Porcelain), light/dark/system mode, accent colors, font choice and
text size. Four layout skins — Classic, Compact, Immersive and
Minimal — rearrange the player, library and mini-player; colors stay
with the theme. File themes in Navora's own open JSON format can be
imported with strict validation and preview, exported, and deleted;
a corrupt theme file is refused and never breaks the app.

## Widget, tile, shortcuts and Android Auto

The home-screen widget is configurable per widget (full/compact,
artwork; long-press to resize). A quick-settings tile and launcher
shortcuts (resume, shuffle all, favorites, now playing) stay in sync
with playback. Android Auto can browse songs, albums, artists,
playlists and favorites with voice/text search and playback
resumption; it has not yet been tested on a real car.

Headset/Bluetooth behavior (resume or pause on connect/disconnect,
double-press to skip) and extended control commands for remotes are
in settings.

## Backup and restore

One versioned, checksummed backup file holds settings, playlists,
queue, favorites, ratings, statistics, bookmarks, network sources
(without passwords), radio, themes and widget setup. Restore
validates the file and asks for confirmation before anything is
replaced. Settings can also be exported and imported on their own.

## Diagnostic report

Settings/drawer → **Diagnostic report** creates a local text file
with the app and Android versions, phone model, library counts and
recent logs with paths, hosts, emails, passwords and titles removed.
Nothing is sent automatically; you share it yourself if you want to
report a problem.

## Background playback and battery (MIUI)

If music stops while the app is closed, the usual cause on Xiaomi
phones is MIUI/HyperOS battery management, not the player. Open
Settings → Background playback in Navora to see the real exemption
status, then:

1. In the battery settings choose “Unrestricted” or “Don't optimize”
   for Navora.
2. On Xiaomi: Settings → Apps → Manage apps → Navora; turn on
   **Autostart**, and under **Battery saver** choose
   **No restrictions**.

After the process is killed, the headset/Bluetooth play button
restores the queue and position.

## Troubleshooting

- **Music stops in the background:** see the battery section above.
- **A file is missing from the library:** check folder include/exclude
  and rescan; exotic formats (APE, DSD, WavPack, TTA, MPC, tracker
  formats) are declared unsupported in the app instead of faked.
  ALAC has no bundled decoder and plays only if the device itself
  ships an ALAC codec.
- **Lyrics are not highlighted:** the lyrics have no timing; import
  an .lrc, paste timed lyrics, or use the sync editor.
- **A language pack failed:** the download or verification failed and
  your current language is unchanged; try again from Settings →
  Language.
- **Something else broke:** create a diagnostic report and share it
  with your report; check [SECURITY.md](../SECURITY.md) for
  security issues.
