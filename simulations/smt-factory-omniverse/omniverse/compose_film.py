"""Adds title and end card to the rendered images, and encodes them as mp4.

    pip install pillow   # ffmpeg needs to be installed, too
    python compose_film.py <directory with images> <kalasim-banner-dark.png> <output.mp4> [<title> <subtitle>]

Title and subtitle default to the SMT factory. The script is also used for the film of the parcel sorting example.
"""

import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

FPS = 30
SIZE = (1920, 1080)
BACKGROUND = (16, 24, 43)
TITLE_SECONDS, END_SECONDS, FADE_SECONDS = 3.5, 4.0, 1.0


def card(banner: Path, headline: str, lines: list[str]) -> Image.Image:
    """The headline is placed above the logo, all other lines below."""
    image = Image.new("RGB", SIZE, BACKGROUND)
    draw = ImageDraw.Draw(image)
    center = SIZE[0] // 2

    logo = Image.open(banner).convert("RGBA")
    logo = logo.resize((900, round(900 * logo.height / logo.width)), Image.Resampling.LANCZOS)
    top = 420
    image.paste(logo, (center - logo.width // 2, top), logo)

    draw.text((center, top - 110), headline, font=_font("segoeuib.ttf", 76), fill=(244, 245, 249), anchor="mm")
    y = top + logo.height + 100
    for line in lines:
        draw.text((center, y), line, font=_font("segoeui.ttf", 40), fill=(150, 170, 205), anchor="mm")
        y += 62
    return image


def _font(name: str, size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(name, size)


def frames(images: list[Path], title: Image.Image, end: Image.Image):
    fade = round(FADE_SECONDS * FPS)
    black = Image.new("RGB", SIZE)

    def load(path: Path) -> Image.Image:
        return Image.open(path).convert("RGB").resize(SIZE)

    title_frames, end_frames = round(TITLE_SECONDS * FPS), round(END_SECONDS * FPS)
    for index in range(title_frames):
        yield Image.blend(black, title, min(1.0, index / (fade / 2)))
    # the scene keeps moving while it is blended with the cards
    for index, path in enumerate(images):
        image = load(path)
        remaining = len(images) - 1 - index
        if index < fade:
            image = Image.blend(title, image, index / fade)
        elif remaining < fade:
            image = Image.blend(end, image, remaining / fade)
        yield image
    for index in range(end_frames):
        yield Image.blend(black, end, min(1.0, (end_frames - 1 - index) / (fade / 2)))


def main():
    images = sorted(Path(sys.argv[1]).rglob("*.png"))
    if len(images) < 2 * FADE_SECONDS * FPS:
        sys.exit(f"error: there are only {len(images)} images in {sys.argv[1]}")
    banner, output = Path(sys.argv[2]), Path(sys.argv[3])

    headline, subtitle = "SMT Factory Simulation", "Simulated with kalasim, rendered in NVIDIA Omniverse"
    if len(sys.argv) == 6:
        headline, subtitle = sys.argv[4:]

    title = card(banner, headline, [subtitle, "www.kalasim.org"])
    end = card(banner, "Made with kalasim", ["www.kalasim.org"])

    encoder = subprocess.Popen(
        ["ffmpeg", "-y", "-loglevel", "error",
         "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{SIZE[0]}x{SIZE[1]}", "-r", str(FPS), "-i", "-",
         "-c:v", "libx264", "-crf", "17", "-preset", "medium", "-pix_fmt", "yuv420p", "-movflags", "+faststart",
         str(output)],
        stdin=subprocess.PIPE,
    )
    for frame in frames(images, title, end):
        encoder.stdin.write(frame.tobytes())
    encoder.stdin.close()
    if encoder.wait() != 0:
        sys.exit("error: encoding failed")
    print(f"Created {output.resolve()}")


if __name__ == "__main__":
    main()
