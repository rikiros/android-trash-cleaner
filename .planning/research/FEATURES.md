# Feature Research

**Domain:** Native Android Root-Powered Storage & Media Cleaner (KernelSU / Magisk)
**Researched:** 2026-12-17
**Confidence:** HIGH

## Feature Landscape

### Table Stakes (Users Expect These)

Features users assume exist in any credible root-powered Android cleaner. Missing these makes the tool feel incomplete compared to SD Maid SE or built-in ROM cleaners.

| Feature | Why Expected | Complexity | Notes |
|---------|--------------|------------|-------|
| Root environment detection & permission check (KernelSU / Magisk) | App cannot function without verified `su` access; users expect clear status and failure diagnostics | LOW | Verify `su` availability, root manager type, and mounted `/data/data` visibility on launch; fail gracefully with actionable instructions if denied |
| Deep app cache cleaner (`/data/data/*/cache`, `code_cache`, `Android/data/*/cache`) | Primary reason power users install a root cleaner—bypasses Android 13–16 Scoped Storage and slow Accessibility Service UI clicking | MEDIUM | Root allows direct `rm` on private/external cache dirs in milliseconds instead of per-app Settings automation; must strictly target `cache/` and `code_cache/` and never touch `databases/`, `shared_prefs/`, or `files/` |
| System & hidden junk cleaner (logs, tombstones, ANR traces, thumbnails, `.trash`, temp files) | Standard baseline of SD Maid SE (`SystemCleaner`) and OEM cleaners | LOW | Target `/data/anr`, `/data/tombstones`, `/data/system/dropbox` (optional/guarded), `.thumbnails`, `*.tmp`, `*.log`, and gallery `.trashed-*` leftovers |
| Orphaned app remnant finder (CorpseFinder equivalent) | Uninstalled apps leave behind gigabytes in `Android/data`, `Android/obb`, `Android/media`, and `/data/data` | MEDIUM | Cross-check directory package names against `pm list packages` / `PackageManager` across all users/profiles; **must validate package inventory sanity** (e.g., verify core `android` package is present) to prevent false-positive wipes on restricted/faked inventories |
| Exact duplicate file detection | Baseline storage hygiene across `Downloads`, `DCIM`, and messaging folders | MEDIUM | Multi-stage pipeline: group by exact byte size → partial head/tail hash (e.g., 4–16 KB) → full SHA-256/BLAKE3 hash only on collisions. Avoids reading multi-GB files unnecessarily and keeps full scan under 10s |
| Dry-run preview & reclaimable size summary before deletion | Safety-first expectation; users will not trust a root cleaner that deletes blindly | LOW | Show exact item count, total reclaimable bytes, expandable category/file list, and clear diff of what will be removed vs. kept before executing `rm` |
| Exclusions / Whitelists (by app package and custom path/glob) | Power users always have specific apps (e.g., local-only games, Termux, Termux chroots, Offline maps) or folders they never want touched | LOW | Persist user whitelist rules locally; enforce whitelist check inside the core scan/delete engine (not only in UI) so scheduled runs honor them identically |
| Fast, cancellable scan progress & one-tap clean | Core UX expectation and explicit constraint (sub-10s full scan, zero UI lag) | LOW | Stream per-category progress via Kotlin Coroutines/Flow; support instant cancellation and one-tap clean for pre-selected Low-Risk items |
| Material You UI with clear storage breakdown | Modern native Android feel; users need to see *where* space is going (Apps, Media, Chat Bloat, Junk, System) | MEDIUM | Minimalist Jetpack Compose + Material 3 dynamic color UI; fast top-level storage breakdown without bloating APK size (< 10 MB) |

### Differentiators (Competitive Advantage)

Features that directly solve the pain points of SD Maid SE, OEM cleaners, and standalone photo deduplicators, aligned with the Core Value (*reclaim meaningful storage quickly and safely with zero false positives*).

