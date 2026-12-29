package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

final class IceburstFurnaceScreen extends AbstractContainerScreen<IceburstFurnaceMenu> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "textures/gui/container/iceburst_furnace.png");
    private static final int LABEL_COLOR = 0xD8E6EF;
    private static final int ARROW_X = 86, ARROW_Y = 35, ARROW_HEIGHT = 16;
    private static final int GAS_X = 78, GAS_Y = 54;
    private static final int FIRE_X = 57, FIRE_Y = 36, ICON_SIZE = 14;
    private static final int SPRITE_Y = 168;

    IceburstFurnaceScreen(IceburstFurnaceMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (!menu.getCarried().isEmpty()) return;

        if (isHovering(FIRE_X, FIRE_Y, ICON_SIZE, ICON_SIZE, mouseX, mouseY)) {
            graphics.renderTooltip(font, Component.translatable("gui.shenronvoid.iceburst_furnace.fuel",
                    menu.fuelTicks(), menu.fuelDuration()), mouseX, mouseY);
        } else if (isHovering(ARROW_X, ARROW_Y, IceburstFurnaceMenu.ARROW_WIDTH, ARROW_HEIGHT, mouseX, mouseY)
                || menu.isRefilling() && isHovering(GAS_X, GAS_Y, ICON_SIZE, ICON_SIZE, mouseX, mouseY)) {
            String key = menu.isRefilling() ? "gui.shenronvoid.iceburst_furnace.refill"
                    : "gui.shenronvoid.iceburst_furnace.smelting";
            graphics.renderTooltip(font, Component.translatable(key, menu.progressTicks(), menu.cycleDuration()),
                    mouseX, mouseY);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, LABEL_COLOR, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LABEL_COLOR, false);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        int fireHeight = menu.fireHeight();
        if (fireHeight > 0) {
            int offset = ICON_SIZE - fireHeight;
            graphics.blit(TEXTURE, leftPos + FIRE_X, topPos + FIRE_Y + offset,
                    48, SPRITE_Y + offset, ICON_SIZE, fireHeight);
        }
        int arrowWidth = menu.arrowWidth();
        if (arrowWidth > 0) {
            graphics.blit(TEXTURE, leftPos + ARROW_X, topPos + ARROW_Y,
                    menu.isRefilling() ? 24 : 0, SPRITE_Y, arrowWidth, ARROW_HEIGHT);
        }
        if (menu.isRefilling()) {
            graphics.blit(TEXTURE, leftPos + GAS_X, topPos + GAS_Y, 62, SPRITE_Y, ICON_SIZE, ICON_SIZE);
        }
    }
}
