# Android Trash Cleaner

## What This Is

A lightweight, fast, and smart native Android cleaning app built for rooted devices (KernelSU / Magisk). Designed as a personal tool first with a minimalist Material You UI and power-user controls, it pairs deep root-level junk and app-cache cleaning with intelligent media cleanup and tiered automated schedules.

## Core Value

Reclaim meaningful storage quickly and safely with zero false positives — never touching protected app data, logins, or kept media.

## Requirements

### Validated

(None yet — ship to validate)

### Active

- [ ] Native Android app (APK) with minimalist Material You UI, fast scan progress, clear risk tiers, and one-tap clean
- [ ] Root-level deep junk and app cache cleaner (KernelSU / Magisk): hidden `/data/data` caches, logs, thumbnails, and orphaned folders from uninstalled apps
- [ ] Exact duplicate file detection across Downloads, DCIM, and app folders via fast size/hash matching
- [ ] Similar and burst photo grouping using perceptual hashing with sharpest-keeper suggestion
- [ ] Smart triage for chat and social app bloat (Telegram, WhatsApp, Zalo, Messenger cached and received media)
- [ ] Heavy and stale file finder (large videos, old screenshots, leftover APKs, rarely-touched Downloads)
- [ ] Safety-first intelligence: app-aware rules, dry-run previews with clear diffs, and risk-tier scoring (low / medium / high)
- [ ] Tiered automated scheduled cleanups: auto-clean low-risk junk quietly and notify for one-tap review of medium/high-risk items
- [ ] Power-user controls: custom path and app whitelists, detailed storage breakdown, and rule inspection
- [ ] GitHub Actions CI workflow to build and package signed APKs

### Out of Scope

- Non-root / Shizuku / ADB fallback mode — v1 targets rooted (KernelSU / Magisk) devices directly to stay ultra-lean and avoid dual-backend complexity
- Play Store distribution, ads, analytics, or tracking SDKs — personal tool first, zero bloat
- On-device Termux ARM64 compilation — using GitHub Actions CI to avoid ARM64 `aapt2` issues and 3–5 GB of local SDK storage
- "RAM booster" / task killer / battery saver gimmicks — counterproductive on modern Android and outside real storage cleanup

## Context

- Built to replace existing Android cleaners (such as SD Maid SE and built-in ROM cleaners) that feel bloated or sluggish, rely on dumb rules that miss real junk or flag wanted files, and offer weak media cleanup.
- Primary target is a personal rooted Android phone (KernelSU / Magisk), developed from Termux and built via GitHub Actions CI.
- Chat and social apps specifically targeted for smart media triage include Telegram, WhatsApp, Zalo, and Messenger.

## Constraints

- **Performance**: Sub-10s full scan with zero UI lag — must feel noticeably faster than SD Maid SE
- **APK Size & Footprint**: Ultra-lean APK (< 10 MB) with minimal dependencies, zero trackers, and negligible idle battery/RAM
- **Safety**: Zero false positives — never delete protected app data, active logins, or kept media; clear dry-run diff before destructive actions
- **Privileges**: Root access (KernelSU / Magisk) — required for deep `/data/data` caches, logs, and orphaned app leftovers
- **Build Workflow**: GitHub Actions CI — reproducible signed APK builds without local ARM64 Android SDK setup

## Key Decisions

| Decision | Rationale | Outcome |
|----------|-----------|---------|
| Native Android app (APK) | Clean Material You UI, one-tap scan/clean, and native notifications for tiered review | — Pending |
| Root-only (KernelSU / Magisk) for v1 | Full `/data/data` and orphan access without dual-backend bloat | — Pending |
| Tiered + review automation | Auto-cleans safe low-risk junk while holding medium/high-risk items for one-tap user review | — Pending |
| Personal tool first + power-user controls | Keeps APK under 10 MB with whitelists, storage breakdown, and rule inspection | — Pending |
| GitHub Actions CI builds | Avoids local SDK storage and ARM64 `aapt2` friction while producing signed APKs | — Pending |

## Evolution

This document evolves at phase transitions and milestone boundaries.

**After each phase transition** (via `/gsd-transition`):
1. Requirements invalidated? → Move to Out of Scope with reason
2. Requirements validated? → Move to Validated with phase reference
3. New requirements emerged? → Add to Active
4. Decisions to log? → Add to Key Decisions
5. "What This Is" still accurate? → Update if drifted

**After each milestone** (via `/gsd-complete-milestone`):
1. Full review of all sections
2. Core Value check — still the right priority?
3. Audit Out of Scope — reasons still valid?
4. Update Context with current state

---
*Last updated: 2026-12-17 after initialization*
