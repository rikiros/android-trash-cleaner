# Requirements: Android Trash Cleaner

**Defined:** 2026-12-17
**Core Value:** Reclaim meaningful storage quickly and safely with zero false positives — never touching protected app data, logins, or kept media.

## v1 Requirements

Requirements for initial release. Each maps to roadmap phases.

### Root Foundation & Build

- [ ] **ROOT-01**: User sees verified KernelSU / Magisk root status, mount-namespace health, and `libsu` `RootService` binding on launch, with actionable diagnostics if root is denied or misconfigured
- [ ] **ROOT-02**: User can run a full storage scan via a persistent `uid=0` `RootService` streaming over a pipe (no per-file `su -c` spawns), completing warm scans in under 10 seconds
- [ ] **ROOT-03**: Maintainer can build signed, R8-shrunk, 16 KB ELF-aligned release APKs via GitHub Actions CI with an automated `< 10 MB` APK size gate

### Root & System Cleaning

- [ ] **CLEAN-01**: User can scan and clear internal and external app caches (`/data/data/*/cache`, `code_cache`, `Android/data/*/cache`) while strictly excluding `databases/`, `shared_prefs/`, `files/`, and active SQLite WAL/SHM/journal sidecars
- [ ] **CLEAN-02**: User can scan and remove system and hidden junk (logs, ANR traces, tombstones, `.thumbnails`, `.trashed-*`, and temp files)
- [ ] **CLEAN-03**: User can detect and review orphaned app folders in `Android/data`, `Android/obb`, and `Android/media` verified across all Android users (`pm list packages --user all`) with a fail-closed core-package sanity check

### Media & Duplicate Intelligence

- [ ] **MEDIA-01**: User can find and clean exact duplicate files across `Downloads`, `DCIM`, and app folders via a 3-stage pipeline (byte size -> partial head/tail hash -> full SHA-256) backed by an incremental Room hash cache
- [ ] **MEDIA-02**: User can review grouped similar and burst photos detected via EXIF capture-time clustering and pure-Kotlin 64-bit `dHash`, with an automatic sharpest-keeper suggestion ranked by Laplacian variance
- [ ] **MEDIA-03**: User can find heavy and stale files using smart presets (large videos, old screenshots, leftover `.apk`/`.xapk` installers, and rarely-touched Downloads) surfaced strictly for manual review
- [ ] **MEDIA-04**: User sees accurate Gallery and Photo Picker state after cleaning shared media under `/data/media/0` via targeted `MediaStore` `scan_file` reconciliation (zero ghost thumbnails)

### Chat & Social Bloat Triage

- [ ] **CHAT-01**: User can clean Telegram and Messenger regenerable caches and temporary media while protecting saved gallery exports (`Pictures/Telegram`) and Secret Chat data
- [ ] **CHAT-02**: User can clean safe Zalo cache folders (`cacheimg`) while reviewing local-only Zalo received pictures and voice notes strictly as `HIGH`-risk items and protecting `/data/data/com.zing.zalo/databases/` and `Backup/recovery/`

### Safety, Dry-Run & UI

- [ ] **SAFE-01**: User sees every scan candidate classified into `LOW`, `MEDIUM`, or `HIGH` risk by a declarative rule engine with a human-readable reason explaining which rule matched
- [ ] **SAFE-02**: User can inspect a dry-run diff preview (item counts, reclaimable bytes, expandable paths) in a minimalist Material You UI before triggering one-tap clean, and can cancel any active scan immediately
- [ ] **SAFE-03**: App enforces zero-false-positive deletion invariants inside `uid=0` by re-checking `Os.lstat()` (`NOFOLLOW_LINKS`), canonical allow/deny-list guards, and `mtime`/`size` TOCTOU parity before unlinking any file

### Tiered Automation & Audit

- [ ] **AUTO-01**: User can configure a periodic WorkManager schedule (charging and idle constraints) that silently auto-cleans `LOW`-risk items only
- [ ] **AUTO-02**: User receives an actionable notification when a scheduled run finds `MEDIUM` or `HIGH`-risk items, deep-linking directly to the persisted dry-run review screen
- [ ] **AUTO-03**: User can inspect a local deletion audit log (timestamp, trigger, risk tier, freed bytes, file count, cleaned paths) and view Doze/HyperOS background setup guidance with a staleness warning if runs are delayed > 48 hours

