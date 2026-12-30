package com.bich.shenron.odm;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class ODMSkillScreen extends Screen {
    private static final String KEY = "odm.shenronvoid.skills";
    private static ODMSkills.State state = ODMSkills.State.EMPTY;

    ODMSkillScreen() { super(Component.translatable(KEY)); }

    static void sync(ODMSkills.State update) {
        state = update;
        var game = net.minecraft.client.Minecraft.getInstance();
        if (game.screen instanceof ODMSkillScreen screen) screen.rebuildWidgets();
        if (update.gained() > 0 && game.player != null) {
            game.player.displayClientMessage(Component.translatable(KEY + ".gain", update.gained()), true);
        }
    }

    static boolean reverseGrip() { return (state.active() & ODMSkills.Skill.REVERSE_GRIP.mask()) != 0; }
    static boolean torpedoSkill() { return (state.active() & ODMSkills.Skill.TORPEDO_DASH.mask()) != 0; }

    static void reset() { state = ODMSkills.State.EMPTY; }

    @Override protected void init() {
        int center = width / 2;
        int top = height / 2 - 79;
        for (ODMSkills.Skill skill : ODMSkills.Skill.values()) {
            boolean unlocked = (state.unlocked() & skill.mask()) != 0;
            boolean active = (state.active() & skill.mask()) != 0;
            int action = unlocked ? active ? 2 : 1 : 0;
            var label = switch (action) {
                case 1 -> Component.translatable(KEY + ".enable");
                case 2 -> Component.translatable(KEY + ".disable");
                default -> Component.translatable(KEY + ".unlock", skill.cost);
            };
            int y = top + 40 + skill.ordinal() * 59;
            Button button = addRenderableWidget(Button.builder(label,
                    btn -> PacketDistributor.sendToServer(new ODMSkills.Action(skill.id, action)))
                    .bounds(center + 24, y, 104, 20).build());
            button.active = unlocked || state.xp() >= skill.cost;
        }
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int center = width / 2;
        int top = height / 2 - 79;
        graphics.drawCenteredString(font, title, center, top, 0xFFFFFF);
        graphics.drawCenteredString(font, Component.translatable(KEY + ".xp", state.xp()), center, top + 15, 0xE1CA9A);
        for (ODMSkills.Skill skill : ODMSkills.Skill.values()) {
            int y = top + 46 + skill.ordinal() * 59;
            graphics.drawString(font, Component.translatable(KEY + "." + skill.id), center - 128, y, 0xFFFFFF);
            graphics.drawWordWrap(font, Component.translatable(KEY + "." + skill.id + ".description"),
                    center - 128, y + 17, 256, 0xCCCCCC);
        }
    }

    @Override public boolean isPauseScreen() { return false; }
}
