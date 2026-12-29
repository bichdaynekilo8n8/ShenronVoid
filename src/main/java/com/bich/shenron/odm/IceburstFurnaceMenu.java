package com.bich.shenron.odm;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static com.bich.shenron.odm.IceburstFurnaceEntity.*;

final class IceburstFurnaceMenu extends AbstractContainerMenu {
    static final int ARROW_WIDTH = 24;
    private final Container furnace;
    private final ContainerData data;

    IceburstFurnaceMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(SIZE), new SimpleContainerData(4));
    }

    IceburstFurnaceMenu(int id, Inventory inventory, Container furnace, ContainerData data) {
        super(IceburstFurnace.MENU.get(), id);
        this.furnace = furnace;
        this.data = data;
        checkContainerSize(furnace, SIZE);
        checkContainerDataCount(data, 4);
        addSlot(new FurnaceSlot(PRIMARY, 44, 17));
        addSlot(new FurnaceSlot(SECONDARY, 68, 17));
        addSlot(new FurnaceSlot(FUEL, 56, 53));
        addSlot(new FurnaceSlot(OUTPUT, 116, 35));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, 9 + row * 9 + col, 8 + col * 18, 84 + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 8 + col * 18, 142));
        addDataSlots(data);
    }

    private class FurnaceSlot extends Slot {
        FurnaceSlot(int index, int x, int y) { super(furnace, index, x, y); }
        @Override public boolean mayPlace(ItemStack stack) {
            return switch (getContainerSlot()) {
                case PRIMARY -> stack.is(Items.BAMBOO) || stack.is(OdmItems.SHAFT.get()) || stack.is(OdmItems.ICE_BURST_CLUSTER.get());
                case SECONDARY -> stack.is(Items.RAW_IRON) || stack.is(Items.IRON_INGOT) || stack.is(OdmItems.GAS.get());
                case FUEL -> burnTime(stack) > 0;
                default -> false;
            };
        }
    }

    @Override public boolean stillValid(Player player) { return furnace.stillValid(player); }
    int fuelTicks() { return data.get(0); }
    int fuelDuration() { return data.get(1); }
    int progressTicks() { return data.get(2); }
    int cycleDuration() { return data.get(3); }
    boolean isRefilling() { return cycleDuration() == REFILL_TICKS; }
    int fireHeight() { return scaled(fuelTicks(), fuelDuration(), 14); }
    int arrowWidth() { return scaled(progressTicks(), cycleDuration(), ARROW_WIDTH); }
    private static int scaled(int value, int maximum, int pixels) {
        return Math.clamp(pixels * value / Math.max(1, maximum), 0, pixels);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!stillValid(player) || !slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int end = slots.size();
        boolean moved;
        if (index < SIZE) {
            moved = moveItemStackTo(stack, SIZE, end, index == OUTPUT);
        } else {
            moved = false;
            for (int input = PRIMARY; input < OUTPUT; input++) {
                if (slots.get(input).mayPlace(stack) && moveItemStackTo(stack, input, input + 1, false)) {
                    moved = true;
                    break;
                }
            }
            if (!moved) {
                int hotbar = end - 9;
                moved = index < hotbar ? moveItemStackTo(stack, hotbar, end, false) : moveItemStackTo(stack, SIZE, hotbar, false);
            }
        }
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }
}
