package com.bich.shenron.client.renderer.wither;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.DomainHud;
import com.bich.shenron.client.model.GuardianRig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.RelicEnergy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent.BossEventProgress;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Replace exactly the vanilla row whose server UUID is bound to this tracked Wither. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class WitherBossHud {
    private static final ArrayList<WitherBoss> tracked = new ArrayList<>();
    private static final HashMap<UUID,Row> rows = new HashMap<>();

    private WitherBossHud() {}

    public static void install(GuardianRig.Loaded<WitherBoss> rig, ResourceManager resources) {
        rows.clear();
        WitherHudModel.instance = null;
        if (rig == null || rig.armor() == null || resources.getResource(ResourceLocation.parse(
                "shenronvoid:textures/gui/guardian_wither/apocalypse.png")).isEmpty()) return;
        try {
            WitherHudModel.instance = new WitherHudModel(rig);
        } catch (RuntimeException ex) {
            ShenronMod.LOGGER.warn("Incompatible Wither HUD skeleton, using the vanilla boss bar",ex);
        }
    }

    private static final class Row {
        final WitherBoss boss;
        final WitherHudState state;
        final long awakenedAt;
        Component title;
        int lastSeen, phase;
        boolean drawn, outro;

        Row(WitherBoss boss) {
            this.boss = boss;
            awakenedAt = GuardianAppearance.started(boss);
            state = new WitherHudState(boss.getUUID().hashCode());
        }

        int draw(GuiGraphics gui, int top, float partial, boolean forming) {
            float width = Math.min(gui.guiWidth()-16, Math.min(410,Math.max(274,gui.guiWidth()*.51f)));
            float height = Math.min(gui.guiHeight()*.165f,gui.guiHeight()*.5f-top-12);
            if (rows.size()>1) height = Math.min(height,Math.max(24,(gui.guiHeight()/3f-13)/rows.size()-2));
            float scale = Math.min(width/718,height/120);
            if (scale <= 0) return 0;
            state.sample(boss,partial,phase,forming);
            WitherHudRenderer.draw(gui,boss,state,top,scale);
            return (int)Math.ceil(120*scale)+2;
        }
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof WitherBoss boss && !tracked.contains(boss))
            tracked.add(boss);
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof WitherBoss boss) {
            tracked.remove(boss);
            rows.values().removeIf(row -> row.boss == boss);
        }
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            tracked.removeIf(boss -> boss.level() == event.getLevel());
            rows.values().removeIf(row -> row.boss.level() == event.getLevel());
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        tracked.clear();
        rows.clear();
    }

    @SubscribeEvent public static void begin(RenderGuiLayerEvent.Pre event) {
        if (!event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY)) return;
        for (Row row : rows.values()) row.drawn = false;
    }

    static boolean ownsBar(long started, UUID bound, UUID requested) {
        return started >= 0 && requested.equals(bound);
    }

    private static boolean ownsBar(WitherBoss boss, ClientLevel level, UUID id) {
        return level != null && boss.level() == level && RelicEnergy.DESTRUCTION.accepts(level.dimension())
                && !boss.isRemoved() && level.getEntity(boss.getId()) == boss
                && ownsBar(GuardianAppearance.started(boss), GuardianAppearance.witherBar(boss), id);
    }

    private static boolean ownsBar(Row row, ClientLevel level, UUID id) {
        return ownsBar(row.boss, level, id) && row.awakenedAt == GuardianAppearance.started(row.boss);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void bar(BossEventProgress event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null || mc.player.level() != level || mc.options.hideGui
                || WitherHudModel.instance == null) return;
        var bar = event.getBossEvent();
        UUID id = bar.getId();
        Row row = rows.get(id);
        if (row != null && !ownsBar(row, level, id)) {
            rows.remove(id);
            row = null;
        }
        if (row == null) {
            for (var boss : tracked) {
                if (ownsBar(boss, level, id) && boss.isAlive()) {
                    row = new Row(boss);
                    rows.put(id,row);
                    break;
                }
            }
        }
        if (row == null) return; // Keep vanilla visible while the tracking snapshot is in transit.
        boolean alreadyDrawn = row.drawn;
        row.drawn = true;
        row.lastSeen = mc.gui.getGuiTicks();
        if (alreadyDrawn || com.bich.shenron.client.renderer.DomainClient.introducing(row.boss)) {
            event.setCanceled(true);
            event.setIncrement(0);
            return;
        }
        // The entity name and ServerBossEvent can arrive in either order on rename.
        Component title = bar.getName();
        if (row.title != title || row.state.title == null) {
            row.title = title;
            row.state.title = title == null ? "W I T H E R" : title.getString();
        }
        boolean forming = bar.getColor() == BossEvent.BossBarColor.WHITE;
        int phase = GuardianAppearance.combat(row.boss).phase();
        row.phase = forming ? 0 : phase > 0 ? phase : switch (bar.getColor()) {
            case PURPLE -> 3;
            case YELLOW -> 2;
            default -> 1;
        };
        int height = row.draw(event.getGuiGraphics(), Math.max(0,event.getY()-9),
                event.getPartialTick().getGameTimeDeltaPartialTick(false),forming);
        if (height <= 0) return;
        event.setCanceled(true);
        event.setIncrement(Math.max(event.getIncrement(),height));
    }

    @SubscribeEvent public static void end(RenderGuiLayerEvent.Post event) {
        if (!event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY) || rows.isEmpty()) return;
        var mc = Minecraft.getInstance();
        int tick = mc.gui.getGuiTicks();
        for (var it = rows.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            Row row = entry.getValue();
            if (!ownsBar(row, mc.level, entry.getKey())) {
                it.remove();
                continue;
            }
            if (row.drawn) continue;
            if (!row.outro && tick-row.lastSeen<=5 && row.boss.isDeadOrDying()) row.outro = true;
            if (!row.outro && tick-row.lastSeen>5) {
                it.remove();
            } else if (row.outro && !mc.options.hideGui && WitherHudModel.instance != null) {
                int top = DomainHud.nextBossRow();
                DomainHud.reserveBossRow(top, row.draw(event.getGuiGraphics(), top,
                        event.getPartialTick().getGameTimeDeltaPartialTick(false), false));
            }
        }
    }
}
