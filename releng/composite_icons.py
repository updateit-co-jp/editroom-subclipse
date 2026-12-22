#!/usr/bin/env python3
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Render the plug-in PNG icons from their SVG sources, using only the standard library.

Supports the SVG subset used in releng/icon-source/composite: nested <g> with
translate/scale, basic shapes, paths, two-stop user-space linear gradients, and
solid paint. Strokes always have round caps and joins, as in Lucide.
"""
import argparse
import math
from pathlib import Path
import re
import struct
import sys
import xml.etree.ElementTree as ET
import zlib

import product_icon

ROOT = Path(__file__).resolve().parents[1]
SOURCE = "releng/icon-source/composite"
SAMPLES = 8  # per pixel and axis
LUCIDE = "f12b0de177fbc2a6795e99be065887e72b237123"
NOTICE = "about_files/lucide/COMPOSITE.txt"
NOTICE_HEAD = f"""Icons composed for udi-subclipse
================================
These PNG files replace images inherited from upstream Subclipse. Each was
redrawn from Lucide 0.468.0 shapes and/or shapes drawn by update it, Inc.
https://github.com/lucide-icons/lucide/tree/{LUCIDE}/icons
Lucide copyright and ISC terms: LICENSE.lucide.
Feather attribution and MIT terms: LICENSE.feather.
Shapes drawn by update it, Inc. and the arrangement: EPL 1.0 (../epl-v10.html).

Changes to Lucide: scaled, positioned, recoloured, filled, combined; stroke
widths changed; some icons use only part of a Lucide icon. The editable SVG for
each PNG is in the udi-subclipse source repository under releng/icon-source/composite/.

