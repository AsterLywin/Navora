# Navora translations

Persian (`fa`) and English (`en`) are built into the app. Every
other language is a **downloadable pack** in this folder: the app
fetches `index.json` from here only when the user taps
*Settings → Language → Download languages*, then downloads the
chosen pack. Missing keys fall back to English, so a partial
translation is useful from day one — its completeness percentage
is shown honestly in the app.

## Seeded starter packs

Arabic, Russian, Turkish, Spanish, German and French ship as
starter packs: the most visible strings translated, the rest
falling back to English, completeness shown honestly in the app.
They are a starting point for contributors to improve via PR, not
a claim of native-speaker quality.

## Add a language

1. Copy `template.json` to `<code>.json` (ISO code, e.g. `ar.json`,
   `tr.json`, `pt-BR.json`).
2. Fill in `meta`: `code`, `nativeName` (the language's name in
   itself), `englishName`, `rtl` (`true` for right-to-left
   languages), `version` (start at `1`, bump on every update).
3. Translate the values in `strings` (and `plurals` if your
   language needs them). You may delete keys you have not
   translated yet — they fall back to English.
4. Add your language to `index.json` with its `completeness`
   percentage and the SHA-256 of your file:

   ```json
   {
     "code": "ar",
     "nativeName": "العربية",
     "englishName": "Arabic",
     "rtl": true,
     "version": 1,
     "completeness": 42,
     "file": "ar.json",
     "sha256": "<sha256 of ar.json>"
   }
   ```

   Compute the hash with `sha256sum ar.json` (Linux/macOS) or
   `Get-FileHash ar.json` (PowerShell). The app verifies it before
   installing; a mismatch rejects the pack.
5. Open a pull request. Thank you!

## Fix or complete a language

Edit `<code>.json`, bump `meta.version` **and** the `version` in
`index.json`, update `completeness`, and refresh the `sha256`.
Users with the pack installed see an *Update* button.

## Rules the app enforces (a pack that breaks them is rejected)

- **Keys**: only keys from `template.json`. Unknown keys reject
  the whole pack, so keep your pack in sync with the template.
- **Placeholders**: keep every placeholder exactly as in English —
  `%1$s`, `%2$d`, `%%` and friends must match per key, in any
  order your grammar needs. A mismatch rejects the pack (it would
  crash formatting otherwise).
- **Plain text only**: values are shown literally. No HTML, no
  markup. Control characters and bidi override characters
  (U+202A–202E, U+2066–2069) are stripped.
- **Size**: at most 2 MB per pack, 2000 characters per string.
- **Plurals**: `plurals` keys take quantity forms (`zero`, `one`,
  `two`, `few`, `many`, `other`). Include the forms your language
  uses; `other` is the fallback.

## Regenerating the template (maintainers)

After adding or removing strings in the app, run from the repo
root:

```bash
python3 tools/export_translations.py
```

This rewrites `translations/template.json` and the app's built-in
English key inventory. Commit both. Existing packs keep working:
new keys fall back to English until translated (their completeness
percentage drops accordingly).

## Requesting a language

Don't want to translate it yourself? Open an issue:
<https://github.com/AsterLywin/Navora/issues/new> — or use the
*Request a language* link inside the app
(*Settings → Language*).
