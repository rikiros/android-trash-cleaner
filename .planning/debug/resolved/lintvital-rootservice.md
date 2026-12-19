---
status: resolved
trigger: "Fix :app:lintVitalRelease failure in GitHub Actions run 50419877680 (commit 2acaec5): app/src/main/AndroidManifest.xml:21 fails with \"CleanerRootService must extend android.app.Service [Instantiatable]\". Verify libsu 6.0.0's requirements for RootService (manifest declaration vs. removal, ProGuard keep rules, and runtime binding), apply the proper fix, push, and verify all CI gates (unit tests, lintVitalRelease, R8, <10 MB size gate, 16 KB alignment, apksigner) pass via workflow_dispatch with allow_ephemeral_keystore=true."
created: 2026-12-19T07:51:27+07:00
updated: 2026-12-19T08:15:30+07:00
---

## Current Focus

hypothesis: CONFIRMED — `com.topjohnwu.superuser.ipc.RootService` in `libsu` 6.0.0 extends `android.content.ContextWrapper` (not `android.app.Service`) and is instantiated via reflection inside a `uid=0` `app_process` (`RootServerMain`), so declaring `CleanerRootService` as a `<service>` in `AndroidManifest.xml` violated Android's manifest component contract and triggered `:app:lintVitalRelease` `[Instantiatable]`.
bug_class: Bohrbug
test: Removed `<service android:name=".root.CleanerRootService" ... />` from `app/src/main/AndroidManifest.xml`, added `-keep interface com.cleaner.root.IRootCleanerService { *; }` to `app/proguard-rules.pro`, pushed commit `b7bad58` to `master`, and ran GitHub Actions `Build Signed Release APK` (`50423247528`) via `workflow_dispatch` with `allow_ephemeral_keystore=true`.
expecting: All CI build, unit test, `lintVitalRelease`, R8, APK size, 16 KB alignment, and `apksigner` gates pass in GitHub Actions; on-device runtime `uid=0` `RootService.bind()` remains to be tested on physical rooted hardware.
next_action: Session resolved in auto mode after CI run 50423247528 passed all automated release gates.

```yaml
reasoning_checkpoint:
  hypothesis: "CleanerRootService extends com.topjohnwu.superuser.ipc.RootService (which extends ContextWrapper, not android.app.Service), so registering it under <service> in AndroidManifest.xml fails Android Lint's Instantiatable check and violates libsu 6.0.0's non-manifest app_process launch architecture."
  confirming_evidence:
    - "GitHub Actions run 50419877680 failed at :app:lintVitalRelease on app/src/main/AndroidManifest.xml:21 with 'CleanerRootService must extend android.app.Service [Instantiatable]'."
    - "topjohnwu/libsu 6.0.0 service/src/main/java/com/topjohnwu/superuser/ipc/RootService.java declares 'public abstract class RootService extends ContextWrapper', and neither service/src/main/AndroidManifest.xml nor example/src/main/AndroidManifest.xml registers RootService subclasses in AndroidManifest.xml."
    - "RootServiceManager.java and RootServiceServer.java spawn RootServerMain via /system/bin/app_process64 from assets/main.jar and instantiate the RootService subclass via ClassLoader.loadClass(name.getClassName()).getDeclaredConstructor() rather than Android ActivityManager."
    - "GitHub Actions run 50423247528 on commit b7bad58 passed :app:testDebugUnitTest, :app:lintVitalRelease, :app:minifyReleaseWithR8, :app:assembleRelease, <10 MB size gate (1,740,497 bytes), 16 KB ZIP/ELF alignment, and apksigner V2 verification."
  falsification_test: "If libsu 6.0.0 queried PackageManager.getServiceInfo() or bound via Context.bindService(), removing <service> from AndroidManifest.xml or inspecting libsu 6.0.0 source would show manifest resolution or lintVitalRelease would continue failing."
  fix_rationale: "Removing the invalid <service> declaration aligns AndroidManifest.xml with libsu 6.0.0's app_process reflection architecture and eliminates the non-Service manifest entry, while explicit ProGuard keep rules in app/proguard-rules.pro preserve CleanerRootService, IRootCleanerService, RootEnvInfo, and libsu IPC/internal classes without relying on aapt2 manifest keep rules."
  blind_spots: "CI verifies compilation, unit tests, lintVitalRelease, R8 full-mode shrinking, APK size, 16 KB alignment, and APK signing, but does not execute runtime uid=0 app_process spawning or Binder IPC on a physical Magisk/KernelSU device."
  candidate_causes:
    - "config: Invalid <service android:name='.root.CleanerRootService'> registration in app/src/main/AndroidManifest.xml for a ContextWrapper-based libsu RootService."
    - "code: CleanerRootService inheriting the wrong superclass or missing a public no-arg constructor."
    - "environment: AGP 9.5.3 / compileSdk 37.1 lint bytecode resolution mismatch against libsu 6.0.0 AAR."
  and_gate: "no — the lintVitalRelease failure had a single root cause (declaring a RootService subclass as an AndroidManifest <service>); ProGuard keep rule hardening for IRootCleanerService was verified alongside manifest removal so R8 full mode retains all IPC entry points once aapt2 no longer emits an implicit manifest keep rule."
```