| Feature | Value Proposition | Complexity | Notes |
|---------|-------------------|------------|-------|
| Safety-first 3-tier risk engine (Low / Medium / High) with rule explainability | Replaces opaque "clean everything" checkboxes with transparent risk scoring and per-item rationale (*why* a file was flagged and *which rule* matched) | MEDIUM | **Low Risk:** regenerable caches, thumbnails, logs, exact duplicates (non-keeper). **Medium Risk:** chat cached media, old screenshots, leftover APKs, burst non-keepers. **High Risk:** large videos, stale Downloads, orphaned app folders with user data. Every item exposes its matching rule for inspection |
| Tiered automated scheduled cleanup (silent Low-Risk + notification review for Medium/High) | True set-and-forget hygiene without risking personal files; SD Maid SE's scheduler either runs everything enabled or requires manual runs | MEDIUM | WorkManager periodic job (charging + idle + battery-not-low constraints). Silently cleans Low-Risk items, logs reclaimed bytes, and posts an actionable notification (*"1.4 GB Medium/High-risk items ready for review"*) opening directly to a one-tap review diff |
| App-aware chat & social bloat triage (Telegram, WhatsApp, Zalo, Messenger) | Targets the #1 real-world storage hog on phones in Vietnam/SEA and globally, with app-specific safety knowledge | HIGH | **Telegram** (`Android/data/org.telegram.messenger/cache`, `files/Telegram *`): cloud-backed, safe to purge cached media. **WhatsApp** (`Android/media/com.whatsapp/WhatsApp/Media/`): local-first, distinguish `Sent/` copies & forwarded videos from originals; **never** touch `Databases/` or `Backups/`. **Zalo** (`Android/data/com.zing.zalo/cache/zalo/cacheimg`, `files/zalo/picture`, `Voice`): separate safe cache from local media; **never** touch `/data/data/com.zing.zalo/databases/` or `Backup/recovery/`. **Messenger** (`com.facebook.orca`): target app cache and auto-saved duplicates |
| Similar & burst photo grouping with **sharpest-keeper** suggestion | Mainstream Android deduplicators only pick keepers by newest/oldest/largest file size; sharpness scoring picks the actual best shot in a burst | HIGH | Group photos by capture timestamp window (bursts, e.g., ≤ 5s apart) + on-device perceptual hash (dHash/pHash with Hamming distance threshold). Rank keeper using Laplacian variance / gradient sharpness score + resolution tie-breaker. Cache perceptual hashes & sharpness scores in local SQLite keyed by `(path, mtime, size)` so repeat scans finish in < 2s |
| Heavy & stale file finder with smart presets | Surfaces forgotten multi-GB space hogs that generic cache cleaners completely miss | LOW | Built-in smart filters: large videos (> 50/100 MB), old screenshots (> 30/90 days), leftover `.apk`/`.xapk` installers in `Downloads`, and untouched `Downloads` files (> 60 days). Always categorized as Medium/High risk (review-only) |
| Sub-10s native root scanning architecture (persistent root shell + hash cache) | Noticeably faster than SD Maid SE (which carries Accessibility/Shizuku/multi-ROM abstraction overhead) | MEDIUM | Keep a single persistent `su` shell session (libsu) or lightweight native helper for batch `stat`/directory traversal instead of spawning a new `su` process per directory; combine with incremental MediaStore + SQLite hash cache |
| Rule inspector & local deletion audit log | Power-user trust and debuggability—inspect every built-in app rule, path pattern, and risk tier, plus see exact history of what automated/manual runs deleted | LOW | Read-only inspector for built-in app-aware rules + toggle per rule; local ring-buffered history of cleaned runs (timestamp, tier, bytes freed, file count, expandable paths) |
| Trash/Quarantine safety net for Medium/High media (Android Trash or short-lived staging) | Extra peace of mind when deleting user media (bursts, chat media, downloads) | MEDIUM | Route non-root shared-storage media deletions through Android 11+ `MediaStore.createTrashRequest` (30-day OS recycle bin) where appropriate, or offer optional permanent delete for immediate space reclamation with explicit confirmation |

### Anti-Features (Commonly Requested, Often Problematic)

Features that look appealing on paper or appear in Play Store cleaners, but actively hurt reliability, safety, performance, or the < 10 MB footprint.

