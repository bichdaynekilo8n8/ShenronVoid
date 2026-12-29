"""Audit the Mosslorn ZIPs and bake chunk-local Minecraft structure templates."""

import argparse
from collections import Counter
from contextlib import ExitStack
import gzip
import json
import math
from pathlib import Path
import re
import struct
import zipfile
import zlib


ROOT = Path(__file__).resolve().parents[1]
WORK = ROOT / "build/mosslorn"
SOURCE_VERSION = 3465
SURFACE = 129
AIR = {"air", "cave_air", "void_air", "structure_void"}
POSITION = b"\x09\x00\x03pos\x03\x00\x00\x00\x03"
STATE = b"\x03\x00\x05state"
BLOCK = re.compile(re.escape(POSITION) + b"(.{12})" + re.escape(STATE) + b"(.{4})", re.S)
PLAIN_RUN = re.compile(b"(?:" + re.escape(POSITION) + b".{12}" + re.escape(STATE) + b".{4}\x00)+", re.S)
BLOCK_BYTES = len(POSITION) + 12 + len(STATE) + 4 + 1
CHUNK_NAME = re.compile(r"templates/r\.(-?\d+)\.(-?\d+)/c\.(-?\d+)\.(-?\d+)\.nbt")
NUMERIC = dict(enumerate((0, 1, 2, 4, 8, 4, 8)))

# Polygons traced against source-map.png, in image coordinates. Y is the target
# height of source Y=129. Coordinates are shared with the source, including roads.
DISTRICTS = (
    ("west-terraces", "overgrown", 20, ((7, 72), (38, 39), (112, 46), (120, 147), (99, 214), (47, 229), (8, 195))),
    ("north-housing", "intact", 48, ((133, 49), (271, 19), (321, 42), (319, 180), (274, 225), (135, 196))),
    ("north-gardens", "overgrown", 13, ((340, 48), (432, 34), (499, 66), (489, 133), (472, 219), (371, 229), (330, 180))),
    ("east-housing", "intact", 44, ((722, 32), (821, 18), (950, 69), (954, 172), (905, 239), (776, 233), (728, 182))),
    ("west-archive", "intact", 42, ((12, 270), (62, 241), (168, 247), (220, 275), (205, 371), (172, 428), (39, 438), (11, 405))),
    ("raised-rail", "damaged", 20, ((240, 274), (333, 245), (460, 258), (484, 339), (475, 421), (409, 454), (292, 432), (214, 393))),
    ("crossroads", "intact", 36, ((500, 254), (609, 240), (701, 258), (719, 323), (708, 411), (625, 447), (499, 425), (493, 351))),
    ("east-blocks", "overgrown", 24, ((751, 258), (896, 252), (957, 289), (962, 474), (928, 542), (814, 543), (725, 470))),
    ("west-twins", "damaged", 5, ((47, 465), (176, 442), (231, 479), (222, 549), (229, 643), (167, 667), (45, 653), (8, 613), (24, 535))),
    ("south-terraces", "overgrown", 39, ((257, 451), (356, 463), (384, 523), (365, 601), (382, 646), (290, 666), (246, 631), (244, 525))),
    ("bridge-north", "collapsed", 14, ((397, 472), (487, 449), (561, 473), (611, 525), (610, 617), (622, 681), (612, 706), (589, 702), (583, 658), (421, 662), (388, 614))),
    ("great-library", "intact", 34, ((632, 566), (765, 553), (928, 550), (946, 601), (935, 659), (800, 666), (627, 659), (622, 606))),
    ("rail-hall", "intact", -14, ((46, 785), (97, 758), (212, 756), (231, 787), (224, 874), (200, 938), (219, 966), (172, 985), (59, 958), (9, 912), (17, 834))),
    ("leaning-towers", "tilted", -25, ((238, 769), (330, 748), (418, 765), (445, 813), (440, 906), (409, 979), (279, 1005), (235, 959), (241, 888), (232, 829))),
    ("south-split-west", "fractured", 1, ((467, 778), (522, 748), (549, 769), (541, 800), (554, 827), (537, 854), (550, 885), (540, 930), (568, 969), (506, 995), (453, 962), (455, 858))),
    ("bridge-south", "fractured", 8, ((579, 747), (591, 718), (615, 720), (627, 757), (699, 771), (714, 831), (699, 886), (715, 965), (652, 988), (586, 971), (563, 929), (572, 884), (560, 853), (575, 822), (563, 796))),
    ("south-east", "damaged", 10, ((727, 771), (805, 751), (928, 754), (963, 788), (975, 901), (955, 971), (915, 1009), (790, 998), (729, 966), (724, 892), (743, 832))),
    ("western-splinter", "fragment", -6, ((18, 681), (45, 661), (65, 673), (61, 695), (27, 705))),
    ("river-splinter", "fragment", 54, ((375, 671), (397, 661), (416, 676), (411, 699), (387, 691))),
    ("eastern-splinter", "fragment", 66, ((962, 555), (976, 543), (983, 568), (971, 600), (958, 581))),
    ("north-splinter", "fragment", -7, ((645, 239), (668, 226), (697, 235), (699, 247), (676, 252))),
)

