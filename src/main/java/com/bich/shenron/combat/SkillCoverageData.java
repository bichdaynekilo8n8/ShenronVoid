package com.bich.shenron.combat;

import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/** Entity-owned NBT, bound to the body's UUID; copied summon data cannot claim its owner's casts. */
public final class SkillCoverageData {
    public static final String TAG = "ShenronSkillCoverage";
    private SkillCoverageData() { }
    public static CompoundTag save(SkillCoverage coverage, UUID owner) {
        CompoundTag tag = new CompoundTag(); tag.putUUID("Owner", owner);
        tag.putString("Previous",coverage.previous());tag.putInt("Streak",coverage.streak());
        tag.putInt("LongestStreak",coverage.longestStreak());
        tag.putLong("Decisions",coverage.decisions());
        for (String skill : coverage.skills()) {
            CompoundTag state = new CompoundTag();
            state.putInt("Uses", coverage.uses(skill)); state.putInt("Misses", coverage.misses(skill));
            var s=coverage.state(skill);
            state.putLong("LastCommittedAt",s.lastCommittedAt);
            state.putLong("LastCommittedDecision",s.lastCommittedDecision);
            state.putInt("Eligible",s.eligible);state.putInt("Offered",s.offered);state.putInt("Attempted",s.attempted);
            state.putInt("Completed",s.completed);state.putInt("Interrupted",s.interrupted);state.putInt("Failed",s.failed);
            state.putInt("Started",s.started);state.putBoolean("Active",s.active);state.putBoolean("Released",s.released);
            state.putInt("Hits",s.hits);state.putInt("Retry",s.retry);state.putInt("Failures",s.failures);state.putString("Blocked",s.blocked);
            tag.put(skill, state);
        }
        return tag;
    }
    public static SkillCoverage load(CompoundTag tag, UUID owner) {
        SkillCoverage coverage = new SkillCoverage();
        if (!tag.hasUUID("Owner") || !owner.equals(tag.getUUID("Owner"))) return coverage;
        coverage.restoreHistory(tag.getString("Previous"),tag.getInt("Streak"));
        coverage.restoreLongestStreak(tag.getInt("LongestStreak"));
        coverage.restoreDecisions(tag.getLong("Decisions"));
        for (String skill : tag.getAllKeys()) {
            if (!tag.contains(skill,10)) continue;
            CompoundTag state = tag.getCompound(skill);
            coverage.restore(skill, state.getInt("Uses"), state.getInt("Misses"));
            var s=coverage.state(skill);
            s.lastCommittedAt=state.contains("LastCommittedAt")?state.getLong("LastCommittedAt"):-1;
            s.lastCommittedDecision=Math.max(0,Math.min(coverage.decisions(),state.getLong("LastCommittedDecision")));
            s.eligible=Math.max(0,state.getInt("Eligible"));s.offered=Math.max(0,state.getInt("Offered"));
            s.attempted=Math.max(0,state.getInt("Attempted"));s.completed=Math.max(0,state.getInt("Completed"));
            s.started=state.contains("Started")?Math.max(s.uses,state.getInt("Started")):s.uses;
            s.completed=Math.min(s.uses,s.completed);
            s.active=state.getBoolean("Active");s.released=state.getBoolean("Released");
            s.interrupted=Math.max(0,state.getInt("Interrupted"));s.failed=Math.max(0,state.getInt("Failed"));
            s.hits=Math.max(0,state.getInt("Hits"));s.retry=Math.max(0,Math.min(16,state.getInt("Retry")));
            s.failures=Math.max(0,Math.min(4,state.getInt("Failures")));s.blocked=state.getString("Blocked");
        }
        return coverage;
    }
}
