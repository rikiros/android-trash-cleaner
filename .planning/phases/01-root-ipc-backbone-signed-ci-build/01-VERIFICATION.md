---
phase: 01-root-ipc-backbone-signed-ci-build
verified: 2026-12-19T05:04:02Z
status: gaps_found
score: 8/9 must-haves verified
re_verification:
  previous_status: gaps_found
  previous_score: 3/9
  previous_verified: 2026-12-18T15:03:00Z
  gaps_closed:
    - "BinaryWireCodec and RootBridgeClient.streamWalk() distinguish explicit EOF completion from premature pipe closure or RootService crash (967f8ac)"
    - "RootBridgeClient evicts stale cached libsu Shell on unbind and non-root retry (fdd3539)"
    - "RootBridgeClient unblocks pipe read and sends cancelScan immediately on cancellation (41c6e53)"
    - "All 4 previously behavior-unverified CI and rooted-device runtime truths verified via UAT (01-UAT.md, 8/8 passed)"
  gaps_remaining:
    - "RootBridgeClient bind/cancellation TOCTOU race and unhealthy service caching (CR-01, CR-02 in 01-REVIEW.md)"
  regressions:
    - "Commit d7e8d17 introduced a TOCTOU race in bindServiceWithTimeout() between onServiceConnected settled.compareAndSet(false, true) and activeService/activeConnection assignment"
behavior_unverified: 0
behavior_unverified_items: []
gaps:
  - truth: "RootBridgeClient guards RootService.bind() with Mutex and 6s timeout, calls RootService.unbind() on timeout/cancellation, distinguishes root denial from mount-master rejection, and recovers cleanly on Retry Root Bind"
    status: failed
    reason: "CR-01 (in-contract regression/defect on modified RootBridgeClient.kt): checkRootHealth() leaves an unhealthy or non-uid=0 CleanerRootService cached in activeService when RootHealthClassifier returns RootDenied or MountNamespaceMismatch, and ensureBoundService() only checks existing.ping() without validating uid == 0 or mount-namespace health before streamWalk(). CR-02 (regression introduced in d7e8d17): bindServiceWithTimeout() sets settled=true in onServiceConnected before assigning activeService/activeConnection, creating a TOCTOU window where caller cancellation or timeout skips unbindConnectionNonSuspend(conn) and leaves a leaked ServiceConnection and stale activeService."
    artifacts:
      - path: "app/src/main/java/com/cleaner/root/RootBridgeClient.kt"
        issue: "Unhealthy service remains cached after checkRootHealth() and ensureBoundService() skips health verification (lines 70-78, 176-207); TOCTOU race between onServiceConnected and invokeOnCancellation/timeout leaks ServiceConnection and leaves stale activeService (lines 318-328, 354-362, 390-399)"
    missing:
      - "Call unbindInternal() in checkRootHealth() whenever classified state is RootDenied (and MountNamespaceMismatch if degraded-bound inspection is not required), track verifiedHealthy alongside activeService, and verify environment health in ensureBoundService() before returning a stub for streamWalk()"
      - "Stop mutating activeService/activeConnection inside onServiceConnected; resume with cancellation cleanup (cont.resume(stub) { unbindConnectionNonSuspend(this) }) and assign activeService/activeConnection only after withTimeout returns normally under bindMutex"
advisory: []
decision_coverage:
  honored: null
  total: null
  not_honored: []
---

# Phase 1: Root IPC Backbone & Signed CI Build Verification Report (Re-Verification)

**Phase Goal:** Maintainer builds a signed, `< 10 MB`, 16 KB-aligned release APK via CI and user launches it on a rooted device to verify KernelSU/Magisk root health and run a sub-10s streaming root scan.
**Verified:** 2026-12-19T05:04:02Z (HEAD `123986a`)
**Previous Verification:** 2026-12-18T15:03:00Z (`gaps_found`, 3/9)
**Status:** gaps_found

