---
phase: 01-root-ipc-backbone-signed-ci-build
verified: 2026-12-18T15:03:00Z
status: gaps_found
score: 3/9 must-haves verified
covered_files:
  - .github/workflows/build.yml
  - .planning/phases/01-root-ipc-backbone-signed-ci-build/01-01-PLAN.md
  - .planning/phases/01-root-ipc-backbone-signed-ci-build/01-01-SUMMARY.md
  - .planning/phases/01-root-ipc-backbone-signed-ci-build/01-02-PLAN.md
  - .planning/phases/01-root-ipc-backbone-signed-ci-build/01-02-SUMMARY.md
  - .planning/phases/01-root-ipc-backbone-signed-ci-build/01-03-PLAN.md
  - .planning/phases/01-root-ipc-backbone-signed-ci-build/01-03-SUMMARY.md
  - .planning/phases/01-root-ipc-backbone-signed-ci-build/01-REVIEW-DISPOSITION.md
  - .planning/phases/01-root-ipc-backbone-signed-ci-build/01-REVIEW.md
  - app/build.gradle.kts
  - app/proguard-rules.pro
  - app/src/main/AndroidManifest.xml
  - app/src/main/aidl/com/cleaner/root/IRootCleanerService.aidl
  - app/src/main/aidl/com/cleaner/root/RootEnvInfo.aidl
  - app/src/main/java/com/cleaner/CleanerApp.kt
  - app/src/main/java/com/cleaner/MainActivity.kt
  - app/src/main/java/com/cleaner/domain/RootHealthClassifier.kt
  - app/src/main/java/com/cleaner/domain/model/FileRecord.kt
  - app/src/main/java/com/cleaner/domain/model/RootHealthState.kt
  - app/src/main/java/com/cleaner/domain/model/ScanBenchmarkState.kt
  - app/src/main/java/com/cleaner/root/BinaryWireCodec.kt
  - app/src/main/java/com/cleaner/root/CleanerRootService.kt
  - app/src/main/java/com/cleaner/root/DirectFsWalker.kt
  - app/src/main/java/com/cleaner/root/RootBridgeClient.kt
  - app/src/main/java/com/cleaner/root/RootEnvInfo.kt
  - app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt
  - app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt
  - app/src/main/java/com/cleaner/ui/theme/Theme.kt
  - app/src/main/res/values/strings.xml
  - app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt
  - app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt
  - app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt
  - build.gradle.kts
  - gradle.properties
  - gradle/libs.versions.toml
  - settings.gradle.kts
covered_digest: "v4:sha256:3389a1de3ba4325ec858242f636c666ab7800cfdc99d0561bcccaeb5cd1f1b46"
behavior_unverified: 4
behavior_unverified_items:
  - truth: "GitHub Actions workflow builds a signed, R8-shrunk, < 10 MB, 16 KB-aligned release APK and runs :app:testDebugUnitTest"
    test: "Push branch to GitHub and inspect the 'Build Signed Release APK' Actions workflow run"
    expected: "platforms;android-37 and build-tools 35+ install, :app:testDebugUnitTest passes (21 unit tests), :app:assembleRelease succeeds, APK < 10485760 bytes, zipalign -c -P 16 -v 4 passes, ELF PT_LOAD >= 0x4000 passes, and apksigner verify exits 0"
    why_human: "Termux ARM64 has no local Android SDK or Gradle runtime; CI compilation, R8 shrinking, unit test execution, and APK binary gates have not been executed yet."
  - truth: "RootHealthClassifier and DiagnosticsScreen accurately classify and display KernelSU/Magisk root health, mount-namespace status, and actionable diagnostics"
    test: "Run :app:testDebugUnitTest in CI and install the signed release APK on a KernelSU/Magisk rooted device; test granted root, denied root, and Retry Root Bind"
    expected: "All 10 RootHealthClassifierTest cases pass in CI; on-device launch displays Healthy (KernelSU/Magisk, uid=0, matching mount ns, bound RootService) when granted and actionable RootDenied/MountNamespaceMismatch remediation when revoked or isolated"
    why_human: "JVM test execution requires CI and live KernelSU/Magisk mount-namespace and libsu RootService behavior can only be verified on a real rooted Android device."
  - truth: "DirectFsWalker enforces NOFOLLOW_LINKS, st_dev == rootDevId, st_blocks * 512L, hardlink deduplication, and cancellation"
    test: "Run :app:testDebugUnitTest in CI"
    expected: "All 5 DirectFsWalkerTest cases pass under JUnit 4"
    why_human: "Termux ARM64 has no local Gradle/JVM Android test runner; unit tests have been statically audited only."
  - truth: "Streaming uid=0 PFD pipe scan over /data/media/0 and /data/data completes warm scans in under 10 seconds with prompt cancellation"
    test: "On a rooted device with Healthy root status, tap Run Benchmark Scan twice (cold + warm), then start a third scan and tap Cancel Scan mid-flight"
    expected: "Warm scan completes in < 10,000 ms with '< 10s TARGET MET' badge, non-zero file/dir/byte counts, smooth UI updates, and Cancel Scan halts traversal promptly without FD leaks"
    why_human: "Binder IPC, 64 KB PFD pipe backpressure, live /data/media/0 + /data/data I/O latency, and on-device cancellation timing cannot be verified statically."
