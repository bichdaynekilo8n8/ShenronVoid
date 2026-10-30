
package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.Locale;

public final class VoidEnergyShaderLayer
        extends GeoRenderLayer<ShenronBossEntity> {

    private static final int FRAME_COUNT = 24;
    private static final float CRACK_THRESHOLD = 0.30F;
    private static final int FULL_BRIGHT = 0xF000F0;

    private static final ResourceLocation[] SHIELD_GLOW =
            createFrames("shield");

    private static final ResourceLocation[] CRACK_GLOW =
            createFrames("cracked");

    public VoidEnergyShaderLayer(
            GeoRenderer<ShenronBossEntity> renderer) {
        super(renderer);
    }

    private static ResourceLocation[] createFrames(String state) {
        ResourceLocation[] frames =
                new ResourceLocation[FRAME_COUNT];

        for (int i = 0; i < FRAME_COUNT; i++) {
            frames[i] = ResourceLocation.fromNamespaceAndPath(
                    "shenronvoid",
                    String.format(
                            Locale.ROOT,
                            "textures/entity/shenron_void_%s_%02d_glowmask.png",
                            state,
                            i
                    )
            );
        }

        return frames;
    }

    @Override
    public void render(
            PoseStack poseStack,
            ShenronBossEntity boss,
            BakedGeoModel bakedModel,
            RenderType baseRenderType,
            MultiBufferSource bufferSource,
            VertexConsumer baseBuffer,
            float partialTick,
            int packedLight,
            int packedOverlay) {

        // Khong ve shader khi boss chet, vo giap hoac tang hinh.
        if (baseBuffer == null
                || !boss.isAlive()
                || (!boss.hasShield() && !boss.isDeathCinematic()
                && !boss.isDeathLanding())
                || (boss.isDeathCinematic() && boss.getDeathCinematicTicks() >= 340)
                || boss.isInvisible()) {
            return;
        }

        float time = boss.tickCount + partialTick;

        boolean cracked = boss.isDeathCinematic()
                ? boss.getDeathCinematicTicks() >= 41
                : !boss.isDeathLanding() && boss.getShieldRatio() <= CRACK_THRESHOLD;

        float deathFade = 1.0F;
        if (boss.isDeathCinematic()) {
            deathFade = 1.0F - Math.max(0.0F, Math.min(
                    1.0F, (boss.getDeathCinematicTicks() - 260.0F) / 80.0F));
        }

        int frame = Math.floorMod(
                (int) time,
                FRAME_COUNT
        );

        ResourceLocation texture = cracked
                ? CRACK_GLOW[frame]
                : SHIELD_GLOW[frame];

        // LOP 1: NANG LUONG CHAY
        float speed = cracked ? 0.011F : 0.005F;

        float u = (time * speed) % 1.0F;
        float v = (-time * speed * 0.57F) % 1.0F;

        RenderType flowType =
                RenderType.energySwirl(texture, u, v);

        // Tat ca nang luong giap dung cung mot he mau trang-bac.
        int flowAlpha = Math.round((cracked ? 0xA8 : 0x72) * deathFade);
        int flowColor = (flowAlpha << 24) | (cracked ? 0xE8ECF2 : 0xFFFFFF);

        getRenderer().reRender(
                bakedModel,
                poseStack,
                bufferSource,
                boss,
                flowType,
                bufferSource.getBuffer(flowType),
                partialTick,
                FULL_BRIGHT,
                packedOverlay,
                flowColor
        );

        // LOP 2: ANH SANG NHAP NHAY
        float pulse = 0.5F + 0.5F *
                (float) Math.sin(
                        time * (cracked ? 0.23F : 0.09F)
                );

        int alpha = Math.round((float) (
                22 + pulse * (cracked ? 66 : 40)
        ) * deathFade);

        int rgb = cracked
                ? 0xE8ECF2
                : 0xFFFFFF;

        int pulseColor = (alpha << 24) | rgb;

        RenderType pulseType =
                RenderType.entityTranslucentEmissive(texture);

        getRenderer().reRender(
                bakedModel,
                poseStack,
                bufferSource,
                boss,
                pulseType,
                bufferSource.getBuffer(pulseType),
                partialTick,
                FULL_BRIGHT,
                packedOverlay,
                pulseColor
        );
    }
}
