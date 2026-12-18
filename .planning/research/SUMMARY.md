# Project Research Summary

**Project:** Android Trash Cleaner
**Domain:** Lightweight native Android root-powered storage & media cleaner (KernelSU / Magisk, Android 10–16)
**Researched:** 2026-12-17
**Confidence:** HIGH

## Executive Summary

Android Trash Cleaner is a minimalist, offline-only, root-powered storage and media cleaner built exclusively for KernelSU and Magisk devices (Android 10+, `minSdk 29`). Experts build reliable root cleaners as native, two-process Android apps powered by `topjohnwu/libsu` (`RootService`) instead of shell-per-file `su -c` loops or fragile Accessibility Service UI-clickers. The app targets a sub-10-second full scan and a lean `< 10 MB` signed APK built via GitHub Actions CI, pairing a declarative 3-tier risk engine (`LOW` / `MEDIUM` / `HIGH`) with app-aware chat/social triage (Telegram, WhatsApp, Zalo, Messenger), multi-stage exact deduplication, and perceptual burst-photo grouping with sharpest-keeper selection.

The recommended approach uses a single-module Kotlin `2.5.0` + AGP `9.5.3` + Jetpack Compose (Material 3 dynamic color) project with manual DI (`AppContainer`), Room `2.8.5` for incremental hash/rule/audit persistence, WorkManager `2.12.0` for tiered scheduled cleanup, and `libsu` `6.0.0` (`:core`, `:service`, `:nio`). Bulk filesystem traversal runs inside a persistent `uid=0` `CleanerRootService` directly over `/data/media/0` and `/data/data` (bypassing FUSE overhead) and streams compact binary frames to the unprivileged app process via a `ParcelFileDescriptor` pipe—avoiding Binder's 1 MB transaction limit. Heavy native CV libraries (OpenCV, TFLite, ML Kit) and `material-icons-extended` are strictly excluded in favor of pure-Kotlin `dHash` (64-bit) + 3×3 Laplacian variance and hardware-accelerated `MessageDigest("SHA-256")`.

The primary risks are catastrophic root deletion errors (symlink traversal, shell injection, deleting active SQLite `-wal`/`-shm` sidecars, or wiping Dual Apps / Work Profile `user 999`/`user 10` folders as orphans), silent data loss in local-first chat apps (notably Zalo files and undated WhatsApp `msgstore.db.crypt*`), KernelSU/Magisk mount-namespace divergence or `libsu` 6.0.0 bind hangs, stale `MediaStore` ghost thumbnails after `/data/media/0` unlinks, and OEM Doze/HyperOS background freezing. Mitigation is structural: ban shell string interpolation completely, run `Os.lstat()` (`NOFOLLOW_LINKS`) + canonical allow/deny-list guards + `mtime`/`size` TOCTOU re-checks inside `uid=0`, enforce an immutable dry-run `CleanPlan` before any deletion, fail-closed on multi-user package inventory sanity checks, reconcile `MediaStore` after every `/data/media/0` delete batch, and restrict background automation strictly to `LOW`-risk rules.

## Key Findings

### Recommended Stack

See [STACK.md](STACK.md) for the complete version catalog, `build.gradle.kts` R8 configuration, and CI setup.