## v2 Requirements

Deferred to future release. Tracked but not in current roadmap.

### Power-User Controls & Visibility

- **CTRL-01**: User can configure custom app-package and path/glob whitelists persisted locally and enforced across manual and scheduled runs
- **CTRL-02**: User can view a detailed Material You storage breakdown drilldown (Apps, Media, Chat Bloat, Junk, System)
- **CTRL-03**: User can inspect all built-in app-aware rules, path patterns, and risk tiers in a read-only Rule Inspector and toggle individual rules
- **CTRL-04**: User can import and export custom JSON cleaner rules

### Expanded Chat & Media Features

- **CHAT-03**: User can triage WhatsApp media across `Android/media/com.whatsapp/WhatsApp/` and legacy `/sdcard/WhatsApp/` while strictly protecting undated `msgstore.db.crypt*` and backups
- **MEDIA-05**: User can triage heavy/stale media and photo bursts using a swipe-to-triage gesture UI
- **MEDIA-06**: User can route shared-storage media deletions through Android 11+ System Trash (30-day quarantine toggle)
- **MEDIA-07**: User can detect near-duplicate videos via keyframe perceptual hashing

### Advanced Insights & Multi-Profile

- **INSG-01**: User can view per-app cache growth trends and top storage offenders from accumulated audit history
- **PROF-01**: User can deep-clean secondary Android profiles and Dual Apps (`/data/user/10`, `/data/user/999`) beyond safe orphan exclusion

## Out of Scope

Explicitly excluded. Documented to prevent scope creep.

| Feature | Reason |
|---------|--------|
| Non-root / Shizuku / Accessibility Service fallback | High complexity, fragile per-ROM/HyperOS UI selectors, blocked on Android 16, and bloats APK beyond 10 MB |
| RAM booster / task killer / battery saver | Counterproductive on modern Android LMK and outside real storage reclamation |
| Auto-deleting `MEDIUM` or `HIGH`-risk items in background | Single false positive on personal media or chat files destroys user trust |
| Blind empty-folder cleaner | Breaks apps and `.nomedia` sentinel directories; only clean verified uninstalled app orphans |
| Destructive media re-encoding / compression | Degrades originals, strips EXIF/HDR metadata, and bloats APK with FFmpeg/codecs |
| `/data/dalvik-cache` or ART package cache wiping | Causes 5–15 min boot recompilation and immediately regenerates identical storage |
| Cloud accounts, ads, telemetry, or analytics SDKs | Personal offline-first tool; violates zero-bloat and privacy constraints |
| On-device Termux ARM64 compilation | Avoids ARM64 `aapt2` workarounds and 3–5 GB of local SDK storage; GitHub Actions CI handles builds |

## Traceability

Which phases cover which requirements. Updated during roadmap creation.

| Requirement | Phase | Status |
|-------------|-------|--------|
| ROOT-01 | Phase 1 | Gaps Found |
| ROOT-02 | Phase 1 | Gaps Found |
| ROOT-03 | Phase 1 | Gaps Found |
| CLEAN-01 | Phase 2 | Pending |
| CLEAN-02 | Phase 2 | Pending |
| CLEAN-03 | Phase 2 | Pending |
| MEDIA-01 | Phase 3 | Pending |
| MEDIA-02 | Phase 3 | Pending |
| MEDIA-03 | Phase 3 | Pending |
| MEDIA-04 | Phase 3 | Pending |
| CHAT-01 | Phase 4 | Pending |
| CHAT-02 | Phase 4 | Pending |
| SAFE-01 | Phase 2 | Pending |
| SAFE-02 | Phase 2 | Pending |
| SAFE-03 | Phase 2 | Pending |
| AUTO-01 | Phase 5 | Pending |
| AUTO-02 | Phase 5 | Pending |
| AUTO-03 | Phase 5 | Pending |

**Coverage:**
- v1 requirements: 18 total
- Mapped to phases: 18
- Unmapped: 0

---
*Requirements defined: 2026-12-17*
*Last updated: 2026-12-18 after roadmap creation*
