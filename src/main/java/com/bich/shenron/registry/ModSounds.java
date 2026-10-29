package com.bich.shenron.registry;

import com.bich.shenron.ShenronMod;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {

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

    private ModSounds() {
    }
}