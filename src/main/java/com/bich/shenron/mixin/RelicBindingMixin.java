package com.bich.shenron.mixin;

import com.bich.shenron.world.fracture.GuardianAppearance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep hurt timers, effects, client animations and multipart hitboxes ticking during the committed awakening. */
@Mixin(Entity.class)
abstract class RelicBindingMixin {
    @Unique private Vec3 shenron$sealAnchor() {
        Entity e = (Entity)(Object)this;
        if (!(e instanceof Warden || e instanceof WitherBoss || e instanceof EnderDragon) || !e.isAddedToLevel())
            return null;
        return GuardianAppearance.impactAnchor((net.minecraft.world.entity.LivingEntity)e);
    }

    @Inject(method = "baseTick", at = @At("HEAD"))
    private void shenron$syncSeal(CallbackInfo ci) {
        Vec3 anchor = shenron$sealAnchor();
        if (anchor == null) return;
        Entity e = (Entity)(Object)this;
        // A client can still be interpolating the last pre-impact movement packet.
        if (!anchor.equals(e.position())) e.setPos(anchor);
        if (e.getDeltaMovement().lengthSqr() != 0) e.setDeltaMovement(Vec3.ZERO);
    }

    @Inject(method = {"move", "teleportTo(DDD)V"}, at = @At("HEAD"), cancellable = true)
    private void shenron$holdPosition(CallbackInfo ci) {
        if (shenron$sealAnchor() != null) ci.cancel();
    }

    @Inject(method = "setPosRaw", at = @At("HEAD"), cancellable = true)
    private void shenron$rejectDisplacement(double x, double y, double z, CallbackInfo ci) {
        Vec3 anchor = shenron$sealAnchor();
        if (anchor != null && (anchor.x != x || anchor.y != y || anchor.z != z)) ci.cancel();
    }

    @Inject(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), cancellable = true)
    private void shenron$rejectImpulse(Vec3 velocity, CallbackInfo ci) {
        if (shenron$sealAnchor() != null && velocity.lengthSqr() != 0) ci.cancel();
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",
            at = @At("HEAD"), cancellable = true)
    private void shenron$blockTeleport(CallbackInfoReturnable<Boolean> cir) {
        if (shenron$sealAnchor() != null) cir.setReturnValue(false);
    }

    @Inject(method = "changeDimension", at = @At("HEAD"), cancellable = true)
    private void shenron$blockPortal(CallbackInfoReturnable<Entity> cir) {
        if (shenron$sealAnchor() != null) cir.setReturnValue(null);
    }
}
