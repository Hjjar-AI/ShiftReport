# Remaining work

[Current state/limits](current-state.md) · [Completed work](changelog.md) · [Optional UI](../decisions/android-ui-options.md)

## P0 — production signing

Owner protected production key/certificate required. Local/CI inputs exist without debug fallback; signed release unverified. [Inputs](../guides/android/build.md#production-release-signing).

## Android 6 rendering blocker — approved 2 December

Resolve the ward drawer initialization failure on the optimized Android6 Demo while retaining protection against pre-offset scrim drawing. The same-source hosted minification switch and expanded verification infrastructure are implemented; their execution belongs solely in the handoff. The931f138 diagnostic shows finite anchors but an offset that staysNaN after snap/Open on nondebuggable API23. Current source replaces that state with the already-included finite-start public swipe state, preserving Material3 presentation and existing controls/persistence/RTL/motion thresholds. This correction still needs qualification before the rendering blocker is resolved; the underlying runtime/compiler cause remains unconfirmed.

## Web project creation — existing pins

Deferred by owner on 4 November 2026; document only, no implementation now. Web creation currently rejects a group with an existing pinned message. Remove the requirement to manually unpin it: creation should review the existing pin and require explicit confirmation before creating and pinning the new project index, retaining live group-admin/configuration/changed-pin guards. Existing group messages and files must remain; clearing the group is not required.

## Future — Android UI naming cleanup

Deferred by owner during the 17 November UI review: replace screen-numbered string names used by shared components with semantic names, and shorten fully qualified UI references with ordinary imports. Preserve displayed Arabic wording and behavior. The selected adaptive-layout/component work is recorded in the changelog; remaining verification belongs only in the handoff.

## Far future — optional voice dictation

Field-by-field diagnosis/treatment/follow-up → guided sections → optional whole-handoff suggestions. Prefer local; retain typing/editable drafts/visual review/Save. Evaluate Syrian/mixed Arabic-English,drug names/doses,available languages,device/storage needs.

Candidates: explicit on-device [SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer), multilingual Whisper/[whisper.cpp](https://github.com/ggml-org/whisper.cpp), Arabic-capable [Sherpa-ONNX](https://k2-fsa.github.io/sherpa/onnx/index.html). [Google cloud recognition](https://docs.cloud.google.com/speech-to-text/docs/speech-to-text-supported-languages) requires deliberate external audio processing,connectivity,credentials/cost. Whole-handoff mapping may use Arabic section labels/language model; always reviewed.

## Far far future — multiple sections per project

Entire feature deferred by owner; no implementation now. Named sections, app-level permissions (all access by default), optional destination overrides and complete-project CSV preservation. Revocation applies on successful online permission refresh and removes affected unsaved drafts. Patient transfers remain an option when scope is revisited. Existing project encryption stays; Android/desktop storage and snapshot compatibility require future design and explicit authorization. [Retained decisions/design](../decisions/multiple-sections.md).

## Far far future — optional specialty templates

Presentation presets: psychiatry(mental state/sleep/behavior/response/observation), medicine(problems/investigations/response), surgery(procedure/wound/drains/diet/mobility), pediatrics(weight/feeding/hydration). Admin preview of field order/emphasis/prompts/outlines/badges/headings. Fixed diagnosis/treatment/follow-up/labs storage/report mappings; no automatic findings,prescribing,deletion or hidden saved content. New searchable measurements/clinical fields need separate model/persistence/sync/report authorization.

Stable template IDs/names/presentation in optionally encrypted Telegram file referenced by pin; local cache/ordinary fetch/project default/reviewed admin last-successful-write-wins. Unsupported/missing → standard; older clients need compatibility handling. Updates apply only to new forms, preserving open drafts/layouts and all saved/report content.
