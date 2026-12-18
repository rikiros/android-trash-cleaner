# Phase 1: Root IPC Backbone & Signed CI Build - Research

**Researched:** 2026-12-18
**Domain:** Native Android root IPC (`libsu` 6.0.0 `RootService` + PFD pipe streaming), AGP 9.5.3 / Kotlin 2.5.0 / Compose BOM 2026.12.00 project scaffold, and GitHub Actions signed `< 10 MB` 16 KB-aligned APK CI
**Confidence:** HIGH

## Summary

Phase 1 establishes the single-module Android Gradle project, the GitHub Actions signed-APK CI pipeline with automated `< 10 MB` and 16 KB alignment gates (ROOT-03), the `libsu` 6.0.0 two-process `RootService` IPC backbone with KernelSU/Magisk mount-namespace diagnostics (ROOT-01), and the streaming `ParcelFileDescriptor` pipe walker over `/data/media/0` and `/data/data` targeting sub-10s warm scans (ROOT-02). Because the repository currently contains only `.planning/` and `.claude/CLAUDE.md` (greenfield codebase), Phase 1 owns the initial project bootstrap, Gradle version catalog, R8 rules, AIDL contract, binary wire codec, root diagnostics UI, and CI workflow.

**Primary recommendation:** Build a lean single-module `:app` Gradle project using AGP `9.5.3` built-in Kotlin (`2.5.0`), Jetpack Compose BOM `2026.12.00` (Material 3 dynamic color, zero `material-icons-extended`), and `libsu` `6.0.0` (`:core`, `:service`, `:nio`), keeping the `uid=0` `CleanerRootService` strictly isolated in `com.cleaner.root` with `Os.lstat()` + `ParcelFileDescriptor.createPipe()` binary streaming and zero shell string interpolation. Verify both the `< 10 MB` APK size gate and 16 KB ZIP/ELF alignment in GitHub Actions on every push.

## Phase Requirements

| ID | Description | Research Support |
|----|-------------|------------------|
| ROOT-01 | User sees verified KernelSU / Magisk root status, mount-namespace health, and `libsu` `RootService` binding on launch, with actionable diagnostics if root is denied or misconfigured | `Shell.setDefaultBuilder` with `FLAG_MOUNT_MASTER` + fallback, `RootService.bind()` wrapped in 5–8s coroutine timeout + mutex, structured `RootHealthState` distinguishing denial, `:root:0` crash/timeout, and namespace mismatch |
| ROOT-02 | User can run a full storage scan via a persistent `uid=0` `RootService` streaming over a pipe (no per-file `su -c` spawns), completing warm scans in under 10 seconds | AIDL `IRootCleanerService.streamWalk(...)` + `ParcelFileDescriptor.createPipe()` + `BinaryWireCodec` + `DirectFsWalker` using `android.system.Os.lstat()` directly on `/data/media/0` and `/data/data` (bypassing FUSE) |
| ROOT-03 | Maintainer can build signed, R8-shrunk, 16 KB ELF-aligned release APKs via GitHub Actions CI with an automated `< 10 MB` APK size gate | AGP `9.5.3` + R8 full mode + `arm64-v8a` ABI filter + `jniLibs.useLegacyPackaging = false` + GitHub Actions (`actions/checkout@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v6`) + `zipalign -c -P 16 -v 4` + ELF `PT_LOAD` `2**14` check + `< 10485760` byte gate |

## Standard Stack

### Core (Phase 1 Scope)

