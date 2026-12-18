---
phase: 01-root-ipc-backbone-signed-ci-build
iteration: 1
fixed_date: 2026-12-18
fix_scope: critical_warning
findings_total: 10
findings_fixed: 10
findings_skipped: 0
status: all_fixed
---

# Phase 01: Code Review Fix Report (Iteration 1)

**Fixed:** 2026-12-18
**Scope:** `critical_warning` (3 BLOCKER + 6 WARNING + 1 additional CI YAML blocker)
**Fixed:** 10 / 10
**Skipped:** 0

## Summary

All 3 critical blockers, 6 warnings from `01-REVIEW.md`, and the additional `.github/workflows/build.yml` YAML indentation blocker were fixed and committed atomically (10 commits on `master`: `967f8ac`..`9ae36b4`).

## Verification Boundary (Termux ARM64)

- **Verified locally (static & shell checks):**
  - Tier 1 inspection of every edited file and full `git diff` prior to each commit.
  - Cross-file `grep` check confirming no dangling references to removed `RootHealthState.Healthy` fields, `libsu-nio`, or old test names.
  - Python `ast.parse()` verification of the extracted 16 KB ELF alignment script after stripping the 10-space YAML `run: |` block prefix.
  - `bash -n` syntax validation of all 5 `run: |` shell blocks in `.github/workflows/build.yml` and block-scalar indentation verification across the workflow file.
- **Not verified locally (requires GitHub Actions CI & rooted Android device):**
  - Kotlin/AIDL compilation (`:app:compileDebugKotlin`, `:app:assembleRelease`), R8 full-mode shrinking with narrowed `libsu` ProGuard rules, and JUnit execution (`:app:testDebugUnitTest`) — no local Android SDK or Gradle runtime on Termux ARM64.
  - GitHub Actions workflow YAML parsing by the GitHub runner and live runtime behavior of `RootBridgeClient` / `CleanerRootService` on KernelSU / Magisk.

## Fixes Applied

### CR-01: Premature pipe closure or RootService crash silently reported as completed scan
- **Status:** Fixed
- **Commit:** `967f8ac`
- **Files:**
  - `app/src/main/java/com/cleaner/root/BinaryWireCodec.kt`
  - `app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt`
- **Change:** Changed `BinaryWireCodec.readRecord()` to throw `EOFException("Unexpected end of stream before RecordType.EOF sentinel")` when `input.read()` returns `-1`, reserving `null` strictly for an explicit `RecordType.EOF` sentinel. Replaced `cleanStreamEndAtFrameBoundaryReturnsNull` with `prematureStreamEndWithoutEofSentinelThrowsIoException` covering both an empty stream and a stream closing after a record without `RecordType.EOF`.
- **Verification:** Tier 1 diff inspection (Kotlin/JUnit execution deferred to CI).

### CR-02: Stale cached non-root `Shell` breaks Retry Root Bind
- **Status:** Fixed
- **Commit:** `fdd3539`
- **Files:**
  - `app/src/main/java/com/cleaner/root/RootBridgeClient.kt`
- **Change:** Added `evictCachedShell()` closing `Shell.getCachedShell()` with `IOException` logging; invoked it inside `unbindInternal()` and whenever `Shell.getCachedShell()?.isRoot == false` before `Shell.getShell()` in `checkRootHealth()` and `ensureBoundService()`.
- **Verification:** Tier 1 diff inspection (Kotlin compilation and runtime root-retry testing deferred to CI/device).

### CR-03: Data race and timeout leak on `activeService` and `activeConnection`
- **Status:** Fixed
- **Commit:** `d7e8d17`
- **Files:**
  - `app/src/main/java/com/cleaner/root/RootBridgeClient.kt`
- **Change:** Annotated `activeService` and `activeConnection` with `@Volatile` and guarded bind settlement in `bindServiceWithTimeout()` with an `AtomicBoolean`. Late `onServiceConnected` callbacks arriving after timeout/cancellation now immediately call `unbindConnectionNonSuspend(this)` and return without mutating `activeService` or `activeConnection`. Cancellation/timeout cleanup only clears shared fields if `activeConnection === conn` / `pendingConnection`.
- **Verification:** Tier 1 diff inspection (Kotlin compilation deferred to CI).

### WR-01: Blocking pipe read prevents prompt scan cancellation
- **Status:** Fixed
- **Commit:** `41c6e53`
- **Files:**
  - `app/src/main/java/com/cleaner/root/RootBridgeClient.kt`
