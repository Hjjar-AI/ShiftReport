# Edit About and splash content

Edit [strings_about.xml](../../../android/app/src/main/res/values/strings_about.xml), used by both screens. Rebuild/install to see changes; agents need [build approval](../../../AGENTS.md). Wording edits need no version/database/connection changes.

Change text inside the tags; preserve resource names:

| Resource | Appears in |
|---|---|
| `about_app_title` | Main title on both screens |
| `about_subtitle`, `about_splash_subtitle` | About/splash subtitles; both currently empty, so neither screen shows a specialty subtitle |
| `about_supervisor_role`, `about_supervisor_name` | Main developer heading and name on both screens |
| `about_development_note` | AI assistance note under the developer's name |
| `about_technical_role` | Shared technical-credit heading, also referenced by `about_splash_technical_role` |
| `about_contributors_prefix` | Optional prefix before the technical contributor names |
| `about_technical_contributors` | Shared names, one `<item>` per person in display order |
| `about_testers_role`, `about_testers` | Heading/names; one `<item>` per tester, Arabic alphabetical order. Comma-separated paragraph with nonbreaking spaces within names |
| `about_original_role`, `about_original_author_name` | Shared original Excel/report credit |
| Remaining `about_*` strings | Page/version labels and accessibility descriptions |

Example:

```xml
<string name="about_app_title">عنوان التطبيق هنا</string>
```

Add/remove `<item>` lines within existing arrays; do not duplicate arrays. Preserve logo/credits unless their change is intended.

Use UTF-8 Arabic, intact XML tags, `&amp;` for `&`, `&lt;` for `<`, `\n` for line breaks, `\'` for literal apostrophes and `\"` for literal double quotes.

Version comes from `android/gradle/app-version.properties`; artwork, typography, spacing, animation and three-second splash timing remain in screen/resource code.

## App wordmark and launcher bitmaps

The launcher label and accessible app title use plain «مناوب»; the bitmap contains «مُنَاوِبْ» with spaced vowel marks, black lettering, white glyph outlines and transparent surroundings. The approved artwork and design prompts are in the [branding folder](../../../samples/previews/branding/README.md).

`AppBrandMark` displays `drawable-nodpi/app_wordmark.png` at its natural aspect ratio in splash, About and the temporary privacy screen. About displays the app wordmark and all credits. Both old hospital emblem images were removed from Android build resources. The API 26+ launcher wrappers use separate regular and round PNGs, and five density folders supply their lossless WebP counterparts. The regular icon fills the available width. The round icon fits the same lettering inside a circular mask. Android displays the artwork without theme tinting.

To regenerate only these image resources with Pillow already available:

```bash
python3 samples/previews/branding/prepare_android_bitmaps.py
```

About and splash share the same reading width, wordmark size and credit order. The main developer appears in a highlighted card, followed by technical contributors, the original Excel report credit and testers. About shows the version below the credits.

`SplashIntroScreen.kt` fades the wordmark in while sliding it horizontally from the RTL start edge (right) over `UiMotion.splashWordmarkMillis` (650ms). The credits fade in together at their final positions. Reduced motion shows both immediately. Entrance state survives recreation. `LaunchSplashState` owns the independent three-second deadline, tap skip and expired-hold release behavior.
