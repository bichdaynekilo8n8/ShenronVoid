package com.bich.shenron.reborn.client;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.reborn.client.render.DragonRenderer;
import com.bich.shenron.reborn.monster.DragonPhase2;
import com.bich.shenron.reborn.monster.DragonPhase3;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent.BossEventProgress;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.UUID;

/** EndDragonFight owns the bar UUID. Only its translated awakening title opens the HUD. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class DragonBossHud {
    private static UUID barId;
    private static DragonHudState state;
    private static Component name;
    private static boolean drawn;
    private static int nextTop;
    private static double lastVisible;

    private DragonBossHud() {}

    private static void reset() {
        state = null;
        barId = null;
        name = null;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) reset();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }

    @SubscribeEvent public static void begin(RenderGuiLayerEvent.Pre event) {
        if (!event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY)) return;
        nextTop = 3;
        drawn = false;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void bar(BossEventProgress event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.END || mc.player == null) return;
        int top = event.getY() - 9;
        var bar = event.getBossEvent();
        if (bar.getName().getContents() instanceof TranslatableContents text
                && text.getKey().equals("guardian.shenronvoid.eternity")) {
            if (!bar.getId().equals(barId)) {
                state = new DragonHudState();
                barId = bar.getId();
            }
            name = bar.getName();
            drawn = true;
            lastVisible = clock(event.getPartialTick());
            var dragon = BossMusic.awakenedDragon(mc);
            boolean reduced = CovenantClientConfig.REALITY_REDUCED_FLASH.get();
            if (dragon == null) {
                // Boss packets may arrive before the tracked entity or outlive its tracking range.
                if (state.dying()) state.fade(lastVisible);
                else state.sample(lastVisible, bar.getProgress(), 1, false, 0, 0, -1, false, reduced);
            } else {
                sample(dragon, event.getPartialTick(), reduced);
            }
            event.setCanceled(true);
            event.setIncrement(render(event.getGuiGraphics(), top));
        }
    }

    // Include replaced rows too, after their renderers have chosen the final height.
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void occupied(BossEventProgress event) {
        nextTop = Math.max(nextTop, event.getY() - 9 + event.getIncrement());
    }

    private static void sample(EnderDragon dragon, DeltaTracker timer, boolean reduced) {
        long now = dragon.level().getGameTime();
        var action = DragonRenderer.activeAction(dragon, now);
        var vanilla = dragon.getPhaseManager().getCurrentPhase().getPhase();
        int type = action != null ? DragonHudState.attack(action.action())
                : vanilla == EnderDragonPhase.SITTING_FLAMING ? 3
                : vanilla == EnderDragonPhase.CHARGING_PLAYER ? 2
                : vanilla == EnderDragonPhase.SITTING_ATTACKING ? 1 : 0;
        var maneuver = action == null ? null : com.bich.shenron.reborn.monster.ai.Action.byKey(action.action());
        state.maneuver = action != null && (type==5 || maneuver != null && maneuver.maneuver())
                ? Component.translatable("hud.shenronvoid.ender_dragon."+action.action()).getString() : "";
        float elapsed = action == null ? -1 : now - action.start() + timer.getGameTimeDeltaPartialTick(false);
        boolean glow = DragonPhase2.inTransition(dragon) || DragonPhase3.inTransition(dragon)
                || DragonPhase2.orbOut(dragon) || type == 4;
        state.sample(lastVisible, dragon.isDeadOrDying() ? 0 : dragon.getHealth(), dragon.getMaxHealth(),
                now - GuardianAppearance.awakeningEnd(dragon) < 20, DragonPhase3.phase(dragon),
                type, elapsed, glow, reduced);
    }

    @SubscribeEvent public static void end(RenderGuiLayerEvent.Post event) {
        if (state == null || drawn || !event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY)) return;
        var mc = Minecraft.getInstance();
        double now = clock(event.getPartialTick());
        if (!state.dying()) {
            var dragon = BossMusic.awakenedDragon(mc);
            if (dragon == null || !dragon.isDeadOrDying() || now - lastVisible > 5) {
                reset();
                return;
            }
        }
        state.fade(now);
        if (state.exit >= 1) reset();
        else if (!mc.options.hideGui) render(event.getGuiGraphics(), nextTop);
    }

    private static int render(GuiGraphics g, int top) {
        if (state.exit >= 1) return 0;
        float desired = Math.min(370, Math.max(250, g.guiWidth() * .47f));
        float room = Math.min(g.guiHeight() * .15f, g.guiHeight() * .5f - top - 14);
        float scale = Math.min(Math.min(g.guiWidth() - 24, desired) / 724f, room / 120f);
        if (scale <= 0) return 0;
        DragonHudRenderer.draw(g, name, state, top, scale);
        return (int)Math.ceil(120 * scale) + 2;
    }

    private static double clock(DeltaTracker timer) {
        return Minecraft.getInstance().gui.getGuiTicks() + (double)timer.getGameTimeDeltaPartialTick(false);
    }
}
