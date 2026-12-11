"""
Rivedi's launcher icon (0.53): a solid cream (#EEE7DC) ticket on a deep coral (#C8664A, Brand.CoralDeep) tile.
Soft corners, a semicircle notch cut from each long edge where the stub starts, tilted -12 like a stub tucked into
a journal. No play button, no perforation. Drawn in the 108-unit adaptive-icon canvas, fitted to ~80 px on an
OxygenOS home screen, then scaled up 10% (a solid shape needs more presence than an outline), optically centred
(half-way between its outline's centre and its centre of mass), and checked against the 66-unit safe circle.

  python3 docs/icon/make.py          # preview sheet: icons.png, plus rivedi-512.png (Play Store / README)
  python3 docs/icon/make.py --write  # also regenerate the drawables and the mipmap in app/src/main/res

Needs rsvg-convert, ImageMagick and Pillow. One icon only (the icon picker was removed in 0.10.2).
"""
import os, sys, re, xml.etree.ElementTree as ET
sys.path.insert(0, os.path.dirname(__file__))
os.chdir(os.path.dirname(os.path.abspath(__file__)))
from lib import *

TILE = "#C8664A"   # Brand.CoralDeep; also icon_bg in res/values/colors.xml
FIT = 90           # outline fit on the measuring render (a solid shape looks smaller than an outline with the same bounds)
GROW = 1.10        # then 10% more presence, especially at 48 px
SAFE_R = 33        # adaptive-icon safe zone: 66-unit circle in the 108-unit canvas

def rot(svg, a, cx=54, cy=54): return f'<g transform="rotate({a} {cx} {cy})">{svg}</g>'

def solid_ticket(x0=24, y0=34, w=60, h=40, r=6.5, nx=65, nr=6.4, col=C):
    """Solid ticket: soft corners and a semicircle notch cut from each long edge where the stub starts."""
    x1, y1 = x0 + w, y0 + h
    d = (f"M{x0 + r},{y0} L{nx - nr},{y0} A{nr},{nr} 0 0 0 {nx + nr},{y0} L{x1 - r},{y0} A{r},{r} 0 0 1 {x1},{y0 + r} "
         f"L{x1},{y1 - r} A{r},{r} 0 0 1 {x1 - r},{y1} L{nx + nr},{y1} A{nr},{nr} 0 0 0 {nx - nr},{y1} "
         f"L{x0 + r},{y1} A{r},{r} 0 0 1 {x0},{y1 - r} L{x0},{y0 + r} A{r},{r} 0 0 1 {x0 + r},{y0} Z")
    return f'<path d="{d}" fill="{col}"/>'

# key -> (label, svg). One icon; the key names the resources (ic_launcher_ticket, ic_fg_ticket, ic_mono_ticket).
ICONS = {"ticket": ("Ticket", rot(solid_ticket(), -12))}

def placed(key):
    inner = ICONS[key][1]
    s = fit(inner, FIT) * GROW
    g = optical(inner, s)
    return s, g

def safe_radius(inner, s):
    """Farthest cream pixel from the canvas centre, in canvas units (must stay under SAFE_R)."""
    _f, _m, pts = render(inner, "tmp_safe", s, px=700)
    k = 700 / 70
    return max(((x + .5) / k - 35) ** 2 + ((y + .5) / k - 35) ** 2 for x, y in pts) ** .5

def status_placement(inner):
    # fill ~84% of a 24dp status icon, centred by outline
    _f, _m, pts = render(inner, "tmp_stat", 1.0, px=360)
    xs = [a for a, _ in pts]; ys = [b for _, b in pts]; k = 360 / 70
    w = (max(xs) - min(xs)) / k; h = (max(ys) - min(ys)) / k
    cx = 19 + (min(xs) + max(xs)) / 2 / k; cy = 19 + (min(ys) + max(ys)) / 2 / k
    return 0.84 * 108 / max(w, h), 54 - cx, 54 - cy

def circle_path(cx, cy, r):
    return f"M{cx - r:.2f},{cy} a{r},{r} 0 1,1 {2 * r:.2f},0 a{r},{r} 0 1,1 {-2 * r:.2f},0"

