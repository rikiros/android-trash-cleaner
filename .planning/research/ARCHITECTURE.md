# Architecture Research

**Domain:** Native Android root-powered storage and media cleaner (KernelSU / Magisk)
**Researched:** 2026-12-17
**Confidence:** HIGH

## Standard Architecture

A fast, safety-first root cleaner on modern Android MUST be split across **two OS processes** connected by Android Binder IPC (`libsu` `RootService`): an unprivileged **App Process** (`uid=u0_aXXX`) that owns UI, intelligence, rules, and persistence, and a minimal privileged **Root Service Process** (`uid=0`) that owns fast direct-filesystem traversal and guarded deletion.

Keeping intelligence, Room databases, and UI out of the root process minimizes the privileged attack surface, prevents root-process OOMs, and keeps Binder traffic strictly to small control RPCs plus `ParcelFileDescriptor` byte streams.

### System Overview

```
+---------------------------------------------------------------------------+
|                     APP PROCESS (uid=u0_aXXX)                             |
|                                                                           |
|  +---------------------------------------------------------------------+  |
|  |                    Presentation Layer (Compose)                     |  |
|  |  Dashboard | Dry-Run Diff Review | Media/Burst | Whitelist/Rules    |  |
|  +----------------------------------+----------------------------------+  |
|                                     | StateFlow / Intents                 |
|  +----------------------------------v----------------------------------+  |
|  |                 Orchestration & Scheduling Layer                    |  |
|  |  ScanCoordinator   |   CleanExecutor   |   WorkManager Scheduler    |  |
|  +------+---------------------------+---------------------+------------+  |
|         |                           |                     |               |
|  +------v---------------------------v---------------------v------------+  |
|  |                  Domain & Intelligence Layer                        |  |
|  |  RuleEngine & RiskScorer  |  Dedup & pHash/Sharpness Pipeline       |  |
|  |  Chat/Social Triage Rules |  ProtectedPathGuard (Safety Invariants) |  |
|  +------+-------------------------------------------------+------------+  |
|         |                                                 |               |
|  +------v--------------------+   +------------------------v------------+  |
|  |    Persistence Layer      |   |         Root IPC Client             |  |
|  |  Room DB (Whitelist,      |   |  RootBridgeClient (AIDL Proxy +     |  |
|  |  AuditLog, pHashCache,    |   |  ParcelFileDescriptor Pipe Reader)  |  |
|  |  PendingPlans)            |   +------------------------+------------+  |
|  |  DataStore (Preferences)  |                            |               |
|  +---------------------------+                            |               |
+-----------------------------------------------------------|---------------+
                                                            | Binder AIDL
                                                            | + PFD Pipe
+-----------------------------------------------------------|---------------+
|                   ROOT SERVICE PROCESS (uid=0)            |               |
|                   (libsu RootService)                     |               |
|                                                           v               |
|  +---------------------------------------------------------------------+  |
|  |                 CleanerRootService (AIDL Stub)                      |  |
|  +-----------------+-------------------------------+-------------------+  |
|                    |                               |                      |
|  +-----------------v-----------+   +---------------v-------------------+  |
|  |    DirectFsWalker (Read)    |   |    SafeDeleteExecutor (Write)     |  |
|  |  - /data/data/<pkg>/cache   |   |  - Canonical path & symlink check |  |
|  |  - /data/media/0 (no FUSE)  |   |  - Protected root deny-list       |  |
|  |  - Partial/full file hash   |   |  - mtime/size TOCTOU re-check     |  |
|  |  - Streams records via PFD  |   |  - unlink() + MediaStore resync   |  |
|  +-----------------------------+   +-----------------------------------+  |
+---------------------------------------------------------------------------+
```

### Component Responsibilities

