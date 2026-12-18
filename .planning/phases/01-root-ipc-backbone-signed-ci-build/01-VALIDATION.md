---
phase: "1"
slug: "root-ipc-backbone-signed-ci-build"
status: draft
nyquist_compliant: false
wave_0_complete: false
created: "2026-12-18"
---

# Phase 1 — Validation Strategy

> Per-phase validation contract for feedback sampling during execution.

---

## Test Infrastructure

| Property | Value |
|----------|-------|
| **Framework** | JUnit 4 (`junit:junit:4.13.2`) + `kotlinx-coroutines-test:1.11.0` (JVM unit tests) + GitHub Actions CI shell gates |
| **Config file** | `app/build.gradle.kts` (`testOptions`) + `.github/workflows/build.yml` (Wave 0 — created in Phase 1) |
| **Quick run command** | `./gradlew :app:testDebugUnitTest` (executed in GitHub Actions CI; Termux has no local Android SDK) |
| **Full suite command** | `./gradlew :app:testDebugUnitTest :app:assembleRelease` + APK `< 10 MB` gate + `zipalign -c -P 16 -v 4` + ELF `PT_LOAD` check |
| **Estimated runtime** | ~180 seconds (CI build + tests + alignment gates) |

---

## Sampling Rate

- **After every task commit:** Static file/syntax inspection in Termux (no local Android SDK per `PROJECT.md` Out of Scope)
- **After every plan wave:** Push/CI run of `./gradlew :app:testDebugUnitTest :app:assembleRelease` + `< 10 MB` size gate + 16 KB alignment gate
- **Before `/gsd-verify-work`:** Full CI suite green and on-device verification of ROOT-01 and ROOT-02 completed
- **Max feedback latency:** ~180 seconds (CI)

---

## Per-Task Verification Map

| Task ID | Plan | Wave | Requirement | Threat Ref | Secure Behavior | Test Type | Automated Command | File Exists | Status |
|---------|------|------|-------------|------------|-----------------|-----------|-------------------|-------------|--------|
| 1-01-01 | 01 | 1 | ROOT-03 | T-01-01 / — | Signed R8 release build with zero network/tracker deps and explicit `libsu` keep rules | CI gate | `.github/workflows/build.yml` (`assembleRelease` + size `< 10485760` + `zipalign -c -P 16 -v 4` + ELF `PT_LOAD`) | ❌ W0 | ⬜ pending |
| 1-02-01 | 02 | 1 | ROOT-01 | T-01-02 / — | `CleanerRootService` `android:exported="false"`, distinct root-denial vs mount-namespace error diagnostics | unit + manual | `./gradlew :app:testDebugUnitTest --tests "*.RootHealthClassifierTest"` | ❌ W0 | ⬜ pending |
| 1-03-01 | 03 | 2 | ROOT-02 | T-01-03 / — | `NOFOLLOW_LINKS`, `st_dev` boundary check, EOF propagation, clean cancellation on PFD pipe | unit + manual | `./gradlew :app:testDebugUnitTest --tests "*.BinaryWireCodecTest" --tests "*.DirectFsWalkerTest"` | ❌ W0 | ⬜ pending |

*Status: ⬜ pending · ✅ green · ❌ red · ⚠️ flaky*

---

## Wave 0 Requirements

- [ ] `app/src/test/java/com/cleaner/root/BinaryWireCodecTest.kt` — stubs/tests for ROOT-02 wire framing
- [ ] `app/src/test/java/com/cleaner/root/DirectFsWalkerTest.kt` — stubs/tests for ROOT-02 symlink/boundary/cancellation invariants
- [ ] `app/src/test/java/com/cleaner/domain/RootHealthClassifierTest.kt` — stubs/tests for ROOT-01 diagnostic state mapping
- [ ] `.github/workflows/build.yml` — covers ROOT-03 CI build, unit test, signing, `< 10 MB` size gate, and 16 KB alignment gate

---

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| Live KernelSU/Magisk root grant, `FLAG_MOUNT_MASTER`, and `RootService` bind | ROOT-01 | Requires a real rooted Android device with KernelSU or Magisk | Install CI-built signed release APK on rooted device; open Diagnostics screen and verify root manager type, `uid=0`, mount-namespace match, and `RootService` bound state. |
| Denied/revoked root shows actionable diagnostics | ROOT-01 | Requires toggling root grant in KernelSU/Magisk manager | Deny or revoke root for the app, relaunch, and verify the screen distinguishes root denial from mount-namespace/service failure. |
| Persistent `uid=0` PFD pipe streaming full scan completes warm scan `< 10s` | ROOT-02 | Requires real `/data/media/0` and `/data/data` storage on rooted device | Tap "Run Benchmark Scan" twice on rooted device; verify warm scan elapsed time `< 10,000 ms`, `uid=0` reported, and no per-file `su -c` spawns. |

---

## Validation Sign-Off

- [ ] All tasks have `<automated>` verify or Wave 0 dependencies
- [ ] Sampling continuity: no 3 consecutive tasks without automated verify
- [ ] Wave 0 covers all MISSING references
- [ ] No watch-mode flags
- [ ] Feedback latency < 180s
- [ ] `nyquist_compliant: true` set in frontmatter

**Approval:** pending
