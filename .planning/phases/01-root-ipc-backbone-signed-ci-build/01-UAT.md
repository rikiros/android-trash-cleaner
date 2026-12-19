---
status: complete
phase: 01-root-ipc-backbone-signed-ci-build
source: [01-01-SUMMARY.md, 01-02-SUMMARY.md, 01-03-SUMMARY.md]
started: 2026-12-19T03:53:07Z
updated: 2026-12-19T04:45:30.900Z
---

## Current Test

[testing complete]

## Tests

### 1. Android App Scaffold & Material You Launch Shell
expected: Single-module AGP 9.5.3 / Kotlin 2.5.0 / Compose BOM 2026.12.00 / libsu 6.0.0 Android app compiles with R8 shrinking enabled, installs cleanly on device with offline manifest, and launches into the Material You shell without crashing.
result: pass

### 2. GitHub Actions Signed Release APK CI Workflow
expected: GitHub Actions workflow (.github/workflows/build.yml) passes unit tests, builds the signed release APK, passes the < 10 MB size gate, 16 KB ZIP/ELF alignment gates (zipalign -P 16), and apksigner verification.
result: pass

### 3. AIDL IPC Contract & Non-Daemon uid=0 CleanerRootService
expected: AIDL codegen (IRootCleanerService, RootEnvInfo) compiles cleanly and the non-daemon uid=0 CleanerRootService binds on a rooted device without crashing under R8.
result: pass

### 4. RootHealthClassifier & RootBridgeClient Lifecycle
expected: RootHealthClassifierTest passes in CI; on a rooted KernelSU/Magisk device, RootBridgeClient detects root manager and mount namespace accurately, handles FLAG_MOUNT_MASTER fallback if needed, and recovers cleanly on retry/rebind.
result: pass

### 5. DiagnosticsScreen Live Root Status & Retry Root Bind
expected: Launching the app renders the Material You DiagnosticsScreen showing live root status (uid=0, manager, mount mode), and tapping Retry Root Bind refreshes the root connection state cleanly.
result: pass

### 6. DirectFsWalker, BinaryWireCodec & JVM Unit Tests
expected: BinaryWireCodecTest and DirectFsWalkerTest pass in CI (:app:testDebugUnitTest), validating wire framing, NOFOLLOW_LINKS symlink safety, st_dev boundary guard, hardlink dedup, and cancellation.
result: pass

### 7. Async PFD Pipe Streaming & Cancellation Propagation
expected: Running a scan streams FileRecord entries from CleanerRootService over the ParcelFileDescriptor pipe to RootBridgeClient with clean EOF on completion and prompt cancellation (no hung worker or crash) when cancelled mid-scan.
result: pass

### 8. Storage Scan Benchmark Card & Sub-10s Warm Scan Timing
expected: DiagnosticsScreen displays the Storage Scan Benchmark card with live throttled progress, and a warm scan over /data/media/0 and /data/data completes in under 10 seconds with zero UI lag.
result: pass

## Summary

total: 8
passed: 8
issues: 0
pending: 0
skipped: 0
blocked: 0

## Gaps

[none yet]
