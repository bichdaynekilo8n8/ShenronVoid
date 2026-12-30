package com.bich.shenron.client.event;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.SkyfractureSceneRenderer;
import com.bich.shenron.combat.HeavenlyPunishment;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModMobEffects;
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
        var center = source.getRebirthAnchor();
        long now = mc.level.getGameTime();
        if (age < HeavenlyPunishment.CHARGE.get() && age % 12 == 0) {
            com.bich.shenron.client.renderer.CombatVfxReceipts.play(mc.level, "shared/dimensional_rift",
                    source.getUUID(), now, 0, now, 19, center.add(0, 64, 0), null,
                    Math.min(30, HeavenlyPunishment.RADIUS.get() * .38), 0xf6d49b, .44 * strength());
        }
        var hit = mc.player.getEffect(ModMobEffects.HEAVENLY_IMPACT);
        if (hit != null && hit.getDuration() >= 18 && age % 4 == 1)
            com.bich.shenron.client.renderer.CombatVfxReceipts.play(mc.level, "shared/wandering_soul",
                    mc.player.getUUID(), now, 1, now, 13, mc.player.position(), null, .68, 0xdfbbff, .75);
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
        if (!com.bich.shenron.client.renderer.ShenronVisualBudget.allowShake()) return;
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
        if (hit == null || mc.options.screenEffectScale().get() <= 0) return;
        int remaining = Math.max(1, (hit.getDuration() + 19) / 20);
        gui.drawCenteredString(mc.font, net.minecraft.network.chat.Component.translatable("effect.shenronvoid.heavenly_impact")
                .append("  " + remaining + "s"), gui.guiWidth() / 2, gui.guiHeight() - 63, 0xffe8d4);
    }
}
