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

    public static ShenronBossEntity getRitualBoss() {
        Minecraft mc = Minecraft.getInstance();
        return ritualBoss != null && ritualBoss.level() == mc.level && !ritualBoss.isRemoved()
                && ritualBoss.isPhaseFiveAwakening() && mc.player != null
                && ritualBoss.distanceToSqr(mc.player) <= CAMERA_RADIUS * CAMERA_RADIUS
                ? ritualBoss : null;
    }

    private ShenronAwakeningClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ritualBoss = null;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isPaused() || minecraft.player == null || minecraft.level == null) return;

        AABB searchArea = minecraft.player.getBoundingBox().inflate(
                CAMERA_RADIUS, 24.0D, CAMERA_RADIUS);
        ShenronBossEntity boss = minecraft.level.getEntitiesOfClass(
                        ShenronBossEntity.class, searchArea,
                        candidate -> candidate.isAlive() && candidate.isPhaseFiveAwakening())
                .stream()
                .filter(candidate -> candidate.distanceToSqr(minecraft.player)
                        <= CAMERA_RADIUS * CAMERA_RADIUS)
                .min(Comparator.comparingDouble(
                        candidate -> candidate.distanceToSqr(minecraft.player)))
                .orElse(null);
        if (boss == null) return;
        ritualBoss = boss;
        spawnSouls(minecraft, boss);
    }

    private static void spawnSouls(Minecraft mc, ShenronBossEntity boss) {
        int t = boss.getPhaseFiveAwakeningTicks();
        if (t < 32 || t >= 144 || t % 4 != 0) return;
        // At most 21 live particles per ritual; mesh souls remain visible at minimal particles.
        Vec3 core = com.bich.shenron.client.renderer.ShenronSovereignRenderer.coreOffset(boss,0);
        for (int i=0;i<3;i++) {
            double a=t*.13+i*Math.PI*2/3;
            double r=1.1+(i*.20);
            double x=boss.getX()+Math.cos(a)*r, y=boss.getY()+.4+i*.35;
            double z=boss.getZ()+Math.sin(a)*r;
            mc.level.addParticle(com.bich.shenron.registry.ModParticles.SOVEREIGN_SOUL.get(),
                    x,y,z,boss.getX()+core.x-x,boss.getY()+core.y-y,boss.getZ()+core.z-z);
        }
    }

    @SubscribeEvent
    public static void onOverlay(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        ShenronBossEntity boss=getRitualBoss();
        Minecraft mc=Minecraft.getInstance();
        if(boss==null || mc.screen!=null || mc.options.hideGui)return;
        float t=boss.getPhaseFiveAwakeningTicks()
                +event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float envelope=com.bich.shenron.combat.ShenronPhase5Rules.between(t,0,24)
                *(1-com.bich.shenron.combat.ShenronPhase5Rules.between(t,386,400));
        var g=event.getGuiGraphics();
        int bars=Math.round(g.guiHeight()*.045F*envelope);
        g.fill(0,0,g.guiWidth(),bars,0xB0000000);
        g.fill(0,g.guiHeight()-bars,g.guiWidth(),g.guiHeight(),0xB0000000);
        if(t>=380 && t<388) {
            float flash=(1-com.bich.shenron.combat.ShenronPhase5Rules.between(t,381,388));
            int opacity=Math.round(155*flash);
            g.fill(0,0,g.guiWidth(),g.guiHeight(),(opacity<<24)|0xEAE6FF);
        }
    }

}