| Component | Responsibility | Typical Implementation |
|-----------|----------------|------------------------|
| **Presentation Layer** | Material You UI, real-time scan progress, risk-tier grouping, dry-run diff review, burst photo picker, whitelist/rule inspector | Jetpack Compose + Material 3 + ViewModels exposing `StateFlow` |
| **ScanCoordinator** | Orchestrates parallel scan phases (root junk, orphans, heavy/stale, chat triage, media dedup), merges results, enforces cancellation | Kotlin Coroutines (`supervisorScope`, bounded `Dispatchers.IO`/`Default` dispatchers) |
| **RuleEngine & RiskScorer** | Matches scanned entries against declarative app-aware rules, applies user whitelists, assigns `LOW` / `MEDIUM` / `HIGH` risk tiers and human-readable reasons | Pure Kotlin engine consuming bundled JSON/Kotlin rule definitions + Room user rules |
| **Dedup & pHash Pipeline** | Multi-stage exact duplicate detection (size -> partial hash -> full hash) and burst/similar photo grouping with sharpness keeper ranking | Streaming BLAKE3/SHA-256 + downscaled bitmap dHash/pHash + Laplacian variance sharpness |
| **Chat/Social Triage** | App-specific path/age/size classifiers for Telegram, WhatsApp, Zalo, and Messenger cached/received media | Declarative `AppMediaProfile` ruleset evaluated inside `RuleEngine` |
| **CleanExecutor** | Converts user-approved `CleanPlan` into batched root delete requests, verifies post-delete results, writes audit logs, triggers MediaStore sync | Coroutine coordinator calling `RootBridgeClient` and `AuditLogDao` |
| **WorkManager Scheduler** | Runs tiered periodic scans (idle + charging): auto-executes `LOW`-risk items quietly, saves `MEDIUM`/`HIGH` as pending plan + posts review notification | `PeriodicWorkRequest` + `CoroutineWorker` + deep-linked Notification |
| **Persistence Layer** | Stores custom path/app whitelists, disabled rules, deletion audit history, pending scheduled plans, and incremental `(path, mtime, size) -> hash/pHash/sharpness` cache | Room SQLite (`WAL` mode) + Jetpack Preferences DataStore |
| **RootBridgeClient** | Manages `libsu` `RootService.bind()` lifecycle, reconnects on `DeadObjectException`, reads streamed `FileEntry` records from `ParcelFileDescriptor` pipes | `topjohnwu/libsu` (`:core` + `:service`) + custom AIDL interface |
| **CleanerRootService** | Minimal `uid=0` Binder service; exposes `streamScan()`, `hashFiles()`, `executeDeleteBatch()`, and `triggerMediaScan()` | Subclass of `com.topjohnwu.superuser.ipc.RootService` |
| **DirectFsWalker** | Walks `/data/data`, `/data/user_de`, `/data/media/0`, and `/data/local/tmp` directly on `ext4`/`f2fs` (bypassing FUSE) using `Os.lstat()` / `Files.newDirectoryStream()` | Kotlin + `android.system.Os` (`StructStat`) in root process, writing binary frames to PFD pipe |
| **SafeDeleteExecutor** | Enforces hard-coded safety invariants inside `uid=0` before calling `unlink`/`rmdir`: canonical path check, no symlink traversal, deny-list guard, `mtime`/`size` match | Pure Kotlin + `android.system.Os` inside root process |

## Recommended Project Structure