> **Re-Verification Summary:** Since the prior pass (`2026-12-18T15:03:00Z`), commits `967f8ac`..`123986a` closed round-1 CR-01 (`BinaryWireCodec` raw EOF), round-1 CR-02 (`Shell.getCachedShell()?.close()`), round-1 WR-01..WR-06, the `LintVital` manifest `<service>` issue (`b7bad58`), and `compileSdk 37.1` (`c7d525d`). All 8 CI and rooted-device UAT checks passed (`01-UAT.md`, commit `59fb9f3`), and all 6 security threats were verified closed (`01-SECURITY.md`, commit `5019bde`). However, two in-contract BLOCKER defects remain open in `RootBridgeClient.kt` (a file modified since the prior verification pass): **CR-01** (unhealthy/non-`uid=0` service remains cached and reused by `streamWalk()` without health re-verification) and **CR-02** (TOCTOU race introduced by `d7e8d17` between `onServiceConnected` and `invokeOnCancellation` leaking a bound `ServiceConnection` and leaving stale `activeService`).

## Goal Achievement

### Observable Truths

| # | Truth | Status | Evidence |
|---|-------|--------|----------|
| 1 | Gradle project uses AGP 9.5.3 built-in Kotlin (no `org.jetbrains.kotlin.android`), Kotlin 2.5.0 compose plugin, Compose BOM 2026.12.00, JitPack-scoped `libsu 6.0.0`, `compileSdk 37.1` / `targetSdk 36` / `minSdk 29`, `arm64-v8a`, `useLegacyPackaging = false`, R8 full mode with keep rules, and zero prohibited dependencies or `INTERNET` permission | ✓ VERIFIED | Regression-checked `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`. Unused `libsu-nio` removed (`545eea3`), ProGuard narrowed + `IRootCleanerService` kept (`b7bad58`), prohibition grep returned `NONE`. |
| 2 | GitHub Actions workflow builds a signed, R8-shrunk, `< 10 MB`, 16 KB ZIP/ELF-aligned release APK and runs `:app:testDebugUnitTest` (Roadmap SC-1 / `ROOT-03`) | ✓ VERIFIED | `.github/workflows/build.yml` hardened (`timeout-minutes: 30`, `platforms;android-37.1`, strict secret enforcement on `master`/`main`, Python indentation fixed). Executed and passed in CI per `01-UAT.md` Tests #2 and #6. (Non-blocking warnings WR-02, WR-03 tracked below.) |
| 3 | Launching `MainActivity` renders a minimal Material You edge-to-edge Compose shell with dynamic color on Android 12+ and static tonal fallback on API 29-30 | ✓ VERIFIED | Regression-checked `MainActivity.kt` and `Theme.kt`; verified on device in `01-UAT.md` Test #1. |
| 4 | `CleanerRootService` is non-exported / non-daemon (no `CATEGORY_DAEMON_MODE`, no manifest `<service>` registration), hosts `IRootCleanerService.Stub`, and probes mount namespaces and storage roots via `Os` APIs | ✓ VERIFIED | `AndroidManifest.xml:20-22` cleanly omits `<service>` (`b7bad58`, resolving LintVital since `libsu` `RootService` extends `ContextWrapper` and binds via `uid=0` `app_process`); `CleanerRootService.kt:22-210` verified; UAT Test #3 passed; `01-SECURITY.md` T-01-03 closed. |
| 5 | `RootBridgeClient` guards `RootService.bind()` with `Mutex` + 6s timeout + `RootService.unbind()`, distinguishes root denial from mount-master rejection, and recovers cleanly on Retry Root Bind and `DeadObjectException` (Roadmap SC-2, SC-3 / `ROOT-01`) | ✗ FAILED | **BLOCKER (CR-01 & CR-02):** Prior stale-shell bug fixed (`fdd3539`), but `RootBridgeClient.kt` (modified in `fdd3539`, `d7e8d17`, `41c6e53`) has two blocking defects: (1) **CR-01** (`lines 70-78, 176-207`): `checkRootHealth()` does not unbind when `RootHealthClassifier` returns `RootDenied` (`uid != 0`) or `MountNamespaceMismatch`, and `ensureBoundService()` only calls `existing.ping()` without validating `uid == 0` or namespace health before `streamWalk()`; (2) **CR-02** (`lines 318-328, 354-362, 390-399`): `onServiceConnected` calls `settled.compareAndSet(false, true)` before assigning `activeService`/`activeConnection`, creating a TOCTOU window where cancellation/timeout skips `unbindConnectionNonSuspend(conn)` and leaves a leaked `ServiceConnection` and stale `activeService`. |
| 6 | `RootHealthClassifier` maps all 6 `RootHealthState` outcomes with actionable KernelSU/Magisk/APatch remediation and `DiagnosticsScreen` renders live status + Retry Root Bind via `collectAsStateWithLifecycle()` (Roadmap SC-2, SC-3 / `ROOT-01`) | ✓ VERIFIED | Magisk-before-KSU detection fixed (`2acaec5`), redundant `HealthyCard` branches removed (`888d1b4`), `launchHealthCheck` uses `cancelAndJoin()` (`9ae36b4`), and 10/10 `RootHealthClassifierTest` cases + on-device diagnostics verified in `01-UAT.md` Tests #4 and #5. (Non-blocking warning WR-04 noted below.) |
| 7 | `BinaryWireCodec` encodes/decodes `FILE`/`DIR`/`SYMLINK`/`ERROR`/`EOF` frames with UTF-8 paths, rejects malformed/oversized lengths and truncation, and distinguishes clean `EOF` from abnormal pipe closure (`ROOT-02`) | ✓ VERIFIED | **Previously FAILED, now CLOSED (`967f8ac`):** `BinaryWireCodec.kt:41-44` throws `EOFException("Unexpected end of stream before RecordType.EOF sentinel")` on `rawType == -1`, reserving `null` strictly for explicit `RecordType.EOF`. `BinaryWireCodecTest.kt:108-145` asserts `IOException` on empty and EOF-less streams; passed in CI (`01-UAT.md` Test #6). |
| 8 | `DirectFsWalker` traverses iteratively with `ArrayDeque`, uses `Os.lstat()` (`NOFOLLOW_LINKS`), enforces `st_dev == rootDevId`, computes `st_blocks * 512L`, deduplicates hardlinks by `(devId, inode)`, and performs zero deletes or `su -c` spawns (`ROOT-02`) | ✓ VERIFIED | Unchanged since prior static audit; 5/5 `DirectFsWalkerTest` cases passed in CI (`01-UAT.md` Test #6); `01-SECURITY.md` T-01-05 closed. |
| 9 | Async `uid=0` PFD pipe streaming over `/data/media/0` and `/data/data` completes warm scans in `< 10s` with prompt cancellation, single-active-scan serialization, ~150 ms UI throttling, and zero `FileRecord` list retention (Roadmap SC-4 / `ROOT-02`) | ✓ VERIFIED | Prompt cancellation fixed in `41c6e53` (`cancelWatcher` closes `readFd` first and invokes `cancelScan(scanId)` once). Streaming, prompt cancellation, and `< 10s` warm scan verified on rooted device in `01-UAT.md` Tests #7 and #8. |

**Score:** 8/9 truths verified (1 failed, 0 behavior-unverified)

### Required Artifacts

| Artifact | Expected | Status | Details |
|----------|----------|--------|---------|
| `gradle/libs.versions.toml` | Locked version catalog (AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00, libsu 6.0.0) | ✓ VERIFIED | Unused `libsu-nio` removed (`545eea3`) |
| `settings.gradle.kts` | JitPack scoped to `com.github.topjohnwu.libsu` | ✓ VERIFIED | Unchanged; `01-SECURITY.md` T-01-02 closed |
| `build.gradle.kts` & `gradle.properties` | AGP 9 built-in Kotlin, R8 full mode, caches | ✓ VERIFIED | Verified in CI release build (`01-UAT.md` Test #1) |
| `app/build.gradle.kts` | `compileSdk 37.1`, `targetSdk 36`, `minSdk 29`, `arm64-v8a`, `aidl`, `compose`, R8, signingConfig | ✓ VERIFIED | Bumped to `37.1` (`c7d525d`); `libsu-nio` removed (`545eea3`) |
| `app/proguard-rules.pro` | R8 keep rules for `RootService`, `libsu`, `IRootCleanerService`, `RootEnvInfo` | ✓ VERIFIED | Narrowed `libsu` keeps (`545eea3`), added `IRootCleanerService` interface keep (`b7bad58`); minor info IN-01 |
| `.github/workflows/build.yml` | Signed release CI with tests, `< 10 MB` gate, 16 KB ZIP/ELF gates, `apksigner` | ✓ VERIFIED | Passed CI (`01-UAT.md` Test #2); non-blocking warnings WR-02, WR-03 |
| `app/src/main/AndroidManifest.xml` | Offline manifest, exported `MainActivity`, no `<service>` for `RootService` | ✓ VERIFIED | Fixed in `b7bad58`; no `INTERNET` permission |
| `app/src/main/java/com/cleaner/CleanerApp.kt` | Static `FLAG_MOUNT_MASTER` `Shell` builder + `AppContainer` | ✓ VERIFIED | Regression-checked; unchanged |
| `app/src/main/java/com/cleaner/MainActivity.kt` & `ui/theme/Theme.kt` | Edge-to-edge Material You dynamic color shell | ✓ VERIFIED | Verified in `01-UAT.md` Test #1 |
| `app/src/main/aidl/com/cleaner/root/IRootCleanerService.aidl` & `RootEnvInfo.aidl` | Full Phase 1 AIDL IPC contract | ✓ VERIFIED | Compiled and bound in `01-UAT.md` Test #3 |
| `app/src/main/java/com/cleaner/root/RootEnvInfo.kt` | Manual `Parcelable` with `CREATOR` | ✓ VERIFIED | Unchanged; verified in `01-UAT.md` Test #3 |
| `app/src/main/java/com/cleaner/domain/model/RootHealthState.kt` & `RootHealthClassifier.kt` | Pure-Kotlin root health state + classifier | ✓ VERIFIED | Redundant fields removed (`888d1b4`), Magisk-before-KSU fixed (`2acaec5`); minor warning WR-04 |
| `app/src/main/java/com/cleaner/root/CleanerRootService.kt` | Non-daemon `uid=0` `RootService` with async PFD pipe writer | ✓ VERIFIED | Unchanged; verified in `01-UAT.md` Tests #3, #7 |
| `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` | Resilient `RootService` binder & PFD pipe `Flow` reader | ✗ DEFECTIVE | 471 lines; contains **CR-01** (unhealthy service cached/reused without health verification), **CR-02** (TOCTOU race in `bindServiceWithTimeout()`), and **WR-01** (non-`NonCancellable` `unbindConnection`) |
| `app/src/main/java/com/cleaner/domain/model/FileRecord.kt` & `ScanBenchmarkState.kt` | Wire record model & benchmark UI state | ✓ VERIFIED | Unchanged |
| `app/src/main/java/com/cleaner/root/BinaryWireCodec.kt` | Big-endian binary frame encoder/decoder | ✓ VERIFIED | **Fixed (`967f8ac`):** throws `EOFException` on raw `-1` EOF |
| `app/src/main/java/com/cleaner/root/DirectFsWalker.kt` | Iterative `Os.lstat()` walker with symlink/mount/hardlink/cancel guards | ✓ VERIFIED | Unchanged; verified in `01-UAT.md` Test #6 |
| `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt` & `DiagnosticsScreen.kt` | Diagnostics + benchmark scan ViewModel & Material You UI | ✓ VERIFIED | `cancelAndJoin()` applied (`9ae36b4`), `HealthyCard` cleaned (`888d1b4`), verified in `01-UAT.md` Tests #5, #8; minor info IN-02 |
| `app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt` | JUnit 4 tests for `ROOT-01` | ✓ VERIFIED | 10/10 active, passed in CI (`01-UAT.md` Test #4) |
| `app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt` | JUnit 4 tests for `BinaryWireCodec` | ✓ VERIFIED | **Fixed (`967f8ac`):** 6/6 active, passed in CI (`01-UAT.md` Test #6) |
| `app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt` | JUnit 4 tests for `DirectFsWalker` | ✓ VERIFIED | 5/5 active, passed in CI (`01-UAT.md` Test #6) |

**Artifacts:** 21/22 verified clean (1 defective: `RootBridgeClient.kt`)

### Key Link Verification

| From | To | Via | Status | Details |
|------|----|----|--------|---------|
| `CleanerApp` | `MainActivity` -> `DiagnosticsViewModel` | `AppContainer.rootBridgeClient` | ✓ WIRED | Verified in `01-UAT.md` Tests #1, #5 |
| `DiagnosticsScreen` | `DiagnosticsViewModel` | `collectAsStateWithLifecycle()` + callbacks | ✓ WIRED | Verified in `01-UAT.md` Tests #5, #8 |
| `RootBridgeClient` | `CleanerRootService` (health & lifecycle) | `Shell.getShell()` + `RootService.bind()` + `IRootCleanerService` | ✗ BROKEN | `RootBridgeClient.kt:70-78, 176-207, 318-328, 354-362`: unhealthy service remains cached after failed classification (CR-01) and bind/cancellation TOCTOU race leaks `ServiceConnection` (CR-02) |
| `RootBridgeClient` | `CleanerRootService` (streaming) | `ParcelFileDescriptor.createPipe()` + `streamWalk()` + `BinaryWireCodec` | ✓ WIRED | Raw EOF fixed (`967f8ac`), prompt cancellation fixed (`41c6e53`), verified in `01-UAT.md` Tests #7, #8 (downstream health-gating defect tracked under CR-01 above) |
| `CleanerRootService` | `DirectFsWalker` + `BinaryWireCodec` | `walkExecutor` worker writing `AutoCloseOutputStream` | ✓ WIRED | Verified in `01-UAT.md` Test #7 |
| `.github/workflows/build.yml` | `app/build.gradle.kts` | `RELEASE_KEYSTORE_*` env vars + `gradle :app:testDebugUnitTest :app:assembleRelease` | ✓ WIRED | Verified in `01-UAT.md` Test #2 |

**Wiring:** 5/6 connections verified clean (1 broken by CR-01/CR-02)

## Requirements Coverage

Cross-referenced all requirement IDs from `01-01-PLAN.md`, `01-02-PLAN.md`, and `01-03-PLAN.md` against `.planning/REQUIREMENTS.md` (`ROOT-01`, `ROOT-02`, `ROOT-03` — 3/3 accounted for, 0 orphaned):

| Requirement | Plan | Status | Blocking Issue |
|-------------|------|--------|----------------|
| **ROOT-01**: Verified KernelSU/Magisk root status, mount-namespace health, and `libsu` `RootService` binding on launch with actionable diagnostics | `01-02` | ✗ BLOCKED | CR-01 (unhealthy/non-`uid=0` `CleanerRootService` remains cached after `checkRootHealth()` classifies `RootDenied`/`MountNamespaceMismatch`) and CR-02 (TOCTOU race between `onServiceConnected` and `invokeOnCancellation` leaks bound `ServiceConnection` and leaves stale `activeService`) |
| **ROOT-02**: Full storage scan via persistent `uid=0` `RootService` streaming over a pipe (no per-file `su -c`), completing warm scans in `< 10s` | `01-03` | ✗ BLOCKED | Wire EOF, walker, pipe streaming, prompt cancellation, and `< 10s` warm scan all verified (`01-UAT.md` Tests #6–#8), but `RootBridgeClient.ensureBoundService()` only checks `existing.ping()` and can execute `streamWalk()` against an unverified/non-`uid=0` cached or rebound service (CR-01) |
| **ROOT-03**: Signed, R8-shrunk, 16 KB ELF-aligned release APKs via GitHub Actions CI with automated `< 10 MB` size gate | `01-01` | ✓ SATISFIED | Workflow hardened (`0f0b3bc`, `0fea501`, `4595198`, `c7d525d`) and verified end-to-end in CI (`01-UAT.md` Test #2). Non-blocking CI warnings WR-02 and WR-03 remain recommended for cleanup. |

**Coverage:** 1/3 requirements fully satisfied (`ROOT-03`); 2/3 blocked by `RootBridgeClient.kt` CR-01/CR-02 (`ROOT-01`, `ROOT-02`).

### Decision Coverage

No `01-CONTEXT.md` exists in `.planning/phases/01-root-ipc-backbone-signed-ci-build/` — decision coverage gate skipped cleanly (`honored: null`, `total: null`, `not_honored: []`).

### Test Quality Audit

| Test File | Linked Req | Active | Skipped | Circular | Assertion Level | Verdict |
|-----------|-----------|--------|---------|----------|-----------------|---------|
| `app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt` | `ROOT-01` | 10 | 0 | No | Value + Behavioral | ✓ PASS (executed in CI, `01-UAT.md` Test #4) |
| `app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt` | `ROOT-02` | 6 | 0 | No | Value + Behavioral | ✓ PASS (fixed in `967f8ac`, executed in CI, `01-UAT.md` Test #6) |
| `app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt` | `ROOT-02` | 5 | 0 | No | Value + Behavioral | ✓ PASS (executed in CI, `01-UAT.md` Test #6) |

**Disabled tests on requirements:** 0
**Circular patterns detected:** 0
**Insufficient assertions:** 0 (note: `RootBridgeClient` lifecycle/cancellation/health-gating has no dedicated JVM unit tests)

## Anti-Patterns & Open Review Findings

Zero `TODO`/`FIXME`/`XXX`/`TBD` debt markers and zero prohibition violations (`material-icons-extended`, `org.jetbrains.kotlin.android`, `CATEGORY_DAEMON_MODE`, `android.permission.INTERNET`, `libsu-nio`) found across `app/`, `gradle/`, `settings.gradle.kts`, `build.gradle.kts`, and `.github/workflows/build.yml`. All 8 open findings from the current `01-REVIEW.md` (`df08809`, `01-REVIEW-DISPOSITION.md` `123986a`) were verified against the codebase:

| File | Line | Pattern / Finding | Severity | Gate Status | Impact |
|------|------|-------------------|----------|-------------|--------|
| `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` | 70-78, 176-207 | **CR-01:** Unhealthy/non-`uid=0` `RootService` remains cached after `checkRootHealth()` and is reused by `streamWalk()` via `ensureBoundService()` without health validation | 🛑 Blocker | In-contract (file modified since `2026-12-18T15:03:00Z`) | UI reports `Not bound` while bound on `uid != 0`; `streamWalk()` can run against a non-`uid=0` or namespace-isolated service |
| `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` | 318-328, 354-362, 390-399 | **CR-02:** TOCTOU race between `onServiceConnected` (`settled.compareAndSet`) and `invokeOnCancellation`/timeout | 🛑 Blocker | In-contract regression (introduced in `d7e8d17`) | Caller cancellation or timeout in the race window leaks a bound `ServiceConnection` and leaves stale `activeService` |
| `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` | 402-410, 421-431 | **WR-01:** `unbindInternal()` nulls `activeConnection` before cancellable `withContext(Dispatchers.Main.immediate)` | ⚠️ Warning | Non-blocking | Cancellation during `unbind()` can skip `RootService.unbind(conn)` and `evictCachedShell()` with no way to recover |
| `.github/workflows/build.yml` | 78-83 | **WR-02:** Keystore passwords written to `$GITHUB_ENV` | ⚠️ Warning | Non-blocking | Exposes signing passwords to subsequent CI steps (`upload-artifact`, alignment, `apksigner`) |
| `.github/workflows/build.yml` | 147, 160-172 | **WR-03:** `unzip ... \|\| true` and zero-`LOAD` Python exit 0 in 16 KB ELF gate | ⚠️ Warning | Non-blocking | Corrupted `unzip` or missing `LOAD` output would silently pass the ELF alignment gate |
| `app/src/main/java/com/cleaner/domain/RootHealthClassifier.kt` | 57-75 | **WR-04:** `if (!shellIsRoot && !mountMasterFallbackUsed)` allows contradictory flags to bypass `RootDenied` | ⚠️ Warning | Non-blocking | Defensive guard gap if called with `shellIsRoot = false, mountMasterFallbackUsed = true` |
| `app/proguard-rules.pro` | 13-16 | **IN-01:** Redundant `-keepclassmembers` for `RootEnvInfo.CREATOR` already covered by line 13 | ℹ️ Info | Non-blocking | Minor redundancy |
| `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt` | 511-534 | **IN-02:** `DiagnosticRow` lacks `spacedBy` and value overflow weight | ℹ️ Info | Non-blocking | Long `suVersion` strings or large font scales may collide with labels |

**Anti-patterns / findings:** 8 open (2 blockers, 4 warnings, 2 info)

### Advisory (New Scope, Unevidenced)

None — both blocking findings (**CR-01**, **CR-02**) are in-contract on `app/src/main/java/com/cleaner/root/RootBridgeClient.kt`, which was modified since the prior verification timestamp (`2026-12-18T15:03:00Z`) by commits `fdd3539`, `d7e8d17`, and `41c6e53`.

## Human Verification

All 3 prior human verification items (GitHub Actions CI build/tests/gates, rooted-device `ROOT-01` diagnostics & retry, and rooted-device `ROOT-02` `< 10s` warm scan & cancellation) were executed and passed in `01-UAT.md` (`59fb9f3`, 8/8 passed, 0 issues). After fixing **CR-01** and **CR-02** in `RootBridgeClient.kt`, re-run `:app:testDebugUnitTest :app:assembleRelease` in CI and perform a quick rooted-device smoke test of Retry Root Bind and Benchmark Scan to confirm no regression.

## Gaps Summary

### Critical Gaps (Block Progress)

1. **CR-01: Unhealthy or non-`uid=0` `RootService` remains cached and is reused by `streamWalk()` without health re-verification**
   - File: `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:70-78, 176-207`
   - Fix: Call `unbindInternal()` in `checkRootHealth()` when classified state is `RootDenied` (and `MountNamespaceMismatch`), track a `verifiedHealthy` flag alongside `activeService` (cleared on disconnect/unbind), and validate `environmentInfo` through `RootHealthClassifier` in `ensureBoundService()` before returning a stub for `streamWalk()`.

2. **CR-02: TOCTOU race between `onServiceConnected` and `invokeOnCancellation` leaks bound `ServiceConnection` and leaves stale `activeService`**
   - File: `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:318-328, 354-362, 390-399`
   - Fix: Do not assign `activeService` or `activeConnection` inside `onServiceConnected`. Resume with cancellation handler (`cont.resume(stub) { unbindConnectionNonSuspend(this) }`) and assign `activeService`/`activeConnection` only after `withTimeout` returns normally while holding `bindMutex`.

### Non-Critical Warnings (Recommended in Same Fix Pass)

1. **WR-01:** Use `withContext(NonCancellable + Dispatchers.Main.immediate)` in `RootBridgeClient.unbindConnection()` and place `evictCachedShell()` in `finally`.
2. **WR-02 & WR-03:** Scope signing secrets in `.github/workflows/build.yml` strictly to the Gradle build step (not `$GITHUB_ENV`) and harden the 16 KB ELF `unzip` exit-code + `found_load` checks.
3. **WR-04:** Change `RootHealthClassifier.kt:57` from `if (!shellIsRoot && !mountMasterFallbackUsed)` to `if (!shellIsRoot)`.

## Verification Metadata

**Verification approach:** Goal-backward re-verification (Step 0 re-verification mode + Convergence Evidence Gate)
**Must-haves source:** Prior `01-VERIFICATION.md` (`2026-12-18T15:03:00Z`) + `01-01/02/03-PLAN.md` + ROADMAP Phase 1 Success Criteria
**Automated checks:** Full regression check across all 28 source/config/test files, git history diff since `2026-12-18T15:03:00Z`, debt-marker/prohibition scans, decision coverage gate, and cross-check against `01-UAT.md`, `01-SECURITY.md`, `01-REVIEW.md`, and `01-REVIEW-DISPOSITION.md`
**Human checks required:** None blocking prior to code fix; post-fix CI + device smoke check recommended after closing CR-01/CR-02

---
*Verified: 2026-12-19T05:04:02Z*
*Verifier: Claude (gsd-verifier)*
