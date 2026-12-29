package com.bich.shenron.mixin.client;

import com.bich.shenron.client.renderer.VerticalSeamRenderer;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class VerticalSeamLevelRendererMixin {
    @Shadow private ClientLevel level;
    @Shadow private ViewArea viewArea;
    @Shadow private SectionRenderDispatcher sectionRenderDispatcher;
    @Shadow @Final private RenderBuffers renderBuffers;
    @Shadow @Final private ObjectArrayList<RenderSection> visibleSections;
    @Unique private final VerticalSeamRenderer shenron$verticalSeam = new VerticalSeamRenderer();

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void shenron$releaseSeamSections(ClientLevel next, CallbackInfo callback) {
        shenron$verticalSeam.resetWorld();
    }

    @WrapMethod(method = "compileSections")
    private void shenron$compileVerticalSeam(Camera camera, Operation<Void> original) {
        shenron$verticalSeam.collect(level, (LevelRenderer) (Object) this, viewArea, camera, visibleSections);
        int vanillaSections = visibleSections.size();
        try {
            shenron$verticalSeam.enqueue(visibleSections, sectionRenderDispatcher);
            original.call(camera);
        } finally {
            if (visibleSections.size() > vanillaSections) visibleSections.size(vanillaSections);
        }
    }

    @Inject(method = "renderSectionLayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ShaderInstance;apply()V", shift = At.Shift.AFTER), require = 0)
    private void shenron$startVerticalLayer(RenderType type, double x, double y, double z,
                                          Matrix4f modelView, Matrix4f projection, CallbackInfo callback) {
        shenron$verticalSeam.startLayer(type, x, y, z);
    }

    @Inject(method = "renderSectionLayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ShaderInstance;clear()V"), require = 0)
    private void shenron$endVerticalLayer(RenderType type, double x, double y, double z,
                                         Matrix4f modelView, Matrix4f projection, CallbackInfo callback) {
        shenron$verticalSeam.endLayer(type, x, y, z);
    }

    @WrapMethod(method = "renderSectionLayer")
    private void shenron$restoreVerticalClip(RenderType type, double x, double y, double z,
                                             Matrix4f modelView, Matrix4f projection, Operation<Void> original) {
        try {
            original.call(type, x, y, z, modelView, projection);
        } finally {
            shenron$verticalSeam.finishLayer();
        }
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;checkPoseStack(Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            ordinal = 0), require = 0)
    private void shenron$drawVerticalObjects(DeltaTracker delta, boolean outline, Camera camera, GameRenderer gameRenderer,
                                             LightTexture light, Matrix4f view, Matrix4f projection, CallbackInfo callback) {
        var buffers = renderBuffers.bufferSource();
        shenron$verticalSeam.drawObjects(level, camera, delta, ((LevelRenderer) (Object) this).getFrustum(), buffers);
    }
}
