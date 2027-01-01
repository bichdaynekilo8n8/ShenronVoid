package com.bich.shenron;

import com.bich.shenron.combat.CelestialPacket;
import com.bich.shenron.combat.AbsoluteCommandPacket;
import com.bich.shenron.combat.RealityInversionPacket;
import com.bich.shenron.event.ModEntityEvents;
import com.bich.shenron.hud.LindverHudPackets;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.registry.ModParticles;
import com.bich.shenron.registry.ModMobEffects;
import com.bich.shenron.temporal.TemporalDomainPacket;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

@Mod(ShenronMod.MODID)
public final class ShenronMod {
    public static final String MODID = "shenronvoid";

    public static final Logger LOGGER = LogUtils.getLogger();

    private static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> SHENRON_TAB =
            CREATIVE_TABS.register("shenron", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.shenronvoid"))
                    .withTabsBefore(CreativeModeTabs.COMBAT)
                    .icon(() -> ModItems.CREATIVE_TAB_ICON.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.SHENRON_SPAWN_EGG.get());
                        output.accept(ModItems.SHATTERED_VOID_SIGIL.get());
                        com.bich.shenron.odm.OdmItems.addCreativeItems(output);
                    })
                    .build());

    public ShenronMod(IEventBus modEventBus, net.neoforged.fml.ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                com.bich.shenron.world.fracture.CataclysmConfig.SPEC, "shenronvoid-cataclysm-server.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                com.bich.shenron.combat.HeavenlyPunishment.SPEC, "shenronvoid-heavenly-punishment.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,
                com.bich.shenron.combat.CelestialImpactConfig.SPEC, "shenronvoid-celestial-impact-client.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,
                com.bich.shenron.client.renderer.VerticalSeamConfig.SPEC, "shenronvoid-vertical-seam-client.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,
                com.bich.shenron.world.altar.CovenantClientConfig.SPEC, "shenronvoid-covenant-client.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                com.bich.shenron.world.NoOxygenConfig.SPEC, "shenronvoid-no-oxygen-server.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                com.bich.shenron.odm.ODMConfig.SPEC, "shenronvoid-odm-server.toml");
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,
                com.bich.shenron.odm.ODMConfig.PRESENTATION, "shenronvoid-odm-client.toml");
        com.bich.shenron.world.shattered.ShatteredWorldFeatures.register(modEventBus);
        com.bich.shenron.world.fracture.DomainBlocks.register(modEventBus);
        ModEntities.ENTITY_TYPES.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        com.bich.shenron.world.fracture.RelicComponents.COMPONENTS.register(modEventBus);
        com.bich.shenron.world.fracture.GuardianAppearance.register(modEventBus);
        com.bich.shenron.reborn.BetterEnderDragon.register(modEventBus, container);
        com.bich.shenron.world.fracture.abyssal.WREntities.register(modEventBus);
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.SERVER,
                com.bich.shenron.world.fracture.GuardianCombatConfig.SPEC, "shenronvoid-guardians-server.toml");
        modEventBus.addListener(com.bich.shenron.world.fracture.FracturePacket::register);
        com.bich.shenron.odm.OdmItems.register(modEventBus);
        ModSounds.SOUND_EVENTS.register(modEventBus);
        ModParticles.PARTICLES.register(modEventBus);
        ModMobEffects.MOB_EFFECTS.register(modEventBus);
        CREATIVE_TABS.register(modEventBus);
        modEventBus.addListener(this::addCreative);
        // Register MOD-bus listeners explicitly to avoid deprecated automatic bus selection.
        modEventBus.addListener(ModEntityEvents::registerAttributes);
        modEventBus.addListener(com.bich.shenron.world.fracture.GuardianCombatConfig::addAttributes);
        com.bich.shenron.world.fracture.AbyssalTiming.register(modEventBus);
        modEventBus.addListener(CelestialPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.BlackHoleVisualPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.Phase3BeamPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.AirSlashBarragePacket::register);
        modEventBus.addListener(com.bich.shenron.combat.GiantArrowPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.RadialSlashPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.ReflectShieldPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.AbsorptionPunishPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.VoidStrikePacket::register);
        modEventBus.addListener(com.bich.shenron.combat.VoidBulletPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.InheritedSlashPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.SkillMomentPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.ThunderstormVisualPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.Phase5MirrorVisualPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.ShieldRestorationVisualPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.WardenSummonVisualPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.VoidOrbPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.InjuryPunchPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.InjuryMarkPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverPhantomPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverVfxCuePacket::register);
        modEventBus.addListener(com.bich.shenron.world.fracture.GuardianImpact::register);
        modEventBus.addListener(com.bich.shenron.combat.AreaCurseVisualPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.VoidCelestialJudgmentPacket::register);
        modEventBus.addListener(com.bich.shenron.world.city.MosslornAtmospherePacket::register);
        modEventBus.addListener(com.bich.shenron.world.VerticalLoopResumePacket::register);
        modEventBus.addListener(com.bich.shenron.combat.CelestialImpactPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverAirSlashPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverShadowChainPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverDragonVolleyPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.SkyLaserPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.PunishmentPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverDiveSlamPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverClawFrenzyPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverShadowTrapPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverHomingBarragePacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverImpalePacket::register);
        modEventBus.addListener(com.bich.shenron.combat.LindverAerialAssaultPacket::register);
        modEventBus.addListener(AbsoluteCommandPacket::register);
        modEventBus.addListener(com.bich.shenron.combat.AbsoluteCommandVisualPacket::register);
        modEventBus.addListener(RealityInversionPacket::register);
        modEventBus.addListener(TemporalDomainPacket::register);
        modEventBus.addListener(LindverHudPackets::register);
        modEventBus.addListener(com.bich.shenron.combat.SilverAwakeningReceipt::register);
        modEventBus.addListener(com.bich.shenron.world.altar.CovenantPacket::register);
        modEventBus.addListener(com.bich.shenron.world.altar.ShenronMusicPacket::register);
        modEventBus.addListener(com.bich.shenron.world.altar.AltarSigilPacket::register);
        modEventBus.addListener(com.bich.shenron.world.altar.ArenaResonancePacket::register);
        modEventBus.addListener(com.bich.shenron.odm.ODMNetworking::register);
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(ModItems.SHENRON_SPAWN_EGG.get());
        }
    }
}