**Core technologies:**
- **Kotlin `2.5.0` + AGP `9.5.3` (Gradle `9.6.0`, JDK 17+)**: Primary language and toolchain with built-in Kotlin and R8 full-mode shrinking (`compileSdk 37`, `targetSdk 36`, `minSdk 29`, `arm64-v8a`).
- **Jetpack Compose BOM `2026.12.00` (`ui 1.13.1`, `material3 1.5.0`) + Navigation 3 `1.2.2`**: Material You dynamic color UI and Compose-first navigation; stays ~2.5–4.5 MB post-R8 when omitting `material-icons-extended`.
- **`topjohnwu/libsu` `6.0.0` (`:core`, `:service`, `:nio`)**: Persistent `uid=0` `RootService` Binder IPC and global mount-namespace support (`Shell.FLAG_MOUNT_MASTER`) across KernelSU and Magisk.
- **Room `2.8.5` (KSP `2.3.14`) + DataStore `1.3.0` + `kotlinx-serialization-json` `1.13.0`**: Persistent `(path, size, mtime) -> (sha256, dhash, sharpness)` cache, whitelists, audit log, pending scheduled plans, and declarative local cleaner rules.
- **WorkManager `2.12.0`**: Battery-friendly, reboot-persistent tiered periodic scheduling (`requiresCharging`, `requiresDeviceIdle`).
- **Pure-Kotlin Hashing & Media Intelligence (0 KB deps)**: `java.security.MessageDigest("SHA-256")` (ARMv8 hardware crypto) with size + 16–64 KB head/tail funnel for exact duplicates; 64-bit `dHash` + 3×3 Laplacian variance on `ImageDecoder`-downsampled bitmaps for burst grouping and sharpest-keeper scoring; `coil-compose:3.7.0` (no network artifact) + `exifinterface:1.4.2` for fast review UI.
- **Manual DI (`AppContainer`) + GitHub Actions CI**: Zero KSP/Hilt overhead; CI signs release APK via Base64 keystore secret and enforces `< 10 MB` APK size and 16 KB ELF alignment gates.

### Expected Features

See [FEATURES.md](FEATURES.md) for the full feature matrix, dependencies, and competitor analysis against SD Maid 2/SE, OEM cleaners, and photo deduplicators.

**Must have (table stakes):**
- Root environment detection & diagnostics (KernelSU / Magisk, mount namespace check, graceful denial UX).
- Deep app cache cleaner (`/data/data/*/cache`, `code_cache`, `Android/data/*/cache`) and system/hidden junk cleaner (logs, tombstones, ANR traces, `.thumbnails`, `.trash`, `*.tmp`).
- Orphaned app remnant finder (`Android/data`, `Android/obb`, `Android/media`) with fail-closed multi-user package inventory sanity checking.
- Exact duplicate file detection (size → partial head/tail hash → full SHA-256).
- Dry-run preview & reclaimable size diff before deletion, persistent app/path whitelists, cancellable sub-10s scan progress, and Material You storage breakdown.

**Should have (competitive):**
- **Safety-first 3-tier risk engine (`LOW` / `MEDIUM` / `HIGH`)** with per-item rule explainability and read-only rule inspector + local deletion audit log.
- **Tiered automated scheduled cleanup** — silent `LOW`-risk auto-clean + actionable notification deep-linking to review diff for `MEDIUM`/`HIGH`-risk items.
- **App-aware chat & social bloat triage** for Telegram, WhatsApp, Zalo, and Messenger with strict safe/unsafe path boundaries.
- **Similar & burst photo grouping with sharpest-keeper suggestion** (EXIF timestamp window + dHash + Laplacian variance, cached in SQLite).
- **Heavy & stale file finder** (large videos, old screenshots, leftover APKs, stale Downloads) as review-only Medium/High items.

**Defer (v2+):**
- Swipe-to-triage media review UI, custom JSON rule import/export, per-app cache growth trends, and Android System Trash/30-day quarantine toggle (v1.x after validation).
- Near-duplicate video keyframe hashing, multi-profile/Dual-Apps deep cleaning (beyond safe orphan exclusion), and any Shizuku/non-root Accessibility Service mode.
- Explicitly excluded anti-features: RAM boosters/task killers, blind empty-folder cleaners, destructive media re-encoding, `/data/dalvik-cache` wipes, cloud accounts, ads, and analytics SDKs.

### Architecture Approach

See [ARCHITECTURE.md](ARCHITECTURE.md) for system diagrams, AIDL contract, and data flow details.

Use a **single `:app` Gradle module** split across **two OS processes** connected by `libsu` `RootService` Binder IPC plus an anonymous Linux pipe (`ParcelFileDescriptor.createPipe()`). All UI, rule evaluation, perceptual hashing, and Room persistence live in the unprivileged app process (`uid=u0_aXXX`), while the minimal `uid=0` process handles only fast direct-FS traversal (`Os.lstat()`), hashing reads, and invariant-checked `Os.remove()` calls.

