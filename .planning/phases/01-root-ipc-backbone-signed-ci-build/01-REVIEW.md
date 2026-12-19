---
phase: 01-root-ipc-backbone-signed-ci-build
reviewed: 2026-12-19T11:53:34+07:00
depth: standard
files_reviewed: 13
status: issues_found
findings:
  critical: 2
  warning: 4
  info: 2
  necessity: 1
  total: 8
---

# Phase 01: Code Review Report

**Reviewed:** 2026-12-19
**Depth:** standard
**Files Reviewed:** 13
**Status:** issues_found

## Summary

Reviewed all 13 Phase 01 files covering the root IPC backbone (`RootBridgeClient`, `BinaryWireCodec`, `RootHealthClassifier`, `RootHealthState`), diagnostics UI/ViewModel (`DiagnosticsScreen`, `DiagnosticsViewModel`), Gradle/R8/manifest configuration (`app/build.gradle.kts`, `app/proguard-rules.pro`, `AndroidManifest.xml`, `gradle/libs.versions.toml`), GitHub Actions CI pipeline (`.github/workflows/build.yml`), and unit tests (`RootHealthClassifierTest`, `BinaryWireCodecTest`). Cross-referenced `CleanerRootService`, `DirectFsWalker`, `CleanerApp`, `RootEnvInfo`, and `IRootCleanerService.aidl` to verify invariants across module boundaries.

Two **BLOCKER** defects were found in `RootBridgeClient.kt` (stale/unverified `activeService` reuse after failed health classification and a TOCTOU cancellation race that leaks a bound `ServiceConnection`), alongside four **WARNING** findings (non-cancellation-safe `unbindInternal()`, release signing passwords exposed to `$GITHUB_ENV` across all CI steps, silent false-green paths in the 16 KB ELF alignment CI gate, and a contradictory guard in `RootHealthClassifier.classify()`), plus two **Info** findings (including one `necessity` finding in `app/proguard-rules.pro`). `BinaryWireCodec` and its unit tests are clean and properly bounds-checked.

## Critical Issues

### CR-01: Unhealthy or non-uid=0 RootService remains cached and is reused by `streamWalk()` without health re-verification

**Classification:** BLOCKER
**File:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:70-78`, `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:176-207`
**Issue:** In `checkRootHealth()`, `bindAndQueryEnvironment()` binds `CleanerRootService` and stores the stub in `activeService` (`RootBridgeClient.kt:325-326`). When `RootHealthClassifier.classify()` subsequently returns `RootHealthState.RootDenied` (e.g., `env.uid != 0`) or `RootHealthState.MountNamespaceMismatch` (divergent mount namespace or unreadable `/data/media/0` / `/data/data`), `checkRootHealth()` returns without calling `unbindInternal()`. This creates two concrete failures:
1. When `env.uid != 0`, `DiagnosticsScreen.kt:375` reports `RootService IPC: Not bound` while `CleanerRootService` is still actively bound and cached in `activeService`.
2. `ensureBoundService()` (`RootBridgeClient.kt:176-207`) only checks `existing.ping()` and never validates `uid == 0`, mount-namespace equality, or directory readability (neither for cached stubs nor when rebinding after a `DeadObjectException`). Any `streamWalk()` call—including after a service crash/rebind—can execute against a non-`uid=0` or namespace-isolated service.
**Fix:** In `checkRootHealth()`, call `unbindInternal()` whenever the classified state is `RootHealthState.RootDenied` (and on `MountNamespaceMismatch` unless degraded-bound inspection is explicitly required). Track a `verifiedHealthy` flag alongside `activeService` (cleared on disconnect/unbind) and validate `environmentInfo` through `RootHealthClassifier` in `ensureBoundService()` before returning a stub for `streamWalk()`.

### CR-02: TOCTOU race between `onServiceConnected` and `invokeOnCancellation` leaks bound `ServiceConnection` and leaves stale `activeService`

**Classification:** BLOCKER
**File:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:318-328`, `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:354-362`, `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:390-399`
**Issue:** Inside `bindServiceWithTimeout()`, `onServiceConnected` (running on the main thread) executes `settled.compareAndSet(false, true)` on line 319 before assigning `activeService` and `activeConnection` on lines 325-326. If caller cancellation or `withTimeout` triggers on another thread between line 319 and line 326, `cont.invokeOnCancellation` sees `settled == true` and `activeConnection == null`, so it skips `unbindConnectionNonSuspend(conn)`. The main thread then writes `activeService = stub` and `activeConnection = this` and calls `cont.resume(stub)` (a no-op on the already-cancelled continuation), leaking the bound `ServiceConnection` and leaving `activeService` populated after a failed/timed-out bind.
**Fix:** Do not assign `activeService` or `activeConnection` inside `onServiceConnected`. Resume the continuation with a cancellation handler (`cont.resume(stub) { unbindConnectionNonSuspend(this) }`) and assign `activeService`/`activeConnection` only after `withTimeout` returns normally while holding `bindMutex`.

## Warnings

### WR-01: `unbindInternal()` nulls `activeConnection` before a cancellable `withContext(Dispatchers.Main.immediate)` call

