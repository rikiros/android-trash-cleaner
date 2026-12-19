# GSD Debug Knowledge Base

Resolved debug sessions. Used by `gsd-debugger` to surface known-pattern hypotheses at the start of new investigations.

---

## lintvital-rootservice — libsu 6.0.0 RootService registered as AndroidManifest `<service>` fails lintVitalRelease `[Instantiatable]`
- **Date:** 2026-12-19
- **Error patterns:** `lintVitalRelease`, `Instantiatable`, `must extend android.app.Service`, `RootService`, `CleanerRootService`, `AndroidManifest.xml`
- **Root cause(s):** `CleanerRootService` extends `com.topjohnwu.superuser.ipc.RootService`, which in `libsu` 6.0.0 extends `android.content.ContextWrapper` rather than `android.app.Service` and is launched via reflection inside a `uid=0` `app_process` (`RootServerMain`) rather than Android `ActivityManager`; declaring it under `<service>` in `app/src/main/AndroidManifest.xml` violated Android's manifest component contract.
- **Fix:** Removed `<service android:name=".root.CleanerRootService" android:exported="false" />` from `app/src/main/AndroidManifest.xml` (documenting the non-manifest `app_process` contract inline) and added `-keep interface com.cleaner.root.IRootCleanerService { *; }` to `app/proguard-rules.pro` alongside existing `RootService`, `libsu` IPC/internal, AIDL stub/proxy, and `RootEnvInfo` keep rules.
- **Files changed:** `app/src/main/AndroidManifest.xml`, `app/proguard-rules.pro`
- **Why not caught:** Phase 01 initial coding could not run Gradle or `:app:lintVitalRelease` locally because no local ARM64 Android SDK is installed in Termux; the CI `:app:lintVitalRelease` gate caught it on the release build run.
- **Recurrence guard:** `:app:lintVitalRelease` in `.github/workflows/build.yml` (`gradle :app:testDebugUnitTest :app:assembleRelease`), inline architectural comment in `app/src/main/AndroidManifest.xml`, explicit R8 keep rules in `app/proguard-rules.pro`, and this knowledge-base entry.
---
