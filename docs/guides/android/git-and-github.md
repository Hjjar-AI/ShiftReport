# Git and GitHub operations

ShiftReport adapts the repository tools and manual workflow infrastructure from Aqaqeer and Mukhtabir. Workflow files live at the repository root; Android commands use the nested `android/` project. [Build/signing](build.md) owns the existing local commands and identity; [remaining verification](../../status/testing-handoff.md) owns pending execution. Source preparation does not authorize dispatch.

## Local Git tools

`.gitattributes` defines LF text, CRLF Windows scripts and binary assets; `.editorconfig` guides future edits. Existing files were not mass-renormalized; an explicit attribute preserves the Windows wrapper’s existing CRLF Git blob byte-for-byte. CODEOWNERS routes review to the current remote owner; it does not configure required reviews or branch protection.

The source checker reads current tracked and unignored working-tree Android production files, shared documentation and repository configuration. It checks selected credential patterns, XML/JSON/TOML/Python syntax, repository-local Markdown links, the wrapper checksum and existing POSIX version-helper integration. Other clients, suites, migrations, schemas, private files, generated output and binary assets are excluded. Absolute workstation/sibling links are counted as external dependencies rather than checked. Findings redact credential values; detection is not a guarantee against arbitrary passwords or every secret format.

From the repository root:

```sh
python3 .github/scripts/check-repository.py
python3 .github/scripts/check-ci-policy.py
```

The second command needs PyYAML. Local syntax/policy checks do not install or download dependencies. Hosted workflow 00 uses a checksum-pinned YAML dependency and actionlint archive.

The optional source-only pre-push hook is active in the implementation checkout through local `core.hooksPath=.githooks`. A fresh clone must opt in explicitly:

```sh
git config --local core.hooksPath .githooks
```

The hook skips deletion-only pushes, checks paths added or changed in outgoing commits for private files, then runs the working-tree checker. It reads filenames across clients without opening their contents and preserves the two named synthetic Android fixtures. For new refs, a read-only lookup of destination refs establishes which commits are already reachable there. Keep the filename guard alongside reviewed diffs and the optional contents-based history scanner.

Repository ruleset definitions protect the default branch against force pushes and deletion and protect `android-v…-code-…` release tags against updates and deletion. Direct pushes and tag creation remain allowed. The tag pattern leaves `debug-*` eligible for the existing preview cleanup. [Default branch](../../../.github/repository-settings/default-branch.json) · [Production tags](../../../.github/repository-settings/production-tags.json)

## Manual workflows

All definitions use `workflow_dispatch`; no push, pull-request or scheduled workflow triggers are configured. Most operations require `confirm=true`, default false, and the repository default branch. Repository integrity is a manual read-only selection without an extra confirmation. Weekly grouped Dependabot proposals cover GitHub Actions only; accepting changes remains a review decision. No automatic merge, dependency/toolchain upgrade or automatic cleanup is configured.

Jobs run on standard Ubuntu runners for public repositories. Checks, preview builds and emulator workflows each have a group per workflow and branch. Signing, publication and debug-release cleanup share a group. Workflow-run cleanup has its own group. Active runs continue, and each group has one pending slot. A new dispatch can replace a waiting run in the same group. The pinned actionlint 1.7.12 rejects GitHub's larger `queue` setting. [GitHub concurrency reference](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#concurrency) · [Actionlint compatibility](https://github.com/rhysd/actionlint/issues/746).

