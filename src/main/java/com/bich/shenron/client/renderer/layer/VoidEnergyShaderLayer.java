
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

        // LOP 1: NANG LUONG CHAY
        float speed = cracked ? 0.011F : 0.005F;

        float u = (time * speed) % 1.0F;
        float v = (-time * speed * 0.57F) % 1.0F;

        RenderType flowType =
                RenderType.energySwirl(texture, u, v);

        // Tat ca nang luong giap dung cung mot he mau trang-bac.
        int flowAlpha = cracked ? 0xA8 : 0x72;
        if(boss.isPhase3Awakening())flowAlpha=Math.round(255*com.bich.shenron.combat.AbyssalAwakeningRules.glow(time,flowAlpha/255F,false));
        int flowColor = (flowAlpha << 24) | (cracked || boss.isPhase3Awakening() ? 0xE8ECF2 : 0xFFFFFF);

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
        ));

        int rgb = cracked
                ? 0xE8ECF2
                : 0xFFFFFF;

        if(boss.isPhase3Awakening()){
            alpha=Math.round(255*com.bich.shenron.combat.AbyssalAwakeningRules.glow(time,alpha/255F,true));
            rgb=0xE8ECF2;
        }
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

    private void renderSilver(PoseStack stack,ShenronBossEntity boss,BakedGeoModel model,
                              MultiBufferSource buffers,float partial,int overlay){
        float t=boss.getCinematicTicks(partial),ordinary=boss.tickCount+partial;
        int frame=Math.floorMod((int)t,FRAME_COUNT);
        // Hide only non-armor cubes. Preserve child traversal so armor attached to the body remains.
        var bones=getRenderer().getGeoModel().getAnimationProcessor().getRegisteredBones();
        var visibility=new java.util.IdentityHashMap<software.bernie.geckolib.cache.object.GeoBone,boolean[]>();
        try{
            for(var bone:bones)if(!bone.getName().startsWith("void_armor_")){
                visibility.put(bone,new boolean[]{bone.isHidden(),bone.isHidingChildren()});
                boolean children=bone.isHidingChildren();bone.setHidden(true);bone.setChildrenHidden(children);
            }
            float flow=com.bich.shenron.combat.SilverAwakeningRules.glow(t,0x72/255F);
            float defaultPulse=(22+(float)(.5+.5*Math.sin(ordinary*.09))*40)/255F;
            float pulse=com.bich.shenron.combat.SilverAwakeningRules.pulse(t,defaultPulse);
            RenderType flowType=RenderType.energySwirl(SHIELD_GLOW[frame],(ordinary*.005F)%1,(-ordinary*.005F*.57F)%1);
            silverPass(model,stack,buffers,boss,flowType,partial,overlay,flow);
            silverPass(model,stack,buffers,boss,RenderType.entityTranslucentEmissive(SHIELD_GLOW[frame]),partial,overlay,pulse);
            // One UV-bound fissure pass, using the existing cracked atlas's transparent glowmask.
            silverPass(model,stack,buffers,boss,RenderType.entityTranslucentEmissive(CRACK_GLOW[frame]),partial,overlay,
                    com.bich.shenron.combat.SilverAwakeningRules.crack(t));
        }finally{
            visibility.forEach((bone,flags)->{bone.setHidden(flags[0]);bone.setChildrenHidden(flags[1]);});
        }
    }
    private void silverPass(BakedGeoModel model,PoseStack stack,MultiBufferSource buffers,ShenronBossEntity boss,
                            RenderType type,float partial,int overlay,float alpha){
        if(alpha<=0)return;
        getRenderer().reRender(model,stack,buffers,boss,type,buffers.getBuffer(type),partial,FULL_BRIGHT,overlay,
                (Math.round(255*alpha)<<24)|com.bich.shenron.combat.SilverAwakeningRules.SILVER);
    }
}
