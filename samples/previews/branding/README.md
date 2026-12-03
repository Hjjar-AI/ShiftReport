# Android branding

The approved Android artwork comes from the transparent [Munawib wordmark](munawib-wordmark-transparent-v6.png) and its [final spacing prompt](munawib-wordmark-transparent-v6.md). The launcher label is plain «مناوب». The artwork has a raised sukūn and separated vowel marks. Earlier prompts record the design iterations. The removal and retained-file checksums are recorded in `local/verification/android-branding-prune-2026-12-03/receipt.json`.

[`prepare_android_bitmaps.py`](prepare_android_bitmaps.py) derives transparent `app_wordmark.png`, two 432 px launcher PNGs, and five sizes of lossless WebP for each launcher shape. It removes near-transparent generation residue, normalizes opaque pixels and trims empty canvas. The launcher artwork has a heavier white outline around the lettering and vowel marks. The regular icon fits the full width and the round icon fits within the circular mask. Run with an existing Pillow installation.

```bash
python3 samples/previews/branding/prepare_android_bitmaps.py
```

[`AppBrandMark`](../../../android/app/src/main/java/com/hos/rushdpatients/ui/components/AppBrandMark.kt) owns untinted, aspect-preserving display in Android. The [About/splash guide](../../../docs/guides/android/about-and-splash.md#app-wordmark-and-launcher-bitmaps) maps the runtime resources and entrance behavior. About displays the selected app wordmark and credits without the old hospital emblem. Both old emblem images have been removed from Android build resources; other clients' branding is unchanged.

PNG transparency, resource XML and circular-mask geometry were inspected locally. Android compilation/device appearance and animation acceptance are tracked only in the [handoff](../../../docs/status/testing-handoff.md).

[`android-branding-preview.png`](android-branding-preview.png) shows the wordmark and both launcher variants on light and dark backgrounds. The original source inspection receipt is at `local/verification/android-branding-2026-11-04/source-checks.json`.
