package com.bich.shenron.client.event;

import com.bich.shenron.combat.AbsoluteCommandPacket;
import com.bich.shenron.combat.AbsoluteCommandRules;
import com.bich.shenron.world.altar.CovenantClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.UUID;

import static com.bich.shenron.combat.AbsoluteCommandPacket.*;

/** Receives deadlines from the server and interpolates the progress bar with render time. */
@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class AbsoluteCommandHud {
    private static final String KEY = "absolute_command.shenronvoid.";
    private static final Item[] ICONS = {Items.IRON_SWORD, Items.ENDER_EYE, Items.SHIELD, Items.HEAVY_WEIGHTED_PRESSURE_PLATE,
            Items.ELYTRA, Items.APPLE, Items.LEATHER_BOOTS, Items.CROSSBOW, Items.POINTED_DRIPSTONE, Items.STONE_SLAB};
    private static final LinkedHashMap<UUID, Notice> NOTICES = new LinkedHashMap<>();
    private static final LinkedHashMap<UUID, Long> SERIALS = new LinkedHashMap<>();
    private record Notice(AbsoluteCommandPacket packet, long pulse) { }

    private AbsoluteCommandHud() { }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        NOTICES.clear();
        SERIALS.clear();
        INBOX.clear();
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.isAlive()) {
            NOTICES.clear();
            return;
        }
        long now = mc.level.getGameTime();
        NOTICES.values().removeIf(n -> now >= n.packet.tick() + n.packet.ticks());
        for (var entry : INBOX.entrySet()) {
            var p = entry.getValue();
            if (!INBOX.remove(entry.getKey(), p) || p.serial() <= SERIALS.getOrDefault(entry.getKey(), -1L)) continue;
            if (SERIALS.size() >= 128 && !SERIALS.containsKey(p.owner())) SERIALS.pollFirstEntry();
            SERIALS.put(p.owner(), p.serial());
            if (p.stage() == CLEAR || now >= p.tick() + p.ticks()) NOTICES.remove(p.owner());
            else {
                var old = NOTICES.get(p.owner());
                long pulse = old != null && old.packet.stage() == p.stage() && old.packet.violated() == p.violated()
                        ? old.pulse : now;
                NOTICES.put(p.owner(), new Notice(p, pulse));
            }
        }
    }

    @SubscribeEvent public static void draw(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui || NOTICES.isEmpty()) return;
        var gui = event.getGuiGraphics();
        double time = mc.level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (!CovenantClientConfig.REDUCED.get() && !CovenantClientConfig.REALITY_REDUCED_FLASH.get()) pulse(gui, time);
        int width = gui.guiWidth(), y = Math.max(37, gui.guiHeight() / 7);
        for (Notice notice : NOTICES.values()) {
            var p = notice.packet;
            double remaining = p.tick() + p.ticks() - time;
            if (remaining <= 0) continue;
            boolean order = p.stage() == PREPARATION || p.stage() == ENFORCEMENT;
            boolean countdown = order || p.stage() == SEALED;
            boolean warned = order && p.violated();
            int height = warned ? 57 : countdown ? 45 : 31;
            if (y + height > gui.guiHeight() - 8) break;
            int color = tint(p), titleY = y + 5;
            Component title = Component.translatable(KEY + (p.stage() == ENFORCEMENT ? "enforcement" : "title"));
            Component line = Component.translatable(KEY + (order ? "rule." + p.command() : "stage." + p.stage()));
            Component status = Component.translatable(KEY + "violated");
            Component timer = Component.translatable(KEY + (p.stage() == PREPARATION ? "prepare_time" : "time"),
                    String.format(Locale.ROOT, "%.1f", Math.ceil(remaining * .5) / 10));
            int icon = order && p.command() >= 0 && p.command() < ICONS.length ? p.command() : -1;
            int wanted = Math.max(mc.font.width(title), mc.font.width(line) + (icon >= 0 ? 22 : 0));
            if (warned) wanted = Math.max(wanted, mc.font.width(status));
            int panel = Math.min(width - 12, Math.max(166, wanted + 19)), left = (width - panel) / 2;
            gui.fill(left, y, left + panel, y + height, 0xD2120A1D);
            gui.fill(left, y, left + panel, y + 1, color);
            int strength = 38 + (int) (108 * (.5 + .5 * Math.sin(time * (order && remaining <= 20 ? .78 : .24))));
            int accent = strength << 24 | (color & 0xffffff);
            gui.fill(left - 2, y + 3, left, y + height - 3, accent);
            gui.fill(left + panel, y + 3, left + panel + 2, y + height - 3, accent);
            text(gui, title, width / 2F, titleY, panel - 12, color);
            if (icon >= 0) gui.renderFakeItem(ICONS[icon].getDefaultInstance(), left + 5, y + 13);
            text(gui, line, width / 2F + (icon >= 0 ? 8 : 0), y + 17, panel - (icon >= 0 ? 30 : 12), 0xfff3eaff);
            if (warned) text(gui, status, width / 2F, y + 29, panel - 12, color);
            if (countdown) {
                text(gui, timer, width / 2F, y + (warned ? 42 : 29), panel - 12, color);
                int total = p.stage() == PREPARATION ? AbsoluteCommandRules.PREPARATION_TICKS :
                        p.stage() == ENFORCEMENT ? AbsoluteCommandRules.ENFORCEMENT_TICKS : AbsoluteCommandRules.PENALTY_TICKS;
                int bar = (int) ((panel - 8) * Math.clamp(remaining / total, 0, 1));
                gui.fill(left + 4, y + height - 4, left + panel - 4, y + height - 2, 0x603f3155);
                gui.fill(left + 4, y + height - 4, left + 4 + bar, y + height - 2, color);
            }
            y += height + 5;
        }
    }

    private static void text(GuiGraphics gui, Component value, float x, int y, int available, int color) {
        var font = Minecraft.getInstance().font;
        float scale = Math.min(1, available / (float) Math.max(1, font.width(value)));
        gui.pose().pushPose();
        gui.pose().translate(x, y, 0);
        gui.pose().scale(scale, scale, 1);
        gui.drawCenteredString(font, value, 0, 0, color);
        gui.pose().popPose();
    }

    private static int tint(AbsoluteCommandPacket p) {
        return p.stage() == RESTORED || p.stage() == OBEYED ? 0xff9deedb : p.violated() ? 0xffff829d
                : p.stage() == PREPARATION ? 0xffdad0ed : 0xffd6adff;
    }

    private static void pulse(GuiGraphics gui, double time) {
        Notice latest = null;
        for (Notice n : NOTICES.values()) if (latest == null || n.pulse > latest.pulse) latest = n;
        if (latest == null) return;
        double age = time - latest.pulse;
        if (age < 0 || age >= 13) return;
        double fade = 1 - age / 13;
        int color = tint(latest.packet) & 0xffffff;
        int edge = (int) (fade * fade * (latest.packet.violated() ? 48 : 34)) << 24 | color;
        int width = gui.guiWidth(), height = gui.guiHeight(), band = Math.max(6, height / 8);
        gui.fillGradient(0, 0, width, band, edge, color);
        gui.fillGradient(0, height - band, width, height, color, edge);
    }
}
