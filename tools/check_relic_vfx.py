"""Check Relic profile art, GeckoLib attachments, preview coverage and server timeline wiring."""
import argparse
import json
import re
from zipfile import ZipFile

from check_shared_vfx import ASSETS, RENDERER, png_dimensions, validate_obj
from pathlib import Path


FRACTURE = RENDERER.parents[1] / "world/fracture"
PROFILE_ASSETS = ("abyss", "ruin", "eternity", "silver", "convergence")
ENERGIES = ("ABYSSAL", "DESTRUCTION", "ETERNITY")


def read(path):
    return path.read_text(encoding="utf-8-sig")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Verify the release bundle as well")
    jar = parser.parse_args().jar
    item_geo = ASSETS / "geo/item/skyfracture_relic.geo.json"
    item_animation = ASSETS / "animations/item/skyfracture_relic.animation.json"
    bones = {
        bone["name"]: bone
        for bone in json.loads(read(item_geo))["minecraft:geometry"][0]["bones"]
    }
    clip = json.loads(read(item_animation))["animations"]["animation.skyfracture_relic.assembly"]
    assert clip["animation_length"] == 9.6 and not clip["loop"]
    assert set(clip["bones"]) <= set(bones)
    assert {"core", "inner_core", "seal_fragments"} <= set(bones)
    for i, energy in enumerate(ENERGIES, start=1):
        shard = f"shard_{i}"
        assert shard in clip["bones"]
        assert bones[f"{energy.lower()}_socket"]["parent"] == shard
        assert bones[f"{energy.lower()}_emblem"]["parent"] == shard

    textures = {
        ASSETS / f"textures/vfx/relic/{asset}_{layer}.png"
        for asset in PROFILE_ASSETS for layer in ("core", "flow", "trail", "burst")
    }
    textures.update(ASSETS.glob("textures/particle/relic/*.png"))
    textures.update(ASSETS / f"textures/item/skyfracture_relic{suffix}.png" for suffix in ("", "_glowing", "_seal"))
    assert len({png_dimensions(ASSETS / f"textures/item/skyfracture_relic{suffix}.png")
                for suffix in ("", "_glowing", "_seal")}) == 1
    assert all(min(png_dimensions(path)) >= 16 for path in textures)

    cores = [ASSETS / f"models/vfx/relic/{asset}_core.obj" for asset in PROFILE_ASSETS]
    faces = [validate_obj(path) for path in cores]
    assert len(set(faces[:3])) == 3, "The three sources must keep their authored core silhouettes"

    preview = read(RENDERER / "RelicPreview.java")
    shots = re.findall(r'new Shot\("([^"]+)"', preview)
    assert len(set(shots)) == len(shots) == 16
    assert {"formation", "pickup", "channel_cancel", "final_convergence"} <= set(shots)
    for energy in ENERGIES:
        for stage in ("target", "resonance", "awakening", "absorption"):
            assert f"{energy.lower()}_{stage}" in shots

    for file, clock, tick in (
        ("RelicEnergy.java", "ABSORPTION_TICKS", 240),
        ("RelicChannel.java", "DURATION", 200),
        ("GuardianScenes.java", "CONVERGENCE_TICKS", 140),
        ("GuardianAwakening.java", "DURATION", 168),
        ("FractureTimeline.java", "CLAIM", 440),
    ):
        assert re.search(rf"\b{clock}\s*=\s*{tick}\b", read(FRACTURE / file)), file

    audio = read(RENDERER / "RelicAudioController.java")
    sounds = json.loads(read(ASSETS / "sounds.json"))
    audio_paths = set()
    for event in set(re.findall(r'"(relic\.[a-z_]+(?:\.[a-z_]+)?)"', audio)):
        for sound in sounds[event]["sounds"]:
            namespace, path = sound["name"].split(":", 1)
            if namespace == "shenronvoid":
                audio_paths.add(ASSETS / f"sounds/{path}.ogg")
    assert audio_paths and all(path.exists() for path in audio_paths)

    if jar:
        with ZipFile(jar) as zip_file:
            entries = set(zip_file.namelist())
        for path in [*textures, *cores, *audio_paths, item_geo, item_animation]:
            assert f"assets/shenronvoid/{path.relative_to(ASSETS).as_posix()}" in entries, path
        for name in ("RelicEnergyRender", "RelicPreview", "SkyfractureRelicRenderer"):
            assert f"com/bich/shenron/client/renderer/{name}.class" in entries
        assert not any("RelicGallerySmoke" in name for name in entries)

    print(f"Relic VFX OK: {len(shots)} shots, {len(textures)} textures, {sum(faces)} OBJ faces, "
          f"{len(audio_paths)} sound files, 5 timeline constants")


if __name__ == "__main__":
    main()