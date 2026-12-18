---
phase: 01
review: 01-REVIEW.md
titles: json
findings:
  - id: CR-01
    severity: critical
    disposition: fixed
    title: "Premature pipe closure or RootService crash silently reported as completed scan"
  - id: CR-02
    severity: critical
    disposition: fixed
    title: "Stale cached non-root `Shell` breaks Retry Root Bind and misclassifies granted root as `MountNamespaceMismatch`"
  - id: CR-03
    severity: critical
    disposition: fixed
    title: "Data race and timeout leak on `activeService` and `activeConnection` in `RootBridgeClient`"
  - id: WR-01
    severity: warning
    disposition: fixed
    title: "Blocking pipe read prevents prompt scan cancellation and delays `cancelScan(scanId)`"
  - id: WR-02
    severity: warning
    disposition: fixed
    title: "CI `build` job lacks `timeout-minutes`"
  - id: WR-03
    severity: warning
    disposition: fixed
    title: "Silent ephemeral keystore fallback on `master`/`main` pushes"
  - id: WR-04
    severity: warning
    disposition: fixed
    title: "Unused `libsu-nio` dependency kept in release APK by broad ProGuard rule"
  - id: WR-05
    severity: warning
    disposition: fixed
    title: "Impossible-state guard — `HealthyCard` branches on invariants hardcoded `true` in `RootHealthState.Healthy`"
  - id: WR-06
    severity: warning
    disposition: fixed
    title: "`launchHealthCheck` cancels prior check job without joining, risking stale state overwrite"
open: 0
total: 9
recorded: 2026-12-18T16:01:28.778Z
---

# Phase 01: Code Review Disposition

| Finding | Severity | Disposition | Source |
|---------|----------|-------------|--------|
| CR-01 | critical | fixed | 01-REVIEW-FIX.md (967f8ac) |
| CR-02 | critical | fixed | 01-REVIEW-FIX.md (fdd3539) |
| CR-03 | critical | fixed | 01-REVIEW-FIX.md (d7e8d17) |
| WR-01 | warning | fixed | 01-REVIEW-FIX.md (0f0b3bc) |
| WR-02 | warning | fixed | 01-REVIEW-FIX.md (0fea501) |
| WR-03 | warning | fixed | 01-REVIEW-FIX.md (4595198) |
| WR-04 | warning | fixed | 01-REVIEW-FIX.md (545eea3) |
| WR-05 | warning | fixed | 01-REVIEW-FIX.md (888d1b4) |
| WR-06 | warning | fixed | 01-REVIEW-FIX.md (9ae36b4) |

Dispositions: `open` (recorded, not yet triaged), `fixed`, `skipped`, `deferred`.
Set `deferred` by hand and put the reason in the Source cell; both are preserved. A `|` in the reason is kept as prose and escaped on the next run.