- **Change:** Wrapped the pipe read loop in `streamWalk()` with a `coroutineScope` hosting an undispatched `cancelWatcher` on `Dispatchers.IO` that awaits cancellation and, when the scan has not finished cleanly, closes `readFd` first (unblocking `DataInputStream.read()`) and invokes `service.cancelScan(scanId)` once via `AtomicBoolean`. Converted `IOException` caused by cancellation-triggered `readFd` closure back to `CancellationException` via `currentCoroutineContext().ensureActive()`.
- **Verification:** Tier 1 diff inspection (Kotlin compilation and runtime cancellation latency testing deferred to CI/device).

### CI-01 (Additional Blocker): Unindented inline Python snippet in `build.yml` `run: |` block
- **Status:** Fixed
- **Commit:** `0f0b3bc`
- **Files:**
  - `.github/workflows/build.yml`
- **Change:** Indented the inline `python3 -c '...'` ELF 16 KB `PT_LOAD` alignment script and its closing quote to column 10 (matching the `run: |` block scalar indentation), so YAML strips the 10-space block prefix cleanly to column-0 Python without a YAML syntax error.
- **Verification:** Local Python block-scalar indentation validator + `ast.parse()` on the stripped snippet + `bash -n`.

### WR-02: CI `build` job lacks `timeout-minutes`
- **Status:** Fixed
- **Commit:** `0fea501`
- **Files:**
  - `.github/workflows/build.yml`
- **Change:** Added `timeout-minutes: 30` to the `build` job.
- **Verification:** Tier 1 diff inspection.

### WR-03: Silent ephemeral keystore fallback on `master`/`main` pushes
- **Status:** Fixed
- **Commit:** `4595198`
- **Files:**
  - `.github/workflows/build.yml`
- **Change:** Added `workflow_dispatch.inputs.allow_ephemeral_keystore` (boolean, default `false`) and restricted ephemeral keystore generation to `GITHUB_EVENT_NAME == "pull_request"` or `workflow_dispatch` with `allow_ephemeral_keystore == "true"`. Missing release signing secrets on `push` to `master`/`main` now emit a GitHub Actions `::error::` annotation and exit 1.
- **Verification:** Tier 1 diff inspection + `bash -n` on all `run: |` blocks.

### WR-04: Unused `libsu-nio` dependency kept in release APK by broad ProGuard rule
- **Status:** Fixed
- **Commit:** `545eea3`
- **Files:**
  - `app/build.gradle.kts`
  - `gradle/libs.versions.toml`
  - `app/proguard-rules.pro`
- **Change:** Removed `implementation(libs.libsu.nio)` and the `libsu-nio` version-catalog entry. Narrowed `-keep class com.topjohnwu.superuser.** { *; }` to `-keep class com.topjohnwu.superuser.ipc.** { *; }` and `-keep class com.topjohnwu.superuser.internal.** { *; }`.
- **Verification:** Tier 1 diff inspection + repo-wide `grep` confirming zero `libsu.nio` references (R8 release build and runtime `RootService.bind()` verification deferred to CI/device).

### WR-05: Impossible-state guard in `HealthyCard` on hardcoded `true` invariants
- **Status:** Fixed
- **Commit:** `888d1b4`
- **Files:**
  - `app/src/main/java/com/cleaner/domain/model/RootHealthState.kt`
  - `app/src/main/java/com/cleaner/domain/RootHealthClassifier.kt`
  - `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt`
  - `app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt`
- **Change:** Removed the redundant `mountNsMatched`, `mountMasterActive`, and `serviceBound` properties from `RootHealthState.Healthy`, documented the construction invariant in KDoc on `RootHealthState.Healthy`, rendered the invariant labels directly in `HealthyCard`, and updated `RootHealthClassifierTest`.
- **Verification:** Tier 1 diff inspection + repo-wide `grep` confirming no remaining references to those properties (Kotlin compilation/tests deferred to CI).

### WR-06: `launchHealthCheck` cancels prior check job without joining
- **Status:** Fixed
- **Commit:** `9ae36b4`
- **Files:**
  - `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt`
- **Change:** Captured `val previousJob = activeCheckJob` and awaited `previousJob?.cancelAndJoin()` inside the new coroutine before setting `_rootHealth.value = RootHealthState.Checking`, matching `runBenchmarkScan()`.
- **Verification:** Tier 1 diff inspection (Kotlin compilation deferred to CI).