| Feature | Why Requested | Why Problematic | Alternative |
|---------|---------------|-----------------|-------------|
| RAM booster / Task killer / "CPU Cooler" / Battery saver | Common in mainstream Play Store cleaners and OEM Security apps | Counterproductive on modern Android (LMK manages RAM; killing apps forces cold restarts and *increases* battery drain and lag); pure snake oil | Explicitly out of scope; focus 100% on real persistent storage reclamation |
| Non-root Accessibility Service (ACS) UI-clicker fallback | Allows running on unrooted phones like SD Maid SE | Massive complexity, fragile per-ROM/per-language UI selectors (especially broken on MIUI/HyperOS and blocked on Android 16), painfully slow, and triggers antivirus heuristics | Target KernelSU / Magisk root exclusively in v1; clean, fast, deterministic filesystem operations |
| Auto-deleting Medium/High-risk items in background schedules | "Fully automatic" sounds convenient | One false positive on a WhatsApp video, Zalo voice note, or downloaded document permanently destroys user trust and violates the zero-false-positives core value | Tiered automation: auto-clean Low-Risk only; notify for one-tap manual review of Medium/High-Risk |
| Blind "Empty Folder Cleaner" | Feels tidy and is standard in older cleaners | Many Android apps, games, and ROM services rely on empty sentinel directories or `.nomedia` marker folders; deleting them causes app crashes, re-indexing storms, or gallery pollution | Only remove empty directories when they belong to a verified uninstalled app (CorpseFinder) or known temp path |
| Destructive media re-encoding / compression (like SD Maid SE "Media Squeeze") | Reclaims space without deleting photos/videos | Slow, CPU/battery intensive, strips EXIF/HDR/motion-photo metadata, degrades quality permanently, and bloats APK with FFmpeg/media codecs (violating < 10 MB constraint) | Surface large videos & burst duplicates for user review rather than re-encoding originals |
| Cloud-backed rule syncing, accounts, ads, or analytics SDKs | Standard in commercial apps for monetization and telemetry | Violates privacy, adds network permissions/latency, bloats APK size, and adds background wakeups | 100% offline, zero-network app with versioned local rule definitions bundled in APK |
| Root-level deletion of `/data/dalvik-cache` or `/data/system/package_cache` | Old XDA/forum habit for "deep cleaning" | Forces full ART dexopt recompilation on next boot (5–15 min bootloop-like delay, heavy battery/thermal hit) and immediately regenerates the exact same storage | Never touch Dalvik/ART cache or system package caches; stick to regenerable app caches and verified orphans |

## Feature Dependencies

```
[Root Shell Engine (libsu / KernelSU / Magisk)]
    ├──required-by──> [Deep App Cache Cleaner]
    ├──required-by──> [System & Hidden Junk Cleaner]
    ├──required-by──> [Orphaned App Remnant Finder]
    └──required-by──> [Chat & Social Bloat Triage (Android/data & /data/data)]

[Rule Engine & Risk-Tier Classifier (Low / Med / High)]
    ├──requires──> [Exclusions / Whitelist Store]
    ├──required-by──> [Dry-Run Preview & Diff UI]
    ├──required-by──> [Rule Inspector]
    └──required-by──> [Tiered Automated Scheduler]

[Incremental File & Hash Cache (SQLite)]
    ├──required-by──> [Exact Duplicate Detector (Size → Partial → Full Hash)]
    └──required-by──> [Similar & Burst Photo Grouping (pHash + Sharpness)]

[Dry-Run Preview & Diff UI]
    ├──enhances──> [One-Tap Clean]
    └──required-by──> [Notification One-Tap Review (from Scheduler)]

[Tiered Automated Scheduler]
    ├──requires──> [Rule Engine & Risk-Tier Classifier]
    ├──requires──> [Exclusions / Whitelist Store]
    └──requires──> [Local Deletion Audit Log]

[MediaStore / Trash Integration] ──enhances──> [Similar & Burst Photo Grouping]
[Non-Root ACS Fallback] ──conflicts──> [Sub-10s Scan & <10 MB Lean Footprint]
```

### Dependency Notes

- **Root Shell Engine is the foundation:** All deep cleaners (app cache, system junk, orphans, and Android 13–16 `Android/data` chat folders for Telegram/Zalo) depend on a fast, persistent root shell session. Build and benchmark this first.
- **Rule Engine + Whitelist must precede both UI and Scheduler:** Risk-tier classification (`Low` / `Medium` / `High`) and whitelist filtering must live in the domain layer—not in ViewModels—so manual scans, dry-run previews, and WorkManager scheduled runs share identical safety guarantees.
- **SQLite Hash Cache unlocks sub-10s media scans:** Computing full SHA-256 and perceptual hashes + Laplacian sharpness from scratch on thousands of photos would violate the sub-10s constraint. Keying cached hashes by `(path, size, mtime)` makes repeat scans nearly instantaneous.
- **Dry-Run Preview is required before Tiered Scheduler:** The scheduler's Medium/High-risk notification must deep-link directly into the same Dry-Run Review Diff screen so users can inspect and approve/reject flagged items in one tap.
- **Orphaned App Finder requires Package Inventory Sanity Check:** Before flagging any folder as an orphan, the engine must verify the installed package list from `pm list packages` is non-empty and contains system anchor packages (e.g., `android`, `com.android.systemui`) to eliminate the CorpseFinder false-positive class.

