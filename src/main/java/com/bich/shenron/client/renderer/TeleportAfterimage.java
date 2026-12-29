package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Draws the victim's authored body at departure using an emissive material on the native model. */
final class TeleportAfterimage {
    private TeleportAfterimage() {}

    static void render(LivingEntity victim, Vec3 departure, double age, RenderLevelStageEvent event) {
        if (victim.isInvisible() || age >= 9 || ShaderPackState.shadowPass()) return;
        Vec3 local = departure.subtract(event.getCamera().getPosition());
        if (local.lengthSqr() > 40 * 40) return;
        var mc = Minecraft.getInstance();
        var renderer = mc.getEntityRenderDispatcher().getRenderer(victim);
        if (!(renderer instanceof LivingEntityRenderer<?, ?>)) return;
        var skin = renderer.getTextureLocation(victim);
        var cutout = RenderType.entityCutoutNoCull(skin);
        var cutoutWithCull = RenderType.entityCutout(skin);
        var translucent = RenderType.entityTranslucent(skin);
        var solid = RenderType.entitySolid(skin);
        var material = RenderType.entityTranslucentEmissive(skin, false);
        var buffers = mc.renderBuffers().bufferSource();
        float alpha = (float) (.65 * (1 - age / 9));
        var pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(local.x, local.y, local.z);
            renderer.render(victim, victim.getYRot(), event.getPartialTick().getGameTimeDeltaPartialTick(false),
                    pose, type -> {
                        if (type != cutout && type != cutoutWithCull && type != translucent && type != solid)
                            return EchoMaterial.HIDDEN;
                        return new EchoMaterial(buffers.getBuffer(material), alpha);
                    }, LightTexture.FULL_BRIGHT);
        } finally {
            pose.popPose();
            buffers.endBatch(material);
        }
    }

    private record EchoMaterial(VertexConsumer body, float opacity) implements VertexConsumer {
        private static final EchoMaterial HIDDEN = new EchoMaterial(null, 0);

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            if (body != null) body.addVertex(x, y, z);
            return this;
        }

        @Override public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            if (body != null) body.setColor((red + 137) / 2, (green + 88) / 2,
                    (blue + 255) / 2, (int) (alpha * opacity));
            return this;
        }

        @Override public VertexConsumer setUv(float u, float v) {
            if (body != null) body.setUv(u, v);
            return this;
        }

        @Override public VertexConsumer setUv1(int u, int v) {
            if (body != null) body.setUv1(u, v);
            return this;
        }

        @Override public VertexConsumer setUv2(int u, int v) {
            if (body != null) body.setUv2(u, v);
            return this;
        }

        @Override public VertexConsumer setNormal(float x, float y, float z) {
            if (body != null) body.setNormal(x, y, z);
            return this;
        }
    }
}
