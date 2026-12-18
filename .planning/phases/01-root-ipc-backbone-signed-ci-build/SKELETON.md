# Walking Skeleton — Android Trash Cleaner

**Phase:** 1
**Generated:** 2026-12-18

## Capability Proven End-to-End

> A maintainer pushes to GitHub Actions to build a signed, `< 10 MB`, 16 KB-aligned release APK, and a user launches it on a rooted KernelSU/Magisk device to verify root health, mount-namespace visibility, and a sub-10s streaming `uid=0` full storage scan over a `ParcelFileDescriptor` pipe.

## Architectural Decisions

| Decision | Choice | Rationale |
|---|---|---|
| Project layout | Single-module `:app` Gradle project (`com.cleaner`) | Minimizes build complexity and keeps R8 release APK well under the 10 MB cap |
| Build toolchain | AGP `9.5.3` (built-in Kotlin, no `org.jetbrains.kotlin.android`), Gradle `9.6.0`, Kotlin `2.5.0`, JDK 17 | Matches locked 2026 toolchain supporting `compileSdk 37` / `targetSdk 36` / `minSdk 29` |
| UI framework | Jetpack Compose BOM `2026.12.00` + Material 3 dynamic color (no `material-icons-extended`) | Minimalist Material You UI with ~2.5–4.5 MB post-R8 footprint |
| Root IPC backbone | `topjohnwu/libsu:6.0.0` (`:core`, `:service`, `:nio`) with non-daemon `CleanerRootService` (`android:exported="false"`) | Persistent `uid=0` process avoids per-file `su -c` spawns while exiting cleanly when unbound |
| Streaming transport | AIDL `IRootCleanerService.streamWalk(...)` + `ParcelFileDescriptor.createPipe()` + `BinaryWireCodec` | Bypasses the 1 MB Binder transaction limit (`TransactionTooLargeException`) and avoids JSON/Protobuf allocation overhead |
| Filesystem walker | `DirectFsWalker` using `android.system.Os.lstat()` on `/data/media/0` and `/data/data` | Enforces `NOFOLLOW_LINKS`, `st_dev` mount-boundary guard, exact `st_blocks * 512` allocation, and FUSE bypass |
| DI & state | Manual `AppContainer` in `CleanerApp` + `StateFlow` / `collectAsStateWithLifecycle()` | Zero annotation-processing bloat, fast CI builds, and ~150 ms throttled UI updates |
| CI & delivery | GitHub Actions (`.github/workflows/build.yml`) with `gradle/actions/setup-gradle@v6` (`gradle-version: '9.6.0'`) | Reproducible signed APK builds without local Termux ARM64 Android SDK or unverified wrapper binaries |
| Verification gates | JUnit 4 + `kotlinx-coroutines-test` + `< 10485760` byte APK check + `zipalign -c -P 16 -v 4` + ELF `PT_LOAD` check | Catches bloat, alignment regressions, and codec/walker bugs before on-device testing |
| Package layout | `com.cleaner.domain.model`, `com.cleaner.root`, `com.cleaner.ui.theme`, `com.cleaner.ui.diagnostics` | Clean separation between pure domain models, `uid=0` IPC/traversal, and Material You UI |

## Stack Touched in Phase 1

- [x] Project scaffold (`settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, `app/build.gradle.kts`, `app/proguard-rules.pro`)
- [x] App shell & theme (`CleanerApp`, `MainActivity`, `Theme.kt`, `DiagnosticsScreen`)
- [x] Root IPC contract & service (`IRootCleanerService.aidl`, `RootEnvInfo.aidl`, `CleanerRootService`, `RootBridgeClient`)
- [x] Streaming pipe walker (`BinaryWireCodec`, `DirectFsWalker`, `FileRecord`, `ScanBenchmarkState`)
- [x] CI & release gates (`.github/workflows/build.yml`, signing, `< 10 MB`, 16 KB ZIP/ELF alignment, JVM unit tests)

## Out of Scope (Deferred to Later Slices)

- File deletion, unlink guards, allow/deny-list rules, and risk classification (`LOW`/`MEDIUM`/`HIGH`) — Phase 2
- Room hash cache, duplicate detection, `dHash` / Laplacian photo grouping, and `MediaStore` sync — Phase 3
- Telegram, Messenger, and Zalo chat bloat rules — Phase 4
- WorkManager schedules, actionable notifications, deletion audit log, and Doze/HyperOS guidance — Phase 5
- Custom user whitelists, rule inspector, JSON rule import/export, WhatsApp, and Dual Apps — v2
- Non-root / Shizuku / Accessibility fallbacks, analytics, network SDKs, and Termux ARM64 compilation — Out of Scope

## Subsequent Slice Plan

Each later phase builds one vertical slice directly on top of this skeleton without altering its architectural decisions:

- **Phase 2:** Declarative risk engine, zero-false-positive `uid=0` deletion guards, Material You dry-run diff UI, and app cache / system junk / orphan cleaners.
- **Phase 3:** Incremental 3-stage exact dedup (Room cache), burst/similar photo grouping, heavy/stale presets, and targeted `MediaStore` `scan_file` reconciliation.
- **Phase 4:** App-aware Telegram, Messenger, and Zalo media/cache triage protecting local-only files, databases, and backups.
- **Phase 5:** Tiered WorkManager schedules (`LOW`-risk auto-clean), actionable `MEDIUM`/`HIGH` notifications, deletion audit log, and Doze/HyperOS health guidance.
