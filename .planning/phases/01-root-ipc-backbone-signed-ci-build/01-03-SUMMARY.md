---
phase: 01-root-ipc-backbone-signed-ci-build
plan: 03
subsystem: root-ipc
tags: [android, pfd-pipe, binary-wire-codec, os-lstat, direct-fs-walker, coroutines-flow, compose, diagnostics, junit4]

requires:
  - phase: 01-root-ipc-backbone-signed-ci-build
    provides: "IRootCleanerService.aidl, non-daemon CleanerRootService, RootBridgeClient, DiagnosticsViewModel, and DiagnosticsScreen (01-02)"
provides:
  - "Compact FileRecord domain model and RecordType enum (EOF, FILE, DIR, SYMLINK, ERROR)"
  - "BinaryWireCodec big-endian DataOutputStream/DataInputStream frame encoder/decoder with UTF-8 length-prefixed paths, 65536-byte cap, and EOF sentinel"
  - "Read-only iterative DirectFsWalker using Os.lstat() via injectable FsOps with NOFOLLOW_LINKS, st_dev == rootDevId guard, st_blocks * 512L allocated bytes, (devId, inode) hardlink deduplication, and immediate cancellation"
  - "Async uid=0 PFD pipe streaming in CleanerRootService (bounded 2-thread ExecutorService + ConcurrentHashMap scan cancellation registry) and cold Flow<FileRecord> reader in RootBridgeClient with immediate local writeFd close and cancellation cleanup"
  - "ScanBenchmarkState, DiagnosticsViewModel single-active-scan orchestration with 150 ms throttled StateFlow updates, and Storage Scan Benchmark card in DiagnosticsScreen"
  - "JVM unit tests BinaryWireCodecTest and DirectFsWalkerTest covering framing, UTF-8/newlines, truncation, symlink cycles, st_dev boundaries, sparse/hardlink accounting, and cancellation"
affects: [phase-02, phase-03, phase-04, phase-05]

actuals:
  tokens: 15137
  tasks: 3
  commits: 3

tech-stack:
  added: []
  patterns:
    - "Big-endian length-prefixed binary wire protocol over ParcelFileDescriptor pipe (64 KB buffered streams)"
    - "Injectable FsOps interface decoupling DirectFsWalker traversal logic from android.system.Os.lstat() for JVM unit testing"
    - "Async worker ExecutorService in uid=0 RootService so Binder streamWalk() returns immediately without deadlocking on the 64 KB pipe buffer"
    - "Immediate local writeFd close in app process after AIDL handoff so EOF propagates cleanly when uid=0 finishes"
    - "Single-active-scan cancelAndJoin() serialization and 150 ms StateFlow throttling with zero FileRecord list retention in RAM"

key-files:
  created:
    - "app/src/main/java/com/cleaner/domain/model/FileRecord.kt"
    - "app/src/main/java/com/cleaner/domain/model/ScanBenchmarkState.kt"
    - "app/src/main/java/com/cleaner/root/BinaryWireCodec.kt"
    - "app/src/main/java/com/cleaner/root/DirectFsWalker.kt"
    - "app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt"
    - "app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt"
  modified:
    - "app/src/main/java/com/cleaner/root/CleanerRootService.kt"
    - "app/src/main/java/com/cleaner/root/RootBridgeClient.kt"
    - "app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt"
    - "app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt"

key-decisions:
  - "Deduplicated hardlink disk accounting in DirectFsWalker using a HashSet<Pair<Long, Long>> populated only when stat.nlink > 1L, emitting allocatedBytes = 0L on subsequent links while keeping FileRecord and BinaryWireCodec unchanged"
  - "Used a bounded 2-thread ExecutorService in CleanerRootService and cancelled any active scan during retryRootBind() in DiagnosticsViewModel so force-rebind never leaves an orphaned scan worker"

patterns-established:
  - "Read-only PFD pipe streaming (Flow<FileRecord>) as the shared Phase 1-5 scanning backbone for junk, cache, and media engines"
  - "On-the-fly aggregation in ViewModels with 150 ms StateFlow throttling to keep Compose UI responsive without buffering full filesystem trees in RAM"

requirements-completed:
  - "ROOT-02"

