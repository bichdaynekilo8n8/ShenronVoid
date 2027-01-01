package com.bich.shenron.world.fracture;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;

/** Percentages apply to the current amount, after the guardian's own skill tuning. */
final class DomainConfig {
    private static final EnumMap<RelicEnergy, DomainConfig> RULES = new EnumMap<>(RelicEnergy.class);
    static ModConfigSpec.IntValue writes, sectionCells, columns, emptyGrace, parties, joinRange, particles;
    final ModConfigSpec.IntValue radius, height, duration, collapse, interval;
    final ModConfigSpec.DoubleValue damage, defense, speed, energy;
    final ModConfigSpec.DoubleValue slow, healing, outgoing, fire, jump, ranged;
    final ModConfigSpec.DoubleValue towerRadius;

    static void define(ModConfigSpec.Builder b) {
        b.push("sovereignDomain");
        writes = b.defineInRange("blockBudgetPerTick", 1300, 128, 4096);
        sectionCells = b.defineInRange("sectionCellBudgetPerTick", 24576, 1024, 65536);
        columns = b.defineInRange("planningColumnsPerTick", 1024, 128, 4096);
        particles = b.defineInRange("warningSamples", 16, 8, 32);
        emptyGrace = b.defineInRange("offlineGraceTicks", 2400, 200, 24000);
        parties = b.defineInRange("encounterLimit", 8, 1, 32);
        joinRange = b.defineInRange("partyRadius", 32, 4, 96);
        for (var type : RelicEnergy.LIST) RULES.put(type, new DomainConfig(b, type));
        b.pop();
    }

    private DomainConfig(ModConfigSpec.Builder b, RelicEnergy type) {
        b.push(type.key());
        boolean ruin = type == RelicEnergy.DESTRUCTION, end = type == RelicEnergy.ETERNITY;
        radius = b.defineInRange("arenaRadius", end ? com.bich.shenron.reborn.world.EternityArenaLayout.DEFAULT_RADIUS : ruin ? 80 : 64, end ? 64 : 40, 112);
        towerRadius = end ? b.defineInRange("towerRadius", com.bich.shenron.reborn.world.EternityArenaLayout.DEFAULT_TOWER_RADIUS, 32.0, 72.0) : null;
        height = end ? null : b.defineInRange("arenaHeight", ruin ? 96 : 48, 36, 144);
        duration = b.defineInRange("formationTicks", end ? 360 : ruin ? 280 : 240, 100, 1200);
        collapse = b.defineInRange("collapseTicks", end ? 120 : 240, end ? 60 : 220, 600);
        interval = b.defineInRange("ruleIntervalTicks", end ? 108 : ruin ? 100 : 86, 50, 600);
        damage = percent(b, "bossDamageBonus", ruin ? 15 : 10);
        defense = percent(b, "bossDamageReduction", ruin ? 5 : 10);
        speed = end ? null : percent(b, "bossSpeedBonus", 5);
        energy = end ? percent(b, "bossEnergyBonus", 5) : null;
        slow = ruin ? null : percent(b, "playerSpeedReduction", 5);
        healing = end ? null : percent(b, "playerHealingReduction", 10);
        outgoing = ruin ? percent(b, "playerDamageReduction", 5) : null;
        fire = ruin ? percent(b, "playerFireVulnerability", 5) : null;
        jump = end ? percent(b, "playerJumpReduction", 10) : null;
        ranged = end ? percent(b, "playerRangedReduction", 5) : null;
        b.pop();
    }

    private static ModConfigSpec.DoubleValue percent(ModConfigSpec.Builder b, String key, double value) {
        return b.defineInRange(key + "Percent", value, 0.0, 80.0);
    }

    static DomainConfig of(RelicEnergy type) { return RULES.get(type); }

    static double fraction(ModConfigSpec.DoubleValue option) {
        return option == null ? 0.0 : option.get() * .01;
    }
}
