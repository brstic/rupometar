"""Draws docs/slike/kako-meri.png: how a hole and a bump look to the phone. Run from the root of the project: python3 docs/crtez.py"""
import math
from PIL import Image, ImageDraw, ImageFont
S = 2; W, H = 1200, 520
INK, PANEL, WHITE, SOFT = (20, 26, 58), (35, 43, 92), (255, 255, 255), (170, 180, 215)
RED, YELLOW, GREEN, ROAD = (255, 86, 48), (255, 184, 0), (45, 212, 160), (108, 116, 140)

def font(size, weight):
    f = ImageFont.truetype("app/src/main/res/font/overpass.ttf", size * S); f.set_variation_by_axes([weight]); return f

im = Image.new("RGB", (W * S, H * S), INK); d = ImageDraw.Draw(im)
def text(x, y, t, size, color=WHITE, weight=700, anchor="lm"): d.text((x * S, y * S), t, font=font(size, weight), fill=color, anchor=anchor)
def line(points, color, width): d.line([(x * S, y * S) for x, y in points], fill=color, width=width * S, joint="curve")
bell = lambda x, middle, wide: math.exp(-((x - middle) / wide) ** 2)

d.rounded_rectangle((20 * S, 20 * S, (W - 20) * S, (H - 20) * S), 28 * S, fill=PANEL)
HOLE, BUMP = 480, 880
xs = [60 + i * 0.5 for i in range(int((W - 120) / 0.5))]
grain = lambda x: 2.2 * math.sin(x * 0.31) * math.sin(x * 0.047 + 1) + 1.2 * math.sin(x * 0.83)
text(60, 62, "Put", 26, YELLOW, 900); text(60, 250, "Šta oseti telefon", 26, YELLOW, 900)
road = [(x, 160 + 34 * bell(x, HOLE, 34) - 26 * bell(x, BUMP, 34) + grain(x) * 0.5) for x in xs]
d.polygon([(x * S, y * S) for x, y in road] + [(xs[-1] * S, 212 * S), (xs[0] * S, 212 * S)], fill=(52, 60, 104)); line(road, ROAD, 5)
for y in (300, 360, 420): line([(60, y), (W - 60, y)], (52, 61, 115), 1)
shake = [(x, 360 + 62 * bell(x, HOLE - 22, 13) - 84 * bell(x, HOLE + 16, 13) + 20 * bell(x, HOLE + 48, 13) - 60 * bell(x, BUMP - 22, 13) + 58 * bell(x, BUMP + 16, 13) - 16 * bell(x, BUMP + 48, 13) + grain(x) * 2) for x in xs]
line(shake, GREEN, 4)
for middle, name, how, color in ((HOLE, "RUPA", "prvo propadne, pa udari", RED), (BUMP, "IZBOČINA", "prvo podigne, pa spusti", YELLOW)):
    text(middle, 100, name, 26, color, 900, "mm"); text(middle, 462, how, 22, WHITE, 700, "mm")
    part = [p for p in shake if abs(p[0] - middle) < 66]; line(part, color, 6)
text(60, 462, "crtež, nije snimak", 18, SOFT, 600)
im.resize((W, H), Image.LANCZOS).save("docs/slike/kako-meri.png", optimize=True)
