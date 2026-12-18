---
phase: 01-root-ipc-backbone-signed-ci-build
reviewed: 2026-12-18T21:54:41+07:00
depth: standard
files_reviewed: 28
files_reviewed_list:
  - .github/workflows/build.yml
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
findings:
  critical: 3
  warning: 6
  info: 0
  total: 9
  necessity: 1
status: issues_found
---

# Phase 01: Code Review Report

**Reviewed:** 2026-12-18
**Depth:** standard
**Files Reviewed:** 28
**Status:** issues_found

## Summary

Standard-depth adversarial review of Phase 01 (Root IPC backbone, PFD pipe streaming walker, diagnostics UI, and signed CI build) identified **3 BLOCKER** defects and **6 WARNING** issues (including 1 necessity finding).

The three blockers affect core reliability of the root IPC and streaming pipeline:
1. `BinaryWireCodec.readRecord()` treats a raw pipe EOF (`-1`) identically to an explicit `RecordType.EOF` sentinel, causing a crashed, killed, or rejected `CleanerRootService` scan to be silently reported as `ScanBenchmarkState.Completed` with 0 or partial files.
2. `RootBridgeClient` never evicts `libsu`'s cached main `Shell` on unbind or retry, so granting root after an initial denial causes "Retry Root Bind" to reuse the stale non-root shell and permanently misclassify the device as `MountNamespaceMismatch`.
3. `RootBridgeClient.activeService` and `activeConnection` are mutated on the main thread inside `ServiceConnection` callbacks without synchronization and can overwrite cleared state after a bind timeout, leaking a stale service binding.

No tests or builds were executed during this static review; all findings are derived from source inspection.

## Critical Issues (BLOCKER)

### CR-01: Premature pipe closure or RootService crash silently reported as completed scan

**Classification:** BLOCKER
**File:** `app/src/main/java/com/cleaner/root/BinaryWireCodec.kt:40-49` (also `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:108-112`, `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt:108-117`)
**Issue:** `BinaryWireCodec.readRecord()` returns `null` for both a valid `RecordType.EOF` sentinel (`rawType == 0`, line 47) and a raw stream EOF (`rawType == -1`, line 42). If `CleanerRootService` crashes (`SIGKILL` / OOM), throws an uncaught `RuntimeException` inside `runWalkWorker()`, or rejects the task via `RejectedExecutionException` (which closes `writePipe` with 0 bytes at `CleanerRootService.kt:87-91`), the kernel closes the pipe without emitting `RecordType.EOF`. `RootBridgeClient.streamWalk()` exits its read loop on `null`, and `DiagnosticsViewModel.runBenchmarkScan()` transitions to `ScanBenchmarkState.Completed` (even reporting `< 10s TARGET MET` with 0 or partial records) instead of `Failed`.
**Fix:** Throw `IOException` (or `EOFException`) when `rawType == -1` in `BinaryWireCodec.readRecord()` so only an explicit `RecordType.EOF` sentinel terminates a stream cleanly. Update `BinaryWireCodecTest.cleanStreamEndAtFrameBoundaryReturnsNull` to assert that a stream ending without `RecordType.EOF` throws `IOException`.

### CR-02: Stale cached non-root `Shell` breaks Retry Root Bind and misclassifies granted root as `MountNamespaceMismatch`

**Classification:** BLOCKER
**File:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:48-52` (also `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:340-347`)
**Issue:** `checkRootHealth()` calls `Shell.getShell()`, which in `libsu` returns the globally cached `MAIN_SHELL` singleton whenever it is alive — even if that cached shell is a non-root `sh` fallback created when root was initially denied. `unbindInternal()` unbinds `RootService` but never closes `Shell.getCachedShell()`. If the user launches the app before granting root, grants root in KernelSU/Magisk, and taps **Retry Root Bind**, `Shell.getShell()` returns the cached non-root shell (`isRoot == false`) without retrying `su --mount-master`. Execution then enters `probeMountMasterFallback()`, which constructs a fresh `Shell` (succeeding with `isRoot == true`) and permanently misclassifies a healthy device as `MountNamespaceMismatch` (`FLAG_MOUNT_MASTER rejected`) until the app process is restarted.
**Fix:** Close and evict the cached shell via `Shell.getCachedShell()?.close()` inside `unbindInternal()` (and when `!defaultShell.isRoot` prior to retrying) so subsequent `Shell.getShell()` calls genuinely re-attempt `su --mount-master`.

### CR-03: Data race and timeout leak on `activeService` and `activeConnection` in `RootBridgeClient`

**Classification:** BLOCKER
**File:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:43-44, 270-300, 331-337`
**Issue:** `activeService` and `activeConnection` are plain non-volatile fields mutated on the Main thread inside `ServiceConnection` callbacks (`onServiceConnected`, `onServiceDisconnected`, `onBindingDied`) outside `bindMutex`, while read and cleared on `Dispatchers.IO` inside `bindMutex`. Furthermore, if `withTimeout(BIND_TIMEOUT_MS)` expires or the coroutine is cancelled just before `onServiceConnected` executes, `onServiceConnected` still assigns `activeService = stub` and `activeConnection = this` even when `cont.isActive` is `false` (lines 272-276), overwriting the `null` cleared in the timeout handler and leaking an unbound or stale `ServiceConnection`.
**Fix:** Mark `activeService` and `activeConnection` `@Volatile` (or synchronize via a single atomic holder), and check `if (!cont.isActive)` at the start of `onServiceConnected` — if inactive, immediately call `unbindConnectionNonSuspend(this)` and return without mutating `activeService` or `activeConnection`.

