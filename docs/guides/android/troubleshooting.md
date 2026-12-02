# Android troubleshooting

[Behavior/evidence](../../status/current-state.md) · [Build/cache/signing](build.md) · [Remaining checks](../../status/testing-handoff.md).

Use an installed development app under [AGENTS permissions](../../../AGENTS.md); these recipes grant no build/test/migration/destructive-device/reset authority. Keep captures local/redacted. Clean Logcat does not prove success.

## Doctor registry needs attention

«جلب سجل الأطباء» retrieves; «نشر سجل الأطباء» reviews/publishes doctors/teams/permissions/destinations. «عرض التعديلات» excludes local PIN/unchanged saves. Unrelated edits need not block patient publication; publish/correct invalid unpublished roster/assignment references first through the admin shortcut. Fetch invalidates previews. Publication replaces the complete reviewed shift, last-write-wins; check destination/UNKNOWN before retry.

## Build, cache and signing failures

Use [offline verification](build.md#cached-verification-without-packaging), [account/cache isolation](build.md#what-is-shared-and-what-is-private), [APK paths](build.md#find-the-apk), [version reservation](build.md#automatic-app-patch-and-version-code-increments) or [signing](build.md#shared-debug-signing). Inspect the failing path/task; preserve caches/pins.

## Existing top-level functions become unresolved

2 November owner `assembleDebug`: six changed UI files failed despite existing declarations. Read-only inspection of launcher-selected `~/.gradle/shiftreport-project-cache/build-output/app` found 82-byte `app_debug.kotlin_module` indexing only `ReportPreviewScreenKt`, with component classes still present; transformed/resource copies matched. This suggests incomplete incremental metadata, cause unproven. Checkout-local `app/build` was older, not selected.

4 November recurrence: owner `assembleDebug -Pshiftreport.autoVersion=false` failed at root/About/splash/theme callers. All reported declarations/packages exist. Read-only inspection of the work account's launcher-selected output found a24-byte module index with no package entries, alongside all eight relevant facade classes. The terminal account was not supplied; this does not establish another account's cache contents. Snapshot/hash inventory: `local/verification/kotlin-metadata-2026-11-04/`. Incomplete incremental metadata remains the likely cause; no production-source rewrite is indicated by these errors.

With explicit approval/build preflight, try one production-only non-incremental compile without packaging/version reservation:

```bash
./gradlew --offline -Pshiftreport.autoVersion=false -Pkotlin.incremental=false :app:compileDebugKotlin > /tmp/shiftreport-metadata-compile.log 2>&1
```

Recovery unrun. Preserve failure/generated state; do not delete caches or rewrite valid imports. A compile cannot establish runtime behavior.

## KSP cannot access FilterOutputStream.out

For `java.io`/`InaccessibleObjectException`, retain `kotlin.daemon.jvmargs=--add-opens=java.base/java.io=ALL-UNNAMED` in `android/gradle.properties` on the **Kotlin daemon** running KSP. Preserve toolchain/caches. [Arguments](https://kotlinlang.org/docs/gradle-compilation-and-caches.html#setting-kotlin-daemon-s-jvm-arguments); earlier owner build passed, not newer-source proof.

## KSP lookup cache cannot be read

`NegativeArraySizeException` in `IOUtil.readString`/`LookupSymbolExternalizer`/`FileToSymbolsMap`: capture trace/path; cause unproven. With approval/no writers, quarantine only the affected account's generated `app/kspCaches/debug` to a unique sibling. Preserve dependencies/app data/others' output. Earlier targeted repair passed an owner build. [Tracking](https://kotlinlang.org/docs/ksp-incremental.html).

## Capture one failure

Use installed platform-tools and an unlocked/authorized USB-debugging phone; check Windows drivers/Linux udev. From repo root, capture below, reproduce once, record exact Arabic action/error, stop Ctrl+C; preserve prior logs. CSV errors may appear only in a snackbar. Verify ignored/redacted captures with `git check-ignore -v local-debug/reproduction.txt`.

App-only: `adb shell pidof com.hos.rushdpatients`, then `adb logcat --pid=THE_PID -v threadtime`; refresh PID after restart. No hierarchy dumps during instrumentation. Wait for settled native search results; select the exact file. Picker timeout alone is not import failure.

```bash
adb devices -l
adb shell dumpsys package com.hos.rushdpatients
mkdir -p local-debug
adb logcat -v threadtime > local-debug/reproduction.txt
```

```bash
adb exec-out screencap -p > local-debug/error.png
adb shell uiautomator dump /sdcard/shiftreport-window.xml
adb pull /sdcard/shiftreport-window.xml local-debug/window.xml
adb shell rm /sdcard/shiftreport-window.xml
rg -n -i 'Rushd|AndroidRuntime|FATAL EXCEPTION|ANR|SecurityException|IOException|CSV|telegram|timeout|denied' local-debug/reproduction.txt
```

## Choose the right diagnostic

| Symptom | What to check |
|---|---|
| Device unauthorized/offline | Unlock/authorize, reconnect cable; inspect `adb devices -l`. Use `adb -s SERIAL …` with multiple devices. |
| Crash or freeze | Capture the full reproduction; `adb logcat -b crash -d` and `adb shell dumpsys activity lastanr`. |
| Unexpected restart/navigation | Record rotation, backgrounding, lock state and active form; `adb shell dumpsys activity activities`. |
| File picker/write failure | Provider, selected filename, nonzero bytes and exact error; retry local Downloads. Never infer success from file existence alone. |
| Patient CSV completes but Home stays empty | Check narrow `VBA import: parsed`/`applied` diagnostics and file metadata date without logging patient rows. Earlier builds imported into the date-matched ward without selecting it, including all-unchanged imports. The source fix selects the imported ward on confirmation; build/device acceptance is tracked in the handoff. Do not change CSV dates/IDs or clear app data as a workaround. |
| Network/sync failure | Connectivity, bot membership/admin/pin rights, project topics/key, exact sync state and pending/conflict indicator. Connectivity alone does not mean data is current. |
| Fetch says «لا يوجد ملف منشور بعد» | No current patient snapshot is available through the project index. Importing CSV saves locally; it does not publish. Use «حفظ البيانات شبكيا», review and confirm publication before fetching that list on another device. Report the separate upload error if review cannot open; repeated Fetch cannot create the first publication. Earlier ward layouts placed this notice under the status bar; source now puts notices below the toolbar. |
| Upload says «حدد أطباء المناوبة قبل إنشاء التقرير» | Open «حفظها شبكيا وإرسال PDF», choose and save the shift doctors at the first step, then return to Home for data-only upload review. Selecting doctors does not publish or send a PDF. Source now offers «اختيار أطباء المناوبة» directly from this warning; its existing report-screen selector retains ownership of roster changes. |
| Background work delayed | `adb shell dumpsys jobscheduler` and `adb shell dumpsys deviceidle`; record battery restrictions before changing them. |
| Memory/jank | `adb shell dumpsys meminfo com.hos.rushdpatients` and `adb shell dumpsys gfxinfo com.hos.rushdpatients`. |

Evidence collection must not clear data, uninstall, delete databases, force-publish or restore backups. SQLCipher copies stay encrypted/private. Bug reports/UI dumps may expose staff/patients; never publish tokens/PIN/passphrases/raw records.

## Blank ward or uninitialized drawer offset

Use the already authorized hosted workflow07 on disposable dummy-data AVDs; [focused commands](git-and-github.md#focused-emulator-follow-up) select the affected API/methods. Read each phase's `results.json`, `provenance.json` and `phase-errors.json` when present. Separate app failure, capture failure, instrumentation assertions and owned-cleanup errors; an overall red workflow does not identify which phase failed.

1. Retain the first blank PNG, later observations and expected heading bounds. Compare actual contrasting pixels in those bounds; a populated hierarchy, live process or successful screenshot command cannot prove visible text. The existing helper observes the same screen for up to45seconds, without relaunching or retrying the failed case. Uniform Light/Dark/AMOLED backgrounds must fail.
2. Record `ward_render_ready`/`ward_waiting_offset` alongside pixels. The latter reports a nonfinite drawer offset; fallback ward content can still be visible. Check closed startup, drawer opening, Back/scrim dismissal, RTL gestures and restoration separately. Visible cards alone do not qualify the drawer or complete the18-scene journey.
3. For an optimized crash, retain the exact Demo APK/build receipt and `emulator-demo-mapping-…` artifact. Retrace against that mapping's source/run/attempt/checksum, not another build's mapping. Distinguish the modal scrim from drawer placement/initialization using the resolved frame; inspect the pinned library source before changing layout/state behavior.
4. If optimization is suspect, compare `demo_minification=enabled` and `disabled` on the same source, API, Demo/configuration and font settings. Both build and consumer receipts must agree on the mode. An unminified pass is diagnostic evidence; shipping qualification still requires optimized pixels and journeys. A failure in both modes does not isolate a minifier defect.
5. For UI assertions, locate the exact source frame before editing expectations. Distinguish transient geometry from an actual runtime exception. If a fixture’s hot density change crashes SlotTable while moving popup content, dispose the old popup before changing density/remounting, matching appearance settings outside the editor; retain measured-growth/visibility/busy-state assertions. Await ordinary hint/animation settling without treating a runtime crash as timing. Tap the exposed scrim area: the centre of its full-window bounds may be behind the RTL sheet. A360dp fixture can fill the sheet maximum and expose no scrim at all; use the native viewport for this navigation case and retain a positive exposed-area assertion. Debug/Demo `drawer_state` logs contain only fixed phases, numeric offsets/anchors and enum ordinals; capture retains them through a strict full-line filter in `drawer-diagnostic.txt`. Compare initialization/open before and after the operation rather than assuming a NaN cause. The931f138 nondebuggable API23 trace has finite-945/0px anchors but keepsNaN after snap/Open; enum changes alone do not prove movement. The finite-start state resolves that path in optimized46974985130 at44c07ca on all five APIs. `drawer_probe` retains only integer raw bits from isolated NaN-start/finite-start state writes, plus the expected bits; it does not drive UI state. The pinned runtime source documents an [x86 NaN-comparison workaround for21/22](https://android.googlesource.com/platform/frameworks/support/+/1bb8ce494f6c12ba4083d5ca9711b2a93e53c1ab) and uses primitive equality at23+, which is evidence for an investigation, not proof of the API23 cause. The resolving probe reproduces the failed NaN-start write only on the tested nondebuggable API23 image; all18 optimized scenes pass there with finite-start storage. This identifies the failing path without proving which runtime/compiler component causes it. On API23 use the shared window screenshot helper; Compose `captureToImage` requires API26.

Keep numeric-only font phase/height diagnostics and source-scoped results with the failed images; do not broaden them into arbitrary UI-tree or credential logging. Record root-cause inferences as unconfirmed until a resolving optimized run passes. [Evidence retention](git-and-github.md#retain-evidence-before-workflow-cleanup) owns download/checksum/cleanup procedures; [the handoff](../../status/testing-handoff.md) owns remaining checks, not this recipe.

## Current files

| File/data | Required representation |
|---|---|
| Patient CSV | Schema 8, 24 named columns/quoted shift metadata; explicit task JSON and ordered lab-group JSON |
| Telegram patient snapshot | Bundle 1 referenced by pinned sync-state v4; not an XLSX document |
| Doctor spreadsheet | Schema 1, UTF-8 with/without BOM, exact header below |
| Join | Password-encrypted `.srjoin.json`; connection/topics/key inside ciphertext |
| Backup | Password-encrypted `.rpb` |
| Encrypted Telegram data | `SRDATA1` files / `SRMSG1:` text; readable PDFs are intentional |

Excel Save as CSV cannot replace app metadata/bundle encoding; old XLSX-pinning workflows are unsupported. [Protocol](../../reference/telegram-protocol.md).

## Joining and empty exports

Protected join/password only; zero bytes invalid. Android 10+ prefers verified JSON in `Downloads/ShiftReport`, optionally share/picker; older Android primarily shares. Record save result; retry a fresh local export. Original empty-provider cause unknown. Doctor/backup encrypted staging retains random IDs/counts through recreation; cancel/verification failure cleans owned output. Expired admin needs new login/export.

Wrong keys/passwords/tampering fail; recover the correct key. Pre-login reconnect preserves state and rejects changed project/key/topics. BotFather revokes tokens. Enrolled admin may use PIN; erased devices need join/enrollment.

## Doctor CSV import

Check selected file/provider timestamp; use an untouched same-app registry export as control. Import separates preparation/review/commit; “saved locally, sync failed” needs sync diagnosis, not repeated mutation. Registry/actor changes can invalidate review.

Required header:

```text
schema_version,id,first_name,last_name,full_name,gender,clinical_role,supervisor_group_chat_id,telegram_id,telegram_username,custom_title,rank,is_permanent_admin,extra_options,updated_at,deleted_at
```

### Local file validation

Read-only; prints counts, never doctor records:

```bash
python3 - <<'PY'
import csv
from collections import Counter
from pathlib import Path

path = Path("doctors-import.local.csv")
required = [
    "schema_version", "id", "first_name", "last_name", "full_name", "gender",
    "clinical_role", "supervisor_group_chat_id", "telegram_id",
    "telegram_username", "custom_title", "rank", "is_permanent_admin",
    "extra_options", "updated_at", "deleted_at",
]
with path.open(encoding="utf-8-sig", newline="") as stream:
    reader = csv.DictReader(stream)
    rows = list(reader)

print("header_exact:", reader.fieldnames == required)
print("row_count:", len(rows))
for field in ("id", "full_name"):
    values = [(row.get(field) or "").strip().casefold() for row in rows]
    counts = Counter(value for value in values if value)
    print(field + "_duplicate_count:", sum(count > 1 for count in counts.values()))
telegram = [(row.get("telegram_id") or "").strip() for row in rows]
counts = Counter(value for value in telegram if value)
print("telegram_duplicate_count:", sum(count > 1 for count in counts.values()))
print("blank_required_count:", sum(
    not (row.get(field) or "").strip()
    for row in rows for field in ("schema_version", "id", "first_name", "last_name")
))
print("rows_with_extra_columns:", sum(None in row for row in rows))
PY
```

`blank_required_count` includes optional name parts; only schema/ID blanks are required-field errors.

Inspect encoding/size/first bytes without printing records:

```bash
file -bi doctors-import.local.csv
wc -c doctors-import.local.csv
xxd -l 16 doctors-import.local.csv
```

UTF-8 BOM is optional; UTF-16 is unsupported.

### Spreadsheet pitfalls

CSV UTF-8 (BOM optional), exact header/schema1; no ANSI/UTF16/XLSX. Preserve numeric IDs (negative group IDs, no scientific notation/separators/`.0`), CSV quoting and unique active admin ranks. Blank Telegram IDs allowed; doctor IDs required; name parts optional. Gender `M/MALE/F/FEMALE`; roles `RESIDENT/SUPERVISOR`.

## Tasks and reports

Tasks are explicit text/done records; pending excludes completed. Stored ownership/deadlines/stamps remain storage-only. No parsed notes/overdue counters/minute refresh/rollover; 09:30 labels the continuing ward.

Use dummy DEMO PDFs: Arabic/Latin, long text/tasks/badges, order/continuations/headings/footer. Android A5 cards always place two clinical columns below demographics/badges. In Acrobat/browser inspect search/copy/selection/index/name/Previous/Next/print. A5≈420×595pt; `pdfinfo`/`pdftotext -enc UTF-8` cannot establish viewer behavior. [Remaining checks](../../status/testing-handoff.md).

## Appearance and navigation

Inspect appearance/accent independence, neutral diagnosis/shared severity, field focus/error/disabled, large Arabic wrapping, 48dp targets, IME/fold/dock clearance. Bulk expansion immediate, individual brief. Filtered/pinned demo rounds advance only after successful Save-next, never invalid/discard/no-successor. [Limits](../../status/current-state.md#verification-and-limits).

## Report a problem

Record app/source/OS/device/viewer, steps, expected/actual/error, file/provider facts, local-save/remote-send and redacted timestamps. Separate static/build/device/live evidence; keep logs private/ignored, without credentials/clinical records.
