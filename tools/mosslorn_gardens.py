"""Bake extra garden islands from natural blocks in the v4.0 map. Never import save/player data."""
import json
import math
from pathlib import Path
import struct
import sys
import zlib
import build_shattered_mosslorn as bake


class ChunkReader(bake.Reader):
    def value(self, kind):
        if kind == 9:
            element = self.take(1)[0]
            return [self.value(element) for _ in range(self.integer())]
        if kind == 12:
            count = self.integer()
            return struct.unpack(f">{count}Q", self.take(count * 8))
        return super().value(kind)


def natural_blocks(region, cx, cz):
    index = 4 * (cx + 32 * cz)
    start = int.from_bytes(region[index:index+3], "big") * 4096
    end = start + 4 + int.from_bytes(region[start:start+4], "big")
    assert start and region[start+4] == 2
    reader = ChunkReader(zlib.decompress(region[start+5:end]))
    reader.expect(10, b"")
    for section in reader.compound()[b"sections"]:
        bottom = int.from_bytes(section[b"Y"], signed=True) * 16
        if not 64 <= bottom <= 144:
            continue
        states = section[b"block_states"]
        palette = [p[b"Name"].decode().removeprefix("minecraft:") for p in states[b"palette"]]
        bits = max(4, (len(palette)-1).bit_length())
        per = 64 // bits
        for i in range(4096):
            state = 0 if len(palette) == 1 else states[b"data"][i//per] >> (i%per*bits) & ((1<<bits)-1)
            yield 16*cx+i%16, bottom+i//256, 16*cz+i//16%16, palette[state]


def garden(region, x0, z0, radius, name, district):
    # Sample the lush cave floor. Only static surface materials are reused.
    # Form a stone underside, keeping the original X/Z and local relief.
    result = []
    for cx in range(x0-radius, x0+radius):
        for cz in range(z0-radius, z0+radius):
            floor = {}
            for x, y, z, block in natural_blocks(region, cx, cz):
                if y <= 73 and block in {"moss_block", "clay", "mud", "stone", "dirt", "rooted_dirt", "mossy_cobblestone"}:
                    floor[x, z] = max(floor.get((x, z), (0, "")), (y, block))
            blocks = {}
            for x in range(cx*16, cx*16+16):
                for z in range(cz*16, cz*16+16):
                    u, v = x-x0*16, z-z0*16
                    noise = bake.noise(x, z)
                    edge = radius*15 - math.hypot(u, v) + 3*math.sin(v*.21) + 2*math.cos(u*.27)
                    if edge < 3:
                        continue
                    y, material = floor.get((x,z), (65, "moss_block"))
                    top = y - 65 + bake.SURFACE
                    bottom = bake.SURFACE - int(2 + edge*.39 + noise%4)
                    for h in range(bottom, top+1):
                        block = material if h == top else "stone" if h < top-2 else "rooted_dirt"
                        blocks[x%16, h, z%16] = bake.state_tag(block), None
                    if noise%9 == 0:
                        blocks[x%16, bottom-1, z%16] = bake.state_tag("hanging_roots"), None
                    if noise%5 == 0:
                        blocks[x%16, top+1, z%16] = bake.state_tag("moss_carpet"), None
            if blocks:
                asset = f"{name}_{cx}_{cz}"
                low, high = bake.save_template(root / (asset+".nbt"), blocks)
                result.append(dict(x=cx, z=cz, district=district, asset=asset, low=low, high=high, alternate=False))
    return result


if __name__ == "__main__":
    root = bake.ROOT / "src/main/resources/data/shenronvoid/structure/mosslorn"
    region = (Path(sys.argv[1]) / "region/r.0.0.mca").read_bytes()
    bake.SOURCE_VERSION = 3955  # only the whitelisted 1.21.1 states above
    path = root / "layout.json"
    layout = json.loads(path.read_text())
    layout.update(layout_version=10, gardens=[], gardenModules=[])
    for x, z, radius, name in [(5, 17, 3, "moss-court"), (11, 4, 3, "root-hollow"),
                                (20, 23, 4, "hanging-grove"), (25, 6, 4, "clay-terrace")]:
        layout["gardenModules"].extend(garden(region, x, z, radius, name, len(layout["districts"])+len(layout["gardens"])))
        layout["gardens"].append(dict(name=name, variant="overgrown", y=0))
    path.write_text(json.dumps(layout, separators=(",", ":"))+"\n", encoding="utf-8")
