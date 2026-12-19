# AGENTS.md

Offline, private Android music player. Kotlin, Jetpack Compose (Material 3 Expressive), Media3, Room 3, DataStore. Single Gradle module `:app` (`settings.gradle.kts`); all source under `app/src/main/java/sh/hnet/music/`. Upstream is `git.hnet.sh/hkr/music` — the GitHub repo is a read-only mirror, PRs there cannot be merged.

## Build and test

JDK 21 required. Point Gradle at the Android SDK with `sdk.dir=…` in `local.properties` **or** `ANDROID_HOME` (the build fails without either).

```bash
./gradlew assembleDebug        # debug APK
./gradlew test                 # all unit tests
./gradlew testDebugUnitTest --tests "sh.hnet.music.about.ChangelogTest"   # one class
./gradlew lintDebug
```

No CI, no detekt/ktlint/formatter config, no instrumented tests. Tests are JUnit 4 JVM tests in `app/src/test/` only. Run tests through Gradle: `ChangelogTest` reads `../metadata/...` relative to the `app` module dir. Decoder/parser tests use fixtures in `app/src/test/resources/tags/`.

## Entry points and wiring

- `MusicApplication` — lazy singletons for database, scanner, repositories, player, preferences, widgets; `appScope` (`SupervisorJob`) outlives screens (scans).
- `MainActivity` (portrait only) → `ui/MusicApp.kt`: Navigation 3 `NavDisplay`, one `NavBackStack` per tab.
- `playback/PlaybackService` — Media3 `MediaSessionService`, **not exported** (platform session controls only; exporting is a separate decision). Widgets are `RemoteViews`, also non-exported.

## Data

- Room 3, `MusicDatabase` version **6**, `AndroidSQLiteDriver`, `autoMigrations` chain 1→6 only — no destructive fallback. Schema changes: bump `version`, add an `AutoMigration` step, and commit the regenerated `app/schemas/sh.hnet.music.data.MusicDatabase/<n>.json` (`room3 { schemaDirectory("$projectDir/schemas") }`).
- Settings: DataStore `preferencesDataStore("settings")` in `Preferences.kt`; other state (equalizer, devices) is JSON files in `filesDir`.
- Enums are persisted by name (DataStore, backups, saved queue) — `app/proguard-rules.pro` keeps enum names; don't remove those rules.

## Audio and library

- Own parsers/decoders, not libraries: `tags/` (FLAC/Ogg/MP3/MP4/DSD), `playback/` (ALAC, FLAC, DSD→PCM/DoP, ReplayGain, equalizer). Media3 provides only ExoPlayer + session.
- Library comes only from user-picked folders via Storage Access Framework (persisted read grants), scanned on start. **Privacy invariant: no `INTERNET` permission, no storage/media permissions** — don't add them; merge out `ACCESS_NETWORK_STATE` as the manifest does.

## Release coupling

- `versionCode`/`versionName` live in `app/build.gradle.kts`. Bumping `versionCode` requires adding `metadata/en-US/changelogs/<versionCode>.txt` (≤500 chars, first line the version) — `ChangelogTest` fails without it, and the `whatsNewAsset` build task copies `metadata/*/changelogs/<versionCode>.txt` into the app's `whats_new/` assets. Without an English one, "What's new" shows nothing.
- Release build: R8 minify + shrink resources (see `proguard-rules.pro` F-Droid reproducibility keeps). Baseline-profile generation is disabled for reproducible F-Droid builds — don't re-enable.
- `compileSdk` is API 37 minor 2 and Material 3 is pinned at 1.5.0 above the Compose BOM 2026.11.01 — don't bump the BOM without re-checking both.
- Locales are restricted by `localeFilters` in `app/build.gradle.kts`; new translations need a `res/values-<lang>/` entry and, if new, a locale-filter addition.
