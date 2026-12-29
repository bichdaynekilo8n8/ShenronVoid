"""Build a private Minecraft 1.21.1 resource pack from the three reference archives."""

import argparse
import json
import re
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile


ROOT = "assets/shenronvoid/"
NUMBER = r"[-+]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][-+]?\d+)?[fFdD]?"
PART = re.compile(
    r'PartDefinition (\w+) = (\w+)\.addOrReplaceChild\(\s*"([^"]+)",\s*'
    r'(.*?),\s*PartPose\.(offsetAndRotation|offset)\(([^()]*)\)\s*\);', re.S
)
CALL = re.compile(r"\.(texOffs|mirror|addBox)\(((?:[^()]|\([^()]*\))*)\)")
CLIP = re.compile(r"public static final AnimationDefinition (\w+) = Builder\.withLength\(([^)]+)\)(.*?)\.build\(\);", re.S)
CHANNEL = re.compile(r'\.addAnimation\(\s*"([^"]+)",\s*new AnimationChannel\(\s*Targets\.(\w+),\s*new Keyframe\[\]\s*\{([^}]*)\}\s*\)\s*\)', re.S)
KEY = re.compile(
    rf"new Keyframe\(\s*({NUMBER}),\s*KeyframeAnimations\.(degreeVec|posVec|scaleVec)"
    r"\(([^()]*)\),\s*Interpolations\.(LINEAR|CATMULLROM)\s*\)"
)


def number(token):
    token = token.strip()
    if not re.fullmatch(NUMBER, token):
        raise ValueError(f"Unsupported number {token!r}")
    return float(token.rstrip("fFdD"))


def tokens(args):
    return [token.strip() for token in re.split(r",\s*(?![^()]*\))", args)]


def cubes(builder, inflation):
    result = []
    uv, mirror = (0, 0), False
    opening = "CubeListBuilder.create()"
    if not builder.startswith(opening):
        raise ValueError(f"Unsupported cube builder {builder}")
    calls = re.sub(r"\s+", "", builder[len(opening):])
    cursor = 0
    for call in CALL.finditer(calls):
        if call.start() != cursor:
            raise ValueError(f"Unsupported cube operation in {calls}")
        cursor = call.end()
        op, args = call.groups()
        if op == "texOffs":
            uv = tuple(map(int, tokens(args)))
        elif op == "mirror":
            if args not in ("", "true", "false"):
                raise ValueError(f"Invalid mirror argument {args}")
            mirror = args != "false"
        else:
            *box, deform = tokens(args)
            if deform == "deformation":
                delta = [inflation] * 3
            else:
                match = re.fullmatch(r"newCubeDeformation\((.*)\)", deform)
                if not match:
                    raise ValueError(f"Unsupported deformation {deform}")
                delta = list(map(number, tokens(match[1])))
                if len(delta) == 1:
                    delta *= 3
            if len(box) != 6 or len(delta) != 3:
                raise ValueError(f"Invalid cube {args}")
            result.append([*uv, mirror, *map(number, box), *delta])
    if cursor != len(calls):
        raise ValueError(f"Unsupported cube operation in {calls}")
    return result


def geometry(source, wither=False, armor=False):
    method = "public static LayerDefinition createLayer(" if wither else "public static LayerDefinition createBodyLayer("
    body = source.split(method, 1)[1].split("return LayerDefinition.create", 1)
    width, height = map(int, re.match(r"\(meshdefinition,\s*(\d+),\s*(\d+)\);", body[1]).groups())
    builders = {}
    if wither:
        for name, definition in re.findall(r"CubeListBuilder (\w+) = (CubeListBuilder\.create\(\)[^;]*);", body[0]):
            builders[name] = definition
        if not armor:
            for name, args in re.findall(r"(\w+)\.addBox\(([^()]*)\);", body[0]):
                builders[name] += ".addBox(" + args + ")"
    nodes = {"partdefinition": -1}
    parts = []
    for var, parent, name, builder, pose, values in PART.findall(body[0]):
        coords = list(map(number, tokens(values)))
        if len(coords) != (3 if pose == "offset" else 6):
            raise ValueError(f"Invalid pose for {name}")
        nodes[var] = len(parts)
        parts.append([nodes[parent], name, coords, cubes(builders.get(builder, builder), 0.5 if armor else 0)])
    if len(parts) != body[0].count(".addOrReplaceChild("):
        raise ValueError("Some model parts could not be imported")
    return {"size": [width, height], "parts": parts}