PNG in this plug-in: Lucide icons used
"""
TOKEN = re.compile(r"[A-Za-z]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")
ARGUMENTS = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4, "Q": 4, "A": 7, "Z": 0}


def source_of(png):
    """bundles/<bundle>/icons/<name>.png -> its SVG path, whether or not it exists."""
    parts = Path(png).parts
    if len(parts) < 4 or parts[0] != "bundles" or parts[2] != "icons" or not png.endswith(".png"):
        return None
    return "/".join((SOURCE, parts[1], *parts[3:]))[:-4] + ".svg"


def target_of(svg):
    bundle, _, name = svg.relative_to(ROOT / SOURCE).as_posix().partition("/")
    return ROOT / "bundles" / bundle / "icons" / (name[:-4] + ".png")


def lucide_names(svg):
    """Lucide icons marked with data-lucide in an SVG, in drawing order."""
    return list(dict.fromkeys(e.attrib["data-lucide"] for e in ET.fromstring(svg).iter() if "data-lucide" in e.attrib))


def attribution(root, bundle):
    """The notice shipped in one bundle, derived from its SVG files."""
    folder = root / SOURCE / bundle
    rows = []
    for svg in sorted(folder.rglob("*.svg")):
        names = ", ".join(lucide_names(svg.read_bytes())) or "none (drawn by update it, Inc.)"
        rows.append(f"icons/{svg.relative_to(folder).as_posix()[:-4]}.png: {names}\n")
    return (NOTICE_HEAD + "".join(rows)).encode()


def arc(x1, y1, rx, ry, rotation, large, sweep, x2, y2):
    """Flatten an elliptical arc (SVG 1.1, appendix F.6)."""
    rx, ry, phi = abs(rx), abs(ry), math.radians(rotation)
    if not rx or not ry or (x1, y1) == (x2, y2):
        return [(x2, y2)]
    cos, sin = math.cos(phi), math.sin(phi)
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    px, py = cos * dx + sin * dy, cos * dy - sin * dx
    grow = math.sqrt(max(1, (px / rx) ** 2 + (py / ry) ** 2))
    rx, ry = rx * grow, ry * grow
    denominator = (rx * py) ** 2 + (ry * px) ** 2
    root = math.sqrt(max(0, ((rx * ry) ** 2 - denominator) / denominator))
    if large == sweep:
        root = -root
    cx, cy = root * rx * py / ry, -root * ry * px / rx
    start = math.atan2((py - cy) / ry, (px - cx) / rx)
    turn = math.atan2((-py - cy) / ry, (-px - cx) / rx) - start
    if sweep and turn < 0:
        turn += 2 * math.pi
    elif not sweep and turn > 0:
        turn -= 2 * math.pi
    mx, my = cos * cx - sin * cy + (x1 + x2) / 2, sin * cx + cos * cy + (y1 + y2) / 2
    steps = max(2, math.ceil(abs(turn) / (math.pi / 16)))
    points = []
    for i in range(1, steps):
        angle = start + turn * i / steps
        ex, ey = rx * math.cos(angle), ry * math.sin(angle)
        points.append((mx + cos * ex - sin * ey, my + sin * ex + cos * ey))
    return points + [(x2, y2)]


def path_lines(data):
    """Flatten path data into a list of polylines."""
    if TOKEN.sub("", data).strip(" ,\n\t"):
        raise ValueError(f"unsupported path data: {data}")
    # Arc flags may be written without separators, e.g. "a2 2 0 012 2".
    tokens, command, count = [], None, 0
    for token in TOKEN.findall(data):
        if token.isalpha():
            command, count = token.upper(), 0
            tokens.append(token)
            continue
        while command == "A" and count % 7 in (3, 4) and len(token) > 1:
            tokens.append(token[0])
            token, count = token[1:], count + 1
        tokens.append(token)
        count += 1
    lines, i, x, y, control, previous = [], 0, 0.0, 0.0, None, ""
    while i < len(tokens):
        if tokens[i].isalpha():
            command = tokens[i]
            i += 1
        elif command in "Mm":
            command = "l" if command == "m" else "L"
        kind = command.upper()
        if kind not in ARGUMENTS:
            raise ValueError(f"unsupported path command: {command}")
        size = ARGUMENTS[kind]
        v = [float(t) for t in tokens[i:i + size]]
        i += size
        if command.islower():
            if kind == "A":
                v[5], v[6] = v[5] + x, v[6] + y
            elif kind in "HV" and size:
                v[0] += x if kind == "H" else y
            else:
                v = [n + (y if k % 2 else x) for k, n in enumerate(v)]
        if kind == "M":
            lines.append([(v[0], v[1])])
        elif kind == "Z":
            lines[-1].append(lines[-1][0])
        else:
            if previous == "Z":
                lines.append([(x, y)])
            line = lines[-1]
            if kind == "L":
                line.append((v[0], v[1]))
            elif kind == "H":
                line.append((v[0], y))
            elif kind == "V":
                line.append((x, v[0]))
            elif kind == "A":
                line += arc(x, y, *v)
            else:
                if kind == "S":
                    first = (2 * x - control[0], 2 * y - control[1]) if previous in tuple("CS") else (x, y)
                    v = [*first, *v]
                elif kind == "Q":
                    qx, qy, ex, ey = v
                    v = [x + 2 / 3 * (qx - x), y + 2 / 3 * (qy - y),
                         ex + 2 / 3 * (qx - ex), ey + 2 / 3 * (qy - ey), ex, ey]
                control = (v[2], v[3])
                for step in range(1, 13):
                    t = step / 12
                    a, b, c, d = (1 - t) ** 3, 3 * t * (1 - t) ** 2, 3 * t * t * (1 - t), t ** 3
                    line.append((a * x + b * v[0] + c * v[2] + d * v[4],
                                 a * y + b * v[1] + c * v[3] + d * v[5]))
        x, y = lines[-1][-1]
        previous = kind
    return lines


def shape_lines(tag, element):
    def number(name, default=0):
        return float(element.get(name, default))
    if tag == "path":
        return path_lines(element.attrib["d"])
    if tag == "line":
        return [[(number("x1"), number("y1")), (number("x2"), number("y2"))]]
    if tag in ("polyline", "polygon"):
        v = [float(t) for t in TOKEN.findall(element.attrib["points"])]
        points = list(zip(v[::2], v[1::2]))
        return [points + points[:1] if tag == "polygon" else points]
    if tag in ("circle", "ellipse"):
        rx, ry = (number("r"),) * 2 if tag == "circle" else (number("rx"), number("ry"))
        cx, cy = number("cx"), number("cy")
        return path_lines(f"M{cx - rx} {cy}A{rx} {ry} 0 0 1 {cx + rx} {cy}A{rx} {ry} 0 0 1 {cx - rx} {cy}Z")
    if tag == "rect":
        x, y, w, h = number("x"), number("y"), number("width"), number("height")
        r = number("rx", element.get("ry", 0))
        if not r:
            return path_lines(f"M{x} {y}H{x + w}V{y + h}H{x}Z")
        corner = f"A{r} {r} 0 0 1"
        return path_lines(f"M{x + r} {y}H{x + w - r}{corner} {x + w} {y + r}V{y + h - r}{corner} {x + w - r} {y + h}"
                          f"H{x + r}{corner} {x} {y + h - r}V{y + r}{corner} {x + r} {y}Z")
    raise ValueError(f"unsupported SVG element: {tag}")


def colour(value):
    if not re.fullmatch("#[0-9a-f]{6}", value):
        raise ValueError(f"use a #rrggbb colour, not {value}")
    return (*bytes.fromhex(value[1:]), 255)


def paint(value, gradients):
    """Return a function from user-space coordinates to RGBA."""
    if value.startswith("url(#"):
        (x1, y1, x2, y2), first, last = gradients[value[5:-1]]
        dx, dy = x2 - x1, y2 - y1

        def shade(x, y):
            t = min(1, max(0, ((x - x1) * dx + (y - y1) * dy) / (dx * dx + dy * dy)))
            return tuple(int(a + (b - a) * t + .5) for a, b in zip(first, last))
        return shade
    solid = colour(value)
    return lambda x, y: solid


def spans(lines, width, height, stroke=None):
    """Yield (row, first, last) sample ranges covered by a fill, or by a stroke of the given radius."""
    if stroke is None:
        edges = [(a, b) for line in lines if len(line) > 1 for a, b in zip(line, line[1:] + line[:1])]
        for row in range(height):
            y, hits = row + .5, []
            for (ax, ay), (bx, by) in edges:
                if (ay <= y) != (by <= y):
                    hits.append((ax + (y - ay) * (bx - ax) / (by - ay), 1 if by > ay else -1))
            hits.sort()
            winding = 0
            for (x, step), (following, _) in zip(hits, hits[1:]):
                winding += step
                if winding:
                    first, last = max(0, math.ceil(x - .5)), min(width, math.ceil(following - .5))
                    if first < last:
                        yield row, first, last
        return
    for line in lines:
        for (ax, ay), (bx, by) in zip(line, line[1:]):
            dx, dy = bx - ax, by - ay
            length = dx * dx + dy * dy
            for row in range(max(0, math.floor(min(ay, by) - stroke)), min(height, math.ceil(max(ay, by) + stroke))):
                y, covered = row + .5, []
                for column in range(max(0, math.floor(min(ax, bx) - stroke)),
                                    min(width, math.ceil(max(ax, bx) + stroke))):
                    x = column + .5
                    t = min(1, max(0, ((x - ax) * dx + (y - ay) * dy) / length)) if length else 0
                    if (x - ax - t * dx) ** 2 + (y - ay - t * dy) ** 2 <= stroke * stroke:
                        covered.append(column)
                if covered:  # The stroked segment is convex, so a row is one run.
                    yield row, covered[0], covered[-1] + 1


def pixels(svg):
    """Return (width, height, raw RGBA scanlines with PNG filter bytes)."""
    root = ET.fromstring(svg)
    width, height = int(root.attrib["width"]), int(root.attrib["height"])
    if root.attrib["viewBox"] != f"0 0 {width} {height}":
        raise ValueError("viewBox must be in output pixels")
    across, down = width * SAMPLES, height * SAMPLES
    canvas = [None] * (across * down)
    gradients = {}

    def draw(element, inherited, scale, left, top):
        tag = element.tag.rpartition("}")[2]
        if tag in ("title", "desc", "defs", "linearGradient"):
            for gradient in element.iter("{http://www.w3.org/2000/svg}linearGradient"):
                stops = [colour(s.attrib["stop-color"])[:3] + (int(float(s.get("stop-opacity", 1)) * 255 + .5),)
                         for s in gradient]
                ends = tuple(float(gradient.attrib[k]) for k in ("x1", "y1", "x2", "y2"))
                gradients[gradient.attrib["id"]] = (ends, stops[0], stops[1])
            return
        style = {**inherited, **{k: element.attrib[k] for k in ("fill", "stroke", "stroke-width") if k in element.attrib}}
        if "transform" in element.attrib:
            match = re.fullmatch(r"translate\(([-\d.]+) ([-\d.]+)\)(?: scale\(([\d.]+)\))?", element.attrib["transform"])
            if not match:
                raise ValueError(f"unsupported transform: {element.attrib['transform']}")
            left, top = left + float(match[1]) * scale, top + float(match[2]) * scale
            scale *= float(match[3] or 1)
        if tag in ("svg", "g"):
            for child in element:
                draw(child, style, scale, left, top)
            return
        lines = [[((x * scale + left) * SAMPLES, (y * scale + top) * SAMPLES) for x, y in line]
                 for line in shape_lines(tag, element)]
        for key in ("fill", "stroke"):
            if style[key] == "none":
                continue
            shade = paint(style[key], gradients)
            radius = float(style["stroke-width"]) * scale * SAMPLES / 2 if key == "stroke" else None
            for row, first, last in spans(lines, across, down, radius):
                for column in range(first, last):
                    x, y = (column + .5) / SAMPLES, (row + .5) / SAMPLES
                    canvas[row * across + column] = shade((x - left) / scale, (y - top) / scale)

    draw(root, {"fill": "none", "stroke": "none", "stroke-width": "1"}, 1, 0, 0)
    rows, area = bytearray(), SAMPLES * SAMPLES
    for py in range(height):
        rows.append(0)  # PNG filter: none
        for px in range(width):
            hits = []
            for sy in range(SAMPLES):
                start = (py * SAMPLES + sy) * across + px * SAMPLES
                hits += [c for c in canvas[start:start + SAMPLES] if c]
            alpha = sum(c[3] for c in hits)
            rows += bytes((sum(c[i] * c[3] for c in hits) + alpha // 2) // alpha if alpha else 0 for i in range(3))
            rows.append((alpha + area // 2) // area)
    return width, height, bytes(rows)


def encode(width, height, rows):
    chunk = product_icon.chunk
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b""))


def matches(png, svg):
    """Compare decoded pixels: compressed bytes may differ between zlib builds."""
    width, height, rows = pixels(svg)
    head = encode(width, height, b"")[:33]
    if png[:33] != head or png[37:41] != b"IDAT":
        return False
    size = struct.unpack(">I", png[33:37])[0]
    data = png[41:41 + size]
    try:
        return (zlib.decompress(data) == rows
                and png[33:] == product_icon.chunk(b"IDAT", data) + product_icon.chunk(b"IEND", b""))
    except zlib.error:
        return False


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="compare the PNG files without modifying them")
    args = parser.parse_args()
    stale = []
    for svg in sorted((ROOT / SOURCE).rglob("*.svg")):
        target = target_of(svg)
        if not args.check:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(encode(*pixels(svg.read_bytes())))
        elif not target.is_file() or not matches(target.read_bytes(), svg.read_bytes()):
            stale.append(target.relative_to(ROOT).as_posix())
    for folder in sorted((ROOT / SOURCE).iterdir()):
        if folder.is_dir():
            target, data = ROOT / "bundles" / folder.name / NOTICE, attribution(ROOT, folder.name)
            if not args.check:
                target.write_bytes(data)
            elif not target.is_file() or target.read_bytes() != data:
                stale.append(target.relative_to(ROOT).as_posix())
    if stale:
        sys.exit("differs from the SVG source: " + ", ".join(stale))


if __name__ == "__main__":
    main()
