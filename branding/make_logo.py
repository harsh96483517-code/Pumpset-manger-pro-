#!/usr/bin/env python3
"""
PumpSet Manager Pro brand mark: one geometry, written out as
  - Android vector drawables (adaptive-icon foreground, themed/monochrome layer, in-app mark)
  - SVG files (primary logo with wordmark, mark tile) for documents and stores.

Run from the repository root:   python3 branding/make_logo.py
The mark is a centrifugal pump seen from the front: a silver casing with its discharge pipe, and a
five-blade impeller in water blue inside it. Flat colours only (no gradients), so it stays sharp at 24 px.
"""
import math
import os
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
RES = os.path.join(ROOT, "app", "src", "main", "res")

# ---- palette (also written to res/values/brand_colors.xml) ----------------------------------------------------
PALETTE = {
    "logo_navy": "#0B1D36",         # background and wordmark
    "logo_navy_well": "#14315A",    # the inside of the casing
    "logo_silver_light": "#E6EBF2",  # lit edge of the casing
    "logo_silver": "#BAC3D0",       # casing
    "logo_silver_dark": "#8693A5",  # shaded edge and pipe cap
    "logo_water": "#3E9CE2",        # impeller and water channel
}


def n(v):
    s = f"{v:.2f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def pt(cx, cy, r, deg):
    a = math.radians(deg)
    return cx + r * math.cos(a), cy + r * math.sin(a)


def circle(cx, cy, r):
    return f"M{n(cx - r)},{n(cy)}A{n(r)},{n(r)} 0 1,0 {n(cx + r)},{n(cy)}A{n(r)},{n(r)} 0 1,0 {n(cx - r)},{n(cy)}Z"


def rect(x, y, w, h):
    return f"M{n(x)},{n(y)}H{n(x + w)}V{n(y + h)}H{n(x)}Z"


def rrect(x, y, w, h, r):
    return (f"M{n(x + r)},{n(y)}H{n(x + w - r)}A{n(r)},{n(r)} 0 0,1 {n(x + w)},{n(y + r)}V{n(y + h - r)}"
            f"A{n(r)},{n(r)} 0 0,1 {n(x + w - r)},{n(y + h)}H{n(x + r)}A{n(r)},{n(r)} 0 0,1 {n(x)},{n(y + h - r)}"
            f"V{n(y + r)}A{n(r)},{n(r)} 0 0,1 {n(x + r)},{n(y)}Z")


def sector(cx, cy, r_out, r_in, a1, a2):
    """Part of a ring between two angles (degrees, clockwise on screen, a2 > a1)."""
    large = 1 if (a2 - a1) > 180 else 0
    x1, y1 = pt(cx, cy, r_out, a1)
    x2, y2 = pt(cx, cy, r_out, a2)
    x3, y3 = pt(cx, cy, r_in, a2)
    x4, y4 = pt(cx, cy, r_in, a1)
    return (f"M{n(x1)},{n(y1)}A{n(r_out)},{n(r_out)} 0 {large},1 {n(x2)},{n(y2)}L{n(x3)},{n(y3)}"
            f"A{n(r_in)},{n(r_in)} 0 {large},0 {n(x4)},{n(y4)}Z")


def blade(cx, cy, s, rot):
    """One curved impeller blade. Drawn pointing right, then rotated by rot degrees."""
    base = [
        ("M", [(2.6, 1.8)]),
        ("C", [(5.2, -8.2), (12.2, -9.6), (13.7, -3.0)]),
        ("C", [(11.2, -5.2), (7.4, -3.0), (4.6, 4.2)]),
    ]
    c, sn = math.cos(math.radians(rot)), math.sin(math.radians(rot))

    def tr(p):
        x, y = p
        return cx + s * (x * c - y * sn), cy + s * (x * sn + y * c)

    out = []
    for cmd, pts in base:
        out.append(cmd + " ".join(f"{n(a)},{n(b)}" for a, b in map(tr, pts)))
    return "".join(out) + "Z"


# ---- the emblem: list of (colour name, path data, fill rule) ---------------------------------------------------
def emblem(cx=54.0, cy=56.1, s=1.05):
    """The pump emblem centred on (cx, cy); s scales everything about that centre."""
    R, RW = 21 * s, 14.5 * s
    layers = []
    # casing: circle plus the discharge pipe that leaves it tangentially at the top right
    layers.append(("logo_silver", circle(cx, cy, R), None))
    layers.append(("logo_silver", rect(cx + 9 * s, cy - 25 * s, 12 * s, 25 * s), None))
    # lit and shaded edges of the casing ring (flat two-tone bevel)
    layers.append(("logo_silver_light", sector(cx, cy, R, RW, 168, 282), None))
    layers.append(("logo_silver_dark", sector(cx, cy, R, RW, 350, 470), None))
    # pipe cap and the water channel inside the pipe
    layers.append(("logo_silver_dark", rect(cx + 9 * s, cy - 25 * s, 12 * s, 4 * s), None))
    # inside of the casing
    layers.append(("logo_navy_well", circle(cx, cy, RW), None))
    layers.append(("logo_navy_well", rect(cx + 11.5 * s, cy - 21 * s, 7 * s, 15 * s), None))
    layers.append(("logo_water", rect(cx + 13 * s, cy - 19 * s, 4 * s, 10 * s), None))
    # impeller
    for k in range(5):
        layers.append(("logo_water", blade(cx, cy, s, k * 72 - 20), None))
    layers.append(("logo_silver", circle(cx, cy, 3.7 * s), None))
    layers.append(("logo_navy", circle(cx, cy, 1.4 * s), None))
    return layers


