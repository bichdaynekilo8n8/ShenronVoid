package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * High-resolution client renderer for Shenron's Void Armor boss bar.
 * Combat and shield regeneration remain completely server-owned.
 */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronArmorBarOverlay {

    private static final String ARMOR_MARKER_KEY = "boss.shenronvoid.armor_marker";

    private static final ResourceLocation EMPTY_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_armor_bar_empty.png"
    );
    private static final ResourceLocation FULL_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_armor_bar_full.png"
    );

    // Native high-resolution reference texture. Do not pre-scale this asset.
    private static final int TEXTURE_WIDTH = 1932;
    private static final int TEXTURE_HEIGHT = 299;
    private static final int SOURCE_FILL_LEFT = 299;
    // The original "full" PNG stops glowing at x=1658, leaving a black
    // section of the track even at 100% shield. Its bright rounded segment
    // is stretched to the real end of the interior (x=1788) when rendered.
    private static final int SOURCE_ART_FILL_RIGHT = 1658;
    private static final int SOURCE_TRACK_RIGHT = 1788;
    private static final int SOURCE_FILL_TOP = 102;
    private static final int SOURCE_FILL_BOTTOM = 194;
    private static final int SOURCE_ICON_SIZE = 299;

    private static final int HUD_WIDTH = 162;
    private static final int HUD_Y_OFFSET = -7;

    private static final long BREAK_DURATION_NANOS = 900_000_000L;
    private static final long STATE_EXPIRY_NANOS = 15_000_000_000L;

    private static final Map<UUID, ArmorBarState> STATES = new HashMap<>();
    private static int cleanupTicker;

    private ShenronArmorBarOverlay() {
    }

    @SubscribeEvent
    public static void renderArmorBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        LerpingBossEvent bossEvent = event.getBossEvent();
        if (!isShenronArmorBar(bossEvent)) {
            return;
        }

        // Replace only the vanilla shield bar. The HP bar remains untouched.
        event.setCanceled(true);

        long now = System.nanoTime();
        float progress = Mth.clamp(bossEvent.getProgress(), 0.0F, 1.0F);
        ArmorBarState state = STATES.computeIfAbsent(
                bossEvent.getId(), ignored -> new ArmorBarState(progress)
        );
        state.observe(progress, now);

        GuiGraphics graphics = event.getGuiGraphics();
        int screenWidth = graphics.guiWidth();
        int width = Math.max(1, Math.min(HUD_WIDTH, screenWidth - 12));
        int height = Math.max(18, Math.round(width * (TEXTURE_HEIGHT / (float) TEXTURE_WIDTH)));

        float breakAge = state.getBreakAge(now);
        boolean initialBreakShake = breakAge >= 0.0F && breakAge < 0.22F;
        int shakeX = initialBreakShake
                ? Mth.clamp((int) Math.round(Math.sin(now / 5_000_000.0D) * 2.0D), -2, 2)
                : 0;
        int shakeY = initialBreakShake
                ? Mth.clamp((int) Math.round(Math.cos(now / 7_000_000.0D)), -1, 1)
                : 0;

        int x = (screenWidth - width) / 2 + shakeX;
        int y = Math.max(2, event.getY() + HUD_Y_OFFSET + shakeY);

        renderBar(graphics, state, progress, now, x, y, width, height);
        event.setIncrement(Math.max(event.getIncrement(), height + 2));

        if (++cleanupTicker >= 240) {
            cleanupTicker = 0;
            STATES.entrySet().removeIf(entry -> now - entry.getValue().lastSeenAt > STATE_EXPIRY_NANOS);
        }
    }

    private static boolean isShenronArmorBar(LerpingBossEvent event) {
        return event.getName().getContents() instanceof TranslatableContents contents
                && ARMOR_MARKER_KEY.equals(contents.getKey());
    }

    private static void renderBar(
            GuiGraphics graphics,
            ArmorBarState state,
            float progress,
            long now,
            int x,
            int y,
            int width,
            int height
    ) {
        int fillLeft = x + scaleX(SOURCE_FILL_LEFT, width);
        int fillRightLimit = x + scaleX(SOURCE_TRACK_RIGHT, width);
        int fillTop = y + scaleY(SOURCE_FILL_TOP, height);
        int fillBottom = y + scaleY(SOURCE_FILL_BOTTOM, height);
        int fillRight = fillLeft + Math.round((fillRightLimit - fillLeft) * progress);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        blitWhole(graphics, EMPTY_TEXTURE, x, y, width, height);

        if (fillRight > fillLeft && fillBottom > fillTop) {
            // Render only the luminous center, not the fixed "full" sprite's
            // unfilled right tail. At 100%, the turquoise end reaches the
            // inside of the right cap without painting over the outer frame.
            graphics.enableScissor(fillLeft, fillTop, fillRight, fillBottom);
            graphics.blit(FULL_TEXTURE,
                    fillLeft, fillTop,
                    Math.max(1, fillRightLimit - fillLeft), fillBottom - fillTop,
                    (float) SOURCE_FILL_LEFT, (float) SOURCE_FILL_TOP,
                    SOURCE_ART_FILL_RIGHT - SOURCE_FILL_LEFT,
                    SOURCE_FILL_BOTTOM - SOURCE_FILL_TOP,
                    TEXTURE_WIDTH, TEXTURE_HEIGHT);
            graphics.disableScissor();

            renderMovingEnergy(graphics, now, fillLeft, fillRight, fillTop, fillBottom);
        }

        renderStarSparkle(graphics, now, x, y, height);

        float breakAge = state.getBreakAge(now);
        if (breakAge >= 0.0F) {
            renderShieldBreak(graphics, now, breakAge, x, y, width, height);
        }

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
    }

    /** Cyan/white light sweeps continuously inside the remaining shield. */
    private static void renderMovingEnergy(
            GuiGraphics graphics,
            long now,
            int fillLeft,
            int fillRight,
            int fillTop,
            int fillBottom
    ) {
        int available = Math.max(1, fillRight - fillLeft);
        graphics.enableScissor(fillLeft, fillTop, fillRight, fillBottom);

        int sweep = fillLeft - 8 + (int) ((now / 11_000_000L) % (available + 16));
        int sweepStart = Math.max(fillLeft, sweep);
        int sweepEnd = Math.min(fillRight, sweep + 7);
        if (sweepEnd > sweepStart) {
            graphics.fillGradient(
                    sweepStart,
                    fillTop,
                    sweepEnd,
                    fillBottom,
                    0x18FFFFFF,
                    0xA8EFFFFF
            );
        }

        int secondSweep = fillLeft - 5
                + (int) ((now / 19_000_000L + available / 2L) % (available + 10));
        int secondEnd = Math.min(fillRight, secondSweep + 3);
        if (secondSweep < fillRight && secondEnd > fillLeft) {
            graphics.fill(
                    Math.max(fillLeft, secondSweep),
                    fillTop,
                    secondEnd,
                    fillBottom,
                    0x285CFFF1
            );
        }

        graphics.disableScissor();
    }

    /** Pulses the original star and adds small orbiting sparkle points. */
    private static void renderStarSparkle(
            GuiGraphics graphics,
            long now,
            int x,
            int y,
            int height
    ) {
        double seconds = now / 1_000_000_000.0D;
        float pulse = (float) (0.5D + 0.5D * Math.sin(seconds * 6.5D));

        RenderSystem.setShaderColor(0.72F, 1.0F, 1.0F, 0.10F + pulse * 0.24F);
        blitIcon(graphics, x, y, height);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        int centerX = x + height / 2;
        int centerY = y + height / 2;
        int radius = Math.max(5, height / 2 - 2);
        int active = (int) ((now / 170_000_000L) & 3L);

        for (int i = 0; i < 4; i++) {
            double angle = i * Math.PI / 2.0D + seconds * 1.8D;
            int sparkleX = centerX + (int) Math.round(Math.cos(angle) * radius);
            int sparkleY = centerY + (int) Math.round(Math.sin(angle) * radius);
            int alpha = i == active ? 235 : 95;
            int color = (alpha << 24) | 0xC8FFFF;
            int size = i == active ? 2 : 1;
            graphics.fill(sparkleX, sparkleY, sparkleX + size, sparkleY + size, color);
        }

        int rayAlpha = 110 + Math.round(120.0F * pulse);
        int rayColor = (rayAlpha << 24) | 0xE9FFFF;
        graphics.fill(centerX, y - 1, centerX + 1, y + 2, rayColor);
        graphics.fill(x + height - 2, centerY, x + height + 1, centerY + 1, rayColor);
    }

    /** One-shot flash and cyan/white shards when the shield reaches zero. */
    private static void renderShieldBreak(
            GuiGraphics graphics,
            long now,
            float age,
            int x,
            int y,
            int width,
            int height
    ) {
        int centerX = x + height / 2;
        int centerY = y + height / 2;
        float fade = 1.0F - age;

        if (age < 0.24F) {
            float flash = (0.24F - age) / 0.24F;
            RenderSystem.setShaderColor(0.78F, 1.0F, 1.0F, 0.25F + flash * 0.60F);
            blitIcon(graphics, x, y, height);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }

        for (int i = 0; i < 12; i++) {
            double angle = i * (Math.PI * 2.0D / 12.0D) + 0.20D;
            double distance = height * (0.20D + age * 1.55D);
            int shardX = centerX + (int) Math.round(Math.cos(angle) * distance);
            int shardY = centerY + (int) Math.round(
                    Math.sin(angle) * distance + age * age * height * 0.65D
            );
            int alpha = Mth.clamp(Math.round(255.0F * fade), 0, 255);
            int color = (alpha << 24) | ((i & 1) == 0 ? 0x66FFF1 : 0xE8FFFF);
            int shardWidth = i % 3 == 0 ? 2 : 1;
            int shardHeight = i % 2 == 0 ? 2 : 1;
            graphics.fill(
                    shardX,
                    shardY,
                    shardX + shardWidth,
                    shardY + shardHeight,
                    color
            );
        }

        if (age < 0.35F) {
            int flashAlpha = Mth.clamp(Math.round(120.0F * (1.0F - age / 0.35F)), 0, 120);
            int flashColor = (flashAlpha << 24) | 0xBFFFFF;
            int right = x + Math.min(width, Math.max(height, Math.round(width * (0.25F + age))));
            graphics.fill(x + height / 2, centerY - 1, right, centerY + 1, flashColor);
        }
    }

    private static void blitWhole(
            GuiGraphics graphics,
            ResourceLocation texture,
            int x,
            int y,
            int width,
            int height
    ) {
        graphics.blit(
                texture,
                x,
                y,
                width,
                height,
                0.0F,
                0.0F,
                TEXTURE_WIDTH,
                TEXTURE_HEIGHT,
                TEXTURE_WIDTH,
                TEXTURE_HEIGHT
        );
    }

    private static void blitIcon(GuiGraphics graphics, int x, int y, int height) {
        graphics.blit(
                FULL_TEXTURE,
                x,
                y,
                height,
                height,
                0.0F,
                0.0F,
                SOURCE_ICON_SIZE,
                SOURCE_ICON_SIZE,
                TEXTURE_WIDTH,
                TEXTURE_HEIGHT
        );
    }

    private static int scaleX(int sourceX, int targetWidth) {
        return Math.round(sourceX * (targetWidth / (float) TEXTURE_WIDTH));
    }

    private static int scaleY(int sourceY, int targetHeight) {
        return Math.round(sourceY * (targetHeight / (float) TEXTURE_HEIGHT));
    }

    private static final class ArmorBarState {
        private float lastProgress;
        private long breakStartedAt;
        private long breakUntil;
        private long lastSeenAt;

        private ArmorBarState(float initialProgress) {
            this.lastProgress = initialProgress;
        }

        private void observe(float progress, long now) {
            if (this.lastProgress > 0.005F && progress <= 0.005F) {
                this.breakStartedAt = now;
                this.breakUntil = now + BREAK_DURATION_NANOS;
            }

            this.lastProgress = progress;
            this.lastSeenAt = now;
        }

        private float getBreakAge(long now) {
            if (now >= this.breakUntil || this.breakStartedAt == 0L) {
                return -1.0F;
            }
            return Mth.clamp(
                    (now - this.breakStartedAt) / (float) BREAK_DURATION_NANOS,
                    0.0F,
                    1.0F
            );
        }
    }
}
