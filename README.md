# Navora — ناوُرا

**English** | [فارسی](#فارسی)

A classic, professional music player for Android — built for people who own their
music files and want control over everything: a strong library, separate playlists
and queue, full DSP, files and network sources, tags and lyrics, and deep,
sectioned settings. Persian and RTL are first-class from day one.

Navora is free and open source under **GPL-3.0**. No account, no analytics, no ads.
Your files stay on your phone.

## Status

Phase 2 of 8 (see [docs/SPEC-fa.md](docs/SPEC-fa.md) for the full spec and roadmap):

- Library from MediaStore: songs / albums / artists / genres / years / folders /
  favorites, full-text search, eight sort orders with direction, folder
  include/exclude, star rating and play statistics
- Background playback with MediaSession (notification, headset, Bluetooth),
  gapless, separate persistent queue with resume, shuffle with original-order
  restore, repeat, sleep timer
- Playlists: create / rename / delete / reorder / duplicate, rule-based smart
  playlists with auto-update, m3u/xspf import and export, resume bookmarks
  (automatic for long tracks, manual anywhere), anti-repeat smart shuffle
- 10-band equalizer with presets, ReplayGain (track/album, preamp, clipping
  prevention) from file tags
- Dark/light themes with accent colors, Persian/English with correct RTL
- Open audio files from a file manager

Coming in later phases: 20-band EQ and complete
DSP, file browser/SAF, tag editing and lyrics, widget/Tile/Android Auto, radio and
network sources (SMB/WebDAV/FTP), online lyrics, installable themes, and a Windows
version on the shared Kotlin core.

Honest boundary: exotic formats that need a native engine (APE, DSD, WavPack, TTA,
MPC, tracker formats) are not played yet; that decision is scheduled in phase 8.

## Architecture

Kotlin + Jetpack Compose + Media3 + Room. A pure-Kotlin shared core
(`core:model`, `core:domain`, `core:dsp-math`, `core:playlist-format`,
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

فاز ۲ از ۸ (اسپک و نقشه‌ی راه کامل در [docs/SPEC-fa.md](docs/SPEC-fa.md)):

- کتابخانه از MediaStore: آهنگ/آلبوم/هنرمند/ژانر/سال/پوشه/علاقه‌مندی،
  جستجوی تمام‌متن، هشت مرتب‌سازی با جهت، انتخاب پوشه‌های موسیقی، امتیاز ستاره‌ای
  و آمار پخش
- پخش پس‌زمینه با MediaSession (اعلان، هدست، بلوتوث)، گپ‌لس، صف جدا و ماندگار
  با ازسرگیری، شافل با برگرداندن ترتیب اصلی، تکرار، تایمر خواب
- پلی‌لیست: ساخت/تغییر نام/حذف/جابه‌جایی/کپی، پلی‌لیست هوشمند قاعده‌محور با
  به‌روزرسانی خودکار، وارد و صادر کردن m3u/xspf، بوک‌مارک ادامه پخش (خودکار برای
  آهنگ‌های بلند، دستی در هر نقطه)، شافل هوشمند ضدتکرار
- اکولایزر ۱۰ بانده با پریست، ReplayGain (آهنگ/آلبوم، پری‌امپ، جلوگیری از کلیپ)
  از روی تگ فایل
- تم تیره/روشن با رنگ تأکیدی، فارسی/انگلیسی با RTL درست
- باز کردن فایل صوتی از فایل‌منیجر

فازهای بعد: اکولایزر ۲۰ بانده و DSP کامل،
مرورگر فایل و SAF، ویرایش تگ و متن آهنگ، ویجت و Tile و Android Auto، رادیو و
منابع شبکه، متن آنلاین، تم قابل نصب، و نسخه‌ی ویندوز روی هسته‌ی مشترک Kotlin.

مرز صادقانه: فرمت‌های خاصی که موتور نیتیو می‌خواهند (APE و DSD و WavPack و TTA
و MPC و trackerها) فعلاً پخش نمی‌شوند؛ تصمیمشان در فاز ۸ است.

### لایسنس

GPL-3.0 — فایل [LICENSE](LICENSE) را ببین.
