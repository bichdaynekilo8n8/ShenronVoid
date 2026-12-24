package com.bich.shenron.client.screen;

import net.minecraft.ChatFormatting;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * Non-blocking HUD cinematic. NEVER extends Screen or calls setScreen():
 * players retain movement, inventory, mouse aim and attack input throughout.
 */
public final class ShenronEndingScreen {
    private static final int COVENANT_END = 160;
    private static final Component COVENANT_TITLE = Component.translatable("cinematic.shenron.last_covenant.title").withStyle(ChatFormatting.BOLD);
    private static final Component COVENANT_DEFEATED = Component.literal("SHENRON DEFEATED");
    private static final Component COVENANT_SOVEREIGN = Component.literal("THE VOID SOVEREIGN HAS FALLEN");
    private static final Component COVENANT_EPITAPH = Component.literal("Even eternity must come to an end.").withStyle(ChatFormatting.ITALIC);
    private static final int FADE_TICKS = 60;
    private static final int POEM_TICKS = 640;
    private static final int FINALE_TICKS = 100;
    private static final int BLACK_TICKS = 40;
    private static final int REVEAL_TICKS = 60;
    private static final int FINALE_START = FADE_TICKS + POEM_TICKS;
    private static final int BLACK_START = FINALE_START + FINALE_TICKS;
    private static final int REVEAL_START = BLACK_START + BLACK_TICKS;
    private static final int END_TICK = REVEAL_START + REVEAL_TICKS;

    private static final int PLAIN = 0xE4EAF4;
    private static final int SILVER = 0xFFFFFF;
    private static final int QUIET = 0xD9E2F2;
    private static final int DIVINE = 0xE6ECFF;

    private record Verse(int number, int color, int gap) { }
    private record LaidOutVerse(List<FormattedCharSequence> lines,
                                int color, int gap) { }

    private static final Verse[] POEM = {
            new Verse(1, PLAIN, 21), new Verse(2, PLAIN, 9),
            new Verse(3, PLAIN, 9), new Verse(4, PLAIN, 23),
            new Verse(5, QUIET, 18), new Verse(6, SILVER, 25),
            new Verse(7, DIVINE, 13), new Verse(8, PLAIN, 9),
            new Verse(9, PLAIN, 9), new Verse(10, SILVER, 23),
            new Verse(11, PLAIN, 9), new Verse(12, QUIET, 16),
            new Verse(13, PLAIN, 9), new Verse(14, PLAIN, 23),
            new Verse(15, SILVER, 22), new Verse(16, QUIET, 9),
            new Verse(17, QUIET, 14), new Verse(18, SILVER, 26),
            new Verse(19, PLAIN, 9), new Verse(20, PLAIN, 16),
            new Verse(21, SILVER, 25), new Verse(22, DIVINE, 0)
    };

    private final Level originLevel;
    private final boolean lastCovenant;
    private final Font font;
    private int width;
    private int height;
    private int layoutWidth = -1;
    private float poemTextScale = 1.0F;
    private final List<LaidOutVerse> layout = new ArrayList<>();
    private int poemHeight;
    private int ageTicks;
    private boolean finished;
    private EndingTrack music;

    public ShenronEndingScreen(Level originLevel) {
        this(originLevel, false);
    }

    public ShenronEndingScreen(Level originLevel, boolean lastCovenant) {
        this.originLevel = originLevel;
        this.lastCovenant = lastCovenant;
        this.font = Minecraft.getInstance().font;
    }

