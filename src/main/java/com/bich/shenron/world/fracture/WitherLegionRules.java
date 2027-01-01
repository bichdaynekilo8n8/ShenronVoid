package com.bich.shenron.world.fracture;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.Locale;

final class WitherLegionRules {
    enum Role {
        ZOMBIE(false, false, 3, 4, 6),
        SKELETON(false, true, 2, 4, 5),
        WITHER_SKELETON(false, false, 2, 4, 6),
        POSSESSED_ZOMBIE(true, false, 1, 2, 3),
        POSSESSED_SKELETON(true, true, 1, 2, 3),
        POSSESSED_WITHER_SKELETON(true, false, 1, 2, 3),
        POSSESSED_PHANTOM(true, false, 0, 2, 4);

        final boolean possessed, ranged;
        private final int[] counts;

        Role(boolean possessed, boolean ranged, int... counts) {
            this.possessed = possessed;
            this.ranged = ranged;
            this.counts = counts;
        }

        boolean aerial() { return this == POSSESSED_PHANTOM; }
        boolean flanker() { return this == WITHER_SKELETON || this == POSSESSED_WITHER_SKELETON; }
        EntityType<? extends Mob> type() {
            return switch (this) {
                case ZOMBIE, POSSESSED_ZOMBIE -> EntityType.ZOMBIE;
                case SKELETON, POSSESSED_SKELETON -> EntityType.SKELETON;
                case WITHER_SKELETON, POSSESSED_WITHER_SKELETON -> EntityType.WITHER_SKELETON;
                case POSSESSED_PHANTOM -> EntityType.PHANTOM;
            };
        }
        int defaults(int phase) { return counts[Math.clamp(phase, 1, 3) - 1]; }
    }

    static final Role[] ROLES = Role.values();
    static final int MAX_SERVANTS = 36;
    private static final RoleConfig[][] ROLES_BY_PHASE = new RoleConfig[3][ROLES.length];
    private static ModConfigSpec.IntValue refill, life, batch, reinforcements;
    private static ModConfigSpec.DoubleValue direct, ranged, servant, reaper;
    private static java.util.function.BooleanSupplier configLoaded = () -> false;

    private record RoleConfig(ModConfigSpec.IntValue count, ModConfigSpec.DoubleValue health,
                              ModConfigSpec.DoubleValue damage, ModConfigSpec.DoubleValue speed) {}

    static void define(ModConfigSpec.Builder builder) {
        builder.push("witherLegion").comment("Limits are per boss and replace the old summonCap.");
        refill = builder.defineInRange("reinforcementTicks", 300, 100, 1800);
        reinforcements = builder.defineInRange("reinforcementsPerPhase", 3, 0, 8);
        life = builder.defineInRange("servantLifetimeTicks", 3000, 600, 12000);
        batch = builder.defineInRange("batchLimit", 5, 2, 5);
        direct = builder.defineInRange("directLifeSteal", .18, 0, .20);
        ranged = builder.defineInRange("rangedLifeSteal", .12, 0, .15);
        servant = builder.defineInRange("servantLifeSteal", .04, 0, .05);
        reaper = builder.defineInRange("reaperHealPerServant", .008, 0, .01);
        for (int phase = 1; phase <= 3; phase++) {
            builder.push("phase" + phase);
            for (Role role : ROLES) {
                builder.push(role.name().toLowerCase(Locale.ROOT));
                ROLES_BY_PHASE[phase - 1][role.ordinal()] = new RoleConfig(
                        builder.defineInRange("count", role.defaults(phase), 0, 8),
                        builder.defineInRange("healthMultiplier", healthDefault(role, phase), .5, 1.6),
                        builder.defineInRange("damageMultiplier", damageDefault(role, phase), .1, .85),
                        builder.defineInRange("speedMultiplier", speedDefault(role), .5, 1.18));
                builder.pop();
            }
            builder.pop();
        }
        builder.pop();
    }

    static void bind(ModConfigSpec spec) { configLoaded = spec::isLoaded; }

    static int quota(Role role, int phase) {
        return loaded() ? config(role, phase).count.get() : role.defaults(phase);
    }

