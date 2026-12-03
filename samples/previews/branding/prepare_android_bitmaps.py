"""Derive Android bitmaps from the selected wordmark; requires Pillow.

Run from any directory: python3 samples/previews/branding/prepare_android_bitmaps.py
The generated candidate stays intact. Remove near-transparent generation residue
and fit the outlined lettering to regular and round launcher bounds.
"""

from math import hypot
from pathlib import Path

from PIL import Image, ImageFilter


HERE = Path(__file__).resolve().parent
RES = HERE.parents[2] / "android/app/src/main/res"
SOURCE = HERE / "munawib-wordmark-transparent-v6.png"
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def launcher_bitmap(wordmark, size, *, round_radius=None):
    width = size
    if round_radius is not None:
        # Reserve one output pixel for centering and resampling at the circular edge.
        width = int((size / 2 - 1) * wordmark.width / round_radius)
    height = round(width * wordmark.height / wordmark.width)
    fitted = wordmark.resize((width, height), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(fitted, ((size - fitted.width) // 2, (size - fitted.height) // 2))
    return canvas


def artwork_radius(wordmark):
    alpha = wordmark.getchannel("A")
    pixels = alpha.load()
    center_x, center_y = wordmark.width / 2, wordmark.height / 2
    return max(
        hypot(x + 0.5 - center_x, y + 0.5 - center_y)
        for y in range(wordmark.height)
        for x in range(wordmark.width)
        if pixels[x, y]
    )


def thicken_launcher_outline(wordmark):
    # Trim the dark fringe and widen the white edge without closing the narrow gaps.
    alpha = wordmark.getchannel("A")
    lettering = wordmark.copy()
    lettering.putalpha(alpha.filter(ImageFilter.MinFilter(7)))
    outlined = Image.new("RGBA", wordmark.size, "white")
    outlined.putalpha(alpha.filter(ImageFilter.MaxFilter(13)))
    outlined.alpha_composite(lettering)
    return outlined


def main():
    source = Image.open(SOURCE).convert("RGBA")
    alpha = source.getchannel("A").point(lambda value: 0 if value <= 32 else (255 if value >= 240 else value))
    source.putalpha(alpha)
    # Zero hidden RGB as well, so transparency previews cannot expose old residue.
    pixels = source.load()
    for y in range(source.height):
        for x in range(source.width):
            if pixels[x, y][3] == 0:
                pixels[x, y] = (0, 0, 0, 0)
    bounds = alpha.getbbox()
    if bounds is None:
        raise ValueError("Wordmark has no visible pixels")
    cropped = source.crop(bounds)
    wordmark = Image.new("RGBA", (cropped.width + 48, cropped.height + 48), (0, 0, 0, 0))
    wordmark.alpha_composite(cropped, (24, 24))
    drawable = RES / "drawable-nodpi"
    wordmark.save(drawable / "app_wordmark.png", optimize=True)
    launcher_wordmark = thicken_launcher_outline(wordmark)
    launcher_wordmark = launcher_wordmark.crop(launcher_wordmark.getbbox())
    round_radius = artwork_radius(launcher_wordmark)
    launcher_bitmap(launcher_wordmark, 432).save(
        drawable / "app_launcher_bitmap.png", optimize=True
    )
    launcher_bitmap(launcher_wordmark, 432, round_radius=round_radius).save(
        drawable / "app_launcher_round_bitmap.png", optimize=True
    )
    for density, size in DENSITIES.items():
        mipmap = RES / f"mipmap-{density}"
        launcher_bitmap(launcher_wordmark, size).save(
            mipmap / "ic_launcher.webp", lossless=True, exact=True
        )
        launcher_bitmap(launcher_wordmark, size, round_radius=round_radius).save(
            mipmap / "ic_launcher_round.webp", lossless=True, exact=True
        )
    print(f"Wordmark: {wordmark.width}x{wordmark.height}; launcher: 432px and {list(DENSITIES.values())}")


if __name__ == "__main__":
    main()