| Workflow | Selection and result |
|---|---|
| 00 Workflow syntax | Checksum-pinned actionlint and parsed safeguards, including referenced composite actions. |
| 01 Repository integrity | Production/config/document checks described above; no Gradle/network. |
| 02 Dependency vulnerabilities | Resolve debug/release runtime, production KSP/Hilt processors and build-plugin Maven coordinates; query OSV with pagination. Incomplete resolution/scans fail. Exact-coordinate exceptions require a reason and future UTC expiry; no upgrades. |
| 03 Compilation and JVM | `compile-debug` (default), `compile-release`, `jvm`, `all`. The `all` selection runs the three operations as separate jobs, at most two at a time. Failure of one job leaves the other selected jobs running. JVM selections exclude `LiveBootstrapOverrideTest` and clear live configuration inputs. |
| 04 Production lint | Production debug lint with test sources excluded. |
| 05 Security analysis | Java/Kotlin production extraction, Python helpers and Actions. Compilation extraction disables build-cache/task reuse; code-scanning eligibility remains external. |
| 06 Debug APK | Ephemeral-signer preview, checksums and source/run/attempt/version receipt. It cannot update a differently signed installed app. |
| 07 Emulator | `capture` (default) checks clinical setup and the standalone demo separately. `instrumentation` and `both` select the existing offline tests, including isolated demo workspace coverage. `profile=core` preserves101 methods; `extended` selects400 reviewed offline methods in max50-method batches/max two hosted AVD jobs. `api=both` preserves23/35; `all` selects23/29/34/35/36; each is individually selectable, with37 explicitly pending a published image. One build job supplies every batch; captures run once per API. |
| 08 Release output | Unsigned minified release inspection, followed by serial API 23/35 clinical setup captures using throwaway signers on disposable AVDs. |
| 09 Workflow-run cleanup | Manual preview-first cleanup of completed runs, default seven days; all workflows or emulator only. |
| 10 Signed clinical and demo APKs | `clinical-and-demo` (default) retains the clinical debug and demo APKs. `optimized-update` retains one non-debuggable clinical APK with Release optimization. Both use the isolated `debug-signing` job and the version committed in the selected source. |
| 11 Signed production delivery | Separate production signer, unsigned build/inspection followed by isolated signing; artifact-only default. |
| 12 Build tooling | Two configuration-cache `help` invocations and an assembly dry-run; requires cache reuse and unchanged source version. This still invokes Gradle. |
| 13 History secrets | Checksum-pinned Gitleaks over fetched Android/shared-configuration history; suites/migrations/schemas and other clients excluded. Count-only public findings; raw reports/logs remain ephemeral. No all-history/unreachable-object guarantee. |
| 14 Debug Release cleanup | Preview-first, marker/run/attempt/source-bound published debug Releases and lightweight tags; default older than 30 days, retain at least five newest. |
| 15 Actionlint updates | Propose a newer stable upstream pin as an artifact patch; do not apply it or execute the proposed tool. |
| 16 Test quality | `coverage`, `mutation`, or `both`; JVM line/branch reports and six isolated deliberate-defect checks. |

Compilation and CodeQL explicitly run the variant’s `hiltJavaCompile` task alongside `compileDebugSources`/`compileReleaseSources`; the latter tasks alone omit Hilt’s final Java processing. Dependency inventory includes the actual production `hiltAnnotationProcessor` graphs alongside KSP, runtime and build-plugin graphs, excluding test configurations.

Every hosted Gradle operation uses `-Pshiftreport.autoVersion=false`, explicit build/cache/export directories and resource/process preflight. The toolchain pins Gradle 8.14.8 with its verified wrapper JAR/distribution checksum, AGP 8.13.2, SDK platform 34, Build Tools 35.0.0 and Java target 17. Hosted execution selects JDK 21. Minified release/Demo/optimized-update variants enable integrated R8 resource shrinking. Kotlin/serialization/Compose compiler 2.4.21, KSP 2.3.14, Room 2.7.2, Hilt 2.58 and the published R8 9.1.57 override form the coordinated update. Compose BOM 2025.02.00 aligns runtime/UI 1.7.8 and Material3 1.3.1, addressing the remaining K2 autoboxing lint crash without raising the SDK pins; f1fc7a3 compilation/lint, both exact device inventories and minified Android6 Demo capture pass; the 2c33dfd resolving review also qualifies API35 radio preparation and minified release startup on both APIs. The reviewed `afeb6c3` passes used Gradle 8.14.8 with AGP 8.5.0; they do not qualify the AGP 8.13.2 change.

Workflow 03's compilation jobs use a 4 GiB Gradle heap and in-process Kotlin. The default `compile_workers=2` requires 10 GiB available RAM and four logical CPUs. The `compile_workers=1` fallback requires 8 GiB available RAM. Other hosted Gradle operations use the project’s 2 GiB heap and one worker. Each compilation job retains a diagnostic with Gradle time and sampled whole-runner RAM and swap. Gradle retries up to twice after 120 and 240 seconds when every reported failure is a task dependency-resolution HTTP 429. The 35-minute Gradle budget includes those waits, and each attempt retains its own log and memory diagnostic. JVM, packaging, lint and CodeQL operations each run once.

