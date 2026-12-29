"""Bake the V3 arena from the shipped V2 modules and validate Mosslorn chunk clearance."""

import argparse
from collections import defaultdict, deque
from itertools import groupby
import gzip
import json
from math import floor, sqrt
from pathlib import Path
import struct

from build_void_colosseum import int_tag, list_tag
from build_shattered_mosslorn import Reader, tag_string


MIN_Y = -5
INNER = 18
OLD_RADIUS = 64
TARGET_RADIUS = 136
CLEARANCE = 24
PILLARS = ((46, 19), (19, 46), (-20, 46), (-47, 19),
           (-47, -20), (-20, -47), (19, -47), (46, -20))
OFFSETS = {
    "great-library": (3, 0), "river-splinter": (6, 2), "eastern-splinter": (0, -4),
    "north-splinter": (2, 16),
}


def read_blueprint(path):
    raw = gzip.decompress(path.read_bytes())
    reader = Reader(raw)
    reader.expect(10, b"")
    metadata, palette, columns = [], [], defaultdict(dict)
    while True:
        start = reader.offset
        kind, name = reader.header()
        if not kind:
            break
        if name == b"Palette":
            assert kind == 9 and reader.take(1) == b"\x0a"
            for _ in range(reader.integer()):
                member = reader.offset
                reader.compound()
                palette.append(raw[member:reader.offset])
        elif name == b"Chunks":
            assert kind == 9 and reader.take(1) == b"\x0a"
            for _ in range(reader.integer()):
                module = {}
                while (header := reader.header())[0]:
                    field, key = header
                    if field == 11:
                        count = reader.integer()
                        module[key] = struct.unpack(f">{count}I", reader.take(count * 4))
                    else:
                        assert field == 3
                        module[key] = reader.integer()
                for packed in module[b"Blocks"]:
                    x = module[b"X"] * 16 + ((packed >> 8) & 15)
                    z = module[b"Z"] * 16 + ((packed >> 12) & 15)
                    y = MIN_Y + (packed >> 16)
                    state = packed & 255
                    assert y not in columns[x, z]
                    columns[x, z][y] = state
        else:
            value = reader.value(kind)
            if name == b"DataVersion":
                assert int.from_bytes(value, "big") == 3955
            metadata.append(raw[start:reader.offset])
    return metadata, palette, columns


def island_chunks(manifest_path):
    manifest = json.loads(manifest_path.read_text())
    tiles = {(m["x"], m["z"], m["district"]) for m in manifest["modules"] if not m["alternate"]}
    assert all((m["x"], m["z"], m["district"]) in tiles for m in manifest["modules"])

    def offset(z, district):
        name = manifest["districts"][district]["name"]
        if name == "bridge-north" and z < 9:
            return 7, -26
        return OFFSETS.get(name, (0, 0))

    retained = {(x, z) for x, z, d in tiles if offset(z, d) == (0, 0)}
    result = set()
    for x, z, district in tiles:
        dx, dz = offset(z, district)
        x, z = x + dx, z + dz
        if (dx or dz) and (x, z) in retained:
            continue
        for cx, cz in ((x, z), (-z - 1, x), (-x - 1, -z - 1), (z, -x - 1)):
            near_x = 16 * max(0, cx, -cx - 1)
            near_z = 16 * max(0, cz, -cz - 1)
            if -31 <= cx < 31 and -31 <= cz < 31 and near_x**2 + near_z**2 > 160**2:
                result.add((cx, cz))
    return result


def source_cell(x, z, radius):
    # A radial warp about the core intersection. Preserve the inner sigil and sample
    # whole vertical columns, including air and half-block steps, at destination centers.
    x, z = x + .5, z + .5
    outer = max(abs(x), abs(z))
    if outer > INNER:
        factor = (INNER + (outer - INNER) * (OLD_RADIUS - INNER) / (radius - INNER)) / outer
        x, z = x * factor, z * factor
    return floor(x), floor(z)


def expanded_cell(x, z, radius):
    x, z = x + .5, z + .5
    outer = max(abs(x), abs(z))
    if outer > INNER:
        factor = (INNER + (outer - INNER) * (radius - INNER) / (OLD_RADIUS - INNER)) / outer
        x, z = x * factor, z * factor
    return floor(x), floor(z)


def footprint(columns, radius):
    return {(x, z): columns[src] for x in range(-radius, radius) for z in range(-radius, radius)
            if (src := source_cell(x, z, radius)) in columns}


