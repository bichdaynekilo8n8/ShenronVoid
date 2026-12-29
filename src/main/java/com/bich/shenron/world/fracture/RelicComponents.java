package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.UUID;
import java.util.function.Supplier;

public final class RelicComponents {
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ShenronMod.MODID);
    public static final Supplier<DataComponentType<UUID>> ID = COMPONENTS.registerComponentType("skyfracture_id",
            builder -> builder.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    public static final Supplier<DataComponentType<UUID>> SEAL = COMPONENTS.registerComponentType("skyfracture_seal",
            builder -> builder.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    public static final Supplier<DataComponentType<Integer>> ENERGY = COMPONENTS.registerComponentType("skyfracture_energy",
            builder -> builder.persistent(Codec.intRange(0, 7)).networkSynchronized(ByteBufCodecs.VAR_INT));

    public static final Supplier<DataComponentType<Boolean>> VEILED = COMPONENTS.registerComponentType("dragon_heart",
            builder -> builder.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    private RelicComponents() { }
}