DROP = AIR | {
    "barrier", "water", "bubble_column", "kelp", "kelp_plant", "seagrass", "tall_seagrass",
    "lily_pad", "sea_pickle", "redstone_wire", "structure_block", "jigsaw",
}
REPLACE = {
    "bedrock": "tuff", "reinforced_deepslate": "deepslate_bricks",
    "sand": "sandstone", "red_sand": "red_sandstone", "gravel": "cobbled_deepslate",
    "suspicious_sand": "sandstone", "suspicious_gravel": "cobbled_deepslate",
    "lava": "obsidian", "end_portal": "blackstone", "end_portal_frame": "chiseled_stone_bricks",
    "end_gateway": "blackstone", "nether_portal": "air", "command_block": "chiseled_stone_bricks",
    "chain_command_block": "chiseled_stone_bricks", "repeating_command_block": "chiseled_stone_bricks",
    "spawner": "iron_bars", "hopper": "polished_deepslate", "tnt": "red_terracotta",
    "daylight_detector": "smooth_stone_slab", "observer": "chiseled_stone_bricks",
    "sculk_sensor": "sculk", "calibrated_sculk_sensor": "sculk", "sculk_shrieker": "sculk",
    "piston": "stone_bricks", "sticky_piston": "mossy_stone_bricks", "piston_head": "stone_bricks",
    "fire": "air", "soul_fire": "air", "powder_snow": "snow_block",
    "dragon_egg": "obsidian", "anvil": "polished_blackstone_wall",
    "chipped_anvil": "polished_blackstone_wall", "damaged_anvil": "polished_blackstone_wall",
    "concrete_powder": "concrete",
}


class Reader:
    """Read the structure envelope and preserve block-entity payloads as binary NBT."""

    def __init__(self, raw):
        self.raw = raw
        self.offset = 0

    def take(self, size):
        if size < 0 or self.offset + size > len(self.raw):
            raise ValueError("truncated or invalid NBT length")
        start = self.offset
        self.offset += size
        return self.raw[start:self.offset]

    def integer(self):
        return struct.unpack(">i", self.take(4))[0]

    def string(self):
        size = struct.unpack(">H", self.take(2))[0]
        # DataInput uses modified UTF-8. Payload strings are kept byte-for-byte.
        return self.take(size)

    def header(self):
        kind = self.take(1)[0]
        return kind, self.string() if kind else b""

    def value(self, kind):
        if kind in NUMERIC and kind:
            return self.take(NUMERIC[kind])
        if kind in (7, 11, 12):
            self.take(self.integer() * {7: 1, 11: 4, 12: 8}[kind])
        elif kind == 8:
            return self.string()
        elif kind == 9:
            member = self.take(1)[0]
            count = self.integer()
            if count < 0 or (not member and count):
                raise ValueError("invalid NBT list")
            if member in NUMERIC:
                self.take(count * NUMERIC[member])
            else:
                for _ in range(count):
                    self.value(member)
        elif kind == 10:
            return self.compound()
        else:
            raise ValueError(f"unknown tag type {kind}")

    def compound(self):
        result = {}
        while True:
            kind, name = self.header()
            if not kind:
                return result
            result[name] = self.value(kind)

    def expect(self, kind, name):
        if self.header() != (kind, name):
            raise ValueError(f"expected NBT tag {name!r}")