Hosted setup validates the wrapper JAR and restores the Gradle distribution by runner OS, architecture and wrapper-properties hash. On a default-branch miss it runs the checksum-pinned wrapper with `--version` and saves the distribution before the build. Successful default-branch jobs save a separate snapshot of downloaded dependencies and resolution metadata. Workflow 07’s single build job prefers the instrumentation snapshot when compiling its Android test APK, then falls back to the shared snapshot. Its API jobs use JDK/inspection tools without Gradle or dependency-cache restoration. API 23 executes every selected instrumentation method in its own process, requiring a terminal result without retrying failed cases. Its capture changes font size through Android 6 Settings so the running configuration updates; the same heading-growth and differing-PNG checks remain. Every hosted Gradle operation retains stack traces and info-level dependency-resolution diagnostics, including tooling help/dry-run and plugin-resolution failures. The new cache keys can start cold.

Hosted setup checks SDK package metadata and the required platform/build-tool files before asking `sdkmanager` to install missing packages. Workflows 07 and 08 accept `cache_image=true` to cache only the selected API's `default;x86_64` SDK system-image directory. The cache key is exact for the runner OS, architecture and API. It writes only on the default branch and each run starts with a fresh AVD.

The hosted-only init script disables release signing until the isolated signing job and excludes the live-bootstrap JVM class without editing app/test sources. Wrapper and application version files are preserved. Builds fail if the recorded version bytes change. Fresh reports come from the redirected module output, not stale checkout-local `app/build` folders.

Workflow 07 publishes one `emulator-apks` bundle containing selected APKs, checksums and build receipts. Each API downloads only that run/attempt/source bundle and validates exact versions/checksums before the AVD and again before installation. Use a fresh dispatch when the build producer must run; artifacts from earlier attempts are not substituted. Build logs, per-API JSON/XML/text diagnostics, and PNG/video media have separate artifacts; APKs are not uploaded again by API consumers. Workflow 08 similarly separates release build logs and per-API startup diagnostics from APKs/media. Instrumentation summaries show selected, observed, passed, failed, skipped and unobserved counts, with the exact failing phase and cleanup limits.

Artifact names include source commit, run and attempt; retention is one day. Export needed APKs, mappings and evidence before expiry or cleanup. Actions pins and scanner checksums are adopted source pins, not evidence that their downloads executed successfully in this repository.

Workflow **16 Test quality** offers `coverage`, `mutation`, or `both`: opt-in JaCoCo0.8.16 HTML/XML reports without percentage gates, and six semantic defects in owned temporary worktrees. [Testing guidance](testing.md) owns inventories, exclusions and evidence rules.

## Emulator selections and evidence

