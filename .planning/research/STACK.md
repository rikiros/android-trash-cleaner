# Stack Research

**Domain:** Lightweight native Android root-powered storage & media cleaner (KernelSU / Magisk)
**Researched:** 2026-12-17
**Confidence:** HIGH

## Recommended Stack

### Core Technologies

| Technology | Version | Purpose | Why Recommended | Confidence |
|------------|---------|---------|-----------------|------------|
| Kotlin | `2.5.0` | Primary application & root-service language | Native Android standard with zero-cost inline classes (`value class`), structured concurrency, and direct interop with Android/Java crypto and POSIX APIs. Paired with AGP 9 built-in Kotlin (no separate `org.jetbrains.kotlin.android` plugin required). | HIGH |
| Android Gradle Plugin (AGP) | `9.5.3` | Build toolchain & R8 optimization | Latest stable AGP supporting up to API 37 with built-in Kotlin enabled by default and mature R8 full-mode shrinking. Requires Gradle `9.6.0` and JDK 17+. | HIGH |
| Jetpack Compose (BOM) | `2026.12.00` (`ui` `1.13.1`, `material3` `1.5.0`) | Minimalist Material You UI | First-class Material You dynamic color (`dynamicDarkColorScheme` / `dynamicLightColorScheme`), smooth lazy lists for thousands of scan results, and declarative state updates for live scan progress. With R8 full mode and **without** `material-icons-extended`, a Compose + Material 3 release APK stays around 2.5–4.5 MB — well under the 10 MB cap. | HIGH |
| `topjohnwu/libsu` (`:core`, `:service`, `:nio`) | `6.0.0` | Root shell, `RootService` Binder IPC, and root filesystem access | De facto standard root library written by the Magisk author and widely used on both Magisk and KernelSU. Crucially, `RootService` + `FileSystemManager` runs Kotlin/Java filesystem traversal directly inside a persistent `uid=0` process over Binder IPC instead of spawning thousands of slow `su -c` subshells — essential for achieving sub-10s full scans across `/data/data`. | HIGH |
| Android SDK `minSdk 29` / `compileSdk 37` / `targetSdk 36` | API 29–37 | Platform targeting | `minSdk 29` (Android 10+) guarantees `ImageDecoder`, `StorageStatsManager`, scoped MediaStore APIs, and ARM64 hardware crypto on all modern rooted devices (KernelSU requires GKI kernels, Android 12+), eliminating legacy compatibility shims and trimming APK size. `compileSdk 37` satisfies Compose `2026.12.00` and `lifecycle 2.11.1` requirements. | HIGH |
| `kotlinx-coroutines-android` | `1.11.0` | Parallel I/O scanning & structured concurrency | Enables bounded parallelism (`Dispatchers.IO.limitedParallelism(n)`) for concurrent directory walking, partial/full hashing, and perceptual photo decoding without blocking the UI thread, plus clean cancellation when the user aborts a scan. | HIGH |
| Room (`androidx.room`) | `2.8.5` | Persistent cache of file hashes, pHashes, scan history, and whitelist/rule state | Caching `(path, size, mtime) -> (sha256, dhash, sharpness)` in SQLite makes repeat scans near-instant (only newly added or modified files are re-hashed). Adds ~300–450 KB after R8. | HIGH |
| WorkManager (`androidx.work`) | `2.12.0` | Tiered automated scheduled cleanups | Battery-friendly, reboot-persistent scheduling (`PeriodicWorkRequest`) with charging/idle constraints (`Constraints.Builder().setRequiresDeviceIdle(true)`). Runs low-risk auto-clean silently and posts actionable notification for medium/high-risk review. | HIGH |

### Supporting Libraries