**Classification:** WARNING
**File:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:402-410`, `app/src/main/java/com/cleaner/root/RootBridgeClient.kt:421-431`
**Issue:** `unbindInternal()` clears `activeService` and `activeConnection` to `null` before calling `unbindConnection(conn)`, which switches dispatchers via `withContext(Dispatchers.Main.immediate)` without `NonCancellable`. If the calling coroutine is cancelled while awaiting the main thread (for example, rapid double-tap on Retry Root Bind cancelling a prior `launchHealthCheck(forceRebind = true)` inside `rootBridgeClient.unbind()`, or cancellation during `streamWalk()` error recovery), `withContext` throws `CancellationException` before `RootService.unbind(conn)` and `evictCachedShell()` execute. Because `activeConnection` was already cleared, subsequent `unbind()` calls cannot recover the leaked connection.
**Fix:** Use `withContext(NonCancellable + Dispatchers.Main.immediate)` in `unbindConnection(conn)` and place `evictCachedShell()` inside a `finally` block.

### WR-02: Release keystore passwords written to `$GITHUB_ENV`, exposing secrets to all subsequent CI steps

**Classification:** WARNING
**File:** `.github/workflows/build.yml:78-83`
**Issue:** `Prepare release signing keystore` writes `RELEASE_KEYSTORE_PASSWORD` and `RELEASE_KEY_PASSWORD` into `$GITHUB_ENV`. Every subsequent step in the job—including the inline Python ELF check, `apksigner` verification, and third-party `actions/upload-artifact@v4`—inherits those signing credentials in its process environment instead of restricting them to the Gradle assemble step.
**Fix:** Remove secret passwords from `$GITHUB_ENV` and scope `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` strictly to the `Run unit tests and assemble signed release APK` step's `env:` block (handling ephemeral keystore generation within that same step or passing only non-secret flags).

### WR-03: 16 KB ELF alignment CI gate silently passes on `unzip` failures or empty `readelf` `LOAD` output

**Classification:** WARNING
**File:** `.github/workflows/build.yml:147`, `.github/workflows/build.yml:160-172`
**Issue:** Line 147 runs `unzip -q "$APK_PATH" 'lib/arm64-v8a/*.so' -d "$TMP_ELF_DIR" 2>/dev/null || true`, swallowing all `unzip` errors (not just exit code 11 "no matching files") and causing the gate to falsely print `No native arm64-v8a .so libraries in APK — 16 KB ELF compliant.` and succeed. Likewise, the inline `python3` parser (lines 160-172) exits `0` when `readelf -lW` emits zero `LOAD` lines (e.g., corrupted ELF or format mismatch), creating a false-green compliance gate.
**Fix:** Explicitly check `unzip` exit status (allow only `0` or `11`, and match `lib/*/*.so` so unexpected ABIs are not missed), and track `found_load = False` in the Python script so missing `LOAD` segments fail the gate.

### WR-04: `RootHealthClassifier.classify()` allows `shellIsRoot = false` with `mountMasterFallbackUsed = true` to bypass `RootDenied`

**Classification:** WARNING
**File:** `app/src/main/java/com/cleaner/domain/RootHealthClassifier.kt:57-75`
**Issue:** Line 57 guards `RootDenied` with `if (!shellIsRoot && !mountMasterFallbackUsed)`. If a caller passes `shellIsRoot = false` alongside `mountMasterFallbackUsed = true`, the classifier skips `RootDenied` and returns `MountNamespaceMismatch` even though no root shell was obtained.
**Fix:** Change line 57 to `if (!shellIsRoot)` so `RootDenied` unconditionally takes precedence when no root shell is available.

## Info

### IN-01: Already-defended-elsewhere — redundant `-keepclassmembers` rule for `RootEnvInfo.CREATOR`

**Classification:** WARNING (non-blocking / Info)
**File:** `app/proguard-rules.pro:13-16`
**Category:** necessity
**Issue:** Line 13 (`-keep class com.cleaner.root.RootEnvInfo { *; }`) already keeps the class and every member of `RootEnvInfo`, including `public static final android.os.Parcelable$Creator CREATOR`. The `-keepclassmembers` block on lines 14-16 duplicates protection already guaranteed by line 13.
**Fix:** Remove lines 14-16, or narrow line 13 to keep only `CREATOR` and required parcel constructors/methods.

### IN-02: `DiagnosticRow` lacks spacing and overflow handling for long values

**Classification:** Info
**File:** `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt:511-534`
**Issue:** `DiagnosticRow` arranges label and value `Text` composables with `Arrangement.SpaceBetween` and no gap, weight, or overflow handling. Long `suVersion` strings or large font scales can cause the label and value to collide or wrap awkwardly.
**Fix:** Add `horizontalArrangement = Arrangement.spacedBy(12.dp)` and apply `Modifier.weight(1f, fill = false)` with `textAlign = TextAlign.End` to the value `Text`.

---

_Reviewed: 2026-12-19_
_Reviewer: Claude (gsd-code-reviewer)_
_Depth: standard_
