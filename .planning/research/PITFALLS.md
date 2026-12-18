# Pitfalls Research

**Domain:** Native Android root-powered storage & media cleaner (KernelSU / Magisk, Android 14–16)
**Researched:** 2026-12-17
**Confidence:** HIGH

## Critical Pitfalls

### Pitfall 1: Symlink Traversal, Bind-Mount Loops & Shell Command Injection in Root Deletion

**What goes wrong:**
A root deletion worker either (a) shells out to `su -c "rm -rf $path"` where filenames containing spaces, `$()`, backticks, newlines, or leading `-` execute arbitrary root commands or expand globs, or (b) recursively traverses a symlink or bind mount inside an app cache directory that points outside the target (e.g., into `/data/data/<pkg>/files`, `/data/media/0/DCIM`, or a mounted parent) and wipes user data or loops infinitely.

**Why it happens:**
Developers prototype root operations with `su` shell strings because it feels fast, or use `File.deleteRecursively()` / `Files.walk()` without `NOFOLLOW_LINKS` and device-ID (`st_dev`) checks. On Android, `/sdcard` -> `/storage/self/primary` -> `/mnt/user/0/primary` -> `/data/media/0` and `/data/data` -> `/data/user/0` are symlink/bind-mount chains, and apps/ROMs legitimately place symlinks inside cache or WebView directories.

**How to avoid:**
- **Never construct shell commands with interpolated file paths.** Perform all directory traversal, `lstat`, and `unlink`/`rmdir` inside a `libsu` `RootService` using Java NIO (`FileSystemManager` / `BasicFileAttributes` with `LinkOption.NOFOLLOW_LINKS`) or a tiny JNI/POSIX wrapper (`openat`/`unlinkat`/`fstatat` with `AT_SYMLINK_NOFOLLOW`).
- Canonicalize and validate every deletion target against an explicit allowlist of root prefixes and a hardcoded denylist (`/system`, `/vendor`, `/data/system`, `/data/misc/keystore`, `/data/apex`, `/proc`, `/sys`, `/dev`).
- Never cross filesystem boundaries (`st_dev` check) during recursive walks, and never follow symlinks during traversal or deletion—if a symlink itself is inside a targeted cache dir, unlink the link only, never its target.
- Enforce a mandatory **dry-run plan object** (immutable list of `(canonicalPath, inode, sizeBytes, riskTier, ruleId)`) that is verified against current `lstat` metadata immediately before `unlink`.

**Warning signs:**
- Any occurrence of `Runtime.exec`, `Shell.cmd("rm ...")`, or string interpolation with paths in the deletion engine.
- Duplicate size totals when scanning both `/sdcard` and `/data/media/0`.
- Recursive scans hanging or reporting sizes larger than total device storage.

**Phase to address:**
Phase 1 (Root IPC & Safe Filesystem Core) — must be enforced as an architectural invariant before any cleaner rule is written.

---

### Pitfall 2: KernelSU vs. Magisk Mount Namespace Divergence & `libsu` `RootService` Binding Hangs

**What goes wrong:**
1. The cleaner sees different files—or misses paths entirely—depending on whether it runs in its own app mount namespace vs. the global (`--mount-master`) namespace, or whether KernelSU's "Umount modules by default" / App Profile / metamodule overlayfs is active.
2. On `libsu` 6.0.0, `RootService.bindOrTask()` can leave `RootServiceManager` stuck in a pending "en-route" state if the initial `Shell.getShell()` or startup task fails before the root daemon broadcasts back, causing all subsequent bind calls to hang indefinitely without invoking `ServiceConnection`.
3. On certain KernelSU forks (e.g., LKM/GKI2 variants), the `:root:0` helper process can crash before binding back even when root is granted, causing silent timeouts.

**Why it happens:**
Magisk (Zygisk + DenyList/Shamiko) and KernelSU (kernel-level hooks + App Profiles + pluggable metamodules like `meta-overlayfs` or mountless VFS redirection) isolate mount namespaces per UID. Additionally, KernelSU 3.3.1+ enforces a 35-second boot timeout for `post-fs-data`/`post-mount`, and `libsu` 5.2.0+ removed the old `ROOT_MOUNT_MASTER` check (leaving namespace management to the app). Developers assume `su` gives a uniform filesystem view and that `RootService.bind()` always terminates.

**How to avoid:**
- Configure `Shell.Builder` with `Shell.FLAG_MOUNT_MASTER` (supported by both Magisk `su` and KernelSU `su --mount-master`) so the root daemon operates in the global mount namespace, and resolve user storage consistently via `/data/media/<userId>` for metadata/scanning while reconciling media through `MediaStore`.
- Wrap `RootService.bind()` in an explicit coroutine timeout (e.g., 5–8 seconds) with a health-check ping, clean unbind/reset on timeout, and a structured fallback diagnostic that distinguishes: (a) root denied/not granted in KernelSU App Profile or Magisk, (b) `:root:0` helper crash, and (c) mount-namespace mismatch.
- Never assume `RootService` survives process death or Doze; treat the Binder proxy as ephemeral and re-bind idempotently with a mutex.

