package com.bich.shenron.client.event;

import com.bich.shenron.combat.AbsoluteCommandPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Compact, non-blocking HUD. Every timer is periodically corrected by the server. */
@EventBusSubscriber(modid = "shenronvoid", value = Dist.CLIENT)
public final class AbsoluteCommandHud {
    private record Notice(int command, int ticks, int stage) { }
    private static final Map<UUID, Notice> NOTICES = new HashMap<>();
    private AbsoluteCommandHud() { }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.isAlive()) {
            NOTICES.clear(); AbsoluteCommandPacket.INBOX.clear(); return;
        }
        if (!mc.isPaused()) NOTICES.replaceAll((id, n) -> new Notice(n.command, n.ticks - 1, n.stage));
        NOTICES.values().removeIf(n -> n.ticks <= 0);
        for (var e : AbsoluteCommandPacket.INBOX.entrySet()) {
            var p = e.getValue();
            if (AbsoluteCommandPacket.INBOX.remove(e.getKey(), p)) {
                if (p.stage() == AbsoluteCommandPacket.CLEAR) NOTICES.remove(e.getKey());
                else NOTICES.put(e.getKey(), new Notice(p.command(), p.ticks(), p.stage()));
            }
        }
    }
    @SubscribeEvent public static void draw(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance(); if (mc.player == null || mc.options.hideGui || NOTICES.isEmpty()) return;
        var gui = event.getGuiGraphics();
        int width = gui.guiWidth(), y = Math.max(46, gui.guiHeight() / 5);
        double time = mc.level == null ? 0.0D : mc.level.getGameTime()
                + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Notice n : NOTICES.values()) {
            if (y + 56 > gui.guiHeight() - 8) break; // never obscure the full screen in multiplayer
            boolean command = n.stage == AbsoluteCommandPacket.COMMAND;
            int color = command ? 0xFFE9BDFF : n.stage == AbsoluteCommandPacket.SEALED ? 0xFFFF717F : 0xFF80FFCB;
            Component title = Component.translatable("absolute_command.shenronvoid.title");
            Component text = Component.translatable(command ? "absolute_command.shenronvoid.rule." + n.command
                    : "absolute_command.shenronvoid.stage." + n.stage);
            int panel = Math.min(width - 12, Math.max(250, mc.font.width(text) + 24));
            int left = (width - panel) / 2;
            gui.fill(left, y, left + panel, y + 56, 0xD512081D);
            // The final second beats faster to warn before the sealed verdict.
            // This is a GUI-only cue; the server still owns all 100/600 ticks.
            double speed = command && n.ticks <= 20 ? .9D : command ? .28D : .13D;
            float pulse = (float) (.5D + .5D * Math.sin(time * speed));
            int warningAlpha = 30 + Math.round(pulse * 100.0F);
            int accent = (warningAlpha << 24) | (color & 0x00FFFFFF);
            gui.fill(left - 2, y + 4, left, y + 52, accent);
            gui.fill(left + panel, y + 4, left + panel + 2, y + 52, accent);
            gui.fill(left, y, left + panel, y + 1, color);
            gui.drawCenteredString(mc.font, title, width / 2, y + 6, color);
            float scale = Math.min(1F, (panel - 16F) / Math.max(1, mc.font.width(text)));
            gui.pose().pushPose(); gui.pose().translate(width / 2F, y + 22F, 0); gui.pose().scale(scale, scale, 1F);
            gui.drawCenteredString(mc.font, text, 0, 0, 0xFFFFFFFF); gui.pose().popPose();
            if (command || n.stage == AbsoluteCommandPacket.SEALED) {
                gui.drawCenteredString(mc.font, Component.literal(String.format(java.util.Locale.ROOT, "%.1f s", n.ticks / 20F)),
                        width / 2, y + 36, color);
                float ratio = Math.min(1F, n.ticks / (command ? 100F : 600F));
                gui.fill(left + 4, y + 52, left + 4 + (int)((panel - 8) * ratio), y + 54, color);
                if (command && n.ticks <= 20)
                    gui.fill(left + 4, y + 50, left + panel - 4, y + 51, accent);
            }
            y += 62;
        }
    }
}
