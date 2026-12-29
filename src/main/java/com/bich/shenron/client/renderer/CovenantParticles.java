package com.bich.shenron.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import java.util.*;

/** Scene-local socket emitters. A slot can be sampled by several frames in one tick. */
final class CovenantParticles {
    private record Recipe(String texture, boolean additive, int count, int lifetime, float radius,
                          float size, float speed, float gravity, boolean looping) {}
    private record Slot(UUID owner, Enum<?> effect, int index) {}
    private static final Map<Slot, Long> USED = new HashMap<>();
    private static ClientLevel world;

    enum Summon {
        ENGRAVING,
        RUNES,
        VEINS,
        CROWN,
        CLOUD,
        PORTAL,
        RIM,
        REFRACTION,
        CRACK,
        SHOCK,
        FLARE,
        STREAM,
        LIGHTNING,
        WAKE,
        MIST("cloud", false, 10, 42, 2.8F, 1.15F, 1.5F, -.018F, true),
        INTAKE("mote", true, 12, 17, 2.6F, .095F, -2.7F, 0, true),
        STONES("crystal", false, 15, 58, 8.2F, .20F, 1.05F, -.16F, true),
        SHARDS("crystal", false, 14, 22, .22F, .26F, 3.15F, .65F, false),
        DUST("cloud", false, 13, 27, .20F, .77F, 3.2F, -.08F, false),
        SPARKS("mote", true, 12, 23, .14F, .16F, 4.7F, .18F, false),
        EYE,
        EJECTA("plasma", true, 11, 17, .78F, .74F, 5.7F, .32F, false);

        final Recipe recipe;
        Summon() { recipe = null; }
        Summon(String texture, boolean additive, int count, int ttl, float radius, float size,
               float speed, float gravity, boolean loop) {
            recipe = new Recipe(texture, additive, count, ttl, radius, size, speed, gravity, loop);
        }
    }

    enum Departure {
        SEAL,
        SCRIPT,
        FRACTURE,
        CLOUD,
        PORTAL,
        RIM,
        REFRACTION,
        SHOCK,
        CORE,
        FLOW,
        LIGHTNING,
        RIBBON,
        COLUMN,
        WHITE_CORE,
        WAKE,
        MIST("cloud", false, 12, 44, 2.6F, 1.22F, 1.3F, -.043F, true),
        INTAKE("soul", true, 16, 24, 3.45F, .13F, -2.75F, 0, true),
        ASH("soul", true, 12, 25, .56F, .15F, 1.8F, -.28F, true),
        SHARDS("shard", false, 15, 30, .43F, .33F, 4.3F, .33F, false),
        ASCENT("shard", true, 14, 35, .72F, .25F, 5.6F, -.27F, false),
        DUST("cloud", false, 15, 32, 1.2F, .84F, 3.7F, -.07F, false),
        SPARKS("soul", true, 15, 23, .36F, .18F, 4.4F, .16F, false);

        final Recipe recipe;
        Departure() { recipe = null; }
        Departure(String texture, boolean additive, int count, int ttl, float radius, float size,
               float speed, float gravity, boolean loop) {
            recipe = new Recipe(texture, additive, count, ttl, radius, size, speed, gravity, loop);
        }
    }

    static void place(ClientLevel level, UUID id, Enum<?> effect, int slot, Vec3 at, Quaternionf rotation,
                      float x, float y, float z, float alpha, double time, int hold) {
        if (level == null || alpha <= .008 || !CinematicRenderPipeline.mainView()) return;
        if (world != level) clear(level);
        var key = new Slot(id, effect, slot);
        long now = level.getGameTime();
        boolean summon = effect instanceof Summon;
        String folder = summon ? "vfx/cinematic/summon/" : "vfx/cinematic/death/";
        if (effect == Summon.WAKE || effect == Departure.WAKE) {
            NativeSprites.trail(level, key, at, 6, .46, folder + (summon ? "stream" : "ribbon"));
            USED.put(key, now + 6);
            return;
        }
        var r = summon ? ((Summon)effect).recipe : ((Departure)effect).recipe;
        long previous = USED.getOrDefault(key, Long.MIN_VALUE);
        if (r == null || previous >= now || USED.size() >= 192 && previous == Long.MIN_VALUE) return;
        USED.put(key, now + hold);
        int n = r.count;
        if (r.looping) {
            long phase = now + Math.floorMod(slot, r.lifetime);
            n = (int)(phase * n / r.lifetime - (phase - 1) * n / r.lifetime);
        }
        if (n <= 0) return;
        if (CinematicMaterials.reduced()) n = (n + 1) / 2;
        boolean dust = effect == Summon.DUST || effect == Departure.DUST;
        boolean cone = dust || effect == Summon.EJECTA || effect == Departure.ASCENT;
        int desired = n;
        NativeSprites.queue(level, key, () -> {
            int count = ShenronVisualBudget.reserveParticles(level, desired, false);
            NativeSprites.emit(level, key, id.getMostSignificantBits() ^ id.getLeastSignificantBits()
                            ^ now ^ ((long) effect.ordinal() << 32) ^ slot,
                    false, at, null, folder + r.texture, cone ? "CONE" : "SPHERE", count,
                    r.lifetime, r.radius * x, r.size * x, r.speed * y, r.gravity,
                    ((int)(208 * Math.min(1, alpha)) << 24) | 0xffffff, 0x0032105e, dust ? 82 : 38,
                    .16, !r.additive, false, -1, true);
        });
    }

    static void stop(ClientLevel level, UUID id) {
        if (level != world) return;
        USED.keySet().removeIf(slot -> {
            if (!slot.owner.equals(id)) return false;
            NativeSprites.stop(slot);
            return true;
        });
    }

    static void tick(ClientLevel level) {
        if (level != world) clear(level);
        if (level != null) USED.values().removeIf(t -> level.getGameTime() - t > 64);
    }

    static void clear(ClientLevel next) {
        USED.keySet().forEach(NativeSprites::stop);
        USED.clear();
        world = next;
    }
}
