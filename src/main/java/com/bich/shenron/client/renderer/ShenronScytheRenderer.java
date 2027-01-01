package com.bich.shenron.client.renderer;

import net.minecraft.client.renderer.texture.OverlayTexture;
import com.bich.shenron.combat.ScythePose;
import com.bich.shenron.combat.ShenronScythe;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Quaternionf;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.cache.object.*;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.util.*;
import java.util.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;

/** Real 1,033-cube Gecko weapon. No entity, duplicated boss renderer, or per-frame geometry bake. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class ShenronScytheRenderer extends GeoObjectRenderer<ShenronScytheRenderer.Visual> {
    public static final ResourceLocation GEO=resource("geo/entity/shenron_abyss_requiem.geo.json");
    public static final ResourceLocation TEXTURE=resource("textures/entity/shenron_abyss_requiem.png");
    public static final ResourceLocation ANIMATIONS=resource("animations/entity/shenron_abyss_requiem.animation.json");
    private static final RenderType BODY=RenderType.entityTranslucent(TEXTURE);
    private static final Set<String> LUMINOUS=Set.of("main_blade_edge","main_blade_cracks","void_eye","void_eye_iris","rune_embers");
    private static final Map<Integer,Visual> VISUALS=new LinkedHashMap<>();
    private static final RawAnimation SUMMON=clip("summon"),CHARGE=clip("charge"),DISSOLVE=clip("dissolve");
    private boolean glowPass;
    private static ResourceLocation resource(String p){return ResourceLocation.fromNamespaceAndPath("shenronvoid",p);}
    private static RawAnimation clip(String name){return RawAnimation.begin().thenLoop("animation.requiem."+name);}
    public static final class Visual implements GeoAnimatable {
        final ShenronBossEntity boss;final long start;
        final AnimatableInstanceCache cache=GeckoLibUtil.createInstanceCache(this);
        Visual(ShenronBossEntity b){boss=b;start=b.getScytheStart();}
        double age(float partial){return boss.level().getGameTime()-start+partial;}
        @Override public double getTick(Object object){return boss.level().getGameTime();}
        @Override public AnimatableInstanceCache getAnimatableInstanceCache(){return cache;}
        @Override public double getBoneResetTime(){return 0;}
        @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers){
            controllers.add(new AnimationController<>(this,"requiem",0,s->{
                double age=age(s.getPartialTick());
                return s.setAndContinue(age<32?SUMMON:age<ScythePose.IMPACT?CHARGE:DISSOLVE);
            }));
        }
    }
    private static final class Model extends GeoModel<Visual> {
        private final com.bich.shenron.client.animation.FramePoseCache poses = new com.bich.shenron.client.animation.FramePoseCache();

        @Override public void handleAnimations(Visual visual, long id,
                software.bernie.geckolib.animation.AnimationState<Visual> state, float partial) {
            if (poses.replay(visual, getAnimationProcessor().getRegisteredBones())) return;
            super.handleAnimations(visual, id, state, partial);
            poses.save(visual);
        }
        @Deprecated
        public ResourceLocation getModelResource(Visual v){return GEO;}
        @Deprecated
        public ResourceLocation getTextureResource(Visual v){return TEXTURE;}
        public ResourceLocation getAnimationResource(Visual v){return ANIMATIONS;}
        @Override public void setCustomAnimations(Visual v,long id,AnimationState<Visual> state){
            double age=v.age(state.getPartialTick()),end=1-ScythePose.opacity(age);
            var shards=getAnimationProcessor().getBone("floating_shards");
            if(shards!=null){shards.setRotY((float)(age*.017));shards.setPosY((float)(Math.sin(age*.09)*1.5+end*14));}
            var embers=getAnimationProcessor().getBone("rune_embers");
            if(embers!=null){embers.setRotY((float)(-age*.026));embers.setPosY((float)(Math.sin(age*.12)+end*20));}
        }
    }
    public ShenronScytheRenderer(){super(new Model());}
    @Override public long getInstanceId(Visual v){return ((long)v.boss.getId()<<32)^v.start;}
    @Override public void preRender(PoseStack p,Visual v,BakedGeoModel m,MultiBufferSource buffers,VertexConsumer out,
            boolean repeat,float partial,int light,int overlay,int tint){objectRenderTranslations.set(p.last().pose());}
    @Override public Color getRenderColor(Visual v,float partial,int light){return Color.ofRGBA(255,255,255,(int)(255*ScythePose.opacity(v.age(partial))));}
    @Override public void renderCubesOfBone(PoseStack p,GeoBone bone,VertexConsumer out,int light,int overlay,int tint){
        if(!glowPass||LUMINOUS.contains(bone.getName()))super.renderCubesOfBone(p,bone,out,light,overlay,tint);
    }
    public void draw(ShenronBossEntity boss,float partial,PoseStack p,MultiBufferSource buffers){
        double age=boss.scytheAge(partial);if(age<0||age>=ScythePose.END||!boss.isAlive())return;
        var mc=Minecraft.getInstance();if(boss.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition())>128*128)return;
        Visual visual=VISUALS.get(boss.getId());
        if(visual==null||visual.boss!=boss||visual.start!=boss.getScytheStart()){
            visual=new Visual(boss);VISUALS.put(boss.getId(),visual);
            while(VISUALS.size()>16)VISUALS.remove(VISUALS.keySet().iterator().next());
        }
        float yaw=boss.getScytheYaw();
        double height=boss.getScytheFloor();
        var frame=ScythePose.sample(Vec3.ZERO,yaw,age,height);
        Vec3 offset=boss.getScytheAnchor().subtract(boss.getPosition(partial));
        p.pushPose();
        try {
            p.translate(offset.x, offset.y, offset.z);
            if (frame.scale() > 0) {
                p.pushPose();
                try {
                    Vec3 pivot = frame.pivot();
                    p.translate(pivot.x, pivot.y, pivot.z);
                    p.mulPose(frame.rotation().getNormalizedRotation(new Quaternionf()));
                    float size = (float) frame.scale();
                    p.scale(size, size, size);
                    p.translate(0, ScythePose.GRIP_Y, 0);
                    int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(boss.level(),
                            net.minecraft.core.BlockPos.containing(boss.getScytheAnchor().add(pivot)));
                    boolean shadow = ShaderPackState.shadowPass();
                    var body = shadow ? RenderType.entityCutoutNoCull(TEXTURE) : BODY;
                    render(p, visual, buffers, body, buffers.getBuffer(body), light, partial);
                    if (shadow) return;
                    var baked = getGeoModel().getBakedModel(GEO);
                    var glow = CinematicMaterials.glow(TEXTURE);
                    VertexConsumer out = buffers.getBuffer(glow);
                    glowPass = true;
                    int alpha = (int) (ScythePose.opacity(age) * (95 + 20 * Math.sin(age * .12) + 115 * ScythePose.speed(age)));
                    for (var root : baked.topLevelBones())
                        renderRecursively(p, visual, root, glow, buffers, out, true, partial, CinematicMaterials.emissiveLight(), OverlayTexture.NO_OVERLAY, (alpha << 24) | 0xFFFFFF);
                } finally {
                    glowPass = false;
                    p.popPose();
                }
            }
        } finally {
            p.popPose();
        }
    }
    @SubscribeEvent public static void cleanup(ClientTickEvent.Post event){
        var level=Minecraft.getInstance().level;
        VISUALS.values().removeIf(v->v.boss.level()!=level||!v.boss.isAlive()||v.start!=v.boss.getScytheStart()||!ShenronScythe.active(v.boss));
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){VISUALS.clear();}
}