For a personal-first app targeting **< 10 MB APK** and fast GitHub Actions CI builds, use a **single `:app` Gradle module** with strict package boundaries (rather than SD Maid SE's 20+ Gradle modules, which add build complexity and dependency overhead without benefit for a single-maintainer root-only tool).

```
app/
├── src/main/
│   ├── aidl/com/cleaner/root/
│   │   ├── IRootCleanerService.aidl      # Control RPCs + PFD pipe handoff
│   │   └── DeleteResultParcel.aidl       # Compact per-batch delete outcome
│   ├── java/com/cleaner/
│   │   ├── ui/                           # Jetpack Compose screens & ViewModels
│   │   │   ├── dashboard/                # Storage overview, one-tap scan/clean
│   │   │   ├── review/                   # Dry-run diff screen grouped by risk tier
│   │   │   ├── media/                    # Exact duplicates & burst photo keeper UI
│   │   │   ├── breakdown/                # Directory/app storage treemap & drilldown
│   │   │   └── settings/                 # Whitelists, rule inspector, schedule config
│   │   ├── domain/
│   │   │   ├── model/                    # FileRecord, CandidateItem, RiskTier, CleanPlan
│   │   │   ├── safety/                   # ProtectedPathGuard, PathCanonicalizer
│   │   │   └── rules/                    # RuleEngine, RiskScorer, AppMediaProfiles
│   │   ├── engine/
│   │   │   ├── ScanCoordinator.kt        # Orchestrates parallel scanner phases
│   │   │   ├── CleanExecutor.kt          # Two-phase verified deletion & MediaStore sync
│   │   │   ├── scanners/                 # AppCacheScanner, OrphanScanner, StaleScanner, ChatScanner
│   │   │   └── media/                    # ExactDedupEngine, PerceptualHashEngine, SharpnessScorer
│   │   ├── root/
│   │   │   ├── CleanerRootService.kt     # uid=0 libsu RootService host
│   │   │   ├── DirectFsWalker.kt         # Fast /data/media/0 & /data/data walker + PFD writer
│   │   │   ├── SafeDeleteExecutor.kt     # uid=0 invariant-checked unlinker
│   │   │   ├── BinaryWireCodec.kt        # Compact DataOutputStream/DataInputStream frame codec
│   │   │   └── RootBridgeClient.kt       # App-side lifecycle & PFD pipe consumer
│   │   ├── data/
│   │   │   ├── db/                       # Room DB: WhitelistDao, AuditDao, MediaHashCacheDao, PendingPlanDao
│   │   │   └── prefs/                    # DataStore settings (schedule, thresholds, feature toggles)
│   │   └── worker/
│   │       ├── ScheduledCleanWorker.kt   # Tiered WorkManager job
│   │       └── ReviewNotificationHelper.kt
│   └── res/                              # Minimal Material You resources & rule JSONs
└── build.gradle.kts                      # R8 full mode, shrinkResources, ABI splits if needed
```

### Structure Rationale

- **`root/` isolated from `domain/` and `ui/`:** Everything running in the `uid=0` process lives in `root/` and depends only on standard Android/JDK APIs plus `BinaryWireCodec`. It never imports Room, Compose, or ViewModels, keeping root-process cold-start under ~150 ms and memory minimal.
- **`domain/safety/` shared conceptually (and compiled into both processes):** `ProtectedPathGuard` runs first during scanning (to avoid ever proposing protected paths) and **again** inside `SafeDeleteExecutor` in `uid=0` as a defense-in-depth hard stop.
- **No multi-backend abstraction layer:** Because v1 is strictly KernelSU/Magisk root-only (no Shizuku/ADB/SAF fallback), we omit SD Maid SE's `Gateway` / `ShellOps` / `AdbOps` indirection layers, cutting boilerplate and latency.

## Architectural Patterns

### Pattern 1: Two-Process `libsu` `RootService` with Streaming `ParcelFileDescriptor` Pipe IPC

**What:** Use `libsu` `RootService` over Binder AIDL for control calls, and stream bulk filesystem metadata (`FileRecord` structs) from `uid=0` to the app process through an anonymous Linux pipe (`ParcelFileDescriptor.createPipe()`) using a compact binary wire format.

**When to use:** Always for directory walking, orphan scanning, and bulk hashing. Android's shared Binder transaction buffer is strictly **1 MB per process** across all concurrent in-flight calls; returning a `List<FileRecord>` of 20,000 files over AIDL will crash with `TransactionTooLargeException`.

**Trade-offs:**
- *Pros:* Zero Binder buffer pressure; sub-second streaming of 100k+ file entries; zero `su -c` process-spawn overhead; works identically on KernelSU and Magisk.
- *Cons:* Linux pipes have a **64 KB kernel buffer**, so the writer in `uid=0` MUST write on a background thread while the app process concurrently drains the read end, otherwise both processes deadlock.

**Example:**
```kotlin
// AIDL contract: IRootCleanerService.aidl
// void streamWalk(in String[] roots, in String[] excludePrefixes, in ParcelFileDescriptor writePipe);

// App process (RootBridgeClient.kt)
fun walkFlow(roots: List<String>, excludes: List<String>): Flow<FileRecord> = flow {
    val (readFd, writeFd) = ParcelFileDescriptor.createPipe()
    // Hand writeFd to uid=0; close our local copy of writeFd immediately so EOF propagates
    service.streamWalk(roots.toTypedArray(), excludes.toTypedArray(), writeFd)
    writeFd.close()

    ParcelFileDescriptor.AutoCloseInputStream(readFd).buffered(65536).use { input ->
        val dis = DataInputStream(input)
        while (true) {
            val record = BinaryWireCodec.readOrNull(dis) ?: break
            emit(record)
        }
    }
}.flowOn(Dispatchers.IO)
```

### Pattern 2: Direct-FS Read (`/data/media/0`) + MediaStore-Aware Delete Split

**What:** Perform all read-only metadata walks and hashing on `/data/media/0` directly (bypassing Android's MediaProvider FUSE daemon on `/storage/emulated/0`). After `uid=0` unlinks media files under `/data/media/0`, immediately reconcile Android's MediaStore database so Gallery/Photos apps never display broken/ghost thumbnails.

**When to use:** Every scan and deletion touching shared external storage (`DCIM`, `Pictures`, `Downloads`, `Android/media`, chat folders).

**Trade-offs:**
- *Pros:* Bypasses FUSE `open`/`stat`/`readdir` userspace context switches (even with FUSE Passthrough enabled, metadata traversal still hits the userspace daemon), making full storage scans **3x-10x faster** and enabling the sub-10s target.
- *Cons:* Direct `unlink()` on `/data/media/0` bypasses MediaProvider's FUSE hook. You MUST run targeted MediaStore cleanup afterward (either deleting the corresponding `MediaStore` row via `ContentResolver.delete` in the app process, or triggering `MediaScannerConnection.scanFile` / `content call --uri content://media --method scan_volume --arg external_primary` for bulk batches).

### Pattern 3: Immutable Plan-Diff-Execute Pipeline (Zero-False-Positive Two-Phase Commit)

**What:** Separate **discovery** from **mutation** with an immutable, inspectable `CleanPlan` artifact. Every `CandidateItem` records its `canonicalPath`, `sizeBytes`, `mtimeMs`, `inode`, `riskTier`, `ruleId`, and `humanReason`. Deletion only accepts a `CleanPlan` (or user-filtered subset) and re-verifies invariants in `uid=0` right before `unlink()`.

**When to use:** All destructive actions—both interactive one-tap clean and automated scheduled clean.

**Trade-offs:**
- *Pros:* Guarantees dry-run diff matches actual deletion 1:1; prevents TOCTOU races (if an app modified a file after scan, `mtime`/`size` mismatch aborts that item safely); makes every deletion auditable and explainable in UI.
- *Cons:* Slight extra `lstat()` per deleted file in `uid=0` (microseconds—negligible).

**Example:**
```kotlin
// Inside SafeDeleteExecutor.kt (uid=0)
fun deleteChecked(target: DeleteTarget): DeleteOutcome {
    val stat = Os.lstat(target.path)
    if (OsConstants.S_ISLNK(stat.st_mode)) return DeleteOutcome.Skipped("Symlink refused")
    val canonical = File(target.path).canonicalPath
    if (!ProtectedPathGuard.isAllowedToDelete(canonical)) {
        return DeleteOutcome.Blocked("Protected path invariant")
    }
    if (stat.st_size != target.expectedSize || stat.st_mtim.tv_sec != target.expectedMtimeSec) {
        return DeleteOutcome.Skipped("Modified since scan")
    }
    Os.remove(canonical)
    return DeleteOutcome.Deleted(target.expectedSize)
}
```

### Pattern 4: Multi-Stage Deduplication & Cached Perceptual Hashing

**What:** Never hash all files upfront and never re-hash unchanged photos across scans.
- **Exact duplicates:** Group by `sizeBytes` (> 0) -> filter groups with `count >= 2` -> compute partial hash (first 4 KB + last 4 KB) -> compute full BLAKE3/SHA-256 only for partial-hash collisions.
- **Similar / burst photos:** Cluster candidates by directory + capture timestamp window (or visual bucket) -> decode downscaled `Bitmap` (`inSampleSize` -> 32x32 grayscale) -> compute 64-bit dHash/pHash + Laplacian variance sharpness score -> store `(path, mtime, size, pHash, sharpness)` in Room `MediaHashCacheDao`.

**When to use:** Deduplication and similar/burst photo cleanup.

**Trade-offs:**
- *Pros:* Eliminates >95% of disk I/O for exact duplicates; subsequent scans hit Room cache in <200 ms; stays well under 10 MB APK (pure Kotlin/Android `BitmapFactory` without bundling OpenCV's ~15-30 MB `.so` binaries).
- *Cons:* First-ever full photo library pHash pass takes a few seconds on 10k+ photos, so run it incrementally or as a prioritized sub-phase while showing junk/cache results immediately.

### Pattern 5: Tiered WorkManager Automation

**What:** Run a single `PeriodicWorkRequest` (`requiresCharging = true`, `requiresDeviceIdle = true`) that executes the same `ScanCoordinator` + `RuleEngine` pipeline as interactive scans, then splits the resulting `CleanPlan` by `RiskTier`:
- `LOW` (app caches, temp logs, empty thumbnails, verified `.tmp`): Auto-execute via `CleanExecutor` silently and record in `AuditLogDao`.
- `MEDIUM` / `HIGH` (chat media triage, duplicates, burst photos, stale APKs/Downloads, orphans): Persist to `PendingPlanDao` and post a single summary notification (`"2.4 GB ready for review"`) that deep-links directly into the Dry-Run Diff Review screen.

**When to use:** Scheduled background maintenance.

**Trade-offs:**
- *Pros:* Zero accidental deletion of user media in the background; identical rule/safety code path for manual and scheduled runs.
- *Cons:* Requires starting `RootService` briefly from WorkManager; bind non-daemon mode and unbind immediately in `finally` so idle RAM/battery stays zero.

## Data Flow

### Scan & Dry-Run Diff Flow

```
[User taps Scan / ScheduledCleanWorker wakes]
    |
    v
[ScanCoordinator] --(1. Query installed pkgs via PackageManager)--> [InstalledPkgSet]
    |
    +--(2. Parallel AIDL streamWalk via PFD pipe)--> [CleanerRootService / DirectFsWalker]
    |      - /data/data/*/cache, code_cache, app_webview/Cache, no_backup/temp
    |      - /data/media/0/Android/data/*/cache
    |      - /data/media/0/{DCIM,Pictures,Download,Telegram,WhatsApp,Zalo,...}
    |<--(3. Stream binary FileRecord frames)---------
    |
    v
[Scanners: AppCache | Orphan | ChatTriage | Stale | ExactDedup | BurstPhoto]
    |  (Consults MediaHashCacheDao for unchanged files)
    v
[RuleEngine + WhitelistFilter + ProtectedPathGuard + RiskScorer]
    |
    v
[Immutable CleanPlan (grouped by RiskTier: LOW / MEDIUM / HIGH)]
    |
    +--> (Interactive) Emit via StateFlow to Compose Dry-Run Diff UI
    +--> (Scheduled)   Auto-clean LOW; save MEDIUM/HIGH to Room + Notify
```

### Safe Deletion Flow

```
[User confirms Dry-Run Diff (or Worker auto-approves LOW tier)]
    |
    v
[CleanExecutor] --(1. Batch DeleteTargets: path, expectedSize, expectedMtime)-->
    |
    v
[CleanerRootService / SafeDeleteExecutor (uid=0)]
    |-- Re-run lstat() + symlink check + ProtectedPathGuard + mtime/size check
    |-- Os.remove(canonicalPath)
    |<--(2. Return per-item DeleteOutcome: Deleted | Skipped | Blocked | Error)--
    |
    v
[CleanExecutor]
    |--(3. If any /data/media/0 paths deleted -> MediaStoreSyncBridge reconciliation)
    |--(4. Insert summary + item records into AuditLogDao)
    |--(5. Evict deleted entries from MediaHashCacheDao)
    |--(6. Emit Completed UI state with exact reclaimed bytes)
```

### State Management

```
[Room DB / DataStore] --(Flow)--> [ViewModel] --(StateFlow<UiState>)--> [Compose UI]
                                       ^                                      |
                                       |----------- User Intents -------------+
                                       |
                                [ScanCoordinator / CleanExecutor]
```

- **Single Source of Truth:** Persistent state (whitelists, audit history, pending scheduled plans, rule overrides) lives in Room and is observed as `Flow`. Ephemeral scan progress and active `CleanPlan` live in a scoped singleton repository (or foreground service during long ops) so configuration changes or notification deep-links never lose scan results.

### Key Data Flows

1. **Sub-10s Interactive Scan:** `ScanCoordinator` launches `PackageManager` lookup + root `DirectFsWalker` concurrently. Because `DirectFsWalker` streams binary records over a `ParcelFileDescriptor` pipe, the UI updates scanned file count and reclaimable bytes in real time instead of blocking until the walk completes.
2. **Orphan Detection:** App process queries `PackageManager.getInstalledPackages(MATCH_UNINSTALLED_PACKAGES or MATCH_DISABLED_COMPONENTS)` (including all user profiles/work profiles if present) and passes the active package set to `OrphanScanner`, which flags `/data/media/0/Android/data/<pkg>`, `/data/media/0/Android/obb/<pkg>`, and `/data/media/0/Android/media/<pkg>` only when `<pkg>` is absent from installed packages AND absent from system/OEM allow-lists.
3. **MediaStore Sync After Root Delete:** Any deleted path starting with `/data/media/0/` is mapped to `/storage/emulated/0/...` and removed from `MediaStore` via `ContentResolver.delete` (for small batches) or `MediaScannerConnection.scanFile` / `content call` volume scan (for large batches), keeping Gallery consistent.

## Scaling Considerations

For an on-device mobile cleaner, scaling is driven by **device filesystem size and photo library count**, not concurrent web users.

| Device Storage Scale | Architecture Adjustments |
|----------------------|--------------------------|
| **Light** (< 50k files, < 3k photos) | Single-pass `DirectFsWalker` + in-memory grouping completes in ~1-2 s. |
| **Typical** (50k-250k files, 3k-15k photos) | Bounded coroutine concurrency (4 workers for pHash), incremental Room `MediaHashCacheDao` keyed by `(path, mtime, size)`, batched PFD streaming. Completes in ~3-7 s warm. |
| **Power User** (250k-1M+ files, 20k+ photos) | Stream-aggregate non-candidate directories (do not retain every scanned `FileRecord` in RAM—discard non-matching files immediately as they arrive from the pipe); run pHash/burst analysis as an asynchronous secondary pass or cap burst comparisons to same-day/same-folder temporal windows ($O(n)$ instead of $O(n^2)$). |

### Scaling Priorities

1. **First bottleneck — App Process Heap / OOM:** Holding 500k `FileRecord` objects in a `List` inside the app process can exceed 200 MB RAM. **Fix:** Process the PFD pipe as a cold `Flow`; immediately discard files that match no rule, size threshold, or duplicate-size bucket, keeping only `CandidateItem`s and compact `Map<Long, MutableList<String>>` size buckets for dedup.
2. **Second bottleneck — Burst Photo Pairwise Comparison ($O(n^2)$):** Comparing 20,000 pHashes pairwise is 200 million Hamming distances. **Fix:** Bucket photos by EXIF timestamp (e.g., within 60 seconds for burst shots) or BK-tree / multi-index hashing (4x 16-bit bands) for near-duplicates, keeping comparisons linear and sub-second.
3. **Third bottleneck — Cold pHash Decoding:** Decoding 15k JPEGs/HEICs on first run takes CPU. **Fix:** Use `BitmapFactory.Options.inSampleSize` (target ~64 px edge) + `RGB_565`, cache `(path, mtime, size) -> (pHash, sharpness)` in Room, and prioritize DCIM/Camera before secondary folders.

## Anti-Patterns

### Anti-Pattern 1: Returning File Lists Over AIDL Binder

**What people do:** Define `List<FileRecord> scanDirectory(String path)` in AIDL.
**Why it's wrong:** Hits Android's shared 1 MB Binder transaction limit (`TransactionTooLargeException`) on any real device and blocks until the entire scan finishes.
**Do this instead:** Stream compact binary frames through `ParcelFileDescriptor.createPipe()` with a concurrent reader coroutine.

### Anti-Pattern 2: Shelling Out (`su -c find` / `su -c rm`) Per Task

**What people do:** Run `Shell.cmd("find /data/data ...").exec()` or invoke `rm -rf` via shell strings.
**Why it's wrong:** High process-spawn latency, brittle path escaping (spaces, quotes, newlines in Telegram/WhatsApp filenames can cause catastrophic wrong-path deletion), and poor cancellation.
**Do this instead:** Use a persistent `libsu` `RootService` executing direct `Os.lstat()` / `Os.remove()` syscalls on validated path strings.

### Anti-Pattern 3: Scanning `/storage/emulated/0` Through FUSE

**What people do:** Traverse `/sdcard` or `/storage/emulated/0` using standard Android storage APIs or even as root.
**Why it's wrong:** Every `readdir`/`stat` traverses the MediaProvider FUSE userspace daemon, making scans 3x-10x slower and violating the sub-10s budget.
**Do this instead:** Read-scan `/data/media/0` directly in `uid=0`, and translate paths back to `/storage/emulated/0` only for UI display and MediaStore reconciliation.

### Anti-Pattern 4: Deleting `/data/media/0` Files Without MediaStore Reconciliation

**What people do:** `unlink()` photos/videos in `/data/media/0` as root and stop.
**Why it's wrong:** MediaProvider never sees the deletion, leaving grey/broken ghost thumbnails in Google Photos, Gallery, and file pickers until reboot.
**Do this instead:** Run `MediaStoreSyncBridge` after every `/data/media/0` deletion batch.

### Anti-Pattern 5: Deleting Without Symlink & Canonical-Path Guards in `uid=0`

**What people do:** Trust paths sent from UI or follow symlinks blindly during recursive cache deletion.
**Why it's wrong:** A symlink inside a cache folder pointing to `/data/data/<pkg>/databases` or `/data/media/0/DCIM` could wipe logins or personal photos.
**Do this instead:** Use `Os.lstat()` (never follow symlinks), verify `canonicalPath` against a hard-coded `ProtectedPathGuard` deny-list (`/data/data/*/shared_prefs`, `/data/data/*/databases`, `/data/data/*/files` unless explicitly rule-matched, `/system`, `/vendor`, `/data/system`, `/data/misc`), and verify `mtime`/`size` before `Os.remove()`.

### Anti-Pattern 6: Bundling OpenCV for Perceptual Hashing

**What people do:** Import OpenCV Android SDK to compute pHash and Laplacian sharpness.
**Why it's wrong:** Adds 15-30+ MB of native `.so` libraries, immediately blowing the **< 10 MB APK** constraint.
**Do this instead:** Implement 64-bit dHash/pHash and 3x3 Laplacian variance directly in ~80 lines of Kotlin over a downscaled `Bitmap` (zero native dependencies).

## Integration Points

### External Services / OS Interfaces

| Service | Integration Pattern | Notes |
|---------|---------------------|-------|
| **KernelSU / Magisk (`su`)** | `topjohnwu/libsu` (`:core` + `:service`) binding `CleanerRootService` | Do NOT use `CATEGORY_DAEMON_MODE` by default so root process exits cleanly when idle and consumes 0 RAM. Handle root denial gracefully at startup. |
| **Android `PackageManager`** | `getInstalledPackages` / `getInstalledApplications` in App Process | Required for Orphan Detector and mapping `/data/data/<pkg>` to human-readable app names/icons. Account for multi-user / work-profile packages before flagging orphans. |
| **Android `MediaProvider` / MediaStore** | `ContentResolver.delete` + `MediaScannerConnection.scanFile` (or `content call --uri content://media --method scan_volume`) | Essential after deleting media under `/data/media/0` to avoid ghost gallery entries. |
| **Android `WorkManager`** | `PeriodicWorkRequest` with `requiresCharging` + `requiresDeviceIdle` constraints | Runs tiered scheduled cleanup without waking the device unnecessarily; posts notification for `MEDIUM`/`HIGH` review. |

### Internal Boundaries

| Boundary | Communication | Notes |
|----------|---------------|-------|
| **App Process <-> Root Process** | AIDL (`IRootCleanerService`) + `ParcelFileDescriptor` pipe | Control messages via AIDL (< 16 KB); bulk file metadata via binary PFD pipe. Always wrap calls with reconnect/retry on `DeadObjectException`. |
| **Scanners <-> RuleEngine** | In-process Kotlin `Flow<FileRecord>` -> `List<CandidateItem>` | Scanners emit raw/grouped findings; only `RuleEngine` assigns `RiskTier` and filters against whitelists. |
| **RuleEngine <-> CleanExecutor** | Immutable `CleanPlan` value object | `CleanExecutor` never mutates files without an approved `CleanPlan` containing `expectedSize` and `expectedMtime`. |
| **ScheduledCleanWorker <-> UI** | Room `PendingPlanDao` + Deep-link `PendingIntent` | Worker persists `MEDIUM`/`HIGH` candidates to Room; tapping notification opens Review Diff screen hydrated directly from Room without re-scanning. |

## Suggested Build Order

Dependencies flow strictly from the privileged I/O boundary upward into safety, scanners, intelligence, and automation. Build in this order so every phase is independently testable on a rooted device:

1. **Phase 1 — Foundation, CI & Root IPC Backbone**
   - *Depends on:* Nothing.
   - *Builds:* Single-module Android Gradle project (Kotlin + Compose + Material 3 + R8), GitHub Actions signed APK CI workflow, `libsu` `RootService` (`CleanerRootService`), AIDL contract + `ParcelFileDescriptor` streaming pipe (`DirectFsWalker` + `BinaryWireCodec`), and a minimal Root Status / benchmark screen.
   - *Why first:* Proves KernelSU/Magisk root binding, sub-10s raw `/data/media/0` + `/data/data` walk speed, and CI APK size (< 10 MB) before writing any cleaner logic.

2. **Phase 2 — Safety Core, Persistence & Two-Phase Executor**
   - *Depends on:* Phase 1 (`RootBridgeClient`, `CleanerRootService`).
   - *Builds:* `ProtectedPathGuard` (shared deny-list + symlink/canonical checks), `SafeDeleteExecutor` (in `uid=0`), immutable `CleanPlan` / `RiskTier` domain models, Room DB (`WhitelistDao`, `AuditLogDao`, `MediaHashCacheDao`, `PendingPlanDao`), `RuleEngine` + `RiskScorer` skeleton, and `MediaStoreSyncBridge`.
   - *Why second:* Establishes the zero-false-positive safety invariants and dry-run/audit pipeline before any scanner can propose deletions.

3. **Phase 3 — Core Root Junk, Orphan & Heavy/Stale Scanners + Material You UI**
   - *Depends on:* Phase 2 (`RuleEngine`, `CleanExecutor`, Room).
   - *Builds:* `AppCacheScanner` (`/data/data` & `Android/data` caches, logs, thumbnails), `OrphanScanner` (`PackageManager`-verified), `StaleFileScanner` (large videos, old screenshots, leftover APKs, stale Downloads), Material You Dashboard, live scan progress, and Dry-Run Diff Review screen.
   - *Why third:* Delivers a complete, immediately useful root cleaner MVP with one-tap scan, dry-run diff, and verified cleaning.

4. **Phase 4 — Intelligent Media Dedup, Burst Grouping & Chat Triage**
   - *Depends on:* Phase 2 (`MediaHashCacheDao`, `MediaStoreSyncBridge`) & Phase 3 (`ScanCoordinator`, Review UI).
   - *Builds:* Multi-stage `ExactDedupEngine` (size -> partial hash -> full hash), `PerceptualHashEngine` (pure-Kotlin 64-bit dHash/pHash + Laplacian sharpness keeper scorer), Chat/Social triage profiles (Telegram, WhatsApp, Zalo, Messenger), and visual duplicate/burst review UI.
   - *Why fourth:* Layers the highest-value differentiating intelligence onto an already-fast, safety-verified scanning and deletion engine.

5. **Phase 5 — Tiered WorkManager Scheduler & Power-User Controls**
   - *Depends on:* Phases 3 & 4 (all scanners and risk tiers operational).
   - *Builds:* `ScheduledCleanWorker` (silent `LOW`-risk auto-clean + notification deep-link for `MEDIUM`/`HIGH` review), custom path/app whitelist manager, detailed storage breakdown drilldown, and rule inspector UI.
   - *Why last:* Automation must only be enabled once all rules, risk tiers, and safety guards are validated through interactive dry-run use.

## Sources

- topjohnwu/libsu (`RootService`, `:service`, `:nio` architecture): https://github.com/topjohnwu/libsu
- libsu `RootService` API documentation: https://topjohnwu.github.io/libsu/com/topjohnwu/superuser/ipc/RootService.html
- AOSP FUSE Passthrough storage documentation: https://source.android.com/docs/core/storage/fuse-passthrough
- AOSP MediaProvider root bypass and MediaStore sync notes: https://android.googlesource.com/platform/packages/providers/MediaProvider/+/26bdd2a6d41f748a790f4bba04b524ad99c9b907%5E1..26bdd2a6d41f748a790f4bba04b524ad99c9b907/
- SD Maid SE multi-module & RootService Binder IPC reference: https://github.com/d4rken-org/sdmaid-se
- Android Binder 1 MB transaction buffer & `ParcelFileDescriptor` pipe streaming: https://stackoverflow.com/questions/38175781/android-ipc-maximum-transaction-size and https://stackoverflow.com/questions/11138696/android-parcelfiledescriptor-createpipe-method-64kb-error

---
*Architecture research for: Android Trash Cleaner (Root-Powered Storage & Media Cleaner)*
*Researched: 2026-12-17*
