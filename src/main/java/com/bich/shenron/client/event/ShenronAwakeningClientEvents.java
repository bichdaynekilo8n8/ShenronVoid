package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Comparator;

/** Local ritual visuals only. Awakening never controls player movement, view angles or FOV. */
@EventBusSubscriber(
        modid = ShenronMod.MODID,
        value = Dist.CLIENT
)
public final class ShenronAwakeningClientEvents {
    private static final double CAMERA_RADIUS = 48.0D;
    private static ShenronBossEntity ritualBoss;
    private static final java.util.Map<ShenronBossEntity,Integer> soulTicks=new java.util.WeakHashMap<>();

    public static ShenronBossEntity getRitualBoss() {
        Minecraft mc = Minecraft.getInstance();
        return ritualBoss != null && ritualBoss.level() == mc.level && !ritualBoss.isRemoved()
                && ritualBoss.canRenderRebirth() && mc.player != null
                && ritualBoss.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) <= CAMERA_RADIUS * CAMERA_RADIUS
                ? ritualBoss : null;
    }

    private ShenronAwakeningClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ShenronBossEntity previous=ritualBoss;
        Minecraft minecraft = Minecraft.getInstance();
        com.bich.shenron.client.renderer.layer.SilverAwakeningVfx.tick(minecraft);
        soulTicks.keySet().removeIf(b->b.level()!=minecraft.level || b.isRemoved() || !b.isPhaseFiveAwakening());
        if(minecraft.player==null||minecraft.level==null){ritualBoss=null;return;}
        if(minecraft.isPaused())return;
        ritualBoss=null;
        Vec3 camera=minecraft.gameRenderer.getMainCamera().getPosition();

        AABB searchArea = new AABB(camera,camera).inflate(CAMERA_RADIUS);
        ShenronBossEntity boss = minecraft.level.getEntitiesOfClass(
                        ShenronBossEntity.class, searchArea,
                        candidate -> candidate.canRenderRebirth())
                .stream()
                .filter(candidate -> candidate.distanceToSqr(camera)
                        <= CAMERA_RADIUS * CAMERA_RADIUS)
                .min(Comparator.comparingDouble(
                        candidate -> candidate.distanceToSqr(camera)))
                .orElse(null);
        if(previous!=null&&previous.level()==minecraft.level&&!previous.isRemoved()&&previous.canRenderRebirth()
                &&previous.distanceToSqr(camera)<=48*48&&(boss==null||Math.sqrt(previous.distanceToSqr(camera))<=Math.sqrt(boss.distanceToSqr(camera))+2))boss=previous;
        if (boss == null) return;
        ritualBoss = boss;
        spawnSouls(minecraft, boss);
    }

    private static void spawnSouls(Minecraft mc, ShenronBossEntity boss) {
        int elapsed=(int)boss.getCinematicTicks(0);
        int t=com.bich.shenron.combat.ShenronCinematicPresentation.soulInterval(
                elapsed,soulTicks.getOrDefault(boss,-1));
        // At most one current interval; late joins never replay the backlog.
        if(t<0)return;
        soulTicks.put(boss,t);
        // At most 21 live particles per ritual; mesh souls remain visible at minimal particles.
        Vec3 core = com.bich.shenron.client.renderer.ShenronSovereignRenderer.coreOffset(boss,0);
        Vec3 source=boss.getRebirthSoulOrigin(0);
        int count=t<100?3:t<124?2:1;
        for (int i=0;i<count;i++) {
            double a=t*.13+i*Math.PI*2/3;
            double r=1.1+(i*.20);
            double x=source.x+Math.cos(a)*r, y=source.y+.4+i*.35;
            double z=source.z+Math.sin(a)*r;
            mc.level.addParticle(com.bich.shenron.registry.ModParticles.SOVEREIGN_SOUL.get(),
                    x,y,z,boss.getX()+core.x-x,boss.getY()+core.y-y,boss.getZ()+core.z-z);
        }
    }

    @SubscribeEvent
    public static void onOverlay(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        com.bich.shenron.client.renderer.layer.SilverAwakeningVfx.flash(event.getGuiGraphics(),
                event.getPartialTick().getGameTimeDeltaPartialTick(false));
        ShenronBossEntity boss=getRitualBoss();
        Minecraft mc=Minecraft.getInstance();
        if(boss==null || mc.screen!=null || mc.options.hideGui)return;
        float t=boss.getCinematicTicks(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        float envelope=com.bich.shenron.combat.ShenronPhase5Rules.between(t,0,24)
                *(1-com.bich.shenron.combat.ShenronPhase5Rules.between(t,386,400));
        var g=event.getGuiGraphics();
        int bars=Math.round((float)(g.guiHeight()*.045F*envelope*environmentWeight(boss)));
        g.fill(0,0,g.guiWidth(),bars,0xB0000000);
        g.fill(0,g.guiHeight()-bars,g.guiWidth(),g.guiHeight(),0xB0000000);
        if(t>=380 && t<388) {
            float flash=(1-com.bich.shenron.combat.ShenronPhase5Rules.between(t,381,388));
            int opacity=Math.round((float)(90*flash*environmentWeight(boss)));
            g.fill(0,0,g.guiWidth(),g.guiHeight(),(opacity<<24)|0xEAE6FF);
        }
    }

    public static double environmentWeight(ShenronBossEntity boss){
        var mc=Minecraft.getInstance();return com.bich.shenron.combat.ShenronCinematicPresentation.environmentDistance(
                Math.sqrt(boss.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition())));
    }
}
