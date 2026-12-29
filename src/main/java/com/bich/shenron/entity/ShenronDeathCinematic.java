package com.bich.shenron.entity;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.particles.ParticleTypes;
import com.bich.shenron.registry.ModSounds;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Sparse, one-shot server audio cues. The synchronized actor clock owns all client geometry. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ShenronDeathCinematic {
    public static final int TREMBLE = 80, SWORD = 200, ECHOES = 300, FAREWELL = 420;
    public static final int SILENCE = 540, LAST_HEARTBEAT = 558, RELEASE = 570, DISSOLVE = 605, END = 700;
    public static final int AFTERGLOW = 28;
    public static final int RECALL_DEPART = 22, RECALL_ARRIVE = 54;
    public static final int SWORD_RELEASE = 248, SWORD_BREAK = 286;
    public static final int BATTLE_FADE = 64;
    public static final int XP_WAVES = 20, XP_INTERVAL = 5;
    public static final int EXPERIENCE = 10_000_000;

    private ShenronDeathCinematic() { }
    private static void cue(ServerLevel level, ShenronBossEntity boss, SoundEvent sound, float volume, float pitch) {
        level.playSound(null,boss.getX(),boss.getY()+1.2,boss.getZ(),sound,SoundSource.HOSTILE,volume,pitch);
    }
    public static void startCharge(ServerLevel level,ShenronBossEntity boss,int duration) {
        cue(level,boss,ModSounds.SOVEREIGN_FRACTURE.get(),.85F,.8F);
    }
    public static void tickCharge(ServerLevel level,ShenronBossEntity boss,int tick,int duration) {
        if(tick==52||tick==85) cue(level,boss,ModSounds.SOVEREIGN_FRACTURE.get(),.65F,.85F);
        if(tick==112||tick==144) cue(level,boss,ModSounds.SOVEREIGN_HEARTBEAT.get(),.6F,.8F);
        if(tick==162) cue(level,boss,ModSounds.SOVEREIGN_CHARGE.get(),.75F,1.2F);
        // Last ten ticks intentionally have no cue. Client mixing cuts any remaining tail.
    }
    public static void detonate(ServerLevel level,ShenronBossEntity boss,int duration) {
        cue(level,boss,ModSounds.SOVEREIGN_RELEASE.get(),1.25F,.85F);
    }
    public static void tick(ServerLevel level,ShenronBossEntity boss,int tick) {
        if(tick==62||tick==102||tick==245||tick==270)
            cue(level,boss,ModSounds.SOVEREIGN_FRACTURE.get(),tick<120?.65F:.35F,.8F);
        if(tick==125||tick==180||tick==240||tick==300)
            cue(level,boss,ModSounds.SOVEREIGN_HEARTBEAT.get(),.5F*(1-tick/400F),.8F);
    }

    /** Bright airborne showers accompany all fifty physical XP bursts. */
    public static void spawnRewardBurst(ServerLevel level, Vec3 origin, int wave) {
        double x = origin.x, y = origin.y, z = origin.z;
        level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                wave == 0 ? 100 : 26,
                2.0D, 1.6D, 2.0D, 0.18D);
        level.sendParticles(ParticleTypes.FIREWORK, x, y, z,
                wave == 0 ? 45 : 8,
                1.2D, 1.0D, 1.2D, 0.17D);
        // A small cloud of vanilla green/gold totem specks supplements the
        // real XP orb renderer, at much lower network and entity cost.
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y, z,
                wave == 0 ? 36 : 6,
                1.4D, 1.1D, 1.4D, 0.12D);
        if (wave % 5 == 0) {
            level.sendParticles(ParticleTypes.EXPLOSION, x, y, z,
                    4, 1.1D, 1.1D, 1.1D, 0.05D);
        }
        if (wave == 0) {
            level.sendParticles(ParticleTypes.FLASH, x, y, z,
                    2, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    public static float smooth(float tick, int from, int to) {
        float x = Math.clamp((tick - from) / (to - from), 0, 1);
        return x * x * (3 - 2 * x);
    }

    public static float storm(float tick) {
        return smooth(tick, TREMBLE, SWORD) * (1 - smooth(tick, RELEASE, DISSOLVE + 35));
    }

    public static float rift(float tick) {
        return smooth(tick, 140, SWORD + 14) * (1 - smooth(tick, END - 20, END + AFTERGLOW));
    }

    public static double rise(float tick) {
        return 7 * smooth(tick, 455, SILENCE);
    }

    public static int rewardTick(int wave) {
        return DISSOLVE + wave * XP_INTERVAL;
    }

    public static float dissolve(float tick) {
        return Math.clamp((tick - DISSOLVE) / (END - DISSOLVE), 0, 1);
    }

    public static Vec3 recallPosition(Vec3 departure, Vec3 destination, float age) {
        double travel = smooth(age, 9, RECALL_ARRIVE);
        return departure.lerp(destination, travel)
                .add(0, Math.sin(travel * Math.PI) * Math.min(14, departure.distanceTo(destination) * .18), 0);
    }

    public static float recallBodyAlpha(float age) {
        return smooth(age, RECALL_DEPART + 8, RECALL_ARRIVE + 9);
    }

    /** Keep rejected XP after the actor leaves. A later payout cannot spawn another orb. */
    static void deferExperience(ServerLevel level, UUID boss, UUID killer, Vec3 origin, int amount) {
        var data = level.getDataStorage().computeIfAbsent(DeferredExperience.FACTORY, DeferredExperience.NAME);
        if (data.pending.putIfAbsent(boss, new Claim(killer, origin, amount)) == null) data.setDirty();
    }

    @SubscribeEvent
    public static void settleExperience(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 20 != 0) return;
        var data = level.getDataStorage().get(DeferredExperience.FACTORY, DeferredExperience.NAME);
        if (data == null || data.pending.isEmpty()) return;
        var iterator = data.pending.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (level.getEntity(entry.getKey()) instanceof ShenronBossEntity boss && !boss.isRemoved()) continue;
            Claim claim = entry.getValue();
            ServerPlayer recipient = claim.killer != null
                    ? level.getServer().getPlayerList().getPlayer(claim.killer)
                    : level.players().stream().filter(p -> p.isAlive() && !p.isSpectator())
                            .filter(p -> p.distanceToSqr(claim.origin) <= 96 * 96)
                            .min(Comparator.comparingDouble(p -> p.distanceToSqr(claim.origin))).orElse(null);
            if (recipient == null || !recipient.isAlive() || recipient.isSpectator()) continue;
            recipient.giveExperiencePoints(claim.amount);
            iterator.remove();
            data.setDirty();
        }
    }

    private record Claim(UUID killer, Vec3 origin, int amount) { }

    private static final class DeferredExperience extends SavedData {
        private static final String NAME = "shenronvoid_deferred_death_experience";
        private static final Factory<DeferredExperience> FACTORY = new Factory<>(
                DeferredExperience::new, DeferredExperience::load);
        private final Map<UUID, Claim> pending = new HashMap<>();

        private static DeferredExperience load(CompoundTag tag, HolderLookup.Provider registries) {
            var data = new DeferredExperience();
            var entries = tag.getList("Claims", Tag.TAG_COMPOUND);
            for (int i = 0; i < entries.size(); i++) {
                var entry = entries.getCompound(i);
                if (entry.hasUUID("Boss") && entry.getInt("XP") > 0) {
                    var point = new Vec3(entry.getDouble("X"), entry.getDouble("Y"), entry.getDouble("Z"));
                    data.pending.put(entry.getUUID("Boss"), new Claim(entry.hasUUID("Killer") ? entry.getUUID("Killer") : null,
                            point, Math.min(EXPERIENCE, entry.getInt("XP"))));
                }
            }
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var entries = new ListTag();
            pending.forEach((boss, claim) -> {
                var entry = new CompoundTag();
                entry.putUUID("Boss", boss);
                if (claim.killer != null) entry.putUUID("Killer", claim.killer);
                entry.putDouble("X", claim.origin.x);
                entry.putDouble("Y", claim.origin.y);
                entry.putDouble("Z", claim.origin.z);
                entry.putInt("XP", claim.amount);
                entries.add(entry);
            });
            tag.put("Claims", entries);
            return tag;
        }
    }
}
