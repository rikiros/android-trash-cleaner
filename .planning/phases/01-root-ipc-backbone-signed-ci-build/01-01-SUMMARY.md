---
phase: 01-root-ipc-backbone-signed-ci-build
plan: 01
subsystem: infra
tags: [android, agp-9.5.3, kotlin-2.5.0, compose, material3, libsu-6.0.0, github-actions, r8, 16kb-alignment]

requires: []
provides:
  - "Single-module :app Android Gradle project using AGP 9.5.3 built-in Kotlin, Kotlin 2.5.0 compose plugin, Compose BOM 2026.12.00, and JitPack-scoped libsu 6.0.0"
  - "Explicit R8 full-mode keep rules for CleanerRootService, libsu reflection, IRootCleanerService AIDL stubs, and RootEnvInfo Parcelable"
  - "Offline-first AndroidManifest, CleanerApp with static FLAG_MOUNT_MASTER Shell builder, Material 3 dynamic color theme, and edge-to-edge MainActivity shell"
  - "GitHub Actions signed release APK CI pipeline (.github/workflows/build.yml) with unit tests, < 10 MB size gate, 16 KB ZIP/ELF alignment gates, and apksigner verification"
affects: [01-02, 01-03, phase-02, phase-03, phase-04, phase-05]

actuals:
  tokens: 5054
  tasks: 2
  commits: 2

tech-stack:
  added:
    - "AGP 9.5.3"
    - "Gradle 9.6.0 (CI)"
    - "Kotlin 2.5.0 (compose plugin + AGP built-in Kotlin)"
    - "Jetpack Compose BOM 2026.12.00"
    - "libsu 6.0.0 (core, service, nio)"
    - "androidx.core:core 1.20.0"
    - "androidx.activity:activity-compose 1.13.0"
    - "androidx.lifecycle 2.11.1 (runtime-compose, viewmodel-compose)"
    - "kotlinx-coroutines-android 1.11.0"
    - "junit 4.13.2"
    - "kotlinx-coroutines-test 1.11.0"
  patterns:
    - "AGP 9 built-in Kotlin without org.jetbrains.kotlin.android plugin"
    - "JitPack repository strictly scoped to com.github.topjohnwu.libsu"
    - "16 KB uncompressed jniLibs packaging (useLegacyPackaging = false) with arm64-v8a ABI filter"
    - "Static Shell.setDefaultBuilder(FLAG_MOUNT_MASTER) in CleanerApp companion init"
    - "CI release signing with repository secrets and ephemeral RSA-2048 fallback"

key-files:
  created:
    - "settings.gradle.kts"
    - "build.gradle.kts"
    - "gradle.properties"
    - "gradle/libs.versions.toml"
    - "app/build.gradle.kts"
    - "app/proguard-rules.pro"
    - "app/src/main/AndroidManifest.xml"
    - "app/src/main/res/values/strings.xml"
    - "app/src/main/java/com/cleaner/CleanerApp.kt"
    - "app/src/main/java/com/cleaner/MainActivity.kt"
    - "app/src/main/java/com/cleaner/ui/theme/Theme.kt"
    - ".github/workflows/build.yml"
  modified: []

key-decisions:
  - "Used inline Python 3 instead of GNU awk strtonum() in build.yml ELF PT_LOAD alignment check so ubuntu-latest default mawk cannot break the alignment gate"
  - "Kept ephemeral RSA-2048 keystore fallback in .github/workflows/build.yml when signing secrets are absent so PRs and initial bootstrap pushes still exercise signed assembleRelease, R8, < 10 MB, and 16 KB gates"

patterns-established:
  - "Single-module :app with centralized gradle/libs.versions.toml and zero material-icons-extended, network, or analytics dependencies"
  - "Belt-and-suspenders R8 full-mode keep rules in app/proguard-rules.pro for libsu RootService and AIDL/Parcelable IPC"

requirements-completed:
  - "ROOT-03"