| Library / Tool | Version | Purpose | Why Standard |
|----------------|---------|---------|--------------|
| Android Gradle Plugin (AGP) | `9.5.3` | Build toolchain, built-in Kotlin, R8 full mode | Latest stable supporting `compileSdk 37`; built-in Kotlin enabled by default (do NOT apply `org.jetbrains.kotlin.android`) `[CITED: https://developer.android.com/build/releases/agp-9-0-0-release-notes]` |
| Gradle | `9.6.0` | Build runner | Required by AGP `9.5.3`; supports configuration cache and build cache `[CITED: .planning/research/STACK.md:42]` |
| Kotlin | `2.5.0` | App & root service language | Aligned across build via `org.jetbrains.kotlin.plugin.compose` version `2.5.0` in root `plugins {}` `[CITED: https://developer.android.com/build/releases/agp-9-0-0-release-notes]` |
| Jetpack Compose BOM | `2026.12.00` | Material You UI (`ui`, `material3`, `foundation`) | Dynamic color + smooth state rendering; stays ~2.5–4.5 MB post-R8 without `material-icons-extended` `[CITED: https://developer.android.com/develop/ui/compose/bom]` |
| `com.github.topjohnwu.libsu:core` | `6.0.0` | Root shell & `FLAG_MOUNT_MASTER` config | Standard Magisk/KernelSU root shell library (JitPack) `[CITED: https://github.com/topjohnwu/libsu/releases]` |
| `com.github.topjohnwu.libsu:service` | `6.0.0` | Persistent `uid=0` `RootService` Binder IPC | Runs Kotlin/POSIX traversal in persistent root process without `su -c` spawns `[CITED: https://github.com/topjohnwu/libsu]` |
| `com.github.topjohnwu.libsu:nio` | `6.0.0` | Optional root NIO helpers | Part of locked v1 stack `[CITED: .planning/research/STACK.md:99]` |
| `androidx.core:core` | `1.20.0` | Core AndroidX compat | `core-ktx` merged into `core` since `1.19.0` `[CITED: https://developer.android.com/jetpack/androidx/releases/core]` |
| `androidx.activity:activity-compose` | `1.13.0` | Edge-to-edge `ComponentActivity` host | Avoids legacy `appcompat` bloat `[CITED: https://developer.android.com/jetpack/androidx/releases/activity]` |
| `androidx.lifecycle:lifecycle-runtime-compose` & `lifecycle-viewmodel-compose` | `2.11.1` | `collectAsStateWithLifecycle()` & ViewModels | Requires `compileSdk 37` `[CITED: https://developer.android.com/jetpack/androidx/releases/lifecycle]` |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.11.0` | Structured concurrency & `Flow` pipe reader | Bounded I/O dispatchers & scan cancellation `[CITED: .planning/research/STACK.md:18]` |

### Testing (Phase 1 Scope)

| Library | Version | Purpose |
|---------|---------|---------|
| `junit:junit` | `4.13.2` `[ASSUMED]` | JVM unit tests for `BinaryWireCodec`, `DirectFsWalker` pure logic, `RootHealthState` diagnostics, and `ScanStats` aggregation |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` | `1.11.0` `[ASSUMED]` | Deterministic `runTest` for `RootBridgeClient` timeout/reconnect state machine and `Flow` pipe streaming |

### Alternatives Considered

| Instead of | Could Use | Tradeoff |
|------------|-----------|----------|
| `ParcelFileDescriptor.createPipe()` binary stream | AIDL returning `List<Parcelable>` | Fails with `TransactionTooLargeException` (1 MB shared Binder buffer limit) on real devices `[CITED: .planning/research/ARCHITECTURE.md:134]` |
| `gradle/actions/setup-gradle@v6` with committed `gradle-wrapper.properties` + `gradle-version: 9.6.0` | Committing `gradle-wrapper.jar` binary | `setup-gradle@v6` supports `gradle-version: '9.6.0'` without requiring a local ARM64 JDK/Gradle install to generate `gradle-wrapper.jar` in Termux `[CITED: https://github.com/gradle/actions]` |
| Pure Kotlin `Os.lstat()` in `RootService` | `Shell.cmd("find ...")` | Shelling out is 10x–50x slower, breaks on spaces/newlines, and introduces command-injection risk `[CITED: .planning/research/PITFALLS.md:12-18]` |

### Key Gradle / AGP 9.5.3 Configuration Notes

- **No `org.jetbrains.kotlin.android` plugin:** AGP 9.0+ enables built-in Kotlin by default; applying `org.jetbrains.kotlin.android` alongside `com.android.application` fails the build `[CITED: https://developer.android.com/build/releases/agp-9-0-0-release-notes]`. Override KGP to `2.5.0` by declaring `alias(libs.plugins.kotlin.compose) apply false` (version `2.5.0`) in root `build.gradle.kts` `[CITED: https://developer.android.com/build/releases/agp-9-0-0-release-notes]`.
- **Compiler options DSL:** Use top-level `kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }` instead of deprecated `android { kotlinOptions {} }` `[CITED: https://developer.android.com/build/releases/agp-9-0-0-release-notes]`.
- **AIDL & Compose build features:** `android.defaults.buildfeatures.aidl` in `gradle.properties` was removed in AGP 9. Enable both explicitly inside `app/build.gradle.kts`:
  ```kotlin
  android {
      buildFeatures {
          aidl = true
          compose = true
          buildConfig = true
      }
  }
  ```
  `[CITED: https://developer.android.com/build/releases/agp-9-0-0-release-notes]`
