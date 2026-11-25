package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.particle.VoidTeleportOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** Skill 28: one safe relocation and one Injury stack per cast; no forced chunk loading. */
public final class ShenronPhase5RandomTeleport {
    private ShenronPhase5RandomTeleport() { }

    public static boolean canCast(ShenronBossEntity boss, LivingEntity target) {
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        return boss.level() instanceof ServerLevel && boss.canUseFullPhase5Skills()
                && boss.isAlive() && !boss.isRemoved() && !boss.isAwakening()
                && !boss.isDeathCharging() && !boss.isDeathLanding() && !boss.isDeathCinematic()
                && boss.isValidCombatTarget(target) && !target.isAlliedTo(boss)
                && !target.isPassenger() && !target.isVehicle()
                && target.getBbWidth() <= 8.0F && target.getBbHeight() <= 12.0F
                && boss.distanceToSqr(target) <= 64.0D * 64.0D;
    }

    public static boolean cast(ShenronBossEntity boss, LivingEntity target) {
        if (!canCast(boss, target)) return false;
        ServerLevel level = (ServerLevel) boss.level();
        Vec3 destination = findDestination(level, boss, target);
        if (destination == null || !canCast(boss, target)) return false;
        Vec3 departure = target.position();
        // This overload synchronizes ServerPlayer teleports and reports failure.
        if (!target.teleportTo(level, destination.x, destination.y, destination.z,
                Set.of(), target.getYRot(), target.getXRot())) return false;
        // Do not award Injury if a teleport hook prevented/redirected the actual relocation.
        if (target.level() != level || target.position().distanceToSqr(destination) > 0.01D)
            return false;
        ArenaResonance.impact(boss, ArenaResonanceProfile.RANDOM_TELEPORT, destination);
        ShenronStunHandler.moveStunnedAnchor(target,destination);
        target.setDeltaMovement(Vec3.ZERO);
        target.fallDistance = 0.0F;
        target.hurtMarked = true;
        target.hasImpulse = true;
        if (target instanceof Mob mob) mob.getNavigation().stop();
        ShenronInjuryEffect.apply(boss, target, 200);
        visual(level, departure, target, VoidTeleportOptions.DEPARTURE);
        visual(level, departure, target, VoidTeleportOptions.AFTERIMAGE);
        visual(level, target.position(), target, VoidTeleportOptions.ARRIVAL_RING);
        visual(level, target.position(), target, VoidTeleportOptions.RIBBON);
        level.playSound(null, departure.x, departure.y, departure.z, SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.HOSTILE, 0.9F, 0.85F);
        level.playSound(null, target.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.HOSTILE, 1.0F, 1.15F);
        return true;
    }

    private static Vec3 findDestination(ServerLevel level, ShenronBossEntity boss, LivingEntity target) {
        int baseY = Mth.floor(boss.getY());
        for (int attempt = 0; attempt < 32; attempt++) {
            double angle = boss.getRandom().nextDouble() * Math.PI * 2.0D;
            double radius = 5.25D + boss.getRandom().nextDouble() * 10.75D;
            double x = boss.getX() + Math.cos(angle) * radius;
            double z = boss.getZ() + Math.sin(angle) * radius;
            BlockPos column = BlockPos.containing(x, baseY, z);
            if (!level.hasChunkAt(column)) continue;
            // Search nearby floors first, including caves; never require a sky-visible surface.
            for (int i = 0; i <= 24; i++) {
                int offset = (i & 1) == 0 ? i / 2 : -(i + 1) / 2;
                Vec3 point = new Vec3(x, baseY + offset, z);
                if (safe(level, target, point) && arenaDestination(boss, target, point)) return point;
            }
            // A flying Shenron can still place its target on solid ground below.
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    column.getX(), column.getZ());
            Vec3 point = new Vec3(x, ground, z);
            if (safe(level, target, point) && arenaDestination(boss, target, point)) return point;
        }
        return null; // No safe destination: do not move or debuff anyone.
    }

    private static boolean arenaDestination(ShenronBossEntity boss, LivingEntity target, Vec3 point) {
        return com.bich.shenron.world.altar.AltarEncounter.affects(boss, target)
                && com.bich.shenron.world.altar.AltarEncounter.fits(boss, target.level(),
                        target.getBoundingBox().move(point.subtract(target.position())));
    }

    public static boolean safe(ServerLevel level, LivingEntity target, Vec3 point) {
        if (target.position().distanceToSqr(point) < 1.0D) return false;
        AABB box = target.getBoundingBox().move(point.subtract(target.position()));
        var border = level.getWorldBorder();
        if (box.minY <= level.getMinBuildHeight() || box.maxY >= level.getMaxBuildHeight()
                || box.minX < border.getMinX() || box.maxX > border.getMaxX()
                || box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()) return false;
        int minX = Mth.floor(box.minX + 0.001D), maxX = Mth.floor(box.maxX - 0.001D);
        int minZ = Mth.floor(box.minZ + 0.001D), maxZ = Mth.floor(box.maxZ - 0.001D);
        int floorY = Mth.floor(point.y - 0.01D), topY = Mth.floor(box.maxY - 0.001D);
        // Check every occupied column BEFORE collision queries or block reads across chunk edges.
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            if (!level.hasChunkAt(new BlockPos(x, floorY, z))) return false;
        }
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            BlockPos floor = new BlockPos(x, floorY, z);
            var support = level.getBlockState(floor);
            if (!support.isFaceSturdy(level, floor, Direction.UP)
                    || support.getBlock() instanceof FallingBlock) return false;
            for (int y = floorY; y <= topY; y++) {
                var state = level.getBlockState(new BlockPos(x, y, z));
                if (!state.getFluidState().isEmpty() || state.is(BlockTags.FIRE)
                        || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS)
                        || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                        || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                        || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.POINTED_DRIPSTONE)) return false;
            }
        }
        return level.noCollision(target, box);
    }

    private static void visual(ServerLevel level, Vec3 point, LivingEntity target, int style) {
        level.sendParticles(new VoidTeleportOptions(style,
                        Mth.clamp(target.getBbWidth() * 1.4F, 0.7F, 3.0F),
                        Mth.clamp(target.getBbHeight(), 1.0F, 6.0F)),
                point.x, point.y, point.z, 1, 0, 0, 0, 0);
    }
}
