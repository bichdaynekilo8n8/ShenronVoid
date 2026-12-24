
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

        if(boss.isSilverAwakening()){
            renderSilver(poseStack,boss,bakedModel,bufferSource,partialTick,packedOverlay);
            return;
        }

        float time = boss.isPhase3Awakening()?boss.getCinematicTicks(partialTick):boss.tickCount + partialTick;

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
        if (boss.isPhase3Awakening())
            gain = com.bich.shenron.combat.AbyssalAwakeningRules.glow(time, gain, false);
        var type = RenderType.entityTranslucentEmissive(texture, false);
        getRenderer().reRender(bakedModel, poseStack, bufferSource, boss, type, bufferSource.getBuffer(type),
                partialTick, FULL_BRIGHT, packedOverlay,
                (Math.round(255 * gain * (float)CinematicMaterials.emission()) << 24) | 0xbcc3d6);
    }

    private void renderSilver(PoseStack stack,ShenronBossEntity boss,BakedGeoModel model,
                              MultiBufferSource buffers,float partial,int overlay){
        float t=boss.getCinematicTicks(partial);
        int frame=Math.floorMod((int)t,FRAME_COUNT);
        // Hide only non-armor cubes. Preserve child traversal so armor attached to the body remains.
        var bones=getRenderer().getGeoModel().getAnimationProcessor().getRegisteredBones();
        var visibility=new java.util.IdentityHashMap<software.bernie.geckolib.cache.object.GeoBone,boolean[]>();
        try{
            for(var bone:bones)if(!bone.getName().startsWith("void_armor_")){
                visibility.put(bone,new boolean[]{bone.isHidden(),bone.isHidingChildren()});
                boolean children=bone.isHidingChildren();bone.setHidden(true);bone.setChildrenHidden(children);
            }
            float flow = com.bich.shenron.combat.SilverAwakeningRules.glow(t, .43F);
            silverPass(model, stack, buffers, boss, RenderType.entityTranslucentEmissive(SHIELD_GLOW[frame], false),
                    partial, overlay, flow);
            // One UV-bound fissure pass, using the existing cracked atlas's transparent glowmask.
            silverPass(model,stack,buffers,boss,RenderType.entityTranslucentEmissive(CRACK_GLOW[frame], false),partial,overlay,
                    com.bich.shenron.combat.SilverAwakeningRules.crack(t));
        }finally{
            visibility.forEach((bone,flags)->{bone.setHidden(flags[0]);bone.setChildrenHidden(flags[1]);});
        }
    }
    private void silverPass(BakedGeoModel model,PoseStack stack,MultiBufferSource buffers,ShenronBossEntity boss,
                            RenderType type,float partial,int overlay,float alpha){
        if(alpha<=0)return;
        getRenderer().reRender(model,stack,buffers,boss,type,buffers.getBuffer(type),partial,FULL_BRIGHT,overlay,
                (Math.round(255*alpha*(float)CinematicMaterials.emission())<<24)|com.bich.shenron.combat.SilverAwakeningRules.SILVER);
    }
}
