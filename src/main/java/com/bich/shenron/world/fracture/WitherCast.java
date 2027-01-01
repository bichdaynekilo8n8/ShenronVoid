package com.bich.shenron.world.fracture;

import static com.bich.shenron.world.fracture.GuardianAttack.*;

/** Server ticks, exclusive end points. Only anticipation is retimed, never projectile physics or tick damage. */
public record WitherCast(GuardianAttack skill, WitherPhaseProfile profile, long start, int windup, int cooldown) {
    static WitherCast begin(GuardianAttack skill, int phase, long now, boolean blue) {
        var profile = WitherPhaseProfile.of(phase);
        return new WitherCast(skill, profile, now, profile.windup(skill, blue), profile.cooldown(skill));
    }

    // Tick is unique per boss: a new attack cannot begin until the previous one's recovery expires.
    long id() { return start + 1; }
    long release() { return start + windup; }
    long end() { return start + duration(); }
    int commit() {
        return Math.max(0, windup - switch (skill) {
            case CHARGE, LIGHTNING -> 6;
            case SKULLS -> 4;
            case LASER, BARRAGE, POSSESSION, SKULL_CONSTELLATION, NECROTIC_COMMAND -> 3;
            case TRIPLE_DEATH_RAY, SOUL_IMPLOSION, DEATH_ZONE, SOUL_REAPER, PHANTOM_RUSH, APOCALYPSE -> 7;
            default -> 0;
        });
    }

    public int activeEnd() { return windup + skill.execution; }
    public int duration() { return skill == STAGGER ? skill.witherDuration() : activeEnd() + skill.recovery; }
    public boolean firing(double age) { return age >= windup && age < activeEnd(); }
    public int rise() { return windup / 2; }
    long readyAfter(long stoppedAt) { return stoppedAt + profile.recovery(); }

    /** Preserve authored contact frames, then play the sustain and recovery tracks at normal speed. */
    public float animation(double age) {
        return (float)(windup > 0 && age < windup ? age * skill.windup / windup : age - windup + skill.windup);
    }

    static WitherCast synced(GuardianAppearance.Combat state) {
        var skill = state.attack();
        var profile = WitherPhaseProfile.of(state.phase());
        long offset = state.impact() - state.tick();
        // Legacy states had no release timestamp except skulls and the next summon.
        int lead = state.lead() >= 0 ? state.lead()
                : state.impact() < 0 || offset <= 0 ? skill.windup : Math.clamp(offset, 1, 240);
        if (state.lead() < 0 && skill == POSSESSION && state.impact() >= 0) lead = Math.min(lead, profile.windup(skill, false));
        return new WitherCast(skill, profile, state.tick(), lead, 0);
    }
}
