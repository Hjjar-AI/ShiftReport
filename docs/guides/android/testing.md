# Android tests

[Results](../../status/current-state.md#verification-and-limits) · [Remaining checks](../../status/testing-handoff.md) · [Device procedures](device-checks.md) · [Desktop/live](../desktop/testing-and-interop.md)

Workflow **07** offers `profile=core` (the preserved101-method selection) and `profile=extended` (400 explicitly reviewed offline methods). Choose `operation=both` for instrumentation plus separate clinical/Demo captures, or select either phase. `api=both` preserves23/35; `all` selects23/29/34/35/36; each API is also individually selectable. API37 remains pending: an explicit request fails availability before building when Google's catalog lacks its default x86_64 image. API29 represents Android10, not Huawei-specific acceptance.

Extended methods run in deterministic batches of at most50, with at most two independent hosted AVD jobs concurrently. All batches share this run/attempt/source's checksum-verified APK bundle; captures run only in the first batch per API. Job labels use one-based numbers (`API 23 · batch 1 of 8`); JSON retains zero-based `batch=0`. With400 methods, each API has eight batches. Batches bound execution and permit focused failure follow-up; they do not retry failed tests automatically. [Focused dispatch commands](git-and-github.md#focused-emulator-follow-up) select reviewed methods/APIs; there is no batch-number dispatch input. The core/extended JSON inventories and nine reasoned exclusions under `.github/` are reviewed source. Unknown/duplicate selectors and unreviewed new methods fail planning. Exclusions cover two online-only production sends, two physical biometric cases, two real/private-provider cases, the private CSV case, external PDF-viewer acceptance and device-specific performance. Skips, missing results and timeouts fail rather than count as passes.

The extended optimized Demo journey checks actual contrasting text pixels in expected bounds through cards, drawer/Back, report entry, recreation, font settings and Light/Dark/AMOLED. Uniform backgrounds cannot pass. It never confirms delivery. `demo_minification=disabled` is a same-source hosted diagnostic, never shipping qualification; the enabled default retains optimization. Receipts verify that choice along with source/run/attempt/version/checksum.

Workflow **16** (`confirm=true`, `operation=coverage|mutation|both`) adds opt-in JVM line/branch HTML/XML measurement with test-only JaCoCo0.8.16 and six isolated deliberate-defect checks. Coverage reports gaps without a percentage gate and excludes generated R/BuildConfig/Hilt/Dagger/Room/serialization classes; it measures JVM execution, not device coverage. Ordinary builds remain uninstrumented. The mutation baseline and each owned temporary worktree use focused existing sort/date/readiness tests. Only observed failing test results kill a defect; compilation failures, missing XML, skips, timeouts and survivors fail verification. Patches, hashes, XML and logs are retained. The generated PDF case uses256 reproducible strings (seed `0x52555348`, at most256 code points; widths1/80/150/240).

Use workflow **03** for ordinary JVM/production compilation, **04** for lint and **00** for workflow policy/syntax. [Git/GitHub operations](git-and-github.md) owns dispatch/signing details. Every workflow stays manually dispatched. Source counts and qualified execution evidence live in Current state; remaining execution stays in the handoff. When optimized captures are already qualified on the same application source, use `operation=instrumentation` for a broader method selection and retain the earlier capture receipts. Count method definitions separately from repeated API/focused executions; verify each API's inventory, zero missing/duplicate outcomes, shared producer provenance and cleanup before closing the handoff.

Inventory/results/limits belong in Current state; handoff alone lists remaining checks. Separate source inventory, focused passes and device runtime. Record opt-ins/owner skips; overlapping runs add no unique coverage. This guide grants no test/build permission.

## Coverage map

| Area | Existing coverage |
|---|---|
| Clinical/tasks/lab groups | Optional profiles, validation/search/filter/counts, guarded last-save-wins, checklists, grouped-lab codec/mapper/draft/search/review/wire, rollback/sort/report/export and stored metadata round trips |
| Security/storage | PIN/lockout/live authority, encrypted DB/settings/join/backup, current initial-schema persistence (historical upgrade cases removed at owner request), same-project reconnect, key/topic protection, cancellation/secret cleanup |
| Sync/delivery | Reviewed uploads/download Undo, pointer/history/mutex races, independent clients, UNKNOWN receipts, duplicate permission, write failure and actor revocation |
| Reports/Telegram | Readiness/fingerprints, exact PDF review, Room consistency, long Markdown/Unicode chunks, retry/rate-limit/cancellation/intercepted transport |
| Device/UI | Production navigation, privacy/recreation/pickers, editor/tasks/roster, setup 200% text/scrolling, adaptive/synthetic folds, clipboard/splash/native PDF/process-kill/scrolling |
| Shared fixtures | `Fixtures`, `ViewModelFixture`, `DeliveryFixture`; device DB/repository/sync/production UI, isolated per case |

## Run deliberately

[AGENTS.md](../../../AGENTS.md#authorization-and-execution) requires build/test authorization and preflight before every Gradle attempt; reuse existing session approval within its scope. Preserve others' work/caches/versions; use durable tools. Current pin: Gradle 8.14.8/Java 21, Java/Kotlin target 17, SDK 34. Hosted compilation/JVM/lint already qualify that wrapper on their recorded sources; older Gradle8.7 receipts retain their historical scope. [Current state](../../status/current-state.md#verification-and-limits) owns the source-qualified results, and the handoff owns specific outstanding changes.

From `android/`, define this shell helper: offline, one worker, in-process Kotlin, no version reservation.

```sh
srgradle() {
  ./gradlew --offline --no-daemon --max-workers=1 -Dorg.gradle.parallel=false \
    -Pkotlin.compiler.execution.strategy=in-process -Pshiftreport.autoVersion=false \
    -Pshiftreport.isolatedTests=true "$@"
}
srgradle :app:compileDebugKotlin :app:compileDebugUnitTestKotlin \
  > /tmp/shiftreport-test-compile.log 2>&1
srgradle :app:testDebugUnitTest > /tmp/shiftreport-jvm.log 2>&1
```

Focus JVM with `--tests 'fully.qualified.ClassName'`. Delivery fixtures: `domain.report.ReportDeliveryLedgerTest`, `domain.report.ReportDeliveryLedgerSafetyTest`, `network.ReportSenderTest`, prefixed `com.hos.rushdpatients`.

Device checks build/install debug app/test APKs: compile first, use the owner-selected phone and exclude Desktop export. Keep `shiftreport.isolatedTests=true` through compile/execution: debug ID `com.hos.rushdpatients.verification` and package-relative provider authorities isolate startup/DB/preferences/keystore/WorkManager from the clinical app, alongside per-case fixtures. Normal IDs/versions stay unchanged. Pull/inspect only the verification package's artifacts/storage.

```sh
srgradle :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin \
  > /tmp/shiftreport-device-compile.log 2>&1
srgradle -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true \
  -x :app:exportDebugApk :app:connectedDebugAndroidTest \
  > /tmp/shiftreport-device.log 2>&1
```

Focus with `-Pandroid.testInstrumentationRunnerArguments.class=com.hos.rushdpatients.ui.ProjectSetupOverrideTest`; accepts other classes, comma-separated classes or `Class#method`. Select `ANDROID_SERIAL` for multiple phones. [Device procedures](device-checks.md) owns opt-ins/prerequisites.

Count failures/errors/skips from JUnit XML, not console duplicates. Resolve the module output from the actual invocation: `-Pshiftreport.buildRoot=/path` puts `:app` under `/path/app/`; without that property, standard module `android/app/build/` applies. The wrapper supplies workstation/account defaults; [Build output ownership](build.md#what-is-shared-and-what-is-private) owns those paths. Hosted jobs use their explicit per-run output roots. Relative to the effective app output, JVM XML is in `test-results/testDebugUnitTest/` and device XML in `outputs/androidTest-results/connected/debug/`. Archive source/device/API/XML/failures in ignored `local/verification/`; update Current state. Use the [retention procedure](git-and-github.md#retain-evidence-before-workflow-cleanup) before workflow expiry or approved cleanup.

## Fixture rules

Use beverage patients/tree doctors, isolated Room/preferences/files and intercepted HTTP; never clinical storage/real credentials. Prefer deferred barriers/virtual clocks to sleeps. Cancel collectors, close DBs, remove only owned temporary files. Device methods use camelCase; spaced backticks can yield D8-invalid coroutine names.

PDF/FileProvider fixtures use `IsolatedPdfContext`, verification-app cache roots and unique owned previews. Per-case overrides cannot change roots for one cached provider authority; never broaden provider paths. Hardware/provider/live probes remain opt-in; skips are not verification. [Remaining limits](../../status/testing-handoff.md) are no edge-case backlog.
