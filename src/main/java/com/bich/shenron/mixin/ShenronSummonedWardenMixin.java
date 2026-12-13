package com.bich.shenron.mixin;

import com.bich.shenron.combat.ShenronWardenSummon;
import com.bich.shenron.entity.WardenMinionEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.warden.Warden;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Warden.class)
public abstract class ShenronSummonedWardenMixin implements com.bich.shenron.combat.ShenronWardenAccess {
    @org.spongepowered.asm.mixin.Unique
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> SHENRON_SUMMONED =
            net.minecraft.network.syncher.SynchedEntityData.defineId(Warden.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    @Override public boolean shenron$isSummoned(){return ((Warden)(Object)this).getEntityData().get(SHENRON_SUMMONED);}
    @Override public void shenron$setSummoned(boolean value){((Warden)(Object)this).getEntityData().set(SHENRON_SUMMONED,value);}
    @Inject(method="defineSynchedData",at=@At("TAIL"))
    private void shenron$data(net.minecraft.network.syncher.SynchedEntityData.Builder builder,CallbackInfo ci){builder.define(SHENRON_SUMMONED,false);}
    @Inject(method="readAdditionalSaveData",at=@At("TAIL"))
    private void shenron$load(net.minecraft.nbt.CompoundTag tag,CallbackInfo ci){
        shenron$setSummoned(((Warden)(Object)this).getPersistentData().getBoolean("ShenronSummonedWarden"));
    }

    @Inject(method="clientDiggingParticles",at=@At("HEAD"),cancellable=true)
    private void shenron$portalParticles(AnimationState animation, CallbackInfo ci) {
        Warden self = (Warden)(Object)this;
        if (self instanceof WardenMinionEntity && self.hasPose(Pose.EMERGING) && shenron$isSummoned()) ci.cancel();
    }

    @Inject(method="canTargetEntity",at=@At("HEAD"),cancellable=true)
    private void shenron$players(Entity target,CallbackInfoReturnable<Boolean> cir){
        Warden self=(Warden)(Object)this;
        // Vanilla excludes its own registry type; the minion must inherit that exclusion.
        if(target instanceof WardenMinionEntity
                || ShenronWardenSummon.marked(self) && !ShenronWardenSummon.eligible(self,target)) {
            cir.setReturnValue(false);
        }
    }
    @Inject(method="setAttackTarget",at=@At("HEAD"),cancellable=true)
    private void shenron$noRetaliation(LivingEntity target,CallbackInfo ci){
        Warden self=(Warden)(Object)this;
        if(ShenronWardenSummon.marked(self)&&!ShenronWardenSummon.eligible(self,target))ci.cancel();
    }
}
