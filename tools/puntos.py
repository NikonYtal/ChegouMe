import struct
import sys

DOTS = {
    "A": "0E11111F111111", "B": "1E11111E11111E", "C": "0E11101010110E", "D": "1E11111111111E", "E": "1F10101E10101F",
    "F": "1F10101E101010", "G": "0E11101711110F", "H": "1111111F111111", "I": "0E04040404040E", "J": "0702020202120C",
    "K": "11121418141211", "L": "1010101010101F", "M": "111B1515111111", "N": "11111915131111", "O": "0E11111111110E",
    "P": "1E11111E101010", "Q": "0E11111115120D", "R": "1E11111E141211", "S": "0F10100E01011E", "T": "1F040404040404",
    "U": "1111111111110E", "V": "11111111110A04", "W": "11111115151B11", "X": "11110A040A1111", "Y": "11110A04040404",
    "Z": "1F01020408101F", "0": "0E11131519110E", "1": "040C040404040E", "2": "0E11010204081F", "3": "1F02040201110E",
    "4": "02060A121F0202", "5": "1F101E0101110E", "6": "0608101E11110E", "7": "1F010204080808", "8": "0E11110E11110E",
    "9": "0E11110F01020C", "d": "01010D1311110F", "i": "04000C0404040E", "-": "0000001F000000", "+": "0004041F040400", " ": "00000000000000",
}
PITCH, RADIUS, ADVANCE, ASCENT, DESCENT = 140, 78, 840, 1010, 30


def glyph(rows):
    rows = bytes.fromhex(rows)
    contours = []
    c = round(RADIUS * 0.4142)
    ring = [(RADIUS, c), (RADIUS, -c), (c, -RADIUS), (-c, -RADIUS), (-RADIUS, -c), (-RADIUS, c), (-c, RADIUS), (c, RADIUS)]
    for r, row in enumerate(rows):
        for k in range(5):
            if row >> (4 - k) & 1:
                x, y = 2 * PITCH // 2 + k * PITCH, (6 - r) * PITCH + PITCH // 2
                contours.append([(x + a, y + b) for a, b in ring])
    if not contours:
        return b"", (0, 0, 0, 0), 0, 0
    pts = [p for ring_ in contours for p in ring_]
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    box = (min(xs), min(ys), max(xs), max(ys))
    out = struct.pack(">5h", len(contours), *box)
    out += b"".join(struct.pack(">H", 8 * (i + 1) - 1) for i in range(len(contours))) + struct.pack(">H", 0)
    out += bytes([0x40] + [0] * (len(pts) - 1))
    for axis in (xs, ys):
        out += b"".join(struct.pack(">h", v - w) for v, w in zip(axis, [0] + axis[:-1]))
    return out + b"\0" * (-len(out) % 4), box, len(pts), len(contours)


def build():
    chars = sorted(DOTS)
    glyphs = [glyph(DOTS["O"])] + [glyph(DOTS[c]) for c in chars]
    n = len(glyphs)
    glyf, loca = b"", [0]
    for g in glyphs:
        glyf += g[0]
        loca.append(len(glyf))
    lsb = [g[1][0] for g in glyphs]
    segs = [(ord(c), i + 1) for i, c in enumerate(chars)] + [(0xFFFF, 0)]
    k = len(segs)
    e = k.bit_length() - 1
    sub = struct.pack(">4H", 2 * k, 2 * 2**e, e, 2 * k - 2 * 2**e)
    sub += b"".join(struct.pack(">H", c) for c, _ in segs) + b"\0\0" + b"".join(struct.pack(">H", c) for c, _ in segs)
    sub += b"".join(struct.pack(">H", (g - c) & 0xFFFF if g else 1) for c, g in segs) + b"\0\0" * k
    cmap = struct.pack(">4HI", 0, 1, 3, 1, 12) + struct.pack(">3H", 4, len(sub) + 6, 0) + sub
    names = {1: "Puntos", 2: "Regular", 3: "ChegouMe Puntos 1", 4: "Puntos", 5: "Version 1.0", 6: "Puntos-Regular"}
    text, recs = b"", b""
    for i, v in names.items():
        t = v.encode("utf-16-be")
        recs += struct.pack(">6H", 3, 1, 0x409, i, len(t), len(text))
        text += t
    x1, y1, x2, y2 = min(g[1][0] for g in glyphs), 0, max(g[1][2] for g in glyphs), max(g[1][3] for g in glyphs)
    y1 = min(g[1][1] for g in glyphs)
    tables = {
        b"OS/2": struct.pack(">HhHHH", 4, ADVANCE, 700, 5, 0) + struct.pack(">11h", *[0] * 11) + b"\0" * 10 + b"\0" * 16 + b"CHGM"
        + struct.pack(">3H", 0x40, ord(chars[0]), ord(chars[-1])) + struct.pack(">3h2H", ASCENT, -DESCENT, 0, ASCENT, DESCENT)
        + b"\0" * 8 + struct.pack(">2h3H", 980, 980, 0, 32, 1),
        b"cmap": cmap, b"glyf": glyf,
        b"head": struct.pack(">IIIIHHqqhhhhHHhhh", 0x10000, 0x10000, 0, 0x5F0F3CF5, 3, 1000, 0, 0, x1, y1, x2, y2, 0, 8, 2, 1, 0),
        b"hhea": struct.pack(">I3hH11hH", 0x10000, ASCENT, -DESCENT, 0, ADVANCE, 0, 0, x2, 1, 0, 0, 0, 0, 0, 0, 0, n),
        b"hmtx": b"".join(struct.pack(">Hh", ADVANCE, v) for v in lsb),
        b"loca": struct.pack(f">{n + 1}I", *loca),
        b"maxp": struct.pack(">I14H", 0x10000, n, max(g[2] for g in glyphs), max(g[3] for g in glyphs), 0, 0, 1, *[0] * 8),
        b"name": struct.pack(">3H", 0, len(names), 6 + 12 * len(names)) + recs + text,
        b"post": struct.pack(">IIhhIIIII", 0x30000, 0, -100, 50, 1, 0, 0, 0, 0),
    }

    def total(b):
        b += b"\0" * (-len(b) % 4)
        return sum(struct.unpack(f">{len(b) // 4}I", b)) & 0xFFFFFFFF

    m = len(tables)
    e = m.bit_length() - 1
    head = struct.pack(">I4H", 0x10000, m, 16 * 2**e, e, 16 * m - 16 * 2**e)
    at, body, where = 12 + 16 * m, b"", 0
    for tag, data in sorted(tables.items()):
        if tag == b"head":
            where = at + len(body)
        head += tag + struct.pack(">3I", total(data), at + len(body), len(data))
        body += data + b"\0" * (-len(data) % 4)
    font = head + body
    return font[: where + 8] + struct.pack(">I", (0xB1B0AFBA - total(font)) & 0xFFFFFFFF) + font[where + 12:]


if __name__ == "__main__":
    open(sys.argv[1], "wb").write(build())