- **JitPack scoping:** In `settings.gradle.kts`, scope `maven("https://jitpack.io")` with `content { includeGroup("com.github.topjohnwu.libsu") }` so Gradle never queries JitPack for AndroidX/Maven Central artifacts `[CITED: .planning/research/STACK.md:108]`.
- **16 KB packaging:** Set `packaging { jniLibs { useLegacyPackaging = false } }` and `ndk { abiFilters += listOf("arm64-v8a") }` in `app/build.gradle.kts` so any transitive `.so` libraries stay uncompressed and 16 KB-aligned `[CITED: https://developer.android.com/guide/practices/page-sizes]`.

## Architecture Patterns

### Recommended Phase 1 Project Structure

```text
.
├── .github/workflows/build.yml           # Signed release APK CI + <10 MB & 16 KB alignment gates
├── gradle/libs.versions.toml             # Centralized version catalog (AGP 9.5.3, Kotlin 2.5.0, libsu 6.0.0)
├── build.gradle.kts                      # Root plugins (android-application, kotlin-compose apply false)
├── settings.gradle.kts                   # Repos (google, mavenCentral, scoped jitpack) + include(":app")
├── gradle.properties                     # R8 full mode, configuration-cache, caching, nonTransitiveRClass
└── app/
    ├── build.gradle.kts                  # compileSdk 37, targetSdk 36, minSdk 29, AIDL, Compose, R8, signing
    ├── proguard-rules.pro                # Keep CleanerRootService, AIDL stub/proxy, libsu reflection
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml       # CleanerApp + CleanerRootService (exported=false) + MainActivity
        │   ├── aidl/com/cleaner/root/
        │   │   ├── IRootCleanerService.aidl  # ping(), getEnvironmentInfo(), streamWalk(), cancelScan()
        │   │   └── RootEnvInfo.aidl          # Parcelable: uid, pid, mountNsId, initMountNsId, suVersion, isKsu, isMagisk
        │   └── java/com/cleaner/
        │       ├── CleanerApp.kt             # Static Shell.setDefaultBuilder(FLAG_MOUNT_MASTER) + AppContainer
        │       ├── MainActivity.kt           # enableEdgeToEdge() + Material You theme + DiagnosticsScreen
        │       ├── domain/model/
        │       │   ├── FileRecord.kt         # path, sizeBytes, allocatedBytes, mtimeSec, inode, devId, flags
        │       │   ├── RootHealthState.kt    # Sealed state: Checking, Healthy, RootDenied, BindTimeout, ServiceCrashed, MountNamespaceMismatch
        │       │   └── ScanBenchmarkState.kt # Live progress (throttled ~150ms), elapsedMs, fileCount, dirCount, totalAllocatedBytes, error
        │       ├── root/
        │       │   ├── BinaryWireCodec.kt    # Compact DataOutputStream/DataInputStream frame codec (EOF sentinel)
        │       │   ├── DirectFsWalker.kt     # uid=0 Os.lstat() walker (NOFOLLOW_LINKS, st_dev guard, hardlink dedup, cancellation)
        │       │   ├── CleanerRootService.kt # uid=0 libsu RootService hosting IRootCleanerService.Stub
        │       │   └── RootBridgeClient.kt   # App-side mutex-guarded bind w/ 6s timeout, fallback, DeadObjectException recovery, Flow pipe reader
        │       └── ui/
        │           ├── theme/Theme.kt        # Material 3 dynamicDarkColorScheme / dynamicLightColorScheme
        │           └── diagnostics/          # DiagnosticsViewModel + DiagnosticsScreen (root health card + scan benchmark trigger)
        └── test/java/com/cleaner/
            ├── root/BinaryWireCodecTest.kt   # Round-trip framing, UTF-8/spaces/newlines, EOF, truncation
            ├── root/DirectFsWalkerTest.kt    # Symlink refusal, loop guard, st_dev boundary, allocated bytes, cancellation
            └── domain/RootHealthClassifierTest.kt # Root manager parsing & diagnostic classification
```

### Pattern 1: Two-Process `libsu` `RootService` + PFD Pipe Streaming

