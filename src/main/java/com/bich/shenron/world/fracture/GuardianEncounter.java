package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;

final class GuardianEncounter {
    static final int AWAKENING_TICKS = GuardianAwakening.DURATION;
    private static final ResourceLocation LEGACY_HEALTH = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "awakened_guardian_health");

    static final ResourceLocation ATTRIBUTES = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "guardian_balance");

    final UUID id;
    final long started;
    final Vec3 origin;
    Vec3 relicOrigin;
    BlockPos lastPosition;
    boolean ready;
    int participants = 1;
    int combatPhase = 1;
    boolean witherArmor, witherTransition;
    GuardianCombat combat;
    // Deadlines use world game time. Never serialize a running animation or an entity reference.
    final long[] abyssalUntil = new long[AbyssalCombat.STATE_COUNT];
    final AbyssalOutcome.Controls abyssalControls = new AbyssalOutcome.Controls();
    long recoverAt;
    boolean abyssalHeartUsed;
    long missingSince = -1;
    ServerBossEvent bar;
    final Set<UUID> viewers = new HashSet<>();
    private WeakReference<LivingEntity> tracked = new WeakReference<>(null);

    GuardianEncounter(UUID id, long started, Vec3 origin, BlockPos lastPosition) {
        this.id = id;
        this.started = started;
        this.origin = origin;
        this.lastPosition = lastPosition;
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putUUID("Entity", id);
        tag.putLong("Started", started);
        GuardianScenes.writePoint(tag, "Origin", origin);
        if (relicOrigin != null) GuardianScenes.writePoint(tag, "RelicOrigin", relicOrigin);
        tag.putLong("Pos", lastPosition.asLong());
        tag.putBoolean("Ready", ready);
        tag.putInt("Participants", participants);
        tag.putInt("CombatPhase", combatPhase);
        if (witherArmor) tag.putBoolean("WitherArmor", true);
        if (witherTransition) tag.putBoolean("WitherTransition", true);
        abyssalControls.save(tag);
        if (abyssalHeartUsed) tag.putBoolean("AbyssalHeartUsed", true);
        if (recoverAt > 0) {
            tag.putLong("AbyssalRecovery", recoverAt);
            tag.putLongArray("AbyssalCooldowns", abyssalUntil.clone());
        }
        return tag;
    }

    static GuardianEncounter load(CompoundTag tag) {
        if (!tag.hasUUID("Entity")) return null;
        var encounter = new GuardianEncounter(tag.getUUID("Entity"), tag.getLong("Started"),
                GuardianScenes.readPoint(tag, "Origin"), BlockPos.of(tag.getLong("Pos")));
        encounter.ready = tag.getBoolean("Ready");
        encounter.participants = Math.max(1, tag.getInt("Participants"));
        if (tag.contains("RelicOrigin")) encounter.relicOrigin = GuardianScenes.readPoint(tag, "RelicOrigin");
        encounter.combatPhase = Math.clamp(tag.getInt("CombatPhase"), 1, 3);
        encounter.witherArmor = tag.getBoolean("WitherArmor");
        encounter.witherTransition = tag.getBoolean("WitherTransition");
        encounter.abyssalControls.load(tag);
        encounter.abyssalHeartUsed = tag.getBoolean("AbyssalHeartUsed");
        encounter.recoverAt = tag.getLong("AbyssalRecovery");
        long[] saved = tag.getLongArray("AbyssalCooldowns");
        for (int i = 0; i < Math.min(saved.length, encounter.abyssalUntil.length); i++) {
            int slot = AbyssalCombat.logical(i);
            encounter.abyssalUntil[slot] = Math.max(encounter.abyssalUntil[slot], saved[i]);
        }
        return encounter;
    }

    void empower(LivingEntity boss, RelicEnergy energy, boolean heal) {
        var tuning = GuardianCombatConfig.stats(energy);
        float fraction = boss.getHealth() / boss.getMaxHealth();
        for (var type : GuardianCombatConfig.ATTRIBUTES) {
            var attribute = boss.getAttribute(type);
            if (attribute == null) continue;
            double value = tuning.value(type, participants);
            if (attribute.hasModifier(ATTRIBUTES) && attribute.getValue() == value) continue;
            attribute.removeModifier(LEGACY_HEALTH);
            attribute.removeModifier(ATTRIBUTES);
            attribute.addOrReplacePermanentModifier(new AttributeModifier(ATTRIBUTES,
                    value - attribute.getValue(), AttributeModifier.Operation.ADD_VALUE));
        }
        if (boss.isAlive()) boss.setHealth(heal ? boss.getMaxHealth() : fraction * boss.getMaxHealth());
    }

    static void restoreHealth(LivingEntity boss) {
        for (var type : GuardianCombatConfig.ATTRIBUTES) {
            var attribute = boss.getAttribute(type);
            if (attribute == null) continue;
            attribute.removeModifier(LEGACY_HEALTH);
            attribute.removeModifier(ATTRIBUTES);
        }
        if (boss.getHealth() > boss.getMaxHealth()) boss.setHealth(boss.getMaxHealth());
    }

    private long capTick = Long.MIN_VALUE;
    private final java.util.Map<Object, Float> damageThisTick = new java.util.HashMap<>();

    float cap(long now, Object attacker, float health, float limit, float damage) {
        if (now != capTick) {
            capTick = now;
            damageThisTick.clear();
        }
        // Several parts of a dragon, or overlapping effects of one attack, share the same budget.
        float used = damageThisTick.getOrDefault(attacker, 0f);
        float accepted = Math.min(damage, Math.max(0, limit - used));
        damageThisTick.put(attacker, used + Math.min(health, accepted));
        return accepted;
    }

    static Component title(RelicEnergy energy) {
        return Component.translatable("guardian.shenronvoid." + energy.key());
    }

    static BossEvent.BossBarColor color(RelicEnergy energy) {
        return switch (energy) {
            case ABYSSAL -> BossEvent.BossBarColor.BLUE;
            case DESTRUCTION -> BossEvent.BossBarColor.RED;
            case ETERNITY -> BossEvent.BossBarColor.PURPLE;
        };
    }

    void clearBar() {
        if (bar != null) bar.removeAllPlayers();
    }

    void track(LivingEntity boss) {
        if (tracked.get() != boss) tracked = new WeakReference<>(boss);
    }

    LivingEntity find(ServerLevel level) {
        var boss = tracked.get();
        if (boss != null && !boss.isRemoved() && boss.level() == level) return boss;
        if (level.getEntity(id) instanceof LivingEntity loaded) {
            track(loaded);
            return loaded;
        }
        return null;
    }
}
