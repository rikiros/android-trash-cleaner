# Roadmap: Android Trash Cleaner

## Overview

Android Trash Cleaner is built as five vertical MVP slices that move from a verified root IPC and CI backbone to a complete, safe daily cleaner, then layer on media deduplication, app-aware chat bloat triage, and tiered background automation. Every slice delivers an installable, verifiable user capability while enforcing zero-false-positive safety invariants and a sub-10-second, `< 10 MB` native Android footprint.

## Phases

**Phase Numbering:**
- Integer phases (1, 2, 3): Planned milestone work
- Decimal phases (2.1, 2.2): Urgent insertions (marked with INSERTED)

Decimal phases appear between their surrounding integers in numeric order.

- [x] **Phase 1: Root IPC Backbone & Signed CI Build** - Verified KernelSU/Magisk root binding, streaming `uid=0` scan pipe, and automated `< 10 MB` signed APK CI (completed 2026-12-19)
- [ ] **Phase 2: Safe Dry-Run Cleaning Engine & Core Root Cleaners** - Declarative risk engine, zero-false-positive `uid=0` deletion guards, Material You dry-run UI, and app cache, system junk, and orphan cleaners
- [ ] **Phase 3: Media Intelligence, Deduplication & MediaStore Sync** - Incremental 3-stage exact dedup, burst/similar photo grouping with sharpest-keeper scoring, heavy/stale presets, and ghost-free MediaStore sync
- [ ] **Phase 4: Chat & Social Media Bloat Triage** - App-aware Telegram, Messenger, and Zalo media/cache triage protecting local-only files, databases, and backups
- [ ] **Phase 5: Tiered Scheduled Automation & Deletion Audit** - Silent `LOW`-risk WorkManager schedules, actionable `MEDIUM`/`HIGH` review notifications, deletion audit log, and Doze/HyperOS health guidance

## Phase Details

### Phase 1: Root IPC Backbone & Signed CI Build
**Goal:** Maintainer builds a signed, `< 10 MB`, 16 KB-aligned release APK via CI and user launches it on a rooted device to verify KernelSU/Magisk root health and run a sub-10s streaming root scan.
**Mode:** mvp
**Depends on:** Nothing (first phase)
**Requirements:** ROOT-01, ROOT-02, ROOT-03
**Success Criteria** (what must be TRUE):
  1. Pushing to GitHub Actions produces a signed, R8-shrunk, 16 KB ELF-aligned release APK that passes an automated `< 10 MB` size gate.
  2. Launching the app on a rooted device displays verified KernelSU/Magisk root status, mount-namespace health (`FLAG_MOUNT_MASTER`), and `libsu` `RootService` binding status.
  3. When root is denied, revoked, or mount-namespace binding fails, the user sees actionable diagnostics distinguishing root denial from service/namespace misconfiguration.
  4. Triggering a full storage scan streams entries from a persistent `uid=0` `RootService` over a pipe without per-file `su -c` spawns and completes warm scans in under 10 seconds.
**Plans:** 3/3 plans complete
- [x] 01-01-PLAN.md
- [x] 01-02-PLAN.md
- [x] 01-03-PLAN.md

### Phase 2: Safe Dry-Run Cleaning Engine & Core Root Cleaners
**Goal:** User can safely scan, inspect in a risk-tiered Material You dry-run diff, and one-tap clean app caches, system junk, and verified multi-user orphaned folders with zero false positives.
**Mode:** mvp
**Depends on:** Phase 1
**Requirements:** SAFE-01, SAFE-02, SAFE-03, CLEAN-01, CLEAN-02, CLEAN-03
**Success Criteria** (what must be TRUE):
  1. Every scan candidate is labeled `LOW`, `MEDIUM`, or `HIGH` risk by a declarative rule engine with a human-readable explanation of which rule matched.
  2. User can inspect a dry-run diff preview (item counts, reclaimable bytes, expandable paths) in a minimalist Material You UI before triggering one-tap clean, and can cancel any active scan immediately.
  3. User can clear internal and external app caches (`/data/data/*/cache`, `code_cache`, `Android/data/*/cache`) and system/hidden junk (logs, ANR traces, tombstones, `.thumbnails`, `.trashed-*`, temp files) while `databases/`, `shared_prefs/`, `files/`, and active SQLite WAL/SHM/journal sidecars remain untouched.
  4. User can review orphaned app folders in `Android/data`, `Android/obb`, and `Android/media` verified against all Android users (`pm list packages --user all`), with orphan detection failing closed if core system packages are missing.
  5. Before unlinking any file inside `uid=0`, the executor re-verifies `Os.lstat()` (`NOFOLLOW_LINKS`), canonical allow/deny-list guards, and `mtime`/`size` parity, refusing to delete modified or symlink-redirected paths.