gaps:
  - truth: "RootBridgeClient guards RootService.bind() with Mutex and 6s timeout, calls RootService.unbind() on timeout/cancellation, distinguishes root denial from mount-master rejection, and recovers cleanly on Retry Root Bind"
    status: failed
    reason: "CR-02: RootBridgeClient.unbindInternal() never closes Shell.getCachedShell(), so retrying after granting root reuses libsu's stale non-root MAIN_SHELL and falsely classifies a healthy device as MountNamespaceMismatch. CR-03: activeService and activeConnection are non-@Volatile fields mutated on Main thread outside bindMutex, and onServiceConnected unconditionally assigns them even after withTimeout expires (cont.isActive == false), leaking a stale ServiceConnection."
    artifacts:
      - path: "app/src/main/java/com/cleaner/root/RootBridgeClient.kt"
        issue: "Missing Shell.getCachedShell()?.close() eviction on unbind/retry (lines 48-52, 340-347); unsynchronized activeService/activeConnection fields and post-timeout overwrite/leak in onServiceConnected (lines 43-44, 270-300, 331-337)"
    missing:
      - "Evict stale cached shell via Shell.getCachedShell()?.close() in unbindInternal() and before retrying after !defaultShell.isRoot"
      - "Make activeService/activeConnection thread-safe (@Volatile or synchronized holder) and guard onServiceConnected with if (!cont.isActive) { unbindConnectionNonSuspend(this); return }"
  - truth: "BinaryWireCodec and RootBridgeClient.streamWalk() distinguish explicit EOF completion from premature pipe closure or RootService crash"
    status: failed
    reason: "CR-01: BinaryWireCodec.readRecord() returns null on raw pipe EOF (-1) identically to RecordType.EOF (0). If CleanerRootService crashes (SIGKILL/OOM), throws inside runWalkWorker(), or rejects execution via RejectedExecutionException (closing writePipe with 0 bytes), RootBridgeClient.streamWalk() terminates cleanly and DiagnosticsViewModel reports ScanBenchmarkState.Completed ('< 10s TARGET MET') with 0 or partial records instead of Failed."
    artifacts:
      - path: "app/src/main/java/com/cleaner/root/BinaryWireCodec.kt"
        issue: "Lines 41-44 return null on rawType == -1 instead of throwing IOException/EOFException"
      - path: "app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt"
        issue: "cleanStreamEndAtFrameBoundaryReturnsNull (lines 108-111) codifies the broken raw-EOF behavior"
    missing:
      - "Throw IOException (or EOFException) when input.read() returns -1 in BinaryWireCodec.readRecord() so only explicit RecordType.EOF terminates a stream cleanly"
      - "Update BinaryWireCodecTest to assert that a stream ending without RecordType.EOF throws IOException"
decision_coverage:
  honored: null
  total: null
  not_honored: []
---

# Phase 1: Root IPC Backbone & Signed CI Build Verification Report

**Phase Goal:** Maintainer builds a signed, `< 10 MB`, 16 KB-aligned release APK via CI and user launches it on a rooted device to verify KernelSU/Magisk root health and run a sub-10s streaming root scan.
**Verified:** 2026-12-18T15:03:00Z
**Status:** gaps_found

> **Environment Scope Note:** Local verification ran on Termux ARM64, which has no Android SDK or Gradle runtime. Static code/config inspection and code-review cross-checks were performed directly against all 28 project files. Gradle compilation, JVM unit test execution (`:app:testDebugUnitTest`), signed release APK assembly/gates (`:app:assembleRelease`, `< 10 MB`, `zipalign -P 16`, ELF `PT_LOAD`, `apksigner`), and rooted-device runtime behavior (`ROOT-01`, `ROOT-02`) remain unexecuted and are explicitly separated under **Human Verification Required**.

## Goal Achievement

### Observable Truths