    private void updateLayout(int screenWidth, int screenHeight) {
        this.width = screenWidth;
        this.height = screenHeight;
        // 1920x1080 at GUI scale 4 makes a normal 9px Minecraft font ~36px
        // tall. Scale only our poem, not Minecraft's actual GUI or HUD.
        float nextScale = Mth.clamp(2.7F
                / (float) Minecraft.getInstance().getWindow().getGuiScale(),
                0.65F, 1.0F);
        if (this.layoutWidth == screenWidth
                && Math.abs(nextScale - this.poemTextScale) < 0.001F) return;
        this.layoutWidth = screenWidth;
        this.poemTextScale = nextScale;
        // Split translated text only once per screen resize, not 44 times
        // every render frame. This keeps the ending smooth on modded clients.
        this.layout.clear();
        this.poemHeight = 0;
        // All paragraphs fit in a centered column 48% of the physical
        // screen width, even when the player uses a very large GUI scale.
        int textWidth = Math.min(520, Math.max(130,
                Math.round(this.width * 0.48F / this.poemTextScale)));
        for (Verse verse : POEM) {
            String key = String.format(java.util.Locale.ROOT,
                    "cinematic.shenron.ending.poem.%02d", verse.number());
            List<FormattedCharSequence> wrapped = this.font.split(
                    Component.translatable(key), textWidth);
            this.layout.add(new LaidOutVerse(wrapped, verse.color(), verse.gap()));
            this.poemHeight += wrapped.size() * (this.font.lineHeight + 6)
                    + verse.gap();
        }
    }

    public boolean tick() {
        Minecraft client = Minecraft.getInstance();
        if (this.finished || client.level != originLevel || client.player == null) {
            stop();
            return false;
        }
        ++this.ageTicks;
        if (lastCovenant) {
            if (this.ageTicks >= COVENANT_END) stop();
            return !this.finished;
        }
        if (this.ageTicks == FADE_TICKS) {
            this.music = new EndingTrack();
            client.getSoundManager().play(this.music);
        }
        if (this.ageTicks % 100 == 0) client.getMusicManager().stopPlaying();
        if (this.ageTicks >= BLACK_START) stopMusic();
        if (this.ageTicks >= END_TICK) {
            stop();
            return false;
        }
        return true;
    }

    public void render(GuiGraphics graphics, float partialTick) {
        if (this.finished) return;
        float time = this.ageTicks + partialTick;
        if (lastCovenant) {
            drawLastCovenant(graphics, time);
            return;
        }
        updateLayout(graphics.guiWidth(), graphics.guiHeight());
        float darkness = time < FADE_TICKS
                ? Mth.clamp(time / FADE_TICKS, 0.0F, 1.0F)
                : time >= REVEAL_START
                    ? 1.0F - Mth.clamp((time - REVEAL_START)
                            / REVEAL_TICKS, 0.0F, 1.0F)
                    : 1.0F;
        int alpha = Mth.clamp(Math.round(255.0F * darkness), 0, 255);
        graphics.fill(0, 0, this.width, this.height,
                (alpha << 24) | 0x03060D);

        if (time >= 28.0F && time < BLACK_START) {
            drawVoidDecorations(graphics, time,
                    Mth.clamp((time - 28.0F) / 32.0F, 0.0F, 1.0F));
        }
        if (time >= FADE_TICKS && time < FINALE_START) {
            drawPoem(graphics, time - FADE_TICKS);
        } else if (time >= FINALE_START && time < BLACK_START) {
            drawFinale(graphics, time - FINALE_START);
        }
        if (time < BLACK_START) drawSkipHint(graphics);
    }

