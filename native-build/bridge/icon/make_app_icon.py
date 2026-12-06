"""Generates Panta's Android adaptive launcher icon assets from branding/icon_science_c.svg.

  python make_app_icon.py <svg path> <out dir>

Writes into <out dir>:
  - mipmaps/{bg,fg}_{108,162,216,324,432}.webp  (adaptive icon background & foreground layers)
  - drawable/panta_ic_monochrome.xml            (108dp VectorDrawable for Android 13+ themed icons)
"""
import math
import os
import re
import sys
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw

SIZES = [108, 162, 216, 324, 432]
# Map 512x512 SVG onto the 72dp visible mask centered inside Android's 108dp adaptive icon.
BASE_SCALE = 72.0 / 512.0
BASE_OFFSET = 18.0


def parse_color(hex_str):
    s = hex_str.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def parse_matrix(tf):
    m = re.match(r"matrix\(\s*([^)]+)\)", tf or "")
    if not m:
        return (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
    vals = [float(x) for x in re.split(r"[\s,]+", m.group(1).strip())]
    return tuple(vals)


def apply_tf(x, y, mat, scale, offset):
    a, b, c, d, e, f = mat
    sx = a * x + c * y + e
    sy = b * x + d * y + f
    return sx * scale + offset, sy * scale + offset


def rounded_rect_path(x, y, w, h, rx):
    r = min(rx, w / 2.0, h / 2.0)
    return (
        f"M {x + r} {y} H {x + w - r} Q {x + w} {y} {x + w} {y + r} "
        f"V {y + h - r} Q {x + w} {y + h} {x + w - r} {y + h} "
        f"H {x + r} Q {x} {y + h} {x} {y + h - r} "
        f"V {y + r} Q {x} {y} {x + r} {y} Z"
    )


def parse_path_to_polygon(d, mat, scale, offset, steps=16):
    tokens = re.findall(r"[A-Za-z]|[-+]?(?:\d+\.?\d*|\.\d+)", d)
    pts = []
    i = 0
    cmd = ""
    cx = cy = 0.0
    sx = sy = 0.0
    while i < len(tokens):
        if tokens[i].isalpha():
            cmd = tokens[i]
            i += 1
        if cmd == "M":
            cx, cy = float(tokens[i]), float(tokens[i + 1])
            sx, sy = cx, cy
            i += 2
            pts.append(apply_tf(cx, cy, mat, scale, offset))
            cmd = "L"
        elif cmd == "L":
            cx, cy = float(tokens[i]), float(tokens[i + 1])
            i += 2
            pts.append(apply_tf(cx, cy, mat, scale, offset))
        elif cmd == "H":
            cx = float(tokens[i])
            i += 1
            pts.append(apply_tf(cx, cy, mat, scale, offset))
        elif cmd == "V":
            cy = float(tokens[i])
            i += 1
            pts.append(apply_tf(cx, cy, mat, scale, offset))
        elif cmd == "Q":
            x1, y1 = float(tokens[i]), float(tokens[i + 1])
            x2, y2 = float(tokens[i + 2]), float(tokens[i + 3])
            i += 4
            p0 = apply_tf(cx, cy, mat, scale, offset)
            p1 = apply_tf(x1, y1, mat, scale, offset)
            p2 = apply_tf(x2, y2, mat, scale, offset)
            for k in range(1, steps + 1):
                t = k / steps
                mt = 1.0 - t
                px = mt * mt * p0[0] + 2 * mt * t * p1[0] + t * t * p2[0]
                py = mt * mt * p0[1] + 2 * mt * t * p1[1] + t * t * p2[1]
                pts.append((px, py))
            cx, cy = x2, y2
        elif cmd in ("Z", "z"):
            cx, cy = sx, sy
        else:
            raise ValueError(f"Unsupported SVG path command: {cmd}")
    return pts


def transform_path_data(d, mat, scale, offset):
    """Transforms an SVG path (M, L, H, V, Q, Z) into 108x108 VectorDrawable pathData."""
    tokens = re.findall(r"[A-Za-z]|[-+]?(?:\d+\.?\d*|\.\d+)", d)
    out = []
    i = 0
    cmd = ""
    cx = cy = 0.0
    fmt = lambda v: f"{v:.3f}".rstrip("0").rstrip(".")
    while i < len(tokens):
        if tokens[i].isalpha():
            cmd = tokens[i]
            i += 1
        if cmd in ("M", "L"):
            cx, cy = float(tokens[i]), float(tokens[i + 1])
            i += 2
            tx, ty = apply_tf(cx, cy, mat, scale, offset)
            out.append(f"{cmd}{fmt(tx)},{fmt(ty)}")
            if cmd == "M":
                cmd = "L"
        elif cmd == "H":
            cx = float(tokens[i])
            i += 1
            tx, ty = apply_tf(cx, cy, mat, scale, offset)
            out.append(f"L{fmt(tx)},{fmt(ty)}")
        elif cmd == "V":
            cy = float(tokens[i])
            i += 1
            tx, ty = apply_tf(cx, cy, mat, scale, offset)
            out.append(f"L{fmt(tx)},{fmt(ty)}")
        elif cmd == "Q":
            x1, y1 = float(tokens[i]), float(tokens[i + 1])
            x2, y2 = float(tokens[i + 2]), float(tokens[i + 3])
            i += 4
            tx1, ty1 = apply_tf(x1, y1, mat, scale, offset)
            tx2, ty2 = apply_tf(x2, y2, mat, scale, offset)
            out.append(f"Q{fmt(tx1)},{fmt(ty1)} {fmt(tx2)},{fmt(ty2)}")
            cx, cy = x2, y2
        elif cmd in ("Z", "z"):
            out.append("Z")
        else:
            raise ValueError(f"Unsupported SVG path command: {cmd}")
    return " ".join(out)


def main():
    svg_path, out_dir = sys.argv[1], sys.argv[2]
    tree = ET.parse(svg_path)
    root = tree.getroot()
    ns = "{http://www.w3.org/2000/svg}"

    bg_hex = "#F2F4F9"
    fg_hex = "#1C3177"
    mat = (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
    raw_paths = []

    for elem in root:
        tag = elem.tag.replace(ns, "")
        if tag == "rect" and elem.attrib.get("fill"):
            bg_hex = elem.attrib["fill"]
        elif tag == "g":
            fg_hex = elem.attrib.get("fill", fg_hex)
            mat = parse_matrix(elem.attrib.get("transform", ""))
            for child in elem:
                ctag = child.tag.replace(ns, "")
                if ctag == "path":
                    raw_paths.append(child.attrib["d"])
                elif ctag == "rect":
                    raw_paths.append(
                        rounded_rect_path(
                            float(child.attrib["x"]),
                            float(child.attrib["y"]),
                            float(child.attrib["width"]),
                            float(child.attrib["height"]),
                            float(child.attrib.get("rx", "0")),
                        )
                    )

    bg_rgb = parse_color(bg_hex)
    fg_rgba = parse_color(fg_hex) + (255,)

    mip_dir = os.path.join(out_dir, "mipmaps")
    draw_dir = os.path.join(out_dir, "drawable")
    os.makedirs(mip_dir, exist_ok=True)
    os.makedirs(draw_dir, exist_ok=True)

    # Render supersampled foreground at 4x xxxhdpi (1728x1728) and downsample cleanly.
    hi = 432 * 4
    hi_scale = BASE_SCALE * (hi / 108.0)
    hi_offset = BASE_OFFSET * (hi / 108.0)
    fg_hi = Image.new("RGBA", (hi, hi), (0, 0, 0, 0))
    draw = ImageDraw.Draw(fg_hi)
    for d in raw_paths:
        poly = parse_path_to_polygon(d, mat, hi_scale, hi_offset, steps=24)
        draw.polygon(poly, fill=fg_rgba)

    for sz in SIZES:
        bg_img = Image.new("RGB", (sz, sz), bg_rgb)
        bg_img.save(os.path.join(mip_dir, f"bg_{sz}.webp"), "WEBP", lossless=True, quality=100)
        fg_img = fg_hi.resize((sz, sz), Image.Resampling.LANCZOS)
        fg_img.save(os.path.join(mip_dir, f"fg_{sz}.webp"), "WEBP", lossless=True, quality=100)

    # Write monochrome 108dp VectorDrawable for Android 13+ themed icons.
    vd_paths = [transform_path_data(d, mat, BASE_SCALE, BASE_OFFSET) for d in raw_paths]
    bg_argb = "#FF" + bg_hex.lstrip("#").upper()
    fg_argb = "#FF" + fg_hex.lstrip("#").upper()

    def write_vector(path, color):
        lines = [
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
            '    android:width="108dp"',
            '    android:height="108dp"',
            '    android:viewportWidth="108"',
            '    android:viewportHeight="108">',
        ]
        for pd in vd_paths:
            lines.append(f'    <path android:fillColor="{color}" android:pathData="{pd}" />')
        lines.append("</vector>\n")
        with open(path, "w", encoding="utf-8", newline="\n") as fh:
            fh.write("\n".join(lines))

    write_vector(os.path.join(draw_dir, "panta_ic_monochrome.xml"), "#FFFFFFFF")

    # Write pure inline-vector <adaptive-icon> for resolution-independent sharpness at any DPI.
    adaptive_lines = [
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">',
        '    <background>',
        '        <vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">',
        f'            <path android:fillColor="{bg_argb}" android:pathData="M0,0 H108 V108 H0 Z" />',
        '        </vector>',
        '    </background>',
        '    <foreground>',
        '        <vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">',
    ]
    for pd in vd_paths:
        adaptive_lines.append(f'            <path android:fillColor="{fg_argb}" android:pathData="{pd}" />')
    adaptive_lines += [
        '        </vector>',
        '    </foreground>',
        '    <monochrome>',
        '        <vector android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">',
    ]
    for pd in vd_paths:
        adaptive_lines.append(f'            <path android:fillColor="#FFFFFFFF" android:pathData="{pd}" />')
    adaptive_lines += [
        '        </vector>',
        '    </monochrome>',
        '</adaptive-icon>\n',
    ]
    with open(os.path.join(draw_dir, "panta_ic_adaptive.xml"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write("\n".join(adaptive_lines))

    # Optional preview image (if 3rd arg given)
    if len(sys.argv) > 3:
        prev = Image.new("RGBA", (432, 432), bg_rgb + (255,))
        prev.alpha_composite(fg_hi.resize((432, 432), Image.Resampling.LANCZOS))
        # Crop to the 72dp visible square (288x288 centered) for preview
        crop = prev.crop((72, 72, 360, 360))
        crop.save(sys.argv[3])
    print(f"generated Panta icon assets ({len(raw_paths)} paths) in {out_dir}")


if __name__ == "__main__":
    main()
