package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector4f;

/** One local refraction per frame. Preserve the main depth buffer and leave pack composites alone. */
public final class FractureLens {
    private static final Vector4f PROJECTED=new Vector4f();
    private record SkillLens(Vec3 center, double size, double strength, double age, boolean gravity, double score) {}
    private static SkillLens skill;
    private static long requestFrame = Long.MIN_VALUE;

    private static boolean accept() {
        if (!CinematicRenderPipeline.mainView() || !CovenantClientConfig.REALITY_DISTORTION.get()) return false;
        if (requestFrame != CinematicRenderPipeline.frameId()) {
            close();
            requestFrame = CinematicRenderPipeline.frameId();
        }
        return true;
    }

    public static void skill(Vec3 center, double size, double strength, double age, boolean gravity) {
        if (!accept()
                || !(size > 0) || !(strength > .01) || !Double.isFinite(center.lengthSqr() + size + strength + age)) return;
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double score = strength * size / Math.max(3, eye.distanceTo(center));
        if (skill == null || score > skill.score) skill = new SkillLens(center, size, strength, age, gravity, score);
    }

    private FractureLens() {}

    static void close() {
        skill = null;
    }

    static void afterLevel(RenderLevelStageEvent event) {
        if (requestFrame != CinematicRenderPipeline.frameId()) close();
        var request = skill;
        skill = null;
        var mc=Minecraft.getInstance();
        if (mc.level==null || !CovenantClientConfig.REALITY_EFFECTS.get()
                || !CovenantClientConfig.REALITY_DISTORTION.get() || !CinematicMaterials.enhancements()
                || CinematicMaterials.reduced() || !PhenomenonPresentation.clearView(event.getCamera())) {
            return;
        }
        var camera=event.getCamera().getPosition();
        if (request != null) project(event, request.center.subtract(camera), request.size,
                request.strength * mc.options.screenEffectScale().get(), request.age, request.gravity);
    }

    private static boolean project(RenderLevelStageEvent event, Vec3 offset, double size,
                                   double strength, double age, boolean gravity) {
        if (strength < .01) return false;
        var projection = event.getProjectionMatrix();
        PROJECTED.set((float) offset.x, (float) offset.y, (float) offset.z, 1).mul(event.getModelViewMatrix())
                .mul(projection);
        if (PROJECTED.w < 2 || Math.abs(PROJECTED.x) > 1.35 * PROJECTED.w
                || Math.abs(PROJECTED.y) > 1.35 * PROJECTED.w) return false;
        float radius = (float) Math.min(.46, .5 * size * projection.m11() / PROJECTED.w);
        float near = Math.max(.1F, PROJECTED.w - (float) size * .38F);
        float depth = (1 - projection.m22() + projection.m32() / near) * .5F;
        if (!(radius > .0001f) || !Float.isFinite(depth)) return false;
        CinematicPost.apply(CinematicPost.Film.FRACTURE, effect -> {
            effect.safeGetUniform("Center").set(.5f + .5f * PROJECTED.x / PROJECTED.w, .5f + .5f * PROJECTED.y / PROJECTED.w);
            effect.safeGetUniform("Radius").set(radius);
            effect.safeGetUniform("SceneDepth").set(Math.clamp(depth, 0f, 1f));
            effect.safeGetUniform("Weight").set((float)Math.min(1, strength));
            effect.safeGetUniform("Phase").set((float)(age * .19));
            effect.safeGetUniform("Gravity").set(gravity ? 1f : 0f);
        });
        return true;
    }
}
