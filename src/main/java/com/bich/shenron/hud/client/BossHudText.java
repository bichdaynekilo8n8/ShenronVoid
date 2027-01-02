package com.bich.shenron.hud.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

/** Typography shared by the awakened Guardian HUDs. */
public final class BossHudText {
    public static final Style TITLE = Style.EMPTY.withFont(ResourceLocation.parse("shenronvoid:void_title"));
    public static final Style BODY = Style.EMPTY.withFont(ResourceLocation.parse("shenronvoid:void_text"));

    private BossHudText() {}

    public static void draw(GuiGraphics gui, Component label, Style style, float x, float y, float depth,
                            float maxWidth, float maxScale, int color) {
        var font = Minecraft.getInstance().font;
        var text = label.copy().withStyle(style).getVisualOrderText();
        int width = font.width(text);
        if (width == 0) return;
        float scale = Math.min(maxScale, maxWidth / width);
        var pose = gui.pose();
        pose.pushPose();
        try {
            pose.translate(x - width * scale * .5f, y - 4 * scale, depth);
            pose.scale(scale, scale, 1);
            gui.drawString(font, text, 0, 0, color, true);
        } finally {
            pose.popPose();
        }
    }
}
