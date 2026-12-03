# Completed work

[Current behavior and results](current-state.md) · [Remaining checks](testing-handoff.md) · [Roadmap](roadmap.md)

## December 2026

| Date | Milestone |
|---|---|
| 4 Dec | Removed the weekday/date dot and the psychiatric count colon from the Android A5 card index. Reduced the space before the companion dot to one. |
| 3 Dec | Android About and splash share the wordmark and credit layout, with the main developer prominent and credit titles fitted to one line where readable. The regular and round launcher artwork have a thicker white outline. |
| 3 Dec | Android patient and resident assignment PDFs use Arabic filenames and repeat the captured weekday/date beside the title at 14/15 pt. The patient PDF omits empty supervisor columns, fits patient and supervisor names on one line at up to 12 pt, and uses 10.5 pt resident summaries. The resident export lists full names under active supervisors and saves the reviewed bytes. Both show the supervision credit at title size. |
| 3 Dec | Android A5 card index date and totals share one measured line, using up to 15 pt for counts and a 1 pt smaller date. Updated the PDF and resident-roster test expectations. |
| 1–3 Dec | Completed Android assignment pages and Save-to-review flow, the shared Arabic weekday label, ward card and filter refinements, accent-tinted transfer actions and the Normal/Large/Extra large font choices. A5 card PDFs use optional badges and priority sections below demographics. |
| 1–3 Dec | Fixed hosted Android 6 drawer placement with finite-start swipe state. Added reviewed core and extended emulator inventories and workflow 07 evidence aggregation, source and APK provenance checks, cancellation checkpoints and manual follow-up commands. [Qualification](current-state.md#expanded-android-verification) · [Workflow procedure](../guides/android/git-and-github.md#final-emulator-report-and-manual-follow-up). |

## November 2026

| Date | Milestone |
|---|---|
| 29–30 Nov | Android and hosted tooling now use the coordinated Gradle, AGP and Kotlin pins. Added the optimized debug-signed clinical update option, bounded emulator batches, release provenance checks and the outgoing private-path guard. [Build and signing](../guides/android/build.md). |
| 29–30 Nov | Simplified Android ordering to five draggable rules and a single Restore default action. Fresh and renewed defaults use women first, then alphabetical name. Added the shared backup size bound and fixed protected join-file replacement with exact-byte verification. |
| 23 Nov | Separated the clinical and offline demo Android APKs. They share the original debug signing identity and use separate package IDs and hosted capture routes. |
| 15–17 Nov | Unified adaptive Android presentation, compact spacing, forms and report review. Added the typed local cosmetic preference store, clearer Arabic setup/ward actions, and the 09:30 display day with one-based admission counts. |
| 15–16 Nov | Refined A5 card typography, clinical columns, team/roster wrapping and full-page navigation. Reports keep the reviewed date and artifact bytes. Opening PDFs became optional while final review and delivery confirmation remain required. |
| 15 Nov | Added Android doctor-selection refresh and local PIN recovery. Added the Android 6–7 PBKDF2 fallback for protected joins, backups and PIN hashes. |
| 15 Nov | Added repository integrity, workflow policy and hosted Android verification tooling. Expanded focused verification for recovery, Arabic input, preferences and report review. [Git and GitHub](../guides/android/git-and-github.md). |
| 4–5 Nov | Fixed Android CSV import ward visibility, sync notice positioning and clipped doctor results. Added reviewed supervisor group/topic routing. Adopted the «مناوب» wordmark and launcher branding. |
| 2–5 Nov | Built and aligned the local Flask client with Android formats and workflows, including encrypted state, draft recovery, reviewed PDF delivery, topic routing and protected joining. Retained scoped live reads, transport and dummy-project receipts. [Web capabilities](../reference/web-capabilities.md). |
| 2–3 Nov | Started the dummy-only iPhone Pyto host. Aligned archived desktop card/editor presentation, Tajawal typography and A5 layouts. Added ordered, dated lab groups across storage, CSV, backups, reports and current-format clients. |
| 1–4 Nov | Consolidated Android RTL controls, forms and navigation. Added the standalone Arabic guide, direct patient Edit, compact ward shortcuts, food/drink demo records and a three-second splash with tap skip. Reviewed data-only network upload uses the existing final confirmation. |
| 1 Nov | Repaired Fetch replacement/Undo, privileged identity and setup, CSV/ward identity, exact-copy approval, draft and recovery guards. Database 7 removed the daily identity constraint while preserving rows and unique Telegram accounts. [Architecture](../reference/architecture.md). |

## October 2026 and earlier

- Adopted the continuous ward, explicit drafts and recycle recovery, protected join and reconnect, and reviewed publication with durable UNKNOWN receipts.
- Added exact-byte export, A5 index links, compact RTL navigation and an isolated memory-only demo.
- Completed permanent-admin transfer, roster/import guards and current-format interoperability. Preserved original spreadsheets and VBA.

## Documentation consolidation

The [documentation index](../README.md) maps current behavior, remaining checks, commands and design decisions to their owners. [Historical consolidation scope](archive/documentation-consolidation.md).