coverage:
  - id: D1
    description: "Single-module AGP 9.5.3 / Kotlin 2.5.0 / Compose BOM 2026.12.00 / libsu 6.0.0 Android app scaffold with R8 keep rules, offline manifest, and Material You launch shell"
    requirement: "ROOT-03"
    verification:
      - kind: other
        ref: "Static grep/file checks on settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/libs.versions.toml, app/build.gradle.kts, app/proguard-rules.pro, AndroidManifest.xml"
        status: pass
    human_judgment: true
    rationale: "Termux ARM64 has no local Android SDK; Gradle compilation, R8 shrinking, and runtime Material You rendering must be verified via GitHub Actions CI and device install."
  - id: D2
    description: "GitHub Actions signed release APK CI workflow (.github/workflows/build.yml) with unit tests, < 10 MB size gate, 16 KB ZIP/ELF alignment gates, and apksigner verification"
    requirement: "ROOT-03"
    verification:
      - kind: other
        ref: "Static structure/no-tab check and grep checks on .github/workflows/build.yml (PyYAML not installed in Termux Python)"
        status: pass
    human_judgment: true
    rationale: "Live GitHub Actions runner execution (platforms;android-37 download, build-tools 35+, assembleRelease, < 10 MB gate, zipalign -P 16, apksigner) must be verified on first push to GitHub."

duration: 7min
completed: 2026-12-18
status: complete
---

# Phase 01 Plan 01: Walking Skeleton Scaffold & Signed CI Build Summary

**Single-module AGP 9.5.3 / Kotlin 2.5.0 / Compose / libsu 6.0.0 Android scaffold with R8 keep rules and GitHub Actions signed `< 10 MB` 16 KB-aligned release APK workflow**

## Performance

- **Duration:** 7 min
- **Started:** 2026-12-18T13:20:08Z
- **Completed:** 2026-12-18T13:27:15Z
- **Tasks:** 2
- **Files modified:** 12 created

## Accomplishments

- Bootstrapped the single-module `:app` Gradle project with locked versions in `gradle/libs.versions.toml` (AGP `9.5.3`, Kotlin `2.5.0`, Compose BOM `2026.12.00`, `libsu 6.0.0`, `androidx.core:core 1.20.0`, `activity-compose 1.13.0`, `lifecycle 2.11.1`, `kotlinx-coroutines-android 1.11.0`, JUnit 4, and `kotlinx-coroutines-test`).
- Configured `settings.gradle.kts` with JitPack strictly scoped to `com.github.topjohnwu.libsu`, `gradle.properties` with R8 full mode and configuration/build caching, `app/build.gradle.kts` with `compileSdk 37` / `targetSdk 36` / `minSdk 29`, `arm64-v8a` ABI filter, `jniLibs.useLegacyPackaging = false`, AIDL/Compose/BuildConfig features, and env/property-driven release signing.
- Added explicit R8 full-mode keep rules in `app/proguard-rules.pro` for `RootService` subclasses, `com.topjohnwu.superuser.**`, `IRootCleanerService$**`, and `RootEnvInfo` + `CREATOR`, along with an offline `AndroidManifest.xml`, `CleanerApp` (`FLAG_MOUNT_MASTER` default builder + `AppContainer`), Material 3 dynamic color `CleanerTheme`, and edge-to-edge `MainActivity`.
- Authored `.github/workflows/build.yml` with `permissions: contents: read`, JDK 17, Gradle `9.6.0`, SDK platform 37 / Build-Tools 35+ provisioning, secret keystore decoding (with `chmod 600` + `if: always()` cleanup) or ephemeral RSA-2048 fallback, `:app:testDebugUnitTest :app:assembleRelease`, `< 10485760` byte size gate, `zipalign -c -P 16 -v 4` + ELF `PT_LOAD >= 0x4000` check, `apksigner verify`, and artifact upload.

## Task Commits

Each task was committed atomically:

1. **Task 1: Bootstrap single-module AGP 9.5.3 / Compose / libsu 6.0.0 Android app scaffold** - `9f0fd14` (feat)
2. **Task 2: Create GitHub Actions signed release APK workflow with size and 16 KB alignment gates** - `585138c` (ci)

## Files Created/Modified

