# Contributing to Navora

Navora is GPL-3.0 (see [LICENSE](LICENSE)); by contributing you
agree your contribution is licensed under GPL-3.0 as well.

## Building and testing

Requirements: JDK 21 and the Android SDK (compileSdk 37, preview
channel — see `.github/workflows/build.yml` for the exact
`sdkmanager` line CI uses).

```
./gradlew :core:domain:test :core:dsp-math:test :core:playlist-format:test :core:settings-schema:test :player:api:test :desktop:test testDebugUnitTest lintDebug
python3 tools/check_translations.py
```

Please run the tests (and the translation check) before opening a
pull request, and add tests for behaviour you change. Release
builds are unsigned unless a keystore is configured via
environment variables / Gradle properties — see the comment in
`app/build.gradle.kts`; never commit a keystore or passwords.

## Strings: Persian and English together

- Never hardcode user-facing text. Every string lives in
  `strings.xml` in **both** English (`values/`) and Persian
  (`values-fa/`) in the same change.
- After adding/removing strings, regenerate the translator
  template and the built-in English inventory, and commit both
  outputs:

  ```
  python3 tools/export_translations.py
  ```

- Other languages are downloadable packs in `translations/`; see
  [translations/README.md](translations/README.md). Do not
  machine-translate packs to "complete" them — partial packs with
  honest completeness percentages are preferred.

## Architecture

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the module map,
dependency rules and the architecture guard
(`python3 tools/check_architecture.py`, also run in CI).

## Code notes

- Pure-Kotlin shared core modules (`core:model`, `core:domain`,
  …) must stay free of Android dependencies so the desktop version
  keeps reusing them.
- Keep changes scoped and standard: no temporary workarounds where
  a proper fix exists.