    private void drawLastCovenant(GuiGraphics graphics, float time) {
        this.width = graphics.guiWidth();
        this.height = graphics.guiHeight();
        int cx = this.width / 2;
        int cy = this.height / 2;
        float fadeOut = 1 - (float) Mth.smoothstep(Mth.clamp((time - 126) / 34, 0, 1));
        float fadeIn = (float) Mth.smoothstep(Mth.clamp(time / 23, 0, 1));
        int shade = (int) (236 * fadeIn * fadeOut);
        graphics.fillGradient(0, 0, this.width, this.height, shade << 24 | 0x080410,
                shade << 24 | 0x1B102C);
        int alpha = (int) (255 * fadeIn * fadeOut);
        if (alpha < 5) return;
        int maxWidth = Math.max(1, this.width - 22);
        float scale = Math.min(1.42F, maxWidth / (float) Math.max(1, this.font.width(COVENANT_TITLE)));
        var defeated = this.font.split(COVENANT_DEFEATED, maxWidth);
        var sovereign = this.font.split(COVENANT_SOVEREIGN, maxWidth);
        var epitaph = this.font.split(COVENANT_EPITAPH, maxWidth);
        int step = this.font.lineHeight + 3;
        int textHeight = (defeated.size() + sovereign.size() + epitaph.size()) * step + 12;
        int top = Math.max(5, cy - Math.round((textHeight + 29) * .5F));
        int ink = alpha << 24 | 0xE3DBF4;
        int span = Math.min(136, Math.max(0, cx - 12));
        int accent = alpha * 3 / 4 << 24 | 0xAD87DE;
        if (span > 11) {
            graphics.fill(cx - span, top, cx - 10, top + 1, accent);
            graphics.fill(cx + 10, top, cx + span, top + 1, accent);
            graphics.fill(cx - 1, top - 1, cx + 2, top + 2, ink);
        }
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(cx, top + 9, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.drawCenteredString(this.font, COVENANT_TITLE, 0, 0, alpha << 24 | SILVER);
        } finally { graphics.pose().popPose(); }
        int y = top + 13 + Math.round(this.font.lineHeight * scale);
        graphics.enableScissor(0, 0, this.width, this.height);
        try {
            for (var line : defeated) {
                graphics.drawCenteredString(this.font, line, cx, y, ink);
                y += step;
            }
            y += 2;
            for (var line : sovereign) {
                graphics.drawCenteredString(this.font, line, cx, y, ink);
                y += step;
            }
            y += 8;
            for (var line : epitaph) {
                graphics.drawCenteredString(this.font, line, cx, y, alpha << 24 | QUIET);
                y += step;
            }
        } finally { graphics.disableScissor(); }
    }

    private void drawPoem(GuiGraphics graphics, float elapsed) {
        float progress = Mth.clamp(elapsed / POEM_TICKS, 0.0F, 1.0F);
        // The text is scaled around the screen center. Calculate the
        // unscaled positions so the first/last sentence still appears at
        // 82% / 43% of the *visible* screen height.
        float centerY = this.height * 0.5F;
        float firstY = centerY + (this.height * 0.82F - centerY)
                / this.poemTextScale;
        float lastY = centerY + (this.height * 0.43F - centerY)
                / this.poemTextScale - this.poemHeight;
        float y = firstY + (lastY - firstY) * progress;
        int top = Math.max(53, this.height / 6);
        int bottom = this.height - Math.max(39, this.height / 10);

        graphics.enableScissor(0, top, this.width, bottom);
        graphics.pose().pushPose();
        graphics.pose().translate(this.width / 2.0F, centerY, 0.0F);
        graphics.pose().scale(this.poemTextScale, this.poemTextScale, 1.0F);
        graphics.pose().translate(-this.width / 2.0F, -centerY, 0.0F);
        for (LaidOutVerse verse : this.layout) {
            for (FormattedCharSequence line : verse.lines()) {
                float visibleY = centerY + (y - centerY) * this.poemTextScale;
                // Full opacity (no blurry fade). Skip invisible lines before
                // submitting font vertices to the renderer.
                if (visibleY >= top - this.font.lineHeight
                        && visibleY <= bottom) {
                    graphics.drawCenteredString(this.font, line,
                            this.width / 2, Math.round(y),
                            0xFF000000 | verse.color());
                }
                y += this.font.lineHeight + 6;
            }
            y += verse.gap();
        }
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    private void drawFinale(GuiGraphics graphics, float time) {
        float visibility = Math.min(Mth.clamp(time / 14.0F, 0.0F, 1.0F),
                Mth.clamp((FINALE_TICKS - time) / 16.0F, 0.0F, 1.0F));
        int alpha = Mth.clamp(Math.round(255.0F * visibility), 0, 255);
        if (alpha < 5) return;

        int cx = this.width / 2;
        int cy = this.height / 2;
        int halfWidth = Math.min(115, this.width / 3);
        graphics.fill(cx - halfWidth, cy - 38, cx - 18, cy - 37,
                ((alpha * 3 / 5) << 24) | SILVER);
        graphics.fill(cx + 18, cy - 38, cx + halfWidth, cy - 37,
                ((alpha * 3 / 5) << 24) | SILVER);

        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy - 25, 0.0F);
        graphics.pose().scale(1.38F, 1.38F, 1.0F);
        graphics.drawCenteredString(this.font,
                Component.translatable("cinematic.shenron.ending.finale.title")
                        .withStyle(ChatFormatting.BOLD),
                0, 0, (alpha << 24) | 0xF5F9FF);
        graphics.pose().popPose();

        graphics.drawCenteredString(this.font,
                Component.translatable("cinematic.shenron.ending.finale.subtitle")
                        .withStyle(ChatFormatting.ITALIC),
                cx, cy + 7, (alpha << 24) | 0xCBD8EF);
        int y = cy + 34;
        for (FormattedCharSequence line : this.font.split(Component.translatable(
                "cinematic.shenron.ending.finale.motto"),
                Math.min(390, this.width - 46))) {
            graphics.drawCenteredString(this.font, line, cx, y,
                    (alpha << 24) | SILVER);
            y += this.font.lineHeight + 4;
        }
    }