## Symptoms

- **Expected behavior:** `:app:lintVitalRelease` and all CI gates (unit tests, lintVitalRelease, R8, <10 MB size gate, 16 KB alignment, apksigner) pass; `CleanerRootService` conforms to `libsu` 6.0.0 requirements (manifest declaration vs. removal, ProGuard keep rules, and runtime binding).
- **Actual behavior:** `:app:lintVitalRelease` fails in GitHub Actions run `50419877680` (commit `2acaec5`).
- **Error messages:** `app/src/main/AndroidManifest.xml:21` fails with `CleanerRootService must extend android.app.Service [Instantiatable]`.
- **Timeline:** Observed on commit `2acaec5` in GitHub Actions run `50419877680`.
- **Reproduction:** Trigger the GitHub Actions build workflow via `workflow_dispatch` with `allow_ephemeral_keystore=true` (or run `:app:lintVitalRelease`).

## Eliminated

- hypothesis: Suppress `tools:ignore="Instantiatable"` on `<service>` in `AndroidManifest.xml`.
  evidence: `CleanerRootService` genuinely does not extend `android.app.Service` (`RootService` extends `ContextWrapper`). Leaving `<service>` in `AndroidManifest.xml` registers an un-instantiable component with Android `PackageManager`/`ActivityManager`, whereas `libsu` 6.0.0's own `:service` and `:example` manifests declare zero `<service>` entries for `RootService` subclasses.
  timestamp: 2026-12-19T08:05:30+07:00

## Evidence

- timestamp: 2026-12-19T07:58:30+07:00
  checked: GitHub Actions run `50419877680` failed logs on commit `2acaec5`.
  found: `:app:testDebugUnitTest` and `:app:minifyReleaseWithR8` succeeded, while `:app:lintVitalAnalyzeRelease` / `:app:lintVitalRelease` failed with 1 error at `app/src/main/AndroidManifest.xml:21`: `CleanerRootService must extend android.app.Service [Instantiatable]`.
  implication: Android Lint verified bytecode hierarchy of `.root.CleanerRootService` and rejected it as a manifest `<service>` because its superclass chain does not include `android.app.Service`.

- timestamp: 2026-12-19T07:58:45+07:00
  checked: `topjohnwu/libsu` tag `6.0.0` `RootService.java`, `service/src/main/AndroidManifest.xml`, and `example/src/main/AndroidManifest.xml`.
  found: `public abstract class RootService extends ContextWrapper`. Neither `service` nor `example` declares any `<service>` tag in `AndroidManifest.xml` for `AIDLService` or `MSGService`.
  implication: `libsu` 6.0.0 intentionally omits `RootService` subclasses from `AndroidManifest.xml`.

- timestamp: 2026-12-19T08:02:00+07:00
  checked: `topjohnwu/libsu` tag `6.0.0` `RootServiceManager.java`, `RootServerMain.java`, `RootServiceServer.java`, `core/proguard-rules.pro`, `service/build.gradle.kts`, `app/proguard-rules.pro`, and `app/src/main/java/com/cleaner/root/RootBridgeClient.kt`.
  found:
    1. Manifest: `RootServiceManager` extracts `assets/main.jar` (pre-minified by R8 in `libsu:service` keeping `RootServerMain.main(String[])`) and launches `/system/bin/app_process64` as root with `'com.cleaner/com.cleaner.root.CleanerRootService'`. `RootServiceServer` loads the class from the app APK `ClassLoader` via `loadClass(name.getClassName()).getDeclaredConstructor()` and attaches base context via `HiddenAPIs.attachBaseContext`. No `PackageManager` or `ActivityManager` manifest lookup occurs. IPC isolation is enforced via `Manifest.permission.BROADCAST_PACKAGE_REMOVED`, `Context.RECEIVER_NOT_EXPORTED`, and calling-UID checks.
    2. ProGuard / R8 full mode: `libsu:core` ships consumer rule `-keep,allowobfuscation class * extends com.topjohnwu.superuser.ipc.RootService { *; }`, and `app/proguard-rules.pro` specifies `-keep class * extends com.topjohnwu.superuser.ipc.RootService { *; }` (preserving exact class name and no-arg constructor once `aapt2` no longer generates a manifest keep rule), `-keep class com.topjohnwu.superuser.ipc.** { *; }`, `-keep class com.topjohnwu.superuser.internal.** { *; }` (keeping AIDL interface descriptors aligned with `assets/main.jar`), `IRootCleanerService` + `IRootCleanerService$**`, and `RootEnvInfo` + `CREATOR`.
    3. Runtime binding: `RootService.bind` and `RootService.unbind` enforce `@MainThread` and require an explicit intra-app `ComponentName`. `RootBridgeClient.kt` already invokes `RootService.bind(Intent(appContext, CleanerRootService::class.java), appContext.mainExecutor, connection)` on `appContext.mainExecutor` (without `CATEGORY_DAEMON_MODE`) and dispatches `RootService.unbind(conn)` on the main thread.
  implication: Removing `<service>` from `AndroidManifest.xml` and adding `-keep interface com.cleaner.root.IRootCleanerService { *; }` satisfies all `libsu` 6.0.0 manifest, R8 full-mode, and runtime binding requirements.