**Major components:**
1. **`CleanerRootService` + `DirectFsWalker` + `SafeDeleteExecutor` (`root/`, `uid=0`)** — Walks `/data/data` and `/data/media/0` directly (bypassing FUSE), streams binary `FileRecord` frames over a PFD pipe, and re-verifies symlinks/canonical paths/`mtime`/`size` before `unlink()`.
2. **`RootBridgeClient`** — Manages `RootService.bind()` lifecycle with timeout/mutex/reconnect recovery and consumes the PFD pipe as a cold Kotlin `Flow`.
3. **`ProtectedPathGuard` + `RuleEngine` + `RiskScorer` (`domain/`)** — Hard-coded deny-list and allow-list invariants compiled into both processes; declarative rule profiles assign `LOW`/`MEDIUM`/`HIGH` tiers and human-readable reasons.
4. **`ScanCoordinator` + Scanners + Media Pipeline (`engine/`)** — Runs parallel scan phases, merges results without retaining non-candidates in RAM, and executes 3-stage exact dedup plus cached `dHash`/Laplacian burst grouping.
5. **`CleanExecutor` + `MediaStoreSyncBridge` + `ScheduledCleanWorker`** — Executes immutable `CleanPlan` batches, reconciles `MediaStore` via targeted `scan_file` calls, logs to Room `AuditLogDao`, and runs tiered WorkManager automation.
6. **Compose UI + Room/DataStore (`ui/`, `data/`)** — Dashboard, Dry-Run Diff Review, Media/Burst keeper UI, Whitelist/Rule Inspector, backed by Room (`WAL` mode) and DataStore Preferences.

### Critical Pitfalls

See [PITFALLS.md](PITFALLS.md) for the complete list, warning signs, recovery steps, and verification checklist.

1. **Symlink traversal, bind-mount loops & shell injection in root deletion** — Never interpolate paths into `su -c` / `Shell.cmd("rm ...")`. Use direct `Os.lstat()` (`NOFOLLOW_LINKS`), `st_dev` boundary checks, canonical path allow/deny-lists, and TOCTOU `mtime`/`size` verification inside `uid=0`.
2. **KernelSU vs. Magisk mount-namespace divergence & `libsu` 6.0.0 bind hangs** — Configure `Shell.FLAG_MOUNT_MASTER`, wrap `RootService.bind()` in a 5–8s coroutine timeout with mutex/reset recovery, and expose actionable diagnostics distinguishing denial vs. `:root:0` crash vs. namespace mismatch.
3. **Deleting active SQLite WAL (`-wal`/`-shm`), Keystore, or live session data** — Restrict `LOW`-risk internal cleaning strictly to `cache/` and `code_cache/`; hard-protect `*.db*`, `*-wal`, `*-shm`, `*-journal`, `LOCK`, and `*.lck` everywhere; skip running/foreground apps and core system packages.
4. **Bypassing FUSE via `/data/media/0` causing stale `MediaStore` ghost thumbnails** — After any root deletion under `/data/media/0`, immediately reconcile the exact deleted `/storage/emulated/0/...` paths via `MediaScannerConnection.scanFile()` or `content call --uri content://media --method scan_file` (avoid full `scan_volume`).
5. **Multi-user / Dual Apps (`user 999`) orphan false positives** — Query installed packages across *all* Android users (`pm list users` + `pm list packages --user all`), fail-closed if anchor packages (`android`, `com.android.systemui`, `com.android.settings`) are missing, and classify non-trivial orphans as `MEDIUM`/`HIGH` review-only.
6. **Irrecoverable chat media & backup deletion (Zalo / WhatsApp / Telegram / Messenger)** — Treat Zalo received media as local-only (`HIGH` review-only, never auto-clean); always preserve undated `msgstore.db.crypt*` on WhatsApp and scan both `Android/media/com.whatsapp/WhatsApp/` and legacy `/sdcard/WhatsApp/`; exclude `Pictures/Telegram` and warn on Secret Chats.
7. **APK bloat (> 10 MB), 16 KB ELF alignment, pHash OOMs & HyperOS Doze killing schedules** — Ban OpenCV/`material-icons-extended`, enforce CI gates for `< 10 MB` and `check_elf_alignment.sh`, decode thumbnails via `ImageDecoder.setTargetSize(64, 64)` (auto-applies EXIF rotation), cache hashes in Room, and pair WorkManager with optional root `cmd deviceidle whitelist +<pkg>` + OEM setup checklist + staleness warnings.

