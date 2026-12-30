package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.InstancedRendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.FXCompositeMode;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.BeamParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import com.lowdragmc.photon.client.compat.iris.IrisFrameTarget;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;

/** Client-only. Keep pass state external to Photon's shared material definitions and batch keys. */
public final class PhotonRenderPolicy {
    private static final IdentityHashMap<FXRuntime, Integer> ACTIVE = new IdentityHashMap<>();
    private static int live;
    private static final IdentityHashMap<Object, Long> OWNERS = new IdentityHashMap<>();
    

    private PhotonRenderPolicy() {}

    static void install(RendererSetting renderer, IMaterial texture, boolean solid, boolean cull, BlendMode.Preset blend) {
        if (texture instanceof com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial map
                && (ShaderPackState.active() || !CinematicMaterials.enhancements()))
            map.getSoftParticles().setEnable(false);
        var slot = new MaterialSetting(texture).setDepthTest(true).setDepthMask(solid).setCull(cull);
        slot.setBlend(blend.create());
        renderer.setMaterials(List.of(slot));
        renderer.setLayer(RendererSetting.Layer.Translucent);
        // The 2.2.9 Iris bridge resolves its own live target before routing. Otherwise
        // inline draw sees the portal plane and translucent depth missing from the opaque snapshot.
        renderer.setCompositeMode(FXCompositeMode.VANILLA);
        if (renderer instanceof InstancedRendererSetting instanced) instanced.setUseGPUInstance(false);
    }

    static int liveParticles() { return live; }
    static int emitters() { return ACTIVE.size(); }

    static boolean room(int particles, boolean cue) {
        int reserve = cue ? 0 : 4;
        return ACTIVE.size() < ShenronVisualBudget.emitterLimit() - reserve
                && live + particles <= ShenronVisualBudget.liveParticles() - reserve;
    }

    // Each runtime in this pipeline owns one emitter. Never consume the level RNG.
    static void emit(FXRuntime runtime, net.minecraft.client.multiplayer.ClientLevel level,
                     long seed, int particles) {
        try {
            runtime.emit(new com.lowdragmc.photon.client.fx.IEffectExecutor() {
                private final net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(seed);
                @Override public net.minecraft.world.level.Level getLevel() { return level; }
                @Override public net.minecraft.util.RandomSource getRandomSource() { return random; }
            });
            runtime.objects.values().forEach(object -> OWNERS.put(object, Long.MIN_VALUE));
            ACTIVE.put(runtime, particles);
            live += particles;
        } catch (RuntimeException | LinkageError failure) {
            runtime.destroy(true);
            throw failure;
        }
    }

    static void destroy(FXRuntime runtime) {
        Integer count = ACTIVE.remove(runtime);
        if (count == null) return;
        live -= count;
        runtime.objects.values().forEach(OWNERS::remove);
        runtime.destroy(true);
    }

    static void clear() {
        List.copyOf(ACTIVE.keySet()).forEach(PhotonRenderPolicy::destroy);
        lastTarget = afterPack = null;
        targetGeneration = -1;
    }

    /** A secondary view can submit an existing same-world particle without advancing its timeline. */
    public static boolean bypassUpdate(FXObject object, VertexConsumer buffer, Camera camera, float partial) {
        if (!OWNERS.containsKey(object)) return false;
        if (ShaderPackState.shadowPass() || object.getLevel() != Minecraft.getInstance().level) return true;
        if (CinematicRenderPipeline.mainView()) {
            long frame = CinematicRenderPipeline.frameId();
            return OWNERS.put(object, frame) == frame;
        }
        if (UnknownGatewayRenderer.portalPass() && !object.getName().startsWith("Shenron Gateway")
                && buffer instanceof RenderPassPipeline pipeline) {
            pipeline.setupRenderingState(camera, partial);
            object.prepareRenderPass(pipeline);
        }
        return true;
    }

    private static IrisFrameTarget lastTarget, afterPack;
    private static int targetGeneration = -1;

    /** A pack may discard scene-colour writes even when a nonempty particle draw succeeded.
     * Let Photon composite our colour layer after that pack, still using its live depth texture.
     * Never reroute a shared batch, a recursive camera or mismatched render resolution. */
    public static IrisFrameTarget target(IrisFrameTarget target, Collection<? extends Collection<IParticle>> batches) {
        if (OWNERS.isEmpty() || !CinematicRenderPipeline.mainView() || target.depthTexture() <= 0
                || target.compositeMode() != IrisCompositeMode.PREMULTIPLIED_ACCUM) return target;
        var main = Minecraft.getInstance().getMainRenderTarget();
        if (target.width() != main.width || target.height() != main.height) return target;
        boolean own = false;
        for (var batch : batches) for (var particle : batch) {
            var emitter = particle instanceof TileParticle tile ? tile.getEmitter()
                    : particle instanceof BeamParticle beam ? beam.getEmitter()
                    : particle instanceof com.lowdragmc.photon.client.gameobject.particle.TrailParticle trail ? trail.getEmitter() : null;
            if (emitter == null || !OWNERS.containsKey(emitter)) return target;
            own = true;
        }
        if (!own) return target;
        if (targetGeneration != CinematicRenderPipeline.generation()) {
            targetGeneration = CinematicRenderPipeline.generation();
            lastTarget = null;
            ShenronMod.LOGGER.debug("Shenron Photon after-pack layer, program={} scene={} buffers={} depth={}",
                    target.programName(), target.primaryIsSceneColor(), target.drawBufferCount(), target.depthTexture());
        }
        if (target != lastTarget) {
            lastTarget = target;
            afterPack = new IrisFrameTarget(target.fboId(), target.attachmentTextures(), target.colortexIndices(),
                    target.attachmentIsAlt(), target.drawBuffers(), target.primaryAttachment(), target.primaryColortexIndex(),
                    target.primaryTexture(), target.internalFormat(), target.width(), target.height(), target.bufferWidth(),
                    target.bufferHeight(), target.depthTexture(), target.depthStencil(), target.depthBufferVersion(),
                    target.primaryIsSceneColor(), target.sceneColorTexture(), target.sceneDepthTexture(), target.isBeforeTranslucent(),
                    target.shaderKind(), target.shaderKey(), target.programName(), target.floatFormat(), target.accumulates(),
                    target.drawBufferCount(), IrisCompositeMode.AFTER_PACK);
        }
        return afterPack;
    }

}
