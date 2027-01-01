package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.ShaderPackState;
import com.bich.shenron.combat.ShenronPhase5Ritual;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** GeckoLib draws the posed rig through authored UV masks and spectral skin material. */
public final class ShenronPhaseMaterialLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {
    private static final ResourceLocation[] SILVER = frames("silver_skin");
    private static final ResourceLocation[] ABYSS = frames("abyss_skin");
    private static final ResourceLocation[] SOVEREIGN = frames("sovereign_skin");
    private static final ResourceLocation[] RAGE = frames("rage_skin");
    private static final ResourceLocation[] LINDVER = frames("lindver_ember");

    public ShenronPhaseMaterialLayer(GeoRenderer<T> renderer) { super(renderer); }

    private static ResourceLocation[] frames(String profile) {
        var result = new ResourceLocation[8];
        for (int i = 0; i < result.length; i++)
            result[i] = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID,
                    "textures/vfx/transitions/" + profile + "_" + i + ".png");
        return result;
    }

    @Override public void render(PoseStack pose, T actor, BakedGeoModel model, RenderType base,
                                 MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
        if (actor.isInvisible() || !CinematicRenderPipeline.mainView()) return;
        if (actor instanceof LindverEntity body) {
            if (body.isPhaseFourFarewell()) {
                double t = body.getFarewellTicks() + partial;
                mask(pose, actor, model, buffers, partial, overlay, LINDVER, t / 60,
                        fade(t, 1, 24) * (1 - fade(t, 42, 60)), 0xffc98a);
            } else if (body.isLinkedMaterializing()) {
                double t = body.getMaterializationTicks(partial);
                mask(pose, actor, model, buffers, partial, overlay, LINDVER, t / 40,
                        .76 * fade(t, 4, 16) * (1 - fade(t, 29, 40)), 0xe7869c);
            }
            return;
        }
        if (!(actor instanceof ShenronBossEntity boss) || !boss.isAlive() || boss.isDeathCinematic()) return;
        double t = boss.getCinematicTicks(partial);
        if (boss.isSilverAwakening()) {
            double gain = .47 * fade(t, 0, 38) + .35 * fade(t, 81, 121) + .16 * (1 - fade(Math.abs(t - 164), 0, 12));
            mask(pose, actor, model, buffers, partial, overlay, SILVER, t / 120, gain * (1 - fade(t, 183, 200)), 0xcbf1ff);
        } else if (boss.isPhase3Awakening()) {
            double gain = .86 * fade(t, 7, 171) * (1 - .83 * fade(t, 325, 344) * (1 - fade(t, 360, 371)));
            mask(pose, actor, model, buffers, partial, overlay, ABYSS, t / 268, gain, 0xd2abff);
            double spirit = fade(t, 180, 221) * (1 - fade(t, 275, 300));
            echoes(pose, actor, model, buffers, partial, overlay, t, spirit, false);
        } else if (boss.isPhaseFiveAwakening()) {
            double pulse = 0;
            for (int i = 0; i < 3; i++) {
                int beat = ShenronPhase5Ritual.heartbeatTick(i);
                pulse = Math.max(pulse, fade(t, beat - 2, beat) * (1 - fade(t, beat + 2, beat + 18)));
            }
            double gain = .48 * fade(t, 60, 154) + .43 * pulse + .39 * fade(t, 265, 380);
            mask(pose, actor, model, buffers, partial, overlay, SOVEREIGN, (t - 62) / 150,
                    gain * (1 - fade(t, 388, 400)), 0xffe9ae);
        } else if (boss.isFinalRage()) {
            t = boss.getFinalRageTicks() + partial;
            double heat = fade(t, 6, 811);
            mask(pose, actor, model, buffers, partial, overlay, RAGE, .29 + .71 * heat,
                    .53 + .33 * heat + .09 * Math.sin(t * .37), 0xffe3d2);
            double motion = Math.min(1, boss.position().distanceToSqr(new net.minecraft.world.phys.Vec3(boss.xo, boss.yo, boss.zo)) * 4);
            if (motion > .03 || t >= 814)
                echoes(pose, actor, model, buffers, partial, overlay, t, .25 + motion * (.42 + .30 * heat), true);
        }
    }

    private void mask(PoseStack pose, T actor, BakedGeoModel model, MultiBufferSource buffers, float partial,
                      int overlay, ResourceLocation[] frames, double progress, double alpha, int color) {
        if (alpha < .02) return;
        int index = Math.clamp((int)Math.round(progress * (frames.length - 1)), 0, frames.length - 1);
        double soft = CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .67 : 1;
        draw(pose, actor, model, buffers, partial, overlay, CinematicMaterials.glow(frames[index]),
                (int)(255 * Math.min(1, alpha * soft)) << 24 | color);
    }

    private void echoes(PoseStack pose, T actor, BakedGeoModel model,
                        MultiBufferSource buffers, float partial, int overlay, double t, double alpha, boolean rage) {
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = actor.distanceToSqr(eye);
        if (alpha < .04 || distance > 52 * 52 || rage && distance < 3 * 3) return;
        int copies = CinematicMaterials.reduced() || distance > 24 * 24 ? 1 : rage ? 2 : 3;
        var map = getRenderer().getTextureLocation(actor);
        var material = ShaderPackState.active() ? RenderType.entityTranslucent(map)
                : RenderType.entityTranslucentEmissive(map);
        double boundary = rage ? .27 : fade(t, 180, 224) * (1 - fade(t, 273, 300));
        for (int i = 0; i < copies; i++) {
            double offset = (i % 2 == 0 ? -1 : 1) * (.57 + .34 * i) * boundary;
            double drift = Math.sin(t * (.032 + .009 * i) + i * 2.2);
            pose.pushPose();
            try {
                pose.translate(offset * (1 + .31 * drift), .18 * drift * boundary,
                        (.55 + .45 * i + .22 * drift) * boundary);
                pose.mulPose(com.mojang.math.Axis.YP.rotation((float)(offset * -.28 + drift * .19)));
                int tint = (int)(Math.min(1, alpha) * (rage ? 58 : 83) / (1 + .13 * i)) << 24
                        | (rage ? 0xf66c65 : 0xb298fc);
                draw(pose, actor, model, buffers, partial, overlay, material, tint);
            } finally {
                pose.popPose();
            }
        }
    }

    private void draw(PoseStack pose, T actor, BakedGeoModel model, MultiBufferSource buffers, float partial,
                      int overlay, RenderType type, int tint) {
        getRenderer().reRender(model, pose, buffers, actor, type, buffers.getBuffer(type), partial,
                LightTexture.FULL_BRIGHT, overlay, tint);
    }

    private static double fade(double tick, double from, double to) {
        return ShenronPhase5Rules.between((float)tick, (float)from, (float)to);
    }
}
