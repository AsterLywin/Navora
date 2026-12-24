# Navora — ناوُرا

**English** | [فارسی](#فارسی)

A classic, professional music player for Android — built for people who own their
music files and want control over everything: a strong library, separate playlists
and queue, full DSP, files and network sources, tags and lyrics, and deep,
sectioned settings. Persian and RTL are first-class from day one.

Navora is free and open source under **GPL-3.0**. No account, no analytics, no ads.
Your files stay on your phone.

## Status

Phase 4 of 8 (see [docs/SPEC-fa.md](docs/SPEC-fa.md) for the full spec and roadmap):

- Library from MediaStore: songs / albums / artists / genres / years / folders /
  favorites, full-text search, eight sort orders with direction, folder
  include/exclude, star rating and play statistics
- Background playback with MediaSession (notification, headset, Bluetooth),
  gapless, separate persistent queue with resume, shuffle with original-order
  restore, repeat, sleep timer
- Playlists: create / rename / delete / reorder / duplicate, rule-based smart
  playlists with auto-update, m3u/xspf import and export, resume bookmarks
  (automatic for long tracks, manual anywhere), anti-repeat smart shuffle
- Full DSP: 20-band equalizer (31.5 Hz–22 kHz, ±15 dB) with preamp, user
  presets and four processing-quality levels, ReplayGain from file tags,
  playback limiter, peak normalizer with online analysis, balance/mono,
  separate speed and pitch, rule-based crossfade (never into a gapless
  album continuation), level meter/waveform, bit-perfect USB-DAC output on
  Android 14+ with a real output-path report
- Files: SAF folder browser (internal storage / SD) with persisted permission,
  recursive scan into the library, scan settings
- Tags: independent tag reading (ID3, FLAC/Vorbis, Ogg, MP4, WAV), file-info
  page with tag/lyrics/file tabs, atomic tag/cover/lyrics editing for MP3,
  FLAC and WAV with backup-and-restore on failure; other formats are refused
  explicitly, never corrupted
- Lyrics: embedded LRC/USLT and sidecar .lrc/.txt, synced highlighting with
  tap-to-seek on the now-playing screen
- CUE sheets: one-file albums split into tracks with segment playback
- Dark/light themes with accent colors, Persian/English with correct RTL
- Open audio files from a file manager

Coming in later phases: widget/Tile/Android Auto, radio and
network sources (SMB/WebDAV/FTP), online lyrics, installable themes, and a Windows
version on the shared Kotlin core.

Honest boundary: exotic formats that need a native engine (APE, DSD, WavPack, TTA,
MPC, tracker formats) are not played yet; that decision is scheduled in phase 8.

## Architecture

Kotlin + Jetpack Compose + Media3 + Room. A pure-Kotlin shared core
(`core:model`, `core:domain`, `core:dsp-math`, `core:playlist-format`, `core:lyrics`,
`core:settings-schema`, `player:api`, `sources:api`) has no Android dependency, so
the future Windows version reuses it. Android lives in `core:database`,
`core:media`, `player:service`, `sources:local` and the `feature:*` UI modules.

Parts of the DSP and queue design are adapted from
[Podium](https://github.com/GHOSTxASR/podium-music-player) (GPL-3.0); see
[NOTICE](NOTICE).

## Building

JDK 21 and the Android SDK (compileSdk 37, preview channel) are required:

```
./gradlew :core:domain:test :core:dsp-math:test :core:playlist-format:test :core:settings-schema:test :player:api:test testDebugUnitTest lintDebug
```

## License

GPL-3.0 — see [LICENSE](LICENSE).

---

## فارسی

ناوُرا یک موزیک‌پلیر کلاسیک و حرفه‌ای برای اندروید است؛ برای کسی که فایل‌های
موسیقی خودش را دارد و روی همه‌چیز کنترل می‌خواهد: کتابخانه‌ی قوی، پلی‌لیست و صف
جدا، DSP کامل، فایل و منابع شبکه، تگ و متن آهنگ، و تنظیمات عمیق بخش‌بندی‌شده.
فارسی و RTL از روز اول شهروند درجه‌یک‌اند.

ناوُرا آزاد و اوپن‌سورس با لایسنس **GPL-3.0** است. بدون حساب کاربری، بدون
آنالیتیکس، بدون تبلیغ. فایل‌هایت روی گوشی خودت می‌مانند.

### وضعیت

فاز ۴ از ۸ (اسپک و نقشه‌ی راه کامل در [docs/SPEC-fa.md](docs/SPEC-fa.md)):

- کتابخانه از MediaStore: آهنگ/آلبوم/هنرمند/ژانر/سال/پوشه/علاقه‌مندی،
  جستجوی تمام‌متن، هشت مرتب‌سازی با جهت، انتخاب پوشه‌های موسیقی، امتیاز ستاره‌ای
  و آمار پخش
- پخش پس‌زمینه با MediaSession (اعلان، هدست، بلوتوث)، گپ‌لس، صف جدا و ماندگار
  با ازسرگیری، شافل با برگرداندن ترتیب اصلی، تکرار، تایمر خواب
- پلی‌لیست: ساخت/تغییر نام/حذف/جابه‌جایی/کپی، پلی‌لیست هوشمند قاعده‌محور با
  به‌روزرسانی خودکار، وارد و صادر کردن m3u/xspf، بوک‌مارک ادامه پخش (خودکار برای
  آهنگ‌های بلند، دستی در هر نقطه)، شافل هوشمند ضدتکرار
- DSP کامل: اکولایزر ۲۰ بانده (۳۱٫۵ هرتز تا ۲۲ کیلوهرتز، ±۱۵dB) با پری‌امپ،
  پریست کاربر و چهار سطح کیفیت پردازش، ReplayGain از تگ فایل، لیمیتر پخش،
  نرمالایزر پیک با تحلیل روی‌خطی، بالانس/مونو، سرعت و پیچ جدا، کراس‌فید
  قانون‌مند (هرگز روی ادامه‌ی گپ‌لس آلبوم)، متر سطح و موج‌نما، خروجی
  Bit-Perfect برای DAC یواس‌بی در اندروید ۱۴+ با گزارش واقعی مسیر خروجی
- فایل‌ها: مرورگر پوشه SAF (حافظه داخلی/کارت حافظه) با مجوز ماندگار، اسکن
  بازگشتی به کتابخانه و تنظیمات اسکن
- تگ‌ها: خواندن مستقل تگ (ID3 و FLAC/Vorbis و Ogg و MP4 و WAV)، صفحه اطلاعات
  فایل با تب تگ/متن/فایل، ویرایش اتمیک تگ/کاور/متن برای MP3 و FLAC و WAV با
  بکاپ و برگشت در خطا؛ فرمت‌های دیگر صریح رد می‌شوند و خراب نمی‌شوند
- متن آهنگ: LRC/USLT داخلی و فایل جدا .lrc/.txt، برجسته‌سازی هم‌زمان و
  لمس برای پرش در صفحه پخش
- CUE: آلبوم یک‌تکه به ترک‌ها تقسیم و هر قطعه جدا پخش می‌شود
- تم تیره/روشن با رنگ تأکیدی، فارسی/انگلیسی با RTL درست
- باز کردن فایل صوتی از فایل‌منیجر

فازهای بعد: ویجت و Tile و Android Auto، رادیو و
منابع شبکه، متن آنلاین، تم قابل نصب، و نسخه‌ی ویندوز روی هسته‌ی مشترک Kotlin.

مرز صادقانه: فرمت‌های خاصی که موتور نیتیو می‌خواهند (APE و DSD و WavPack و TTA
و MPC و trackerها) فعلاً پخش نمی‌شوند؛ تصمیمشان در فاز ۸ است.

### لایسنس

GPL-3.0 — فایل [LICENSE](LICENSE) را ببین.
