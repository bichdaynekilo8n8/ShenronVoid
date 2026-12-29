package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;

/** Native buffered backend. The active level renderer owns the framebuffer and projection. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class VfxRenderBackend {
    private record Draw(VfxDefinition.Layer layer, Vec3 at, Vec3 end, double age, int color, long seed, boolean legacy,
                        SharedVfxRender.Frame shared) {}
    private static final ArrayList<Draw> DRAWS = new ArrayList<>();
    private static final SkillMeshes.Priority[] PRIORITIES = {
            SkillMeshes.Priority.CUE, SkillMeshes.Priority.BODY, SkillMeshes.Priority.DECORATION
    };
    private static final EnumMap<VfxMaterialRegistry, RenderType> LEGACY = new EnumMap<>(VfxMaterialRegistry.class);
    private static ByteBufferBuilder storage;
    private static int generation = -1;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        boolean solid = event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES;
        if (!solid && event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var context = CinematicRenderPipeline.context();
        var pass = CinematicRenderPipeline.pass();
        if (context.level() == null || (pass != RenderContext.Pass.MAIN && pass != RenderContext.Pass.PORTAL)) return;
        if (generation != context.generation()) {
            release();
            generation = context.generation();
        }
        if (pass == RenderContext.Pass.PORTAL && !context.target().depth()) return;

        boolean measure = pass == RenderContext.Pass.MAIN && VfxBenchmark.measuring();
        boolean preview = !solid && pass == RenderContext.Pass.MAIN && SharedVfxPreview.measuring();
        long started = measure || preview ? System.nanoTime() : 0;
        var eye = context.eye();
        var pose = event.getPoseStack();
        int drawn;
        int sharedDraws = 0, sharedQuads = 0;
        pose.pushPose();
        try {
            pose.translate(-eye.x, -eye.y, -eye.z);
            for (var priority : PRIORITIES) {
                int limit = ShenronVisualBudget.skillLimit(priority);
                if (DRAWS.size() >= limit) continue;
                for (var instance : VfxDirector.instances(context.level())) {
                    collect(instance, event, context, solid, priority, limit);
                    if (DRAWS.size() >= limit) break;
                }
            }
            if (!solid) DRAWS.sort(Comparator.comparingDouble((Draw draw) -> draw.at.lerp(draw.end, .5)
                    .distanceToSqr(eye)).reversed());
            if (!DRAWS.isEmpty() || !solid) {
                if (storage == null) storage = new ByteBufferBuilder(16384);
                var batch = MultiBufferSource.immediate(storage);
                for (var draw : DRAWS) {
                    if (draw.shared == null) draw(batch, pose, context, draw);
                    else {
                        sharedQuads += SharedVfxRender.draw(batch, pose, context, draw.shared);
                        sharedDraws++;
                    }
                }
                if (!solid) {
                    CinematicLights.render(batch, pose, context);
                    NativeSprites.render(batch, pose, context, event.getFrustum());
                }
                batch.endBatch();
            }
            drawn = DRAWS.size();
        } catch (RuntimeException | Error failure) {
            release();
            throw failure;
        } finally {
            DRAWS.clear();
            pose.popPose();
        }
        if (measure) VfxBenchmark.sample(solid, System.nanoTime() - started, drawn);
        if (preview) SharedVfxPreview.stats(sharedDraws, sharedQuads, System.nanoTime() - started);
    }

    private static void collect(VfxDirector.Instance instance, RenderLevelStageEvent event, RenderContext context,
                                boolean solid, SkillMeshes.Priority priority, int limit) {
        var definition = VfxRegistry.get(instance.key.effect());
        if (definition == null || instance.current == null
                || context.pass() == RenderContext.Pass.PORTAL && !definition.portal()) return;
        if (instance.shared != null) {
            if (definition.shared() == null || solid || priority != SkillMeshes.Priority.BODY) return;
            var frame = SharedVfxRender.frame(instance, definition, context);
            if (frame != null && NativeSprites.visible(event.getFrustum(), context.eye(), frame.at(), frame.end(), frame.bounds()))
                DRAWS.add(new Draw(null, frame.at(), frame.end(), frame.age(), 0, instance.seed, false, frame));
            return;
        }
        double age = context.time() - instance.start;
        if (age < 0 || age >= definition.duration()) return;
        var attachment = instance.previous.interpolate(instance.current, context.partialTick());
        for (var layer : definition.layers()) {
            if (DRAWS.size() >= limit) break;
            if (layer.priority() != priority || layer.material().writesDepth() != solid) continue;
            float opacity = definition.opacity(layer, age) * instance.release(context.time());
            int alpha = Math.round((layer.tint() >>> 24) * opacity);
            if (alpha <= 1) continue;
            var at = attachment.transform(layer.offset());
            var to = attachment.transform(layer.offset().add(layer.span()));
            if (!NativeSprites.visible(event.getFrustum(), context.eye(), at, to, layer.size() * 2)) continue;
            DRAWS.add(new Draw(layer, at, to, age, (layer.tint() & 0xffffff) | alpha << 24,
                    instance.seed, instance.benchmarkLegacy, null));
        }
    }

    private static void draw(MultiBufferSource batch, PoseStack pose, RenderContext context, Draw draw) {
        var layer = draw.layer;
        var material = layer.material();
        var at = draw.at;
        double size = layer.size();
        var block = BlockPos.containing(at);
        int light = context.level().hasChunkAt(block) ? LevelRenderer.getLightColor(context.level(), block) : 0;
        light = draw.legacy && material != VfxMaterialRegistry.SOFT_SMOKE
                ? CinematicMaterials.emissiveLight() : material.light(light);
        var type = draw.legacy ? LEGACY.computeIfAbsent(material, key -> CinematicRenderPipeline.mesh(
                "shenron_vfx_reference", key.texture, VertexFormat.Mode.QUADS,
                key != VfxMaterialRegistry.SOFT_SMOKE, key.writesDepth())) : material.type();
        var out = batch.getBuffer(type);
        var eye = context.eye();
        float scroll = (float) ((draw.age * .035) % 1);
        switch (layer.shape()) {
            case ORB, HALO -> CinematicMaterials.billboard(out, pose, at, eye, size, size, draw.color, light);
            case LASER -> {
                CinematicMaterials.ribbon(out, pose, at, draw.end, eye, size, size,
                        scroll, scroll + 1, draw.color, draw.color, light);
            }
            case SMOKE -> {
                int cards = at.distanceToSqr(eye) <= 32 * 32 ? 5 : 2;
                double phase = (draw.seed & 255) / 255.0 * Math.TAU;
                for (int i = 0; i < cards; i++) {
                    double angle = phase + i * 2.4 + draw.age * .022;
                    var point = at.add(Math.cos(angle) * size * .55, i * size * .28, Math.sin(angle) * size * .55);
                    CinematicMaterials.mistCard(out, pose, point, eye, size, size * .8, angle, draw.color, light);
                }
            }
            case RIBBON -> {
                int segments = at.distanceToSqr(eye) <= 32 * 32 ? 12 : 5;
                Vec3 last = at;
                for (int i = 1; i <= segments; i++) {
                    float t = (float) i / segments;
                    var next = at.lerp(draw.end, t).add(0, Math.sin(t * Math.PI) * size
                            * Math.sin(draw.age * .11 + t * Math.TAU) * 2.5, 0);
                    CinematicMaterials.ribbon(out, pose, last, next, eye, size, size,
                            t - 1f / segments, t, draw.color, draw.color, light);
                    last = next;
                }
            }
        }
    }

    static void release() {
        if (storage != null) storage.close();
        storage = null;
        LEGACY.clear();
    }

    private VfxRenderBackend() {}
}
