# Navora روی ویندوز (فاز ۸)

نسخه‌ی دسکتاپ Navora روی همان هسته‌ی مشترک Kotlin اندروید ساخته شده
(`core:model/domain/dsp-math/playlist-format/settings-schema/json/lyrics` و
قرارداد `player:api`). فقط رابط و موتور پخش دسکتاپی‌اند.

## چرا Swing، نه Compose Desktop؟

PC مقصد: ویندوز ۱۰، Core 2 Duo E7500 (بدون AVX)، ۸ گیگ رم، بدون GPU.

- Compose Desktop یعنی Skiko: کتابخانه‌ی نیتیو رندر + مسیر GPUمحور؛ وزن
  دانلود و حافظه‌اش برای این PC توجیه ندارد.
- Swing/AWT داخل خود JDK است: هیچ کتابخانه‌ی نیتیوی اضافه نمی‌شود، هیچ
  نیازی به AVX/GPU نیست، و کل اپ چند مگابایت JAR است.
- موتور پخش هم JVM خالص است: MP3 با JLayer (LGPL-2.1) و WAV/AIFF/AU با
  Java Sound. هیچ دیکودر نیتیوی لود نمی‌شود.
- سقف هیپ پیش‌فرض ۲۵۶ مگابایت است (`-Xms32m -Xmx256m`).

سنجش سبکی روی JVM لینوکس این ماشین (پروکسی، نه PC واقعی Aster):
عددهای اندازه‌گیری‌شده در گزارش فاز ۸ آمده‌اند؛ تأیید نهایی فقط روی PC
خود Aster ممکن است.

## چه پخش می‌شود، چه نمی‌شود

| فرمت | دسکتاپ | اندروید |
|---|---|---|
| MP3 | ✅ JLayer | ✅ |
| WAV / AIFF / AU | ✅ Java Sound | ✅ |
| M4A/AAC، OGG/Opus، FLAC | ❌ اعلام شفاف در اپ | ✅ Media3 |
| APE، DSD، WavPack، TTA، MPC، tracker | ❌ | ❌ |
| ALAC | ❌ | ⚠️ فقط با کدک خود دستگاه |

فرمت‌های خاص (APE/DSD/WavPack/TTA/MPC/tracker) طبق تصمیم فاز ۸ (گزینه‌ی
الف اسپک) شفاف «پشتیبانی نمی‌شود» اعلام شده‌اند؛ دیکودر جدا فقط با تصمیم
جداگانه‌ی Aster برای هر فرمت می‌آید.

**ALAC — بررسی‌شده در ۲۰۲۶-۱۲-۲۵:** در کد Navora هیچ دیکودر ALAC وجود
ندارد؛ ادعای اسپک («از فاز ۱ با دیکودر Kotlin Podium») پیاده نشده بود.
در اندروید فایل ALAC فقط اگر خود دستگاه کدک پلتفرمی داشته باشد پخش
می‌شود و تضمینی نیست؛ در دسکتاپ پشتیبانی نمی‌شود. این مرز در README و
داخل هر دو اپ نوشته شده است.

## قالب‌های مشترک با اندروید

- تنظیمات: همان فایل تنظیمات اندروید (`BackupCodec.encodeSettings`).
- بکاپ کامل: همان قالب نسخه‌دار و چک‌سام‌دار فاز ۵؛ پلی‌لیست‌ها با مسیر
  دقیق یا عنوان/هنرمند نرمال‌شده به کتابخانه‌ی دسکتاپ وصل می‌شوند.
- تم فایلی: همان قالب JSON فاز ۷ (`navora-theme` v1).
- پلی‌لیست: m3u/m3u8 و xspf با همان کد مشترک.

داده‌ی دسکتاپ در `%APPDATA%\Navora` است (تنظیمات، پلی‌لیست‌ها به‌صورت
فایل m3u8 قابل مشاهده، تم‌های نصب‌شده، وضعیت صف/پوشه‌ها).

## اجرا و بسته‌بندی ویندوز

نیاز: JDK/JRE 17+ (Temurin). روی PC قدیمی، JRE سبک کافی است.

```bat
gradlew.bat :desktop:run
```

بسته‌ی قابل حمل (پوشه + اسکریپت اجرا، بدون نصب‌کننده):

```bat
gradlew.bat :desktop:installDist
:: خروجی: desktop\build\install\desktop\  (bin\desktop.bat)
```

نصب‌کننده‌ی MSI/EXE با `jpackage` (داخل JDK) روی خود ویندوز ساخته می‌شود:

```bat
jpackage --type msi --name Navora --app-version 0.2.0 ^
  --input desktop\build\install\desktop\lib ^
  --main-jar desktop.jar ^
  --main-class io.github.asterlywin.navora.desktop.MainKt ^
  --java-options "-Xms32m -Xmx256m"
```

نکته: باینری ویندوز در این فاز تحویل داده نشده؛ ساخت و تست روی PC Aster
قدم بعدی با دستور خودش است.

## قطعه‌ی workflow پیشنهادی برای CI (اعمالش با مرورگر است)

این قطعه به `.github/workflows/build.yml` اضافه شود تا تست دسکتاپ هم در
CI بچرخد. توجه: هرگز `android-actions/setup-android` برنگردد (پکیج منسوخ
`tools` را می‌خواهد و CI را قبل از تست می‌کشد).

```yaml
  desktop:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Set up JDK 21
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
      - name: Desktop tests
        run: |
          chmod +x gradlew
          ./gradlew :desktop:test --stacktrace
```

و برای ساخت بسته‌ی ویندوز در ریلیز (اختیاری، فقط با دستور Aster):

```yaml
  windows-package:
    runs-on: windows-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
      - name: Build portable desktop package
        shell: cmd
        run: gradlew.bat :desktop:installDist
      - uses: actions/upload-artifact@v4
        with:
          name: Navora-windows-portable
          path: desktop/build/install/desktop
```