## Warnings

### WR-01: Blocking pipe read prevents prompt scan cancellation and delays `cancelScan(scanId)`

**Classification:** WARNING
**File:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:102-123`
**Issue:** `streamWalk()` calls blocking `BinaryWireCodec.readRecord(input)` on `Dispatchers.IO`. Coroutine cancellation (`activeScanJob?.cancel()`) does not interrupt a blocking `FileInputStream.read()`. When `CleanerRootService` is traversing excluded directories, waiting on slow I/O, or buffering fewer than 64 KB in `BufferedOutputStream`, `readRecord(input)` stays blocked, `ensureActive()` is never reached, and `service.cancelScan(scanId)` is never invoked until 64 KB of records flush or the walk finishes.
**Fix:** Register a `Job` cancellation callback (`currentCoroutineContext()[Job]?.invokeOnCompletion`) that immediately invokes `service.cancelScan(scanId)` (on a background thread) and closes `readFd` when cancelled, unblocking `input.read()` immediately.

### WR-02: CI `build` job lacks `timeout-minutes`

**Classification:** WARNING
**File:** `.github/workflows/build.yml:13-14`
**Issue:** The `build` job specifies `runs-on: ubuntu-latest` without a job-level `timeout-minutes:`. A hung `sdkmanager` download, Gradle daemon, or unit test holds the GitHub Actions runner until the 6-hour default timeout.
**Fix:** Add `timeout-minutes: 20` (or `30`) to the `build` job.

### WR-03: Silent ephemeral keystore fallback on `master`/`main` pushes

**Classification:** WARNING
**File:** `.github/workflows/build.yml:68-98`
**Issue:** If any of the four `ANDROID_KEYSTORE_*` secrets is missing or empty, the workflow logs a warning, generates a 1-day ephemeral keystore, signs `app-release.apk`, passes `apksigner verify`, and uploads the `app-release-apk` artifact with a green build status — even on `push` to `master`/`main`. A misconfigured secret can silently produce an APK signed with a throwaway key that cannot upgrade existing installs.
**Fix:** Restrict ephemeral keystore generation to `pull_request` (or an explicit `workflow_dispatch` input) and fail the workflow on `push` to `master`/`main` when release signing secrets are absent.

### WR-04: Unused `libsu-nio` dependency kept in release APK by broad ProGuard rule

**Classification:** WARNING
**File:** `app/build.gradle.kts:104`, `app/proguard-rules.pro:5`
**Issue:** `libs.libsu.nio` is declared in `app/build.gradle.kts` and `gradle/libs.versions.toml`, but no source file uses `com.topjohnwu.superuser.nio.*` (filesystem traversal uses `Os.lstat()` and PFD pipes directly). Because `app/proguard-rules.pro:5` keeps all of `com.topjohnwu.superuser.**`, R8 cannot strip the unused `libsu-nio` classes, adding dead bytecode against the `< 10 MB` APK size budget.
**Fix:** Remove `implementation(libs.libsu.nio)` (and its version-catalog entry) until `FileSystemManager` is actually used, and narrow the ProGuard keep rule to the specific `libsu` IPC/service classes required by reflection.

### WR-05: Impossible-state guard — `HealthyCard` branches on invariants hardcoded `true` in `RootHealthState.Healthy`

**Classification:** WARNING
**File:** `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt:362, 368`
**Category:** necessity
**Issue:** `HealthyCard` checks `if (state.mountNsMatched && state.mountMasterActive) ... else "Degraded"` and `if (state.serviceBound) ... else "Unbound"`, but the sole construction site of `RootHealthState.Healthy` (`app/src/main/java/com/cleaner/domain/RootHealthClassifier.kt:139-147`) hardcodes `mountNsMatched = true`, `mountMasterActive = true`, and `serviceBound = true` after returning `MountNamespaceMismatch` on line 123 whenever mount conditions fail. The `"Degraded"` and `"Unbound"` branches cannot occur.
**Fix:** Remove the redundant boolean properties from `RootHealthState.Healthy` (or render the invariant labels directly in `HealthyCard`) and document the invariant on the state type.

### WR-06: `launchHealthCheck` cancels prior check job without joining, risking stale state overwrite

**Classification:** WARNING
**File:** `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt:164-174`
**Issue:** `launchHealthCheck()` calls `activeCheckJob?.cancel()` without awaiting completion. If a previous health check is returning from `rootBridgeClient.checkRootHealth()` as `retryRootBind()` starts, the cancelled job can write its stale `RootHealthState` to `_rootHealth.value` after the new job sets `RootHealthState.Checking`.
**Fix:** Capture `val previousJob = activeCheckJob` and call `previousJob?.cancelAndJoin()` inside the newly launched coroutine before setting `_rootHealth.value = RootHealthState.Checking`, matching `runBenchmarkScan()`.

---

_Reviewed: 2026-12-18_
_Reviewer: Claude (gsd-code-reviewer)_
_Depth: standard_
