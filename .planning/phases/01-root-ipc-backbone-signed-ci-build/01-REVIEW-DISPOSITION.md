---
phase: 01
review: 01-REVIEW.md
titles: json
findings:
  - id: CR-01
    severity: critical
    disposition: open
    title: "Premature pipe closure or RootService crash silently reported as completed scan"
  - id: CR-02
    severity: critical
    disposition: open
    title: "Stale cached non-root `Shell` breaks Retry Root Bind and misclassifies granted root as `MountNamespaceMismatch`"
  - id: CR-03
    severity: critical
    disposition: open
    title: "Data race and timeout leak on `activeService` and `activeConnection` in `RootBridgeClient`"
  - id: WR-01
    severity: warning
    disposition: open
    title: "Blocking pipe read prevents prompt scan cancellation and delays `cancelScan(scanId)`"
  - id: WR-02
    severity: warning
    disposition: open
    title: "CI `build` job lacks `timeout-minutes`"
  - id: WR-03
    severity: warning
    disposition: open
    title: "Silent ephemeral keystore fallback on `master`/`main` pushes"
  - id: WR-04
    severity: warning
    disposition: open
    title: "Unused `libsu-nio` dependency kept in release APK by broad ProGuard rule"
  - id: WR-05
    severity: warning
    disposition: open
    title: "Impossible-state guard — `HealthyCard` branches on invariants hardcoded `true` in `RootHealthState.Healthy`"
  - id: WR-06
    severity: warning
    disposition: open
    title: "`launchHealthCheck` cancels prior check job without joining, risking stale state overwrite"
open: 9
total: 9
recorded: 2026-12-18T14:58:27.840Z
---

# Phase 01: Code Review Disposition

| Finding | Severity | Disposition | Source |
|---------|----------|-------------|--------|
| CR-01 | critical | open | - |
| CR-02 | critical | open | - |
| CR-03 | critical | open | - |
| WR-01 | warning | open | - |
| WR-02 | warning | open | - |
| WR-03 | warning | open | - |
| WR-04 | warning | open | - |
| WR-05 | warning | open | - |
| WR-06 | warning | open | - |

Dispositions: `open` (recorded, not yet triaged), `fixed`, `skipped`, `deferred`.
Set `deferred` by hand and put the reason in the Source cell; both are preserved. A `|` in the reason is kept as prose and escaped on the next run.
