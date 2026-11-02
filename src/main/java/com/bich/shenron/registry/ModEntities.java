
package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.bich.shenron.entity.LindverEntity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModEntities {

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(
                    BuiltInRegistries.ENTITY_TYPE,
                    ShenronMod.MODID
            );

    public static final Supplier<EntityType<ShenronBossEntity>> SHENRON =
            ENTITY_TYPES.register(
                    "shenron_boss",
                    () -> EntityType.Builder.of(
                                    ShenronBossEntity::new,
                                    MobCategory.MONSTER
                            )
                            .sized(0.84F, 2.34F)
                            .clientTrackingRange(10)
                            .build("shenron_boss")
            );

    public static final Supplier<EntityType<LindverEntity>> LINDVER =
            ENTITY_TYPES.register("lindver", () -> EntityType.Builder
                    .<LindverEntity>of(LindverEntity::new, MobCategory.MONSTER)
                    .sized(0.90F, 2.50F)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("lindver"));

    public static final Supplier<EntityType<ShenronSilverTornadoEntity>> SILVER_TORNADO =
            ENTITY_TYPES.register("silver_tornado", () -> EntityType.Builder
                    .<ShenronSilverTornadoEntity>of(ShenronSilverTornadoEntity::new, MobCategory.MISC)
                    .sized(4.5F, 8.0F)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(10)
                    .updateInterval(20)
                    .build("silver_tornado"));

    /** Visual-only summoned sword for GIANT_SWORD; hit logic stays in the Goal. */
    public static final Supplier<EntityType<ShenronGiantSwordEntity>> GIANT_SWORD =
            ENTITY_TYPES.register("giant_sword", () -> EntityType.Builder
                    .<ShenronGiantSwordEntity>of(ShenronGiantSwordEntity::new, MobCategory.MISC)
                    .sized(0.1F, 0.1F)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("giant_sword"));
}
