package com.bich.shenron.mixin;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.LindverDragonVolleySystem;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.server.level.ServerLevel.class)
public abstract class ServerTemporalEntitiesMixin {
    @Shadow public abstract void tickNonPassenger(Entity entity);
    @Shadow private void tickPassenger(Entity vehicle, Entity passenger) { throw new AssertionError(); }
    @Unique private boolean shenron$substep;
    @Unique private static boolean shenron$acceleratorLogged;

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void shenron$clock(Entity entity, CallbackInfo ci) {
        if (shenron$substep) return;
        if (entity instanceof ShenronBossEntity caster && caster.punishmentActive()) return;
        if (TemporalDominion.skip(entity)) {
            if(entity instanceof ShenronBossEntity boss)boss.advanceCinematicTimeline(true);
            shenron$recordSkipped(entity);
            // Each passenger has its OWN clock, including when its vehicle is frozen.
            for (Entity passenger : entity.getPassengers()) tickPassenger(entity, passenger);
            ci.cancel();
            return;
        }
        if (!(entity instanceof ShenronBossEntity boss) || !TemporalDominion.accelerated(boss)) return;
        if (!shenron$acceleratorLogged) {
            shenron$acceleratorLogged = true;
            ShenronMod.LOGGER.debug("[P0/Mixin] ServerLevel triple-step entity hook active");
        }
        ci.cancel();
        double x = entity.getX(), y = entity.getY(), z = entity.getZ();
        float yaw = entity.getYRot(), pitch = entity.getXRot();
        float body = boss.yBodyRot, head = boss.yHeadRot;
        shenron$substep = true;
        try {
            // Reuse the complete vanilla/NeoForge tick boundary, including pre/post hooks.
            // Three intentional simulation steps, never an event-driven recursive double tick.
            for (int step = 0; step < 3 && !entity.isRemoved(); step++) {
                tickNonPassenger(entity);
                if (!TemporalDominion.accelerated(boss)) break;
            }
        } finally {
            shenron$substep = false;
            // Render the WHOLE movement across this real frame, rather than just substep #3.
            entity.xo = x; entity.yo = y; entity.zo = z;
            entity.xOld = x; entity.yOld = y; entity.zOld = z;
            entity.yRotO = yaw; entity.xRotO = pitch;
            boss.yBodyRotO = body; boss.yHeadRotO = head;
        }
    }

    @Inject(method = "tickNonPassenger", at = @At("TAIL"))
    private void shenron$activationRemainder(Entity entity, CallbackInfo ci) {
        // The instant buff may start inside Goal.start(), after this tick's HEAD.
        if (shenron$substep || !(entity instanceof ShenronBossEntity boss)
                || boss.punishmentActive() || !TemporalDominion.accelerated(boss)) return;
        double x=entity.xo, y=entity.yo, z=entity.zo;
        float yaw=entity.yRotO, pitch=entity.xRotO, body=boss.yBodyRotO, head=boss.yHeadRotO;
        shenron$substep=true;
        int completed=1;
        try {
            for (int step=0; step<2 && !entity.isRemoved() && TemporalDominion.accelerated(boss); step++) {
                tickNonPassenger(entity); completed++;
            }
        } finally {
            shenron$substep=false;
            entity.xo=x;entity.yo=y;entity.zo=z;
            entity.xOld=x;entity.yOld=y;entity.zOld=z;
            entity.yRotO=yaw;entity.xRotO=pitch;boss.yBodyRotO=body;boss.yHeadRotO=head;
        }
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void shenron$passengerClock(Entity vehicle, Entity passenger, CallbackInfo ci) {
        if (TemporalDominion.passengerAdvanced(passenger)) { ci.cancel(); return; }
        if (!TemporalDominion.skip(passenger)) return;
        if(passenger instanceof ShenronBossEntity boss)boss.advanceCinematicTimeline(true);
        shenron$recordSkipped(passenger);
        for (Entity child : passenger.getPassengers()) tickPassenger(passenger, child);
        ci.cancel();
    }

    @Unique
    private static void shenron$recordSkipped(Entity entity) {
        com.bich.shenron.temporal.TemporalEntityTime.skipped(entity);
        if (!(entity.level() instanceof ServerLevel level)) return;
        if (entity instanceof LindverEntity boss) LindverDragonVolleySystem.syncPausedBreath(level, boss);
        if (entity instanceof ShenronBossEntity boss) ShenronPhase2CombatGoal.syncPausedMeteor(level, boss);
    }
}
