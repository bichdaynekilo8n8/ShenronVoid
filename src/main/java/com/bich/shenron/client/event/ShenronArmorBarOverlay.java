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
 * Pixel-precise client renderer for Shenron's Void Armor boss bar.
 * Combat, regeneration, and the authoritative Shield value remain server-owned.
 */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronArmorBarOverlay {

    private static final String ARMOR_MARKER_KEY = "boss.shenronvoid.armor_marker";

    private static final ResourceLocation EMPTY_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_armor_bar_empty_fixed.png"
    );
    private static final ResourceLocation ENERGY_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_armor_bar_energy.png"
    );
    private static final ResourceLocation ENERGY_MASK_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_armor_bar_energy_mask.png"
    );
    private static final ResourceLocation STAR_GLOW_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/shenron_armor_bar_star_glow.png"
    );

    private static final int TEXTURE_WIDTH = 1932;
    private static final int TEXTURE_HEIGHT = 299;

    // The reference screenshot's cyan track occupies source x=[299,1788).
    // The old source ended in a square; the repaired PNG gives it a true cap.
    private static final int SOURCE_FILL_LEFT = 299;
    private static final int SOURCE_TRACK_RIGHT = 1788;
    private static final int SOURCE_END_CAP_LEFT = 1742;
    private static final int SOURCE_FILL_TOP = 99;
    private static final int SOURCE_FILL_BOTTOM = 198;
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

        // Replace only the Shield BossEvent. The HP bar remains untouched.
        event.setCanceled(true);

        long now = System.nanoTime();
        float progress = sanitizeProgress(bossEvent.getProgress());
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
        int fillPixels = calculateFillPixels(fillRightLimit - fillLeft, progress);
        int fillRight = fillLeft + fillPixels;

        graphics.pose().pushPose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        try {
            // BACKGROUND + FRAME + original star; visible even at zero Shield.
            blitWhole(graphics, EMPTY_TEXTURE, x, y, width, height);

            if (fillPixels > 0 && fillBottom > fillTop) {
                // A faint cyan silhouette remains behind the depleted part
                // of a non-empty Shield. It preserves the bar's visual shape
                // without presenting the missing Shield as bright/full.
                if (fillPixels < fillRightLimit - fillLeft) {
                    RenderSystem.setShaderColor(0.06F, 0.46F, 0.45F, 0.26F);
                    blitWhole(graphics, ENERGY_MASK_TEXTURE, x, y, width, height);
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                }

                int naturalCapWidth = Math.max(
                        1, scaleX(SOURCE_TRACK_RIGHT - SOURCE_END_CAP_LEFT, width)
                );
                int capWidth = Math.min(fillPixels, naturalCapWidth);
                int bodyRight = fillRight - capWidth;

                if (bodyRight > fillLeft) {
                    graphics.enableScissor(fillLeft, fillTop, bodyRight, fillBottom);
                    try {
                        blitWhole(graphics, ENERGY_TEXTURE, x, y, width, height);
                    } finally {
                        graphics.disableScissor();
                    }

                    // The sweep stops before the moving cap. This prevents a bright
                    // rectangular band from becoming the visible end of the Shield.
                    renderMovingEnergy(
                            graphics, now, x, y, width, height,
                            fillLeft, bodyRight, fillTop, fillBottom
                    );
                }

                // Clip the moving cap directly from the SAME source pixels as
                // the body. Reusing the original image's last 46px here made
                // a conspicuous pale vertical seam whenever Shield was low.
                renderEnergyEndCap(
                        graphics, x, y, width, height, bodyRight,
                        fillTop, fillBottom, capWidth
                );
            }

            renderStarSparkle(graphics, now, x, y, height);

            float breakAge = state.getBreakAge(now);
            if (breakAge >= 0.0F) {
                renderShieldBreak(graphics, breakAge, x, y, height);
            }
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
            graphics.pose().popPose();
        }
    }

    /** Cyan/white light sweeps through the alpha-masked Shield energy only. */
    private static void renderMovingEnergy(
            GuiGraphics graphics,
            long now,
            int x,
            int y,
            int width,
            int height,
            int fillLeft,
            int fillRight,
            int fillTop,
            int fillBottom
    ) {
        int available = fillRight - fillLeft;
        if (available <= 0) {
            return;
        }

        int sweep = fillLeft - 3 + (int) ((now / 11_000_000L) % (available + 6));
        int sweepStart = Math.max(fillLeft, sweep);
        int sweepEnd = Math.min(fillRight, sweep + 3);
        if (sweepEnd > sweepStart) {
            graphics.enableScissor(sweepStart, fillTop, sweepEnd, fillBottom);
            try {
                RenderSystem.setShaderColor(0.92F, 1.0F, 1.0F, 0.34F);
                blitWhole(graphics, ENERGY_MASK_TEXTURE, x, y, width, height);
            } finally {
                graphics.disableScissor();
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
        }

        int secondSweep = fillLeft - 1
                + (int) ((now / 19_000_000L + available / 2L) % (available + 2));
        int secondEnd = Math.min(fillRight, secondSweep + 1);
        if (secondSweep < fillRight && secondEnd > fillLeft) {
            int secondStart = Math.max(fillLeft, secondSweep);
            graphics.enableScissor(secondStart, fillTop, secondEnd, fillBottom);
            try {
                RenderSystem.setShaderColor(0.36F, 1.0F, 0.94F, 0.12F);
                blitWhole(graphics, ENERGY_MASK_TEXTURE, x, y, width, height);
            } finally {
                graphics.disableScissor();
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
        }
    }

    private static void renderEnergyEndCap(
            GuiGraphics graphics,
            int x,
            int y,
            int width,
            int height,
            int bodyRight,
            int fillTop,
            int fillBottom,
            int capWidth
    ) {
        if (capWidth <= 0 || fillBottom <= fillTop) {
            return;
        }

        double middleY = (fillTop + fillBottom) / 2.0D;
        double halfHeight = (fillBottom - fillTop) / 2.0D;
        for (int rowY = fillTop; rowY < fillBottom; rowY++) {
            double relativeY = (rowY + 0.5D - middleY) / halfHeight;
            double ellipse = Math.sqrt(Math.max(0.0D, 1.0D - relativeY * relativeY));
            int endX = bodyRight + Mth.clamp(
                    (int) Math.ceil(capWidth * ellipse), 0, capWidth
            );
            if (endX <= bodyRight) {
                continue;
            }
            graphics.enableScissor(bodyRight, rowY, endX, rowY + 1);
            try {
                blitWhole(graphics, ENERGY_TEXTURE, x, y, width, height);
            } finally {
                graphics.disableScissor();
            }
        }
    }

    /** Pulses only the cyan star layer and keeps sparkle pixels inside it. */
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
        blitStarGlow(graphics, x, y, height);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        int centerX = x + height / 2;
        int centerY = y + height / 2;
        int radius = Math.max(3, height / 2 - 5);
        int active = (int) ((now / 170_000_000L) & 3L);

        // The old top/right rays crossed the icon boundary and caused the reported lines.
        int sparkleInset = Math.max(2, height / 8);
        graphics.enableScissor(
                x + sparkleInset,
                y + sparkleInset,
                x + height - sparkleInset,
                y + height - sparkleInset
        );
        try {
            for (int i = 0; i < 4; i++) {
                double angle = i * Math.PI / 2.0D + seconds * 1.8D;
                int sparkleX = centerX + (int) Math.round(Math.cos(angle) * radius);
                int sparkleY = centerY + (int) Math.round(Math.sin(angle) * radius);
                int alpha = i == active ? 235 : 95;
                int color = (alpha << 24) | 0xC8FFFF;
                int size = i == active ? 2 : 1;
                graphics.fill(sparkleX, sparkleY, sparkleX + size, sparkleY + size, color);
            }
        } finally {
            graphics.disableScissor();
        }
    }

    /** One-shot star flash and twelve cyan/white shards at exactly zero Shield. */
    private static void renderShieldBreak(
            GuiGraphics graphics,
            float age,
            int x,
            int y,
            int height
    ) {
        int centerX = x + height / 2;
        int centerY = y + height / 2;
        float fade = 1.0F - age;

        if (age < 0.24F) {
            float flash = (0.24F - age) / 0.24F;
            RenderSystem.setShaderColor(0.78F, 1.0F, 1.0F, 0.25F + flash * 0.60F);
            blitStarGlow(graphics, x, y, height);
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

        // The former horizontal break flash was indistinguishable from a stray line.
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

    private static void blitStarGlow(GuiGraphics graphics, int x, int y, int height) {
        graphics.blit(
                STAR_GLOW_TEXTURE,
                x,
                y,
                height,
                height,
                0.0F,
                0.0F,
                SOURCE_ICON_SIZE,
                SOURCE_ICON_SIZE,
                SOURCE_ICON_SIZE,
                SOURCE_ICON_SIZE
        );
    }

    private static float sanitizeProgress(float progress) {
        return Float.isFinite(progress) ? Mth.clamp(progress, 0.0F, 1.0F) : 0.0F;
    }

    /**
     * Floors partial values so the HUD never claims more Shield than the server owns.
     * Exactly 1.0 is the only value allowed to occupy every track pixel.
     */
    static int calculateFillPixels(int trackPixels, float progress) {
        if (trackPixels <= 0 || !Float.isFinite(progress) || progress <= 0.0F) {
            return 0;
        }
        if (progress >= 1.0F) {
            return trackPixels;
        }
        return Mth.clamp(Mth.floor(trackPixels * progress), 0, trackPixels - 1);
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
            if (this.lastProgress > 0.0F && progress <= 0.0F) {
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