def animations(source, names):
    result = {}
    for name, length, body in CLIP.findall(source):
        channels = []
        for bone, target, channel in CHANNEL.findall(body):
            expected = {"ROTATION": "degreeVec", "POSITION": "posVec", "SCALE": "scaleVec"}[target]
            keys = []
            for tick, vector, values, curve in KEY.findall(channel):
                xyz = list(map(number, tokens(values)))
                if vector != expected or len(xyz) != 3:
                    raise ValueError(f"Invalid {target} keyframe in {name}/{bone}")
                keys.append([number(tick), curve, *xyz])
            if not keys or len(keys) != channel.count("new Keyframe("):
                raise ValueError(f"Some keyframes could not be imported in {name}/{bone}")
            channels.append([bone, target, keys])
        if len(channels) != body.count(".addAnimation("):
            raise ValueError(f"Some channels could not be imported in {name}")
        result[name] = [number(length), ".looping()" in body, channels]
    if result.keys() != set(names.split()):
        raise ValueError(f"Unexpected animation set: {list(result)}")
    return result


def entry(archive, suffix):
    matches = [name for name in archive.namelist() if name.endswith("/" + suffix) or name == suffix]
    if len(matches) != 1:
        raise ValueError(f"Expected one {suffix} in {archive.filename}, found {len(matches)}")
    return archive.read(matches[0])


def import_pack(warden, wither, dragon):
    files = {
        "pack.mcmeta": json.dumps({"pack": {"pack_format": 34, "description": "Shenron Void • Local Awakened Guardians"}}).encode(),
        "CREDITS.txt": (
            "Warden Reborn 2.0.1 — Jastkub (KubaIsOk).\n"
            "Wither: Reincarnated 1.1.0 — Alexander's Fun and Games.\n"
            "Beyond Bosses 1.2.0 — Caleb, MCreator.\n"
            "Private conversion of user-provided archives. Redistribution requires permission.\n"
        ).encode(),
    }
    for directory, filename in (
        ("geo/entity", "abyssal_warden.geo.json"),
        ("animations/entity", "abyssal_warden.animation.json"),
        ("textures/entity", "abyssal_warden.png"),
        ("textures/entity", "abyssal_warden_glowmask.png"),
    ):
        files[ROOT + directory + "/" + filename] = entry(warden, directory + "/" + filename)
    for archive, key, model_file, anim_file, names, textures in (
        (wither, "wither", "BetterWitherModel.java", "BetterWitherAnimations.java",
         "spawning idle constant charge barrage stunned death",
         ("wither.png", "wither_glow.png", "wither_armour.png", "wither_flash.png")),
        (dragon, "dragon", "ModelDragon.java", "DragonAnimation.java",
         "Spawn idel walk slide Groundbreath Godzillabreath Airbreath Tailswing Doublestomp Flyingbreath",
         ("image_14_1.png", "output-onlinepngtools_6.png", "tp.png")),
    ):
        source = entry(archive, model_file).decode("utf-8-sig")
        rig = geometry(source, archive is wither)
        rig["animations"] = animations(entry(archive, anim_file).decode("utf-8-sig"), names)
        bones = {part[1] for part in rig["parts"]}
        for _, _, channels in rig["animations"].values():
            missing = {bone for bone, _, _ in channels} - bones
            if missing:
                raise ValueError(f"Unknown {key} bones: {sorted(missing)}")
        if archive is wither:
            rig["armor"] = geometry(source, wither=True, armor=True)
        files[ROOT + f"guardians/{key}.json"] = json.dumps(rig, separators=(",", ":")).encode()
        for texture in textures:
            files[ROOT + f"textures/entity/guardians/{key}/{texture}"] = entry(archive, "textures/entities/" + texture)
    return files


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("warden", type=Path)
    parser.add_argument("wither", type=Path)
    parser.add_argument("dragon", type=Path)
    parser.add_argument("--output", type=Path, default=Path("run/resourcepacks/shenronvoid-awakened-guardians.zip"))
    args = parser.parse_args()
    with ZipFile(args.warden) as warden, ZipFile(args.wither) as wither, ZipFile(args.dragon) as dragon:
        files = import_pack(warden, wither, dragon)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(args.output, "w", ZIP_DEFLATED) as pack:
        for name, data in files.items():
            pack.writestr(name, data)
    print(args.output)


if __name__ == "__main__":
    main()