| # | Truth | Status | Evidence |
|---|-------|--------|----------|
| 1 | Gradle project uses AGP 9.5.3 built-in Kotlin (no `org.jetbrains.kotlin.android`), Kotlin 2.5.0 compose plugin, Compose BOM 2026.12.00, JitPack-scoped `libsu 6.0.0`, `compileSdk 37` / `targetSdk 36` / `minSdk 29`, `arm64-v8a`, `useLegacyPackaging = false`, R8 full mode with keep rules, and zero prohibited dependencies or `INTERNET` permission | ✓ VERIFIED | Verified in `gradle/libs.versions.toml`, `settings.gradle.kts:20-24`, `build.gradle.kts:1-4`, `gradle.properties:1-6`, `app/build.gradle.kts:8-110`, `app/proguard-rules.pro:1-14`, `app/src/main/AndroidManifest.xml:1-25`. Grep confirmed zero forbidden deps/plugins/permissions. |
| 2 | GitHub Actions workflow builds a signed, R8-shrunk, `< 10 MB`, 16 KB ZIP/ELF-aligned release APK and runs `:app:testDebugUnitTest` (Roadmap SC-1 / `ROOT-03`) | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | `.github/workflows/build.yml` wires JDK 17, Gradle 9.6.0, `platforms;android-37`, `build-tools;35.0.0`, secret/ephemeral signing, `:app:testDebugUnitTest :app:assembleRelease`, `< 10485760` byte gate, `zipalign -c -P 16 -v 4`, ELF `PT_LOAD >= 0x4000`, `apksigner verify`, and `if: always()` keystore cleanup. Never executed on GitHub Actions yet (see Human Verification). |
| 3 | Launching `MainActivity` renders a minimal Material You edge-to-edge Compose shell with dynamic color on Android 12+ and static tonal fallback on API 29-30 | ✓ VERIFIED | `MainActivity.kt:19-35` calls `enableEdgeToEdge()`, wraps `Scaffold` + `DiagnosticsScreen` in `CleanerTheme`. `Theme.kt:50-57` selects `dynamicDarkColorScheme`/`dynamicLightColorScheme` on `Build.VERSION_CODES.S`+ with `FallbackDarkColorScheme`/`FallbackLightColorScheme` on API 29-30. |
| 4 | `CleanerRootService` is declared with `android:exported="false"` (non-daemon, no `CATEGORY_DAEMON_MODE`), hosts `IRootCleanerService.Stub`, and probes mount namespaces and storage roots via `Os` APIs | ✓ VERIFIED | `AndroidManifest.xml:20-22` declares `.root.CleanerRootService` with `android:exported="false"`; `CleanerRootService.kt:22-103` extends `RootService`, implements `ping()`, `getEnvironmentInfo()` (`Os.readlink`, `Os.lstat`, `Os.access`, fixed-arg `ProcessBuilder("su", "-v")`), `streamWalk()`, and `cancelScan()`; grep confirmed zero `CATEGORY_DAEMON_MODE`. |
| 5 | `RootBridgeClient` guards `RootService.bind()` with `Mutex` + 6s timeout + `RootService.unbind()`, distinguishes root denial from mount-master rejection, and recovers cleanly on Retry Root Bind and `DeadObjectException` (Roadmap SC-2, SC-3 / `ROOT-01`) | ✗ FAILED | **BLOCKER (CR-02 & CR-03):** (1) `RootBridgeClient.kt:48-52, 340-347` never closes `Shell.getCachedShell()`, so granting root after initial denial and tapping Retry Root Bind reuses `libsu`'s stale non-root `MAIN_SHELL`, enters `probeMountMasterFallback()`, and permanently misclassifies a healthy device as `MountNamespaceMismatch`. (2) `RootBridgeClient.kt:43-44, 270-300, 331-337` mutates non-`@Volatile` `activeService`/`activeConnection` on Main thread outside `bindMutex`, and `onServiceConnected` assigns them even when `cont.isActive == false` after timeout, overwriting cleared state and leaking a stale `ServiceConnection`. |
| 6 | `RootHealthClassifier` maps all 6 `RootHealthState` outcomes with actionable KernelSU/Magisk/APatch remediation and `DiagnosticsScreen` renders live status + Retry Root Bind via `collectAsStateWithLifecycle()` (Roadmap SC-2, SC-3 / `ROOT-01`) | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | `RootHealthClassifier.kt:26-203` refuses `Healthy` on `uid != 0`, namespace mismatch, or unreadable roots; `DiagnosticsScreen.kt:42-110` renders all 6 cards + Retry Root Bind. 10 unit tests exist in `RootHealthClassifierTest.kt`, but `:app:testDebugUnitTest` and rooted-device checks have not run yet. |
| 7 | `BinaryWireCodec` encodes/decodes `FILE`/`DIR`/`SYMLINK`/`ERROR`/`EOF` frames with UTF-8 paths, rejects malformed/oversized lengths and truncation, and distinguishes clean `EOF` from abnormal pipe closure (`ROOT-02`) | ✗ FAILED | **BLOCKER (CR-01):** `BinaryWireCodec.kt:41-49` returns `null` for raw stream EOF (`rawType == -1`) identically to `RecordType.EOF` (`0`). When `CleanerRootService` crashes (`SIGKILL`/OOM), throws inside `runWalkWorker()`, or rejects via `RejectedExecutionException` (`CleanerRootService.kt:87-91`), `RootBridgeClient.streamWalk()` exits cleanly and `DiagnosticsViewModel.kt:108-117` reports `ScanBenchmarkState.Completed` (`< 10s TARGET MET`) with 0 or partial files instead of `Failed`. |
| 8 | `DirectFsWalker` traverses iteratively with `ArrayDeque`, uses `Os.lstat()` (`NOFOLLOW_LINKS`), enforces `st_dev == rootDevId`, computes `st_blocks * 512L`, deduplicates hardlinks by `(devId, inode)`, and performs zero deletes or `su -c` spawns (`ROOT-02`) | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | `DirectFsWalker.kt:28-191` implements all invariants statically with zero delete/unlink/`su -c` calls; 5 JUnit 4 tests exist in `DirectFsWalkerTest.kt`, but `:app:testDebugUnitTest` has not been executed yet in CI. |
| 9 | Async `uid=0` PFD pipe streaming over `/data/media/0` and `/data/data` completes warm scans in `< 10s` with prompt cancellation, single-active-scan serialization, ~150 ms UI throttling, and zero `FileRecord` list retention (Roadmap SC-4 / `ROOT-02`) | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | `CleanerRootService.kt:68-146`, `RootBridgeClient.kt:71-124`, `DiagnosticsViewModel.kt:47-162`, and `DiagnosticsScreen.kt:115-278` wire async worker execution, immediate `writeFd` close, `cancelAndJoin()`, 150 ms throttling, and `< 10s TARGET MET` UI. **Warning (WR-01):** blocking `BinaryWireCodec.readRecord(input)` does not unblock on coroutine cancellation until 64 KB flushes or walk ends. Live PFD streaming, cancellation, and `< 10s` timing require rooted-device verification. |