- **How it works:**
  1. `CleanerApp` configures `Shell.setDefaultBuilder` in a `companion object { init { ... } }` block *before* any `Shell.getShell()` call: `Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER).setTimeout(10)` `[CITED: https://github.com/topjohnwu/libsu]`. Note: `libsu` `RootService` binds using the default shell builder.
  2. `RootBridgeClient` wraps `RootService.bind(intent, connection)` in a `Mutex` and a `withTimeout(6_000L)` `suspendCancellableCoroutine`. On timeout, it calls `RootService.unbind(connection)` to avoid leaving `RootServiceManager` stuck in a pending state (`libsu` 6.0.0 issue #210) `[CITED: .planning/research/PITFALLS.md:37-46]`.
  3. For `streamWalk(roots, excludePrefixes, writeFd)`, `RootBridgeClient` creates `ParcelFileDescriptor.createPipe()`, passes `writeFd` to AIDL, **immediately closes its local `writeFd` copy** so EOF propagates when `uid=0` closes its copy, and drains `readFd` on `Dispatchers.IO` into a cold `Flow<FileRecord>` `[CITED: .planning/research/ARCHITECTURE.md:146-159]`.
  4. Inside `CleanerRootService` (`uid=0`), `streamWalk` **returns immediately** after spawning a worker thread/executor that writes `BinaryWireCodec` frames to `writeFd` and closes `writeFd` in `finally`. Never write synchronously on the Binder thread — a 64 KB Linux pipe buffer will deadlock if the caller hasn't started draining `readFd` yet `[CITED: .planning/research/ARCHITECTURE.md:138]`.
  5. **Cancellation:** Pass a `scanId` token to `streamWalk(scanId, ...)` and expose `cancelScan(scanId)` in AIDL (or detect `EPIPE` / `IOException` when the app closes `readFd` on coroutine cancellation) so `DirectFsWalker` aborts within milliseconds.

### Pattern 2: `Os.lstat()` Direct-FS Traversal (`DirectFsWalker`)

- Use `android.system.Os.lstat(path)` (`API 21+`) returning `StructStat` `[CITED: https://developer.android.com/reference/android/system/Os]`:
  - `OsConstants.S_ISLNK(stat.st_mode)` -> never descend into symlinks (record flag or skip).
  - `OsConstants.S_ISDIR(stat.st_mode)` -> check `stat.st_dev == rootDevId` before pushing to traversal stack (prevents crossing bind-mount or virtual FS boundaries like `/proc`, `/sys`) `[CITED: .planning/research/PITFALLS.md:20]`.
  - `OsConstants.S_ISREG(stat.st_mode)` -> compute `allocatedBytes = stat.st_blocks * 512L` (accurate disk usage for sparse files) and emit `(st_dev, st_ino)` for hardlink deduplication `[CITED: https://developer.android.com/reference/android/system/StructStat]`.
  - `stat.st_mtim.tv_sec` (`API 27+`, safe since `minSdk 29`) for exact modification timestamp `[CITED: https://developer.android.com/reference/android/system/StructStat]`.
- Walk `/data/media/0` and `/data/data` directly in `uid=0` (never `/sdcard` or `/storage/emulated/0` through FUSE) `[CITED: .planning/research/ARCHITECTURE.md:323-327]`.
- Use an explicit `ArrayDeque<String>` iterative stack (avoid JVM recursion `StackOverflowError` on deep directories) and `File.list()` (returns `Array<String>` without allocating intermediate `File` objects per entry) `[ASSUMED]`.

### Pattern 3: KernelSU / Magisk & Mount-Namespace Diagnostics (ROOT-01)

- **Root grant check:** Run `Shell.getShell()` on `Dispatchers.IO` and inspect `shell.isRoot`. If `false`: report `RootDenied` with actionable steps (KernelSU Manager -> Superuser -> enable app profile; Magisk -> Superuser -> grant).
- **Root manager identification:** Inside the root shell (fixed args only, zero user input), run `su -v 2>/dev/null` and check `KSU` / `KSU_VER` environment or `/data/adb/ksu` vs `/data/adb/magisk` presence `[CITED: https://github.com/tiann/KernelSU]` `[ASSUMED]`:
  - Output containing `MAGISKSU` -> Magisk `[CITED: https://github.com/topjohnwu/Magisk]`.
  - `KSU=true` or output containing `KernelSU` / `ksu` -> KernelSU.
  - Output containing `APatch` -> APatch.
- **Mount-namespace verification:** Inside `CleanerRootService` (`uid=0`), compare `Os.readlink("/proc/1/ns/mnt")` (PID 1 global mount namespace) with `Os.readlink("/proc/self/ns/mnt")` (service process mount namespace) AND verify `Os.lstat("/data/media/0")` and `Os.lstat("/data/data")` are readable `[ASSUMED]`. If `selfMntNs != initMntNs`, flag `MountNamespaceMismatch` and guide the user to check KernelSU App Profile (disable "Umount modules" / enable global mount namespace) or Magisk Mount Namespace Mode.
- **Fallback if `FLAG_MOUNT_MASTER` fails:** If initial `Shell.getShell()` with `FLAG_MOUNT_MASTER` fails on a quirky root manager, retry once with a non-mount-master `Shell.Builder` to distinguish "root denied completely" from "`--mount-master` rejected" `[CITED: .planning/research/STACK.md:172]`.

### Pattern 4: GitHub Actions Signed Release APK & Automated Gates (ROOT-03)

- **Workflow triggers:** `push` (all branches or `master`/`main`), `pull_request`, and `workflow_dispatch`.
- **Signing strategy:**
  - If GitHub Secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` are set: decode keystore to `$RUNNER_TEMP/release.jks` and pass signing props to `./gradlew assembleRelease`.
  - If secrets are not yet configured (e.g., PRs from forks or initial bootstrap before secrets are added): either fail clearly on `main`/`master` release or generate an ephemeral CI keystore on PRs so `assembleRelease` + R8 + 16 KB + `< 10 MB` gates still run. **Recommendation:** Generate an ephemeral debug-release keystore as fallback *only* when secrets are absent (logging a clear warning), and use the real Base64 secret keystore whenever present — this guarantees the first push verifies the entire signed-APK + alignment + size pipeline immediately without blocking on manual secret setup, while production builds use the real release keystore.
- **Automated `< 10 MB` size gate:**
  ```bash
  APK_PATH="app/build/outputs/apk/release/app-release.apk"
  SIZE=$(stat -c%s "$APK_PATH")
  echo "Release APK size: $SIZE bytes ($((SIZE / 1024)) KB)"
  test "$SIZE" -lt 10485760
  ```
  `[CITED: .planning/research/STACK.md:180]`
- **Automated 16 KB alignment gate (two-part check):**
  1. **ZIP alignment (`zipalign -c -P 16 -v 4`):** Locate `zipalign` from `$ANDROID_HOME/build-tools/35.*` or `36.*` / `37.*` (requires Build-Tools `35.0.0+`) and run `zipalign -c -P 16 -v 4 "$APK_PATH"` `[CITED: https://developer.android.com/guide/practices/page-sizes]`.
  2. **ELF `PT_LOAD` alignment (`readelf` / `objdump`):** Extract any `lib/arm64-v8a/*.so` from the APK; if `.so` files exist, verify every `LOAD` program header has alignment `0x4000` (`2**14` = 16384) or higher; if zero `.so` files exist (pure Kotlin/DEX APK), log "No native `.so` libraries in APK — 16 KB ELF compliant" and pass `[CITED: https://developer.android.com/guide/practices/page-sizes]`.

### Anti-Patterns to Avoid

- **Never use `CATEGORY_DAEMON_MODE` in Phase 1** unless explicitly needed — keeping `RootService` non-daemon lets `:root:0` exit cleanly when unbound so idle RAM/battery stays zero `[CITED: .planning/research/ARCHITECTURE.md:353]`.
- **Never set `android:exported="true"` on `CleanerRootService`** — always `android:exported="false"` so external apps cannot bind to the `uid=0` service `[CITED: .planning/research/PITFALLS.md:277]`.
- **Never emit per-file Compose `StateFlow` updates** — throttle/conflate scan progress updates every ~150 ms (`sample(150)` or timestamp check) so UI stays at 60/120 fps during 100k+ file walks `[CITED: .planning/research/PITFALLS.md:267]`.
- **Never retain all `FileRecord` objects in a `List` in RAM** — during Phase 1's benchmark scan, aggregate counts/bytes/top-level bucket stats on the fly as records stream out of the `Flow` `[CITED: .planning/research/ARCHITECTURE.md:305]`.
- **Never depend on `androidx.compose.material:material-icons-extended`** — use minimal inline VectorDrawable XML icons in `res/drawable/` `[CITED: .planning/research/STACK.md:159]`.

## Don't Hand-Roll

| Problem | Don't Build | Use Instead | Why |
|---------|-------------|-------------|-----|
| Persistent root IPC process management | Custom `su` daemon + Unix domain socket server | `com.github.topjohnwu.libsu:service:6.0.0` (`RootService`) | Handles `app_process` launching, Binder handoff, UID verification, and SELinux context across Magisk & KernelSU |
| Root shell lifecycle & mount-master flags | `Runtime.getRuntime().exec("su")` wrapper | `com.github.topjohnwu.libsu:core:6.0.0` (`Shell`) | Handles cached main shell, timeouts, `--mount-master`, and stream draining safely |
| Material You dynamic colors | Custom wallpaper color extraction | `androidx.compose.material3` (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) | Native Android 12+ tonal palettes with zero extra dependencies |
| Gradle wrapper binary generation in Termux | Downloading/building wrapper JAR locally | `gradle/actions/setup-gradle@v6` with `gradle-version: '9.6.0'` (plus `gradle/wrapper/gradle-wrapper.properties` if desired) | Avoids local ARM64 JDK/SDK setup in Termux while keeping CI reproducible |

## Common Pitfalls

### Pitfall 1: R8 Full Mode Stripping `RootService` / AIDL Entry Points
- **What goes wrong:** Debug build binds `CleanerRootService` fine, but `assembleRelease` with `isMinifyEnabled = true` and `android.enableR8.fullMode=true` crashes or silently hangs on `RootService.bind()` because `libsu` instantiates `RootService` subclasses via reflection inside `app_process`.
- **How to avoid:** Add explicit keep rules in `app/proguard-rules.pro`:
  ```proguard
  -keep class * extends com.topjohnwu.superuser.ipc.RootService { *; }
  -keep class com.topjohnwu.superuser.** { *; }
  -keep class com.cleaner.root.IRootCleanerService$** { *; }
  -keep class com.cleaner.root.RootEnvInfo { *; }
  -keepclassmembers class com.cleaner.root.RootEnvInfo {
      public static final android.os.Parcelable$Creator CREATOR;
  }
  ```
  `[ASSUMED]` (Exact `libsu` 6.0.0 consumer-rules.pro could not be fetched due to GitHub raw 404, so explicit belt-and-suspenders keep rules in `app/proguard-rules.pro` are mandatory.)

### Pitfall 2: 64 KB Pipe Deadlock on `streamWalk`
- **What goes wrong:** `CleanerRootService.streamWalk()` writes directly on the Binder thread before returning, filling the 64 KB kernel pipe buffer and blocking forever because the app process hasn't reached `readFd` yet.
- **How to avoid:** Inside `CleanerRootService`, `streamWalk` immediately dispatches the walk to a dedicated single/bounded `ExecutorService` thread and returns to the caller; the app process immediately closes its local `writeFd` and begins draining `readFd`.

### Pitfall 3: `libsu` 6.0.0 Pending Bind Hang (`RootServiceManager` issue #210)
- **What goes wrong:** If `RootService.bind()` fails mid-flight or `:root:0` crashes, subsequent `bind()` calls hang indefinitely.
- **How to avoid:** Guard bind with a `Mutex` + `withTimeout(6_000L)`, always call `RootService.unbind(conn)` on timeout/cancellation, and expose a manual "Retry Root Bind" button in the diagnostics UI.

### Pitfall 4: AGP 9 + Compose + Kotlin Version Mismatch in CI
- **What goes wrong:** Applying `org.jetbrains.kotlin.android` fails on AGP 9; or `compileSdk 36` fails with Compose BOM `2026.12.00` / `lifecycle 2.11.1` which require `compileSdk 37`.
- **How to avoid:** Omit `org.jetbrains.kotlin.android`, set `compileSdk = 37`, `targetSdk = 36`, `minSdk = 29`, and align `org.jetbrains.kotlin.plugin.compose` to `2.5.0` in `libs.versions.toml`.

### Pitfall 5: Hardlink / Sparse-File / Bind-Mount Double-Counting
- **What goes wrong:** Scanning both `/sdcard` and `/data/media/0`, or summing `st_size` instead of `st_blocks * 512`, inflates totals or loops infinitely on bind mounts.
- **How to avoid:** Scan only canonical physical roots (`/data/media/0`, `/data/data`), never follow symlinks (`Os.lstat`), enforce `stat.st_dev == rootDevId`, and track `st_blocks * 512L`.

## Code Examples

### AIDL Contract (`app/src/main/aidl/com/cleaner/root/IRootCleanerService.aidl`)

```aidl
package com.cleaner.root;

import android.os.ParcelFileDescriptor;
import com.cleaner.root.RootEnvInfo;

interface IRootCleanerService {
    boolean ping();
    RootEnvInfo getEnvironmentInfo();
    void streamWalk(
        int scanId,
        in String[] roots,
        in String[] excludePrefixes,
        in ParcelFileDescriptor writePipe
    );
    void cancelScan(int scanId);
}
```

### Binary Wire Frame (`BinaryWireCodec.kt`)

```kotlin
// Frame layout (big-endian via DataOutputStream / DataInputStream):
// [byte recordType: 0 = EOF, 1 = FILE, 2 = DIR, 3 = SYMLINK, 4 = ERROR]
// If recordType != 0:
//   [int pathByteLen][utf8 bytes]
//   [long sizeBytes][long allocatedBytes][long mtimeSec][long inode][long devId]
```
Using a simple fixed-header binary frame over `BufferedOutputStream(65536)` + `DataOutputStream` avoids per-record JSON/Protobuf serialization overhead and streams 100,000+ entries in well under 1 second `[ASSUMED]`.

## Open Questions

1. **Local vs. CI Gradle wrapper:** Since the repo is developed on Termux ARM64 without a local Android SDK (`PROJECT.md`), we will NOT run `./gradlew` locally on Termux; instead, `gradle/actions/setup-gradle@v6` with `gradle-version: '9.6.0'` provisions Gradle in GitHub Actions CI. **Question for planner:** Should we also check in a minimal `gradle/wrapper/gradle-wrapper.properties` (without needing local execution) or rely purely on `gradle-version: '9.6.0'` in `setup-gradle@v6`? Relying on `gradle-version: '9.6.0'` in CI avoids shipping an unverified `gradle-wrapper.jar` binary while keeping the repo ultra-clean.
2. **AGP `9.5.3` / `compileSdk 37` availability on GitHub-hosted `ubuntu-latest` runners:** GitHub's `ubuntu-latest` runner has Android SDK preinstalled, and Gradle auto-downloads missing `platforms;android-37` / `build-tools` if licenses are accepted or via `sdkmanager`. CI workflow should explicitly ensure `sdkmanager` accepts licenses and installs `platforms;android-37` + latest `build-tools;35+` (for `zipalign -P 16`) if not already preinstalled on the runner.
3. **Live KernelSU `FLAG_MOUNT_MASTER` verification:** Cannot be automated in GitHub Actions (no rooted KernelSU device in CI); requires an explicit human-verification step installing the CI-built signed APK on the maintainer's rooted device to confirm ROOT-01 and ROOT-02 sub-10s warm scan timing.

## Validation Architecture

### Test Framework

| Property | Value |
|----------|-------|
| Framework | JUnit 4 (`junit:junit:4.13.2`) + `kotlinx-coroutines-test:1.11.0` (JVM unit tests) + GitHub Actions CI shell gates |
| Config file | `app/build.gradle.kts` (`testOptions`) + `.github/workflows/build.yml` (Wave 0 — created in Phase 1) |
| Quick run command | `./gradlew :app:testDebugUnitTest` (executed in GitHub Actions CI; Termux has no local Android SDK) |
| Full suite command | `./gradlew :app:testDebugUnitTest :app:assembleRelease` + APK `< 10 MB` gate + `zipalign -c -P 16 -v 4` + ELF `PT_LOAD` check |

### Phase Requirements -> Test Map

| Req ID | Behavior | Test Type | Automated Command | File Exists? |
|--------|----------|-----------|-------------------|-------------|
| ROOT-01 | Root health state classification (KernelSU vs Magisk vs Denied vs Timeout vs MountNamespaceMismatch) | Unit (JVM) | `./gradlew :app:testDebugUnitTest --tests "*.RootHealthClassifierTest"` | Wave 0 |
| ROOT-01 | Live KernelSU/Magisk root grant, `FLAG_MOUNT_MASTER`, and `RootService` bind on device | Manual / Device | Install CI release APK on rooted device & verify Diagnostics screen | N/A (device) |
| ROOT-02 | `BinaryWireCodec` framing (UTF-8, spaces/newlines, EOF sentinel, large batches) & `DirectFsWalker` safety (`NOFOLLOW_LINKS`, `st_dev` boundary, hardlink/allocated bytes, cancellation) | Unit (JVM) | `./gradlew :app:testDebugUnitTest --tests "*.BinaryWireCodecTest" --tests "*.DirectFsWalkerTest"` | Wave 0 |
| ROOT-02 | Persistent `uid=0` PFD pipe streaming full scan completes warm scan `< 10s` on rooted device | Manual / Device | Tap "Run Benchmark Scan" on rooted device; confirm elapsed `< 10,000 ms` and `uid=0` | N/A (device) |
| ROOT-03 | Signed, R8-shrunk, 16 KB ZIP & ELF-aligned release APK `< 10 MB` built in GitHub Actions | CI Gate | GitHub Actions workflow `.github/workflows/build.yml` (`assembleRelease` + size `< 10485760` + `zipalign -c -P 16 -v 4` + `readelf`/`objdump` `2**14` check) | Wave 0 |

### Sampling Rate

- **Per task commit (local Termux):** Static file/syntax inspection (no local Android SDK per `PROJECT.md` Out of Scope).
- **Per wave / push to GitHub:** Full GitHub Actions CI run (`testDebugUnitTest`, `assembleRelease`, `< 10 MB` size gate, 16 KB ZIP & ELF alignment gate).
- **Phase gate:** Green GitHub Actions CI run producing downloadable signed APK + on-device verification of ROOT-01 diagnostics and ROOT-02 `< 10s` warm scan.

### Wave 0 Gaps

- [ ] `app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt` — covers ROOT-02 wire framing
- [ ] `app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt` — covers ROOT-02 symlink/boundary/cancellation invariants
- [ ] `app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt` — covers ROOT-01 diagnostic state mapping
- [ ] `.github/workflows/build.yml` — covers ROOT-03 CI build, unit test, signing, `< 10 MB` size gate, and 16 KB alignment gate

## Sources

### Primary (HIGH confidence)
- `.planning/REQUIREMENTS.md`, `.planning/ROADMAP.md`, `.planning/STATE.md`, `.planning/PROJECT.md` — locked requirements (ROOT-01..03), constraints (`< 10 MB`, `< 10s`, Termux-only dev / GitHub Actions CI).
- `.planning/research/STACK.md`, `.planning/research/ARCHITECTURE.md`, `.planning/research/PITFALLS.md`, `.planning/research/SUMMARY.md` — verified stack versions (`AGP 9.5.3`, `Kotlin 2.5.0`, `Compose BOM 2026.12.00`, `libsu 6.0.0`, `Gradle 9.6.0`), two-process PFD pipe architecture, and pitfalls.
- Android Developers — AGP 9.0+ built-in Kotlin, AIDL/Compose DSL, and `compileSdk 37` requirements (`https://developer.android.com/build/releases/agp-9-0-0-release-notes`).
- Android Developers — `android.system.Os`, `StructStat`, `OsConstants` (`https://developer.android.com/reference/android/system/Os`, `https://developer.android.com/reference/android/system/StructStat`).
- Android Developers — 16 KB page size alignment & `zipalign -c -P 16 -v 4` (`https://developer.android.com/guide/practices/page-sizes`).
- `topjohnwu/libsu` (`Shell.setDefaultBuilder`, `FLAG_MOUNT_MASTER`, `RootService.bind`) (`https://github.com/topjohnwu/libsu`).
- `gradle/actions/setup-gradle@v6` (`gradle-version`, `cache-provider`) (`https://github.com/gradle/actions`).

### Secondary / Assumed
- `app/proguard-rules.pro` explicit keep rules for `libsu` `6.0.0` `RootService` and AIDL classes (`[ASSUMED]` — raw `service/proguard-rules.pro` returned HTTP 404 on GitHub; explicit keep rules included defensively).
- Mount-namespace comparison via `Os.readlink("/proc/1/ns/mnt")` vs `Os.readlink("/proc/self/ns/mnt")` (`[ASSUMED]` — standard Linux namespace check, to be verified on target KernelSU device).

## Metadata

**Confidence breakdown:**
- Standard stack: HIGH — locked and verified in `STACK.md` + AGP 9 DSL verified via search.
- Architecture: HIGH — two-process `libsu` `RootService` + PFD pipe streaming + `Os.lstat()` verified.
- Pitfalls: HIGH — R8 keep rules, 64 KB pipe deadlock, `libsu` bind timeout, 16 KB alignment, and AGP 9 built-in Kotlin pitfalls documented with concrete mitigations.

**Research date:** 2026-12-18
**Valid until:** 2027-01-17 (30 days — stable Android/Gradle toolchain)
