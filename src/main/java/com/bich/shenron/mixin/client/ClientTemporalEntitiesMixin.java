package com.bich.shenron.mixin.client;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.multiplayer.ClientLevel.class)
public abstract class ClientTemporalEntitiesMixin {
    @Shadow public abstract void tickNonPassenger(Entity entity);
    @Shadow private void tickPassenger(Entity vehicle, Entity passenger) { throw new AssertionError(); }
    @Unique private boolean shenron$substep;

    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void shenron$clock(Entity entity, CallbackInfo ci) {
        if (shenron$substep) return;
        if (entity instanceof ShenronBossEntity model) model.setTemporalClientSteps(1);
        if (TemporalDominion.skip(entity)) {
            com.bich.shenron.temporal.TemporalEntityTime.skipped(entity);
            // Each passenger has its OWN clock, including when its vehicle is frozen.
            for (Entity passenger : entity.getPassengers()) tickPassenger(entity, passenger);
            ci.cancel();
            return;
        }
        if (!(entity instanceof ShenronBossEntity boss) || !TemporalDominion.accelerated(boss)) return;
        ci.cancel();
        double x = entity.getX(), y = entity.getY(), z = entity.getZ();
        float yaw = entity.getYRot(), pitch = entity.getXRot();
        float body = boss.yBodyRot, head = boss.yHeadRot;
        shenron$substep = true;
        int completed = 0;
        try {
            // Reuse the complete vanilla/NeoForge tick boundary, including pre/post hooks.
            // Three intentional simulation steps, never an event-driven recursive double tick.
            for (int step = 0; step < 3 && !entity.isRemoved(); step++) {
                tickNonPassenger(entity);
                completed++;
                if (!TemporalDominion.accelerated(boss)) break;
            }
        } finally {
            shenron$substep = false;
            boss.setTemporalClientSteps(Math.max(1, completed));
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
                || !TemporalDominion.accelerated(boss)) return;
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
            boss.setTemporalClientSteps(completed);
            entity.xo=x;entity.yo=y;entity.zo=z;
            entity.xOld=x;entity.yOld=y;entity.zOld=z;
            entity.yRotO=yaw;entity.xRotO=pitch;boss.yBodyRotO=body;boss.yHeadRotO=head;
        }
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void shenron$passengerClock(Entity vehicle, Entity passenger, CallbackInfo ci) {
        if (TemporalDominion.passengerAdvanced(passenger)) { ci.cancel(); return; }
        if (!TemporalDominion.skip(passenger)) return;
        com.bich.shenron.temporal.TemporalEntityTime.skipped(passenger);
        for (Entity child : passenger.getPassengers()) tickPassenger(passenger, child);
        ci.cancel();
    }
}