**Warning signs:**
- App hangs indefinitely on the splash or scan screen with no error toast.
- Works on Magisk but reports "Root not available" or empty `/data/data` listings on KernelSU.
- Scan results differ between interactive foreground runs and boot-time scheduled runs.

**Phase to address:**
Phase 1 (Root IPC & Safe Filesystem Core) — verify on both KernelSU (with App Profile / Umount modules enabled) and Magisk.

---

### Pitfall 3: Deleting Active App Databases (SQLite WAL), Keystore-Backed Credentials, or Live Sessions

**What goes wrong:**
Cleaning an app's internal storage while the app is running—or using overly broad glob rules (`*.tmp`, `*.log`, `*cache*`, `*-wal`, `*-shm`, `*-journal`)—corrupts open SQLite databases, logs users out of banking/social/work apps, or breaks Android Keystore-backed `EncryptedSharedPreferences`.

**Why it happens:**
Android Room and framework SQLite databases use Write-Ahead Logging (WAL) by default, storing uncommitted transactions in `-wal` and `-shm` sidecar files. Unlinking a `-wal` or `-shm` file while a database is open corrupts the database, and Android's default `DefaultDatabaseErrorHandler` responds to corruption by **silently deleting the entire `.db` file**. Similarly, apps store auth tokens and WebView cookies in `app_webview/`, `shared_prefs/`, `databases/`, and `no_backup/`, and some apps even keep active session caches or mmap'd LevelDB/MMKV files inside `cache/`.

**How to avoid:**
- **Strict path-boundary rules:** For Low-Risk auto-clean, restrict internal app cleaning exclusively to well-defined cache subdirectories (`/data/user/<uId>/<pkg>/cache/`, `/data/user/<uId>/<pkg>/code_cache/`, and `/storage/emulated/<uId>/Android/data/<pkg>/cache/`)—never touch `databases/`, `shared_prefs/`, `files/`, `no_backup/`, `app_webview/Default/Cookies*`, or `app_webview/Default/Local Storage/`.
- **Hard-protect SQLite sidecars and lock files everywhere:** Never delete `*.db`, `*.db-wal`, `*.db-shm`, `*.db-journal`, `*.sqlite*`, `LOCK`, or `*.lck`, even if found inside a `cache/` subtree.
- **Skip running/foreground apps by default (and system/critical packages):** Check active processes (`/proc/<pid>/cmdline` or `ActivityManager` via root `dumpsys activity processes`) before cleaning an app's private `cache/`; skip foreground and actively running apps unless the user explicitly opts in, and exclude core system packages (`android`, `com.android.systemui`, `com.android.providers.media*`, `com.google.android.gms` auth/keystore dirs, `com.android.keychain`).
- Never wipe `com.android.providers.media` data—doing so resets user ringtones, notification sounds, and alarm tones.

**Warning signs:**
- Users report being logged out of apps, losing chat drafts, or seeing "app keeps stopping" immediately after a clean.
- Rules matching extensions like `*.tmp` or `*.dat` applied recursively to `/data/data/<pkg>/` instead of `cache/`.
- Automated cleanup firing while the screen is on and the user is actively using apps.

**Phase to address:**
Phase 2 (App Cache, Junk Rules & Safety Engine) — bake into the rule engine's immutable safety guardrails and unit tests.

---

### Pitfall 4: Bypassing FUSE via `/data/media/0` Causes Stale `MediaStore` & Ghost Thumbnails

**What goes wrong:**
After deleting duplicate photos, burst shots, large videos, or chat media via root directly under `/data/media/0/...`, the Gallery app, Google Photos, and Android System Photo Picker continue showing broken grey/black "ghost" thumbnails, wrong photo counts, and stale storage sizes.

**Why it happens:**
On Android 11–16, external storage (`/storage/emulated/0`) is served through `MediaProvider`'s FUSE daemon. Deleting a file directly via root on the underlying lower filesystem (`/data/media/0`) bypasses FUSE completely, so `MediaProvider` never receives an `unlink` event and keeps orphaned rows in its SQLite `external.db` index.

**How to avoid:**
- For any media file deleted from shared storage (`/data/media/0` or `/storage/emulated/0`), **always reconcile `MediaStore` immediately after deletion**:
  - Preferred: Delete shared-storage media via `ContentResolver.delete()` (using `MediaStore` URI) or delete via the FUSE path (`/storage/emulated/0/...`) when possible, falling back to root only for protected `Android/data` / `Android/media` paths.
  - Mandatory post-delete reconciliation for root-deleted media: invoke `MediaScannerConnection.scanFile()` (or root `content call --uri content://media --method scan_file --arg <path>`) on each deleted file's canonical `/storage/emulated/0/...` path (and parent directory when a whole folder is removed) so `MediaProvider` purges the stale row.
- Batch reconciliation calls per directory/session rather than triggering a full `scan_volume` (which spikes CPU and battery for minutes).

