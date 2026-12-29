"""Check bundled shared VFX definitions, atlas layout, and reused VFX OBJ UVs."""

import json
import math
import re
import struct
from pathlib import Path
from zipfile import ZipFile
import argparse


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/shenronvoid"
RENDERER = ROOT / "src/main/java/com/bich/shenron/client/renderer"


def bounded_int(data, key, low, high):
    value = data[key]
    assert type(value) is int and low <= value <= high, (key, value)
    return value


def png_dimensions(path):
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR", path
    return struct.unpack(">II", data[16:24])


def validate_obj(path):
    vertices, coordinates, faces = 0, 0, 0
    for line in path.read_text(encoding="utf-8").splitlines():
        parts = line.split()
        if not parts:
            continue
        if parts[0] in ("v", "vt"):
            size = 3 if parts[0] == "v" else 2
            assert len(parts) > size and all(math.isfinite(float(value)) for value in parts[1:size + 1]), path
            vertices += parts[0] == "v"
            coordinates += parts[0] == "vt"
        if parts[0] == "f":
            faces += 1
            assert len(parts) >= 4, path
            for corner in parts[1:]:
                fields = corner.split("/")
                assert len(fields) >= 2 and fields[1], (path, corner)
                for index, limit in zip(map(int, fields[:2]), (vertices, coordinates)):
                    assert index != 0 and -limit <= index <= limit, (path, corner)
    assert vertices and coordinates and faces, path
    return faces


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Also verify packaged assets and client classes")
    args = parser.parse_args()
    api = (RENDERER / "SharedVfx.java").read_text(encoding="utf-8")
    kinds = set(re.search(r"enum Kind \{([^}]+)\}", api).group(1).lower().replace(",", " ").split())
    profiles = dict(re.findall(r'^        (\w+)\(0x\w+, 0x\w+, "(\w+)"', api, re.MULTILINE))
    profiles = {name.lower(): path for name, path in profiles.items()}
    definitions = sorted((ASSETS / "vfx/effects/shared").glob("*.json"))
    seen = set()
    art = (RENDERER / "SharedVfxArt.java").read_text(encoding="utf-8")
    textures = {ASSETS / f"textures/{path}.png" for path in re.findall(r'static final String \w+ = "([^"]+)";', art)}
    for path in definitions:
        data = json.loads(path.read_text(encoding="utf-8"))
        seen.add(data["primitive"])
        assert data["primitive"] in kinds and data["profile"] in profiles, path
        duration = bounded_int(data, "duration", 1, 12000)
        bounded_int(data, "fade_in", 0, duration)
        bounded_int(data, "fade_out", 0, duration)
        assert 0 < data["size"] <= 32 and type(data["portal"]) is bool, path
        if "span" in data:
            assert len(data["span"]) == 3 and sum(value ** 2 for value in data["span"]) <= 256 ** 2, path
        for layer in ("core", "flow", "trail"):
            textures.add(ASSETS / f'textures/vfx/relic/{profiles[data["profile"]]}_{layer}.png')
    assert seen == kinds, (seen, kinds)
    assert {p.stem.removeprefix("orb_") for p in definitions if p.stem.startswith("orb_")} | {"silver"} == profiles.keys()
    for texture in textures:
        assert all(png_dimensions(texture)), texture
    assert png_dimensions(ASSETS / "textures/vfx/shared/motion.png") == (512, 512)
    assert png_dimensions(ASSETS / "textures/vfx/inherited_slash/edge_flipbook.png") == (1024, 64)
    obj_files = list((ASSETS / "models/vfx").rglob("*.obj"))
    faces = sum(validate_obj(path) for path in obj_files)
    if args.jar:
        with ZipFile(args.jar) as jar:
            names = set(jar.namelist())
            for asset in list(textures) + definitions:
                assert f"assets/shenronvoid/{asset.relative_to(ASSETS).as_posix()}" in names, asset
            for class_file in RENDERER.glob("SharedVfx*.java"):
                assert f"com/bich/shenron/client/renderer/{class_file.stem}.class" in names, class_file
    print(f"{len(definitions)} presets, {len(textures)} textures, {len(obj_files)} OBJ files ({faces} faces)")


if __name__ == "__main__":
    main()
