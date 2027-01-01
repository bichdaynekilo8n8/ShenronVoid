package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class OdmItems {
    private static final DeferredRegister<ArmorMaterial> MATERIALS =
            DeferredRegister.create(Registries.ARMOR_MATERIAL, ShenronMod.MODID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ShenronMod.MODID);
    private static final DeferredHolder<ArmorMaterial, ArmorMaterial> MATERIAL = MATERIALS.register("odm", () ->
            new ArmorMaterial(Map.of(ArmorItem.Type.LEGGINGS, 2, ArmorItem.Type.BOOTS, 2), 9,
                    SoundEvents.ARMOR_EQUIP_CHAIN, () -> Ingredient.of(Items.IRON_INGOT),
                    List.of(new ArmorMaterial.Layer(id("odm"))), 0, 0));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> ODM_HARNESS_GEAR =
            COMPONENTS.registerComponentType("odm_harness_gear", builder ->
                    builder.persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC));

    public static final DeferredItem<ODMHarnessItem> HARNESS = ModItems.ITEMS.register("odm_harness",
            () -> new ODMHarnessItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<ODMBootsItem> BOOTS = ModItems.ITEMS.register("odm_boots",
            () -> new ODMBootsItem(new Item.Properties().durability(195)));
    public static final DeferredItem<ODMGearItem> GEAR = ModItems.ITEMS.register("odm_gear",
            () -> new ODMGearItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<ODMAPGItem> ODM_APG = ModItems.ITEMS.register("odm_apg",
            () -> new ODMAPGItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<ODMGearItem> TRAINING_RIG = ModItems.ITEMS.register("odm_training_rig",
            () -> new ODMGearItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<GasCanisterItem> GAS = ModItems.ITEMS.register("gas_canister",
            () -> new GasCanisterItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<BladeItem> BLADE = ModItems.ITEMS.register("blade",
            () -> new BladeItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<BladeComponentItem> BLADE_COMPONENT = ModItems.ITEMS.register("blade_component",
            () -> new BladeComponentItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<Item> APG_GUN = ModItems.ITEMS.register("apg_gun",
            () -> new OdmApgGun(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> CARTRIDGE = ModItems.ITEMS.registerSimpleItem("apg_cartridge");
    public static final DeferredItem<Item> WIRES = ModItems.ITEMS.registerSimpleItem("odm_wires");
    public static final DeferredItem<Item> SPRING = ModItems.ITEMS.registerSimpleItem("odm_spring");
    public static final DeferredItem<Item> CYLINDER = ModItems.ITEMS.registerSimpleItem("odm_cyllinder");
    public static final DeferredItem<Item> ICE_BURST_CLUSTER = ModItems.ITEMS.registerSimpleItem("ice_burst_cluster");
    public static final DeferredItem<Item> SHAFT = ModItems.ITEMS.registerSimpleItem("hardened_iron_bamboo");
    public static final DeferredItem<Item> LEATHER = ModItems.ITEMS.registerSimpleItem("ultrahard_leather");
    public static final DeferredItem<Item> STEEL = ModItems.ITEMS.registerSimpleItem("ultrahard_steel_ingot");
    public static final DeferredItem<Item> NUGGET = ModItems.ITEMS.registerSimpleItem("ultrahard_steel_nugget");

    private static final Map<String, DeferredHolder<SoundEvent, SoundEvent>> SOUNDS = new LinkedHashMap<>();
    static {
        for (String name : List.of("gas_boost", "hook_shoot_1", "hook_shoot_2", "hook_shoot_apg", "hook_impact",
                "hook_retract", "odm_flight", "odm_reeling", "bladeswing")) {
            SOUNDS.put(name, ModSounds.SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(id(name))));
        }
    }

    private OdmItems() {}

    public static void register(IEventBus bus) {
        IceburstFurnace.register(bus);
        OdmGasTank.register(bus);
        MATERIALS.register(bus);
        bus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(OdmHarness::registerSlots));
        COMPONENTS.register(bus);
        ModItems.ITEMS.addAlias(id("odm_gas_canister"), id("gas_canister"));
        ModItems.ITEMS.addAlias(id("odm_empty_canister"), id("gas_canister"));
        ModItems.ITEMS.addAlias(id("odm_blade_grip"), id("blade"));
        ModItems.ITEMS.addAlias(id("odm_blade"), id("blade_component"));
        ModItems.ITEMS.addAlias(id("odm_cable_spool"), id("odm_wires"));
        ModItems.ITEMS.addAlias(id("odm_regulator"), id("odm_cyllinder"));
    }

    public static void addCreativeItems(CreativeModeTab.Output output) {
        for (var item : List.of(HARNESS, BOOTS, GEAR, ODM_APG, TRAINING_RIG, GAS, BLADE, BLADE_COMPONENT,
                APG_GUN, CARTRIDGE, WIRES, SPRING, CYLINDER, ICE_BURST_CLUSTER, SHAFT, LEATHER, STEEL, NUGGET,
                IceburstFurnace.ITEM, IceburstFurnace.ICEBURST_ITEM, OdmGasTank.ITEM)) {
            output.accept(item.get());
        }
    }

    public static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, name); }
    public static SoundEvent sound(String name) { return SOUNDS.get(name).get(); }
    public static boolean isODMGear(Item item) { return item instanceof ODMGearItem || isAPG(item); }
    public static boolean isAPG(Item item) { return item instanceof ODMAPGItem; }
    public static boolean isValidGrip(ItemStack gear, Item item) {
        return item == (isAPG(gear.getItem()) ? APG_GUN.get() : BLADE.get());
    }
    public static int getGasFromGear(ItemStack gear) {
        return isAPG(gear.getItem()) ? ODMAPGItem.getGas(gear) : ODMGearItem.getGas(gear);
    }
    public static int getMaxGasForGear(ItemStack gear) {
        return isAPG(gear.getItem()) ? ODMAPGItem.MAX_GAS : ODMGearItem.MAX_GAS;
    }
    public static void setGasOnGear(ItemStack gear, int gas) {
        if (isAPG(gear.getItem())) ODMAPGItem.setGas(gear, gas);
        else ODMGearItem.setGas(gear, gas);
    }
}