| Library | Version | Purpose | When to Use | Confidence |
|---------|---------|---------|-------------|------------|
| `androidx.core:core` | `1.20.0` | Core AndroidX compat & NotificationCompat | Always. Note: as of `1.19.0`, all `core-ktx` extensions are merged directly into `androidx.core:core` (`core-ktx` is now an empty compatibility artifact). | HIGH |
| `androidx.activity:activity-compose` | `1.13.0` | Edge-to-edge Compose host activity | Always — provides `enableEdgeToEdge()` and predictive back integration. | HIGH |
| `androidx.lifecycle:lifecycle-runtime-compose` & `lifecycle-viewmodel-compose` | `2.11.1` | Lifecycle-aware `collectAsStateWithLifecycle()` & ViewModels | Always — prevents background UI collection when app is backgrounded, preserving idle battery. | HIGH |
| Jetpack Navigation 3 (`androidx.navigation3:navigation3-runtime`, `navigation3-ui`) | `1.2.2` | Type-safe Compose-first navigation | Always — Navigation 2 (`navigation-compose:2.10.2`) is in maintenance mode. Navigation 3 gives direct control over the back stack with minimal overhead. | HIGH |
| `androidx.datastore:datastore-preferences` | `1.3.0` | User settings, schedule intervals, and risk-tier toggles | Always — replaces `SharedPreferences` with coroutine-native, crash-safe storage (~100 KB). | HIGH |
| `io.coil-kt.coil3:coil-compose` | `3.7.0` | Fast thumbnail rendering for duplicate/similar/chat media review | Always — include **only** `coil-compose` (omit `coil-network-*` since all media is local). Keeps image loading under ~300 KB with memory/disk thumbnail caching and zero scroll jank. | HIGH |
| `androidx.exifinterface:exifinterface` | `1.4.2` | Fast photo metadata reading (orientation, capture timestamp, burst timing) | For similar/burst photo grouping — pre-clusters photos taken within seconds of each other and reads orientation without decoding full bitmaps. | HIGH |
| `kotlinx-serialization-json` | `1.13.0` | Declarative cleaner rule definitions, whitelist export/import, Navigation 3 keys | Always — compile-time codegen with zero reflection (R8-friendly, ~150 KB). Ideal for shipping inspectable JSON cleaner rules for Telegram, WhatsApp, Zalo, Messenger, and system caches. | HIGH |
| Built-in `java.security.MessageDigest` (SHA-256) + Pure-Kotlin 3-stage funnel | Platform (0 KB) | Exact duplicate detection | Always — 0 KB APK overhead, no JNI `.so` files, no `sun.misc.Unsafe` crashes on ART. On ARM64 Android, `MessageDigest("SHA-256")` uses BoringSSL/ARMv8 hardware crypto instructions (>1 GB/s). Combined with size-grouping + 16 KB head/tail partial hash, 99%+ of non-duplicates never read the full file. | HIGH |
| Pure-Kotlin `dHash` (64-bit) + 3×3 Laplacian Variance | In-house (~150 LOC, 0 KB) | Similar/burst photo grouping & sharpest-keeper selection | Always — avoids 15–30 MB native OpenCV/TFLite `.so` bloat. Decode thumbnails at 32×32 grayscale via `ImageDecoder` / `BitmapFactory.Options.inSampleSize`, compute 64-bit `Long` dHash, cluster with hardware `Long.bitCount(a xor b)` (`POPCNT`, Hamming distance <= 8), and run Laplacian sharpness only on matched clusters (256×256 center crop). | HIGH |
| Manual DI (`AppContainer`) | In-house (0 KB) | Dependency wiring across App, ViewModels, `WorkManager`, and `RootService` | Recommended default for a lean personal utility (<10 MB APK). Zero KSP annotation-processing overhead, zero AGP 9 plugin friction, and trivial testing. | HIGH |

### Development Tools

| Tool | Purpose | Notes |
|------|---------|-------|
| Gradle `9.6.0` + Version Catalog (`gradle/libs.versions.toml`) | Reproducible dependency & toolchain management | Required by AGP `9.5.3`. Enable configuration cache (`org.gradle.configuration-cache=true`) and build cache (`org.gradle.caching=true`) for fast CI runs. |
| KSP `2.3.14` | Annotation processing for Room (`room-compiler`) | Paired with Kotlin `2.5.0` in JetBrains' Dec 2026 toolchain (KSP2 uses decoupled `2.x.y` versioning). Avoid `kapt` completely. |
| R8 Full Mode + Resource Shrinking | Keep release APK well under 10 MB | Set `isMinifyEnabled = true`, `isShrinkResources = true`, and `android.enableR8.fullMode=true`. Add ABI filter (`arm64-v8a`) for personal ARM64 target or split APKs if needed, and keep `libsu`'s `RootService` / AIDL classes explicitly in `proguard-rules.pro`. |
| GitHub Actions CI (`actions/checkout@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v6`) | Cloud build, test, APK signing, and size-budget gate | Uses `temurin` JDK 17 (or 21), `gradle/actions/setup-gradle@v6` with `cache-provider: 'basic'` (works on both private and public repos), decodes release keystore from GitHub Secrets, runs `./gradlew assembleRelease`, and fails CI if the resulting APK exceeds 10 MB. |

## Installation

### `gradle/libs.versions.toml`

