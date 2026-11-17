package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A single compact HUD combining Shenron's separately synchronized HP and Shield. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronHealthBarOverlay {
    private static final String HEALTH_MARKER_KEY = "boss.shenronvoid.name";

    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_bossbar/shenron_bossbar_background.png");
    private static final ResourceLocation FILL = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_bossbar/shenron_bossbar_fill.png");
    private static final ResourceLocation OVERLAY = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_bossbar/shenron_bossbar_overlay.png");

    private static final int TEXTURE_WIDTH = 1024;
    private static final int TEXTURE_HEIGHT = 200;
    private static final int SOURCE_FILL_X = 95;
    private static final int SOURCE_FILL_Y = 87;
    private static final int SOURCE_FILL_WIDTH = 835;
    private static final int SOURCE_FILL_HEIGHT = 15;

    // One unified frame can be slightly wider while using much less screen height.
    private static final int HUD_WIDTH = 184;
    private static final int HUD_Y_OFFSET = -12;
    private static final int SHIELD_SOURCE_LEFT = 122;
    private static final int SHIELD_SOURCE_RIGHT = 900;
    private static final int SHIELD_SOURCE_Y = 107;

    private static float pendingHealth = 1.0F;
    private static boolean healthEventPending;
    private static boolean pendingPhaseThree;
    private static boolean pendingPhaseFour;
    private static boolean pendingPhaseFive;

    private static final Map<UUID, ShieldAnimationState> SHIELD_STATES = new HashMap<>();
    private static int cleanupCounter;

    private ShenronHealthBarOverlay() {
    }

    @SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        healthEventPending = false;
        SHIELD_STATES.clear();
        cleanupCounter = 0;
    }

    @SubscribeEvent
    public static void renderHealthBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        LerpingBossEvent boss = event.getBossEvent();
        if (!(boss.getName().getContents() instanceof TranslatableContents contents)
                || !HEALTH_MARKER_KEY.equals(contents.getKey())) {
            return;
        }

        // HP is registered immediately before Shenron's Shield BossEvent.
        // Its Y increment is zero, and the following Shield event draws both.
        event.setCanceled(true);
        pendingHealth = sanitize(boss.getProgress());
        // The server uses this otherwise-hidden vanilla style as a reliable
        // phase marker; color alone is ambiguous during Phase 2 rage.
        pendingPhaseThree = boss.getOverlay() == BossEvent.BossBarOverlay.NOTCHED_20;
        pendingPhaseFour = boss.getOverlay() == BossEvent.BossBarOverlay.NOTCHED_12;
        pendingPhaseFive = boss.getOverlay() == BossEvent.BossBarOverlay.NOTCHED_10;
        healthEventPending = true;
        event.setIncrement(0);
    }

    /** Called only for Shenron's Shield event; never alters server HP or Shield. */
    static void renderCombined(CustomizeGuiOverlayEvent.BossEventProgress event,
                               float shieldProgress) {
        // An orphan Shield event must never reuse another boss's HP or phase.
        if (!healthEventPending) { event.setIncrement(0); return; }
        float progress = pendingHealth;
        boolean phaseThree = pendingPhaseThree;
        boolean phaseFour = pendingPhaseFour;
        boolean phaseFive = pendingPhaseFive;
        healthEventPending = false;
        int phase = phaseFive ? 5 : phaseFour ? 4 : phaseThree ? 3 : 1;
        boolean finalRage = false;
        float shield = sanitize(shieldProgress);
        long now = System.nanoTime();
        double seconds = now / 1_000_000_000.0D;

        UUID shieldId = event.getBossEvent().getId();
        var client = Minecraft.getInstance();
        com.bich.shenron.entity.ShenronBossEntity hudOwner = null;
        if (client.level != null) for (var entity : client.level.entitiesForRendering()) {
            if (entity instanceof com.bich.shenron.entity.ShenronBossEntity shenron
                    && shenron.getShieldHudId().filter(shieldId::equals).isPresent()) {
                hudOwner = shenron;
                // Each multiplayer bossbar has its own UUID. Read the synced
                // phase from that specific actor, never from the nearest boss.
                phase = shenron.getCombatPhase();
                phaseThree = phase == 3;
                phaseFive = phase == 5;
                finalRage = shenron.isFinalRage();
                if (finalRage)
                    progress = shenron.getFinalRageProgress(
                            event.getPartialTick().getGameTimeDeltaPartialTick(false));
                else if (shenron.hasCinematicPose())
                    // Committed metadata gives an exact zero at entry and respects WAIT.
                    // Vanilla interpolation otherwise retains HP from the previous phase.
                    progress = sanitize(shenron.getDisplayedBossHealth() / shenron.getMaxHealth());
                break;
            }
        }
        ShieldAnimationState shieldState = SHIELD_STATES.computeIfAbsent(
                shieldId, ignored -> new ShieldAnimationState(shield)
        );
        // Phase 5's existing rune/shards share the raw impact boundary with its new VFX.
        // Fill still uses the original interpolated Shield value below.
        shieldState.observe(phaseFive && hudOwner != null ? sanitize(hudOwner.getShieldRatio()) : shield, now);

        GuiGraphics graphics = event.getGuiGraphics();
        int width = Math.max(1, Math.min(HUD_WIDTH, graphics.guiWidth() - 16));
        int height = Math.max(1, Math.round(width * TEXTURE_HEIGHT / (float) TEXTURE_WIDTH));
        int x = (graphics.guiWidth() - width) / 2;
        int y = Math.max(0, event.getY() + HUD_Y_OFFSET);

        graphics.pose().pushPose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        try {
            blitWhole(graphics, BACKGROUND, x, y, width, height);

            // Clip only the actual magenta track, never the wings or energy tassels.
            int left = x + Math.round(SOURCE_FILL_X * width / (float) TEXTURE_WIDTH);
            int right = x + Math.round((SOURCE_FILL_X + SOURCE_FILL_WIDTH)
                    * width / (float) TEXTURE_WIDTH);
            int top = y + Math.round(SOURCE_FILL_Y * height / (float) TEXTURE_HEIGHT);
            int bottom = y + Math.round((SOURCE_FILL_Y + SOURCE_FILL_HEIGHT)
                    * height / (float) TEXTURE_HEIGHT);
            int trackWidth = Math.max(0, right - left);
            int filled = progress >= 1.0F ? trackWidth : Mth.floor(trackWidth * progress);

            if (filled > 0 && bottom > top) {
                graphics.enableScissor(left, top, left + filled, bottom);
                try {
                    blitWhole(graphics, FILL, x, y, width, height);
                    renderHealthSparkles(graphics, left, top, filled, bottom, seconds);
                } finally {
                    graphics.disableScissor();
                }
            }

            // Frame, horns, and hanging effects always render at their full width.
            blitWhole(graphics, OVERLAY, x, y, width, height);

            // A slim second resource lies inside the lower black-purple rail.
            // Both HUD values animate independently without a second big frame.
            renderShieldTrack(graphics, x, y, width, height, shield,
                    shieldState, now, seconds);

            if (phaseFive && hudOwner != null) renderSovereign(graphics, hudOwner,
                    x, y, width, height, left, right, top, bottom, progress, shield,
                    event.getPartialTick().getGameTimeDeltaPartialTick(false));
            if (phaseThree) {
                int shieldLeft = x + Math.round(SHIELD_SOURCE_LEFT * width / (float) TEXTURE_WIDTH);
                int shieldRight = x + Math.round(SHIELD_SOURCE_RIGHT * width / (float) TEXTURE_WIDTH);
                int shieldY = y + Math.round(SHIELD_SOURCE_Y * height / (float) TEXTURE_HEIGHT);
                ShenronPhase3HudEffects.render(graphics, left, top, right, bottom,
                        shieldLeft, shieldRight, shieldY, seconds);
            }
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
            graphics.pose().popPose();
        }

        renderGothicTitle(graphics, event.getY(), seconds, phase, finalRage);

        event.setIncrement(Math.max(event.getIncrement(), height + 8));

        if (++cleanupCounter >= 240) {
            cleanupCounter = 0;
            SHIELD_STATES.entrySet().removeIf(entry ->
                    now - entry.getValue().lastSeenNanos > 15_000_000_000L);
        }
    }

    private static void renderSovereign(GuiGraphics g, com.bich.shenron.entity.ShenronBossEntity boss,
                                        int x, int y, int width, int height,
                                        int left, int right, int top, int bottom,
                                        float health, float armor, float partial) {
        int armorLeft = x + Math.round(SHIELD_SOURCE_LEFT * width / (float) TEXTURE_WIDTH);
        int armorRight = x + Math.round(SHIELD_SOURCE_RIGHT * width / (float) TEXTURE_WIDTH);
        int armorY = y + Math.round(SHIELD_SOURCE_Y * height / (float) TEXTURE_HEIGHT);
        int runeX = armorLeft - Math.max(3, Math.round(width * 0.045F));
        ShenronPhase5HudEffects.render(g, boss, x, y, width, height, left, right, top, bottom,
                armorLeft, armorRight, armorY, runeX, health, armor, partial);
    }

    private static float sanitize(float value) {
        return Float.isFinite(value) ? Mth.clamp(value, 0.0F, 1.0F) : 0.0F;
    }

    /** Secondary cyan energy fits inside the existing Gothic lower rim. */
    private static void renderShieldTrack(GuiGraphics graphics, int x, int y,
                                          int width, int height, float shield,
                                          ShieldAnimationState state, long now,
                                          double seconds) {
        int left = x + Math.round(SHIELD_SOURCE_LEFT * width / (float) TEXTURE_WIDTH);
        int right = x + Math.round(SHIELD_SOURCE_RIGHT * width / (float) TEXTURE_WIDTH);
        int trackY = y + Math.round(SHIELD_SOURCE_Y * height / (float) TEXTURE_HEIGHT);
        int runeX = left - Math.max(3, Math.round(width * 0.045F));
        renderShieldTrackAt(graphics, left, right, trackY, runeX, shield,
                state, now, seconds, true);
    }

    /** Shared with Lindver: identical 1px rail, sweep, break and recharge effects. */
    public static void renderShieldTrackAt(GuiGraphics graphics, int left, int right,
                                           int trackY, int runeX, float shield,
                                           ShieldAnimationState state, long now,
                                           double seconds, boolean renderRune) {
        // One GUI pixel is enough at the normal HUD scale and keeps the strip
        // clear of the dangling magenta details directly below the frame.
        int thickness = 1;
        int available = Math.max(0, right - left);
        if (available == 0) {
            return;
        }

        // The empty track stays nearly black. It never suggests missing Shield
        // is still bright/full, and it does not produce a solid opaque square.
        graphics.fill(left, trackY, right, trackY + thickness, 0xC8061422);

        int filled = shield >= 1.0F ? available : Mth.floor(available * shield);
        if (filled > 0) {
            int end = left + filled;
            graphics.enableScissor(left, trackY, end, trackY + thickness);
            try {
                graphics.fill(left, trackY, end, trackY + thickness, 0xFF009CA8);
                graphics.fill(left, trackY, end, trackY + 1, 0xFF67F4FA);

                float breath = (float) (0.5D + 0.5D * Math.sin(seconds * 3.6D));
                int glowAlpha = 16 + Math.round(40.0F * breath);
                graphics.fill(left, trackY, end, trackY + thickness,
                        (glowAlpha << 24) | 0xB9FFFF);

                int sweep = left - 4 + (int) ((seconds * 21.0D) % (filled + 8));
                for (int delta = -2; delta <= 2; delta++) {
                    int px = sweep + delta;
                    if (px >= left && px < end) {
                        int a = 56 - Math.abs(delta) * 16;
                        graphics.fill(px, trackY, px + 1, trackY + thickness,
                                (a << 24) | 0xECFFFF);
                    }
                }

                float rechargeAge = state.rechargeAge(now);
                if (rechargeAge >= 0.0F) {
                    int a = Math.round((1.0F - rechargeAge) * 95.0F);
                    graphics.fill(left, trackY, end, trackY + thickness,
                            (a << 24) | 0xA9FFFF);
                }
            } finally {
                graphics.disableScissor();
            }
        }

        if (!renderRune) return;

        // A restrained four-point Void Armor rune replaces the giant sci-fi
        // orb of the separate armor HUD; no new texture is required.
        int runeY = trackY + thickness / 2;
        float breakAge = state.breakAge(now);
        float pulse = (float) (0.5D + 0.5D * Math.sin(seconds * 4.8D));
        int runeAlpha = shield > 0.0F ? 150 + Math.round(pulse * 105.0F) : 45;
        if (breakAge >= 0.0F) {
            runeAlpha = Math.round((1.0F - breakAge) * 255.0F);
        }
        drawArmorRune(graphics, runeX, runeY, Mth.clamp(runeAlpha, 0, 255));

        if (breakAge >= 0.0F) {
            int a = Mth.clamp(Math.round(180.0F * (1.0F - breakAge)), 0, 180);
            int shardColor = (a << 24) | 0xCCFFFF;
            int radius = 2 + Math.round(breakAge * 3.0F);
            graphics.fill(runeX - radius, runeY, runeX - radius + 1, runeY + 1, shardColor);
            graphics.fill(runeX + radius, runeY, runeX + radius + 1, runeY + 1, shardColor);
            graphics.fill(runeX, runeY - radius, runeX + 1, runeY - radius + 1, shardColor);
            graphics.fill(runeX, runeY + radius, runeX + 1, runeY + radius + 1, shardColor);
        }
    }

    static void drawArmorRune(GuiGraphics graphics, int x, int y, int alpha) {
        int center = (alpha << 24) | 0xD8FFFF;
        int edge = ((alpha / 2) << 24) | 0x4FE4F4;
        graphics.fill(x, y, x + 1, y + 1, center);
        graphics.fill(x - 2, y, x, y + 1, edge);
        graphics.fill(x + 1, y, x + 3, y + 1, edge);
        graphics.fill(x, y - 2, x + 1, y, edge);
        graphics.fill(x, y + 1, x + 1, y + 3, edge);
    }

    public static final class ShieldAnimationState {
        private float previous;
        private long breakAt = -1L;
        private long rechargeAt = -1L;
        private long lastSeenNanos;

        public ShieldAnimationState(float initial) {
            previous = initial;
        }

        public void observe(float next, long now) {
            if (previous > 0.0F && next <= 0.0F) {
                breakAt = now;
            }
            if (next > previous + 0.005F) {
                rechargeAt = now;
            }
            previous = next;
            lastSeenNanos = now;
        }

        private float breakAge(long now) {
            return age(now, breakAt, 700_000_000L);
        }

        private float rechargeAge(long now) {
            return age(now, rechargeAt, 500_000_000L);
        }

        private static float age(long now, long start, long length) {
            return start < 0L || now < start || now - start >= length
                    ? -1.0F : (now - start) / (float) length;
        }
    }

    /** White-pink sheen and independently fading pixel-stars, clipped to HP. */
    public static void renderHealthSparkles(GuiGraphics graphics, int left,
                                             int top, int filled, int bottom,
                                             double seconds) {
        if (filled <= 0 || bottom <= top) {
            return;
        }

        // A thin highlight crosses only the surviving portion of the bar.
        // Per-column fade avoids a glowing rectangular block at the sweep edge.
        int sweepX = left - 4 + (int) ((seconds * 24.0D) % (filled + 8));
        for (int d = -2; d <= 2; d++) {
            int sx = sweepX + d;
            if (sx < left || sx >= left + filled) {
                continue;
            }
            int alpha = (int) (64 * (1.0D - Math.abs(d) / 3.0D));
            graphics.fill(sx, top, sx + 1, bottom, (alpha << 24) | 0xFFE9FF);
        }

        // Two twinkles appear at different positions and smoothly fade in/out.
        // The positions change only after each star completes its life cycle.
        for (int i = 0; i < 2; i++) {
            double stage = seconds / 1.65D + i * 0.51D;
            long cycle = (long) Math.floor(stage);
            double phase = stage - cycle;
            int alpha = Mth.clamp((int) Math.round(
                    175.0D * Math.pow(Math.sin(phase * Math.PI), 2.0D)
            ), 0, 175);
            if (alpha < 25 || filled < 3) {
                continue;
            }
            int seed = Math.floorMod(cycle * 73L + i * 137L, filled);
            int sparkleX = left + seed;
            int sparkleY = top + (bottom - top) / 2;
            drawPixelStar(graphics, sparkleX, sparkleY, alpha);
        }
    }

    /** Lindver uses exactly Shenron's font, size, outline and title animation. */
    public static void renderLindverTitle(GuiGraphics graphics, int bossBarY, double seconds) {
        renderGothicTitle(graphics, bossBarY, seconds, 4, false);
    }

    /** Small outlined Gothic pixel lettering, centered above the intact bar. */
    private static void renderGothicTitle(GuiGraphics graphics, int bossBarY,
                                          double seconds, int phase, boolean finalRage) {
        Font font = Minecraft.getInstance().font;
        String label = ShenronPhaseHudLabels.title(phase, finalRage);
        Component title = Component.literal(label)
                .withStyle(ChatFormatting.BOLD);
        // Slight breathing is independent from the health-fill animation.
        int textWidth = font.width(title);
        float scale = Math.min(0.715F,
                Math.max(0.4F, (graphics.guiWidth() - 18.0F) / Math.max(1, textWidth)))
                + (float) Math.sin(seconds * 2.1D) * 0.008F;
        int originY = Math.max(2, bossBarY - 9);
        int x = -textWidth / 2;

        // A tight 1px dark-purple outline stays attached to the glyphs; unlike
        // the old full-size shadow, it cannot scatter particles around the HUD.
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(graphics.guiWidth() / 2.0F,
                    (float) originY, 0.0F);
            graphics.pose().scale(scale, scale, 1.0F);
            int outline = 0xFF310C45;
            graphics.drawString(font, title, x - 1, 0, outline, false);
            graphics.drawString(font, title, x + 1, 0, outline, false);
            graphics.drawString(font, title, x, -1, outline, false);
            graphics.drawString(font, title, x, 1, outline, false);

            float pulse = (float) (0.5D + 0.5D * Math.sin(seconds * 1.9D));
            int green = 222 + Math.round(22.0F * pulse);
            int mainColor = 0xFFFF0000 | (green << 8) | 0xFF;
            graphics.drawString(font, title, x, 0, mainColor, false);
        } finally {
            graphics.pose().popPose();
        }

        // A narrow silver flash travels across the glyphs only. The scissor
        // is set in GUI coordinates outside the scaled text pose, preventing
        // stray lines or rectangular glare around the lettering.
        int drawnWidth = Math.max(1, Math.round(textWidth * scale));
        int textLeft = (graphics.guiWidth() - drawnWidth) / 2;
        int sweepLeft = textLeft - 4 + (int) ((seconds * 15.0D) % (drawnWidth + 8));
        int shineLeft = Math.max(textLeft, sweepLeft);
        int shineRight = Math.min(textLeft + drawnWidth, sweepLeft + 3);
        if (shineRight > shineLeft) {
            graphics.enableScissor(shineLeft, originY - 1,
                    shineRight, originY + Math.max(1, Math.round(font.lineHeight * scale)) + 2);
            try {
                graphics.pose().pushPose();
                try {
                    graphics.pose().translate(graphics.guiWidth() / 2.0F,
                            (float) originY, 0.0F);
                    graphics.pose().scale(scale, scale, 1.0F);
                    graphics.drawString(font, title, x, 0, 0xFFFFFFFF, false);
                } finally {
                    graphics.pose().popPose();
                }
            } finally {
                graphics.disableScissor();
            }
        }
    }

    private static void drawPixelStar(GuiGraphics graphics, int x, int y, int alpha) {
        graphics.fill(x, y, x + 1, y + 1, (alpha << 24) | 0xFFFFFF);
        int rayAlpha = Math.max(0, alpha / 3);
        int rayColor = (rayAlpha << 24) | 0xFFD9FF;
        graphics.fill(x - 1, y, x, y + 1, rayColor);
        graphics.fill(x + 1, y, x + 2, y + 1, rayColor);
        graphics.fill(x, y - 1, x + 1, y, rayColor);
        graphics.fill(x, y + 1, x + 1, y + 2, rayColor);
    }

    private static void blitWhole(GuiGraphics graphics, ResourceLocation texture,
                                  int x, int y, int width, int height) {
        graphics.blit(texture, x, y, width, height,
                0.0F, 0.0F, TEXTURE_WIDTH, TEXTURE_HEIGHT,
                TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }
}