**Score:** 3/9 truths verified (4 present, behavior-unverified; 2 failed)

### Required Artifacts

| Artifact | Expected | Status | Details |
|----------|----------|--------|---------|
| `gradle/libs.versions.toml` | Locked version catalog (AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00, libsu 6.0.0) | ✓ EXISTS + SUBSTANTIVE | 38 lines; all required versions present (note: unused `libsu-nio` listed, WR-04) |
| `settings.gradle.kts` | JitPack scoped to `com.github.topjohnwu.libsu` | ✓ EXISTS + SUBSTANTIVE | 30 lines; `includeGroup("com.github.topjohnwu.libsu")` enforced |
| `build.gradle.kts` & `gradle.properties` | AGP 9 built-in Kotlin, R8 full mode, caches | ✓ EXISTS + SUBSTANTIVE | No `org.jetbrains.kotlin.android`; `android.enableR8.fullMode=true` set |
| `app/build.gradle.kts` | `compileSdk 37`, `targetSdk 36`, `minSdk 29`, `arm64-v8a`, `aidl`, `compose`, R8, signingConfig | ✓ EXISTS + SUBSTANTIVE | 111 lines; all required build features and signing config present |
| `app/proguard-rules.pro` | R8 keep rules for `RootService`, `libsu`, `IRootCleanerService`, `RootEnvInfo` | ✓ EXISTS + SUBSTANTIVE | 15 lines; keeps all required IPC reflection targets |
| `.github/workflows/build.yml` | Signed release CI with tests, `< 10 MB` gate, 16 KB ZIP/ELF gates, `apksigner` | ✓ EXISTS + SUBSTANTIVE | 190 lines; warnings: lacks `timeout-minutes` (WR-02) and allows ephemeral keystore fallback on `master`/`main` (WR-03) |
| `app/src/main/AndroidManifest.xml` | Offline manifest, exported `MainActivity`, non-exported `CleanerRootService` | ✓ EXISTS + SUBSTANTIVE | 26 lines; no `INTERNET` permission; `android:exported="false"` on service |
| `app/src/main/java/com/cleaner/CleanerApp.kt` | Static `FLAG_MOUNT_MASTER` `Shell` builder + `AppContainer` | ✓ EXISTS + SUBSTANTIVE | 35 lines; initializes `Shell.FLAG_MOUNT_MASTER` before shell use and holds `RootBridgeClient` |
| `app/src/main/java/com/cleaner/MainActivity.kt` & `ui/theme/Theme.kt` | Edge-to-edge Material You dynamic color shell | ✓ EXISTS + SUBSTANTIVE | Wires `CleanerTheme` + `DiagnosticsScreen` via `DiagnosticsViewModel.factory` |
| `app/src/main/aidl/com/cleaner/root/IRootCleanerService.aidl` & `RootEnvInfo.aidl` | Full Phase 1 AIDL IPC contract | ✓ EXISTS + SUBSTANTIVE | Declares `ping`, `getEnvironmentInfo`, `streamWalk`, `cancelScan`, and `parcelable RootEnvInfo` |
| `app/src/main/java/com/cleaner/root/RootEnvInfo.kt` | Manual `Parcelable` with `CREATOR` | ✓ EXISTS + SUBSTANTIVE | 56 lines; all 10 fields read/written symmetrically with `@JvmField CREATOR` |
| `app/src/main/java/com/cleaner/domain/model/RootHealthState.kt` & `RootHealthClassifier.kt` | Pure-Kotlin root health state + classifier | ✓ EXISTS + SUBSTANTIVE | 48 + 204 lines; covers all 6 states and 4 manager types with actionable steps |
| `app/src/main/java/com/cleaner/root/CleanerRootService.kt` | Non-daemon `uid=0` `RootService` with async PFD pipe writer | ✓ EXISTS + SUBSTANTIVE | 226 lines; 2-thread `ExecutorService`, `ConcurrentHashMap` cancel flags, `onDestroy` cleanup |
| `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` | Resilient `RootService` binder & PFD pipe `Flow` reader | ✗ DEFECTIVE | 399 lines; substantive but contains **CR-02** (stale `Shell.getCachedShell()` breaks retry), **CR-03** (unsynchronized `activeService`/`activeConnection` + timeout leak), and **WR-01** (blocking pipe read delays cancellation) |
| `app/src/main/java/com/cleaner/domain/model/FileRecord.kt` & `ScanBenchmarkState.kt` | Wire record model & benchmark UI state | ✓ EXISTS + SUBSTANTIVE | 31 + 76 lines; immutable models with `TARGET_MS = 10_000L` |
| `app/src/main/java/com/cleaner/root/BinaryWireCodec.kt` | Big-endian binary frame encoder/decoder | ✗ DEFECTIVE | 79 lines; contains **CR-01** (raw pipe EOF `-1` returns `null` instead of throwing `IOException`, masking service crashes/rejections as completed scans) |
| `app/src/main/java/com/cleaner/root/DirectFsWalker.kt` | Iterative `Os.lstat()` walker with symlink/mount/hardlink/cancel guards | ✓ EXISTS + SUBSTANTIVE | 192 lines; strictly read-only, injectable `FsOps` |
| `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt` & `DiagnosticsScreen.kt` | Diagnostics + benchmark scan ViewModel & Material You UI | ✓ EXISTS + SUBSTANTIVE | 193 + 541 lines; minor warnings WR-05 (redundant `HealthyCard` branches) and WR-06 (`launchHealthCheck` missing `cancelAndJoin`) |
| `app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt` | JUnit 4 tests for `ROOT-01` | ✓ EXISTS + SUBSTANTIVE | 275 lines, 10 `@Test` methods; not yet executed in CI |
| `app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt` | JUnit 4 tests for `BinaryWireCodec` | ✗ DEFECTIVE | 232 lines, 6 `@Test` methods; `cleanStreamEndAtFrameBoundaryReturnsNull` asserts the CR-01 bug; not yet executed in CI |
| `app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt` | JUnit 4 tests for `DirectFsWalker` | ✓ EXISTS + SUBSTANTIVE | 235 lines, 5 `@Test` methods; not yet executed in CI |