**Warning signs:**
- Deleted photos still appear as blank/corrupted tiles in Gallery or WhatsApp's photo picker until reboot.
- Android Settings -> Storage shows unchanged "Images" or "Videos" totals after a multi-GB cleanup.

**Phase to address:**
Phase 3 (Duplicate Detection & Media Cleanup) — include `MediaStore` reconciliation as a mandatory post-commit step in the deletion pipeline.

---

### Pitfall 5: Orphaned-Folder ("CorpseFinder") False Positives on Multi-User, Work Profiles & Dual Apps (`user 999`)

**What goes wrong:**
The orphaned-folder scanner flags and deletes active app data, OBB game assets, or cloned-app databases (e.g., Xiaomi Dual Apps WhatsApp/Zalo in `user 999`, Work Profile apps in `user 10`, or Second Space apps) because those packages are not installed for `user 0`.

**Why it happens:**
Standard `PackageManager.getInstalledPackages()` only returns packages for the calling user (`user 0`) and can return a truncated list if `QUERY_ALL_PACKAGES` is missing or restricted. OEM Dual Apps create a hidden user (`user 999`) with paths like `/data/user/999/<pkg>` and `/storage/emulated/999/Android/data/<pkg>`, while Work Profiles use `user 10+`. Legacy SD Maid v1/v5 famously suffered false-positive deletions on multi-user devices for this exact reason.

**How to avoid:**
- Enumerate installed packages across **all Android users** via root (`pm list packages --user all` or parsing `/data/system/packages.xml` / `IPackageManager` across all user IDs from `pm list users`), building a `Map<UserId, Set<PackageName>>`.
- **Sanity-gate the package inventory before running any orphan scan:** Verify that core system packages (e.g., `android`, `com.android.systemui`, `com.android.settings`) and the cleaner's own package are present in the inventory. If the inventory looks incomplete or empty, **abort the orphan scan immediately** (fail-closed, never fail-open).
- Classify orphaned folders with non-trivial size or unknown package names as **Medium/High risk** (never auto-delete in background schedules), and require explicit user review with folder size, last-modified date, and sample file names.
- Never touch `/data/app` directly—leave APK/APEX management to `pm`.

**Warning signs:**
- Orphan scanner flags dozens of active apps or cloned Dual Apps right after a ROM update or permission change.
- Package count returned by inventory is suspiciously low (< 30 packages on a normal device).

**Phase to address:**
Phase 2 (App Cache, Junk Rules & Safety Engine) — test explicitly on a device with Work Profile or Dual Apps (`user 999`) enabled.

---

### Pitfall 6: Irrecoverable Chat & Social Media Deletion (Zalo Local-Only Media, WhatsApp `msgstore`, Telegram Secret Chats)

**What goes wrong:**
1. **Zalo (`com.zing.zalo`):** Unlike cloud-first messengers, Zalo does not permanently host all conversation media/files in the cloud; deleting received media under `/storage/emulated/0/Android/data/com.zing.zalo/files/` (`Pictures`, `Voice`) permanently destroys unbacked-up work/family photos and documents.
2. **WhatsApp (`com.whatsapp`):** Deleting the undated `msgstore.db.cryptXX` under `Android/media/com.whatsapp/WhatsApp/Databases/` destroys the primary local restore point (whereas older dated `msgstore-YYYY-MM-DD.*.cryptXX` files are safe to prune). Legacy cleaners also miss WhatsApp entirely by scanning only `/sdcard/WhatsApp/` instead of `Android/media/com.whatsapp/WhatsApp/`.
3. **Telegram (`org.telegram.messenger`):** While regular cloud chat media in `Android/data/org.telegram.messenger/files/Telegram` can be re-downloaded, **Secret Chat** media and unsent drafts cached in `Android/data/org.telegram.messenger/cache` cannot be recovered from Telegram servers.
4. **Messenger (`com.facebook.orca`):** Confusing ephemeral `Android/data/com.facebook.orca/cache/fb_temp` (safe) with saved media in `Android/media/com.facebook.orca/` or `Pictures/Messenger/` (user-kept).

**Why it happens:**
Cleaners treat all chat folders as uniform "cache" without modeling each app's cloud-sync semantics, Scoped Storage path migrations, or database backup rotation.

**How to avoid:**
- Encode **app-specific triage profiles** with explicit risk tiers:
  - **WhatsApp:** Scan both `Android/media/com.whatsapp/WhatsApp/` and legacy `/sdcard/WhatsApp/`. Mark `.trash/`, `.Share/`, and dated `msgstore-YYYY-MM-DD*.crypt*` (keeping the newest 1–2 + **always preserving undated `msgstore.db.crypt*`**) as Low/Medium; mark `Media/WhatsApp Images` / `Videos` / `Documents` as Medium/High review-only, separating `Sent/` (duplicates of originals) from received.
  - **Telegram:** Mark `Android/data/org.telegram.messenger/cache/` thumbnails/previews and `files/Telegram/Telegram Video` (cloud-backed) as reviewable Medium risk with clear cloud-re-download labels, while excluding `Pictures/Telegram` (explicitly saved by user) and warning about Secret Chats.
  - **Zalo:** Never auto-clean `files/Pictures`, `files/Voice`, or `databases/`. Only auto-clean pure temp/thumbnail caches; surface received media strictly as High-risk interactive triage with explicit "not backed up to cloud" badges.
  - **Messenger:** Auto-clean `Android/data/com.facebook.orca/cache/` (`fb_temp`), keep `Android/media/com.facebook.orca/` and `Pictures/Messenger/` as Medium/High review-only.