## Implications for Roadmap

Based on combined research, a **5-phase build order** strictly follows dependency flow from the privileged I/O boundary upward into safety, scanners, media/chat intelligence, and automation:

### Phase 1: Foundation, CI & Root IPC Backbone
**Rationale:** Root binding, sub-10s raw `/data/media/0` + `/data/data` walk throughput, and the `< 10 MB` / 16 KB-aligned signed APK pipeline are hard constraints that must be proven on KernelSU/Magisk before building any cleaner logic.
**Delivers:** Single-module Kotlin/AGP 9/Compose/R8 project (`libs.versions.toml`), GitHub Actions signed APK CI with `< 10 MB` size gate and `check_elf_alignment.sh`, `CleanerRootService` + AIDL + `ParcelFileDescriptor` pipe streaming (`DirectFsWalker`, `BinaryWireCodec`, `RootBridgeClient` with bind timeout/recovery), and minimal Root Status / benchmark screen.
**Addresses:** Root environment detection & diagnostics; sub-10s native root scanning architecture; GitHub Actions CI signed APK pipeline.
**Avoids:** Pitfall 1 (no shell `rm`, `NOFOLLOW_LINKS` & `st_dev` invariants), Pitfall 2 (KernelSU/Magisk `FLAG_MOUNT_MASTER` & bind-hang timeout), Pitfall 9 (APK bloat & 16 KB ELF alignment), and Anti-Patterns 1–3 (Binder 1 MB limit, `su -c` spawns, FUSE walks).

### Phase 2: Safety Core, Persistence & Two-Phase Executor
**Rationale:** Zero-false-positive safety invariants, declarative rules, and the immutable `CleanPlan` dry-run/execute pipeline must exist before *any* scanner can propose or delete files.
**Delivers:** `ProtectedPathGuard` (shared deny/allow-list + SQLite sidecar protection), `SafeDeleteExecutor` (`uid=0` canonical/symlink/TOCTOU re-check), immutable `CleanPlan` / `RiskTier` domain models, Room DB (`WhitelistDao`, `AuditLogDao`, `MediaHashCacheDao`, `PendingPlanDao`), DataStore prefs, `RuleEngine` + `RiskScorer`, and `MediaStoreSyncBridge`.
**Addresses:** Safety-first 3-tier risk engine, exclusions/whitelists, and local deletion audit log foundation.
**Avoids:** Pitfall 3 (SQLite WAL/Keystore/running-app protection), Pitfall 4 (MediaStore reconciliation hook built into executor), and Technical Debt (declarative rules from day 1, not hardcoded `if/else`).

### Phase 3: Core Root Scanners, MediaStore Dedup & Material You UI
**Rationale:** Delivers a complete, daily-usable MVP cleaner (root cache, system junk, orphans, heavy/stale files, exact duplicates, and burst/similar photos) with transparent Dry-Run Diff UX before adding complex app-specific chat profiles or background automation.
**Delivers:** `AppCacheScanner`, `OrphanScanner` (all-user `pm` inventory + fail-closed sanity check), `StaleFileScanner`, `ExactDedupEngine` (size → 16–64 KB partial → full SHA-256), `PerceptualHashEngine` (`ImageDecoder` 64×64 EXIF-aware `dHash` + Laplacian variance sharpness + Room cache + burst bucketing), Material You Dashboard, live throttled scan progress, Dry-Run Diff Review, and visual Duplicate/Burst picker UI.
**Addresses:** Deep app cache & system junk cleaner, orphan finder, exact duplicates, similar/burst photo grouping with sharpest-keeper, heavy/stale file finder, dry-run preview & one-tap clean.
**Avoids:** Pitfall 5 (multi-user / Dual Apps `user 999` orphan false positives), Pitfall 4 (verify zero ghost tiles in Gallery/Photo Picker), and Pitfall 7 (OOMs, EXIF orientation mismatches, $O(N^2)$ scan blowouts).

