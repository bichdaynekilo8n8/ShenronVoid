package com.bich.shenron.world.shattered;

import com.bich.shenron.ShenronMod;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ShatteredWorldFeatures {
    private static final DeferredRegister<Feature<?>> FEATURES=DeferredRegister.create(Registries.FEATURE,ShenronMod.MODID);
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS=DeferredRegister.create(Registries.CHUNK_GENERATOR,ShenronMod.MODID);
    static {
        FEATURES.register("shattered_world",SavedFeatureId::new);
        GENERATORS.register("shattered_void",() -> ShatteredChunkGenerator.CODEC);
    }
    private ShatteredWorldFeatures() { }
    public static void register(IEventBus bus) { FEATURES.register(bus); GENERATORS.register(bus); }

    /** Retains the registry ID for saved datapacks. The generator owns chunk decoration. */
    private static final class SavedFeatureId extends Feature<NoneFeatureConfiguration> {
        SavedFeatureId() { super(NoneFeatureConfiguration.CODEC); }
        @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) { return false; }
    }
}
