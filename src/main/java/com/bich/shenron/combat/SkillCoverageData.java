package com.bich.shenron.combat;

import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/** Entity-owned NBT, bound to the body's UUID; copied summon data cannot claim its owner's casts. */
public final class SkillCoverageData {
    public static final String TAG = "ShenronSkillCoverage";
    private SkillCoverageData() { }
    public static CompoundTag save(SkillCoverage coverage, UUID owner) {
        CompoundTag tag = new CompoundTag(); tag.putUUID("Owner", owner);
        for (String skill : coverage.skills()) {
            CompoundTag state = new CompoundTag();
            state.putInt("Uses", coverage.uses(skill)); state.putInt("Misses", coverage.misses(skill));
            tag.put(skill, state);
        }
        return tag;
    }
    public static SkillCoverage load(CompoundTag tag, UUID owner) {
        SkillCoverage coverage = new SkillCoverage();
        if (!tag.hasUUID("Owner") || !owner.equals(tag.getUUID("Owner"))) return coverage;
        for (String skill : tag.getAllKeys()) {
            if (skill.equals("Owner")) continue;
            CompoundTag state = tag.getCompound(skill);
            coverage.restore(skill, state.getInt("Uses"), state.getInt("Misses"));
        }
        return coverage;
    }
}