**Artifacts:** 19/22 verified clean (3 defective due to CR-01/CR-02/CR-03)

### Key Link Verification

| From | To | Via | Status | Details |
|------|----|----|--------|---------|
| `CleanerApp` | `MainActivity` -> `DiagnosticsViewModel` | `AppContainer.rootBridgeClient` | ✓ WIRED | `CleanerApp.kt:33` -> `MainActivity.kt:20-25` |
| `DiagnosticsScreen` | `DiagnosticsViewModel` | `collectAsStateWithLifecycle()` + callbacks | ✓ WIRED | `DiagnosticsScreen.kt:42-51` collects `rootHealth` and `scanBenchmark`, wires `retryRootBind`, `runBenchmarkScan`, `cancelBenchmarkScan` |
| `RootBridgeClient` | `CleanerRootService` (health) | `Shell.getShell()` + `RootService.bind()` + `IRootCleanerService` | ✗ BROKEN | Wired at `RootBridgeClient.kt:48-68, 264-338`, but broken on retry after denial (CR-02) and racy on bind timeout (CR-03) |
| `RootBridgeClient` | `CleanerRootService` (streaming) | `ParcelFileDescriptor.createPipe()` + `streamWalk()` + `BinaryWireCodec` | ✗ BROKEN | Wired at `RootBridgeClient.kt:71-124` & `CleanerRootService.kt:68-146`, but raw EOF masks crashes as `Completed` (CR-01) and blocking `readRecord` delays `cancelScan` (WR-01) |
| `CleanerRootService` | `DirectFsWalker` + `BinaryWireCodec` | `walkExecutor` worker writing `AutoCloseOutputStream` | ✓ WIRED | `CleanerRootService.kt:84-86, 112-146` |
| `.github/workflows/build.yml` | `app/build.gradle.kts` | `RELEASE_KEYSTORE_*` env vars + `gradle :app:testDebugUnitTest :app:assembleRelease` | ✓ WIRED | `build.yml:71-102` matches `app/build.gradle.kts:26-40` |

