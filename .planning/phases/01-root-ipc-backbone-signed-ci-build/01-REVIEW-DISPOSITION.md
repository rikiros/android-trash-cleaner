---
phase: 01
review: 01-REVIEW.md
titles: json
findings:
  - id: CR-01
    severity: critical
    disposition: fixed
    title: "Unhealthy or non-uid=0 RootService remains cached and is reused by `streamWalk()` without health re-verification"
  - id: CR-02
    severity: critical
    disposition: fixed
    title: "TOCTOU race between `onServiceConnected` and `invokeOnCancellation` leaks bound `ServiceConnection` and leaves stale `activeService`"
  - id: WR-01
    severity: warning
    disposition: fixed
    title: "`unbindInternal()` nulls `activeConnection` before a cancellable `withContext(Dispatchers.Main.immediate)` call"
  - id: WR-02
    severity: warning
    disposition: fixed
    title: "Release keystore passwords written to `$GITHUB_ENV`, exposing secrets to all subsequent CI steps"
  - id: WR-03
    severity: warning
    disposition: fixed
    title: "16 KB ELF alignment CI gate silently passes on `unzip` failures or empty `readelf` `LOAD` output"
  - id: WR-04
    severity: warning
    disposition: fixed
    title: "`RootHealthClassifier.classify()` allows `shellIsRoot = false` with `mountMasterFallbackUsed = true` to bypass `RootDenied`"
  - id: IN-01
    severity: info
    disposition: open
    title: "Already-defended-elsewhere — redundant `-keepclassmembers` rule for `RootEnvInfo.CREATOR`"
  - id: IN-02
    severity: info
    disposition: open
    title: "`DiagnosticRow` lacks spacing and overflow handling for long values"
  - id: CR-03
    severity: critical
    disposition: fixed
    title: "Data race and timeout leak on `activeService` and `activeConnection` in `RootBridgeClient`"
  - id: WR-05
    severity: warning
    disposition: fixed
    title: "Impossible-state guard — `HealthyCard` branches on invariants hardcoded `true` in `RootHealthState.Healthy`"
  - id: WR-06
    severity: warning
    disposition: fixed
    title: "`launchHealthCheck` cancels prior check job without joining, risking stale state overwrite"
open: 2
total: 11
recorded: 2026-12-19T05:30:11.185Z
---

# Phase 01: Code Review Disposition

| Finding | Severity | Disposition | Source |
|---------|----------|-------------|--------|
| CR-01 | critical | fixed | 01-REVIEW-FIX.md |
| CR-02 | critical | fixed | 01-REVIEW-FIX.md |
| WR-01 | warning | fixed | 01-REVIEW-FIX.md |
| WR-02 | warning | fixed | 01-REVIEW-FIX.md |
| WR-03 | warning | fixed | 01-REVIEW-FIX.md |
| WR-04 | warning | fixed | 01-REVIEW-FIX.md |
| IN-01 | info | open | - |
| IN-02 | info | open | - |
| CR-03 | critical | fixed | 01-REVIEW-FIX.md (d7e8d17) (not in the current review) |
| WR-05 | warning | fixed | 01-REVIEW-FIX.md (888d1b4) (not in the current review) |
| WR-06 | warning | fixed | 01-REVIEW-FIX.md (9ae36b4) (not in the current review) |

Dispositions: `open` (recorded, not yet triaged), `fixed`, `skipped`, `deferred`.
Set `deferred` by hand and put the reason in the Source cell; both are preserved. A `|` in the reason is kept as prose and escaped on the next run.
Re-running the gate keeps every row it can. A row the current review no longer reports is kept and its Source cell flagged, so a finding does not leave this record silently. ONE exception: when a finding id is REUSED by a different finding, the earlier decision cannot keep a row — the id is taken — and it is dropped. A RECORDED decision (anything but `open`) is named on the console when that happens; a row still at `open` is replaced silently, because `open` records no decision to lose.