**Warning signs:**
- A single generic "Chat Cleaner" regex matching `**/Media/**` across all four apps.
- WhatsApp local backup restore failing after cleanup.
- Users losing Zalo voice notes or work PDFs with no way to re-download them.

**Phase to address:**
Phase 4 (Smart Chat & Social Media Triage) — verify exact directory trees on the target device for each installed app version before shipping rules.

---

### Pitfall 7: Perceptual Hashing OOMs, EXIF Orientation Mismatches & Sub-10s Scan Budget Blowout

**What goes wrong:**
1. Decoding 12MP–50MP camera photos directly with `BitmapFactory.decodeFile()` exhausts the JVM heap (`OutOfMemoryError`) or triggers continuous GC pauses that freeze the UI.
2. Ignoring EXIF orientation tags causes two visually identical burst/edited photos (one rotated via EXIF tag `6`, one pixel-rotated) to produce completely different dHash/pHash values.
3. Running $O(N^2)$ pairwise Hamming distance comparisons across 15,000+ photos—or re-hashing every photo on every scan—blows past the sub-10-second scan budget.

**Why it happens:**
Naive tutorials decode full bitmaps, skip EXIF normalization, and compare every photo against every other photo in Kotlin without incremental caching or burst bucketing.

**How to avoid:**
- **Aggressive downsampling at decode time:** Use `BitmapFactory.Options.inJustDecodeBounds = true` followed by `inSampleSize` (or `ImageDecoder.setTargetSize(64, 64)` on API 28+, which natively handles HEIC/HEIF/WebP and **automatically applies EXIF orientation** in hardware/native code) to decode directly to a tiny 32x32 or 64x64 `RGB_565`/`ALPHA_8` bitmap. Never allocate full-resolution bitmaps for hashing.
- **Incremental persistent hash cache (Room/SQLite):** Cache `(path, sizeBytes, mtimeSec, dHash64, sharpnessScore)` keyed by `(inode, mtimeSec, sizeBytes)` (or `(path, size, mtime)`). Only decode and hash *new or modified* images; subsequent full scans take < 1 second.
- **Two-stage exact + perceptual pipeline:**
  - Exact duplicates: Group by `sizeBytes` first (eliminates 95%+ of files with zero I/O), then hash first+last 64 KB (`partialHash`) for same-size collisions, then full BLAKE3/SHA-256 only for partial-hash matches.
  - Burst/similar photos: Pre-bucket burst photos by capture timestamp (`EXIF DateTimeOriginal` / `DATE_TAKEN` within ±10 seconds) and use a VP-tree or multi-index 4x16-bit pigeonhole hash table for cross-library near-duplicate lookup instead of $O(N^2)$ nested loops.
- **Sharpness keeper scoring:** Compute Laplacian variance (or Sobel gradient energy) on a center-cropped `inSampleSize`-downsampled (e.g., 512px) grayscale buffer, preferring higher resolution + higher sharpness + non-burst-blur.

**Warning signs:**
- Peak heap usage exceeding 150 MB during a media scan.
- Scan taking > 10 seconds on a warm cache with 10,000+ photos.
- Portrait photos from the same burst not grouping together.

**Phase to address:**
Phase 3 (Duplicate Detection & Media Cleanup) — benchmark on a real 10,000+ photo library early in the phase.

---

### Pitfall 8: Background Scheduled Cleanups Silently Killed by Android Doze & OEM Freezers (Xiaomi HyperOS)

**What goes wrong:**
Tiered scheduled cleanups configured via `WorkManager` never fire on schedule—or fire days late—on Xiaomi HyperOS / MIUI, Samsung OneUI, or Oppo/Vivo ROMs, and fail silently without telling the user.

**Why it happens:**
Stock Android Doze + App Standby Buckets defer `WorkManager` jobs into maintenance windows. On top of stock Doze, Xiaomi HyperOS runs `com.miui.powerkeeper` and the **Greezer** framework freezer, which overwrites manual exemption lists, blocks `BOOT_COMPLETED` unless **Autostart** is enabled, and on China ROMs can freeze even "No restrictions" apps during deep Doze overnight (23:00–07:59).

