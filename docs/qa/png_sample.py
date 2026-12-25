#!/usr/bin/env python3
"""Tiny PNG sampler (no Pillow dependency) for QA screenshots.

Usage:
  python3 docs/qa/png_sample.py image.png x y [x y ...]     # print RGB at points
  python3 docs/qa/png_sample.py image.png --row y x0 x1     # run-length summary of row segment
  python3 docs/qa/png_sample.py image.png --box x0 y0 x1 y1 # count distinct colors in box
"""
import struct, sys, zlib


def read_png(path):
    data = open(path, "rb").read()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", "not png"
    pos = 8
    idat = b""
    w = h = bitdepth = ctype = None
    while pos < len(data):
        ln = struct.unpack(">I", data[pos:pos + 4])[0]
        typ = data[pos + 4:pos + 8]
        chunk = data[pos + 8:pos + 8 + ln]
        pos += 12 + ln
        if typ == b"IHDR":
            w, h, bitdepth, ctype, _, _, interlace = struct.unpack(">IIBBBBB", chunk)
            assert bitdepth == 8 and interlace == 0, (bitdepth, interlace)
        elif typ == b"IDAT":
            idat += chunk
        elif typ == b"IEND":
            break
    bpp = {0: 1, 2: 3, 4: 2, 6: 4}[ctype]
    raw = zlib.decompress(idat)
    stride = w * bpp
    out = bytearray(h * stride)
    prev = bytearray(stride)
    p = 0
    for y in range(h):
        f = raw[p]
        p += 1
        line = bytearray(raw[p:p + stride])
        p += stride
        if f == 1:
            for i in range(bpp, stride):
                line[i] = (line[i] + line[i - bpp]) & 255
        elif f == 2:
            for i in range(stride):
                line[i] = (line[i] + prev[i]) & 255
        elif f == 3:
            for i in range(stride):
                a = line[i - bpp] if i >= bpp else 0
                line[i] = (line[i] + ((a + prev[i]) >> 1)) & 255
        elif f == 4:
            for i in range(stride):
                a = line[i - bpp] if i >= bpp else 0
                b = prev[i]
                c = prev[i - bpp] if i >= bpp else 0
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if pa <= pb and pa <= pc else (b if pb <= pc else c)
                line[i] = (line[i] + pr) & 255
        out[y * stride:(y + 1) * stride] = line
        prev = line

    def px(x, y):
        i = y * stride + x * bpp
        if ctype in (0, 4):
            return (out[i], out[i], out[i])
        return (out[i], out[i + 1], out[i + 2])

    return w, h, px


def lum(c):
    def f(v):
        v = v / 255.0
        return v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4
    return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2])


def contrast(a, b):
    la, lb = lum(a), lum(b)
    hi, lo = max(la, lb), min(la, lb)
    return (hi + 0.05) / (lo + 0.05)


def main():
    path = sys.argv[1]
    w, h, px = read_png(path)
    args = sys.argv[2:]
    if args and args[0] == "--row":
        y = int(args[1]); x0 = int(args[2]); x1 = int(args[3])
        last = None
        for x in range(x0, x1):
            c = px(x, y)
            if last is None or max(abs(c[i] - last[0][i]) for i in range(3)) > 12:
                print(x, c, "contrast_vs_bg", round(contrast(c, last[0]) if last else 0, 2))
                last = (c, x)
        print("size", w, h)
    elif args and args[0] == "--box":
        x0, y0, x1, y1 = map(int, args[1:5])
        counts = {}
        for y in range(y0, y1):
            for x in range(x0, x1):
                c = px(x, y)
                counts[c] = counts.get(c, 0) + 1
        for c, n in sorted(counts.items(), key=lambda kv: -kv[1])[:12]:
            print(c, n)
        # brightest color (light icon candidates) and its contrast against modal bg
        bg = max(counts, key=counts.get)
        fg = max(counts, key=lambda c: lum(c))
        print("modal", bg, "brightest", fg, "contrast", round(contrast(bg, fg), 2))
    else:
        for i in range(0, len(args), 2):
            x, y = int(args[i]), int(args[i + 1])
            print((x, y), px(x, y))
        print("size", w, h)


if __name__ == "__main__":
    main()
