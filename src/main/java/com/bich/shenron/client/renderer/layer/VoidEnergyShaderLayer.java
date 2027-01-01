
package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.ShaderPackState;
import com.bich.shenron.world.altar.CovenantClientConfig;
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
        if (ShaderPackState.shadowPass() || baseBuffer == null
                || !boss.isAlive()
                || boss.isCovenantSummoning()
                || boss.isPhase4()
                || boss.isPhase5()
                || boss.isDeathCinematic()
                || (!boss.hasShield() && !boss.isDeathLanding())
                || boss.isInvisible()) {
            return;
        }

        if (boss.isSilverAwakening() || boss.isPhase3Awakening()) return;
        float time = boss.tickCount + partialTick;
        boolean cracked = !boss.isDeathLanding() && boss.getShieldRatio() <= CRACK_THRESHOLD;

        int frame = Math.floorMod(
                (int) time,
                FRAME_COUNT
        );

        ResourceLocation texture = cracked
                ? CRACK_GLOW[frame]
                : SHIELD_GLOW[frame];

        boolean softened = CovenantClientConfig.REALITY_REDUCED_FLASH.get();
        float phase = softened ? .5F : .5F + .5F * (float)Math.sin(time * (cracked ? .15F : .075F));
        float gain = cracked ? .54F + phase * .15F : .36F + phase * .10F;
        var type = CinematicMaterials.glow(texture);
        getRenderer().reRender(bakedModel, poseStack, bufferSource, boss, type, bufferSource.getBuffer(type),
                partialTick, CinematicMaterials.emissiveLight(), packedOverlay,
                (Math.round(255 * gain * (float)CinematicMaterials.emission()) << 24) | 0xbcc3d6);
    }

}
