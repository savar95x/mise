"""
Preview sheet for the launcher icon: a big tile, home-screen sizes (80 px and 48 px) in three launcher masks on a
dark and a light wallpaper, among generic neighbours, the themed (monochrome) icon and the Android 12+ splash; and
the full-bleed square PNG for the Play Store / README. Used by make.py; renders into a scratch folder.
"""
import math, os, subprocess, tempfile
from PIL import Image, ImageDraw, ImageFont
from lib import C, A

SHEET_BG = "#18181A"
FONT = "/usr/share/fonts/opentype/inter/Inter-SemiBold.otf"
FONT_R = "/usr/share/fonts/opentype/inter/Inter-Regular.otf"
def font(size, bold=True):
    try: return ImageFont.truetype(FONT if bold else FONT_R, size)
    except OSError: return ImageFont.load_default()

def squircle(n=4.2, steps=180):  # superellipse in the 70-unit visible box (19..89)
    pts = []
    for i in range(steps):
        t = 2 * math.pi * i / steps; c, s = math.cos(t), math.sin(t)
        pts.append((54 + 35 * math.copysign(abs(c) ** (2 / n), c), 54 + 35 * math.copysign(abs(s) ** (2 / n), s)))
    return "M" + " L".join(f"{x:.3f},{y:.3f}" for x, y in pts) + " Z"

MASKS = {
    "circle": '<circle cx="54" cy="54" r="35"/>',
    "squircle": f'<path d="{squircle()}"/>',
    "rounded": '<rect x="19" y="19" width="70" height="70" rx="24"/>',  # same mask make.py measures with (OxygenOS)
}

_tmp = tempfile.mkdtemp(prefix="rivedi-icon-")
_n = [0]
def tile(bg):
    """A flat colour "#rrggbb", a gradient (top-left, bottom-right), or ("radial", base, light) as SVG defs + rect
    over the 108 canvas."""
    if isinstance(bg, str): return "", f'<rect width="108" height="108" fill="{bg}"/>'
    if bg[0] == "radial":  # same geometry as make.py's bg_vector: centre (30, 26), radius 64
        _r, base, light = bg
        return (f'<radialGradient id="g" gradientUnits="userSpaceOnUse" cx="30" cy="26" r="64">'
                f'<stop offset="0" stop-color="{light}"/><stop offset="1" stop-color="{base}"/></radialGradient>',
                '<rect width="108" height="108" fill="url(#g)"/>')
    c1, c2 = bg
    return (f'<linearGradient id="g" gradientUnits="userSpaceOnUse" x1="18" y1="18" x2="90" y2="90">'
            f'<stop offset="0" stop-color="{c1}"/><stop offset="1" stop-color="{c2}"/></linearGradient>',
            '<rect width="108" height="108" fill="url(#g)"/>')

def icon(bg, inner, s, px, mask="rounded", glyph=None):
    """Adaptive icon (tile + placed foreground) clipped to a launcher mask, as an RGBA image px wide.
    glyph recolours the mark (themed icons)."""
    if glyph: inner = inner.replace(C, glyph).replace(A, glyph)
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="19 19 70 70" width="{px}" height="{px}">'
           f'<defs><clipPath id="m">{MASKS[mask]}</clipPath>{tile(bg)[0]}</defs><g clip-path="url(#m)">'
           f'{tile(bg)[1]}'
           f'<g transform="translate(54 54) scale({s}) translate(-54 -54)">{inner}</g></g></svg>')
    _n[0] += 1
    f = os.path.join(_tmp, f"i{_n[0]}")
    open(f + ".svg", "w").write(svg)
    subprocess.run(["rsvg-convert", f + ".svg", "-o", f + ".png"], check=True)
    return Image.open(f + ".png").convert("RGBA")

def gradient(w, h, top, bottom, blob=None):
    im = Image.new("RGB", (w, h)); d = ImageDraw.Draw(im)
    t = tuple(int(top[i:i + 2], 16) for i in (1, 3, 5)); b = tuple(int(bottom[i:i + 2], 16) for i in (1, 3, 5))
    for y in range(h):
        k = y / max(1, h - 1); d.line([(0, y), (w, y)], fill=tuple(round(t[i] + (b[i] - t[i]) * k) for i in range(3)))
    return im.convert("RGBA")

WALL = {"dark": ("#0E1218", "#2A2F3B"), "light": ("#F1EEE8", "#D3DEE6")}

