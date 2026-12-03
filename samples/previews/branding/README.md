# Android branding

Selected source: [`munawib-wordmark-transparent-v6.png`](munawib-wordmark-transparent-v6.png), with the [final spacing prompt](munawib-wordmark-transparent-v6.md). The black custom Arabic wordmark retains tashkīl and a narrow white outline; the launcher label is plain «مناوب». The final sukūn is raised and shifted left, with other vowel marks separated from the lettering. Earlier numbered candidates and their prompts retain the owner's design iterations; they are not active app resources.

[`prepare_android_bitmaps.py`](prepare_android_bitmaps.py) derives transparent `app_wordmark.png`, two 432 px launcher PNGs, and five sizes of lossless WebP for each launcher shape. It removes near-transparent generation residue, normalizes opaque pixels and trims empty canvas. The launcher art has a slightly thicker white outline. The regular icon fits the full width and the round icon fits within the circular mask. Run with an existing Pillow installation.

```bash
python3 samples/previews/branding/prepare_android_bitmaps.py
```

[`AppBrandMark`](../../../android/app/src/main/java/com/hos/rushdpatients/ui/components/AppBrandMark.kt) owns untinted, aspect-preserving display in Android. The [About/splash guide](../../../docs/guides/android/about-and-splash.md#app-wordmark-and-launcher-bitmaps) maps the runtime resources and entrance behavior. About displays the selected app wordmark and credits without the old hospital emblem. Both old emblem images have been removed from Android build resources; other clients' branding is unchanged.

PNG transparency, resource XML and circular-mask geometry were inspected locally. Android compilation/device appearance and animation acceptance are tracked only in the [handoff](../../../docs/status/testing-handoff.md).

[`android-branding-preview.png`](android-branding-preview.png) shows the wordmark and both launcher variants on light and dark backgrounds. The original source inspection receipt is at `local/verification/android-branding-2026-11-04/source-checks.json`.
