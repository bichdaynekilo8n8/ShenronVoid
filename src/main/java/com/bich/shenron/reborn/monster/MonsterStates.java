package com.bich.shenron.reborn.monster;

import net.minecraft.world.entity.Mob;

public final class MonsterStates {
    private MonsterStates() {}
    public static void play(Mob mob, String action, long start) {
        var state = new BEDState(action, start);
        if (!state.equals(mob.getExistingDataOrNull(BEDAttachments.STATE))) mob.setData(BEDAttachments.STATE, state);
    }
}
