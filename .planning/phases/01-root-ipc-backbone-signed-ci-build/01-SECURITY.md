---
phase: "01"
slug: "root-ipc-backbone-signed-ci-build"
status: verified
threats_open: 0
asvs_level: 1
created: "2026-12-19"
---

# Phase 01 — Security

> Per-phase security contract: threat register, accepted risks, and audit trail.

---

## Trust Boundaries

| Boundary | Description | Data Crossing |
|----------|-------------|---------------|
| GitHub Actions CI ↔ Keystore Secrets | Ephemeral runner decodes signing keystore from GitHub Secrets and builds signed release APK | Base64 keystore bytes, keystore/key passwords, key alias (high sensitivity) |
| Build Toolchain ↔ External Repositories | Gradle resolves dependencies from Google, Maven Central, and scoped JitPack | Compiled AAR/JAR artifacts (`libsu` only from JitPack) |
| App UI Process (`u0_a*`) ↔ `CleanerRootService` (`uid=0`) | `libsu` `RootService` Binder IPC and `ParcelFileDescriptor` pipe | `RootEnvInfo`, scan root paths, read-only binary `FileRecord` stream, scan cancellation IDs |
| `CleanerRootService` (`uid=0`) ↔ Android Filesystem | Direct POSIX `Os.lstat()` / `Os.readlink()` traversal over `/data/media/0` and `/data/data` | Filesystem metadata (paths, sizes, block counts, inodes, device IDs, mtimes) |

---

## Threat Register

| Threat ID | Category | Component | Severity | Disposition | Mitigation | Status |
|-----------|----------|-----------|----------|-------------|------------|--------|
| T-01-01 | Information Disclosure | CI release keystore secrets (`ANDROID_KEYSTORE_*`) | high | mitigate | Verified in `.github/workflows/build.yml`: decodes into `$RUNNER_TEMP/release.jks` with `chmod 600`, passes credentials via env vars without echoing, never commits `.jks`, and removes `$RUNNER_TEMP/release.jks` in an `if: always()` cleanup step (lines 66–106, 197–199). | closed |
| T-01-02 | Supply Chain / Tampering | Unscoped JitPack resolution & transitive bloat/network SDKs | medium | mitigate | Verified in `settings.gradle.kts` (`includeGroup("com.github.topjohnwu.libsu")`, lines 20–22), `app/src/main/AndroidManifest.xml` (no `INTERNET` permission), and `.github/workflows/build.yml` (`< 10485760` byte release APK size gate, lines 114–126). | closed |
| T-01-03 | Elevation of Privilege | `CleanerRootService` Binder IPC boundary | high | mitigate | Verified in `app/src/main/AndroidManifest.xml` and `CleanerRootService.kt`: `CleanerRootService` extends `libsu` `RootService` (`ContextWrapper`, not an exported `<service>` component; no manifest `<service>` registration at all), omits `CATEGORY_DAEMON_MODE`, and binds strictly to the owning app UID via `libsu`. | closed |
| T-01-04 | Tampering / Injection | Root manager detection shell probe (`su -v`) | high | mitigate | Verified in `RootBridgeClient.kt` (`Shell.cmd("su -v")` at line 64, `fallbackShell.newJob().add("su -v")` at lines 232–233) and `CleanerRootService.kt` (POSIX `Os.readlink`/`Os.lstat` and fixed-arg `su -v` probe, lines 158–207); zero dynamic string interpolation. | closed |
| T-01-05 | Tampering / Information Disclosure | `DirectFsWalker` symlink and mount-boundary traversal in `uid=0` | high | mitigate | Verified in `DirectFsWalker.kt`: uses `Os.lstat()` exclusively (line 34), detects `OsConstants.S_ISLNK` without descending (line 38), enforces `stat.devId != rootDevId` before pushing directories (lines 128–131), and performs zero delete/unlink calls. | closed |
| T-01-06 | Denial of Service | PFD pipe 64 KB buffer deadlock, FD leak, or malformed frame length | medium | mitigate | Verified in `CleanerRootService.kt` (bounded `walkExecutor`, `finally` cleanup), `RootBridgeClient.kt` (immediate local `writeFd` close, `cancelWatcher`, `finally` cleanup), `BinaryWireCodec.kt` (`MAX_PATH_BYTES = 65536` validation on encode/decode, lines 11, 19–21, 53–55), and `DiagnosticsViewModel.kt` (`previousJob?.cancelAndJoin()`, line 51). | closed |

*Status: open · closed · open — below high threshold (non-blocking)*
*Severity: critical > high > medium > low — only open threats at or above workflow.security_block_on count toward threats_open*
*Disposition: mitigate (implementation required) · accept (documented risk) · transfer (third-party)*

---

## Accepted Risks Log

No accepted risks.

*Accepted risks do not resurface in future audit runs.*

---

## Security Audit Trail

| Audit Date | Threats Total | Closed | Open | Run By |
|------------|---------------|--------|------|--------|
| 2026-12-19 | 6 | 6 | 0 | gsd-secure-phase (L1 ASVS) |

---

## Sign-Off

- [x] All threats have a disposition (mitigate / accept / transfer)
- [x] Accepted risks documented in Accepted Risks Log
- [x] `threats_open: 0` confirmed
- [x] `status: verified` set in frontmatter

**Approval:** verified 2026-12-19
