"""Makes the pictures for the store page (docs/play/1..6) out of plain screenshots: a line of text on top, the screen below, 1080 x 1920.
Run from the root of the project: python3 docs/slike.py <folder with voznja, u-voznji, rezultat, mapa, rupodex, putevi .png>
The screenshots come from simulated rides, so the pictures with grades of streets say that they are an example."""
import sys
from PIL import Image, ImageDraw, ImageFont
W, H = 1080, 1920
PICTURES = [("voznja", "Vozi. Ne prospi kafu.", ""), ("u-voznji", "Skloni telefon.\nRupe broji on.", ""), ("rezultat", "Koliko je kafe stiglo?", ""),
            ("mapa", "Oboji svoj grad", "Primer: ocene na slici su izmišljene"), ("rupodex", "Svaka rupa je čudovište", ""), ("putevi", "Koja ulica najviše trese?", "Primer: ulice na slici su izmišljene")]

def font(size, weight):
    f = ImageFont.truetype("app/src/main/res/font/overpass.ttf", size); f.set_variation_by_axes([weight]); return f

for i, (name, title, note) in enumerate(PICTURES, 1):
    p = Image.new("RGB", (W, H)); d = ImageDraw.Draw(p)
    for y in range(H): t = y / H; d.line([(0, y), (W, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip((74, 58, 150), (20, 26, 58))))
    size = 84
    while d.multiline_textbbox((0, 0), title, font=font(size, 900))[2] > W - 100: size -= 2
    y = 70 if "\n" in title else 105
    d.multiline_text((W / 2, y + 6), title, font=font(size, 900), fill=(10, 14, 34), anchor="ma", align="center", spacing=14)
    d.multiline_text((W / 2, y), title, font=font(size, 900), fill=(255, 255, 255), anchor="ma", align="center", spacing=14)
    if note: d.text((W / 2, 215), note, font=font(36, 600), fill=(255, 200, 60), anchor="ma")
    shot = Image.open(f"{sys.argv[1]}/{name}.png").convert("RGB"); shot = shot.crop((0, 0, shot.width, shot.height - 126))  # Without Android's own buttons
    w = 800; h = round(shot.height * w / shot.width); shot = shot.resize((w, h), Image.LANCZOS); top = 300; r = 56
    mask = Image.new("L", (w * 2, h * 2), 0); ImageDraw.Draw(mask).rounded_rectangle((0, 0, w * 2, h * 2), r * 2, fill=255); mask = mask.resize((w, h), Image.LANCZOS)
    x = (W - w) // 2; d.rounded_rectangle((x - 14, top - 14, x + w + 14, top + h + 14), r + 14, fill=(10, 14, 34)); p.paste(shot, (x, top), mask)
    p.save(f"docs/play/{i}-{name}.png", optimize=True)
