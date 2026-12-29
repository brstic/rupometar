"""One drawing for the app icon and the store: python3 docs/ikona.py writes both (needs rsvg-convert)."""
import math, pathlib, subprocess, sys
ROOT = pathlib.Path(__file__).parent.parent
C = 108
def rays():
    out = []
    for i in range(12):
        a, b = 2 * math.pi * i / 12 + .13, 2 * math.pi * (i + .5) / 12 + .13
        p = lambda t: f"{54 + 90 * math.cos(t):.1f},{58 + 90 * math.sin(t):.1f}"
        out.append(f"M54,58L{p(a)}L{p(b)}Z")
    return "".join(out)
def ell(x, y, rx, ry=None):
    ry = ry or rx
    return f"M{x-rx},{y}A{rx},{ry} 0 1 1 {x+rx},{y}A{rx},{ry} 0 1 1 {x-rx},{y}Z"
INK, RED, WHITE, COFFEE = "#0B0D18", "#FF5530", "#FFFFFF", "#6B4226"
back = [("#FFB800", f"M0,0H{C}V{C}H0Z"), ("#FFD23F", rays())]
teeth = "".join(f"M{38.5 + 6.2 * i:.1f},68L{41.6 + 6.2 * i:.1f},{76 if i % 2 == 0 else 74}L{44.7 + 6.2 * i:.1f},68Z" for i in range(5))
# Launchers cut the picture to a circle of 72 in the middle, and it is seen as small as a fingernail: few big shapes, a thick edge
front = [  # fill, path, rotation
    (INK, ell(54, 65, 30, 21)), (RED, ell(54, 65, 27.6, 18.6)), (INK, ell(54, 65.4, 22.6, 14.4)),
    (WHITE, ell(44, 61, 8)), (WHITE, ell(64, 61, 8)), (INK, ell(46, 62, 3.9)), (INK, ell(62, 62, 3.9)), (WHITE, ell(44.6, 60.4, 1.3)), (WHITE, ell(60.6, 60.4, 1.3)),
    (INK, "M31.5,47.5L53,55.6L51.4,60.4L30,53Z"), (INK, "M76.5,47.5L55,55.6L56.6,60.4L78,53Z"), (RED, "M32.6,48.6L52,55.9L51.2,58.6L31.4,52Z"), (RED, "M75.4,48.6L56,55.9L56.8,58.6L76.6,52Z"),
    ("#A01C36", "M38.5,68H69.5C67.5,76 61.5,79.2 54,79.2C46.5,79.2 40.5,76 38.5,68Z"), (WHITE, teeth),
    # The cup on its head
    (INK, "M39,24.5H67.4L64.8,46.4C64.6,48.7 62.8,50.3 60.6,50.3H45.8C43.6,50.3 41.8,48.7 41.6,46.4Z", 7), (INK, "M64.5,27.6H68.6C74.4,27.6 77.6,31.4 77.2,36C76.8,40.8 72.4,44 67.4,44H62.4L63.4,38.6H67.6C69.8,38.6 71.6,37.4 71.8,35.6C72,34 70.8,32.9 68.8,32.9H64Z", 7),
    (WHITE, "M42,27H64.4L62.3,45.6C62.1,47 61.2,47.9 59.9,47.9H46.5C45.2,47.9 44.3,47 44.1,45.6Z", 7), (COFFEE, "M44.9,31.6H61.5L60,44.3C59.9,45.2 59.3,45.7 58.4,45.7H48C47.1,45.7 46.5,45.2 46.4,44.3Z", 7), ("#D9A066", "M44.9,31.6H61.5L61.1,34.8H45.3Z", 7),
    (COFFEE, "M37.4,34C37.4,36.4 35.7,38 33.6,38C31.5,38 29.8,36.4 29.8,34C29.8,31.4 33.6,27 33.6,27C33.6,27 37.4,31.4 37.4,34Z"),
]
mono = [("#FFFFFF", "M54,46A29,19.5 0 1 1 54,85A29,19.5 0 1 1 54,46ZM54,51.5A22.5,14 0 1 0 54,79.5A22.5,14 0 1 0 54,51.5Z"), ("#FFFFFF", ell(45, 62, 5.4)), ("#FFFFFF", ell(63, 62, 5.4)), ("#FFFFFF", teeth),
    ("#FFFFFF", "M42,24H66L63.6,43.5H44.4ZM67,28H69.4C73.6,28 76,30.8 75.6,34.2C75.2,37.8 71.8,40.2 68,40.2H65.6L66,36.6H68.2C70.2,36.6 71.6,35.4 71.8,33.9C72,32.5 71,31.6 69.2,31.6H66.6Z", 7)]
def norm(items): return [(*i, 0)[:3] for i in items]
def android(items, note):
    s = f'<!-- {note} Written by docs/ikona.py -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
    for f, d, r in norm(items):
        p = f'<path android:fillColor="{f}" android:fillType="evenOdd" android:pathData="{d}" />'
        s += f'    <group android:pivotX="54" android:pivotY="50" android:rotation="{r}">{p}</group>\n' if r else f"    {p}\n"
    return s + "</vector>\n"
def svg(items, box): return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{box}">' + "".join(f'<path fill="{f}" fill-rule="evenodd" d="{d}" transform="rotate({r} 54 50)"/>' for f, d, r in norm(items)) + "</svg>"
res = ROOT / "app/src/main/res/drawable"
(res / "ic_launcher_background.xml").write_text(android(back, "Beams behind the hole."))
(res / "ic_launcher_foreground.xml").write_text(android(front, "Somebody from the hole with your coffee on the head."))
(res / "ic_launcher_mono.xml").write_text(android(mono, "The same somebody in one colour, for phones that paint their icons."))
# The store cuts its own corners, so it gets the middle of the picture
subprocess.run(["rsvg-convert", "-w", "512", "-h", "512", "-o", str(ROOT / "docs/play/icon-512.png")], input=svg(back + front, "18 18 72 72").encode(), check=True)
if len(sys.argv) > 1: subprocess.run(["rsvg-convert", "-w", "432", "-h", "432", "-o", sys.argv[1]], input=svg([("#33405E", f"M0,0H{C}V{C}H0Z")] + mono, "18 18 72 72").encode(), check=True)