    static int missing(int phase, int[] alive) {
        int present = 0;
        int vacancies = 0;
        for (Role role : ROLES) {
            present += alive[role.ordinal()];
            vacancies += Math.max(0, quota(role, phase) - alive[role.ordinal()]);
        }
        return Math.min(vacancies, Math.max(0, cap(phase) - present));
    }

    static int cap(int phase) {
        int count = 0;
        for (Role role : ROLES) count += quota(role, phase);
        return Math.min(MAX_SERVANTS, count);
    }

    static int batchSize(int phase, boolean busy, int remaining) {
        int preferred = phase == 1 ? 3 : phase == 2 ? 4 : 5;
        int ceiling = loaded() ? batch.get() : 5;
        return Math.min(remaining, Math.min(ceiling, busy ? Math.max(2, preferred - 1) : preferred));
    }

    static int reinforcement() { return loaded() ? refill.get() : 300; }
    static int waveLimit() { return 1 + (loaded() ? reinforcements.get() : 3); }
    static int lifetime() { return loaded() ? life.get() : 3000; }
    static double leech(boolean isServant, boolean isRanged) {
        return isServant ? (loaded() ? servant.get() : .04) : isRanged
                ? (loaded() ? ranged.get() : .12) : (loaded() ? direct.get() : .18);
    }
    static float reaperHeal(float max, int consumed) {
        return (float)(max * Math.clamp(consumed, 0, 4) * (loaded() ? reaper.get() : .008));
    }

    static double health(Role role, int phase) {
        return loaded() ? config(role, phase).health.get() : healthDefault(role, phase);
    }
    static double damage(Role role, int phase) {
        return loaded() ? config(role, phase).damage.get() : damageDefault(role, phase);
    }
    static double speed(Role role, int phase) {
        return loaded() ? config(role, phase).speed.get() : speedDefault(role);
    }
    private static double healthDefault(Role role, int phase) { return role.possessed ? 1.25 + .075 * (phase - 1) : .90 + .05 * (phase - 1); }
    private static double damageDefault(Role role, int phase) { return (role.possessed ? .72 : .60) - .065 * (phase - 1); }
    private static double speedDefault(Role role) { return role.flanker() || role.aerial() ? 1.1 : 1; }
    private static boolean loaded() { return configLoaded.getAsBoolean(); }
    private static RoleConfig config(Role role, int phase) { return ROLES_BY_PHASE[phase - 1][role.ordinal()]; }

    /** Sliding window in server ticks. All eligible damage sources share this budget. */
    static final class HealingBudget {
        private final float[] used = new float[20];
        private final long[] ticks = new long[20];

        float use(long now, float max, float wanted) {
            if (!(wanted > 0) || !Float.isFinite(wanted)) return 0;
            int slot = Math.floorMod(now, used.length);
            float recent = 0;
            for (int i = 0; i < used.length; i++) {
                long age = now - ticks[i];
                if (age >= 0 && age < used.length) recent += used[i];
            }
            float gain = Math.min(wanted, Math.max(0, .005F * max - recent));
            if (ticks[slot] != now) { ticks[slot] = now; used[slot] = 0; }
            used[slot] += gain;
            return gain;
        }

        void save(net.minecraft.nbt.CompoundTag tag) {
            tag.putLongArray("LeechTicks", ticks);
            int[] amounts = new int[used.length];
            for (int i = 0; i < used.length; i++) amounts[i] = Float.floatToIntBits(used[i]);
            tag.putIntArray("LeechAmounts", amounts);
        }

        void load(net.minecraft.nbt.CompoundTag tag) {
            long[] savedTicks = tag.getLongArray("LeechTicks");
            int[] savedAmounts = tag.getIntArray("LeechAmounts");
            if (savedTicks.length != ticks.length || savedAmounts.length != used.length) return;
            for (int i = 0; i < used.length; i++) {
                float value = Float.intBitsToFloat(savedAmounts[i]);
                used[i] = Float.isFinite(value) ? Math.max(0, value) : 0;
                ticks[i] = savedTicks[i];
            }
        }
    }

    private WitherLegionRules() {}
}
