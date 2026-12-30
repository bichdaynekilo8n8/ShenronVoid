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
                && ritualBoss.canRenderRebirth() && mc.player != null
                && ritualBoss.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) <= CAMERA_RADIUS * CAMERA_RADIUS
                ? ritualBoss : null;
    }

    private ShenronAwakeningClientEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ShenronBossEntity previous=ritualBoss;
        Minecraft minecraft = Minecraft.getInstance();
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
    }

    @SubscribeEvent
    public static void onOverlay(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        ShenronBossEntity boss=getRitualBoss();
        Minecraft mc=Minecraft.getInstance();
        if(boss==null || mc.screen!=null || mc.options.hideGui || com.bich.shenron.client.renderer.CinematicMaterials.reduced())return;
        float t=boss.getCinematicTicks(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        float envelope=com.bich.shenron.combat.ShenronPhase5Rules.between(t,0,24)
                *(1-com.bich.shenron.combat.ShenronPhase5Rules.between(t,386,400));
        var g=event.getGuiGraphics();
        int bars=Math.round((float)(g.guiHeight()*.045F*envelope*environmentWeight(boss)));
        g.fill(0,0,g.guiWidth(),bars,0xB0000000);
        g.fill(0,g.guiHeight()-bars,g.guiWidth(),g.guiHeight(),0xB0000000);
    }

    public static double environmentWeight(ShenronBossEntity boss){
        var mc=Minecraft.getInstance();return com.bich.shenron.combat.ShenronCinematicPresentation.environmentDistance(
                Math.sqrt(boss.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition())));
    }
}