**How to avoid:**
- Configure `WorkManager` with realistic constraints (`requiresBatteryNotLow = true`, `requiresDeviceIdle = true` for quiet auto-clean) rather than expecting exact-minute firing.
- **Leverage root privileges cleanly for scheduling reliability:** Offer an optional one-tap root helper in Settings to add the cleaner to the Doze allowlist (`cmd deviceidle whitelist +<pkg>`) and check `PowerManager.isIgnoringBatteryOptimizations()`, plus surface a clear OEM setup checklist (Autostart + Battery "No restrictions") when running on HyperOS/MIUI. Do **not** disable `com.miui.powerkeeper` globally (that breaks adaptive refresh rate and drains standby battery).
- **Observability over silence:** Record `lastScheduledRunAt`, `lastRunStatus`, and `skippedReason` in local storage so the UI surfaces if a schedule has been starved by OEM throttling for > 48 hours.
- Respect Android 14+ foreground service types (`shortService` or `dataSync` only when user-initiated) so background workers never crash with `ForegroundServiceStartNotAllowedException`.

**Warning signs:**
- Scheduled cleanup shows "Never run" or "Last run 6 days ago" despite a daily schedule.
- `ForegroundServiceStartNotAllowedException` in Logcat when a worker tries to promote itself from the background.

**Phase to address:**
Phase 5 (Tiered Scheduled Automation & Notifications) — test overnight on an actual HyperOS/Android 15–16 device.

---

### Pitfall 9: APK Bloat (> 10 MB Constraint) & Android 15/16 16 KB Page-Size Native Library Crashes

**What goes wrong:**
1. Adding OpenCV, ML Kit, full Material `material-icons-extended`, or multi-ABI native libraries bloats the APK to 25–80 MB, violating the `< 10 MB` constraint.
2. Shipping any prebuilt `.so` library (even a transitive dependency like SQLite/Room/Coil native decoders or a custom hashing lib) with 4 KB ELF segment alignment crashes on Android 15/16 16 KB page-size devices.

**Why it happens:**
`material-icons-extended` alone adds ~20–30 MB of DEX/bytecode before aggressive R8 shrinking, and OpenCV Android SDK adds ~15–20 MB per ABI. Meanwhile, Android 15/16 enforces 16 KB memory page alignment on `arm64-v8a` / `x86_64`, which requires AGP 8.5.1+, NDK r28+, and `useLegacyPackaging = false` for uncompressed 16 KB ZIP-aligned `.so` files.

**How to avoid:**
- **Zero heavy native CV dependencies:** Implement dHash/pHash and Laplacian sharpness in pure Kotlin (or a tiny < 50 KB custom C/JNI module compiled with NDK r28+ and 16 KB alignment) using Android's built-in `ImageDecoder`—never pull in OpenCV or ML Kit.
- **Icon discipline:** Never depend on `material-icons-extended`; bundle only the 15–25 VectorDrawable XML icons actually used.
- **ABI & R8 hygiene:** Enable R8 full mode (`isMinifyEnabled = true`, `isShrinkResources = true`), split or filter ABIs to `arm64-v8a` for personal builds (or ABI splits in GitHub Actions CI), and add a CI gate that fails the build if the release APK exceeds `10 MB` or if `check_elf_alignment.sh` flags any `UNALIGNED` `.so`.

**Warning signs:**
- Release APK crosses 6 MB in Phase 1 before media features are even added.
- `apkAnalyzer` shows `lib/armeabi-v7a`, `lib/x86`, or `material-icons-extended` in the APK.
- `zipalign` / `check_elf_alignment.sh` reports `UNALIGNED (2**12)` on any `.so`.

**Phase to address:**
Phase 1 (CI & Build Pipeline) for the APK size + 16 KB alignment CI gates, and enforced continuously through Phase 3 (Media Hashing).

---

## Technical Debt Patterns

Shortcuts that seem reasonable but create long-term problems.

| Shortcut | Immediate Benefit | Long-term Cost | When Acceptable |
|----------|-------------------|----------------|-----------------|
| Shelling out to `su -c "find ..."` / `su -c "rm -rf ..."` | Fast 10-line prototype | Shell injection on weird filenames, 10x–50x slower process-spawn overhead, no symlink/inode safety, hard to parse stdout reliably | Never (except one-off root `pm list packages` / `content call` commands with strictly fixed/validated args) |
| Hardcoding `/sdcard/WhatsApp` or `/data/data` without multi-user awareness | Simpler path list in v1 | Misses Android 11+ `Android/media/com.whatsapp` and risks deleting `user 999` Dual Apps as orphans | Never |
| Skipping incremental hash cache and hashing photos on every scan | Avoids Room schema | Violates `< 10s` scan budget as soon as DCIM exceeds ~1,500 photos | Only in a throwaway spike, never in a shipped phase |
| Storing cleaner rules as hardcoded Kotlin `if/else` chains instead of declarative data rules | Slightly faster initial coding | Breaks power-user "rule inspection" requirement, makes risk-tier auditing and unit testing brittle | Never — define declarative rule descriptors from Phase 2 |
| Using `GlobalScope` / ad-hoc threads instead of structured coroutines + cancellation | Quick UI wiring | Leaked root scans after screen rotation/cancel, race conditions between scan and clean | Never |

