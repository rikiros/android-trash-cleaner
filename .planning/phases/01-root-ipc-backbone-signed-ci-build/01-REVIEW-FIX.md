---
phase: 01-root-ipc-backbone-signed-ci-build
fixed: 2026-12-19T12:25:43+07:00
review_source: 01-REVIEW.md
fix_scope: critical_warning
iteration: 1
status: all_fixed
results:
  fixed: 6
  skipped: 0
  out_of_scope: 2
  total_in_scope: 6
---

# Phase 01: Code Review Fix Report

**Fixed:** 2026-12-19
**Review Source:** `01-REVIEW.md`
**Fix Scope:** `critical_warning` (CR-01, CR-02, WR-01, WR-02, WR-03, WR-04)
**Iteration:** 1
**Status:** `all_fixed` (6/6 in-scope findings fixed and committed atomically; 2 Info findings deferred as out of scope)

## Summary

All 2 Critical (BLOCKER) and 4 Warning findings from `01-REVIEW.md` were fixed and committed as atomic per-finding commits on `master`.

**Verification Scope & Limits:**
- **Verified locally:** Tier 1 post-edit file re-reads on every modified section; inline Python ELF checker syntax verified with `python3` `ast.parse` (`PYTHON_AST_OK`); clean git working tree with 6 atomic commits.
- **Not verified locally:** Kotlin compilation (`:app:compileDebugKotlin`), JUnit execution (`:app:testDebugUnitTest`), full YAML parsing (`PyYAML` absent), and GitHub Actions CI execution (`gradle` and `kotlinc` are not installed in this Termux environment). Full compile/test/APK/CI verification must run in GitHub Actions.

## Fixed Findings

### CR-01: Unhealthy or non-uid=0 RootService remains cached and is reused by `streamWalk()` without health re-verification
- **Commit:** `50d6c1d`
- **Files:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt`
- **Changes:**
  - Added `@Volatile private var verifiedHealthy: Boolean = false`, cleared on `unbindInternal()`, `onServiceDisconnected()`, and `onBindingDied()`.
  - Updated `checkRootHealth()` to set `verifiedHealthy = true` only for `RootHealthState.Healthy`, clear it otherwise, and call `unbindInternal()` on `RootDenied` and `MountNamespaceMismatch`.
  - Updated `ensureBoundService()` to require `verifiedHealthy` before reusing a cached stub, unbind unverified cached stubs, and run `bindAndQueryEnvironment()` + `RootHealthClassifier.classify()` before returning a newly bound stub for `streamWalk()`.
- **Verification:** Tier 1 file re-read passed (Tier 2 Kotlin compile unavailable locally).

### CR-02: TOCTOU race between `onServiceConnected` and `invokeOnCancellation` leaks bound `ServiceConnection` and leaves stale `activeService`
- **Commit:** `a038625`
- **Files:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt`
- **Changes:**
  - Removed `activeService`/`activeConnection` assignment from `onServiceConnected`.
  - Introduced `BoundConnection(service, connection)` and resumed the continuation with `cont.resume(BoundConnection(stub, connection)) { _, _, _ -> unbindConnectionNonSuspend(connection) }` so late cancellation after settlement always unbinds the connection.
  - Assigned `activeService` and `activeConnection` only after `withTimeout` returns normally while holding `bindMutex`, guarded by a `disconnected` `AtomicBoolean` check to handle disconnect races.
- **Verification:** Tier 1 file re-read passed (Tier 2 Kotlin compile unavailable locally).

### WR-01: `unbindInternal()` nulls `activeConnection` before a cancellable `withContext(Dispatchers.Main.immediate)` call
- **Commit:** `ff07408`
- **Files:** `app/src/main/java/com/cleaner/root/RootBridgeClient.kt`
- **Changes:**
  - Switched `unbindConnection()` to `withContext(NonCancellable + Dispatchers.Main.immediate)`.
  - Wrapped `unbindConnection(conn)` in `try { ... } finally { evictCachedShell() }` inside `unbindInternal()`.
- **Verification:** Tier 1 file re-read passed (Tier 2 Kotlin compile unavailable locally).

### WR-02: Release keystore passwords written to `$GITHUB_ENV`, exposing secrets to all subsequent CI steps
- **Commit:** `6a449b0`
- **Files:** `.github/workflows/build.yml`
- **Changes:**
  - Merged keystore preparation directly into the `Run unit tests and assemble signed release APK` step.
  - Exported `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` only within that step's shell environment instead of writing to `$GITHUB_ENV`, with an `EXIT` trap removing `$RUNNER_TEMP/release.jks`.
- **Verification:** Tier 1 file re-read passed (`PyYAML` unavailable locally for Tier 2 YAML parse).

### WR-03: 16 KB ELF alignment CI gate silently passes on `unzip` failures or empty `readelf` `LOAD` output
- **Commit:** `a0cbb78`
- **Files:** `.github/workflows/build.yml`
- **Changes:**
  - Captured `unzip` exit status explicitly, failing on any exit code other than `0` (extracted) or `11` (no matching files), and widened the match pattern to `lib/*/*.so`.
  - Added `found_load = False` tracking in the inline Python `readelf` parser so missing `PT_LOAD` segments fail the gate.
- **Verification:** Tier 1 file re-read passed; inline Python snippet verified via `python3` `ast.parse` (`PYTHON_AST_OK`).

### WR-04: `RootHealthClassifier.classify()` allows `shellIsRoot = false` with `mountMasterFallbackUsed = true` to bypass `RootDenied`
- **Commit:** `6e127b0`
- **Files:** `app/src/main/java/com/cleaner/domain/RootHealthClassifier.kt`, `app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt`
- **Changes:**
  - Simplified the `RootDenied` guard in `RootHealthClassifier.classify()` from `if (!shellIsRoot && !mountMasterFallbackUsed)` to `if (!shellIsRoot)`.
  - Added unit test `classifiesRootDeniedWhenShellIsNotRootEvenIfFallbackFlagSet` in `RootHealthClassifierTest.kt`.
- **Verification:** Tier 1 file re-read passed (Tier 2/3 Kotlin compile and JUnit execution unavailable locally).

## Out of Scope (Not Modified)

- **IN-01** (`app/proguard-rules.pro:13-16`): Info/necessity finding — outside `critical_warning` scope.
- **IN-02** (`app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt:511-534`): Info finding — outside `critical_warning` scope.