### Phase 4: Smart Chat & Social Media Triage
**Rationale:** Chat bloat (Telegram, WhatsApp, Zalo, Messenger) is the #1 storage hog on target devices, but carries the highest irreversible data-loss risk. Layering it onto the already-verified Rule Engine and Review UI keeps rules inspectable and easy to fixture-test per app.
**Delivers:** Declarative `AppMediaProfile` JSON/Kotlin rulesets for Telegram, WhatsApp (both `Android/media` and legacy `/sdcard/WhatsApp`), Zalo, and Messenger, explicit cloud-vs-local-only badges in UI, and per-app fixture tests protecting undated `msgstore.db.crypt*`, Zalo `files/Pictures`/`Voice`/`databases/`, and Telegram `Pictures/Telegram` / Secret Chats.
**Addresses:** App-aware chat & social bloat triage (key differentiator).
**Avoids:** Pitfall 6 (irrecoverable chat media & backup deletion).

### Phase 5: Tiered WorkManager Scheduler & Power-User Controls
**Rationale:** Background automation should only be enabled after all rules, risk tiers, and safety invariants have been validated through interactive dry-run use.
**Delivers:** `ScheduledCleanWorker` (`LOW`-risk quiet auto-clean + `PendingPlanDao` persistence + deep-linked notification for `MEDIUM`/`HIGH` review), root `cmd deviceidle whitelist +<pkg>` helper + HyperOS Autostart/Battery setup checklist + >48h staleness warning, custom app/path whitelist manager, detailed storage breakdown drilldown, and read-only Rule Inspector UI.
**Addresses:** Tiered automated scheduled cleanup, rule inspector, full whitelist UX, and audit history viewer.
**Avoids:** Pitfall 8 (silent Doze & Xiaomi HyperOS PowerKeeper/Greezer starvation).

### Phase Ordering Rationale

- **I/O boundary → Safety → Scanners → Intelligence → Automation:** Every phase is independently testable on a rooted device and enforces strict invariants before expanding blast radius.
- **Pitfall-driven sequencing:** Symlink/injection/namespace/APK-size safeguards are locked in Phase 1; SQLite/TOCTOU/multi-user safeguards in Phase 2–3; local-only chat protections in Phase 4; OEM Doze resilience in Phase 5.
- **Fast MVP milestone:** Completing Phase 3 already replaces basic SD Maid SE and OEM cleaner workflows; Phases 4–5 add the standout differentiators.

### Research Flags

Phases likely needing targeted device validation or deeper research during planning:
- **Phase 1:** Verify `libsu` `6.0.0` `RootService` binding with `FLAG_MOUNT_MASTER` on the target KernelSU setup (specifically with Umount modules / App Profile enabled) and confirm AGP `9.5.3` + `compose-bom:2026.12.00` + KSP `2.3.14` resolution in GitHub Actions CI.
- **Phase 4:** Inspect exact directory trees on the target device for installed versions of Zalo (`com.zing.zalo`), WhatsApp (`com.whatsapp`), Telegram (`org.telegram.messenger`), and Messenger (`com.facebook.orca`) before finalizing rule paths and risk tiers.
- **Phase 5:** Test `ScheduledCleanWorker` overnight on the target Android 15/16 HyperOS device to confirm Doze whitelist + Autostart behavior.

Phases with well-documented standard patterns (skip separate research-phase):
- **Phase 2:** Room, DataStore, declarative rule evaluation, `Os.lstat()`, and `MediaScannerConnection.scanFile()` are standard, thoroughly documented patterns.
- **Phase 3:** Size → partial → full SHA-256 dedup, `ImageDecoder` downsampling, 64-bit `dHash`, and Compose Material 3 list/review screens follow well-established Android patterns (just benchmark on a real 10k+ photo library).

## Confidence Assessment

