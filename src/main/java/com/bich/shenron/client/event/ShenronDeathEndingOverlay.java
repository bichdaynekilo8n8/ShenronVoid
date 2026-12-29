package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.screen.ShenronEndingScreen;
import com.bich.shenron.client.renderer.ShenronSovereignDeathRenderer;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static com.bich.shenron.entity.ShenronDeathCinematic.FAREWELL;
import static com.bich.shenron.entity.ShenronDeathCinematic.AFTERGLOW;
import static com.bich.shenron.entity.ShenronDeathCinematic.SILENCE;
import static com.bich.shenron.entity.ShenronDeathCinematic.smooth;

/**
 * Runs the ending as a non-blocking HUD overlay. Opening a Screen captures
 * all mouse and keyboard input even with isPauseScreen() == false, so the
 * previous implementation left players unable to move or attack.
 */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronDeathEndingOverlay {
    // Arm while Shenron still exists. The last of 50 XP showers launches at
    // tick 538, and the boss is removed at tick 542.
    private static final int OVERLAY_ARM_TICK = 520;
    // Start the END scene near tick 620 so every XP burst has time to scatter
    // and fall before the credits replace the world view.
    private static final int OVERLAY_DELAY_TICKS = 100;
    private static final double WATCH_RANGE = 96.0D;
    private static final List<Component> FAREWELL_LINES = List.of(
            Component.translatable("cinematic.shenron.last_covenant.farewell.first"),
            Component.translatable("cinematic.shenron.last_covenant.farewell.second"));

    private static Level trackedLevel;
    private static UUID lastShownBoss;
    private static UUID pendingBoss;
    private static ShenronMusicPacket pendingCovenant;
    private static long covenantEndingAt;
    private static int pendingTicks;
    private static ShenronEndingScreen currentEnding;

    private ShenronDeathEndingOverlay() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null
                || !minecraft.player.isAlive()) {
            stopEnding();
            trackedLevel = null;
            lastShownBoss = null;
            pendingBoss = null;
            pendingCovenant = null;
            return;
        }

        if (minecraft.level != trackedLevel) {
            stopEnding();
            trackedLevel = minecraft.level;
            lastShownBoss = null;
            pendingBoss = null;
            pendingCovenant = null;
        }
        ShenronMusicPacket completed = ShenronMusicPacket.consumeDeathEnding(minecraft.level);
        if (completed != null && !completed.bossId().equals(lastShownBoss)
                && watchesScene(minecraft, completed.deathScene())) {
            pendingCovenant = completed;
            var afterglow = ShenronMusicPacket.deathAfterglow(minecraft.level);
            covenantEndingAt = minecraft.level.getGameTime() + AFTERGLOW
                    - (afterglow == null ? 0 : ShenronMusicPacket.afterglowAge(minecraft.level, afterglow));
        }
        if (pendingCovenant != null && minecraft.level.getGameTime() >= covenantEndingAt) {
            stopEnding();
            lastShownBoss = pendingCovenant.bossId();
            pendingCovenant = null;
            pendingBoss = null;
            currentEnding = new ShenronEndingScreen(minecraft.level, true);
            return;
        }
        if (currentEnding != null) {
            if (!currentEnding.tick()) currentEnding = null;
            return;
        }
        if (pendingBoss != null) {
            if (++pendingTicks >= OVERLAY_DELAY_TICKS) {
                lastShownBoss = pendingBoss;
                pendingBoss = null;
                minecraft.getMusicManager().stopPlaying();
                currentEnding = new ShenronEndingScreen(minecraft.level);
            }
            return;
        }

        ShenronBossEntity dyingBoss = minecraft.level.getEntitiesOfClass(
                        ShenronBossEntity.class,
                        minecraft.player.getBoundingBox().inflate(WATCH_RANGE),
                        boss -> !boss.isShadowClone()
                                && boss.isDeathCinematic()
                                && !boss.isLastCovenant()
                                && boss.getDeathCinematicTicks() >= OVERLAY_ARM_TICK)
                .stream()
                .min(Comparator.comparingDouble(boss -> boss.distanceToSqr(minecraft.player)))
                .orElse(null);

        if (dyingBoss != null && !dyingBoss.getUUID().equals(lastShownBoss)) {
            pendingBoss = dyingBoss.getUUID();
            pendingTicks = 0;
        }
    }

    /**
     * The player can have thousands of health points, which makes vanilla
     * render dozens of heart rows. Those rows visually cover the ending.
     * Suppress HUD layers only during the fullscreen credits; we never alter
     * the real health, input bindings, GUI scale, or the player's hide-GUI
     * preference. RenderGuiEvent.Post still renders our independent overlay.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (currentEnding != null && Minecraft.getInstance().screen == null) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null) return;
        // A HUD overlay leaves game controls untouched; chat/inventory work.
        if (currentEnding != null) {
            currentEnding.render(event.getGuiGraphics(),
                    event.getPartialTick().getGameTimeDeltaPartialTick(false));
        } else if (minecraft.level != null && minecraft.player != null) {
            var scene = ShenronMusicPacket.lastCovenant(minecraft.level);
            if (scene != null && watchesScene(minecraft, scene.packet().deathScene())) {
                float ticks = scene.ticks(minecraft.level.getGameTime())
                        + event.getPartialTick().getGameTimeDeltaPartialTick(false);
                int alpha = Math.round(255 * smooth(ticks, FAREWELL + 2, FAREWELL + 17)
                        * (1 - smooth(ticks, SILENCE - 23, SILENCE - 6)));
                if (alpha > 4) {
                    GuiGraphics graphics = event.getGuiGraphics();
                    int width = Math.max(1, Math.min(380, graphics.guiWidth() - 24));
                    var lines = new java.util.ArrayList<net.minecraft.util.FormattedCharSequence>();
                    for (Component verse : FAREWELL_LINES) lines.addAll(minecraft.font.split(verse, width));
                    int step = minecraft.font.lineHeight + 4;
                    int y = Math.max(6, Math.min(graphics.guiHeight() * 3 / 4,
                            graphics.guiHeight() - lines.size() * step - 10));
                    int center = graphics.guiWidth() / 2;
                    for (var line : lines) {
                        if (y + step >= graphics.guiHeight()) break;
                        int textWidth = minecraft.font.width(line);
                        graphics.fill(center - textWidth / 2 - 5, y - 2, center + (textWidth + 1) / 2 + 5,
                                y + minecraft.font.lineHeight + 1, alpha * 3 / 5 << 24 | 0x080410);
                        graphics.drawCenteredString(minecraft.font, line, center, y, alpha << 24 | 0xE8E6FF);
                        y += step;
                    }
                }
                return;
            }

            if (com.bich.shenron.client.renderer.CinematicMaterials.reduced()) return;
            // The dragon rays finish at death tick 400. Add a quick white
            // flash for nearby players, without using an input-capturing Screen.
            ShenronBossEntity boss = minecraft.level.getEntitiesOfClass(
                    ShenronBossEntity.class,
                    minecraft.player.getBoundingBox().inflate(WATCH_RANGE),
                    entity -> !entity.isShadowClone()
                            && !entity.isPhase5()
                            && entity.isDeathCinematic()
                            && entity.getDeathCinematicTicks() >= 396
                            && entity.getDeathCinematicTicks() < 404
            ).stream().findFirst().orElse(null);
            if (boss != null) {
                int ticks = boss.getDeathCinematicTicks() - 396;
                float intensity = ticks < 2 ? (ticks + 1) / 2.0F
                        : (8 - ticks) / 6.0F;
                int alpha = Math.max(0, Math.min(190,
                        Math.round(190.0F * intensity)));
                GuiGraphics graphics = event.getGuiGraphics();
                graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(),
                        (alpha << 24) | 0xF8FCFF);
            }
        }
    }

    private static boolean watchesScene(Minecraft client, ShenronMusicPacket.DeathScene scene) {
        var center = scene.layout() == 0 ? scene.origin() : AltarEncounter.anchor();
        double reach = Math.max(WATCH_RANGE, ShenronSovereignDeathRenderer.radius(scene.layout()) + 16);
        return client.player.distanceToSqr(center) <= reach * reach;
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        // K skips while the mouse stays captured for normal gameplay.
        if (currentEnding != null && Minecraft.getInstance().screen == null
                && event.getAction() == GLFW.GLFW_PRESS
                && event.getKey() == GLFW.GLFW_KEY_K) {
            stopEnding();
        }
    }

    private static void stopEnding() {
        if (currentEnding != null) {
            currentEnding.stop();
            currentEnding = null;
        }
    }
}