- `gradle/libs.versions.toml` - Centralized version catalog with locked Phase 1 dependencies and plugins
- `settings.gradle.kts` - Plugin/dependency repositories with JitPack scoped to `com.github.topjohnwu.libsu`
- `build.gradle.kts` - Root plugin declarations (`android.application` and `kotlin.compose` apply false; no `org.jetbrains.kotlin.android`)
- `gradle.properties` - Configuration cache, build cache, AndroidX, non-transitive R class, R8 full mode
- `app/build.gradle.kts` - `:app` Android config (`compileSdk 37`, `targetSdk 36`, `minSdk 29`, `arm64-v8a`, 16 KB packaging, R8 minify/shrink, signingConfig, unit test defaults)
- `app/proguard-rules.pro` - Explicit R8 keep rules for `RootService`, `libsu`, `IRootCleanerService`, and `RootEnvInfo`
- `app/src/main/AndroidManifest.xml` - Offline manifest (`CleanerApp` + exported launcher `MainActivity`, no `INTERNET` permission)
- `app/src/main/res/values/strings.xml` - App name resource
- `app/src/main/java/com/cleaner/CleanerApp.kt` - Static `Shell.setDefaultBuilder(FLAG_MOUNT_MASTER)` + `AppContainer` holder
- `app/src/main/java/com/cleaner/ui/theme/Theme.kt` - Material 3 dynamic color theme (API 31+) with tonal fallback (API 29-30)
- `app/src/main/java/com/cleaner/MainActivity.kt` - Edge-to-edge `ComponentActivity` launch shell
- `.github/workflows/build.yml` - Signed release APK CI pipeline with `< 10 MB` and 16 KB ZIP/ELF alignment gates

## Decisions Made

- Replaced GNU `awk` `strtonum()` with an inline `python3` snippet in `.github/workflows/build.yml` for parsing `readelf -lW` hex `PT_LOAD` alignment values so the gate works reliably on `ubuntu-latest` where default `awk` is `mawk`.
- Retained the ephemeral RSA-2048 keystore fallback when `ANDROID_KEYSTORE_*` secrets are unset so PRs and initial bootstrap runs still validate the full signed release + R8 + size + alignment pipeline.

## Deviations from Plan

None - plan executed exactly as written.

## Issues Encountered

- `PyYAML` (`import yaml`) is not installed in the local Termux Python environment (`ModuleNotFoundError: No module named 'yaml'`), and Ruby/Node YAML parsers are also absent. Substituted a Python structural/indentation/no-tab check plus all grep assertions for `.github/workflows/build.yml`. Full YAML parsing and Gradle/SDK execution will be verified on the first GitHub Actions push.

## Verified vs. Not Verified

- **Verified locally (Termux):** File existence for all 12 artifacts, absence of prohibited plugins/dependencies (`material-icons-extended`, `org.jetbrains.kotlin.android`, `coil-network`, `firebase`, `retrofit`, `INTERNET` permission), scoped JitPack config, R8 full mode + keep rules, `useLegacyPackaging = false`, CI gate assertions (`10485760`, `zipalign -c -P 16`, `0x4000`, `apksigner`, `if: always()`), and clean git commits (`9f0fd14`, `585138c`).
- **Not verified locally (requires GitHub Actions CI / device):** Full YAML schema validation by GitHub Actions, `sdkmanager` installation of `platforms;android-37` and `build-tools;35+`, Gradle `9.6.0` + AGP `9.5.3` compilation, `:app:testDebugUnitTest`, `:app:assembleRelease` R8 shrinking, actual APK byte size `< 10 MB`, `zipalign` / `apksigner` / ELF checks, and on-device Material You rendering.

## User Setup Required

None required for bootstrap CI runs (ephemeral keystore fallback is active). For production-signed release APKs, configure `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` in GitHub repository Secrets.

## Next Phase Readiness

- Ready for Plan `01-02` (Root IPC Service, Mount-Namespace Diagnostics & UI — ROOT-01).
- `AppContainer` in `CleanerApp.kt`, `app/proguard-rules.pro` AIDL/Parcelable keep rules, and `buildFeatures.aidl = true` are pre-wired for `IRootCleanerService.aidl`, `RootEnvInfo.aidl`, `CleanerRootService`, and `RootBridgeClient`.

## Self-Check: PASSED

- All 12 created files verified present on disk.
- `gsd_run check evaluation-scope --plan 01-01 --commits-only --raw` resolved 2 task commits on `master`: `9f0fd14`, `585138c`.
- All Task 1-01-01 and Task 1-01-02 static verification and acceptance criteria passed.

---
*Phase: 01-root-ipc-backbone-signed-ci-build*
*Completed: 2026-12-18*
