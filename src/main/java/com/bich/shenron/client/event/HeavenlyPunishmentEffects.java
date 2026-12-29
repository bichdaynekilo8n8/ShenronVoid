package com.bich.shenron.client.event;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.SkyfractureSceneRenderer;
import com.bich.shenron.combat.HeavenlyPunishment;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModMobEffects;
import com.bich.shenron.registry.ModParticles;
import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class HeavenlyPunishmentEffects {
    private static ShenronBossEntity source;
    private static int lastDustTick = -1;
    private static boolean active() {
        var mc=Minecraft.getInstance();
        return source!=null && source.level()==mc.level && !source.isRemoved() && source.punishmentActive();
    }
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.level==null) { source=null; return; }
        if (!active() || mc.level.getGameTime()%5==0) {
            var bosses=mc.level.getEntitiesOfClass(ShenronBossEntity.class,mc.player.getBoundingBox().inflate(116),
                    ShenronBossEntity::punishmentActive);
            source=bosses.stream().min(java.util.Comparator.comparingDouble(mc.player::distanceToSqr)).orElse(null);
        }
        if (!active()) { lastDustTick=-1; return; }
        int age=source.punishmentTick();
        if (age==lastDustTick) return;
        lastDustTick=age;
        var center=source.getRebirthAnchor();
        var random=mc.level.random;
        int budget=com.bich.shenron.client.renderer.CinematicMaterials.reserveParticles(mc.level,5);
        int rain=age-1-HeavenlyPunishment.CHARGE.get();
        if (rain>=0 && rain%4==0 && budget>0) {
            var remaining=new int[]{budget};
            HeavenlyPunishment.beams(source,rain/4,beam -> {
                if (remaining[0]<=0 || random.nextInt(4)!=0) return;
                remaining[0]--;
                mc.level.addParticle(ModParticles.SKY_LASER_IMPACT.get(),beam.getCenter().x,beam.minY+.1,
                        beam.getCenter().z,0,.12,0);
            });
            budget=remaining[0];
        }
        for (int index=0;index<budget;index++) {
            double angle=random.nextDouble()*Math.TAU;
            double radius=HeavenlyPunishment.RADIUS.get()*random.nextDouble();
            double x=Math.cos(angle)*radius,z=Math.sin(angle)*radius;
            boolean ending=age>HeavenlyPunishment.duration()-32;
            mc.level.addParticle(ending?ModParticles.ABYSS_SPARK.get():ModParticles.SKY_LASER_SPARK.get(),
                    center.x+x,center.y+64-random.nextDouble()*4,center.z+z,
                    ending?x*.02:-x*.015,ending?-.4:.2,ending?z*.02:-z*.015);
        }
    }
    private static double strength() {
        if (!active()) return 0;
        int age=source.punishmentTick();
        return Math.min(1,age/(double)HeavenlyPunishment.CHARGE.get())
                * Math.clamp((HeavenlyPunishment.duration()-age)/32D,0,1);
    }
    @SubscribeEvent
    public static void sky(RenderLevelStageEvent event) {
        if (active() && CinematicRenderPipeline.sky(event))
            SkyfractureSceneRenderer.veil(event,.65*strength(),0x493659);
    }
    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        var mc=Minecraft.getInstance();
        if (!CinematicRenderPipeline.mainView() || !active() || mc.player==null || !CovenantClientConfig.REALITY_SHAKE.get() || CovenantClientConfig.REDUCED.get()) return;
        double age=source.punishmentTick()+event.getPartialTick();
        double amplitude=strength()*(mc.player.hasEffect(ModMobEffects.HEAVENLY_IMPACT)?1.3:.24);
        event.setPitch(event.getPitch()+(float)(Math.sin(age*1.69)*amplitude));
        event.setRoll(event.getRoll()+(float)(Math.cos(age*1.19)*amplitude));
    }
    public static float blur() {
        var mc = Minecraft.getInstance();
        if (!active() || mc.player == null || mc.screen != null || CinematicMaterials.reduced()
                || CovenantClientConfig.REALITY_REDUCED_FLASH.get()) return 0;
        var hit = mc.player.getEffect(ModMobEffects.HEAVENLY_IMPACT);
        return hit == null ? 0 : (float)(Math.min(1, hit.getDuration() / 20.0) * mc.options.screenEffectScale().get());
    }

    @SubscribeEvent
    public static void screen(RenderGuiEvent.Pre event) {
        var mc=Minecraft.getInstance();
        if (!active() || mc.player==null || mc.screen!=null) return;
        var hit=mc.player.getEffect(ModMobEffects.HEAVENLY_IMPACT);
        var gui=event.getGuiGraphics();
        int height=gui.guiHeight(),width=gui.guiWidth();
        int pulse=source.punishmentTick()-HeavenlyPunishment.CHARGE.get();
        if (pulse>=0 && pulse<8 && !CovenantClientConfig.REALITY_REDUCED_FLASH.get() && !CovenantClientConfig.REDUCED.get())
            gui.fill(0,0,width,height,((8-pulse)*7<<24)|0xffedbc);
        if (hit==null) return;
        int edge=(Math.min(20,hit.getDuration())*5<<24)|0x381d51;
        gui.fillGradient(0,0,width,height/3,edge,0);
        gui.fillGradient(0,height*2/3,width,height,0,edge);
        if (CovenantClientConfig.REALITY_DISTORTION.get() && !CovenantClientConfig.REDUCED.get())
            for (int row=source.punishmentTick()%9;row<height;row+=9) gui.fill(0,row,width,row+1,0x185d3977);
    }
}