    private void drawVoidDecorations(GuiGraphics graphics, float time,
                                     float reveal) {
        int cx = this.width / 2;
        int spread = Math.min(this.width / 3, 210);
        int alpha = Mth.clamp(Math.round(60.0F * reveal), 0, 60);
        graphics.fill(cx - spread, 21, cx + spread, 22,
                (alpha << 24) | DIVINE);
        graphics.fill(cx - spread, this.height - 22,
                cx + spread, this.height - 21, (alpha << 24) | DIVINE);
        graphics.fill(cx - 1, 17, cx + 1, 26,
                (Math.min(96, alpha + 22) << 24) | SILVER);
        graphics.drawCenteredString(this.font,
                Component.translatable("cinematic.shenron.ending.header"),
                cx, 30, 0xFFDFE8FF);

        // Small white-silver glints, deterministic and shader independent.
        for (int i = 0; i < 29; i++) {
            double seed = i * 2.399963229728653D;
            double px = 0.5D + Math.sin(seed * 3.17D) * 0.47D;
            double py = 0.5D + Math.cos(seed * 2.33D + time * 0.002D) * 0.44D;
            int x = Mth.clamp((int) (px * this.width), 2, this.width - 2);
            int y = Mth.clamp((int) (py * this.height), 24, this.height - 25);
            double pulse = 0.5D + 0.5D * Math.sin(time * 0.063D + seed * 4.0D);
            int starAlpha = Mth.clamp((int) ((13 + pulse * 54) * reveal), 0, 80);
            graphics.fill(x, y, x + 1, y + 1,
                    (starAlpha << 24) | SILVER);
        }
    }

    private void drawSkipHint(GuiGraphics graphics) {
        Component hint = Component.translatable("cinematic.shenron.ending.skip_hint");
        int centerX = this.width / 2;
        int y = this.height - Math.max(25, this.height / 13);
        int halfWidth = this.font.width(hint) / 2 + 13;
        graphics.fill(centerX - halfWidth, y - 7,
                centerX + halfWidth, y + 17, 0xE2050813);
        graphics.drawCenteredString(this.font, hint, centerX, y,
                0xFFEDF5FF);
    }

    private void stopMusic() {
        if (this.music == null) return;
        Minecraft.getInstance().getSoundManager().stop(this.music);
        this.music = null;
    }

    public void stop() {
        if (this.finished) return;
        this.finished = true;
        stopMusic();
    }

    /** A looping personal soundtrack with a gentle fade in and out. */
    private static final class EndingTrack extends AbstractTickableSoundInstance {
        private int playingTicks;

        private EndingTrack() {
            super(ModSounds.SHENRON_ENDING_MUSIC.get(), SoundSource.RECORDS,
                    RandomSource.create());
            this.relative = true;
            this.looping = true;
            this.attenuation = Attenuation.NONE;
            this.volume = 0.0F;
            this.pitch = 1.0F;
        }

        @Override
        public boolean canStartSilent() {
            // Allow the SoundEngine to start this music at zero volume.
            // The first 40 ticks then fade it in smoothly.
            return true;
        }

        @Override
        public void tick() {
            ++this.playingTicks;
            float fadeIn = Mth.clamp(this.playingTicks / 40.0F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp((POEM_TICKS + FINALE_TICKS
                    - this.playingTicks) / 65.0F, 0.0F, 1.0F);
            this.volume = 0.67F * Math.min(fadeIn, fadeOut);
            if (this.playingTicks >= POEM_TICKS + FINALE_TICKS) this.stop();
        }
    }
}
