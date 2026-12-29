package com.bich.shenron.odm;

import com.bich.shenron.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class IceburstFurnaceEntity extends BaseContainerBlockEntity {
    static final int PRIMARY = 0, SECONDARY = 1, FUEL = 2, OUTPUT = 3, SIZE = 4;
    static final int REFILL_TICKS = 80;
    private static final int SMELT_TICKS = 200;
    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private int burn, burnDuration, progress;
    private Process current = Process.NONE;
    private final SimpleContainerData display = new SimpleContainerData(4);

    private enum Process { NONE, REFILL, HARDEN, STEEL }

    IceburstFurnaceEntity(BlockPos pos, BlockState state) {
        super(IceburstFurnace.ENTITY.get(), pos, state);
    }

    @Override public int getContainerSize() { return SIZE; }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> stacks) { items = stacks; }
    @Override protected Component getDefaultName() { return Component.translatable("block.shenronvoid.iceburst_furnace"); }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return new IceburstFurnaceMenu(id, inventory, this, display);
    }

    static void tick(Level level, BlockPos pos, BlockState state, IceburstFurnaceEntity furnace) {
        furnace.process(level, pos, state);
    }

    private void process(Level level, BlockPos pos, BlockState state) {
        Process next = recipe();
        int previousBurn = burn;
        int previousProgress = progress;
        boolean refilling = next == Process.REFILL;
        boolean changed = current != next;
        if (changed) {
            current = next;
            progress = 0;
        }
        if (burn > 0 && !refilling) burn--;
        if (next != Process.NONE && !refilling && burn == 0) {
            ItemStack fuel = getItem(FUEL);
            burnDuration = burn = burnTime(fuel);
            if (burn > 0) fuel.shrink(1);
        }
        int duration = refilling ? REFILL_TICKS : SMELT_TICKS;
        if (next != Process.NONE && (refilling || burn > 0)) {
            if (++progress >= duration) {
                finish(next);
                progress = 0;
                changed = true;
                if (refilling) level.playSound(null, pos, ModSounds.ICEBURST_GAS_REFILL.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
            }
        } else {
            progress = 0;
        }
        boolean lit = refilling || burn > 0;
        if (state.getValue(BlockStateProperties.LIT) != lit) {
            level.setBlock(pos, state.setValue(BlockStateProperties.LIT, lit), 3);
        }
        display.set(0, burn);
        display.set(1, burnDuration);
        display.set(2, progress);
        display.set(3, duration);
        if (changed || burn != previousBurn || progress != previousProgress) setChanged();
    }

    private Process recipe() {
        ItemStack primary = getItem(PRIMARY);
        ItemStack secondary = getItem(SECONDARY);
        if (primary.is(OdmItems.ICE_BURST_CLUSTER.get()) && secondary.is(OdmItems.GAS.get())
                && GasCanisterItem.getGas(secondary) < GasCanisterItem.MAX_GAS) return Process.REFILL;
        if (primary.is(Items.BAMBOO) && primary.getCount() >= 2 && secondary.is(Items.RAW_IRON)
                && secondary.getCount() >= 2 && canOutput(OdmItems.SHAFT.toStack())) return Process.HARDEN;
        if (primary.is(OdmItems.SHAFT.get()) && secondary.is(Items.IRON_INGOT)
                && canOutput(OdmItems.STEEL.toStack())) return Process.STEEL;
        return Process.NONE;
    }

    private boolean canOutput(ItemStack result) {
        ItemStack output = getItem(OUTPUT);
        return output.isEmpty() || ItemStack.isSameItemSameComponents(output, result) && output.getCount() < output.getMaxStackSize();
    }

    private void finish(Process recipe) {
        ItemStack secondary = getItem(SECONDARY);
        if (recipe == Process.REFILL) {
            GasCanisterItem.setGas(secondary, GasCanisterItem.getGas(secondary) + 25);
            getItem(PRIMARY).shrink(1);
            return;
        }
        boolean hardened = recipe == Process.HARDEN;
        ItemStack output = getItem(OUTPUT);
        if (output.isEmpty()) setItem(OUTPUT, hardened ? OdmItems.SHAFT.toStack() : OdmItems.STEEL.toStack());
        else output.grow(1);
        int count = hardened ? 2 : 1;
        getItem(PRIMARY).shrink(count);
        secondary.shrink(count);
    }

    static int burnTime(ItemStack fuel) {
        if (fuel.is(Items.COAL) || fuel.is(Items.CHARCOAL)) return 1600;
        if (fuel.is(Items.COAL_BLOCK)) return 16000;
        if (fuel.is(Items.BLAZE_ROD)) return 2400;
        if (fuel.is(Items.LAVA_BUCKET)) return 20000;
        if (fuel.is(Items.STICK)) return 100;
        if (fuel.is(Items.BAMBOO)) return 50;
        return fuel.is(ItemTags.LOGS_THAT_BURN) || fuel.is(ItemTags.PLANKS)
                ? Math.min(300, fuel.getBurnTime(RecipeType.SMELTING)) : 0;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        ContainerHelper.saveAllItems(tag, items, lookup);
        tag.putInt("Burn", burn);
        tag.putInt("BurnDuration", burnDuration);
        tag.putInt("Progress", progress);
        tag.putInt("Process", current.ordinal());
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, lookup);
        burn = Math.clamp(tag.getInt("Burn"), 0, 20000);
        burnDuration = Math.clamp(tag.getInt("BurnDuration"), burn, 20000);
        current = Process.values()[Math.clamp(tag.getInt("Process"), 0, Process.values().length - 1)];
        progress = Math.clamp(tag.getInt("Progress"), 0, (current == Process.REFILL ? REFILL_TICKS : SMELT_TICKS) - 1);
    }
}
