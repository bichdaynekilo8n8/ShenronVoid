
package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronRestorationSwordEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.entity.ShenronGiantShadowEntity;
import com.bich.shenron.entity.ShenronSilverTornadoEntity;
import com.bich.shenron.entity.ShenronSummoningCageEntity;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverShadeEntity;
import com.bich.shenron.entity.LindverMagicSwordEntity;
import com.bich.shenron.entity.LindverFallingSwordEntity;
import com.bich.shenron.entity.LindverHomingOrbEntity;
import com.bich.shenron.entity.LindverEnderDragonShadowEntity;
import com.bich.shenron.entity.WardenMinionEntity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityAttachment;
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

    // The owner saves the four slots atomically. Proxies never have independent chunk NBT.
    public static final Supplier<EntityType<ShenronRestorationSwordEntity>> RESTORATION_SWORD =
            ENTITY_TYPES.register("restoration_sword", () -> EntityType.Builder
                    .<ShenronRestorationSwordEntity>of(ShenronRestorationSwordEntity::new, MobCategory.MISC)
                    .sized(ShenronRestorationSwordEntity.WIDTH, ShenronRestorationSwordEntity.HEIGHT)
                    .fireImmune().noSave().noSummon().clientTrackingRange(12).updateInterval(3)
                    .build("restoration_sword"));

    public static final Supplier<EntityType<ShenronSummoningCageEntity>> SHENRON_SUMMONING_CAGE =
            ENTITY_TYPES.register("shenron_summoning_cage", () -> EntityType.Builder
                    .of(ShenronSummoningCageEntity::new, MobCategory.MISC)
                    .sized(ShenronSummoningCageEntity.WIDTH, ShenronSummoningCageEntity.HEIGHT)
                    .fireImmune().clientTrackingRange(5).build("shenron_summoning_cage"));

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

    public static final Supplier<EntityType<WardenMinionEntity>> WARDEN_MINION =
            ENTITY_TYPES.register("warden_minion", () -> EntityType.Builder
                    .of(WardenMinionEntity::new, MobCategory.MONSTER)
                    .sized(0.9F, 2.9F)
                    .passengerAttachments(3.15F)
                    .attach(EntityAttachment.WARDEN_CHEST, 0, 1.6F, 0)
                    .clientTrackingRange(16)
                    .fireImmune()
                    .build("warden_minion"));

    /** Visual-only, non-saved Lindver copies for Skill 4 (no independent AI). */
    public static final Supplier<EntityType<LindverShadeEntity>> LINDVER_SHADE =
            ENTITY_TYPES.register("lindver_shade", () -> EntityType.Builder
                    .<LindverShadeEntity>of(LindverShadeEntity::new, MobCategory.MISC)
                    .sized(0.90F, 2.50F)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("lindver_shade"));

    /** Eight unsaved 3D magic sword projectiles for Lindver Skill 5. */
    public static final Supplier<EntityType<LindverMagicSwordEntity>> LINDVER_MAGIC_SWORD =
            ENTITY_TYPES.register("lindver_magic_sword", () -> EntityType.Builder
                    .<LindverMagicSwordEntity>of(LindverMagicSwordEntity::new, MobCategory.MISC)
                    .sized(0.42F, 0.42F)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("lindver_magic_sword"));

    /** One no-save 3D giant sword for Lindver's six-second Skill 6 ritual. */
    public static final Supplier<EntityType<LindverFallingSwordEntity>> LINDVER_FALLING_SWORD =
            ENTITY_TYPES.register("lindver_falling_sword", () -> EntityType.Builder
                    .<LindverFallingSwordEntity>of(LindverFallingSwordEntity::new, MobCategory.MISC)
                    .sized(0.6F, 0.6F)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .build("lindver_falling_sword"));

    /** Skill 10: up to 25 independent, homing, non-persistent energy orbs. */
    public static final Supplier<EntityType<LindverHomingOrbEntity>> LINDVER_HOMING_ORB =
            ENTITY_TYPES.register("lindver_homing_orb", () -> EntityType.Builder
                    .<LindverHomingOrbEntity>of(LindverHomingOrbEntity::new, MobCategory.MISC)
                    .sized(0.35F, 0.35F)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .build("lindver_homing_orb"));

    /** Skill 13: independent, unsaved energy visual; no vanilla dragon entity or multipart state. */
    public static final Supplier<EntityType<LindverEnderDragonShadowEntity>> LINDVER_ENDER_DRAGON_SHADOW =
            ENTITY_TYPES.register("lindver_ender_dragon_shadow", () -> EntityType.Builder
                    .<LindverEnderDragonShadowEntity>of(LindverEnderDragonShadowEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(16)
                    .updateInterval(1)
                    .build("lindver_ender_dragon_shadow"));

    public static final Supplier<EntityType<com.bich.shenron.entity.ShenronAbyssVortexEntity>> ABYSS_VORTEX =
            ENTITY_TYPES.register("abyss_vortex", () -> EntityType.Builder
                    .<com.bich.shenron.entity.ShenronAbyssVortexEntity>of(
                            com.bich.shenron.entity.ShenronAbyssVortexEntity::new, MobCategory.MISC)
                    .sized(22F, 28F).fireImmune().clientTrackingRange(16).updateInterval(2)
                    .build("abyss_vortex"));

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
    /** Phase-5 skill 20: unsaved apparition, no living attributes or boss bar. */
    public static final Supplier<EntityType<ShenronGiantShadowEntity>> GIANT_SHADOW =
            ENTITY_TYPES.register("shenron_giant_shadow", () -> EntityType.Builder
                    .<ShenronGiantShadowEntity>of(ShenronGiantShadowEntity::new, MobCategory.MISC)
                    .sized(0.1F, 0.1F)
                    .fireImmune()
                    .noSave()
                    .clientTrackingRange(32)
                    .updateInterval(1)
                    .build("shenron_giant_shadow"));

}