def emblem_mono(cx=54.0, cy=56.1, s=1.05):
    """Single-colour version for Android's themed icons: casing ring, pipe with its channel, impeller, hub."""
    R, RW = 21 * s, 14.5 * s
    ring = circle(cx, cy, R) + circle(cx, cy, RW)
    pipe = rect(cx + 9 * s, cy - 25 * s, 12 * s, 25 * s) + rect(cx + 11.5 * s, cy - 21 * s, 7 * s, 15 * s)
    blades = "".join(blade(cx, cy, s, k * 72 - 20) for k in range(5))
    hub = circle(cx, cy, 3.7 * s)
    # ring+pipe overlap is part of the same shape, so the ring and the pipe are unioned with non-zero fill and the
    # inside of the casing is cut out afterwards with the well circle (even-odd on the ring only).
    return [
        ("black", ring, "evenOdd"),
        ("black", pipe, "evenOdd"),
        ("black", blades, None),
        ("black", hub, None),
    ]


# ---- writers ------------------------------------------------------------------------------------------------
def vector_xml(layers, size=108, background=None):
    out = ['<?xml version="1.0" encoding="utf-8"?>',
           '<!-- Generated by branding/make_logo.py - edit the script, not this file. -->',
           f'<vector xmlns:android="http://schemas.android.com/apk/res/android"',
           f'    android:width="{size}dp"', f'    android:height="{size}dp"',
           f'    android:viewportWidth="{size}"', f'    android:viewportHeight="{size}">']
    if background:
        out.append(f'    <path android:fillColor="@color/{background[0]}" android:pathData="{background[1]}" />')
    for name, d, rule in layers:
        color = "#FF000000" if name == "black" else f"@color/{name}"
        fill = f' android:fillType="{rule}"' if rule else ""
        out.append(f'    <path android:fillColor="{color}"{fill} android:pathData="{d}" />')
    out.append("</vector>\n")
    return "\n".join(out)


def svg_group(layers, translate="0,0", scale=1.0):
    items = []
    for name, d, rule in layers:
        color = "#000" if name == "black" else PALETTE[name]
        fill = f' fill-rule="{rule.lower()}"' if rule else ""
        items.append(f'<path d="{d}" fill="{color}"{fill}/>')
    return f'<g transform="translate({translate}) scale({scale})">' + "".join(items) + "</g>"


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def main():
    navy = PALETTE["logo_navy"]
    # Android resources ------------------------------------------------------------------------------------------
    colors = ['<?xml version="1.0" encoding="utf-8"?>',
              "<!-- Generated by branding/make_logo.py -->", "<resources>"]
    colors += [f'    <color name="{k}">{v}</color>' for k, v in PALETTE.items()]
    colors += ["</resources>\n"]
    write(os.path.join(RES, "values", "brand_colors.xml"), "\n".join(colors))

    # adaptive icon foreground: content stays inside the central 66 dp safe zone
    write(os.path.join(RES, "drawable", "ic_launcher_foreground.xml"), vector_xml(emblem()))
    # themed (monochrome) layer
    write(os.path.join(RES, "drawable", "ic_launcher_monochrome.xml"), vector_xml(emblem_mono()))
    # in-app mark: the same emblem on a rounded navy tile, so it reads on any wallpaper and in both themes
    tile = ("logo_navy", rrect(0, 0, 108, 108, 26), None)
    write(os.path.join(RES, "drawable", "ic_logo_mark.xml"), vector_xml([tile] + emblem(54, 54.3, 1.3)))

    # SVG sources ------------------------------------------------------------------------------------------------
    tile_svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="512" height="512">'
                f'<path d="{rrect(0, 0, 108, 108, 26)}" fill="{navy}"/>' + svg_group(emblem(54, 54.3, 1.3)) + "</svg>\n")
    write(os.path.join(ROOT, "branding", "mark.svg"), tile_svg)

    word = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 640 200" width="1280" height="400">'
            f'<rect width="640" height="200" rx="28" fill="{navy}"/>'
            + svg_group(emblem(54, 54.3, 1.3), translate="16,8", scale=1.7)
            + '<g font-family="Helvetica, Arial, sans-serif" fill="#E6EBF2">'
              '<text x="214" y="96" font-size="46" font-weight="700" letter-spacing="3">PUMPSET</text>'
              '<text x="214" y="138" font-size="30" font-weight="400" letter-spacing="7" fill="#BAC3D0">MANAGER PRO</text>'
              f'<rect x="216" y="152" width="64" height="4" rx="2" fill="{PALETTE["logo_water"]}"/></g></svg>\n')
    write(os.path.join(ROOT, "branding", "logo.svg"), word)
    print("logo files written")


if __name__ == "__main__":
    sys.exit(main())