**Wiring:** 4/6 connections verified clean (2 broken by CR-01/CR-02/CR-03)

## Requirements Coverage

Cross-referenced all requirement IDs from `01-01-PLAN.md`, `01-02-PLAN.md`, and `01-03-PLAN.md` against `.planning/REQUIREMENTS.md` (`ROOT-01`, `ROOT-02`, `ROOT-03` — 3/3 accounted for, 0 orphaned):

| Requirement | Plan | Status | Blocking Issue |
|-------------|------|--------|----------------|
| **ROOT-01**: Verified KernelSU/Magisk root status, mount-namespace health, and `libsu` `RootService` binding on launch with actionable diagnostics | `01-02` | ✗ BLOCKED | CR-02 (stale cached non-root `Shell` breaks Retry Root Bind and falsely reports `MountNamespaceMismatch`) and CR-03 (unsynchronized `activeService`/`activeConnection` + post-timeout `ServiceConnection` leak); also requires CI test run and rooted-device verification |
| **ROOT-02**: Full storage scan via persistent `uid=0` `RootService` streaming over a pipe (no per-file `su -c`), completing warm scans in `< 10s` | `01-03` | ✗ BLOCKED | CR-01 (raw pipe EOF `-1` silently reports crashed/rejected scans as `Completed` instead of `Failed`); WR-01 delays prompt cancellation on blocking pipe reads; also requires CI test run and rooted-device `< 10s` benchmark |
| **ROOT-03**: Signed, R8-shrunk, 16 KB ELF-aligned release APKs via GitHub Actions CI with automated `< 10 MB` size gate | `01-01` | ? NEEDS HUMAN | Static workflow/build config verified (minor warnings WR-02, WR-03, WR-04); requires live GitHub Actions push to verify compilation, unit tests, `< 10 MB` gate, `zipalign -P 16`, ELF `PT_LOAD`, and `apksigner` |

**Coverage:** 0/3 requirements fully satisfied (2 blocked by code defects + runtime verification; 1 pending CI execution)

### Decision Coverage

No `01-CONTEXT.md` exists in `.planning/phases/01-root-ipc-backbone-signed-ci-build/` — decision coverage gate skipped cleanly (`honored: null`, `total: null`, `not_honored: []`).

### Test Quality Audit

| Test File | Linked Req | Active | Skipped | Circular | Assertion Level | Verdict |
|-----------|-----------|--------|---------|----------|-----------------|---------|
| `app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt` | `ROOT-01` | 10 | 0 | No | Value + Behavioral | ⚠️ NOT EXECUTED (CI required) |
| `app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt` | `ROOT-02` | 6 | 0 | No | Value + Behavioral | 🛑 BLOCKER (`cleanStreamEndAtFrameBoundaryReturnsNull` codifies CR-01; CI required) |
| `app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt` | `ROOT-02` | 5 | 0 | No | Value + Behavioral | ⚠️ NOT EXECUTED (CI required) |

**Disabled tests on requirements:** 0
**Circular patterns detected:** 0
**Insufficient assertions:** 0 (however, `RootBridgeClient` has no unit tests covering retry/timeout/cancellation behavior, and `BinaryWireCodecTest` asserts the CR-01 raw-EOF behavior)

## Anti-Patterns & Open Review Findings

All 9 findings from `01-REVIEW.md` (currently `open` in `01-REVIEW-DISPOSITION.md`) were verified directly against the codebase; zero `TODO`/`FIXME`/`XXX`/`TBD`/`placeholder` markers or prohibition violations were found.