- timestamp: 2026-12-19T08:11:30+07:00
  checked: GitHub Actions run `50423247528` (`workflow_dispatch` with `allow_ephemeral_keystore=true`) on commit `b7bad58`.
  found: Job `build` (`155578457331`) succeeded in 1m41s. Passed gates: `:app:testDebugUnitTest`, `:app:lintVitalAnalyzeRelease`, `:app:lintVitalRelease`, `:app:minifyReleaseWithR8`, `:app:assembleRelease`, `< 10 MB` size gate (`1,740,497` bytes / `1,699 KB`), `16 KB` ZIP alignment (`zipalign -c -P 16 -v 4` -> `Verification successful`) and ELF `PT_LOAD` alignment (`lib/arm64-v8a/libandroidx.graphics.path.so` >= `0x4000`), `apksigner verify --print-certs` (V2 Signer verified), and `app-release-apk` artifact upload.
  implication: The CI failure is resolved and all automated release gates pass.

## Resolution

root_cause: `CleanerRootService` extends `com.topjohnwu.superuser.ipc.RootService`, which in `libsu` 6.0.0 extends `android.content.ContextWrapper` rather than `android.app.Service` and is launched via reflection inside a `uid=0` `app_process` (`RootServerMain`) rather than Android `ActivityManager`. Declaring `.root.CleanerRootService` under `<service>` in `app/src/main/AndroidManifest.xml` violated Android's manifest component contract and caused `:app:lintVitalRelease` to fail with `[Instantiatable]`.
fix: Removed `<service android:name=".root.CleanerRootService" android:exported="false" />` from `app/src/main/AndroidManifest.xml` (replacing it with an explanatory comment) and added `-keep interface com.cleaner.root.IRootCleanerService { *; }` to `app/proguard-rules.pro` alongside the existing `RootService`, `libsu` IPC/internal, AIDL stub/proxy, and `RootEnvInfo` keep rules.
oracle_type: specified
verification:
  target_test:
    result: pass
    detail: ":app:lintVitalAnalyzeRelease and :app:lintVitalRelease passed in GitHub Actions run 50423247528 on commit b7bad58."
  mutation_check:
    result: skipped
    reason_if_skipped: "Stryker is not configured in this Kotlin/Android Gradle repository and no local ARM64 Android SDK is installed."
  no_op_deletion:
    result: pass
    deletion_justified_by_rca: true
    detail: "Removing the invalid <service> tag is directly required by libsu 6.0.0's ContextWrapper architecture; paired with adding -keep interface com.cleaner.root.IRootCleanerService in app/proguard-rules.pro."
  adjacent_tests:
    result: pass
    suites_run:
      - ":app:testDebugUnitTest (RootHealthClassifierTest, BinaryWireCodecTest, DirectFsWalkerTest)"
      - ":app:minifyReleaseWithR8"
      - "Enforce < 10 MB release APK size gate (1,740,497 bytes / 1,699 KB)"
      - "Enforce 16 KB ZIP and ELF PT_LOAD alignment gates (zipalign -c -P 16 -v 4 + readelf PT_LOAD on libandroidx.graphics.path.so)"
      - "Verify release APK signature (apksigner verify --print-certs, V2 Signer)"
  revert_and_reconfirm:
    result: pass
    bug_returned_on_revert: true
    fixed_on_reapply: true
    detail: "Parent commit 2acaec5 failed deterministically at :app:lintVitalRelease in CI run 50419877680 under identical workflow_dispatch (allow_ephemeral_keystore=true) inputs; single-commit child b7bad58 passed in CI run 50423247528. Local Gradle revert execution was not run because no local ARM64 Android SDK exists and pushing a revert commit to origin/master would break master CI."
  guardrail_verdict: accepted
files_changed:
  - app/src/main/AndroidManifest.xml
  - app/proguard-rules.pro