class Template:
    def __init__(self, data):
        self.reader = reader = Reader(gzip.decompress(data))
        reader.expect(10, b"")
        reader.expect(3, b"DataVersion")
        self.version = reader.integer()
        reader.expect(9, b"size")
        if reader.take(5) != b"\x03\0\0\0\x03":
            raise ValueError("invalid size list")
        self.size = struct.unpack(">iii", reader.take(12))
        reader.expect(9, b"palette")
        if reader.take(1) != b"\x0a":
            raise ValueError("invalid palette")
        self.palette = []
        self.names = []
        for _ in range(reader.integer()):
            start = reader.offset
            state = reader.compound()
            self.palette.append(reader.raw[start:reader.offset])
            self.names.append(state[b"Name"].decode())
        reader.expect(9, b"blocks")
        if reader.take(1) != b"\x0a":
            raise ValueError("invalid block list")
        self.count = reader.integer()
        if min(self.size) <= 0 or not 0 < self.count <= self.size[0] * self.size[1] * self.size[2]:
            raise ValueError("invalid dimensions or block count")

    def blocks(self):
        reader = self.reader
        remaining = self.count
        unpack_position = struct.Struct(f">iii{len(STATE)}xi").unpack_from
        while remaining:
            run = PLAIN_RUN.match(reader.raw, reader.offset)
            if run:
                # Fixed-size, unadorned entries are by far the most common.
                for start in range(reader.offset + len(POSITION), run.end(), BLOCK_BYTES):
                    yield (*unpack_position(reader.raw, start), None, None)
                    remaining -= 1
                reader.offset = run.end()
                if remaining < 0:
                    raise ValueError("incorrect block list count")
                continue
            match = BLOCK.match(reader.raw, reader.offset)
            if not match:
                raise ValueError(f"invalid block at uncompressed offset {reader.offset}")
            reader.offset = match.end()
            reader.expect(10, b"nbt")
            start = reader.offset
            block_entity = reader.compound()
            payload = reader.raw[start:reader.offset]
            if reader.take(1) != b"\0":
                raise ValueError("invalid block terminator")
            yield (*unpack_position(reader.raw, match.start(1)), payload, block_entity)
            remaining -= 1
        reader.expect(9, b"entities")
        if reader.take(1) != b"\x0a":
            raise ValueError("invalid entity list")
        self.entities = reader.integer()
        if self.entities < 0:
            raise ValueError("invalid entity count")
        for _ in range(self.entities):
            reader.compound()
        if reader.take(1) != b"\0" or reader.offset != len(reader.raw):
            raise ValueError("invalid structure terminator")


def archives(source):
    for number in range(1, 12):
        name = f"MOSSLORN_NBT_PART_{number:02}.zip"
        matches = sorted(source.rglob(name))
        if len(matches) != 1:
            raise ValueError(f"expected one copy of {name}, found {len(matches)}")
        yield matches[0]


