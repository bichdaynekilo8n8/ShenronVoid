package com.bich.shenron.client.screen;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.lwjgl.glfw.GLFW;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Forty-five-second, auto-scrolling End Poem. Uses the normal end.txt resource
 * so the displayed dialogue is never duplicated or hardcoded into Java.
 */
public final class ShenronEndPoemScreen extends Screen {
    private static final ResourceLocation POEM =
            ResourceLocation.fromNamespaceAndPath("minecraft", "texts/end.txt");
    private static final ResourceLocation BODY_FONT =
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "void_text");
    private static final ResourceLocation TITLE_FONT =
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "void_title");
    // Add your OGG here later: assets/shenronvoid/sounds/music/shenron_end_poem.ogg
    private static final ResourceLocation MUSIC_FILE =
            ResourceLocation.fromNamespaceAndPath(
                    ShenronMod.MODID, "sounds/music/shenron_end_poem.ogg");
    private static final int DURATION_TICKS = 45 * 20;

    private final Runnable onFinished;
    private final List<DisplayLine> lines = new ArrayList<>();
    private int elapsedTicks;
    private int textHeight;
    private int columnWidth;
    private boolean finished;
    private boolean musicChecked;
    private EndPoemTrack music;

    public ShenronEndPoemScreen(Runnable onFinished) {
        super(Component.literal("Chương cuối — Phong ấn đã vỡ"));
        this.onFinished = onFinished;
    }

    @Override
    protected void init() {
        super.init();
        this.lines.clear();
        this.textHeight = 0;
        this.columnWidth = Math.max(80, Math.min(620, this.width - 36));

        try (BufferedReader reader =
                     new BufferedReader(this.minecraft.getResourceManager().openAsReader(POEM))) {
            String rawLine;
            while ((rawLine = reader.readLine()) != null) {
                appendLine(rawLine);
            }
        } catch (IOException error) {
            ShenronMod.LOGGER.error("Could not read Shenron End Poem resource {}", POEM, error);
            appendLine("§f§lHƯ KHÔNG ĐÃ THỨC TỈNH");
        }
    }

    private void appendLine(String raw) {
        if (raw.isBlank()) {
            this.lines.add(new DisplayLine(null, 0, 7, false));
            this.textHeight += 7;
            return;
        }

        int color = 0xFFE0E1E7;
        boolean bold = false;
        boolean italic = false;
        String content = raw;

        while (content.length() >= 2 && content.charAt(0) == '§') {
            char code = content.charAt(1);
            switch (code) {
                case '2' -> color = 0xFF9AB5C5;
                case '3' -> color = 0xFFCEDBE8;
                case '7' -> color = 0xFFACAEBD;
                case 'f' -> color = 0xFFF3F5FF;
                case 'l' -> bold = true;
                case 'o' -> italic = true;
                default -> { }
            }
            content = content.substring(2);
        }

        content = content.replace("PLAYERNAME", this.minecraft.getUser().getName());
        ResourceLocation selectedFont = bold ? TITLE_FONT : BODY_FONT;
        MutableComponent component = Component.literal(content)
                .withStyle(style -> style.withFont(selectedFont));
        if (italic) component.withStyle(ChatFormatting.ITALIC);

        int lineHeight = bold ? 23 : 18;
        for (FormattedCharSequence wrapped : this.font.split(component, this.columnWidth)) {
            this.lines.add(new DisplayLine(wrapped, color, lineHeight, bold));
            this.textHeight += lineHeight;
        }
    }

    @Override
    public void tick() {
        if (!this.musicChecked) {
            this.musicChecked = true;
            startMusicIfAvailable();
        }
        if (this.music != null && this.elapsedTicks % 100 == 0) {
            this.minecraft.getMusicManager().stopPlaying();
        }
        if (!this.finished && ++this.elapsedTicks >= DURATION_TICKS) {
            finish();
        }
    }

    private void startMusicIfAvailable() {
        // A registered sound without an OGG must not attempt playback.
        if (this.minecraft == null
                || this.minecraft.getResourceManager().getResource(MUSIC_FILE).isEmpty()) {
            return;
        }
        this.minecraft.getMusicManager().stopPlaying();
        this.music = new EndPoemTrack();
        this.minecraft.getSoundManager().play(this.music);
    }

    private void stopMusic() {
        if (this.music != null && this.minecraft != null) {
            this.minecraft.getSoundManager().stop(this.music);
            this.music = null;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fillGradient(0, 0, this.width, this.height, 0xFF0A1020, 0xFF03040B);
        // Sparse, unobtrusive lights in the void. No added dialogue or captions.
        for (int i = 0; i < 35; ++i) {
            int starX = Math.floorMod(53 + i * 197, this.width);
            int starY = Math.floorMod(17 + i * 113, this.height);
            float shimmer = 0.5F + 0.5F * (float) Math.sin((this.elapsedTicks + partialTick) * 0.025F + i);
            int alpha = 15 + Math.round(shimmer * 33);
            graphics.fill(starX, starY, starX + 1, starY + 1, (alpha << 24) | 0x9BB9DC);
        }

        float progress = Math.min(1.0F, (this.elapsedTicks + partialTick) / DURATION_TICKS);
        float y = this.height + 16.0F
                - progress * (this.height + this.textHeight + 40.0F);

        graphics.enableScissor(0, 0, this.width, this.height);
        for (DisplayLine line : this.lines) {
            int top = Math.round(y);
            if (line.text() != null && top >= -this.font.lineHeight && top < this.height) {
                // Every wrapped line is centered independently, including dialogue.
                int x = (this.width - this.font.width(line.text())) / 2;
                float fade = Math.max(0.0F, Math.min(1.0F,
                        Math.min((top + 12.0F) / 35.0F,
                                (this.height - top) / 42.0F)));
                int alpha = Math.round(255.0F * fade);
                if (alpha >= 8) {
                    int color = (alpha << 24) | (line.color() & 0xFFFFFF);
                    if (line.emphasis() && alpha >= 24) {
                        int aura = (Math.round(alpha * 0.24F) << 24) | 0x80BDFF;
                        graphics.drawString(this.font, line.text(), x - 1, top, aura, false);
                        graphics.drawString(this.font, line.text(), x + 1, top, aura, false);
                    }
                    graphics.drawString(this.font, line.text(), x, top, color, true);
                }
            }
            y += line.height();
        }
        graphics.disableScissor();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            finish();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        finish();
    }

    @Override
    public void removed() {
        // Clean up even when another mod or the game replaces the screen.
        stopMusic();
        super.removed();
    }

    private void finish() {
        if (this.finished) {
            return;
        }
        this.finished = true;
        stopMusic();
        this.onFinished.run();
        if (this.minecraft != null && this.minecraft.screen == this) {
            this.minecraft.setScreen(null);
        }
    }

    private record DisplayLine(
            FormattedCharSequence text, int color, int height, boolean emphasis
    ) {}

    /** One-shot, streamed 45-second End Poem soundtrack, with smooth fades. */
    private static final class EndPoemTrack extends AbstractTickableSoundInstance {
        private int playingTicks;

        private EndPoemTrack() {
            super(ModSounds.SHENRON_END_POEM_MUSIC.get(),
                    SoundSource.RECORDS, RandomSource.create());
            this.relative = true;
            this.attenuation = Attenuation.NONE;
            this.looping = false;
            this.volume = 0.0F;
            this.pitch = 1.0F;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            ++this.playingTicks;
            float fadeIn = Mth.clamp(this.playingTicks / 30.0F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp(
                    (DURATION_TICKS - this.playingTicks) / 40.0F, 0.0F, 1.0F);
            this.volume = 0.75F * Math.min(fadeIn, fadeOut);
            if (this.playingTicks >= DURATION_TICKS) this.stop();
        }
    }
}
