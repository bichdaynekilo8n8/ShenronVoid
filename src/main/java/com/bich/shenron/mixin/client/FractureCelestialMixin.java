package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.CosmicSky;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class FractureCelestialMixin {
    @WrapOperation(method = "renderSky", at = {
            @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V", ordinal = 1),
            @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V", ordinal = 2)
    })
    private void shenronvoid$celestial(MeshData mesh, Operation<Void> vanilla, Matrix4f view, Matrix4f projection,
                                     float partial, Camera camera, boolean fog, Runnable setupFog) {
        if (CosmicSky.replacesCelestial(partial)) mesh.close();
        else vanilla.call(mesh);
    }

    @ModifyExpressionValue(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getSkyColor(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 shenronvoid$eclipseSky(Vec3 sky, Matrix4f view, Matrix4f projection, float partial) {
        return CosmicSky.skyColor(sky, partial);
    }
    @WrapOperation(method = "renderClouds", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;drawWithShader(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/ShaderInstance;)V"),
            require = 0)
    private void shenronvoid$cloudOpacity(VertexBuffer buffer, Matrix4f drawView, Matrix4f drawProjection,
                                         ShaderInstance shader, Operation<Void> vanilla, PoseStack pose,
                                         Matrix4f view, Matrix4f projection, float partial, double x, double y, double z) {
        float opacity = CosmicSky.cloudOpacity(partial);
        if (opacity < .08F) return;
        if (opacity > .995F) {
            vanilla.call(buffer, drawView, drawProjection, shader);
            return;
        }
        float[] rgba = RenderSystem.getShaderColor();
        float red = rgba[0], green = rgba[1], blue = rgba[2], alpha = rgba[3];
        RenderSystem.setShaderColor(red, green, blue, alpha * opacity);
        try {
            vanilla.call(buffer, drawView, drawProjection, shader);
        } finally {
            RenderSystem.setShaderColor(red, green, blue, alpha);
        }
    }

    @ModifyExpressionValue(method = "renderClouds", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;ticks:I", ordinal = 1), require = 0)
    private int shenronvoid$cloudMotion(int vanilla) {
        return CosmicSky.cloudClock(vanilla);
    }
}