Workflow 07 uses only owned ephemeral AVDs at `emulator-5554`. It verifies hosted runner, AVD/API/QEMU/user identity, absence of existing packages, APK signer/package and installed bytes. Android6 uses its supported user-list command, normalizes legacy shell CR/LF, and requires exactly one registered/running user0 record; newer APIs query the current user directly. Installation identity handles the documented `userId`/`appId` dump fields without relaxing UID, code-path or timestamp checks. Safe `ownership.json` and `phase-errors.json` diagnostics retain failures that occur before a phase can produce results; user-list observations include parsed IDs/running states and carriage-return presence, never user names. The [official ADB source](https://android.googlesource.com/platform/tools/base/+/HEAD/adblib/src/com/android/adblib/AdbDeviceServices.kt) documents CRLF normalization for API23 and earlier. Preserve unchanged successful jobs by selecting only the affected API on the updated default-branch source; invalid API input fails matrix evaluation. Cleanup rechecks installation identity; ambiguous outcomes fail and never justify clearing another installation.

Before ownership validation, read-only ADB state/boot probes must settle twice within 20 seconds. They never restart ADB, retry installations or retry failed test cases. Ownership failures still produce phase summaries and selected/observed case counts. Failed checked ADB calls expose only an allowlisted verb, exit status and known error category; arbitrary arguments/output remain withheld. Install, package identity, installed path and byte verification have separate phases. Startup capture can close one exactly identified API35 Quickstep launcher ANR using the framework Close app ID, after fresh AVD/install identity and dialog-bound checks. It retains a pre-action screenshot and safe intervention record/count; recurrence, ambiguity, app errors and unknown dialogs still fail, without app restart or test retry. This addresses an observed system overlay, not the unproven launcher ANR cause.

The minified Demo build must produce its R8 mapping. Workflow07 uploads that mapping and build source receipt as `emulator-demo-mapping-…`, separately from its APK bundle and media, so obfuscated startup failures can be retraced against the exact artifact.

Capture checks the clinical launcher for Join/Create with Join selected, then independently launches the standalone demo and captures the ward at normal and large text sizes. Each capture retains its own PNGs, short video and provenance. Release capture checks clinical setup and observes process survival for 30 seconds. Android 6 uses its supported `ps` output with an exact process-name match; each numeric PID must also match `/proc/PID/cmdline`. Later APIs use `pidof` plus the same identity check. Numeric lookup observations are retained without copying the process list.

Instrumentation profiles/selectors and nine exclusions are explicitly reviewed in the three `.github/instrumentation-*.json` inventories; [testing guidance](testing.md) owns counts, batching and quality operations. API23 uses a separate process per method; later APIs use one invocation per reviewed batch. Timeouts retain partial recognized outcomes; missing, unexpected, duplicate, skipped or failed methods fail the phase. Arbitrary assertion content is withheld, with repository frame locations retained. Demo normal/large and extended journeys require contrasting text pixels within expected bounds, accepting Light/Dark/AMOLED and rejecting uniform backgrounds. Readiness observes the same screen for at most45seconds, retains the first blank and allowlisted drawer-state IDs, without restarting/retrying a failed case. `demo_minification=disabled` builds the same Demo without optimization only for diagnosis; both build and consumer receipts enforce that choice. Ordinary Demo remains optimized. Capture and instrumentation share a30-second radio-disablement check. Requests repeat at five-second intervals while settling. API23 retains its Wi-Fi/data service requests and requires both global settings off twice consecutively. API29/34 also explicitly disable the persisted mobile-data preference. API35/36 additionally request airplane mode through ConnectivityService and explicitly turns off the persisted mobile-data preference; two consecutive samples must read wifi_on=0, mobile_data=0 and airplane_mode_on=1. The first request changes policy through the service and broadcasts it, rather than only writing the airplane setting. [Android15 implementation](https://android.googlesource.com/platform/packages/modules/Connectivity/+/android-15.0.0_r1/service/src/com/android/server/ConnectivityService.java). These are configuration observations and service requests, not packet-level isolation proof. Safe request timings and observations remain in provenance. No competing UiAutomator observation runs during instrumentation.

Demo capture explicitly establishes normal text at system scale 1.0, then applies 1.3 and relaunches only the identity-verified owned demo installation. On Android 6 the helper uses the stock Settings Font size dialog (Normal/Huge), first selecting the alternate size so an unchanged default cannot suppress the update. Two stable observations must confirm the effective global ActivityManager font configuration from `dumpsys activity processes`; Android 6 prints its global configuration in that section, not `activities`. Only the parsed font number and distinct-value count are retained. The provider value may remain `null` for a default only when that effective configuration is proved; numeric values are compared numerically. Numeric/null observations and application status are retained before any failure. Other APIs use the settings provider. Both hierarchy snapshots must show a stable 50-patient heading; the large heading's width and height must each grow by at least 15%, and the PNG hashes must differ. The report retains settings, geometry, ratios and hashes. A settings write or unchanged screenshot alone cannot pass the large-text phase.

### Focused emulator follow-up

Use the existing session authorization and read the failed phase/inventory first. From the repository root, this example selects one reviewed method on Android6:

```sh
gh workflow run emulator.yml --repo Hjjar-AI/ShiftReport --ref main \
  -f confirm=true -f operation=instrumentation -f profile=extended \
  -f api=23 -f cache_image=true \
  -f 'instrumentation_cases=com.hos.rushdpatients.ui.ward.PatientEditorInteractionTest#savingDisablesBothFooterActionsAtLargeFont'
```

Use comma-separated `Class#method` selectors for several reviewed cases. `api=all` runs those cases on23/29/34/35/36; `api=both` selects23/35. `operation=both` also captures clinical/Demo UI. For visual-only follow-up, omit selectors:

```sh
gh workflow run emulator.yml --repo Hjjar-AI/ShiftReport --ref main \
  -f confirm=true -f operation=capture -f profile=extended \
  -f api=23 -f cache_image=true -f demo_minification=enabled
```

Job labels are one-based (`API 23 · batch 1 of 8`); inventory/results JSON uses zero-based `batch=0`. There is no batch-number input. Select the affected methods/API to bound a new dispatch; do not rediscover and execute unreviewed methods. A fresh dispatch builds one bundle for its selected jobs; previous-run or previous-attempt APKs are not reused. Keep earlier unaffected passes tied to their source rather than claiming that a focused follow-up reran the full inventory. Fixing a failed assertion requires retaining its intended behavior/content checks.

Record the run ID, source, selected methods/APIs and next checks in the handoff/private receipt. Complete independent work, then stop polling when only CI remains; resume on the owner's “check”/“continue”. A failed-job rerun cannot incorporate a newer source commit; dispatch the updated branch after a source fix. [Blank-screen diagnosis](troubleshooting.md#blank-ward-or-uninitialized-drawer-offset) owns optimized/unminified comparisons and pixel evidence.

### Final emulator report and manual follow-up

Workflow07 ends with a read-only summary job after its planner, producer and all selected AVD jobs, including ordinary upstream failures. It downloads only this source/run/attempt's small inventory, producer receipts and diagnostics. Missing/stale/duplicate/skipped/partial results, mismatched APK hashes or cleanup/capture failures fail the aggregate. The job summary and `emulator-summary-…` artifact contain `results.md`, `results.json` and `manual-follow-up.txt`, with per-API counts, explicit exclusions and phase timings. Phase timing excludes AVD provisioning; missing historic timings are not zero. Unique methods and repeated API executions are separate counts.

Review the failure before using a generated command. Commands select affected reviewed methods (at most50 per command) or capture-only follow-up on the current default branch. Each is a fresh manual dispatch with a newly verified APK bundle. No command runs automatically; passing cases are not retried to hide a failure. Incomplete/ambiguous evidence can require a whole affected batch. Changed source still requires a new dispatch; do not rename a previous-attempt artifact to satisfy provenance.

Small diagnostic uploads in07 and16 use step-level `always()` with two-minute bounds so existing evidence can be retained during cancellation. The main work remains cancellable, and APK/media/delivery upload conditions are preserved. Instrumentation checkpoints mark `inProgress=true` until owned cleanup finishes; they cannot qualify a pass. The aggregate job is skipped on cancellation; runner loss/forced termination can still prevent uploads. One-day retention and the explicit cleanup procedure remain unchanged.

## Signing configuration

Local verification on 15 November 2026 successfully opened the existing configured debug alias and verified private-key access with Android's standard debug credentials. No private key was exported, modified or uploaded, and no password is recorded here. Private receipt: `local/verification/github-adoption-2026-11-15/debug-key-verification.json`. This establishes local key access only; hosted secrets and installed-update continuity remain separate.

Preserve that original debug identity for installed-app updates. Release signing may use a different certificate and therefore cannot automatically update a debug-signed installation with the same package. Do not uninstall or clear clinical data to bypass a mismatch. Keep protected off-device key backups.

The owner configures GitHub environments `debug-signing` and `release-signing` later, restricting each to the actual default branch and applying any desired approval reviewers. Each environment uses these same names with its own values:

| Type | Name |
|---|---|
| Secret | `SHIFTREPORT_SIGN_KEYSTORE_BASE64` |
| Secret | `SHIFTREPORT_SIGN_KEY_ALIAS` |
| Secret | `SHIFTREPORT_SIGN_STORE_PASSWORD` |
| Secret | `SHIFTREPORT_SIGN_KEY_PASSWORD` |
| Environment variable | `SHIFTREPORT_SIGN_CERT_SHA256` — public SHA-256 certificate fingerprint, not a key/APK hash |

Set repository variable `SHIFTREPORT_DEBUG_SIGNING_READY=true` or `SHIFTREPORT_RELEASE_SIGNING_READY=true` only after the corresponding environment is ready. Missing/other values stop delivery before building. Never put keys/passwords in Git, issues, artifacts, command output or this guide.

Delivery builds without private signing inputs. A separate environment-backed signing job downloads only its current run/attempt/source-named artifact, verifies checksums and packaged identity/version, signs using a private temporary keystore, verifies the expected certificate, then removes that temporary key. Signing jobs run neither Gradle nor Gradle caches. Signed bundles contain the APK, public certificate/version/source/run receipt, checksums and release mapping where applicable.

For the optimized update in workflow 10, select `delivery=optimized-update` and `confirm=true` on the default branch. Download the `signed-debug-update-…` artifact, which includes the verified APK, signing receipt and shrinker mapping. Set the stored source version code above the version already installed before dispatch. Match the resulting certificate to the previously distributed clinical APK before sharing. Workflow 11 offers `artifact` (default), `draft`, `prerelease`, and `release`. Only its publication job receives repository write permission. After creation, it verifies the exact GitHub tag and asset digests against the approved source and signed files. A draft without a tag uses its saved commit target. Inspect any uncertain result before retrying.

## Cleanup boundaries

Workflow 09 defaults to `dry_run=true`, `older_than_days=7`, `scope=all-workflows`. Days 0 removes only the age restriction. Deleting a completed run deletes its attempts/logs/summaries and attached artifacts, including APKs. Active/current runs, repository files, Releases/assets and caches are preserved. The helper snapshots paginated candidates and rechecks repository/run/workflow/attempt/update identity immediately before deletion, then confirms absence with reads only. Separate REST reads/deletion cannot eliminate races with an external rerun; keep candidates quiescent.

Workflow 14 defaults to `preview=true`, `older_than_days=30`, `keep=5`. It selects only bot-authored published debug Releases with this setup's ownership marker and a matching lightweight tag/source identity. Drafts, production, immutable, recent, retained-newest and foreign/unmarked Releases remain. Release assets are part of deletion. Fresh release/asset/tag checks precede deletion; ambiguous outcomes fail without automatic mutation retries.

A preview is not a frozen approval for a later run. Inspect each selected deletion dispatch and export needed evidence first. Execution results belong in Current state; these procedures do not authorize cleanup or other workflow dispatches.

### Retain evidence before workflow cleanup

For each run whose evidence must survive, select a new ignored local directory. These read-only commands download its metadata, complete artifact-name inventory, artifacts and workflow logs; replace `RUN_ID` with the reviewed numeric ID:

```sh
sr_run=RUN_ID
mkdir -p local/verification
sr_evidence=$(mktemp -d "local/verification/actions-${sr_run}-XXXXXX")
gh api "repos/Hjjar-AI/ShiftReport/actions/runs/$sr_run" > "$sr_evidence/run.json"
gh api --paginate "repos/Hjjar-AI/ShiftReport/actions/runs/$sr_run/artifacts?per_page=100" \
  --jq '.artifacts[].name' > "$sr_evidence/artifact-names.txt"
gh run download "$sr_run" --repo Hjjar-AI/ShiftReport --dir "$sr_evidence/artifacts"
gh api "repos/Hjjar-AI/ShiftReport/actions/runs/$sr_run/logs" > "$sr_evidence/logs.zip"
```

Check every exit status. A failed/timed-out download is incomplete evidence; keep its diagnostics and finish the missing downloads before deleting the remote copy. Compare the downloaded artifact directories with the saved name inventory. Check ZIP integrity, parse results/XML, reconcile selected/observed/unique methods and passes/failures/skips, and inspect required PNGs/readiness observations. Preserve source/run/attempt/build receipts, APKs and exact R8 mappings needed to reproduce unresolved failures. Record unavailable/expired artifacts as limits rather than claiming complete retention. Keep evidence private; do not publish raw clinical/device dumps.

Write a SHA-256 manifest of the retained files and a local review receipt recording source, run/attempt, expected/retained artifacts, results and any limits. An existing `SHA256SUMS.json`/review pair can own these records; do not create a second evidence chronology. Recheck the manifest after downloads finish. Cleanup authority must name its scope/age/deletion selection; guide examples and prior previews grant no deletion authority.

Workflow09 defaults to preview. Inspect the preview unless the owner has already explicitly requested the concrete deletion selection; `older_than_days=0` means all ages and `scope=all-workflows` includes every workflow. After the approved deletion, retain workflow09's own logs and receipt, including confirmed removals/errors. Update Current state with the local evidence location and note that deleted run links are historical IDs. Preserve the cleanup run itself until its receipt is saved. If the owner requires cleanup before further verification, confirm the cleanup result before dispatching that verification. No automatic cleanup or repeated destructive request follows an uncertain result.
