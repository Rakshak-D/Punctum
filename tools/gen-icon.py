#!/usr/bin/env python3
"""Draws the launcher icon from the same rosette the app uses: eight watches climbing from hub to rim, and one point.

    python tools/gen-icon.py            writes the drawables
    python tools/gen-icon.py icon.png   also writes a picture of it (needs Pillow)
"""
import math, pathlib, sys

PAPER, INK, SPOT = "#F7A01D", "#33112F", "#FF6A8E"
C, R = 54.0, 31.0          # the disc stays inside the 66 dp every launcher shows
STEPS = 5
POINT = (6, 3)             # the watch and step that carry the point

holes, point = [], None
for watch in range(8):
    for i in range(STEPS):
        t = (i + 0.5) / STEPS
        a = math.radians(45 * (watch + t))
        reach = R * (0.33 + 0.53 * t)
        x, y, r = C + reach * math.sin(a), C - reach * math.cos(a), 0.95 + 1.0 * t
        if (watch, i) == POINT: point = (x, y)
        else: holes.append((x, y, r))
near = lambda h: math.hypot(h[0] - point[0], h[1] - point[1]) > 5.6 + h[2]
holes = [h for h in holes if near(h)]

n = lambda v: f"{v:.2f}".rstrip("0").rstrip(".")
circle = lambda x, y, r: f"M{n(x - r)},{n(y)} a{n(r)},{n(r)} 0 1,0 {n(2 * r)},0 a{n(r)},{n(r)} 0 1,0 {n(-2 * r)},0 Z"
head = """<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/gen-icon.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:tools="http://schemas.android.com/tools" tools:ignore="VectorPath" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
"""
path = lambda colour, d, extra="": f'    <path android:fillColor="{colour}"{extra} android:pathData="{d}" />\n'
out = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/res/drawable"
write = lambda name, text: (out / name).write_text(text, encoding="utf-8", newline="\n")
hub = (C, C, 4.6)
write("ic_launcher_background.xml", f"""<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle"><solid android:color="{PAPER}" /></shape>
""")
write("ic_launcher_foreground.xml", head + path(INK, circle(C, C, R)) + path(PAPER, " ".join(circle(*h) for h in holes + [hub])) + path(SPOT, circle(*point, 4.7)) + "</vector>\n")
write("ic_launcher_monochrome.xml", head + path("#000000", " ".join(circle(*h) for h in [(C, C, R), hub, (*point, 4.9)] + holes), ' android:fillType="evenOdd"') + path("#000000", circle(*point, 2.7)) + "</vector>\n")

if len(sys.argv) > 1:
    from PIL import Image, ImageDraw
    S = 16; sheet = Image.new("RGB", (108 * S * 2, 108 * S), "#8899aa")
    def draw(x0, paper, ink, spot, mono):
        d = ImageDraw.Draw(sheet); dot = lambda x, y, r, c: d.ellipse([x0 + (x - r) * S, (y - r) * S, x0 + (x + r) * S, (y + r) * S], fill=c)
        dot(C, C, 36, paper); dot(C, C, R, ink)
        for h in holes + [hub]: dot(*h, paper)
        dot(*point, 4.9 if mono else 4.7, paper if mono else spot)
        if mono: dot(*point, 2.7, ink)
    draw(0, PAPER, INK, SPOT, False); draw(108 * S, "#DCE3F2", "#2B3A55", None, True)
    big = sheet.resize((1080, 540), Image.LANCZOS); page = Image.new("RGB", (1080, 640), "#8899aa"); page.paste(big, (0, 0))
    for i, s in enumerate((96, 64, 48)): page.paste(sheet.resize((s * 2, s), Image.LANCZOS), (20 + i * 230, 540))
    page.save(sys.argv[1])