coverage:
  - id: D1
    description: "FileRecord, BinaryWireCodec, read-only Os.lstat() DirectFsWalker (NOFOLLOW_LINKS, st_dev guard, hardlink dedup, cancellation), and JVM unit tests (BinaryWireCodecTest, DirectFsWalkerTest)"
    requirement: "ROOT-02"
    verification:
      - kind: other
        ref: "Static grep/file checks on DirectFsWalker.kt, BinaryWireCodec.kt, BinaryWireCodecTest.kt, DirectFsWalkerTest.kt"
        status: pass
    human_judgment: true
    rationale: "Termux ARM64 has no local Android SDK; JVM JUnit 4 execution (:app:testDebugUnitTest) runs in GitHub Actions CI."
  - id: D2
    description: "Async PFD pipe streaming in CleanerRootService and cancellable Flow<FileRecord> reader in RootBridgeClient with immediate local writeFd close and scanId cancellation propagation"
    requirement: "ROOT-02"
    verification:
      - kind: other
        ref: "Static grep checks on CleanerRootService.kt and RootBridgeClient.kt"
        status: pass
    human_judgment: true
    rationale: "Live Binder IPC, PFD pipe EOF propagation, and EPIPE cancellation behavior require GitHub Actions compilation and on-device rooted verification."
  - id: D3
    description: "ScanBenchmarkState, single-active-scan throttled DiagnosticsViewModel, and Storage Scan Benchmark card in DiagnosticsScreen"
    requirement: "ROOT-02"
    verification:
      - kind: other
        ref: "Static grep checks on DiagnosticsViewModel.kt and DiagnosticsScreen.kt"
        status: pass
    human_judgment: true
    rationale: "Compose compilation and sub-10s warm scan timing over /data/media/0 and /data/data require GitHub Actions CI and rooted device verification."

duration: 6min
completed: 2026-12-18
status: complete
---

# Phase 01 Plan 03: Streaming uid=0 PFD Pipe Walker & Sub-10s Benchmark Slice Summary

**Read-only `Os.lstat()` `DirectFsWalker`, big-endian `BinaryWireCodec` with JVM unit tests, async `uid=0` `ParcelFileDescriptor` pipe streaming in `CleanerRootService`/`RootBridgeClient`, and throttled sub-10s benchmark controls in `DiagnosticsScreen`**

## Performance

- **Duration:** 6 min
- **Started:** 2026-12-18T14:37:14Z
- **Completed:** 2026-12-18T14:43:35Z
- **Tasks:** 3
- **Files modified:** 6 created, 4 modified (10 total)

## Accomplishments

- Implemented `FileRecord`, `BinaryWireCodec` (big-endian UTF-8 length-prefixed framing, 65,536-byte path cap, `EOF` sentinel, and mid-frame truncation errors), and iterative `DirectFsWalker` (`Os.lstat()` via injectable `FsOps`, `NOFOLLOW_LINKS`, `st_dev == rootDevId` mount-boundary guard, `st_blocks * 512L` allocated bytes, `(devId, inode)` hardlink deduplication when `nlink > 1L`, and immediate cancellation), with full JVM unit tests in `BinaryWireCodecTest` and `DirectFsWalkerTest`.
- Wired async `ParcelFileDescriptor` pipe streaming across `CleanerRootService` (bounded 2-thread `ExecutorService`, `ConcurrentHashMap<Int, AtomicBoolean>` cancellation registry, `onDestroy()` cleanup, `65_536`-byte `BufferedOutputStream`, `finally` `writePipe` close) and `RootBridgeClient` (cold `Flow<FileRecord>` on `Dispatchers.IO`, immediate local `writeFd` close after AIDL handoff, `cancelScan(scanId)` on `CancellationException`, and `readFd` close in `finally`).
- Added `ScanBenchmarkState`, single-active-scan `runBenchmarkScan()` / `cancelBenchmarkScan()` orchestration in `DiagnosticsViewModel` (`cancelAndJoin()` serialization, on-the-fly aggregation with zero `FileRecord` list retention, `150 ms` throttled `StateFlow` updates), and the Material You Storage Scan Benchmark card in `DiagnosticsScreen` with `< 10s target met` feedback.

## Task Commits

Each task was committed atomically:

1. **Task 1: Implement FileRecord, BinaryWireCodec, DirectFsWalker, and JVM unit tests** - `eadc290` (feat)
2. **Task 2: Wire PFD pipe streaming in CleanerRootService and RootBridgeClient** - `23deda3` (feat)
3. **Task 3: Add streaming scan benchmark controls and throttled telemetry to DiagnosticsScreen** - `034c04b` (feat)