| File | Line | Pattern / Finding | Severity | Impact |
|------|------|-------------------|----------|--------|
| `app/src/main/java/com/cleaner/root/BinaryWireCodec.kt` | 41-44 | **CR-01:** `if (rawType == -1) return null` | 🛑 Blocker | Premature pipe close / `CleanerRootService` crash or `RejectedExecutionException` silently reports `ScanBenchmarkState.Completed` |
| `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` | 48-52, 340-347 | **CR-02:** `Shell.getCachedShell()` never closed on unbind/retry | 🛑 Blocker | Granting root after initial denial + tapping Retry Root Bind permanently misclassifies healthy device as `MountNamespaceMismatch` |
| `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` | 43-44, 270-300, 331-337 | **CR-03:** Non-`@Volatile` `activeService`/`activeConnection` + unconditional write in `onServiceConnected` | 🛑 Blocker | Data race across Main/IO threads and stale `ServiceConnection` leak after bind timeout |
| `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` | 102-123 | **WR-01:** Blocking `readRecord(input)` with no `invokeOnCompletion` pipe close / `cancelScan` | ⚠️ Warning | Coroutine cancellation does not interrupt blocking `FileInputStream.read()` until 64 KB flushes or walk ends |
| `.github/workflows/build.yml` | 13-14 | **WR-02:** Missing `timeout-minutes` on `build` job | ⚠️ Warning | Hung SDK download or Gradle daemon holds runner up to 6 hours |
| `.github/workflows/build.yml` | 68-98 | **WR-03:** Ephemeral keystore fallback active on `master`/`main` pushes | ⚠️ Warning | Missing secret on main branch could silently sign a release artifact with a throwaway key |
| `app/build.gradle.kts` & `app/proguard-rules.pro` | 104 / 5 | **WR-04:** Unused `libs.libsu.nio` kept by broad `-keep class com.topjohnwu.superuser.**` | ⚠️ Warning | Dead bytecode kept in release APK against `< 10 MB` budget |
| `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt` | 362, 368 | **WR-05:** Dead `else` branches in `HealthyCard` for hardcoded-`true` invariants | ⚠️ Warning | Unreachable UI branches |
| `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt` | 164-174 | **WR-06:** `launchHealthCheck` calls `activeCheckJob?.cancel()` without `cancelAndJoin()` | ⚠️ Warning | Rapid retries can race and overwrite `Checking` with stale `RootHealthState` |

**Anti-patterns / findings:** 9 found (3 blockers, 6 warnings)

## Human Verification Required

After fixing the 3 critical blockers above, the following checks cannot be performed locally on Termux ARM64 and require GitHub Actions CI and a rooted Android device:

### 1. GitHub Actions CI Build, Unit Tests & Binary Gates (`ROOT-03`)
**Test:** Push to GitHub and inspect the `Build Signed Release APK` workflow run.
**Expected:** `platforms;android-37` and `build-tools;35.0.0+` install cleanly; `gradle :app:testDebugUnitTest :app:assembleRelease` passes all 21 JUnit 4 unit tests and builds `app-release.apk`; APK size is `< 10,485,760` bytes; `zipalign -c -P 16 -v 4` and ELF `PT_LOAD >= 0x4000` checks pass; `apksigner verify --print-certs` exits 0.
**Why human:** Termux ARM64 has no local Android SDK or Gradle runtime.

### 2. Rooted-Device KernelSU / Magisk Diagnostics & Retry Recovery (`ROOT-01`)
**Test:** Install the CI-built `app-release.apk` on a KernelSU/Magisk rooted device. Test: (a) initial launch with root denied -> verify `RootDenied` card and remediation steps; (b) grant root in KernelSU/Magisk and tap **Retry Root Bind** -> verify transition to `Healthy` (`uid=0`, matching mount namespace, `/data/media/0` and `/data/data` readable, `CleanerRootService` bound); (c) revoke root or isolate namespace -> verify distinct `RootDenied` vs `MountNamespaceMismatch` diagnostics.
**Why human:** Live KernelSU/Magisk `su --mount-master`, `/proc/1/ns/mnt` vs `/proc/self/ns/mnt`, and `libsu` `RootService` Binder IPC cannot be simulated in Termux.

### 3. Rooted-Device Streaming Scan `< 10s` Benchmark & Prompt Cancellation (`ROOT-02`)
**Test:** With `Healthy` root status, tap **Run Benchmark Scan** twice (cold + warm) over `/data/media/0` and `/data/data`, observing elapsed time, counts, allocated storage, and UI responsiveness. Start a third scan and tap **Cancel Scan** mid-flight.
**Expected:** Warm scan finishes in `< 10,000 ms` displaying `< 10s TARGET MET`, UI remains smooth without jank, and **Cancel Scan** stops traversal promptly and transitions to `CANCELLED` without leaking FDs or crashing `:root:0`.
**Why human:** Live storage I/O latency, 64 KB PFD pipe throughput, and interactive cancellation responsiveness require a real rooted device.

## Gaps Summary

### Critical Gaps (Block Progress)

