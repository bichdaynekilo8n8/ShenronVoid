"""Create an opt-in Unknown Realm variant of a locally installed Iris pack."""

import argparse
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile


SUPPORTED = {
    "ComplementaryReimagined_r5.9.zip",
    "ComplementaryUnbound_r5.8.1.zip",
    "BSL_v10.1.5.zip",
}
DIMENSION_LINE = "dimension.shenron_realm = shenronvoid:the_unknown_realm"
SHADERS = "shaders/"
END = SHADERS + "world1/"
REALM = SHADERS + "shenron_realm/"

VERTEX = """#version 120
varying vec4 shenronColor;
varying vec2 shenronUv;

void main() {
    gl_Position = ftransform();
    shenronColor = gl_Color;
    shenronUv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).st;
}
"""
BASIC = """#version 120
/* DRAWBUFFERS:0 */
varying vec4 shenronColor;

void main() {
    gl_FragData[0] = shenronColor;
}
"""
TEXTURED = """#version 120
/* DRAWBUFFERS:0 */
uniform sampler2D gtexture;
varying vec4 shenronColor;
varying vec2 shenronUv;

void main() {
    gl_FragData[0] = texture2D(gtexture, shenronUv) * shenronColor;
}
"""


def replace_once(text: str, old: str, new: str) -> str:
    if text.count(old) != 1:
        raise ValueError("Unexpected deferred shader source for this pack version")
    return text.replace(old, new, 1)


def adapt_deferred(source: str, is_bsl: bool) -> str:
    if is_bsl:
        source = replace_once(source, "color.rgb = GetEndSkyColor(viewPos.xyz);",
                              "// Keep the sky already drawn into colortex0.")
        source = replace_once(source, "color.rgb += endCol.rgb * 0.04 * VoL * LIGHT_SHAFT_STRENGTH;",
                              "// The realm supplies its own horizon lighting.")
        return source
    source = replace_once(source, "color.rgb = endSkyColor;",
                          "// Keep the sky already drawn into colortex0.")
    return replace_once(source, "color.rgb += GetEnderStars(viewPos.xyz, VdotU);",
                        "// Stars are part of the Shenron sky mesh.")


def adapt_composite(source: str, is_bsl: bool) -> str:
    if is_bsl:
        return replace_once(source, "vec3 vl = GetLightShafts(viewPos.xyz, linZ0, linZ1, hand, blueNoise, translucent);",
                            "vec3 vl = vec3(0.0);")
    return replace_once(source,
                        "volumetricEffect = GetVolumetricLight(vlFactorM, translucentMult, lViewPos, lViewPos1, nViewPos, VdotL, VdotU, z0, z1, z1lod, dither);",
                        "volumetricEffect = vec4(0.0);")


def build_pack(source: Path, output_dir: Path) -> Path:
    if source.name not in SUPPORTED:
        raise ValueError(f"Unsupported pack. Expected one of {', '.join(sorted(SUPPORTED))}")

    output = output_dir / f"{source.stem}+ShenronVoid.zip"
    mapping = SHADERS + "dimension.properties"
    with ZipFile(source) as old:
        members = set(old.namelist())
        is_bsl = source.name.startswith("BSL")
        composite = "composite" if is_bsl else "composite1"
        required = {mapping, END + "gbuffers_terrain.fsh", END + "deferred1.fsh",
                    END + composite + ".fsh", SHADERS + "program/deferred1.glsl",
                    SHADERS + f"program/{composite}.glsl"}
        if not required <= members or any(name.startswith(REALM) for name in members):
            raise ValueError("Unexpected shader pack layout")

        dimensions = old.read(mapping).decode("utf-8")
        programs = {
            "deferred1": adapt_deferred(old.read(SHADERS + "program/deferred1.glsl").decode("utf-8"), is_bsl),
            composite: adapt_composite(old.read(SHADERS + f"program/{composite}.glsl").decode("utf-8"), is_bsl),
        }
        if is_bsl:
            terrain = old.read(SHADERS + "program/gbuffers_terrain.glsl").decode("utf-8")
            terrain = replace_once(terrain, "vec3 shadow = vec3(0.0);",
                                   "vec3 shenronAmbient = albedo.rgb * vec3(0.12, 0.13, 0.19) * vanillaDiffuse;\n"
                                   "        vec3 shadow = vec3(0.0);")
            end_of_lighting = "vanillaDiffuse, parallaxShadow, emission, subsurface, basicSubsurface);"
            programs["gbuffers_terrain"] = replace_once(
                terrain, end_of_lighting, end_of_lighting + "\n        albedo.rgb += shenronAmbient;",
            )
        sky = {
            "gbuffers_skybasic.vsh": VERTEX,
            "gbuffers_skybasic.fsh": BASIC,
            "gbuffers_skytextured.vsh": VERTEX,
            "gbuffers_skytextured.fsh": TEXTURED,
        }

        # Use exclusive creation so an installed pack or an earlier export cannot be overwritten.
        output_dir.mkdir(parents=True, exist_ok=True)
        with ZipFile(output, "x", compression=ZIP_DEFLATED) as new:
            try:
                for member in old.infolist():
                    if member.filename != mapping:
                        new.writestr(member.filename, old.read(member))
                    if member.is_dir() or not member.filename.startswith(END):
                        continue
                    relative = member.filename[len(END):]
                    # These packs gate the End compute program by a world1-specific
                    # property. Iris does not apply that property to a custom dimension.
                    if relative in sky or relative == "shadowcomp.csh":
                        continue
                    data = old.read(member)
                    program = Path(relative).stem
                    if program in programs and relative.endswith((".vsh", ".fsh")):
                        data = replace_once(data.decode("utf-8"), f'"/program/{program}.glsl"',
                                            f'"/shenron_realm/{program}.glsl"')
                    new.writestr(REALM + relative, data)

                for name, code in programs.items():
                    new.writestr(REALM + name + ".glsl", code)
                new.writestr(mapping, dimensions.rstrip() + "\n" + DIMENSION_LINE + "\n")
                for name, program in sky.items():
                    new.writestr(REALM + name, program)
            except BaseException:
                new.close()
                output.unlink()
                raise
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pack", type=Path)
    parser.add_argument("--output", type=Path, required=True, help="Directory for the new shader pack")
    args = parser.parse_args()
    try:
        print(build_pack(args.pack, args.output))
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