**Plans:** TBD

### Phase 3: Media Intelligence, Deduplication & MediaStore Sync
**Goal:** User can find and clean exact duplicates, similar/burst photos with sharpest-keeper suggestions, and heavy/stale files while keeping Gallery and Photo Picker free of ghost thumbnails.
**Mode:** mvp
**Depends on:** Phase 2
**Requirements:** MEDIA-01, MEDIA-02, MEDIA-03, MEDIA-04
**Success Criteria** (what must be TRUE):
  1. User can discover and clean exact duplicate files across `Downloads`, `DCIM`, and app folders via size -> partial head/tail hash -> full SHA-256 matching, with repeat scans reusing cached hashes from Room.
  2. User can review grouped similar and burst photos (clustered by EXIF capture time and 64-bit `dHash`) with an automatic sharpest-keeper suggestion ranked by Laplacian variance.
  3. User can browse heavy and stale files via smart presets (large videos, old screenshots, leftover `.apk`/`.xapk` installers, rarely-touched Downloads) surfaced strictly for manual review.
  4. After deleting shared media under `/data/media/0`, Android Gallery and Photo Picker reflect the removals accurately with zero ghost thumbnails via targeted `MediaStore` `scan_file` reconciliation.
**Plans:** TBD

### Phase 4: Chat & Social Media Bloat Triage
**Goal:** User can safely reclaim storage from Telegram, Messenger, and Zalo caches while protecting local-only chat media, databases, backups, and Secret Chat data.
**Mode:** mvp
**Depends on:** Phase 3
**Requirements:** CHAT-01, CHAT-02
**Success Criteria** (what must be TRUE):
  1. User can scan and clean Telegram and Messenger regenerable caches and temporary media while saved gallery exports (`Pictures/Telegram`) and Secret Chat data remain excluded and untouched.
  2. User can clean safe Zalo cache folders (`cacheimg`) while local-only Zalo received pictures and voice notes appear strictly as `HIGH`-risk review items.
  3. Zalo databases (`/data/data/com.zing.zalo/databases/`) and recovery backups (`Backup/recovery/`) are hard-protected and never surfaced for deletion.
**Plans:** TBD

### Phase 5: Tiered Scheduled Automation & Deletion Audit
**Goal:** User can enable hands-free periodic `LOW`-risk auto-cleaning, review `MEDIUM`/`HIGH`-risk findings from actionable notifications, and audit every deletion with OEM background health visibility.
**Mode:** mvp
**Depends on:** Phase 4
**Requirements:** AUTO-01, AUTO-02, AUTO-03
**Success Criteria** (what must be TRUE):
  1. User can configure a periodic WorkManager schedule (charging and idle constraints) that silently auto-cleans `LOW`-risk items only and never auto-deletes `MEDIUM` or `HIGH`-risk items.
  2. When a scheduled run finds `MEDIUM` or `HIGH`-risk items, the user receives an actionable notification that deep-links directly into the persisted dry-run review screen.
  3. User can inspect a local deletion audit log showing timestamp, trigger, risk tier, freed bytes, file count, and cleaned paths for both manual and scheduled runs.
  4. User can view Doze/HyperOS background setup guidance in-app and sees a staleness warning if scheduled runs have been delayed for more than 48 hours.
**Plans:** TBD

## Progress

**Execution Order:**
Phases execute in numeric order: 1 -> 2 -> 3 -> 4 -> 5

| Phase | Plans Complete | Status | Completed |
|-------|----------------|--------|-----------|
| 1. Root IPC Backbone & Signed CI Build | 3/3 | Complete    | 2026-12-19 |
| 2. Safe Dry-Run Cleaning Engine & Core Root Cleaners | 0/0 | Not started | - |
| 3. Media Intelligence, Deduplication & MediaStore Sync | 0/0 | Not started | - |
| 4. Chat & Social Media Bloat Triage | 0/0 | Not started | - |
| 5. Tiered Scheduled Automation & Deletion Audit | 0/0 | Not started | - |
