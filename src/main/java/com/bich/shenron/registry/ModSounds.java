package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {

    public static final String PHASE4_MUSIC_ID = "lindver_phase4_music";
    public static final String PHASE5_MUSIC_ID = "shenron_phase5_music";

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(
                    BuiltInRegistries.SOUND_EVENT,
                    ShenronMod.MODID
            );

    public static final DeferredHolder<SoundEvent, SoundEvent>
            SHENRON_BOSS_MUSIC = SOUND_EVENTS.register(
            "shenron_boss_music",
            () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(
                            ShenronMod.MODID,
                            "shenron_boss_music"
                    )
            )
    );

    public static final DeferredHolder<SoundEvent, SoundEvent>
            SHENRON_ENDING_MUSIC = SOUND_EVENTS.register(
            "shenron_ending_music",
            () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(
                            ShenronMod.MODID,
                            "shenron_ending_music"
                    )
            )
    );

    // Separate soundtrack for the vanilla End Poem replacement (45 seconds).
    // The .ogg is optional until the player adds it to the resource folder.
    public static final DeferredHolder<SoundEvent, SoundEvent>
            SHENRON_END_POEM_MUSIC = SOUND_EVENTS.register(
            "shenron_end_poem_music",
            () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(
                            ShenronMod.MODID,
                            "shenron_end_poem_music"
                    )
            )
    );

    public static final DeferredHolder<SoundEvent, SoundEvent> LINDVER_PHASE4_MUSIC =
            SOUND_EVENTS.register(PHASE4_MUSIC_ID, () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, PHASE4_MUSIC_ID)));

    public static final DeferredHolder<SoundEvent, SoundEvent> SHENRON_PHASE5_MUSIC =
            SOUND_EVENTS.register(PHASE5_MUSIC_ID, () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, PHASE5_MUSIC_ID)));

    public static final DeferredHolder<SoundEvent, SoundEvent> SOVEREIGN_FRACTURE = ritual("sovereign_fracture");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOVEREIGN_REBIRTH = ritual("sovereign_rebirth");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOVEREIGN_HEARTBEAT = ritual("sovereign_heartbeat");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOVEREIGN_ARMOR_LOCK = ritual("sovereign_armor_lock");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOVEREIGN_CHARGE = ritual("sovereign_charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> SOVEREIGN_RELEASE = ritual("sovereign_release");
    public static final DeferredHolder<SoundEvent, SoundEvent> DOMAIN_ABYSSAL = ritual("domain_abyssal");
    public static final DeferredHolder<SoundEvent, SoundEvent> DOMAIN_DESTRUCTION = ritual("domain_destruction");
    public static final DeferredHolder<SoundEvent, SoundEvent> DOMAIN_ETERNITY = ritual("domain_eternity");
    public static final DeferredHolder<SoundEvent, SoundEvent> NO_OXYGEN = ritual("no_oxygen");
    public static final DeferredHolder<SoundEvent, SoundEvent> SUMMONING_MUSIC = ritual("summoning_music");
    public static final DeferredHolder<SoundEvent, SoundEvent> ICEBURST_GAS_REFILL =
            SOUND_EVENTS.register("iceburst_gas_refill", () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "iceburst_gas_refill")));

    private static DeferredHolder<SoundEvent, SoundEvent> ritual(String name) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, name)));
    }

    public static final DeferredHolder<SoundEvent, SoundEvent> DRAGON_THEME =
            SOUND_EVENTS.register("sigmadragontheme", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> DRAGON_MUSIC =
            SOUND_EVENTS.register("sigmadragonmusic", SoundEvent::createVariableRangeEvent);

    private ModSounds() {
    }
}
