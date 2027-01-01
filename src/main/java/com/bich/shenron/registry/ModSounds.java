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

    private static final java.util.Map<String, DeferredHolder<SoundEvent, SoundEvent>> CINEMATIC = new java.util.HashMap<>();

    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_RITUAL_BEGIN = gateway("ritual_begin", 64);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_SEPARATION = gateway("separation", 64);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_PILLAR_ABYSSAL = gateway("pillar_abyssal", 88);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_PILLAR_DESTRUCTION = gateway("pillar_destruction", 96);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_PILLAR_ETERNITY = gateway("pillar_eternity", 88);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_SINGULARITY = gateway("singularity", 132);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_SKY_STRIKE = gateway("sky_strike", 125);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_REALITY_TEAR = gateway("reality_tear", 86);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_STABILIZE = gateway("stabilize", 72);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_AMBIENT_LOOP = gateway("ambient_loop", 55);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_ARC = gateway("arc", 44);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_THUNDER = gateway("thunder", 108);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_CROSS = gateway("cross", 30);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_COLLAPSE = gateway("collapse", 78);
    public static final DeferredHolder<SoundEvent, SoundEvent> GATEWAY_FAIL = gateway("fail", 80);

    private static DeferredHolder<SoundEvent, SoundEvent> gateway(String name, float range) {
        return registerCue("gateway." + name, range);
    }

    private static DeferredHolder<SoundEvent, SoundEvent> registerCue(String path, float range) {
        var event = SOUND_EVENTS.register(path, () -> SoundEvent.createFixedRangeEvent(
                ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path), range));
        CINEMATIC.put(path, event);
        return event;
    }

    public static SoundEvent cinematic(String name) {
        var entry = CINEMATIC.get(name);
        if (entry == null) throw new IllegalArgumentException("Unknown cinematic cue " + name);
        return entry.get();
    }

    public static SoundEvent phaseCue(String cue) { return cinematic("phase." + cue); }

    static {
        for (String cue : java.util.List.of(
                "silver.seal", "silver.splinter", "silver.inhale", "silver.plate",
                "silver.ascend", "silver.roar", "silver.tail", "silver.bed",
                "abyss.pulse", "abyss.corrosion", "abyss.tear", "abyss.absorb",
                "abyss.hush", "abyss.implosion", "abyss.roar", "abyss.bed",
                "invocation.chant", "invocation.crush", "invocation.rupture", "invocation.chain",
                "invocation.arrival", "invocation.step", "invocation.transfer", "invocation.shut",
                "invocation.bed", "rebirth.farewell", "rebirth.reconstruct", "rebirth.crown",
                "rebirth.ascend", "rebirth.roar", "rebirth.bed", "rage.shatter",
                "rage.scream", "rage.heartbeat", "rage.arc", "rage.overload",
                "rage.handoff", "rage.bed"))
            registerCue("phase." + cue, 96);
        for (String cue : java.util.List.of("wind", "rupture", "whisper", "charge", "pulse", "rain",
                "vent", "thunder", "hiss", "other_side", "heart", "glass", "weight", "split", "wind_bed", "rain_bed"))
            registerCue("fracture_" + cue, 128);
        registerCue("cinematic.covenant_fracture", 96);
        registerCue("cinematic.covenant_iron", 96);
        registerCue("cinematic.silver_bloom", 96);
        registerCue("cinematic.abyss_compression", 96);
        registerCue("cinematic.invocation_exhale", 96);
        registerCue("cinematic.sovereign_lock", 96);
        registerCue("cinematic.sovereign_release", 96);
        registerCue("cinematic.rage_overload", 96);
        registerCue("cinematic.death_glass", 96);
        registerCue("cinematic.death_departure", 96);
        registerCue("cinematic.ritual_pressure", 96);
        registerCue("cinematic.rage_bed", 96);
        registerCue("gateway.abyssal_loop", 128);
        registerCue("gateway.bass", 128);
        registerCue("gateway.breath", 128);
        registerCue("gateway.contact_dirt", 128);
        registerCue("gateway.contact_ice", 128);
        registerCue("gateway.contact_metal", 128);
        registerCue("gateway.contact_sand", 128);
        registerCue("gateway.contact_stone", 128);
        registerCue("gateway.contact_water", 128);
        registerCue("gateway.contact_wood", 128);
        registerCue("gateway.crack", 128);
        registerCue("gateway.debris", 128);
        registerCue("gateway.destruction_loop", 128);
        registerCue("gateway.dimensional_lightning", 128);
        registerCue("gateway.divine_strike", 128);
        registerCue("gateway.echo", 128);
        registerCue("gateway.eternity_loop", 128);
        registerCue("gateway.gravity", 128);
        registerCue("gateway.ground_arc", 128);
        registerCue("gateway.lightning_heavy", 128);
        registerCue("gateway.lightning_medium", 128);
        registerCue("gateway.lightning_small", 128);
        registerCue("gateway.orb_launch", 128);
        registerCue("gateway.pad_impact", 128);
        registerCue("gateway.pulse", 128);
        registerCue("gateway.return", 128);
        registerCue("gateway.rim_arc", 128);
        registerCue("gateway.runes", 128);
        registerCue("gateway.shockwave", 128);
        registerCue("gateway.snap", 128);
        registerCue("gateway.spark", 128);
        registerCue("gateway.static", 128);
        registerCue("gateway.suction", 128);
        registerCue("gateway.thunder_far", 128);
        registerCue("gateway.thunder_near", 128);
        registerCue("gateway.thunder_rolling", 128);
        registerCue("gateway.unfold", 128);
        registerCue("gateway.vacuum", 128);
        registerCue("gateway.wind", 128);
        registerCue("relic.abyssal.absorption", 80);
        registerCue("relic.abyssal.breath", 80);
        registerCue("relic.abyssal.extract", 80);
        registerCue("relic.abyssal.heart", 80);
        registerCue("relic.abyssal.heartbeat", 80);
        registerCue("relic.abyssal.sculk", 80);
        registerCue("relic.abyssal.seal", 80);
        registerCue("relic.abyssal.soul", 80);
        registerCue("relic.abyssal.trail", 80);
        registerCue("relic.abyssal.wave", 80);
        registerCue("relic.abyssal.whisper", 80);
        registerCue("relic.awakened", 80);
        registerCue("relic.awakening_charge", 80);
        registerCue("relic.awakening_emerge", 80);
        registerCue("relic.awakening_rebirth", 80);
        registerCue("relic.awakening_roar", 80);
        registerCue("relic.awakening_sonic_boom", 80);
        registerCue("relic.awakening_sonic_charge", 80);
        registerCue("relic.awakening_spawn", 80);
        registerCue("relic.channel_beam", 80);
        registerCue("relic.channel_cancel", 80);
        for (String guardian : new String[]{"abyssal", "destruction", "eternity"}) {
            registerCue("guardian." + guardian + ".contact", 64);
            registerCue("guardian." + guardian + ".release", 80);
        }
        registerCue("relic.channel_loop", 80);
        registerCue("relic.channel_start", 80);
        registerCue("relic.claim", 80);
        registerCue("relic.convergence", 80);
        registerCue("relic.core_pulse", 80);
        registerCue("relic.crystal_vibrate", 80);
        registerCue("relic.destruction.absorption", 80);
        registerCue("relic.destruction.arc", 80);
        registerCue("relic.destruction.ash", 80);
        registerCue("relic.destruction.bones", 80);
        registerCue("relic.destruction.explosion", 80);
        registerCue("relic.destruction.extract", 80);
        registerCue("relic.destruction.flame", 80);
        registerCue("relic.destruction.growl", 80);
        registerCue("relic.destruction.lava", 80);
        registerCue("relic.destruction.merge", 80);
        registerCue("relic.destruction.seal", 80);
        registerCue("relic.destruction.trail", 80);
        registerCue("relic.energy_flow", 80);
        registerCue("relic.equip", 80);
        registerCue("relic.eternity.absorption", 80);
        registerCue("relic.eternity.chime", 80);
        registerCue("relic.eternity.distortion", 80);
        registerCue("relic.eternity.dust", 80);
        registerCue("relic.eternity.echo", 80);
        registerCue("relic.eternity.extract", 80);
        registerCue("relic.eternity.glass", 80);
        registerCue("relic.eternity.pulse", 80);
        registerCue("relic.eternity.resume", 80);
        registerCue("relic.eternity.rift_close", 80);
        registerCue("relic.eternity.rift_open", 80);
        registerCue("relic.eternity.seal", 80);
        registerCue("relic.eternity.slow", 80);
        registerCue("relic.eternity.trail", 80);
        registerCue("relic.fragment_rotate", 80);
        registerCue("relic.materialize", 80);
        registerCue("relic.overload", 80);
        registerCue("relic.power_down", 80);
        registerCue("relic.shell_close", 80);
        registerCue("relic.shell_open", 80);
        registerCue("relic.socket_lock", 80);
        registerCue("relic.socket_unlock", 80);
        registerCue("relic.soul_binding", 80);
        registerCue("relic.suction", 80);
        registerCue("relic.unequip", 80);
        registerCue("unknown_realm.call", 80);
        registerCue("unknown_realm.islands", 80);
        registerCue("unknown_realm.roar", 80);
        registerCue("unknown_realm.void_echo", 80);
        registerCue("unknown_realm.whisper", 80);
        registerCue("unknown_realm.wind", 80);
    }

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