1. **CR-01: Raw pipe EOF silently reported as completed scan**
   - Missing: Explicit distinction between `RecordType.EOF` sentinel and raw pipe EOF (`-1`) in `BinaryWireCodec.readRecord()`.
   - Impact: A crashed, OOM-killed, or executor-rejected `CleanerRootService` scan silently reports `ScanBenchmarkState.Completed` (`< 10s TARGET MET`) with 0 or partial files instead of `Failed`.
   - Fix: Throw `IOException`/`EOFException` on `rawType == -1` in `BinaryWireCodec.readRecord()` and update `BinaryWireCodecTest` accordingly.

2. **CR-02: Stale cached non-root `Shell` breaks Retry Root Bind**
   - Missing: Eviction of `libsu`'s cached `MAIN_SHELL` via `Shell.getCachedShell()?.close()` in `RootBridgeClient.unbindInternal()` and before retrying after `!defaultShell.isRoot`.
   - Impact: Granting root after an initial denial and tapping **Retry Root Bind** permanently misclassifies a healthy device as `MountNamespaceMismatch` until the app is force-stopped.
   - Fix: Close `Shell.getCachedShell()` during `unbindInternal()` / retry so `Shell.getShell()` genuinely retries `su --mount-master`.

3. **CR-03: Thread-safety race and post-timeout leak on `activeService` / `activeConnection`**
   - Missing: `@Volatile` (or synchronized state holder) on `activeService`/`activeConnection` and an early `if (!cont.isActive)` guard in `onServiceConnected`.
   - Impact: Concurrent Main/IO thread visibility race and leaked `ServiceConnection` if `onServiceConnected` fires right after `withTimeout(6_000L)` expires.
   - Fix: Mark `activeService` and `activeConnection` `@Volatile` and immediately unbind + return in `onServiceConnected` when `!cont.isActive`.

### Non-Critical Gaps (Recommended in Same Fix Plan)

1. **WR-01 (Prompt scan cancellation):** Register `currentCoroutineContext()[Job]?.invokeOnCompletion` in `RootBridgeClient.streamWalk()` to invoke `cancelScan(scanId)` and close `readFd` immediately on cancellation.
2. **WR-02 / WR-03 / WR-04 (CI & APK hygiene):** Add `timeout-minutes: 20` to `.github/workflows/build.yml`, fail on missing signing secrets on `master`/`main` pushes (keeping ephemeral fallback for PRs), and remove unused `libsu-nio`.
3. **WR-05 / WR-06 (Diagnostics UI/VM polish):** Use `cancelAndJoin()` in `DiagnosticsViewModel.launchHealthCheck()` and remove unreachable `else` branches in `HealthyCard`.

## Recommended Fix Plans

### 01-04-PLAN.md: Close Phase 1 Root IPC, Wire-EOF & CI Hardening Gaps

**Objective:** Fix CR-01, CR-02, CR-03 (plus WR-01..WR-06) so Phase 1 root retry recovery, bind timeout safety, crash-safe pipe EOF detection, prompt scan cancellation, and CI signing/timeout hygiene are solid before pushing for CI and rooted-device verification.

**Tasks:**
1. Fix `BinaryWireCodec.readRecord()` to throw `IOException` on raw `-1` EOF (CR-01) and update `BinaryWireCodecTest`.
2. Fix `RootBridgeClient` to evict `Shell.getCachedShell()?.close()` on unbind/retry (CR-02), synchronize `activeService`/`activeConnection` with `!cont.isActive` timeout guard (CR-03), and add `invokeOnCompletion` pipe-unblock cancellation (WR-01); apply `cancelAndJoin()` in `DiagnosticsViewModel.launchHealthCheck()` (WR-06) and clean up `HealthyCard` (WR-05).
3. Harden `.github/workflows/build.yml` (`timeout-minutes`, strict secret enforcement on `master`/`main` pushes) and remove unused `libsu-nio` (WR-02, WR-03, WR-04), then re-run verification.

**Estimated scope:** Small

## Verification Metadata

**Verification approach:** Goal-backward (derived from phase goal + ROADMAP success criteria + PLAN must_haves + 01-REVIEW.md)
**Must-haves source:** `01-01-PLAN.md`, `01-02-PLAN.md`, `01-03-PLAN.md` frontmatter + ROADMAP Phase 1 Success Criteria
**Automated checks:** Static codebase, prohibition, anti-pattern, and fingerprint checks completed (3 blockers, 6 warnings confirmed; Gradle/CI tests not runnable on Termux ARM64)
**Human checks required:** 3 (GitHub Actions CI build/tests/gates, rooted-device `ROOT-01` diagnostics, rooted-device `ROOT-02` `< 10s` scan & cancel)

---
*Verified: 2026-12-18T15:03:00Z*
*Verifier: Claude (gsd-verifier)*
