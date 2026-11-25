package com.bich.shenron.temporal;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.world.phys.Vec3;

/** Independent clock for projectiles/hazards which are stored as Java objects, not entities. */
public final class TemporalWorkClock {
    private double credit;
    public boolean advance(ShenronBossEntity owner, Vec3 at) {
        return advance(TemporalDominion.rateAt(owner.level(), at.x, at.y, at.z));
    }

    public boolean advance(double rate) {
        credit += rate;
        if (credit + 1.0e-8 < 1.0) return false;
        credit -= 1.0;
        return true;
    }
}