def pillar_tags(columns, foot, palette, radius):
    for x, z in PILLARS:
        cx, cz = expanded_cell(x, z, radius)
        assert source_cell(cx, cz, radius) == (x, z)
        top = max(foot[cx, cz])
        assert b"minecraft:sea_lantern" in palette[foot[cx, cz][top]]
        ring = [(i, j) for i in range(x-1, x+2) for j in range(z-1, z+2) if (i, j) != (x, z)]
        skirt = [(i, j) for i in range(x-2, x+3) for j in range(z-2, z+3)
                 if max(abs(i-x), abs(j-z)) == 2]
        base = top - 4
        while (all(base-1 in columns.get(cell, {}) for cell in ring)
               and all(base-1 not in columns.get(cell, {}) for cell in skirt)):
            base -= 1
        assert base < top - 4
        shaft = [(i, j) for i in range(cx-7, cx+8) for j in range(cz-7, cz+8)
                 if source_cell(i, j, radius) in ring and base in foot.get((i, j), {})]
        width = max(max(abs(i-cx), abs(j-cz)) + .5 for i, j in shaft)
        yield (int_tag("X", cx) + int_tag("Y", top) + int_tag("Z", cz) + int_tag("ShaftBase", base)
               + b"\x06" + tag_string("ShaftRadius") + struct.pack(">d", width) + b"\0")


def validate_routes(foot, palette, radius):
    slabs = {i for i, state in enumerate(palette) if b"_slab" in state}
    # Measure walking surfaces in half blocks so the original slabs and tread
    # heights are distinguished. A one-block rise permits a normal jump.
    surfaces = {cell: {2*y + (1 if state in slabs else 2) for y, state in column.items()
                       if y+1 not in column and y+2 not in column}
                for cell, column in foot.items()}

    def reachable(start):
        x, z, height = start
        assert height in surfaces[x, z]
        queue, visited = deque([start]), {start}
        while queue:
            x, z, height = queue.popleft()
            for cell in ((x-1, z), (x+1, z), (x, z-1), (x, z+1)):
                for step in surfaces.get(cell, ()):
                    node = (*cell, step)
                    if abs(height-step) <= 2 and node not in visited:
                        visited.add(node)
                        queue.append(node)
        return visited

    ground = reachable((0, 0, 2))
    for gate in ((52, 0), (0, 52), (-52, 0), (0, -52)):
        assert (*expanded_cell(*gate, radius), 0) in ground, f"Gate disconnected: {gate}"
    # This authored stand aisle climbs from Y=14 to Y=21 via the existing treads.
    low = (*expanded_cell(-19, 34, radius), 28)
    high = (*expanded_cell(-33, -32, radius), 42)
    assert high in reachable(low), "Authored stand aisle is disconnected"


def clearance(foot, islands):
    lo, hi = min(min(p) for p in foot), max(max(p) for p in foot) + 1
    # A nearest island is well within this search band. More distant chunks
    # cannot improve the resulting distance even measured from the bounding box.
    near = [(cx*16, cz*16) for cx, cz in islands
            if max(lo-(cx+1)*16, cx*16-hi, lo-(cz+1)*16, cz*16-hi, 0) <= 64]
    rows = defaultdict(list)
    for x, z in foot:
        rows[z].append(x)
    runs = []
    for z, xs in rows.items():
        for _, group in groupby(enumerate(sorted(xs)), key=lambda entry: entry[1] - entry[0]):
            line = [x for _, x in group]
            runs.append((line[0], line[-1] + 1, z))
    distance = min(max(ix-east, west-ix-16, 0)**2 + max(iz-z-1, z-iz-16, 0)**2
                   for west, east, z in runs for ix, iz in near)
    assert distance <= 64**2
    return sqrt(distance)


def bake(source, output, manifest):
    metadata, palette, columns = read_blueprint(source)
    islands = island_chunks(manifest)
    for radius in range(TARGET_RADIUS, INNER, -1):
        foot = footprint(columns, radius)
        gap = clearance(foot, islands)
        if gap >= CLEARANCE:
            break
    else:
        raise ValueError("No arena footprint meets the Mosslorn clearance")
    validate_routes(foot, palette, radius)
    chunks = defaultdict(list)
    for (x, z), column in foot.items():
        for y, state in column.items():
            local = ((y - MIN_Y) << 8) | ((z & 15) << 4) | (x & 15)
            chunks[x >> 4, z >> 4].append((local << 8) | state)
    modules = []
    for (cx, cz), blocks in sorted(chunks.items()):
        blocks.sort()
        modules.append(int_tag("X", cx) + int_tag("Z", cz) + b"\x0b" + tag_string("Blocks")
                       + struct.pack(f">{len(blocks) + 1}i", len(blocks), *blocks) + b"\0")
    anchors = list(pillar_tags(columns, foot, palette, radius))
    raw = (b"\x0a\0\0" + b"".join(metadata) + list_tag("Palette", palette)
           + list_tag("Chunks", modules) + list_tag("Pillars", anchors) + b"\0")
    output.write_bytes(gzip.compress(raw, mtime=0))
    print(f"radius={radius} diameter={2*radius} clearance={gap:.3f} "
          f"blocks={sum(map(len, chunks.values()))} chunks={len(chunks)} palette={len(palette)}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("manifest", type=Path)
    args = parser.parse_args()
    if args.source.resolve() == args.output.resolve():
        parser.error("The V2 source must remain unchanged")
    bake(args.source, args.output, args.manifest)
