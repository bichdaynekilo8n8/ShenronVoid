package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.DomainHud;
import com.bich.shenron.client.renderer.DomainClient;
import com.bich.shenron.client.renderer.GuardianWardenRenderer;
import com.bich.shenron.client.renderer.GuardianWardenRenderer.Clip;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.warden.Warden;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent.BossEventProgress;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AbyssalBossBar {
    private static final ArrayList<Warden> TRACKED = new ArrayList<>();
    private static final HashMap<UUID, Row> ROWS = new HashMap<>();

    private AbyssalBossBar() {}

    private static final class Row {
        final AbyssalHudState state;
        Warden boss;
        Component title;
        int shownAt;
        boolean shown, seenAlive, outro;
        int beamTick = Integer.MIN_VALUE;
        float length, yaw, pitch, lastLength, lastYaw, lastPitch;

        Row(UUID id) { state = new AbyssalHudState(id.hashCode()); }

        void sampleBeam(GuardianAppearance.Combat combat, int tick) {
            if (beamTick == tick) return;
            length = combat.range();
            if (length > 0) {
                var direction = combat.to().subtract(combat.from());
                float worldYaw = (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
                yaw = Mth.clamp(Mth.wrapDegrees(worldYaw - boss.yBodyRot), -75, 75);
                pitch = (float)Math.toDegrees(Math.atan2(-direction.y, direction.horizontalDistance()));
            }
            if (beamTick == Integer.MIN_VALUE || lastLength == 0 || length == 0) {
                lastLength = length;
                lastYaw = yaw;
                lastPitch = pitch;
            }
            beamTick = tick;
        }

        void drawFrame(int tick, float partial, float progress, int barPhase) {
            boolean reduced = CovenantClientConfig.REALITY_REDUCED_FLASH.get();
            if (boss == null) {
                state.vital(tick, progress, 1, barPhase, true);
                state.frame(partial, Clip.IDLE, 0, 0, 0, 0, 0, -1, reduced);
                state.combat(GuardianAppearance.Combat.NONE,tick);
                return;
            }
            var combat = GuardianAppearance.combat(boss);
            double now = boss.level().getGameTime() + (double)partial;
            double expansion = DomainClient.expansionAge(boss, partial);
            Clip clip = GuardianWardenRenderer.clip(boss, combat, now, expansion, boss.walkAnimation.speed(partial));
            float age = (float)GuardianWardenRenderer.clipAge(boss, combat, clip, now, expansion, partial);
            var hud = GuardianAppearance.abyssalHud(boss);
            int cue = hud != null && hud.actionStart() == combat.tick() ? hud.cue() : 0;
            int phase = Math.max(combat.phase(), barPhase);
            if (state.phase > phase && clip == Clip.DEATH) phase = state.phase;
            state.vital(tick, clip == Clip.DEATH ? 0 : boss.getHealth(), boss.getMaxHealth(), phase, false);
            if (beamTick != tick) {
                lastLength = length;
                lastYaw = yaw;
                lastPitch = pitch;
                sampleBeam(combat, tick);
            }
            long beat = GuardianAppearance.beat(boss);
            state.frame(partial, clip, age, cue, length <= 0 ? 0 : Mth.lerp(partial, lastLength, length),
                    Mth.lerp(partial, lastYaw, yaw), Mth.lerp(partial, lastPitch, pitch),
                    beat < 0 ? -1 : (float)(now - beat), reduced);
            state.combat(clip == Clip.DEATH ? GuardianAppearance.Combat.NONE : combat,now);
        }
    }

    public static void registerReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new AbyssalHudModel.Loader());
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Warden boss) TRACKED.add(boss);
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof Warden boss) TRACKED.remove(boss);
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            TRACKED.removeIf(w -> w.level() == event.getLevel());
            ROWS.clear();
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        TRACKED.clear();
        ROWS.clear();
    }

    @SubscribeEvent public static void begin(RenderGuiLayerEvent.Pre event) {
        if (!event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY)) return;
        for (var row : ROWS.values()) row.shown = false;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void bar(BossEventProgress event) {
        var mc = Minecraft.getInstance();
        var bar = event.getBossEvent();
        if (mc.level == null || mc.player == null || !AbyssalHudRenderer.ready()
                || !(bar.getName().getContents() instanceof TranslatableContents text)
                || !text.getKey().equals("guardian.shenronvoid.abyssal")) return;
        var row = ROWS.computeIfAbsent(bar.getId(), Row::new);
        if (row.boss == null || row.boss.isRemoved() || row.boss.level() != mc.level) {
            row.boss = null;
            for (var boss : TRACKED) {
                var hud = GuardianAppearance.abyssalHud(boss);
                if (!boss.isRemoved() && boss.level() == mc.level && hud != null && bar.getId().equals(hud.bar())) {
                    row.boss = boss;
                    break;
                }
            }
        }
        row.title = bar.getName();
        row.shown = true;
        row.shownAt = mc.gui.getGuiTicks();
        row.seenAlive |= row.boss != null && row.boss.isAlive();
        event.setCanceled(true);
        if (mc.options.hideGui || row.boss != null && DomainClient.introducing(row.boss) || row.boss != null && row.boss.isDeadOrDying() && !row.seenAlive) {
            event.setIncrement(0);
            return;
        }
        int phase = switch (bar.getColor()) { case GREEN -> 2; case WHITE -> 3; default -> 1; };
        row.drawFrame(row.shownAt, event.getPartialTick().getGameTimeDeltaPartialTick(false), bar.getProgress(), phase);
        event.setIncrement(draw(event.getGuiGraphics(), row, Math.max(0, event.getY() - 9)));
    }

    public static int phase(UUID owner, int fallback) {
        for (var row : ROWS.values()) {
            if (row.shown && row.state.phase > 0 && row.boss != null && owner.equals(row.boss.getUUID()))
                return row.state.phase;
        }
        return fallback;
    }

    @SubscribeEvent public static void end(RenderGuiLayerEvent.Post event) {
        if (ROWS.isEmpty() || !event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY)) return;
        var mc = Minecraft.getInstance();
        int tick = mc.gui.getGuiTicks();
        for (var it = ROWS.values().iterator(); it.hasNext();) {
            Row row = it.next();
            if (row.shown) continue;
            Warden boss = row.boss;
            if (boss == null || boss.isRemoved() || boss.level() != mc.level || !AbyssalHudRenderer.ready()) {
                it.remove();
                continue;
            }
            if (!row.outro) row.outro = row.seenAlive && tick - row.shownAt <= 5 && boss.isDeadOrDying();
            if (row.outro && boss.deathTime < Clip.DEATH.duration) {
                if (!mc.options.hideGui) {
                    row.drawFrame(tick, event.getPartialTick().getGameTimeDeltaPartialTick(false), 0, row.state.phase);
                    int top = DomainHud.nextBossRow();
                    DomainHud.reserveBossRow(top, draw(event.getGuiGraphics(), row, top));
                }
            } else if (tick - row.shownAt > 5) it.remove();
        }
    }

    private static int draw(GuiGraphics g, Row row, int top) {
        float width = Math.min(g.guiWidth() - 12f, Math.min(435, Math.max(288, g.guiWidth() * .55f)));
        float room = Math.min(g.guiHeight() * .16f, g.guiHeight() / 3f - top - 9);
        float scale = Math.min(width / 718, room / 120);
        if (scale <= 0) return 0;
        AbyssalHudRenderer.draw(g, row.state, row.title, top, scale);
        return Mth.ceil(120 * scale) + 3;
    }
}
