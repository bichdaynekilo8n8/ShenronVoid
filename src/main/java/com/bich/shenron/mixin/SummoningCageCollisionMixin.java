package com.bich.shenron.mixin;

import com.bich.shenron.entity.ShenronSummoningCageEntity;
import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityGetter.class)
public interface SummoningCageCollisionMixin {
    @WrapOperation(method = "getEntityCollisions", at = @At(value = "INVOKE",
            target = "Lcom/google/common/collect/ImmutableList$Builder;add(Ljava/lang/Object;)Lcom/google/common/collect/ImmutableList$Builder;"))
    private ImmutableList.Builder<VoxelShape> shenron$addCageParts(ImmutableList.Builder<VoxelShape> builder,
            Object shape, Operation<ImmutableList.Builder<VoxelShape>> original,
            @Local(argsOnly = true) Entity mover, @Local(argsOnly = true) AABB query,
            @Local(ordinal = 1) Entity candidate) {
        if (!(candidate instanceof ShenronSummoningCageEntity cage)) return original.call(builder, shape);
        cage.addCollisions(mover, query, builder::add);
        return builder;
    }
}