def to_android(svg_inner, mono=False, indent="        "):
    root = ET.fromstring(f'<g xmlns="http://www.w3.org/2000/svg">{svg_inner}</g>')
    out = []
    def colour(c): return "#FFFFFFFF" if mono else "#FF" + c.lstrip("#").upper()
    def walk(el, tx=0.0, ty=0.0):
        tag = el.tag.split('}')[-1]
        if tag == "g":
            tr = el.get("transform", "")
            r = re.search(r"rotate\(([-\d.]+)[ ,]+([-\d.]+)[ ,]+([-\d.]+)\)", tr)
            if r:  # VectorDrawable groups rotate about the pivot, then translate: same order as SVG translate(rotate(...))
                ind = indent
                out.append(f'{ind}<group android:rotation="{float(r.group(1)):g}" android:pivotX="{float(r.group(2)):g}" '
                           f'android:pivotY="{float(r.group(3)):g}" android:translateX="{tx:.3f}" android:translateY="{ty:.3f}">')
                for c in el: walk(c, 0.0, 0.0)
                out.append(f"{ind}</group>")
                return
            m = re.search(r"translate\(([-\d.]+)[ ,]+([-\d.]+)\)", tr)
            dx, dy = (float(m.group(1)), float(m.group(2))) if m else (0, 0)
            for c in el: walk(c, tx + dx, ty + dy)
            return
        if tag == "circle":
            d = circle_path(float(el.get("cx")) + tx, float(el.get("cy")) + ty, float(el.get("r")))
            out.append(f'{indent}<path\n{indent}    android:pathData="{d}"\n{indent}    android:fillColor="{colour(el.get("fill"))}" />')
            return
        if tag == "path":
            d = el.get("d")
            if tx or ty:  # wrap in a translated group to keep path data exact
                out.append(f'{indent}<group android:translateX="{tx:.3f}" android:translateY="{ty:.3f}">')
            ind = indent + ("    " if (tx or ty) else "")
            attrs = [f'android:pathData="{d}"']
            fill = el.get("fill")
            if fill and fill != "none": attrs.append(f'android:fillColor="{colour(fill)}"')
            if el.get("fill-rule") == "evenodd": attrs.append('android:fillType="evenOdd"')
            if el.get("stroke"):
                attrs += [f'android:strokeColor="{colour(el.get("stroke"))}"', f'android:strokeWidth="{el.get("stroke-width")}"']
                if el.get("stroke-linecap"): attrs.append(f'android:strokeLineCap="{el.get("stroke-linecap")}"')
                if el.get("stroke-linejoin"): attrs.append(f'android:strokeLineJoin="{el.get("stroke-linejoin")}"')
            out.append(f"{ind}<path\n" + "\n".join(f"{ind}    {a}" for a in attrs[:-1]) + f"\n{ind}    {attrs[-1]} />")
            if tx or ty: out.append(f"{indent}</group>")
    walk(root)
    return "\n".join(out)

def vector(key, inner, scale, mono, size=108, comment=""):
    body = to_android(inner, mono)
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- {comment} Generated by docs/icon/make.py; don't edit by hand. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{size}dp"
    android:height="{size}dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group
        android:pivotX="54"
        android:pivotY="54"
        android:scaleX="{scale:.4f}"
        android:scaleY="{scale:.4f}">
{body}
    </group>
</vector>
'''

if __name__ == "__main__":
    placed_all = {k: placed(k) for k in ICONS}
    s0, g0 = placed_all["ticket"]
    far = safe_radius(g0, s0)
    print(f"scale {s0:.4f}, farthest point {far:.1f} of {SAFE_R} units from centre")
    assert far < SAFE_R, "mark leaves the safe zone"
    from preview import final_sheet, export_png
    final_sheet(TILE, g0, s0, "icons.png")
    export_png(TILE, g0, s0, "rivedi-512.png", 512)
    for f in os.listdir("."):  # the measuring helpers leave scratch files here
        if f.startswith("tmp_") and f.endswith((".png", ".svg")): os.remove(f)
    if "--write" in sys.argv:
        res = os.path.join("..", "..", "app", "src", "main", "res")
        for k, (s, g) in placed_all.items():
            label = ICONS[k][0]
            open(os.path.join(res, "drawable", f"ic_fg_{k}.xml"), "w").write(vector(k, g, s, False, comment=f"{label}: launcher foreground."))
            open(os.path.join(res, "drawable", f"ic_mono_{k}.xml"), "w").write(vector(k, g, s, True, comment=f"{label}: themed-icon layer."))
            open(os.path.join(res, "mipmap-anydpi-v26", f"ic_launcher_{k}.xml"), "w").write(f'''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/icon_bg" />
    <foreground android:drawable="@drawable/ic_fg_{k}" />
    <monochrome android:drawable="@drawable/ic_mono_{k}" />
</adaptive-icon>
''')
        print("wrote", len(placed_all), "icons")
