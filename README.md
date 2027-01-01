# Navora — ناوُرا

**English** | [فارسی](#فارسی)

A classic, professional music player for Android — built for people who own their
music files and want control over everything: a strong library, separate playlists
and queue, full DSP, files and network sources, tags and lyrics, and deep,
sectioned settings. Persian and RTL are first-class from day one.

Navora is free and open source under **GPL-3.0**. No account, no analytics, no ads.
Your files stay on your phone.

## Status

Beta — all eight planned phases are implemented and the features below
are in the app; polish, stability and the release line are ongoing
(see [ROADMAP.md](ROADMAP.md) and [CHANGELOG.md](CHANGELOG.md)):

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
- Home-screen widget with per-widget configuration (full/compact, artwork),
  quick-settings Tile, launcher shortcuts (resume, shuffle all, favorites,
  now playing), all kept in sync with playback
- Android Auto: browse songs/albums/artists/playlists/favorites, voice/text
  search, playback resumption (not yet tested on a real car)
- Headset/Bluetooth behaviour settings (resume/pause on connect/disconnect,
  headset double-press skips), extended control commands (seek step,
  next/previous album, favorite, stop-and-clear) for remotes
- Ready themes, font choice and text size, settings search, landscape/tablet
  navigation rail, voice search in the library
- Full backup/restore in one versioned, checksummed file (settings,
  playlists, favorites, ratings, statistics, bookmarks) with validation and
  confirmation before anything is replaced, plus settings export/import

- Internet radio: stations by stream URL, m3u/pls playlist import, live ICY
  titles, configurable buffer and bounded auto-reconnect with backoff
- Network sources: browse and play from SMB, WebDAV and FTP/FTPS servers like
  a local folder, scan a network folder into the library; server passwords
  are stored encrypted in the Android Keystore and never enter backups
  (SMB share enumeration is not available — the share name is part of the
  source's base folder)

- Online lyrics from LRCLIB (opt-in): precise title/artist/duration matching
  that refuses the wrong song, manual candidate picking, disk cache, polite
  rate limiting, word-by-word highlighting (enhanced LRC/TTML timing, with
  line interpolation otherwise); local lyrics and tags are never overwritten
- Updates from GitHub releases: check on demand or at start (opt-in),
  download only on your tap, SHA-256 digest and signing-certificate
  verification before the system installer is offered
- Installable file themes in Navora's own open JSON format: import with
  strict validation and preview before applying, export the current look,
  delete; a corrupt theme file is refused and falls back to the ready theme

Windows/desktop version on the shared Kotlin core: a light pure-JVM
app (Swing + Java Sound + JLayer MP3 — no native code, no GPU/AVX needed, made
for an old Core 2 Duo PC) with folder library scan, queue, playlists, and the
same settings/backup/theme/m3u/xspf formats as Android, in Persian (RTL) and
English. Desktop plays MP3, WAV
and AIFF; M4A/AAC, OGG/Opus and FLAC are Android-only for now and are refused
explicitly on desktop.

Honest boundary: exotic formats that need a native engine
(APE, DSD, WavPack, TTA, MPC, tracker formats) are not played on Android or
desktop; they are declared unsupported in the app instead of faked. ALAC has
no bundled decoder either — verified in code: on Android it may play only if
the device itself ships an ALAC codec, on desktop it is unsupported.

## Architecture

Kotlin + Jetpack Compose + Media3 + Room. A pure-Kotlin shared core
(`core:model`, `core:json`, `core:domain`, `core:dsp-math`, `core:playlist-format`, `core:lyrics`,
`core:settings-schema`, `player:api`, `sources:api`) has no Android dependency, so
the future Windows version reuses it. Android lives in `core:database`,
`core:media`, `player:service`, `sources:local` and the `feature:*` UI modules.

Parts of the DSP and queue design are adapted from
[Podium](https://github.com/GHOSTxASR/podium-music-player) (GPL-3.0); see
[NOTICE](NOTICE).

## Building

JDK 21 and the Android SDK (compileSdk 37, preview channel) are required:

```
./gradlew :core:domain:test :core:dsp-math:test :core:playlist-format:test :core:settings-schema:test :player:api:test :desktop:test testDebugUnitTest lintDebug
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

بتا — هر هشت فاز برنامه‌ریزی‌شده پیاده شده و قابلیت‌های زیر داخل اپ‌اند؛
پولیش، پایداری و مسیر ریلیز ادامه دارد (نقشه‌ی راه در
[ROADMAP.md](ROADMAP.md) و تغییرات در [CHANGELOG.md](CHANGELOG.md)):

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
- ویجت صفحه اصلی با پیکربندی جدا برای هر ویجت (کامل/فشرده، کاور)، Tile
  تنظیمات سریع و میان‌بر لانچر (ادامه پخش، شافل همه، علاقه‌مندی‌ها، صفحه
  پخش)، همه همگام با پخش
- Android Auto: مرور آهنگ/آلبوم/هنرمند/پلی‌لیست/علاقه‌مندی، جستجوی
  صوتی/متنی و ازسرگیری پخش (هنوز روی خودروی واقعی تست نشده)
- تنظیم رفتار هدست/بلوتوث (ادامه/مکث با وصل و قطع، دوبار زدن هدست = بعدی)
  و فرمان‌های کنترلی گسترده (گام جلو/عقب، آلبوم بعدی/قبلی، علاقه‌مندی،
  توقف و پاک کردن صف) برای ریموت‌ها
- تم‌های آماده، انتخاب فونت و اندازه متن، جستجوی تنظیمات، ریل ناوبری در
  حالت افقی/تبلت و جستجوی صوتی در کتابخانه
- بکاپ/بازیابی کامل در یک فایل نسخه‌بندی‌شده با چک‌سام (تنظیمات،
  پلی‌لیست‌ها، علاقه‌مندی‌ها، امتیازها، آمار و بوک‌مارک‌ها) با اعتبارسنجی و
  تأیید قبل از جایگزینی، به‌همراه صادر/وارد تنظیمات

- رادیوی اینترنتی: ایستگاه با آدرس استریم، وارد کردن پلی‌لیست m3u/pls، عنوان
  زنده‌ی ICY، بافر قابل تنظیم و اتصال مجدد خودکار محدود با backoff
- منابع شبکه: مرور و پخش از سرورهای SMB و WebDAV و FTP/FTPS مثل پوشه‌ی محلی،
  اسکن پوشه‌ی شبکه در کتابخانه؛ رمز سرورها رمزنگاری‌شده در Keystore اندروید
  ذخیره می‌شود و هرگز در بکاپ نمی‌آید (فهرست‌کردن اشتراک‌های SMB ممکن نیست —
  نام اشتراک بخشی از پوشه‌ی پایه‌ی منبع است)

- متن آنلاین از LRCLIB (اختیاری): تطبیق دقیق عنوان/هنرمند/مدت که آهنگ اشتباه
  را رد می‌کند، انتخاب دستی از نامزدها، کش روی دیسک، محدودیت نرخ محترمانه،
  برجسته‌سازی کلمه‌به‌کلمه (زمان‌بندی LRC پیشرفته/TTML و در غیر این صورت
  درون‌یابی روی خط)؛ متن و تگ محلی هرگز بازنویسی نمی‌شوند
- به‌روزرسانی از ریلیزهای گیت‌هاب: بررسی با درخواست تو یا هنگام شروع
  (اختیاری)، دانلود فقط با زدن تو، بررسی چک‌سام SHA-256 و گواهی امضا قبل از
  پیشنهاد نصب سیستمی
- تم فایلی قابل نصب با قالب باز JSON خود ناوُرا: وارد کردن با اعتبارسنجی
  سخت‌گیرانه و پیش‌نمایش قبل از اعمال، صادر کردن ظاهر فعلی، حذف؛ فایل تم
  خراب رد می‌شود و به تم آماده برمی‌گردد

نسخه‌ی ویندوز/دسکتاپ روی هسته‌ی مشترک Kotlin: اپ سبک JVM خالص
(Swing + Java Sound + دیکودر MP3 جی‌لایر — بدون کد نیتیو و بدون نیاز به
GPU/AVX، ساخته‌شده برای PC قدیمی Core 2 Duo) با اسکن پوشه، صف پخش،
پلی‌لیست و همان قالب‌های تنظیمات/بکاپ/تم/m3u/xspf اندروید، فارسی (RTL) و
انگلیسی. دسکتاپ MP3 و
WAV و AIFF پخش می‌کند؛ M4A/AAC و OGG/Opus و FLAC فعلاً فقط اندرویدند و در
دسکتاپ صریح رد می‌شوند.

مرز صادقانه: فرمت‌های خاصی که موتور نیتیو می‌خواهند (APE و
DSD و WavPack و TTA و MPC و trackerها) نه در اندروید پخش می‌شوند نه در
دسکتاپ؛ داخل اپ شفاف «پشتیبانی نمی‌شود» اعلام شده‌اند، نه تظاهر به پخش.
ALAC هم دیکودر همراه ندارد — در کد بررسی شد: در اندروید فقط اگر خود دستگاه
کدک ALAC داشته باشد شاید پخش شود، در دسکتاپ پشتیبانی نمی‌شود.

### لایسنس

GPL-3.0 — فایل [LICENSE](LICENSE) را ببین.
