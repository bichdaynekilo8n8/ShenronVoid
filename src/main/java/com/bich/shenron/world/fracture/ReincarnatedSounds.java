package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public final class ReincarnatedSounds {
    static final DeferredRegister<SoundEvent> EVENTS = DeferredRegister.create(Registries.SOUND_EVENT, ShenronMod.MODID);
    private static final Map<String, Supplier<SoundEvent>> SOUNDS = new HashMap<>();
    static {
        for (String name : new String[] {
            "entity.wither.laser",
            "entity.wither.possess",
            "entity.wither.shoot",
            "entity.wither.idle",
            "entity.wither.idle_weak",
            "entity.wither.hurt",
            "entity.wither.death",
            "entity.wither.spawn",
            "entity.wither.charge",
            "entity.wither.stun",
            "entity.wither.barrage",
            "entity.wither.deflect_skull",
            "entity.wither.projectile_explosion",
            "entity.wither.loop",
            "entity.wither.loop_weakened",
            "entity.possessed.idle",
            "entity.possessed.hurt",
            "entity.possessed.unpossess",
            "music.wither",
            "music.wither_finale",
            "music.wither_intro",
            "music.wither_outro"
        }) SOUNDS.put(name, EVENTS.register(name, SoundEvent::createVariableRangeEvent));
    }

    private ReincarnatedSounds() {}

    // Keep presentation randomness separate from the boss's combat RNG.
    public static float pitch() {
        var random = java.util.concurrent.ThreadLocalRandom.current();
        return 1 + (random.nextFloat() - random.nextFloat()) * .2f;
    }
    public static SoundEvent get(String name) { return SOUNDS.get(name).get(); }
    public static SoundEvent boss(String name) { return get("entity.wither." + name); }
}
