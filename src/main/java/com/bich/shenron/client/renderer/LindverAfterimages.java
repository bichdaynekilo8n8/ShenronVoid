package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.LindverLateSkillRules;
import com.bich.shenron.entity.LindverEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.ArrayDeque;
import java.util.WeakHashMap;

/** Re-renders the existing baked rig at recent dash positions. No extra entity is spawned. */
final class LindverAfterimages extends GeoRenderLayer<LindverEntity> {
    private record Echo(Vec3 position, long tick) {}
    private static final WeakHashMap<LindverEntity, ArrayDeque<Echo>> history = new WeakHashMap<>();

    private static long lastCapture;
    private static int captures;
    private static boolean replaying;

    static boolean replaying() { return replaying; }

    LindverAfterimages(LindverRenderer renderer) { super(renderer); }

    static void clear() { history.clear(); }

    static void capture(LindverEntity actor, long tick) {
        if (CinematicMaterials.reduced() || actor.distanceToSqr(
                Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) > 32 * 32) return;
        if (tick != lastCapture) {
            lastCapture = tick;
            captures = 0;
        }
        if (captures >= 4) return;
        captures++;
        var echoes = history.computeIfAbsent(actor, ignored -> new ArrayDeque<>(2));
        if (!echoes.isEmpty() && echoes.getLast().position.distanceToSqr(actor.position()) > 16 * 16)
            echoes.clear();
        if (echoes.size() == 2) echoes.removeFirst();
        echoes.addLast(new Echo(actor.position(), tick));
    }

    static void end(LindverEntity actor) { history.remove(actor); }

    @Override
    public void render(PoseStack stack, LindverEntity actor, BakedGeoModel model, RenderType base,
                       MultiBufferSource buffers, VertexConsumer buffer, float partial, int light, int overlay) {
        if (actor.getLateSkillPose() != LindverLateSkillRules.AERIAL_DASH || !actor.isAlive()
                || !CinematicRenderPipeline.mainView() || ShaderPackState.shadowPass() || CinematicMaterials.reduced()) return;
        var echoes = history.get(actor);
        if (echoes == null) return;
        var texture = getRenderer().getTextureLocation(actor);
        var type = RenderType.entityTranslucentEmissive(texture);
        long now = actor.level().getGameTime();
        Vec3 position = actor.getPosition(partial);
        for (var echo : echoes) {
            double age = now - echo.tick + partial;
            var delta = echo.position.subtract(position);
            if (age < 1 || age >= 9 || delta.lengthSqr() < .18 || delta.lengthSqr() > 16 * 16) continue;
            var local = delta.yRot((float) Math.toRadians(actor.yBodyRot - 180)).scale(1 / actor.getScale());
            stack.pushPose();
            try {
                stack.translate(local.x, local.y, local.z);
                int color = ((int) (86 * (1 - age / 9)) << 24) | 0xa9badb;
                replaying = true;
                getRenderer().reRender(model, stack, buffers, actor, type, buffers.getBuffer(type), partial,
                        CinematicMaterials.emissiveLight(), overlay, color);
            } finally {
                replaying = false;
                stack.popPose();
            }
        }
    }
}