```toml
[versions]
agp = "9.5.3"
kotlin = "2.5.0"
ksp = "2.3.14"
composeBom = "2026.12.00"
core = "1.20.0"
activityCompose = "1.13.0"
lifecycle = "2.11.1"
navigation3 = "1.2.2"
room = "2.8.5"
work = "2.12.0"
datastore = "1.3.0"
coil = "3.7.0"
exifinterface = "1.4.2"
coroutines = "1.11.0"
serialization = "1.13.0"
libsu = "6.0.0"

[libraries]
androidx-core = { module = "androidx.core:core", version.ref = "core" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }

androidx-compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { module = "androidx.compose.ui:ui" }
androidx-compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }
androidx-compose-material3 = { module = "androidx.compose.material3:material3" }
androidx-compose-foundation = { module = "androidx.compose.foundation:foundation" }

androidx-navigation3-runtime = { module = "androidx.navigation3:navigation3-runtime", version.ref = "navigation3" }
androidx-navigation3-ui = { module = "androidx.navigation3:navigation3-ui", version.ref = "navigation3" }

androidx-room-runtime = { module = "androidx.room:room-runtime", version.ref = "room" }
androidx-room-ktx = { module = "androidx.room:room-ktx", version.ref = "room" }
androidx-room-compiler = { module = "androidx.room:room-compiler", version.ref = "room" }

androidx-work-runtime = { module = "androidx.work:work-runtime-ktx", version.ref = "work" }
androidx-datastore-preferences = { module = "androidx.datastore:datastore-preferences", version.ref = "datastore" }
androidx-exifinterface = { module = "androidx.exifinterface:exifinterface", version.ref = "exifinterface" }

coil-compose = { module = "io.coil-kt.coil3:coil-compose", version.ref = "coil" }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }

libsu-core = { module = "com.github.topjohnwu.libsu:core", version.ref = "libsu" }
libsu-service = { module = "com.github.topjohnwu.libsu:service", version.ref = "libsu" }
libsu-nio = { module = "com.github.topjohnwu.libsu:nio", version.ref = "libsu" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

> **Repository note:** `libsu` is published on JitPack, so `settings.gradle.kts` must include `maven("https://jitpack.io")` scoped with `includeGroup("com.github.topjohnwu.libsu")` for fast dependency resolution.

### APK Size Optimization (`app/build.gradle.kts`)

```kotlin
android {
    compileSdk = 37
    defaultConfig {
        minSdk = 29
        targetSdk = 36
        ndk {
            abiFilters += listOf("arm64-v8a") // Modern rooted devices (KernelSU/GKI) are 64-bit ARM
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    packaging {
        resources {
            excludes += setOf(
                "META-INF/{AL2.0,LGPL2.1}",
                "META-INF/*.kotlin_module",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json"
            )
        }
    }
}
```

## Alternatives Considered

| Recommended | Alternative | When to Use Alternative |
|-------------|-------------|-------------------------|
| Jetpack Compose + Material 3 | Android Views (XML + ViewBinding + `RecyclerView`) | Only if you need an absolute sub-1.5 MB APK ceiling or zero Compose runtime overhead. For a <10 MB budget, Compose adds ~1.5–2 MB post-R8 and dramatically speeds up building Material You cards, animated scan gauges, and diff previews. |
| Manual DI (`AppContainer`) | Dagger Hilt `2.61` | If the app expands beyond ~15–20 screens or multiple Gradle feature modules where manual constructor wiring becomes tedious. Note: Hilt `2.59+` (ideally `2.61`) is strictly required for AGP 9 compatibility. |
| Room `2.8.5` | Room 3 (`androidx.room3:room3-*:3.0.3`) | If you later share database code across Kotlin Multiplatform (KMP) targets. For an Android-only native app, `androidx.room:2.8.5` has broader ecosystem examples and lower migration risk. |
| Built-in `MessageDigest("SHA-256")` + partial-hash funnel | Native C `xxHash` (`io.github.limuyang2:xxhash-android`) or pure-Kotlin XXH3 | Only if profiling shows full-file hashing of multi-GB identical video files is a bottleneck. In practice, size-grouping + 16 KB head/tail SHA-256 already eliminates >99% of candidates in milliseconds, and ARMv8 hardware SHA-256 saturates UFS flash read speeds anyway. |
| Pure-Kotlin `dHash` + Laplacian variance | OpenCV Android SDK / TFLite image embeddings | Only if semantic similarity (e.g., "find all photos of receipts" or "find blurry faces") is required in a future milestone. For burst/near-duplicate photo grouping, 64-bit `dHash` + EXIF timestamp windowing is 100x smaller and 10x faster. |

## What NOT to Use

| Avoid | Why | Use Instead |
|-------|-----|-------------|
| `androidx.compose.material:material-icons-extended` | Ships thousands of generated Kotlin `ImageVector` classes across 5 icon styles (~10+ MB decompressed; known R8 misconfigurations can leave ~5 MB in `classes.dex`). | Import only the 15–25 specific Material Symbols XML vector drawables needed into `res/drawable/` (~15 KB total). |
| Shell-per-file `Runtime.getRuntime().exec("su -c ...")` or `libsu` `Shell.cmd(...)` loops | Spawning subshells or parsing text stdout from `find`/`du`/`stat` per directory is slow, fragile on filenames with spaces/newlines, and breaks the sub-10s scan goal. | `libsu:service` (`RootService`) + `libsu:nio` (`FileSystemManager`) or direct Java/Kotlin `File`/`Os.lstat()` running inside the persistent `uid=0` `RootService` process. |
| OpenCV Android SDK / TensorFlow Lite / ML Kit | Bundles 15–40 MB of native `.so` libraries and models, immediately violating the `<10 MB` APK constraint. | Pure-Kotlin `dHash` (64-bit) + 3×3 Laplacian variance on `ImageDecoder`/`BitmapFactory` downsampled bitmaps (~150 LOC, 0 KB dependencies). |
| `net.openhft:zero-allocation-hashing` | Relies internally on JVM `sun.misc.Unsafe`, which is restricted/fragile on modern Android ART runtimes. | Hardware-accelerated `java.security.MessageDigest("SHA-256")` with reusable `ByteArray` buffers. |
| `androidx.navigation:navigation-compose` (Nav 2) | Officially in maintenance mode (bug fixes only, no new features). | Jetpack Navigation 3 (`androidx.navigation3:1.2.2`). |
| `kapt` annotation processor | Deprecated in favor of KSP, breaks/slows Kotlin 2.x builds, and adds heavy CI compilation overhead. | KSP `2.3.14` (`com.google.devtools.ksp`). |
| `coil-network-okhttp` / Retrofit / Firebase / Play Services | Zero network features are needed for an offline personal root cleaner; pulling in HTTP/Google Play SDKs adds 1–4 MB of bloat and tracker/permission baggage. | Omit all network/analytics SDKs completely; use `coil-compose` alone for local media thumbnails. |
| `androidx.appcompat:appcompat` (legacy `AppCompatActivity`) | Pulls in legacy Views/Material Components resources unnecessary for a pure Compose Material 3 app. | `androidx.activity:activity-compose` (`ComponentActivity`). |

## Stack Patterns by Variant

**For KernelSU vs. Magisk mount-namespace handling (`libsu`):**
- Configure `Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER)` so the root shell and `RootService` see the global mount namespace (required for consistent `/data/data`, `/data/media/0`, and `/storage/emulated/0` visibility across Magisk and KernelSU).
- Implement graceful fallback without `FLAG_MOUNT_MASTER` if a specific root manager or kernel configuration rejects `--mount-master`, logging the active root mode in the power-user diagnostics screen.

**For sub-10s `/data/data` and `/storage/emulated/0` scanning:**
- Run the filesystem walker **inside** the `libsu` `RootService` (`uid=0`) process using `android.system.Os.lstat()` (for exact `st_blocks * 512` disk usage, `st_mtime`, `st_ino` hardlink deduplication, and symlink-loop protection) and return compact Parcelable/AIDL batch summaries to the UI process.
- Do **not** stream individual `File` objects across Binder IPC one-by-one — batch directory results per package/category to keep Binder transaction overhead negligible.

**For GitHub Actions CI signed APK builds:**
- Use `actions/checkout@v7` + `actions/setup-java@v6` (`temurin`, Java 17 or 21) + `gradle/actions/setup-gradle@v6` (`cache-provider: 'basic'` for private repos, `'enhanced'` for public repos).
- Store the release `.jks` keystore as a Base64-encoded GitHub Secret (`ANDROID_KEYSTORE_BASE64`), decode to `$RUNNER_TEMP/release.jks` during the workflow, and add a post-build size check (`test $(stat -c%s app/build/outputs/apk/release/app-release.apk) -lt 10485760`) so dependency creep never silently breaks the `<10 MB` budget.

## Version Compatibility

| Package A | Compatible With | Notes |
|-----------|-----------------|-------|
| AGP `9.5.3` | Gradle `9.6.0`, JDK 17+, Kotlin `2.2.10`–`2.5.0` | Built-in Kotlin is enabled by default in AGP 9+; do **not** apply `org.jetbrains.kotlin.android` alongside `com.android.application`. |
| Compose BOM `2026.12.00` | Kotlin `2.2+`, `compileSdk 37` | Compose `1.13.x` / `material3 1.5.0` requires `compileSdk 37` and `org.jetbrains.kotlin.plugin.compose` matching the Kotlin version (`2.5.0`). |
| `androidx.lifecycle:2.11.1` | AGP `9.2.0+`, Compose UI `1.7.0+` | Requires `compileSdk 37` when using Compose artifacts. |
| KSP `2.3.14` | Kotlin `2.5.0`, AGP `8.13.0+`, Gradle `8.13+` | Paired with Kotlin `2.5.0` in JetBrains' Dec 2026 toolchain; KSP2 versions are decoupled from exact Kotlin patch numbers. |
| `libsu` `6.0.0` | R8 full mode | Requires explicit `-keep` rules in `proguard-rules.pro` for `RootService` subclasses and `com.topjohnwu.superuser.**` Binder/AIDL reflection entry points; otherwise release builds crash on `RootService.bind()`. |
| `androidx.core:core:1.20.0` | All AndroidX 2026 libs | `core-ktx` was merged into `core` in `1.19.0`; depend directly on `androidx.core:core`. |

## Sources

- [topjohnwu/libsu GitHub Releases & Architecture](https://github.com/topjohnwu/libsu/releases) — verified `6.0.0` latest tag, `:core` / `:service` / `:nio` modules, `RootService`, `FileSystemManager`, and `FLAG_MOUNT_MASTER` behavior (HIGH)
- [Android Developers — Jetpack Compose BOM](https://developer.android.com/develop/ui/compose/bom) & [Compose Release Notes](https://developer.android.com/jetpack/androidx/releases/compose) — verified `compose-bom:2026.12.00`, Compose `1.13.1`, Material 3 `1.5.0`, and `compileSdk 37` requirement (HIGH)
- [Android Developers — AGP Release Notes](https://developer.android.com/build/releases/agp-9-0-0-release-notes) — verified AGP `9.5.3`, Gradle `9.6.0`, JDK 17+, and built-in Kotlin behavior (HIGH)
- [Android Developers — Room Release Notes](https://developer.android.com/jetpack/androidx/releases/room) — verified `androidx.room:2.8.5` stable and `androidx.room3:3.0.3` (HIGH)
- [Android Developers — WorkManager Release Notes](https://developer.android.com/jetpack/androidx/releases/work) — verified `androidx.work:2.12.0` (HIGH)
- [Android Developers — DataStore Release Notes](https://developer.android.com/jetpack/androidx/releases/datastore) — verified `androidx.datastore:1.3.0` (HIGH)
- [Android Developers — Navigation 3 Release Notes](https://developer.android.com/jetpack/androidx/releases/navigation3) & [Navigation 2](https://developer.android.com/jetpack/androidx/releases/navigation) — verified Navigation 3 `1.2.2` stable and Navigation 2 maintenance mode (HIGH)
- [Android Developers — Activity](https://developer.android.com/jetpack/androidx/releases/activity), [Lifecycle](https://developer.android.com/jetpack/androidx/releases/lifecycle), [Core](https://developer.android.com/jetpack/androidx/releases/core), [ExifInterface](https://developer.android.com/jetpack/androidx/releases/exifinterface) — verified `activity-compose:1.13.0`, `lifecycle:2.11.1`, `core:1.20.0`, `exifinterface:1.4.2` (HIGH)
- [Coil 3 GitHub Releases](https://github.com/coil-kt/coil/releases) — verified `io.coil-kt.coil3:coil-compose:3.7.0` (HIGH)
- [Dagger / Hilt GitHub Releases](https://github.com/google/dagger/releases) — verified Hilt `2.61` and AGP 9 compatibility requirement (`2.59+`) (HIGH)
- [gradle/actions](https://github.com/gradle/actions) & [actions/setup-java](https://github.com/actions/setup-java) — verified `gradle/actions/setup-gradle@v6`, `actions/setup-java@v6`, `actions/checkout@v7` (HIGH)
- [Google Issue Tracker #287713643](https://issuetracker.google.com/issues/287713643) — verified `material-icons-extended` R8/DEX size pitfall (HIGH)

---
*Stack research for: Lightweight native Android root-powered storage & media cleaner (KernelSU / Magisk)*
*Researched: 2026-12-17*