## Files Created/Modified

- `app/src/main/java/com/cleaner/domain/model/FileRecord.kt` - `RecordType` enum and compact `FileRecord` data class
- `app/src/main/java/com/cleaner/root/BinaryWireCodec.kt` - Big-endian binary frame encoder/decoder with `EOF` sentinel and 65,536-byte path cap
- `app/src/main/java/com/cleaner/root/DirectFsWalker.kt` - Read-only iterative `Os.lstat()` walker with symlink/mount-boundary guards, hardlink dedup, and cancellation
- `app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt` - JUnit 4 tests for codec round-trip, UTF-8/newlines/emoji, EOF, truncation, length bounds, and 10k-record streaming
- `app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt` - JUnit 4 tests for symlink cycles, `st_dev` boundary, `excludePrefixes`, sparse/hardlink accounting, and cancellation
- `app/src/main/java/com/cleaner/root/CleanerRootService.kt` - Bounded `ExecutorService` pipe writer hosting `DirectFsWalker` and `scanId` cancellation registry
- `app/src/main/java/com/cleaner/root/RootBridgeClient.kt` - Cold `Flow<FileRecord>` PFD pipe reader with immediate `writeFd` close and cancellation cleanup
- `app/src/main/java/com/cleaner/domain/model/ScanBenchmarkState.kt` - Immutable benchmark scan state (`Idle`, `Running`, `Completed`, `Cancelled`, `Failed`)
- `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsViewModel.kt` - Single-active-scan benchmark orchestration over `/data/media/0` and `/data/data` with 150 ms throttling
- `app/src/main/java/com/cleaner/ui/diagnostics/DiagnosticsScreen.kt` - Material You Storage Scan Benchmark card with Run/Cancel controls and `< 10s target met` indicator

## Decisions Made

- Kept hardlink disk deduplication inside `DirectFsWalker` (tracking `(devId, inode)` only when `stat.nlink > 1L` and emitting `allocatedBytes = 0L` on subsequent links) so the wire format stays minimal and RAM overhead remains negligible.
- Cancelled any active benchmark scan before unbinding during `retryRootBind()` in `DiagnosticsViewModel` so force-rebind cleanly tears down any in-flight PFD stream.

## Deviations from Plan

None - plan executed exactly as written.

## Issues Encountered

None.

## Verified vs. Not Verified

- **Verified locally (Termux):** All 10 created/modified files exist and are committed cleanly (`eadc290`, `23deda3`, `034c04b`); automated grep checks for Tasks `1-03-01`, `1-03-02`, and `1-03-03` passed; verified no `unlink`/`delete(` calls in `DirectFsWalker.kt`, no `su -c` spawns in `DirectFsWalker.kt` or `CleanerRootService.kt`, and no `material-icons-extended` dependency in `app/build.gradle.kts`.
- **Not verified locally (requires GitHub Actions CI / rooted device):** Kotlin/Compose compilation, `:app:testDebugUnitTest` execution of `BinaryWireCodecTest` and `DirectFsWalkerTest`, R8 release APK build and `< 10 MB` / 16 KB gates, and live on-device warm scan timing (`< 10s`) and cancellation over `/data/media/0` and `/data/data`.

## User Setup Required

None - no external service configuration required.

## Next Phase Readiness

- Phase 1 (Plans `01-01`, `01-02`, `01-03`) implementation is complete and ready for Phase 1 verification (CI build + tests + rooted device check for `ROOT-01`, `ROOT-02`, `ROOT-03`).
- `RootBridgeClient.streamWalk()` and `DirectFsWalker` provide the read-only `uid=0` streaming backbone for Phase 2's cache/junk scanning engine.

## Self-Check: PASSED

- All 10 created/modified files verified present on disk.
- `gsd_run check evaluation-scope --plan 01-03 --commits-only --raw` resolved all 3 task commits on `master`: `eadc290`, `23deda3`, `034c04b`.
- All Task `1-03-01`, `1-03-02`, and `1-03-03` static verification and prohibition checks passed.

---
*Phase: 01-root-ipc-backbone-signed-ci-build*
*Completed: 2026-12-18*