| Area | Confidence | Notes |
|------|------------|-------|
| Stack | HIGH | Verified against official AndroidX/AGP/Compose BOM `2026.12.00`, `libsu` `6.0.0`, Room `2.8.5`, WorkManager `2.12.0`, Coil `3.7.0`, and GitHub Actions docs. |
| Features | HIGH | Cross-referenced against SD Maid 2/SE docs/issues, CleanSweep, OEM HyperOS cleaner limitations, and regional chat app behavior. |
| Architecture | HIGH | Grounded in `libsu` `RootService` architecture, AOSP FUSE Passthrough / MediaProvider behavior, Android 1 MB Binder limit, and 64 KB pipe semantics. |
| Pitfalls | HIGH | Backed by real issue trackers (`libsu` #157/#210, KernelSU #1354, SD Maid SE CorpseFinder multi-user fixes), SQLite corruption docs, Android 16 KB page-size docs, and HyperOS PowerKeeper analyses. |

**Overall confidence:** HIGH

### Gaps to Address

- **Exact on-device chat app directory trees (Zalo / Telegram / WhatsApp / Messenger):** App updates periodically move cache/media subdirectories; verify live paths via root shell during Phase 4 before locking rule defaults.
- **`libsu` `6.0.0` + KernelSU fork behavior:** Confirm whether the target KernelSU build hits `:root:0` helper issues or needs fallback when `FLAG_MOUNT_MASTER` is passed; validate in Phase 1.
- **Release APK size with Compose `2026.12.00` + Room + Coil 3:** Estimated ~3.5–6 MB post-R8, well under 10 MB, but must be measured directly by the Phase 1 CI size gate.
- **10k+ photo cold vs. warm scan benchmark:** Verify exact sub-10s warm scan timing and `< 150 MB` peak heap on the target device in Phase 3; adjust `dHash` / partial-hash buffer sizes (16 KB vs. 64 KB) if profiling shows a bottleneck.

## Sources

### Primary (HIGH confidence)
- `topjohnwu/libsu` (`6.0.0`, `RootService`, `FLAG_MOUNT_MASTER`, issues #157/#210) — https://github.com/topjohnwu/libsu and https://github.com/topjohnwu/libsu/releases
- Android Developers — AGP `9.5.3` / Compose BOM `2026.12.00` / Room `2.8.5` / WorkManager `2.12.0` / DataStore `1.3.0` / Navigation 3 `1.2.2` / 16 KB page sizes / SQLite WAL — https://developer.android.com/develop/ui/compose/bom , https://developer.android.com/build/releases/agp-9-0-0-release-notes , https://developer.android.com/guide/practices/page-sizes , https://www.sqlite.org/howtocorrupt.html
- AOSP FUSE Passthrough & MediaProvider root bypass — https://source.android.com/docs/core/storage/fuse-passthrough
- KernelSU official docs & issue #1354 — https://kernelsu.org/ and https://github.com/tiann/KernelSU/issues/1354
- SD Maid 2/SE docs & repository — https://github.com/d4rken-org/sdmaid-se and https://sdmse.darken.eu/
- Google Issue Tracker #287713643 (`material-icons-extended` R8 bloat) & Coil 3 releases — https://issuetracker.google.com/issues/287713643 and https://github.com/coil-kt/coil/releases
- GitHub Actions (`gradle/actions/setup-gradle@v6`, `actions/setup-java@v6`, `actions/checkout@v7`) — https://github.com/gradle/actions

### Secondary (MEDIUM confidence)
- CleanSweep open-source photo deduplicator — https://github.com/loopotto/CleanSweep
- Xiaomi HyperOS `com.miui.powerkeeper` / Greezer throttling — https://proandroiddev.com/beyond-doze-building-reliable-background-execution-on-modern-android-including-oem-realities-5fa0a6e05672 and https://xiaomifirmware.com/guides-and-tips/what-is-powerkeeper-com-miui-powerkeeper-hyperos/
- WhatsApp `msgstore`, Telegram & Zalo storage paths — https://belkasoft.com/android-whatsapp-forensics-analysis and https://www.thegioididong.com/tin-tuc/cach-xoa-bo-nho-dem-tren-zalo-1548184

---
*Research completed: 2026-12-17*
*Ready for roadmap: yes*
