"""Makes the "Science" color theme (Science Tokyo's Science Blue palette) from Gboard's Blue one.

  python make_theme.py <apk> <out dir>

Writes into <out dir>: style_sheet_color_science.binarypb, its (empty) border variant and
theme_package_metadata_color_science.binarypb. A style sheet is a list of named colors
(ARGB); the Blue theme's names are kept and given the palette below.
"""
import os
import sys
import zipfile

NAME = "science"
BASE = "blue"

SCIENCE_BLUE = 0xFF1C3177
SUB = 0xFF7F96C2
COLORS = {
    "default_keyboard_background_secondary_color": 0xFF13235A,
    "default_keyboard_background_primary_color": SCIENCE_BLUE,
    "default_generic_accent_color": SUB,
    "default_generic_accent_color_pressed": 0xFF5D75A8,
    "default_bordered_key_color": 0xFF2E4488,
    "default_bordered_key_color_pressed": 0xFFC9D2E6,
    "default_bordered_key_dark_color": 0xFF253A80,
    "default_bordered_key_dark_color_pressed": 0xFFBCC6DF,
    "color_generic_extension_background_activated": 0xFF0F1D4A,
    "color_bottom_indicator_active": 0xFFF7BB25,  # accent yellow
    "inline_space_animation_color": 0xFFFFFFFF,
}
GESTURE_TRAIL = SUB


def varint(b, i):
    r = s = 0
    while True:
        c = b[i]
        i += 1
        r |= (c & 0x7F) << s
        s += 7
        if c < 0x80:
            return r, i


def parse(b):
    i, out = 0, []
    while i < len(b):
        k, i = varint(b, i)
        f, t = k >> 3, k & 7
        if t == 0:
            v, i = varint(b, i)
        elif t == 2:
            n, i = varint(b, i)
            v, i = b[i:i + n], i + n
        elif t == 5:
            v, i = b[i:i + 4], i + 4
        elif t == 1:
            v, i = b[i:i + 8], i + 8
        else:
            raise ValueError("wire type %d" % t)
        out.append((f, t, v))
    return out


def enc_varint(v):
    out = bytearray()
    while True:
        c = v & 0x7F
        v >>= 7
        out.append(c | (0x80 if v else 0))
        if not v:
            return bytes(out)


def encode(fields):
    out = bytearray()
    for f, t, v in fields:
        out += enc_varint(f << 3 | t)
        if t == 0:
            out += enc_varint(v)
        elif t == 2:
            out += enc_varint(len(v)) + v
        else:
            out += v
    return bytes(out)


def recolor(fields, color):
    """Sets the color ({1: argb}) message in a field list: the first nested message holding one."""
    out = []
    for f, t, v in fields:
        if t == 2 and f != 1:
            inner = parse(v)
            if inner and inner[0][:2] == (1, 0):
                v = encode([(1, 0, color)] + inner[1:])
        out.append((f, t, v))
    return out


def main():
    apk, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    z = zipfile.ZipFile(apk)
    sheet = []
    seen = set()
    for f, t, v in parse(z.read(f"assets/theme/style_sheet_color_{BASE}.binarypb")):
        if f == 1:  # a rule: the gesture trail
            v = encode(recolor(parse(v), GESTURE_TRAIL))
        elif f == 2:  # a named color
            entry = parse(v)
            name = entry[0][2].decode()
            if name in COLORS:
                entry = recolor(entry, COLORS[name])
                seen.add(name)
            v = encode(entry)
        sheet.append((f, t, v))
    missing = set(COLORS) - seen
    if missing:
        raise SystemExit("not in the base theme: %s" % sorted(missing))
    with open(os.path.join(out, f"style_sheet_color_{NAME}.binarypb"), "wb") as fh:
        fh.write(encode(sheet))
    with open(os.path.join(out, f"style_sheet_color_{NAME}_border.binarypb"), "wb") as fh:
        fh.write(z.read(f"assets/theme/style_sheet_color_{BASE}_border.binarypb"))
    meta = z.read(f"assets/theme/theme_package_metadata_color_{BASE}.binarypb")

    def rename(fields):
        res = []
        for f, t, v in fields:
            if t == 2:
                if v.startswith(b"style_sheet_color_"):
                    v = v.replace(f"style_sheet_color_{BASE}".encode(), f"style_sheet_color_{NAME}".encode())
                elif f == 3:
                    v = encode(rename(parse(v)))
            res.append((f, t, v))
        return res

    with open(os.path.join(out, f"theme_package_metadata_color_{NAME}.binarypb"), "wb") as fh:
        fh.write(encode(rename(parse(meta))))
    print("theme", NAME, "written to", out)


if __name__ == "__main__":
    main()
