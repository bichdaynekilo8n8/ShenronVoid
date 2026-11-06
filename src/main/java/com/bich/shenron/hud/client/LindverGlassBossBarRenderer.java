package com.bich.shenron.hud.client;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.ShenronHealthBarOverlay;
import com.bich.shenron.hud.LindverHudPackets;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

/** Lindver artwork, Shenron-sized layout and the same shared HP / armor effects. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverGlassBossBarRenderer {
    private static final int W = 1085, H = 164;
    private static final int HUD_WIDTH = 184;
    private static final int[] LO = {179, 605}, HI = {488, 908};
    private static final int TITLE_HEIGHT = 7;
    private static final ResourceLocation FRAME = tex("frame_original_alpha");
    private static final ResourceLocation EMPTY = tex("empty_health");
    private LindverGlassBossBarRenderer() {}

    @SubscribeEvent
    public static void render(CustomizeGuiOverlayEvent.BossEventProgress event) {
        var boss = event.getBossEvent();
        if (!(boss.getName().getContents() instanceof TranslatableContents text)
                || !LindverHudPackets.PHASE_FOUR_MARKER.equals(text.getKey())) return;
        var state = LindverHudClientState.get(boss.getId());
        if (state == null) return;
        // Vanilla LerpingBossEvent already interpolates HP, exactly as for Shenron.
        float hp = LindverHudMotion.clamp(boss.getProgress());
        if (state.motion == null) state.motion = new LindverHudMotion(hp, state.armor);
        state.motion.observe(hp, state.armor);
        long frameTime = System.nanoTime();
        float delta = state.lastFrameNanos == 0 ? 0
                : (frameTime - state.lastFrameNanos) / 1_000_000_000f;
        state.lastFrameNanos = frameTime;
        boolean paused = Minecraft.getInstance().isPaused();
        state.motion.advance(paused ? 0 : delta);
        float displayHp = state.motion.health;
        float displayArmor = state.motion.armor;
        double titleSeconds = state.titleAnimation.advance(frameTime, paused);
        double seconds = state.motion.age;
        long now = (long) (seconds * 1_000_000_000L);
        float shield = LindverHudMotion.clamp(state.armor);
        if (state.shieldAnimation == null)
            state.shieldAnimation = new ShenronHealthBarOverlay.ShieldAnimationState(shield);
        state.shieldAnimation.observe(shield, now);

        GuiGraphics g = event.getGuiGraphics();
        int width = Math.max(1, Math.min(HUD_WIDTH, g.guiWidth() - 16));
        int height = Math.max(1, Math.round(width * H / (float) W));
        int x = (g.guiWidth() - width) / 2;
        int titleY = Math.max(2, event.getY() - 9);
        // Move the frame 2 GUI pixels closer to LINDVER while keeping the title clear.
        int y = Math.max(titleY + TITLE_HEIGHT, event.getY() - 14);
        event.setCanceled(true);
        event.setIncrement(Math.max(event.getIncrement(), y + height + 8 - event.getY()));

        g.flush();
        g.pose().pushPose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        try {
            whole(g, FRAME, x, y, width, height);
            int left0 = mapX(x, width, LO[0]), right0 = mapX(x, width, HI[0]);
            int left1 = mapX(x, width, LO[1]), right1 = mapX(x, width, HI[1]);
            int total = right0 - left0 + right1 - left1;
            int healthPixels = displayHp >= 1 ? total : (int) Math.floor(total * displayHp);
            int shieldPixels = displayArmor >= 1 ? total : (int) Math.floor(total * displayArmor);
            int consumed = 0;
            for (int i = 0; i < 2; i++) {
                int left = i == 0 ? left0 : left1, right = i == 0 ? right0 : right1;
                int available = Math.max(0, right - left);
                int filled = Math.max(0, Math.min(available, healthPixels - consumed));
                // Apply the depleted-track texture only inside the empty HP region.
                if (left + filled < right) {
                    g.enableScissor(left + filled, y, right, y + height);
                    try { whole(g, EMPTY, x, y, width, height); }
                    finally { g.disableScissor(); }
                }
                int hpTop = y + Math.round(66 * height / (float) H);
                int hpBottom = y + Math.round(84 * height / (float) H);
                if (filled > 0 && hpBottom > hpTop) {
                    g.enableScissor(left, hpTop, left + filled, hpBottom);
                    try {
                        ShenronHealthBarOverlay.renderHealthSparkles(
                                g, left, hpTop, filled, hpBottom, seconds);
                    } finally { g.disableScissor(); }
                }
                int armorFilled = Math.max(0, Math.min(available, shieldPixels - consumed));
                // A one-pixel armor rail below each wing track avoids crossing the eye.
                int armorY = Math.max(hpBottom + 1, y + Math.round(90 * height / (float) H));
                ShenronHealthBarOverlay.renderShieldTrackAt(g, left, right, armorY,
                        left - Math.max(3, Math.round(width * .045f)),
                        available == 0 ? 0 : Math.min(1f, (armorFilled + .001f) / available),
                        state.shieldAnimation, now, seconds, i == 0);
                consumed += available;
            }
            ShenronHealthBarOverlay.renderLindverTitle(g, event.getY(), titleSeconds);
        } finally {
            g.flush();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            g.pose().popPose();
        }
    }

    private static int mapX(int x, int width, int source) {
        return x + Math.round(source * width / (float) W);
    }
    private static void whole(GuiGraphics g, ResourceLocation texture,
                              int x, int y, int width, int height) {
        g.blit(texture, x, y, width, height, 0f, 0f, W, H, W, H);
    }
    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/gui/lindver/" + name + ".png");
    }
}
