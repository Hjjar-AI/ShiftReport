# Android build, cache and signing guide

Run/open `android/` as your ordinary account. These commands require [agent build approval/preflight](../../../AGENTS.md). [Evidence](../../status/current-state.md#verification-and-limits) · [Diagnostics](troubleshooting.md).

## Daily commands

Prerequisites: AGP 8.13.2, pinned Gradle 8.14.8/checksum, Java 17 target (JDK 21 on the shared workstation/hosted CI), Python 3, SDK platform 34, Build Tools 35.0.0 and resolved dependencies. System Gradle cannot replace the pin. Preserve versions; release needs [production signing](#production-release-signing).

```bash
./gradlew assembleDebug
./gradlew assembleRelease
# Both variants, one version reservation:
./gradlew assembleDebug assembleRelease
```

For the paired direct-download rollout, select the [existing shared debug key](#shared-debug-signing) and use the stored version for both APKs:

```bash
./gradlew --offline -Pshiftreport.autoVersion=false :app:assembleDebug :app:assembleDemo
```

`debug` updates `com.hos.rushdpatients`. `demo` installs alongside it as `com.hos.rushdpatients.demo`. Both use the configured debug signing identity. Before sharing, use `aapt dump badging` and `apksigner verify --print-certs` on both outputs and a representative previously distributed clinical APK. Check that the clinical package and signer match, the two new APKs have the same signer, and the new clinical code exceeds every distributed clinical code.

The minified release, Demo and optimized debug-update variants enable R8 code/resource shrinking with the optimizing default rules. AGP 8.13.2 also enables the integrated resource pipeline through `android.r8.optimizedResourceShrinking=true`; Full Mode remains the AGP default. `minSdk=23` and compile/target SDK 34 are retained. Release and optimized debug-update inspection also require `zipalign -c -P 16 4` alongside native ELF checks. This verifies 16 KB ZIP alignment without changing the APK or minimum Android version. Keep rules and mapping outputs remain; a successful ordinary debug test is not minified Android 6 runtime acceptance. [AGP requirements](https://developer.android.com/build/releases/agp-8-13-0-release-notes) · [Resource optimization](https://developer.android.com/topic/performance/app-optimization/enable-app-optimization#optimize-resource-shrinking).

Build Tools 34.0.0, 35.0.0 and 36.0.0 coexist under `/opt/android-shared/Sdk/build-tools`; this project explicitly selects 35.0.0. Version selection does not authorize removing another project's tools or filling dependency caches. The approved coordinated update uses Kotlin/serialization/Compose compiler 2.4.21, KSP 2.3.14, Room 2.7.2 and Hilt 2.58 (the last Hilt plugin line supporting AGP 8). Compose BOM 2025.02.00 aligns runtime/UI 1.7.8 and Material3 1.3.1. Its runtime lint detector handles empty K2 type arguments; 1.6.8 still crashed in AutoboxingStateCreationDetector. Six inspected core AARs declare minCompileSdk34/minSdk21, fitting the app’s minSdk23. The f1fc7a3 review qualifies compilation/lint, both exact device inventories and minified Android6 Demo startup/large-text capture with the drawer guard. The 2c33dfd resolving review additionally qualifies hosted API35 radio preparation and release startup on both APIs. No lint detector is disabled. The Compose compiler Gradle plugin replaces the old extension-version setting; JVM target remains 17. A published R8 9.1.57 override meets Kotlin 2.4's minimum R8 requirement while retaining AGP 8.13.2. Kotlin plugin IDs resolve directly to their implementation modules. The processor-only `org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.21` dependency is inherited by Hilt’s separate Java processor, whose default 2.2.20 reader rejects Kotlin 2.4 metadata. It adds no app runtime dependency. [Hilt processor configuration](https://github.com/google/dagger/blob/dagger-2.58/java/dagger/hilt/android/plugin/main/src/main/kotlin/dagger/hilt/android/plugin/HiltGradlePlugin.kt). Matched Room runtime/ktx/compiler 2.7.2 supplies KSP2 support; `room.generateKotlin=false` preserves Java DAO generation. Its Android AAR requires compile SDK 34; no database version, schema or SQLCipher pin changes accompany the update. [Room release notes](https://developer.android.com/jetpack/androidx/releases/room#2.7.0). Patched minimums for the build-plugin JVM graph cover Guava, Protobuf, Netty, Commons IO/Compress, jose4j, Bouncy Castle and JDOM; the Guava override covers both KSP and Hilt processor graphs and stays outside app runtime. Explicit replacement-coordinate checks supplement the hosted scan of the full resolved graph, including separate KSP/Hilt processor configurations. No exceptions or scan exclusions were added. [Kotlin/R8 requirements](https://developer.android.com/build/kotlin-support) · [R8 override](https://r8.googlesource.com/r8#replacing-r8-in-android-gradle-plugin).

## Cached verification without packaging

Before every build, follow [AGENTS preflight](../../../AGENTS.md#authorization-and-execution): cross-account activity/RAM/swap, durable Java/Gradle/SDK/dependencies. Defer for active work/pressure/unreliable visibility; preserve others' work/caches. Install missing prerequisites once with approval. Keep full local logs and report task/path/result; compilation proves neither runtime nor test approval.

```bash
# Compile production source; no APK export or version reservation.
./gradlew --offline -Pshiftreport.autoVersion=false compileDebugKotlin > /tmp/shiftreport-compile.log 2>&1
```

## What is shared, and what is private

The mhmmd workstation uses the registered common Gradle home and per-checkout output directory below. Old cache homes and generated outputs remain untouched. On other machines the wrapper retains its per-account defaults; explicit cache/build-root arguments remain supported. Inspect effective ownership/ACLs before repair; no broad sudo or cache deletion.

| State/control | POSIX launcher default / override |
|---|---|
| Distribution/dependencies/daemons: `GRADLE_USER_HOME` | `/opt/android-shared/gradle/user-homes/mhmmd` on this workstation; ordinary environment/wrapper selection elsewhere |
| Project/configuration cache: `--project-cache-dir /path` | `/opt/android-shared/gradle/projects/shiftreport/17cf4930468dcc70/project-cache` locally; per-account fallback elsewhere; explicit option wins |
| Generated output: `-Pshiftreport.buildRoot=/path` | `/opt/android-shared/gradle/projects/shiftreport/17cf4930468dcc70/build` locally; modules map to `root`, `app`, etc.; explicit property wins |
| APK copies: `-Pshiftreport.apkExportDir=/path` | XDG Desktop (`xdg-user-dir DESKTOP`), otherwise `$HOME/Desktop`, plus `/ShiftReport`; each variant has a subfolder |
| Debug identity | Selected shared key, independently of caches; see [debug signing](#shared-debug-signing) |

### Optional read-only dependency snapshot

For quiescent publication, ACLs/account checks/recovery, use the [workstation shared-cache procedure](/home/mhmmd/Desktop/%D8%AA%D9%82%D9%86%D9%8A%D8%A9/Programming/Android/Gradle%20Caches%20Across%20Linux%20Accounts.md). Keep writes account-local; never repair others' permissions or copy live metadata.

Standard `GRADLE_RO_DEP_CACHE` points to the parent of `modules-2`; no `gradle.readOnlyCache` alias. Gradle 8.14.8 needs compatible artifacts/`metadata-2.107`; the former 8.7 pin used `metadata-2.106`. Preserve each metadata format separately and let Gradle manage its own writable cache; do not merge binary metadata. [Compatibility table](https://docs.gradle.org/current/userguide/dependency_caching.html#sec:cache_copy). Optional seed: `/opt/android-shared/gradle/dependency-seeds/shiftreport-v1`, with private `GRADLE_USER_HOME="$HOME/.gradle-shiftreport"` and pinned wrapper. Switch between builds only; missing artifacts need an approved persistent fill. The optional ShiftReport seed is not currently installed; it is not required by the common-home selection.

## Find the APK

Assemble exports `Desktop/ShiftReport/<variant>/ShiftReport-v<version>-<variant>.apk`; split/unsigned suffixes remain, matching copies may be replaced. Release: same build root, `app/outputs/apk/release/`. Compile-only creates no APK; stale exports prove nothing. Debug/release share app ID, not necessarily signer. Open fallback: `xdg-open "$HOME/Desktop/ShiftReport"`; redirect: `-Pshiftreport.apkExportDir=/your/Desktop/ShiftReport`.

```text
/opt/android-shared/gradle/projects/shiftreport/17cf4930468dcc70/build/app/outputs/apk/debug/app-debug.apk
```

## Shared debug signing

Per-account `~/.android/debug.keystore` files differ; shared caches/groups do not align certificates. This checkout selects the matching `mhmmd` key through ignored `android/local.properties` below. Nonblank `SHIFTREPORT_DEBUG_KEYSTORE` wins; absolute/Android-relative paths accepted. Unreadable selection fails; no selection uses normal per-account signing. Standard debug alias/passwords stay separate from release.

Privately back up the original; never regenerate/overwrite it for updates. Recorded `.signing`: mhmmd:developer 2750, key 0640, inherited ACLs removed; trusted group/traversable parents required. Restart Studio after group/environment changes; compare SHA-256 with installed APK. Certificates/mhmmd access passed; work login/new build/update remain unverified. Reinstall risks data loss. [Android signing](https://developer.android.com/studio/publish/app-signing).

```properties
debug.keystore=.signing/debug.keystore
```

15 November read-only verification: `android/tempe/مناوب_1.0.2-debug.apk` verifies with APK signature schemes v1/v2 and the same certificate as the selected local debug key. Certificate SHA-256: `1AAD9C88EA9B640A12DFC3D380586F7EFF365B02EA02DECC1BBA738A65929CE2`. Future updates must retain this signer and `com.hos.rushdpatients`, with a same-or-higher version code; another release key cannot directly update this Android7 installation. Preserve the private keystore independently of caches. This is certificate verification, not a phone installation check.

```bash
namei -l .signing/debug.keystore
getfacl -cp .signing .signing/debug.keystore
test -r .signing/debug.keystore
keytool -list -keystore .signing/debug.keystore -alias androiddebugkey -storepass android
/path/to/sdk/build-tools/VERSION/apksigner verify --print-certs /path/to/app-debug.apk
```

## Optimized update for existing debug installs

Use this one-off variant on the checkout that has the original debug signing key. It builds the clinical package `com.hos.rushdpatients` with Release optimization, resource shrinking and debugging disabled. The `-debug` version suffix identifies the signing track. The normal wrapper reserves the next patch/version code. The APK exports under `Desktop/ShiftReport/debugUpdate/`.

From the repository root:

```bash
cd android
SHIFTREPORT_DEBUG_KEYSTORE=.signing/debug.keystore \
  ./gradlew --offline -Pshiftreport.debugUpdate=true :app:assembleDebugUpdate
```

Before distributing, use `apksigner verify --print-certs` on the old and new APKs and compare their certificate SHA-256. The recorded `1.0.4-debug` install uses version code `5`. Use `aapt dump badging` to confirm the new package ID, a version code greater than the installed one, and the absence of `application-debuggable`. Use an in-place update on a disposable project to check that the ward and records remain accessible.

GitHub workflow 10 offers the same optimized APK using the version committed in source and the isolated `debug-signing` job. [Hosted signing and dispatch](git-and-github.md#signing-configuration)

## Production release signing

Use protected `android/keystore.properties` or nonblank environment inputs; paths absolute/Android-relative. No debug fallback. Keep secrets in private local/CI storage outside Git/logs/history. Production key/artifact unverified; different-signer distribution needs an owner decision.

| Property | Environment |
|---|---|
| `storeFile` | `SHIFTREPORT_KEYSTORE_FILE` |
| `storePassword` | `SHIFTREPORT_KEYSTORE_PASSWORD` |
| `keyAlias` | `SHIFTREPORT_KEY_ALIAS` |
| `keyPassword` | `SHIFTREPORT_KEY_PASSWORD` |

## Automatic app patch and version-code increments

POSIX assemble/build/bundle/package/export (including `:app:`) atomically reserves one patch/code pair through [counter](../../../android/gradle/app-version.properties)/[helper](../../../android/gradle/next_app_version.py). Variants share it; failures/cancellation consume it. Parent-directory lock/atomic replace avoids private lockfiles. Format: `major.minor.patch` (e.g. `1.1.50`), debug suffix `-debug`; Android version code stays monotonic across display-format changes. Preserve gaps; recognize new flavor names. Synchronize counters across PCs before packaging; offline checkouts cannot guarantee unique codes. No auto-commit; counter changes may invalidate configuration cache.

| Control | Effect |
|---|---|
| `-Pshiftreport.autoVersion=false` | No reservation; use recorded version |
| Both `-Pshiftreport.versionCode=N` and `-Pshiftreport.versionName=X.Y.Z` | Explicit owner-managed pair; no counter advance; supplying only one fails |
| Help/version/listing, `--dry-run` / `-m` | No reservation |

Hosted workflows, including06,10 and11, pass `-Pshiftreport.autoVersion=false` and never advance this counter. They build the version pair recorded in the dispatched commit; a higher hosted version must be updated and pushed separately.

## Overrides and Android Studio

Studio/direct Gradle/Windows `gradlew.bat` bypass POSIX defaults/reservation, using recorded versions. Configure JDK/home/cache/output separately; absent `shiftreport.buildRoot`, output is `build/`. Assemble/export still copies to Java user-home `Desktop/ShiftReport`; XDG discovery is POSIX-only.

## Reuse these preferences in future Android projects and PCs

Adapt using the workstation [tooling map](/home/mhmmd/Desktop/%D8%AA%D9%82%D9%86%D9%8A%D8%A9/%D9%85%D8%B4%D8%A7%D8%B1%D9%8A%D8%B9/Shared%20Android%20Tooling.md), [cache](/home/mhmmd/Desktop/%D8%AA%D9%82%D9%86%D9%8A%D8%A9/Programming/Android/Gradle%20Caches%20Across%20Linux%20Accounts.md) and [debug-signing](/home/mhmmd/Desktop/%D8%AA%D9%82%D9%86%D9%8A%D8%A9/Programming/Android/Shared%20Debug%20Signing%20Across%20Accounts.md) notes. Keep launcher/output/signing/export/counter blocks together; do not routinely regenerate a customized wrapper.

The former KSP1 `FilterOutputStream.out` reflection workaround is historical after the KSP2 upgrade; the compiler-daemon `--add-opens` and KSP1 intermodule flag are removed. Existing troubleshooting evidence/commands remain for diagnosing older pins. Shared Kotlin working data uses the registered per-checkout directory.

## Problems and fixes

| Symptom | Action |
|---|---|
| Wrapper downloads despite installed Gradle | Check the pinned 8.14.8 distribution in the selected user home; system Gradle is separate |
| Daemon/configuration-cache/output permission denied | Inspect the exact path; select private user home/project/output paths above, without broad permission repair |
| Configuration cache cannot serialize a script object | APK export uses built-in regex renaming and artifact providers; retain this when adapting the export code |
| Configuration cache invalidated after version properties changed | Expected recalculation, not proof of storage failure |
| `libsqlcipher.so` cannot be stripped, packaged as-is | Diagnose the actual failing task; this message alone is nonfatal |
| Gradle 9 deprecation warning under 8.14.8 | Identify the plugin/script use with an authorized `--warning-mode all` diagnostic; upgrading the wrapper alone does not remove deprecated APIs |
| KSP reflection/lookup-cache failure | Follow [targeted KSP diagnostics](troubleshooting.md#ksp-cannot-access-filteroutputstreamout) |
| Signature mismatch | Compare installed/new certificates; use the original matching key |

Historical permission/import/Material opt-in/export failures were corrected. [Current state](../../status/current-state.md#verification-and-limits) owns successful-build evidence and later unverified changes.

## Shared workstation paths — 2026-11-14

[The shared Android guide](/opt/android-shared/AGENTS.md) and [current layout](/opt/android-shared/README.md) own workstation paths. All five projects select their pinned wrappers, common Gradle home, JDK 21 and registered future work directories; helpers retain portable CI defaults. Project-local `.gradle`/`.kotlin` caches and two stale old-account JDK configuration files were removed after retention/verification; `.idea`, current project build outputs, exports, credentials, signing and version counters remain unchanged. Aqaqeer's pinned 9.8.2 distribution was downloaded with authorization, verified against the official/project SHA-256 and prepared without invoking Gradle.

The separately authorized retained-data consolidation verified 4,977 dependency files and four extracted distribution trees as byte-identical to their canonical active-cache copies, then removed redundant copies and regeneratable caches (97,856 readable files, 11,478,857,070 bytes). No artifacts were missing and no identity conflicts were found; binary resolver/cache metadata was never merged. Keystores, configuration and original verification/APK outputs are preserved privately under `maintenance/organization-20261114/retained-consolidation/preserved`. The current result/administrator receipt there records the remaining old-account daemon cleanup status. Public dependency hashes, wrapper/cache paths, distribution availability, document references and whitespace are checked separately from runtime. No Gradle/build/test/lint/device command accompanied this maintenance; compilation, IDE sync, cache reuse and runtime behavior remain unverified. Earlier stage inventories are historical; removed regeneratable caches are no longer available for byte-for-byte rollback.
