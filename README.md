# ShiftReport

ShiftReport is an Arabic-first Android application for hospital shift handoff, ward patient tracking, Telegram-backed report delivery, and offline clinical continuity. The APK is hospital-agnostic: one build can be configured for different hospitals without embedding their bot token, group IDs, or administrator identity.

The application uses Jetpack Compose, Room with SQLCipher, Hilt, WorkManager, Kotlin coroutines, and the Telegram Bot API. It supports Android 6.0/API 23 and newer.

## Repository layout

| Folder | Contents |
|---|---|
| [`android/`](android) | Android Studio/Gradle project, app source, wrapper and Android-local settings |
| [`old/desktop/`](old/desktop/README.md) | Archived Python CustomTkinter client for Windows and Linux, setup and launch scripts |
| [`old/excel/`](old/excel/README.md) | Archived Excel/VBA client, workbook generator and setup |
| [`web/`](web/README.md) | Independent local Flask/Jinja client on Python 3.8.10 following Android functionality; local workflows and dummy demo; [functional map](docs/reference/web-capabilities.md) |
| [`iphone/`](iphone/README.md) | Initial dummy-only Pyto host reusing `web/`; iPhone runtime/adapters remain in development |
| [`docs/`](docs/README.md) | Shared architecture, current state, guides and roadmap |
| [`samples/`](samples/README.md) | Fictional CSV data, generators and A5 preview sources |
| `local/` | Ignored private Excel originals, local guides, toolchains and verification evidence |

Open **`android/`** in Android Studio. For the PC client, use the launch scripts inside **`old/desktop/`**. Each platform keeps its existing application identity and shared Telegram formats. Root-level Git metadata and repository instructions stay shared.

## Current capabilities

Continuous ward, optional profiles, multiline clinical/labs and inline text/done tasks; search/group/stored sorting, recycle, retained drafts and Save-next. Reviewed A4/A5 reports, unlimited active roster, doctor CSV, encrypted local data/PIN/biometrics and protected-file join. Telegram uses manual complete-snapshot publication and exact-artifact delivery with durable UNKNOWN; clinical Save is last-save-wins. Demo is memory-only. [Current behavior and limits](docs/status/current-state.md).

## First launch

[Arabic Telegram setup](docs/guides/telegram-setup.md).

The clinical APK opens Join/Create. The separate Demo APK can be installed alongside it and opens the offline demo directly.

| Path | Use |
|---|---|
| Separate Demo APK | In-memory sample-CSV food/drink patients and tree doctors; real offline forms/tasks/cards/dashboard/preferences and explicit DEMO-labelled PDF export. No credentials, Telegram or clinical DB writes; reset/exit discards clinical changes. Isolated appearance choices may persist. |
| Join (default) | Import administrator’s protected `.srjoin.json`/password; bot/group/topics/key come from the file. Validation retrieves pinned doctors; no manual join fields. |
| Create | BotFather bot, group admin/send/pin rights, hospital/group/optional topics and first admin; optionally generate shared encryption key. Existing Android pin requires explicit reviewed override; old history remains. |

Token replacement: admin → [BotFather](https://t.me/BotFather) revoke/regenerate same bot → Settings/Security/Reconnect/Replace token → validate/save → export new protected join for other devices. Retains clinical state/key; other project/key/topics blocked. Hospital name is configuration; emblem/About remain product identity.

## Security and data handling

Credentials/topics/key live in encrypted preferences, outside APK/Room/backups. Optional topics: blank means General. SQLCipher protects clinical Room; Android backup disabled. Cosmetic display preferences use a separate app-private unencrypted store for startup styling. Join/backup files are password encrypted; share passwords separately.

Optional AES-256-GCM protects Telegram bundles/tasks, doctors, pinned state and text documents; PDFs/captions/Telegram metadata deliberately readable. Keep protected join/password for key recovery; existing unencrypted projects retain their mode. Conversion/key rotation are not implemented.

Admin mutations are authorized below navigation; clinical saves retain existence/shift/assignment checks without revision prompts. Telegram offers reviewed complete snapshots/last-successful-write-wins, without atomic simultaneous collaboration or required backend. [Architecture](docs/reference/architecture.md). Appearance/accent are independent; uncommon PDF settings stay Advanced; expanded cards retain full content.

## Implementation status

[Current evidence/limits](docs/status/current-state.md#verification-and-limits) · [Production signing and deferred proposals](docs/status/roadmap.md) · [Remaining device/runtime checks](docs/status/testing-handoff.md).

## Project documentation

[Documentation index](docs/README.md) · [Arabic setup](docs/guides/telegram-setup.md) · [Desktop workflow](old/desktop/README.md) · [Agent rules](AGENTS.md).

## Developer commands

Run these existing Android commands from the Android project directory:

Follow the [workstation preflight and build guide](docs/guides/android/build.md#cached-verification-without-packaging) before execution. On the shared workstation, `./gradlew --stop` affects daemons for the selected Gradle version in the common Gradle home, including other projects using them; coordinate before stopping them. For verification builds, add `-Pshiftreport.autoVersion=false` to preserve the recorded app version.

```bash
cd android

# Build the debug APK
./gradlew assembleDebug

# Build the release APK
./gradlew assembleRelease

# Build the release Android App Bundle (AAB)
./gradlew bundleRelease

# Compile Kotlin without packaging an APK
./gradlew :app:compileDebugKotlin

# Install the debug APK on a connected device
./gradlew installDebug

# Clean generated build files
./gradlew clean

# List all available Gradle tasks
./gradlew tasks

# Build the debug APK with detailed error output
./gradlew assembleDebug --stacktrace

# Stop active Gradle daemons
./gradlew --stop
```

Generated files are normally located under these paths relative to `android/`:

```text
app/build/outputs/apk/debug/
app/build/outputs/apk/release/
app/build/outputs/bundle/release/
```

On this registered shared workstation, the corresponding module directory is `/opt/android-shared/gradle/projects/shiftreport/17cf4930468dcc70/build/app/`; explicit build-root overrides take precedence. See [build paths and APK exports](docs/guides/android/build.md#find-the-apk) for the managed output and exported copies.

Release requires a protected production keystore and has no debug-key fallback. See the [cache/signing guide](docs/guides/android/build.md); never commit signing material or credentials.
