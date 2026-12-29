package com.bich.shenron.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.shaders.Program;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.io.InputStream;
import java.util.Set;

@Mixin(Program.class)
abstract class VerticalSeamShaderMixin {
    @Unique private static final Set<String> shenron$terrain = Set.of("rendertype_solid", "rendertype_cutout",
            "rendertype_cutout_mipped", "rendertype_translucent", "rendertype_tripwire");

    @ModifyExpressionValue(method = "compileShaderInternal", at = @At(value = "INVOKE",
            target = "Lorg/apache/commons/io/IOUtils;toString(Ljava/io/InputStream;Ljava/nio/charset/Charset;)Ljava/lang/String;", remap = false))
    private static String shenron$horizontalClip(String source, Program.Type type, String name,
                                                InputStream stream, String pack, GlslPreprocessor preprocessor) {
        if (type != Program.Type.VERTEX || !"vanilla".equals(pack) || source == null
                || !shenron$terrain.contains(name.startsWith("minecraft:") ? name.substring(10) : name)
                || !source.contains("vec3 pos = Position + ChunkOffset;") || !source.contains("void main() {")) {
            return source;
        }
        return source.replace("void main() {", "uniform vec2 ShenronVerticalClip;\n\nvoid main() {")
                .replace("vec3 pos = Position + ChunkOffset;", "vec3 pos = Position + ChunkOffset;\n"
                        + "    float seamDistance = ShenronVerticalClip.x * (pos.y - ShenronVerticalClip.y);\n"
                        + "    gl_ClipDistance[0] = abs(seamDistance) < 0.0001\n"
                        + "        ? -ShenronVerticalClip.x * Normal.y * 0.0001 : seamDistance;");
    }
}