## Integration Gotchas

Common mistakes when connecting to Android OS subsystems and root frameworks.

| Integration | Common Mistake | Correct Approach |
|-------------|----------------|------------------|
| `libsu` `RootService` | Calling `RootService.bind()` without timeout or assuming it never sticks in pending state (libsu 6.0.0 issue #210) | Wrap bind in a 5–8s timeout, guard with a mutex, expose diagnostic states (denied vs timeout vs crash), and use `Shell.FLAG_MOUNT_MASTER` |
| KernelSU App Profile | Assuming root grant is automatic or identical to Magisk; forgetting "Umount modules" hides overlay paths | Detect KernelSU explicitly, guide user to grant root in KernelSU Manager App Profile, and avoid relying on module-mounted paths for storage scanning |
| `MediaProvider` / FUSE | Deleting files under `/data/media/0` and assuming Gallery updates automatically | Delete via `ContentResolver`/FUSE when possible, or call `MediaScannerConnection.scanFile()` / `content call --uri content://media --method scan_file` per deleted path |
| `PackageManager` (Multi-user) | Calling `getInstalledPackages(0)` and treating unmatched folders as orphans | Query all users via root (`pm list users` + `pm list packages --user all`) and fail-closed if core `android` package is missing |
| Chat apps (WhatsApp/Telegram/Zalo/Messenger) | Treating `Android/media` and `Android/data/*/files` as safe cache | Separate ephemeral `cache/` (Low) from cloud-backed media (Medium) and local-only media/backups like Zalo files and undated `msgstore.db.cryptXX` (Protected/High) |
| Xiaomi HyperOS / WorkManager | Relying on periodic `WorkManager` alone and assuming it runs nightly | Combine `WorkManager` with root `cmd deviceidle whitelist +<pkg>`, OEM Autostart/Battery checklist, and UI staleness warnings |
| GitHub Actions CI Signing | Committing keystore or skipping 16 KB ELF / APK size checks | Inject base64 keystore via GitHub Secrets, enable R8 full mode, and add CI gates for `< 10 MB` APK size and `check_elf_alignment.sh` |

## Performance Traps

Patterns that work on an emulator with 50 files but fail on a real daily-driver phone.

| Trap | Symptoms | Prevention | When It Breaks |
|------|----------|------------|----------------|
| Spawning one `su` shell per directory/file | Scan takes 30–120s, CPU spikes, battery drains | Single persistent `libsu` `RootService` over Binder IPC doing in-process NIO/POSIX directory walks | > 500 files/directories |
| Full-resolution `BitmapFactory.decodeFile()` for perceptual hashing | OOM crashes, 20+ second scans, UI jank | `ImageDecoder` with `setTargetSize(64, 64)` (or `inSampleSize`) + persistent Room hash cache keyed by `(inode, mtime, size)` | > 300 camera photos |
| Naive $O(N^2)$ pairwise Hamming distance across all photos | UI freezes or scan takes 30s+ | Pre-bucket bursts by `DATE_TAKEN` (±10s) and use 4x16-bit multi-index hash table for global near-duplicates | > 5,000 photos |
| Full-file SHA-256 hashing for duplicate detection | Disk I/O saturates UFS storage for minutes | 3-stage filter: `sizeBytes` grouping -> 64 KB head+tail partial hash -> full hash only on collisions | > 2,000 files or any multi-GB video files |
| Emitting per-file UI state updates into Compose `StateFlow` | Dropped frames, janky progress bar during scan | Throttle/conflate scan progress emissions to 100–200ms intervals (`sample(150)`), keeping heavy work on `Dispatchers.IO` | > 1,000 scanned files |
| Triggering `scan_volume` on `MediaStore` after every clean | Phone heats up and `MediaProvider` pegs CPU for minutes | Reconcile only the exact deleted paths via `scan_file` | > 10,000 media files on device |

## Security Mistakes

Domain-specific security and safety issues for a root-privileged utility.

| Mistake | Risk | Prevention |
|---------|------|------------|
| Unsanitized path interpolation in root `sh` commands | **CRITICAL** — Malicious filename in `Downloads/` (e.g., `$(rm -rf /data/media/0).apk`) achieves root command injection | Never pass paths to shell commands; use in-process NIO/POSIX `unlinkat` inside `RootService` |
| Exported or weakly protected `RootService` / IPC endpoints | **HIGH** — Another app could bind to or trigger root actions if a component is accidentally `android:exported="true"` | Keep `RootService` and all internal services `android:exported="false"`; rely on `libsu`'s UID/signature verification |
| Cleaning without re-verifying `lstat` (TOCTOU race) | **HIGH** — Between dry-run preview and user tap, an app replaces a temp file with a symlink to critical data | Re-check `lstat` (`NOFOLLOW_LINKS`, same `inode` & `isRegularFile`) inside `RootService` immediately before `unlink` |
| Logging full file paths, chat folder names, or usernames to Logcat in release builds | **MEDIUM** — Leaks private user media/chat metadata to any log reader | Strip debug logs via R8 (`-assumenosideeffects` on `android.util.Log`) in release builds |
| Auto-cleaning Medium/High-risk items or deleting without dry-run diff | **CRITICAL** — Silent irreversible loss of personal photos, Zalo documents, or app logins | Enforce strict risk-tier policy in code: background worker can *only* execute `RiskTier.LOW` rules; Medium/High strictly require explicit user confirmation |

## UX Pitfalls

Common user experience mistakes in Android cleaner apps.

| Pitfall | User Impact | Better Approach |
|---------|-------------|-----------------|
| Counting sparse files, hardlinks, or `/sdcard` + `/data/media/0` double-counted paths in "Reclaimable Space" | Inflated, fake "5 GB freed!" numbers that erode trust when Settings -> Storage barely moves | Use `st_blocks * 512` (actual allocated disk blocks, not logical `st_size`) and deduplicate by `(st_dev, st_ino)` |
| Opaque "Junk: 1.4 GB" buckets with no expandable file-level diff | Power users refuse to tap Clean because they can't verify what will be deleted | Always provide expandable dry-run diff showing exact paths, rule IDs, sizes, and one-tap "Whitelist this path/app" right from the preview |
| Generic "Root failed" toast on KernelSU | User doesn't know whether to toggle KernelSU App Profile, grant root, or restart | Surface actionable root diagnostics (Magisk vs KernelSU detected, UID grant status, mount namespace check) |
| Choosing the wrong "keeper" in burst photo groups without visual comparison | User accidentally deletes the only sharp/eyes-open photo | Show side-by-side zoomable thumbnails, display resolution + sharpness badge + EXIF timestamp, and default-select the highest-sharpness/highest-res photo as "Keep" (never auto-delete burst photos) |
| Noisy notifications for every scheduled low-risk run | User disables all notifications and misses Medium/High-risk review prompts | Quietly auto-clean `LOW` risk with optional silent summary; send an actionable notification *only* when Medium/High-risk items exceed a user-configured threshold (e.g., > 200 MB) |

## "Looks Done But Isn't" Checklist

- [ ] **Root Deletion Engine:** Often missing `NOFOLLOW_LINKS` and `st_dev` boundary checks — verify with a unit/device test containing a symlink inside `cache/` pointing to a sentinel file outside `cache/` (sentinel must survive).
- [ ] **RootService Lifecycle:** Often missing bind timeout and process-death recovery — verify by force-stopping `:root:0` mid-session and confirming the next scan re-binds cleanly within 5 seconds.
- [ ] **MediaStore Reconciliation:** Often missing after root deletion — verify by deleting a test photo in `DCIM/` via the cleaner and immediately opening Android Photo Picker & Gallery (zero ghost tiles).
- [ ] **Multi-User / Dual Apps Orphan Safety:** Often missing `user 999` / `user 10` package enumeration — verify that enabling a Dual App or Work Profile never causes its folders to appear in Orphaned Files.
- [ ] **SQLite WAL Protection:** Often missing sidecar exclusion — verify that a synthetic `test.db-wal` inside a `cache/` dir is skipped by the safety guardrail.
- [ ] **WhatsApp Backup Safety:** Often missing undated `msgstore.db.crypt*` protection — verify that dated `msgstore-YYYY-MM-DD*.crypt14` files are flagged while undated `msgstore.db.crypt14` is strictly excluded.
- [ ] **Perceptual Hash EXIF Normalization:** Often missing orientation handling — verify that two identical photos (one with EXIF orientation `6`, one physically rotated `90°`) produce Hamming distance <= 2.
- [ ] **APK Size & 16 KB Alignment:** Often missing CI enforcement — verify GitHub Actions build output is `< 10 MB` and passes `check_elf_alignment.sh` with zero `UNALIGNED` libraries.

## Recovery Strategies

When pitfalls occur despite prevention, how to recover.

| Pitfall | Recovery Cost | Recovery Steps |
|---------|---------------|----------------|
| Ghost thumbnails in Gallery / Media Picker after root delete | LOW | Trigger `content call --uri content://media --method scan_file --arg <path>` for affected dirs; last resort: `content call --uri content://media --method scan_volume --arg external_primary` (avoid clearing Media Storage data unless broken, as it resets ringtones) |
| Accidental deletion of app cache causes temporary app crash/slowdown | LOW | Force-stop the affected app (`am force-stop <pkg>`) and reopen so it cleanly regenerates its cache |
| Accidental deletion of SQLite `-wal` or session data | HIGH | App data is lost unless a prior backup (Swift Backup / Neo Backup / cloud sync) exists; user must re-authenticate or restore from backup — this is why prevention is non-negotiable |
| `libsu` `RootService` stuck in pending bind state | LOW | Unbind, reset service connection manager state, kill orphaned `:root:0` helper if stale, and re-bind with a fresh coroutine timeout |
| Scheduled cleanup starved by HyperOS PowerKeeper | LOW | Run `cmd deviceidle whitelist +<pkg>` via root, prompt user to enable Autostart + Battery "No restrictions", and run a manual catch-up scan |

## Pitfall-to-Phase Mapping

How roadmap phases should address these pitfalls.

| Pitfall | Prevention Phase | Verification |
|---------|------------------|--------------|
| Pitfall 1: Symlink traversal & shell injection | Phase 1 (Root IPC & Safe Filesystem Core) | Automated test with malicious filenames (`$(id)`, spaces, `-rf`) and symlinks escaping `cache/`; zero shell `rm` calls in codebase |
| Pitfall 2: KernelSU/Magisk namespace & `RootService` hangs | Phase 1 (Root IPC & Safe Filesystem Core) | Device test on KernelSU (with Umount modules on) and Magisk; bind timeout & `:root:0` crash recovery test |
| Pitfall 9: APK bloat & 16 KB page-size alignment | Phase 1 (CI & Build Pipeline) + Phase 3 | GitHub Actions CI fails if release APK > 10 MB or `check_elf_alignment.sh` reports any unaligned `.so` |
| Pitfall 3: Active SQLite WAL / Keystore / session deletion | Phase 2 (App Cache, Junk Rules & Safety Engine) | Unit tests asserting denylist, SQLite sidecar protection, and running-app skip logic; dry-run diff verification |
| Pitfall 5: Multi-user / Dual Apps (`user 999`) orphan false positives | Phase 2 (App Cache, Junk Rules & Safety Engine) | Fail-closed inventory unit test + device test with Work Profile / Dual Apps enabled |
| Pitfall 4: FUSE `/data/media/0` `MediaStore` ghost thumbnails | Phase 3 (Duplicate Detection & Media Cleanup) | Delete test photo/video via cleaner and verify immediate disappearance from Gallery & System Photo Picker |
| Pitfall 7: Perceptual hashing OOM, EXIF orientation & >10s scan | Phase 3 (Duplicate Detection & Media Cleanup) | Benchmark on 10k+ photo library (< 10s warm scan, < 150 MB peak heap) + EXIF-rotated duplicate test |
| Pitfall 6: Destructive chat media triage (Zalo/WhatsApp/Telegram/Messenger) | Phase 4 (Smart Chat & Social Media Triage) | Per-app fixture tests verifying undated `msgstore.db.crypt*` preserved, Zalo media never auto-cleaned, and both legacy/Scoped WhatsApp paths scanned |
| Pitfall 8: Doze & Xiaomi HyperOS background throttling | Phase 5 (Tiered Scheduled Automation & Notifications) | Overnight scheduled run test on HyperOS device + UI staleness warning when worker is delayed > 48h |

## Sources

- KernelSU issue #1354 (Umount modules & mount namespace disappearance on Android 14+): https://github.com/tiann/KernelSU/issues/1354
- KernelSU official docs (App Profiles, metamodules, 35s boot timeout): https://kernelsu.org/
- `libsu` issue #157 & changelog (`FLAG_MOUNT_MASTER`, removal of `ROOT_MOUNT_MASTER`): https://github.com/topjohnwu/libsu/issues/157 and https://github.com/topjohnwu/libsu/blob/master/CHANGELOG.md
- `libsu` issue #210 (`RootService.bindOrTask()` stale pending state in 6.0.0): https://github.com/topjohnwu/libsu/issues/210
- KernelSU fork `:root:0` helper crash report: https://github.com/MorpheApp/morphe-manager/issues/788
- SD Maid 2/SE repository, AppCleaner docs & release notes (multi-user CorpseFinder safeguards, running/system app exclusions): https://github.com/d4rken-org/sdmaid-se and https://sdmse.darken.eu/appcleaner
- SQLite "How To Corrupt An SQLite Database File" & Android SQLite performance best practices (WAL `-wal`/`-shm` sidecar risks): https://www.sqlite.org/howtocorrupt.html and https://developer.android.com/topic/performance/sqlite-performance-best-practices
- Android 16 KB memory page size migration guide (AGP 8.5.1+, NDK r28+, `check_elf_alignment.sh`): https://developer.android.com/guide/practices/page-sizes
- Beyond Doze & Xiaomi HyperOS `com.miui.powerkeeper` / Greezer throttling: https://proandroiddev.com/beyond-doze-building-reliable-background-execution-on-modern-android-including-oem-realities-5fa0a6e05672 and https://xiaomifirmware.com/guides-and-tips/what-is-powerkeeper-com-miui-powerkeeper-hyperos/
- WhatsApp `msgstore` & forensic path documentation: https://belkasoft.com/android-whatsapp-forensics-analysis and https://www.group-ib.com/blog/whatsapp-forensic-artifacts/
- Telegram & Zalo storage/cleanup behavior: https://telegram.org/blog/cache-and-stickers and https://www.thegioididong.com/tin-tuc/cach-xoa-bo-nho-dem-tren-zalo-1548184

---
*Pitfalls research for: Native Android root-powered storage & media cleaner (KernelSU / Magisk)*
*Researched: 2026-12-17*