## MVP Definition

### Launch With (v1)

Everything required to replace SD Maid SE and ROM cleaners on a personal rooted phone while delivering the core safety and speed promise.

- [ ] **Persistent Root Shell Engine (KernelSU / Magisk)** — Foundation for fast, reliable `/data/data` and `Android/data` access.
- [ ] **Safety-First Rule Engine & Risk Tiers (Low / Medium / High) + Whitelists** — Core differentiator; enforces zero-false-positives across all scanners.
- [ ] **Deep App Cache, System Junk & Orphaned Remnant Cleaners** — Table-stakes root cleaning with package-inventory sanity checks.
- [ ] **Smart Chat & Social Bloat Triage (Telegram, WhatsApp, Zalo, Messenger)** — High-value real-world storage reclamation with app-aware safe/unsafe path boundaries.
- [ ] **Exact Duplicate Detector (Size → Partial → Full Hash + SQLite Cache)** — Fast, deterministic duplicate removal across `Downloads`, `DCIM`, and chat folders.
- [ ] **Similar & Burst Photo Grouping with Sharpest-Keeper Suggestion** — Core media differentiator using timestamp clustering + perceptual hash + sharpness scoring.
- [ ] **Heavy & Stale File Finder** — Smart presets for large videos, old screenshots, leftover APKs, and stale Downloads.
- [ ] **Material You UI: Storage Breakdown, Dry-Run Diff Preview, Rule Inspector & One-Tap Clean** — Fast, transparent review and execution UX.
- [ ] **Tiered Automated Scheduler (WorkManager)** — Quiet Low-Risk auto-clean + actionable notification for Medium/High-Risk review + audit log.
- [ ] **GitHub Actions CI Signed APK Pipeline** — Reproducible, lean (< 10 MB) builds without local ARM64 SDK overhead.

### Add After Validation (v1.x)

Features to add once v1 is running daily on the target rooted device and real storage patterns are validated.

- [ ] **Swipe-to-Triage Mode for Heavy/Stale Media & Bursts** — Trigger: if list-based review of old screenshots or large videos feels tedious during weekly cleanup.
- [ ] **Custom User-Defined Rules (JSON import/export)** — Trigger: if new regional/personal apps need custom cache/junk rules without rebuilding the APK.
- [ ] **Per-App Cache Growth Trend / "Top Offenders" Widget** — Trigger: after 2–4 weeks of audit logs accumulate, showing which apps regenerate the most junk.
- [ ] **Android System Trash / 30-Day Quarantine Toggle for Media** — Trigger: if users want an extra undo layer specifically for shared-storage photo/video deletions.

### Future Consideration (v2+)

Features to defer until v1 core is rock-solid.

- [ ] **Video Perceptual / Near-Duplicate Detection (keyframe hashing)** — High complexity and decode cost; exact hash + large-video finder covers 90% of video bloat in v1.
- [ ] **Multi-Profile / Work Profile / Dual-Apps (`/data/user/10`, `/data/user/999`) Deep Cleaning** — Useful on MIUI/HyperOS Dual Apps, but adds path-mapping complexity; verify single-user safety first.
- [ ] **Shizuku / Non-Root Mode** — Explicitly out of scope for v1 to keep APK < 10 MB and avoid dual-backend complexity.

## Feature Prioritization Matrix

| Feature | User Value | Implementation Cost | Priority |
|---------|------------|---------------------|----------|
| Persistent Root Shell Engine (KernelSU / Magisk) | HIGH | LOW | P1 |
| Risk-Tier Rule Engine + App/Path Whitelists | HIGH | MEDIUM | P1 |
| Deep App Cache + System Junk Cleaner | HIGH | LOW | P1 |
| Orphaned App Remnant Finder (with inventory sanity check) | HIGH | MEDIUM | P1 |
| Dry-Run Diff Preview + Material You Dashboard | HIGH | MEDIUM | P1 |
| Chat & Social Bloat Triage (Telegram, WhatsApp, Zalo, Messenger) | HIGH | HIGH | P1 |
| Exact Duplicate Detector (multi-stage hash + cache) | HIGH | MEDIUM | P1 |
| Heavy & Stale File Finder (videos, screenshots, APKs, Downloads) | HIGH | LOW | P1 |
| Similar & Burst Photo Grouping + Sharpest-Keeper | HIGH | HIGH | P1 |
| Tiered Automated Scheduler + Audit Log | HIGH | MEDIUM | P1 |
| Rule Inspector UI | MEDIUM | LOW | P1 |
| GitHub Actions CI Signed APK Build | HIGH | LOW | P1 |
| Swipe-to-Triage Media Review UI | MEDIUM | MEDIUM | P2 |
| Custom User Rule Import/Export (JSON) | MEDIUM | LOW | P2 |
| System Trash / Quarantine Toggle for Media | MEDIUM | MEDIUM | P2 |
| Multi-User / Dual-Apps (`/data/user/999`) Support | LOW | MEDIUM | P3 |
| Near-Duplicate Video Keyframe Hashing | LOW | HIGH | P3 |

