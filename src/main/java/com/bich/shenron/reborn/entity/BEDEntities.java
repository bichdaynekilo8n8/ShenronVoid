package com.bich.shenron.reborn.entity;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;

public final class BEDEntities {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, "shenronvoid");
    public static final Supplier<EntityType<PlasmaBolt>> PLASMA_BOLT = register("plasma_bolt",
            EntityType.Builder.<PlasmaBolt>of(PlasmaBolt::new, MobCategory.MISC).sized(.8f, .8f).clientTrackingRange(10));
    public static final Supplier<EntityType<VoidOrb>> VOID_ORB = register("void_orb",
            EntityType.Builder.<VoidOrb>of(VoidOrb::new, MobCategory.MISC).noSave().sized(1.2f, 1.2f).clientTrackingRange(16));
    public static final Supplier<EntityType<SkyBeam>> SKY_BEAM = register("sky_beam",
            EntityType.Builder.<SkyBeam>of(SkyBeam::new, MobCategory.MISC).noSave().sized(.5f, .5f).clientTrackingRange(16));
    public static final Supplier<EntityType<ZiplineHandle>> ZIPLINE_HANDLE = register("zipline_handle",
            EntityType.Builder.<ZiplineHandle>of(ZiplineHandle::new, MobCategory.MISC).noSave().sized(.2f, .2f)
                    .passengerAttachments(-1.4f).clientTrackingRange(10));
    private static <T extends net.minecraft.world.entity.Entity> Supplier<EntityType<T>> register(String name, EntityType.Builder<T> builder) {
        return TYPES.register("reborn_" + name, () -> builder.updateInterval(1).build("shenronvoid:reborn_" + name));
    }
    public static void register(IEventBus bus) { TYPES.register(bus); }
    private BEDEntities() {}
}