# Generic neighbours for the mini home screen: dark, white and green tiles with plain shapes (no real brands).
def neighbour(kind, px, mask):
    tile, g = {"dark": ("#202124", "#E8EAED"), "white": ("#FFFFFF", "#3C4043"), "green": ("#2E9E5B", "#FFFFFF"),
               "black": ("#000000", "#F2F2F2"), "blue": ("#E8F0FE", "#1A73E8"), "grey": ("#3A3D42", "#CFD3D8"),
               "orangered": ("#FF4500", "#FFFFFF"), "satblue": ("#1877F2", "#FFFFFF"), "satgreen": ("#25D366", "#FFFFFF"),
               "colour": ("#FFFFFF", "#E8453C")}[kind]
    shape = {"dark": f'<circle cx="54" cy="54" r="13" fill="none" stroke="{g}" stroke-width="7"/>',
             "white": f'<rect x="40" y="40" width="28" height="28" rx="7" fill="{g}"/>',
             "green": f'<path d="M41,55 L50,64 L68,44" fill="none" stroke="{g}" stroke-width="7.5" stroke-linecap="round" stroke-linejoin="round"/>',
             "black": f'<path d="M42,66 L54,40 L66,66 Z" fill="{g}" stroke="{g}" stroke-width="4" stroke-linejoin="round"/>',
             "blue": f'<circle cx="54" cy="54" r="14" fill="{g}"/>',
             "grey": f'<path d="M40,46 H68 M40,54 H68 M40,62 H60" stroke="{g}" stroke-width="6" stroke-linecap="round"/>',
             "orangered": f'<circle cx="54" cy="56" r="14" fill="{g}"/><circle cx="62" cy="38" r="4" fill="{g}"/>',
             "satblue": f'<path d="M40,44 L54,36 L68,44 L68,64 L54,72 L40,64 Z" fill="{g}"/>',
             "satgreen": f'<path d="M42,66 L44,58 A15,15 0 1 1 50,64 Z" fill="{g}"/>',
             "colour": f'<circle cx="47" cy="47" r="7" fill="#E8453C"/><circle cx="61" cy="47" r="7" fill="#F9BB2D"/><circle cx="47" cy="61" r="7" fill="#34A853"/><circle cx="61" cy="61" r="7" fill="#4285F4"/>'}[kind]
    return icon(tile, shape, 1.0, px, mask)