def source_templates(source):
    seen = set()
    for path in archives(source):
        with zipfile.ZipFile(path) as archive:
            for entry in archive.infolist():
                if entry.is_dir():
                    continue
                match = CHUNK_NAME.fullmatch(entry.filename)
                if not match:
                    raise ValueError(f"unexpected ZIP member {entry.filename}")
                rx, rz, cx, cz = map(int, match.groups())
                if (rx, rz) != (cx // 32, cz // 32) or (cx, cz) in seen:
                    raise ValueError(f"invalid or duplicate chunk {entry.filename}")
                seen.add((cx, cz))
                yield path.name, cx, cz, archive.read(entry)


def png(path, width, height, pixels):
    def section(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    stride = width * 3
    scanlines = b"".join(b"\0" + pixels[i:i + stride] for i in range(0, len(pixels), stride))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + section(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
                     + section(b"IDAT", zlib.compress(scanlines)) + section(b"IEND", b""))


def map_color(name):
    if any(word in name for word in ("leaves", "moss", "grass", "azalea", "vines")):
        return 76, 112, 64
    if any(word in name for word in ("water", "kelp", "seagrass")):
        return 47, 95, 131
    if any(word in name for word in ("quartz", "white_", "calcite", "diorite")):
        return 190, 182, 161
    if any(word in name for word in ("black_", "deepslate", "basalt")):
        return 74, 72, 80
    if any(word in name for word in ("masonry", "bricks", "copper", "terracotta")):
        return 148, 117, 99
    if any(word in name for word in ("log", "wood", "planks")):
        return 126, 98, 63
    if "glass" in name:
        return 106, 161, 168
    return 125, 128, 111


def audit(source):
    WORK.mkdir(parents=True, exist_ok=True)
    size = 1024
    heights = [0] * (size * size)
    colors = bytearray(size * size * 3)
    summary = {"archives": {}, "chunks": {}}
    palette_names = Counter()
    entity_types = Counter()
    for archive, cx, cz, raw in source_templates(source):
        template = Template(raw)
        width, height, depth = template.size
        if width != 16 or depth != 16 or template.version != SOURCE_VERSION:
            raise ValueError(f"unexpected format/size at {cx},{cz}")
        seen = bytearray(256 * height)
        top = [0] * 256
        surface_states = [0] * 256
        counts = [0] * len(template.palette)
        features = Counter()
        block_entities = Counter()
        names = [n.removeprefix("minecraft:") for n in template.names]
        visible = [n not in AIR and n != "bedrock" for n in names]
        landmark = [any(word in n for word in ("rail", "bookshelf", "bell", "stained_glass")) for n in names]
        for x, y, z, state, payload, entity in template.blocks():
            if not (0 <= y < height and 0 <= x < 16 and 0 <= z < 16 and 0 <= state < len(counts)):
                raise ValueError(f"out of bounds record at {cx},{cz}: {(x, y, z, state)}")
            col = z * 16 + x
            pos = y * 256 + col
            if seen[pos]:
                raise ValueError(f"duplicate block at {cx},{cz}: {(x, y, z)}")
            seen[pos] = 1
            counts[state] += 1
            if y >= top[col] and visible[state]:
                top[col], surface_states[col] = y, state
            if payload is not None:
                block_entities[entity.get(b"id", b"(missing id)").decode()] += 1
            if y >= 116 and landmark[state]:
                features[names[state]] += 1
        for state, count in enumerate(counts):
            palette_names[template.names[state]] += count
        entity_types.update(block_entities)
        for i, y in enumerate(top):
            dest = (cz * 16 + 512 + i // 16) * size + (cx * 16 + 512 + i % 16)
            heights[dest] = y
            colors[dest * 3:dest * 3 + 3] = bytes(map_color(names[surface_states[i]]))
        summary["archives"][archive] = summary["archives"].get(archive, 0) + 1
        summary["chunks"][f"{cx},{cz}"] = {
            "height": height, "blocks": template.count, "palette_states": len(counts),
            "block_entities": dict(block_entities), "entities": template.entities, "features": dict(features),
        }
        n = len(summary["chunks"])
        if n % 250 == 0:
            print(f"Audited {n} source templates", flush=True)
    summary["palette"] = dict(palette_names.most_common())
    summary["block_entities"] = dict(entity_types.most_common())
    for i, y in enumerate(heights):
        if not y:
            colors[i * 3:i * 3 + 3] = b"\x16\x18\x21"
            continue
        west = heights[i - 1] if i % size else y
        north = heights[i - size] if i >= size else y
        shade = max(-43, min(40, 3 * (y - (west + north) / 2))) + (y - SURFACE) * 0.32
        colors[i * 3:i * 3 + 3] = bytes(int(max(0, min(255, c + shade))) for c in colors[i * 3:i * 3 + 3])
    png(WORK / "source-map.png", size, size, colors)
    (WORK / "audit.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print(f"Validated {len(summary['chunks'])} source structures across {len(summary['archives'])} ZIPs.", flush=True)


def tag_string(value):
    data = value.encode()
    return struct.pack(">H", len(data)) + data


def state_tag(name, properties=None):
    data = b"\x08" + tag_string("Name") + tag_string("minecraft:" + name)
    if properties:
        data += b"\x0a" + tag_string("Properties")
        data += b"".join(b"\x08" + tag_string(key) + tag_string(value) for key, value in properties.items())
        data += b"\0"
    return data + b"\0"


def noise(x, z):
    return ((x * 374761393 + z * 668265263) ^ (x * 192013 + z * 1759331) >> 3) & 65535


def edge_distance(x, z, polygon):
    inside = False
    distance = math.inf
    for (ax, az), (bx, bz) in zip(polygon, polygon[1:] + polygon[:1]):
        dx, dz = bx - ax, bz - az
        if (az > z) != (bz > z) and x < ax + (z - az) * dx / dz:
            inside = not inside
        t = max(0, min(1, ((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz)))
        distance = min(distance, math.hypot(x - ax - t * dx, z - az - t * dz))
    return distance if inside else -distance


def clipped_columns():
    columns = {}
    for index, (_, variant, ground, polygon) in enumerate(DISTRICTS):
        xs, zs = zip(*polygon)
        for z in range(min(zs), max(zs) + 1):
            for x in range(min(xs), max(xs) + 1):
                edge = edge_distance(x + .5, z + .5, polygon)
                ridge = 1 + noise(x // 3, z // 3) % 5
                if edge < ridge:
                    continue
                # Thin, jagged margins; increasing depth opens real underground floors.
                depth = min(44, ground + 55, 4 + int(edge * .71) + noise(x // 2, z // 2) % 5)
                if variant == "fragment":
                    depth = min(depth, 12)
                floor = SURFACE - depth
                pos = x, z
                if pos in columns:
                    raise ValueError(f"overlapping source district masks at {pos}")
                columns[pos] = index, floor, int(edge)
    return columns


def normalize(template):
    palette = []
    for raw, name in zip(template.palette, template.names):
        name = name.removeprefix("minecraft:")
        substitute = REPLACE.get(name, name)
        if name.endswith("_concrete_powder"):
            substitute = name.removesuffix("_powder")
        if name in DROP or substitute == "air":
            palette.append((name, None, False))
        elif substitute != name:
            palette.append((name, state_tag(substitute), False))
        else:
            # Dry cuts cannot feed flowing fluids. Leaf distance is intentional foliage.
            tag = raw.replace(b"\x00\x0bwaterlogged\x00\x04true", b"\x00\x0bwaterlogged\x00\x05false")
            if name.endswith("_leaves"):
                tag = tag.replace(b"\x00\x0apersistent\x00\x05false", b"\x00\x0apersistent\x00\x04true")
            if name.endswith("campfire"):
                tag = tag.replace(b"\x00\x03lit\x00\x04true", b"\x00\x03lit\x00\x05false")
            palette.append((name, tag, True))
    return palette


def crown(x, z, index, alternate):
    _, variant, ground, _ = DISTRICTS[index]
    ceiling = SURFACE + 196 - ground
    ridge = noise(x // 5, z // 5) % 8
    # Cut out a wedge across the upper rail-side facade and the east tower crown.
    if index == 5 and 357 <= x <= 455 and 355 <= z <= 428:
        ceiling = min(ceiling, 206 + (x - 357) // 2 + abs(z - 392) // 2 + ridge + (15 if alternate else 0))
    elif index == 8 and x < 125 and z > 578:
        ceiling = min(ceiling, 171 + (x - 8) // 3 + abs(z - 610) // 2 + ridge + (12 if alternate else 0))
    elif index == 16 and 754 <= x <= 848 and z <= 865:
        ceiling = min(ceiling, 227 + abs(z - 810) // 2 + (x - 754) // 4 + ridge + (14 if alternate else 0))
    elif variant == "collapsed" and 403 <= x <= 591 and z > 552:
        # Preserve floors towards the western half and shear the eastern roof
        # into a sloped failure plane across both sides of the courtyard.
        ceiling = min(ceiling, 151 + abs(x - 560) * 2 // 5 + abs(z - 593) // 3 + ridge)
    return ceiling


def save_template(path, blocks):
    low = min(pos[1] for pos in blocks)
    high = max(pos[1] for pos in blocks)
    palette = {}
    body = bytearray()
    for (x, y, z), (tag, payload) in sorted(blocks.items(), key=lambda block: (block[0][1], block[0][2], block[0][0])):
        state = palette.setdefault(tag, len(palette))
        body += POSITION + struct.pack(">iii", x, y - low, z) + STATE + struct.pack(">i", state)
        if payload:
            body += b"\x0a\x00\x03nbt" + payload
        body += b"\0"
    header = b"\x0a\0\0\x03" + tag_string("DataVersion") + struct.pack(">i", SOURCE_VERSION)
    header += b"\x09" + tag_string("size") + b"\x03" + struct.pack(">iiii", 3, 16, high - low + 1, 16)
    header += b"\x09" + tag_string("palette") + b"\x0a" + struct.pack(">i", len(palette)) + b"".join(palette)
    header += b"\x09" + tag_string("blocks") + b"\x0a" + struct.pack(">i", len(blocks))
    footer = b"\x09" + tag_string("entities") + b"\x0a\0\0\0\0\0"
    path.write_bytes(gzip.compress(header + body + footer, compresslevel=6, mtime=0))
    return low - SURFACE, high - SURFACE


def bake(source):
    staging = WORK / "prepared"
    staging.mkdir(parents=True, exist_ok=True)
    columns = clipped_columns()
    tiles = []
    total = Counter()
    retained = Counter()
    sanitized = Counter()
    loot_tables = Counter()
    used_sources = set()
    rubble = state_tag("cobbled_deepslate_slab", {"type": "bottom", "waterlogged": "false"})
    moss_bricks = state_tag("mossy_stone_bricks")
    roots = state_tag("hanging_roots", {"waterlogged": "false"})

    with ExitStack() as stack:
        entries = {}
        for path in archives(source):
            archive = stack.enter_context(zipfile.ZipFile(path))
            for entry in archive.infolist():
                match = CHUNK_NAME.fullmatch(entry.filename)
                if match:
                    cx, cz = map(int, match.groups()[2:])
                    entries[cx + 32, cz + 32] = archive, entry

        for row in range(64):
            # Tilt translates only X. Bake a whole source row together, then serialize
            # and release it. The runtime receives the final chunk-sized slices.
            output = {}
            for col in range(64):
                mask = [columns.get((col * 16 + x, row * 16 + z)) for z in range(16) for x in range(16)]
                if not any(mask):
                    continue
                archive, entry = entries[col, row]
                template = Template(archive.read(entry))
                palette = normalize(template)
                used_sources.add((col, row))
                primary_caps = [0] * 256
                alt_caps = [0] * 256
                has_alt = set()
                for i, shape in enumerate(mask):
                    if shape is not None:
                        x, z = col * 16 + i % 16, row * 16 + i // 16
                        index, _, _ = shape
                        primary_caps[i] = crown(x, z, index, False)
                        alt_caps[i] = crown(x, z, index, True)
                        if primary_caps[i] != alt_caps[i]:
                            has_alt.add(index)
                for lx, y, lz, state, payload, entity in template.blocks():
                    i = lz * 16 + lx
                    shape = mask[i]
                    if shape is None or y < shape[1] or y > alt_caps[i]:
                        continue
                    index, floor, edge = shape
                    x, z = col * 16 + lx, row * 16 + lz
                    name, tag, preserves_entity = palette[state]
                    if payload and not preserves_entity:
                        sanitized[entity.get(b"id", b"(missing id)").decode()] += 1
                        payload = None
                    if tag is None:
                        continue
                    # Supported terraced shear: every horizontal floor moves as
                    # a unit, and the podium/interior up to Y=151 stays aligned.
                    if index == 13 and 244 <= x < 342 and 773 <= z < 851:
                        x += max(0, (y - 151) // 12)
                    mode = DISTRICTS[index][1]
                    if mode == "overgrown" and name == "stone_bricks" and y >= 125 and noise(x // 3 + y // 4, z // 3) % 5 == 0:
                        tag = moss_bricks
                    if payload and y <= primary_caps[i]:
                        retained[entity.get(b"id", b"(missing id)").decode()] += 1
                        if b"LootTable" in entity:
                            loot_tables[entity[b"LootTable"].decode()] += 1
                    key = (x // 16, index, 0)
                    coord = (x % 16, y, lz)
                    if y <= primary_caps[i]:
                        output.setdefault(key, {})[coord] = tag, payload
                    if index in has_alt:
                        output.setdefault((x // 16, index, 1), {})[coord] = tag, payload
                    if y == floor and name in {"stone", "tuff", "andesite", "deepslate", "bedrock"} and 6 <= edge <= 30:
                        if noise(x, z) % 43 == 0 and DISTRICTS[index][2] + floor - SURFACE > -55:
                            output[key].setdefault((x % 16, y - 1, lz), (roots, None))
                            if index in has_alt:
                                output[x // 16, index, 1].setdefault((x % 16, y - 1, lz), (roots, None))
                for i, shape in enumerate(mask):
                    if shape is None:
                        continue
                    index, _, edge = shape
                    x, z = col * 16 + i % 16, row * 16 + i // 16
                    if index == 10 and 454 <= x <= 586 and 548 <= z <= 650 and edge > 5:
                        blocks = output.get((col, index, 0), {})
                        # Reuse the ruin's masonry on solid ground, without
                        # filling indoor rooms or creating falling blocks.
                        for y in range(142, 124, -1):
                            support = blocks.get((i % 16, y, i // 16))
                            if support is not None:
                                if support[1] is None and any(n in support[0] for n in (b":stone", b":andesite", b":moss_block", b":tuff")):
                                    if noise(x // 2, z // 2) % 8 == 0:
                                        blocks.setdefault((i % 16, y + 1, i // 16), (rubble, None))
                                break
            for (col, index, alternate), blocks in sorted(output.items()):
                if not blocks:
                    continue
                district = DISTRICTS[index][0]
                name = f"{district}_{col - 32}_{row - 32}" + ("_alt" if alternate else "")
                low, high = save_template(staging / f"{name}.nbt", blocks)
                tiles.append(dict(x=col - 32, z=row - 32, district=index, asset=name, low=low, high=high, alternate=bool(alternate)))
                total["templates"] += 1
                total["alternate_templates"] += alternate
                total["blocks"] += len(blocks)
            if row % 8 == 7:
                print(f"Baked through source row {row}, {len(tiles)} output modules", flush=True)
    manifest = {
        "districts": [{"name": name, "variant": variant, "y": ground} for name, variant, ground, _ in DISTRICTS],
        "modules": tiles,
    }
    (WORK / "layout.json").write_text(json.dumps(manifest, separators=(",", ":")) + "\n", encoding="utf-8")
    total["source_templates"] = len(used_sources)
    report = dict(counts=total, retained_entities=retained, sanitized_entities=sanitized, loot_tables=loot_tables)
    (WORK / "bake-report.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path, help="Project directory or supplied MAP/Trung tam folder")
    parser.add_argument("--bake", action="store_true", help="Bake the curated districts after auditing")
    args = parser.parse_args()
    (bake if args.bake else audit)(args.source)
