"""
Rivedi's switchable launcher icons. Each mark is drawn in the 108-unit adaptive-icon canvas with the family
palette (#1C1C1E tile, cream #EEE7DC, coral #E2957A, 8.2 strokes), then scaled to ~80 px on an OxygenOS home
screen and optically centred (half-way between its outline's centre and its centre of mass).

  python3 docs/icon/make.py          # previews: icons.png (family + all choices)
  python3 docs/icon/make.py --write  # regenerate app/src/main/res drawables and mipmaps

Needs rsvg-convert, ImageMagick and Pillow. Keep ICONS in sync with AppIcons.kt (same order).
"""
import os, sys, re, xml.etree.ElementTree as ET
sys.path.insert(0, os.path.dirname(__file__))
os.chdir(os.path.dirname(os.path.abspath(__file__)))
from lib import *

def sq(d, col=C, w=W):  # sharp (mitred) corners, round ends
    return f'<path d="{d}" fill="none" stroke="{col}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="miter"/>'
def dot(x, y, r, col=A): return f'<circle cx="{x}" cy="{y}" r="{r}" fill="{col}"/>'
def tri(x, y, col=A):  # small filled play, rounded corners; left edge at x, centred on y
    return f'<path d="M{x},{y - 7} L{x},{y + 7} L{x + 12},{y} Z" fill="{col}" stroke="{col}" stroke-width="4" stroke-linejoin="round"/>'
def rot(svg, a, cx=54, cy=54): return f'<g transform="rotate({a} {cx} {cy})">{svg}</g>'

# Ticket with soft corners and side notches, open at the top-left corner (marks stay open, like Hiatus's ring).
TICKET = ("M42,36 L74,36 Q80,36 80,42 L80,47 A7,7 0 0 0 80,61 L80,66 Q80,72 74,72 "
          "L34,72 Q28,72 28,66 L28,61 A7,7 0 0 0 28,47 L28,44")

# key -> (label, svg)   Order = order in the picker. "ticket" is the default.
ICONS = {
    # A kept ticket stub, tilted like one tucked into a journal, with a play in it.
    "ticket": ("Ticket", rot(stroke(TICKET) + tri(49, 54), -12)),
    # One rounded stroke, open at the bottom, with the play's dot inside.
    "play": ("Play", stroke("M44,74 Q36,79 36,70 L36,38 Q36,29 44,34 L72,50 Q79,54 72,58 L56,67") + dot(48, 54, 5)),
}
FIT_TARGET = {}

def placed(key):
    inner = ICONS[key][1]
    s = fit(inner, FIT_TARGET.get(key, 79))
    g = optical(inner, s)
    return s, g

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
    sheet({ICONS[k][0]: (g, s) for k, (s, g) in placed_all.items()}, "icons.png")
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
