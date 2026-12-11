"""
Rivedi's launcher icon (0.55): a solid cream (#EEE7DC) ticket on a warm gradient tile, coral #FF7A59 at the top
left to magenta-red #D6336C at the bottom right (the background layer is a gradient vector, ic_bg_ticket). Soft
corners, a deep semicircle notch cut from each long edge where the stub starts, tilted -12 like a stub tucked into
a journal. No play button; small notches and a three-dash perforation (0.66). Drawn in the 108-unit adaptive-icon canvas, fitted to ~80 px on an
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

TILE = "#C8664A"   # 0.53's flat deep-coral tile (Brand.CoralDeep), kept only for the comparison sheet
FIT = 90           # outline fit on the measuring render (a solid shape looks smaller than an outline with the same bounds)
GROW = 1.10        # then 10% more presence, especially at 48 px
SAFE_R = 33        # adaptive-icon safe zone: 66-unit circle in the 108-unit canvas

def rot(svg, a, cx=54, cy=54): return f'<g transform="rotate({a} {cx} {cy})">{svg}</g>'

def solid_ticket(x0=24, y0=34, w=60, h=40, r=6.5, nx=64, nr=8.2, col=C, holes=""):
    """Solid ticket: soft corners and a semicircle notch cut from each long edge where the stub starts.
    [holes]: extra subpaths cut out of the cream (even-odd), for the perforation."""
    x1, y1 = x0 + w, y0 + h
    d = (f"M{x0 + r},{y0} L{nx - nr},{y0} A{nr},{nr} 0 0 0 {nx + nr},{y0} L{x1 - r},{y0} A{r},{r} 0 0 1 {x1},{y0 + r} "
         f"L{x1},{y1 - r} A{r},{r} 0 0 1 {x1 - r},{y1} L{nx + nr},{y1} A{nr},{nr} 0 0 0 {nx - nr},{y1} "
         f"L{x0 + r},{y1} A{r},{r} 0 0 1 {x0},{y1 - r} L{x0},{y0 + r} A{r},{r} 0 0 1 {x0 + r},{y0} Z")
    rule = ' fill-rule="evenodd"' if holes else ""
    return f'<path d="{d}{holes}" fill="{col}"{rule}/>'

# ---- v3 shape preview (Dec 2026): the notches mid-way along the long edges plus the tilt read as a camera body
# with a viewfinder bump. Three ticket shapes, each at the current tilt and a gentler one. SHAPE_PICK names the one
# that ships; while it's None, make.py renders the comparison sheet (shapes.png) and --write refuses.

def ticket_ends(x0=24, y0=34, w=60, h=40, r=5.5, nr=7.5, col=C, holes=""):
    """a: a semicircle notch in the middle of each short end, like the admit-one ticket emoji and Material's
    confirmation_number symbol. [holes]: extra subpaths cut out of the cream (even-odd), for the perforation."""
    x1, y1, cy = x0 + w, y0 + h, y0 + h / 2
    d = (f"M{x0 + r},{y0} L{x1 - r},{y0} A{r},{r} 0 0 1 {x1},{y0 + r} L{x1},{cy - nr} A{nr},{nr} 0 0 0 {x1},{cy + nr} "
         f"L{x1},{y1 - r} A{r},{r} 0 0 1 {x1 - r},{y1} L{x0 + r},{y1} A{r},{r} 0 0 1 {x0},{y1 - r} "
         f"L{x0},{cy + nr} A{nr},{nr} 0 0 0 {x0},{cy - nr} L{x0},{y0 + r} A{r},{r} 0 0 1 {x0 + r},{y0} Z")
    rule = ' fill-rule="evenodd"' if holes else ""
    return f'<path d="{d}{holes}" fill="{col}"{rule}/>'

def ticket_scalloped(x0=24, y0=34, w=60, h=40, rc=9.5, col=C):
    """b: concave quarter-circle corners on all four corners, no notches."""
    x1, y1 = x0 + w, y0 + h
    d = (f"M{x0 + rc},{y0} L{x1 - rc},{y0} A{rc},{rc} 0 0 0 {x1},{y0 + rc} L{x1},{y1 - rc} A{rc},{rc} 0 0 0 {x1 - rc},{y1} "
         f"L{x0 + rc},{y1} A{rc},{rc} 0 0 0 {x0},{y1 - rc} L{x0},{y0 + rc} A{rc},{rc} 0 0 0 {x0 + rc},{y0} Z")
    return f'<path d="{d}" fill="{col}"/>'

def perforation(x, y0=34, h=40, n=3, dw=4.8, dh=7.4, margin=6.5):
    """One bold perforation line across the ticket at [x]: [n] short rounded dashes, cut out (even-odd subpaths),
    thick enough to survive at 48 px. [margin]: clear space at each end."""
    gap = (h - 2 * margin - n * dh) / (n - 1)
    out = ""
    for k in range(n):
        top = y0 + margin + k * (dh + gap)
        rr = dw / 2
        out += (f" M{x - rr},{top + rr} A{rr},{rr} 0 0 1 {x + rr},{top + rr} L{x + rr},{top + dh - rr} "
                f"A{rr},{rr} 0 0 1 {x - rr},{top + dh - rr} Z")
    return out

SHAPES = {
    "a12": ("a · ends, −12°", rot(ticket_ends(), -12)),
    "a8": ("a · ends, −8°", rot(ticket_ends(), -8)),
    "b12": ("b · scallops, −12°", rot(ticket_scalloped(), -12)),
    "b8": ("b · scallops, −8°", rot(ticket_scalloped(), -8)),
    "c12": ("c · ends + perforation, −12°", rot(ticket_ends(holes=perforation(24 + 60 - 16)), -12)),
    "c8": ("c · ends + perforation, −8°", rot(ticket_ends(holes=perforation(24 + 60 - 16)), -8)),
}
# d (owner, 11 Dec): the current ticket, long-edge notches where the stub starts, only smaller, so it stops reading
# as a camera body. Notch radius in canvas units (0.55 ships 8.2), the stub line nx moved with it.
for nr, nx, tilt in ((5.5, 63.5, -12), (4.5, 63, -12), (3.5, 63, -12), (4.5, 63, -8)):
    SHAPES[f"d{str(nr).replace('.', '')}_{-tilt}"] = (f"d · notch {nr}, {tilt}°".replace("-", "−"), rot(solid_ticket(nx=nx, nr=nr), tilt))

# Which candidates go on which comparison sheet.
SHEETS = {
    "shapes.png": ("Rivedi icon v3: pick a ticket shape",
                   "Same gradient and cream. a: notches in the short ends. b: scalloped corners. c: a + a perforation. Leftmost ships today. View at 100%.",
                   ["a12", "a8", "b12", "b8", "c12", "c8"]),
    "small-notches.png": ("Rivedi icon v3: the current ticket, smaller notches",
                          "Same shape, gradient and cream; notch radius 8.2 today (leftmost), then 5.5, 4.5, 3.5, and 4.5 at −8°. View at 100%.",
                          ["d55_12", "d45_12", "d35_12", "d45_8"]),
}
# v4 (owner, 11 Dec): d at notch 4.5, -12, with a perforation running between the two notches (they mark the tear
# line): three short rounded dashes cut out of the cream, 5 units wide so they survive at 48 px.
SHAPES["d45_12p"] = ("d · notch 4.5 + perforation, −12°",
                     rot(solid_ticket(nx=63, nr=4.5, holes=perforation(63, dw=5.0, dh=6.4, margin=4.5 + 3.4)), -12))
SHAPE_PICK = "d45_12p"

# key -> (label, svg). One icon; the key names the resources (ic_launcher_ticket, ic_fg_ticket, ic_mono_ticket).
# Until a shape is picked, the 0.55 mark (long-edge notches, -12) stays.
ICONS = {"ticket": ("Ticket", SHAPES[SHAPE_PICK][1] if SHAPE_PICK else rot(solid_ticket(), -12))}

# ---- v2 preview (Dec 2026): a saturated warm gradient tile instead of flat CoralDeep, deeper notches. ----
# Top-left -> bottom-right across the 72-unit visible area. PICK is the one that ships (b since 0.55); set it to
# None to render the comparison sheet again.
GRADIENTS = {
    "a": ("a · Coral → crimson", "#FF7A59", "#E0344E"),
    "b": ("b · Coral → magenta-red", "#FF7A59", "#D6336C"),
    "c": ("c · Vermilion → deep red", "#FF5A36", "#C81E3A"),
}
PICK = "b"

# ---- v4 tile preview (Dec 2026): the coral -> magenta diagonal can feel cheap (too much hue shift). TILE_PICK names
# the tile that ships; while it's None, make.py renders the comparison sheet (icons.png) and --write refuses.
# A tile is a linear gradient (c1 top-left, c2 bottom-right) or ("radial", base, light): flat with a soft highlight.
TILES = {
    "t1": ("t1 · coral → magenta (today)", ("#FF7A59", "#D6336C")),
    "t2": ("t2 · coral-red, tonal", ("#FF6A55", "#E23E4A")),
    "t3": ("t3 · flat coral-red, soft light", ("radial", "#F2514C", "#F35F5A")),
}
TILE_PICK = "t2"
# What ships today (0.53): flat CoralDeep, shallower notches, scale and offset as written to ic_fg_ticket.xml.
CURRENT = ("Current · deep coral", TILE, rot(solid_ticket(nx=65, nr=6.4), -12), 0.6020, (0.470, 0.097))

def bg_vector(*tile):
    """Adaptive-icon background layer over the whole 108-unit canvas: a linear gradient (c1, c2) running corner to
    corner of the visible 72-unit area (18..90), or ("radial", base, light): the base colour with a soft highlight
    from the top left."""
    def argb(c): return "#FF" + c.lstrip("#").upper()
    if tile[0] == "radial":
        _r, base, light = tile
        return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Ticket: launcher background, {base} lit softly from the top left. Generated by docs/icon/make.py; don't edit by hand. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="radial"
                android:centerX="30"
                android:centerY="26"
                android:gradientRadius="64">
                <item android:offset="0" android:color="{argb(light)}" />
                <item android:offset="1" android:color="{argb(base)}" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
'''
    c1, c2 = tile
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Ticket: launcher background, {c1} to {c2}. Generated by docs/icon/make.py; don't edit by hand. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="linear"
                android:startX="18"
                android:startY="18"
                android:endX="90"
                android:endY="90">
                <item android:offset="0" android:color="{argb(c1)}" />
                <item android:offset="1" android:color="{argb(c2)}" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
'''

def place(inner):
    s = fit(inner, FIT) * GROW
    return s, optical(inner, s)

def placed(key):
    return place(ICONS[key][1])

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
    from preview import compare_v2, final_sheet, export_png
    if TILE_PICK:  # the chosen icon alone
        final_sheet(TILES[TILE_PICK][1], g0, s0, "icons.png")
        export_png(TILES[TILE_PICK][1], g0, s0, "rivedi-512.png", 512)
    elif SHAPE_PICK:  # choosing a tile (v4): what ships today next to the new ticket on each candidate tile
        cs, cg = place(rot(solid_ticket(), -12))
        compare_v2(("Today (0.55)", GRADIENTS["b"][1:], cg, cs),
                   [(lab, bg, g0, s0) for lab, bg in TILES.values()], "icons.png",
                   title="Rivedi icon v4: pick a tile",
                   subtitle="The new ticket (smaller notches, a perforation between them) on three tiles. Leftmost ships today. View at 100%.")
    elif False:     # choosing: the gradients next to the flat deep-coral icon of 0.53
        lab, tile, inner, sc, (dx, dy) = CURRENT
        current = (lab, tile, f'<g transform="translate({dx} {dy})">{inner}</g>', sc)
        compare_v2(current, [(lab, (c1, c2), g0, s0) for lab, c1, c2 in GRADIENTS.values()], "icons.png")
    if SHAPE_PICK is None:  # choosing a shape: the six candidates next to what ships, on the 0.55 gradient
        grad = GRADIENTS[PICK][1:]
        for out, (title, subtitle, keys) in SHEETS.items():
            cands = []
            for key in keys:
                lab, inner = SHAPES[key]
                s, g = place(inner)
                far = safe_radius(g, s)
                print(f"{key}: scale {s:.4f}, farthest {far:.1f} of {SAFE_R}")
                assert far < SAFE_R, f"{key} leaves the safe zone"
                cands.append((lab, grad, g, s))
            compare_v2(("Current (0.55), −12°", grad, g0, s0), cands, out, title=title, subtitle=subtitle)
    for f in os.listdir("."):  # the measuring helpers leave scratch files here
        if f.startswith("tmp_") and f.endswith((".png", ".svg")): os.remove(f)
    if "--write" in sys.argv:
        assert TILE_PICK, "set TILE_PICK to the chosen tile first"
        assert SHAPE_PICK, "set SHAPE_PICK to the chosen shape first"
        res = os.path.join("..", "..", "app", "src", "main", "res")
        open(os.path.join(res, "drawable", "ic_bg_ticket.xml"), "w").write(bg_vector(*TILES[TILE_PICK][1]))
        for k, (s, g) in placed_all.items():
            label = ICONS[k][0]
            open(os.path.join(res, "drawable", f"ic_fg_{k}.xml"), "w").write(vector(k, g, s, False, comment=f"{label}: launcher foreground."))
            open(os.path.join(res, "drawable", f"ic_mono_{k}.xml"), "w").write(vector(k, g, s, True, comment=f"{label}: themed-icon layer."))
            open(os.path.join(res, "mipmap-anydpi-v26", f"ic_launcher_{k}.xml"), "w").write(f'''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_bg_{k}" />
    <foreground android:drawable="@drawable/ic_fg_{k}" />
    <monochrome android:drawable="@drawable/ic_mono_{k}" />
</adaptive-icon>
''')
        print("wrote", len(placed_all), "icons")