**Priority key:**
- P1: Must have for v1
- P2: Should have, add in v1.x after validation
- P3: Nice to have, v2+ consideration

## Competitor Feature Analysis

| Feature | SD Maid 2/SE | Built-in OEM Cleaners (HyperOS / MIUI) | Photo Deduplicators (CleanSweep / Photodedupe) | Our Approach |
|---------|--------------|----------------------------------------|------------------------------------------------|--------------|
| Deep Root Cleaning (`/data/data`, orphans) | Full support (`AppCleaner`, `CorpseFinder`, `SystemCleaner`), but carries ACS/Shizuku abstraction overhead | Shallow cache cleaning only; cannot touch hidden root orphans; bundles ads/security bloat | None (shared storage media only) | Root-only persistent shell; direct, sub-10s traversal with package-inventory sanity guard |
| Scan & Clean Speed | Slower than SD Maid 1 due to multi-backend layer and thorough checks; ACS mode stalls on HyperOS | Fast on shallow paths, slow/annoying with interstitial animations | Fast with hash caching, but media-only | Sub-10s full scan via persistent `su` + SQLite `(path, mtime, size)` hash cache |
| Safety & Risk Transparency | Binary exclusions + CorpseFinder/SystemCleaner categories; no unified Low/Med/High risk scoring | Opaque "Trash" categories; frequently flags wanted files or pushes aggressive cleanups | Bit-distance labels & Recycle Bin restore, media-only | Unified 3-tier risk model (Low/Med/High) + dry-run diff + inspectable app-aware rules |
| Chat & Social Bloat (Telegram, WhatsApp, Zalo, Messenger) | Generic app caches; limited Zalo/regional app awareness | Basic WhatsApp/WeChat cleaner on some ROMs; poor Zalo/Telegram nuance | None (only sees public gallery folders) | First-class app-aware rules for Telegram, WhatsApp, Zalo, and Messenger with strict DB/backup protection |
| Exact & Burst/Similar Photos | Basic `Deduplicator` (exact + some similar), weak keeper selection | Minimal or cloud-upsell based | Exact + pHash + burst grouping, but keeper heuristic is newest/oldest/largest only | Exact multi-stage hash + burst/pHash grouping with **sharpest-keeper** (Laplacian variance) suggestion |
| Scheduled Automation | Periodic scheduler (runs selected tools automatically on interval + battery/charging conditions) | Push-notification nags to open Security app | None | Tiered WorkManager schedule: auto-clean Low-Risk quietly + one-tap review notification for Medium/High-Risk |
| APK Footprint & Privacy | Open-source, ad-free, ~15–25 MB with multi-backend tooling | Pre-installed system bloatware, telemetry, ads | Often freemium/ads (except FOSS like CleanSweep) | Ultra-lean native APK (< 10 MB), 100% offline, zero ads/trackers/analytics |

## Sources

- SD Maid 2/SE documentation & repository: https://sdmse.darken.eu/ , https://github.com/d4rken-org/sdmaid-se , https://sdmse.darken.eu/scheduler , https://github.com/d4rken-org/sdmaid-se/wiki/CorpseFinder
- CleanSweep (open-source Android offline gallery/duplicate cleaner): https://github.com/loopotto/CleanSweep
- Android messaging app storage & Scoped Storage architecture (WhatsApp `Android/media`, Telegram `Android/data`, Zalo `Android/data` & `/data/data/com.zing.zalo`, Messenger cache)
- SD Maid SE issue tracker & MIUI/HyperOS performance/CorpseFinder false-positive analysis (package-inventory validation in v1.7.3+, HyperOS Accessibility bottlenecks)

---
*Feature research for: Native Android Root-Powered Storage & Media Cleaner (KernelSU / Magisk)*
*Researched: 2026-12-17*
