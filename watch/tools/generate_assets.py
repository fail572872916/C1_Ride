"""Reproducible geometric assets for Zepp (PNG required by the native widget).

Development only: Python 3 + Pillow. No downloaded artwork or fonts.
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[1] / 'assets' / 'gtr4'
OUT.mkdir(parents=True, exist_ok=True)
SCALE = 3

gauge = Image.new('RGBA', (270 * SCALE, 153 * SCALE))
draw = ImageDraw.Draw(gauge)
box = tuple(v * SCALE for v in (38, 2, 232, 196))
for start, end in [(180, 248), (292, 360)]:
    draw.arc(box, start=start, end=end, fill='#35516f', width=2 * SCALE)
for angle in [180, 197, 214, 231, 309, 326, 343, 360]:
    a = math.radians(angle)
    outer = (135 + 104 * math.cos(a), 99 + 104 * math.sin(a))
    inner = (135 + 98 * math.cos(a), 99 + 98 * math.sin(a))
    draw.line([tuple(v * SCALE for v in outer), tuple(v * SCALE for v in inner)], fill='#728dab', width=2 * SCALE)
gauge.resize((270, 153), Image.Resampling.LANCZOS).save(OUT / 'gauge.png')

icon = Image.new('RGBA', (256 * SCALE, 256 * SCALE), '#080f20')
draw = ImageDraw.Draw(icon)
def line(points, fill, width=7):
    draw.line([(int(x*SCALE), int(y*SCALE)) for x, y in points], fill=fill, width=width*SCALE, joint='curve')
def ellipse(box, color, width=6):
    draw.ellipse(tuple(int(v*SCALE) for v in box), outline=color, width=width*SCALE)
ellipse((32, 130, 106, 204), '#93d4ff')
ellipse((150, 130, 224, 204), '#93d4ff')
line([(69, 167), (99, 110), (137, 167), (69, 167), (158, 110), (187, 167)], '#d7e8ff', 6)
line([(86, 107), (111, 107)], '#d7e8ff', 6)
line([(151, 92), (165, 92), (171, 112)], '#d7e8ff', 6)
draw.arc(tuple(v*SCALE for v in (63, 30, 194, 161)), 205, 335, fill='#93d4ff', width=7*SCALE)
line([(128, 85), (155, 54)], '#d7e8ff', 6)
icon.resize((256, 256), Image.Resampling.LANCZOS).save(OUT / 'icon.png')
print('Generated gauge.png and icon.png (original geometric artwork)')
