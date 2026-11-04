package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.util.Comparator;

/** Apply the rotating storm sky for rendering only, then restore the real world clock. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronPhase5SkyEvents {
    private static ClientLevel renderedLevel;
    private static long dayTime;

    private ShenronPhase5SkyEvents() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeFrame(RenderFrameEvent.Pre event) {
        restore();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        ShenronBossEntity boss = mc.level.getEntitiesOfClass(ShenronBossEntity.class,
                        mc.player.getBoundingBox().inflate(48.0D),
                        candidate -> candidate.isPhaseFiveAwakening()
                                && candidate.getPhaseFiveAwakeningTicks() >= 100
                                && candidate.distanceToSqr(mc.player) <= 48.0D * 48.0D)
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(mc.player))).orElse(null);
        if (boss == null) return;
        renderedLevel = mc.level;
        dayTime = renderedLevel.getDayTime();
        float tick = boss.getPhaseFiveAwakeningTicks()
                + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double blend = com.bich.shenron.combat.ShenronPhase5Rules.between(tick, 214, 250)
                * (1.0D - com.bich.shenron.combat.ShenronPhase5Rules.between(tick, 380, 400));
        // A local eclipse, rather than three accelerated day/night revolutions.
        long current = Math.floorMod(dayTime, 24000L);
        double offset = Math.floorMod(18000L-current+12000L,24000L)-12000L;
        renderedLevel.setDayTime(dayTime + Math.round(offset*blend));
    }

    @SubscribeEvent
    public static void fog(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFogColor event) {
        ShenronBossEntity boss=ShenronAwakeningClientEvents.getRitualBoss();
        if(boss==null)return;
        float t=boss.getPhaseFiveAwakeningTicks()+(float)event.getPartialTick();
        float amount=.42F*com.bich.shenron.combat.ShenronPhase5Rules.between(t,214,260)
                *(1-com.bich.shenron.combat.ShenronPhase5Rules.between(t,380,400));
        event.setRed(net.minecraft.util.Mth.lerp(amount,event.getRed(),.09F));
        event.setGreen(net.minecraft.util.Mth.lerp(amount,event.getGreen(),.035F));
        event.setBlue(net.minecraft.util.Mth.lerp(amount,event.getBlue(),.17F));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void afterFrame(RenderFrameEvent.Post event) {
        restore();
    }

    private static void restore() {
        if (renderedLevel == null) return;
        renderedLevel.setDayTime(dayTime);
        renderedLevel = null;
    }
}
