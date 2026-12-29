"""Rebuild compact column envelopes from the final, data-fixed Mosslorn NBT export."""
import gzip
import json
from pathlib import Path
import re
import struct

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/data/shenronvoid/structure/mosslorn"
POS = re.compile(rb"\x09\x00\x03pos\x03\x00\x00\x00\x03")
data = bytearray()
layout = json.loads((ROOT / "layout.json").read_text())
for module in layout["modules"] + layout["gardenModules"]:
    raw = gzip.decompress((ROOT / (module["asset"] + ".nbt")).read_bytes())
    size = struct.unpack_from(">I", raw, raw.index(b"\x09\x00\x06blocks\x0a") + 10)[0]
    columns = bytearray([255, 0] * 256)
    count = 0
    for match in POS.finditer(raw):
        x, y, z = struct.unpack_from(">iii", raw, match.end())
        assert 0 <= x < 16 and 0 <= z < 16 and 0 <= y < 255
        i = 2 * (x + 16 * z)
        columns[i] = min(columns[i], y)
        columns[i + 1] = max(columns[i + 1], y)
        count += 1
    assert count == size and max(columns[1::2]) == module["high"] - module["low"], module
    data.extend(columns)
(ROOT / "columns.bin.gz").write_bytes(gzip.compress(data, mtime=0))
