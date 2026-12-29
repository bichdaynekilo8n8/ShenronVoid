"""Convert the supplied Sponge V2 arena into chunk-local NBT for the void generator."""

import argparse
import gzip
from pathlib import Path
import struct

from build_shattered_mosslorn import Reader, state_tag, tag_string


FLOOR_INFILL = {"dark_oak_planks", "dark_oak_log", "dark_oak_leaves"}
REMOVE_BLOCKS = FLOOR_INFILL | {
    "iron_bars", "barrel", "blast_furnace", "bookshelf", "crafting_table",
    "dark_oak_fence", "dark_oak_slab", "grindstone", "hay_block", "purple_banner",
    "purple_bed", "purple_carpet", "smithing_table", "soul_lantern", "wither_rose",
}
CORNER_MASONRY = {"deepslate_bricks", "cracked_deepslate_bricks", "deepslate_tiles"}
INNER_RUNES = {"amethyst_block", "crying_obsidian", "obsidian", "chiseled_polished_blackstone",
               "pearlescent_froglight", "sea_lantern"}

# One traced quarter of the four-point star, centered on the intersection of four core blocks.
STAR = ((0, 0), (14, 0), (10, 1.25), (7.2, 2.65), (5.15, 3.95),
        (3.9, 5.6), (2.65, 8.5), (1.17, 12.6), (0, 17.6))
SPIKE = ((3.0, 4.7), (6.65, 7.2), (5.1, 3.4))


def block_name(state):
    return state.removeprefix("minecraft:").split("[", 1)[0]


def inside(x, z, polygon):
    hit = False
    start_x, start_z = polygon[-1]
    for end_x, end_z in polygon:
        if (start_z > z) != (end_z > z):
            if x < start_x + (z - start_z) * (end_x - start_x) / (end_z - start_z):
                hit = not hit
        start_x, start_z = end_x, end_z
    return hit


def sigil(x, z):
    x, z = abs(x - 63.5), abs(z - 63.5)
    if x / 2.8 + z / 3.8 <= 1:
        return "pearlescent_froglight[axis=y]"
    if inside(x, z, SPIKE):
        return "amethyst_block"
    if not inside(x, z, STAR) or inside(x / .53, z / .51, STAR):
        return None
    return "pearlescent_froglight[axis=y]" if inside(x / .86, z / .88, STAR) else "amethyst_block"


def int_tag(name, value):
    return b"\x03" + tag_string(name) + struct.pack(">i", value)


def list_tag(name, elements):
    return b"\x09" + tag_string(name) + b"\x0a" + struct.pack(">i", len(elements)) + b"".join(elements)


def read_schematic(source):
    reader = Reader(gzip.decompress(source.read_bytes()))
    reader.expect(10, b"Schematic")
    tags = {}
    while (header := reader.header())[0]:
        kind, name = header
        if kind == 7:
            tags[name] = reader.take(reader.integer())
        elif kind == 9:
            member = reader.take(1)[0]
            tags[name] = [reader.value(member) for _ in range(reader.integer())]
        else:
            tags[name] = reader.value(kind)
    for name, value in ((b"Width", 128), (b"Height", 72), (b"Length", 128),
                        (b"Version", 2), (b"DataVersion", 3955)):
        if int.from_bytes(tags[name], "big") != value:
            raise ValueError(f"Unexpected {name!r}")
    if tags.get(b"BlockEntities") or tags.get(b"Entities"):
        raise ValueError("This converter requires an arena without authored entity payloads")
    return tags


def palette_indices(data, size):
    indices = []
    value = shift = 0
    for byte in data:
        value |= (byte & 127) << shift
        if byte & 128:
            shift += 7
            if shift > 28:
                raise ValueError("Corrupt palette index")
            continue
        indices.append(value)
        value = shift = 0
    if len(indices) != size or shift:
        raise ValueError("Invalid block data")
    return indices


def convert(source, output):
    tags = read_schematic(source)
    palette = {int.from_bytes(index, "big"): name.decode() for name, index in tags[b"Palette"].items()}
    encoded_states = []
    state_ids = {}
    chunks = {}
    removed = replaced = corners_removed = 0
    indices = palette_indices(tags[b"BlockData"], 128 * 72 * 128)

    def original(x, y, z):
        return block_name(palette[indices[(y * 128 + z) * 128 + x]])

    # Each alcove ends at world Y=9. Match its projecting roof against the intact upper rim at Y=12.
    alcoves = {(x, z) for x in range(26, 102) for z in range(26, 102)
               if abs(x - 63.5) >= 15 and abs(z - 63.5) >= 15
               and original(x, 14, z) in CORNER_MASONRY and original(x, 17, z) == "air"}

    for index, value in enumerate(indices):
        name = palette[value]
        y, column = divmod(index, 128 * 128)
        z, x = divmod(column, 128)
        if x in (63, 64) and z in (63, 64) and y in (5, 6, 7):
            expected = ("crying_obsidian", "lodestone", "crying_obsidian")[y - 5]
            if name != "minecraft:" + expected:
                raise ValueError("The decorative core has changed")
            name = "minecraft:bedrock" if y == 5 else "minecraft:air"
        block = block_name(name)
        if 6 <= y <= 14 and (x, z) in alcoves and block in CORNER_MASONRY:
            name = "minecraft:air"
            corners_removed += 1
        if block in REMOVE_BLOCKS:
            # The wooden furnishing pads and former planter centers must stay solid at floor height.
            if y == 5 and block in FLOOR_INFILL:
                name = "minecraft:deepslate_tiles"
                replaced += 1
            else:
                name = "minecraft:air"
                removed += 1
        if y == 5 and block != "bedrock" and (x - 63.5)**2 + (z - 63.5)**2 < 18**2:
            inlay = sigil(x, z)
            if inlay or block in INNER_RUNES:
                name = "minecraft:" + (inlay or "deepslate_tiles")
        if name != "minecraft:air":
            if name not in state_ids:
                block, _, properties = name.removeprefix("minecraft:").partition("[")
                properties = dict(pair.split("=", 1) for pair in properties.rstrip("]").split(",")) if properties else None
                state_ids[name] = len(encoded_states)
                encoded_states.append(state_tag(block, properties))
            packed_position = (y << 8) | ((z & 15) << 4) | (x & 15)
            chunks.setdefault(((x >> 4) - 4, (z >> 4) - 4), []).append((packed_position << 8) | state_ids[name])
    if len(encoded_states) > 256:
        raise ValueError("Invalid palette")
    modules = []
    for (cx, cz), blocks in sorted(chunks.items()):
        modules.append(int_tag("X", cx) + int_tag("Z", cz) + b"\x0b" + tag_string("Blocks")
                       + struct.pack(f">{len(blocks) + 1}i", len(blocks), *blocks) + b"\0")
    metadata = tags[b"Metadata"]
    attribution = b"".join(b"\x08" + tag_string(key.decode()) + tag_string(metadata[key].decode())
                           for key in (b"OriginalSource", b"OriginalListedAuthor", b"OriginalLicense"))
    raw = b"\x0a\0\0" + int_tag("DataVersion", 3955) + attribution
    raw += list_tag("Palette", encoded_states) + list_tag("Chunks", modules) + b"\0"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(gzip.compress(raw, mtime=0))
    print(f"{len(modules)} chunks, {sum(map(len, chunks.values()))} blocks, {len(encoded_states)} used states")
    print(f"Removed {removed} gate/furnishing blocks; infilled {replaced} combat floor blocks")
    print(f"Cleared {corners_removed} blocks from four corner alcoves")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    convert(args.source, args.output)