def contrast(a, b):
    def lum(h):
        c = [int(h[i:i + 2], 16) / 255 for i in (1, 3, 5)]
        c = [x / 12.92 if x <= 0.04045 else ((x + 0.055) / 1.055) ** 2.4 for x in c]
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]
    la, lb = sorted((lum(a), lum(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)

def export_png(bg, inner, s, out, px):
    """Full-bleed square of the 72-unit visible area (18..90), no mask: the Play Store rounds it itself."""
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="{px}" height="{px}">'
           f'<defs>{tile(bg)[0]}</defs>{tile(bg)[1]}'
           f'<g transform="translate(54 54) scale({s}) translate(-54 -54)">{inner}</g></svg>')
    f = os.path.join(_tmp, "export.svg"); open(f, "w").write(svg)
    subprocess.run(["rsvg-convert", f, "-o", out], check=True)
    Image.open(out).convert("RGB").save(out, optimize=True)  # opaque, as the Play Store asks
    print("wrote", out)

def final_sheet(bg, inner, s, out):
    W, M = 1040, 40
    im = Image.new("RGBA", (W, 1180), SHEET_BG); d = ImageDraw.Draw(im)
    d.text((M, 30), "Rivedi launcher icon", font=font(40), fill="#FFFFFF")
    tile_txt = bg if isinstance(bg, str) else f"a {bg[0]} → {bg[1]} gradient"
    d.text((M, 86), f"Solid cream ticket {C} on {tile_txt}. No play; small notches, a three-dash perforation, −12°. View at 100%.",
           font=font(20, False), fill="#A8A8A8")

    # Big tile, themed icon, splash
    y = 140
    im.alpha_composite(icon(bg, inner, s, 240), (M, y))
    d.text((M, y + 252), "OxygenOS rounded square", font=font(16, False), fill="#9A9A9A")
    tx = M + 290
    panel = gradient(300, 270, *WALL["dark"])
    panel.alpha_composite(icon("#D3E4EC", inner, s, 96, "circle", glyph="#0E4A5B"), (36, 40))
    panel.alpha_composite(icon("#1F3A44", inner, s, 96, "circle", glyph="#BFE6F3"), (168, 40))
    im.alpha_composite(panel, (tx, y))
    d.text((tx, y + 282), "Themed icon (monochrome layer)", font=font(16, False), fill="#9A9A9A")
    sx = tx + 330
    splash = Image.new("RGBA", (190, 270), "#F7F7F2")
    splash.alpha_composite(icon(bg, inner, s, 120, "circle"), (35, 75))
    im.alpha_composite(splash, (sx, y))
    d.text((sx, y + 282), "Splash on #F7F7F2", font=font(16, False), fill="#9A9A9A")

    # Home screens
    y = 470
    grid = [["orangered", "satblue", None, "satgreen"], ["black", "colour", "white", "dark"]]
    for wall in ("dark", "light"):
        d.text((M, y), f"{wall.capitalize()} wallpaper: 80 px and 48 px in circle, squircle, rounded square; among other apps at 64 px",
               font=font(18), fill="#EDEDED")
        panel = gradient(W - 2 * M, 300, *WALL[wall])
        for j, mk in enumerate(("circle", "squircle", "rounded")):
            panel.alpha_composite(icon(bg, inner, s, 80, mk), (24 + j * 100, 40))
            panel.alpha_composite(icon(bg, inner, s, 48, mk), (40 + j * 100, 170))
        for r, row in enumerate(grid):
            for c, k in enumerate(row):
                ic = icon(bg, inner, s, 64, "rounded") if k is None else neighbour(k, 64, "rounded")
                panel.alpha_composite(ic, (400 + c * 92, 60 + r * 100))
        im.alpha_composite(panel, (M, y + 34))
        y += 350
    im.convert("RGB").save(out, optimize=True)
    print("wrote", out, im.size)


def compare_v2(current, variants, out, title="Rivedi icon v2: pick a gradient",
               subtitle="Saturated warm gradient tile, deeper notches, same cream ticket. Leftmost is what ships today. View at 100%."):
    """current: (label, flat colour, placed svg, scale); variants: [(label, (c1, c2), placed svg, scale)]."""
    tiles = [current] + variants
    COL, M = 300, 40
    W = M * 2 + COL * len(tiles)
    im = Image.new("RGBA", (W, 1840), SHEET_BG); d = ImageDraw.Draw(im)
    d.text((M, 30), title, font=font(40), fill="#FFFFFF")
    d.text((M, 86), subtitle, font=font(20, False), fill="#A8A8A8")
    def colx(i): return M + i * COL
    y = 140
    for i, (lab, bg, inner, s) in enumerate(tiles):
        x = colx(i)
        im.alpha_composite(icon(bg, inner, s, 220), (x + 20, y))
        d.text((x, y + 236), lab, font=font(20), fill="#F0F0F0")
        sub = bg if isinstance(bg, str) else (f"{bg[1]}, soft light" if bg[0] == "radial" else f"{bg[0]} → {bg[1]}")
        d.text((x, y + 266), sub, font=font(16, False), fill="#9A9A9A")
    y = 450
    big = [["orangered", None, "satblue"], ["satgreen", "colour", "black"]]
    small = ["orangered", None, "satblue", "satgreen", "black"]
    for wall in ("dark", "light"):
        d.text((M, y), f"{wall.capitalize()} wallpaper: among saturated apps at 80 px (two rows), then 48 px (with circle and squircle masks)",
               font=font(20), fill="#EDEDED")
        for i, (lab, bg, inner, s) in enumerate(tiles):
            panel = gradient(COL - 20, 330, *WALL[wall])
            for r, row in enumerate(big):
                for c, k in enumerate(row):
                    ic = icon(bg, inner, s, 80) if k is None else neighbour(k, 80, "rounded")
                    panel.alpha_composite(ic, (8 + c * 92, 16 + r * 96))
            for c, k in enumerate(small):
                ic = icon(bg, inner, s, 48) if k is None else neighbour(k, 48, "rounded")
                panel.alpha_composite(ic, (8 + c * 54, 214))
            for c, mk in enumerate(("circle", "squircle", "rounded")):
                panel.alpha_composite(icon(bg, inner, s, 48, mk), (8 + c * 54, 272))
            im.alpha_composite(panel, (colx(i), y + 36))
        y += 390
    d.text((M, y), "Themed icon (monochrome layer) and the Android 12+ splash on #F7F7F2", font=font(20), fill="#EDEDED")
    for i, (lab, bg, inner, s) in enumerate(tiles):
        panel = gradient(COL - 20, 200, *WALL["dark"])
        panel.alpha_composite(icon("#D3E4EC", inner, s, 80, "circle", glyph="#0E4A5B"), (14, 18))
        panel.alpha_composite(icon("#1F3A44", inner, s, 80, "circle", glyph="#BFE6F3"), (14, 104))
        splash = Image.new("RGBA", (150, 176), "#F7F7F2")
        splash.alpha_composite(icon(bg, inner, s, 96, "circle"), (27, 40))
        panel.alpha_composite(splash, (116, 12))
        im.alpha_composite(panel, (colx(i), y + 36))
    y += 260
    im = im.crop((0, 0, W, y))
    im.convert("RGB").save(out, optimize=True)
    print("wrote", out, im.size)
