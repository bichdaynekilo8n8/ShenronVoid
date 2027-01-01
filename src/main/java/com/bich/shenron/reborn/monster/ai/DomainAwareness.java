package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.fracture.SovereignDomain;
import com.bich.shenron.reborn.world.EternityArena;
import com.bich.shenron.reborn.world.EternityArenaLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class DomainAwareness {
    public static final double OBSERVATION = 210, APPROACH = 145, REACH = 85, ORB_RANGE = 75;
    final Vec3 podium, center;
    final double radius;
    final EternityArenaLayout layout;

    DomainAwareness(EnderDragon dragon) {
        var existing = dragon.level() instanceof ServerLevel server ? EternityArena.layout(server) : null;
        layout = existing != null && existing.dragon().equals(dragon.getUUID()) ? existing : null;
        podium = layout == null ? Vec3.atBottomCenterOf(EndPodiumFeature.getLocation(dragon.getFightOrigin()))
                : layout.center();
        var d = SovereignDomain.eternity(dragon);
        center = layout != null || d == null ? podium : d.center();
        radius = layout != null ? layout.radius() : d == null ? REACH : d.radius();
    }

    boolean inside(Vec3 point) {
        return layout == null ? point.subtract(center).horizontalDistanceSqr() <= radius * radius
                : layout.contains(point.x, point.z);
    }

    boolean permits(Vec3 from, Vec3 to) {
        double limit = Math.max(1, radius - EternityArenaLayout.HALF_SPAN);
        return to.subtract(center).horizontalDistanceSqr() <= Math.max(limit*limit,
                from.subtract(center).horizontalDistanceSqr()) + 1e-6;
    }

    boolean edge(Vec3 point) {
        return point.subtract(center).horizontalDistanceSqr() > radius*radius*.72;
    }

    Vec3 constrain(Vec3 point, ServerLevel level) {
        double limit = Math.max(8, radius - EternityArenaLayout.HALF_SPAN);
        Vec3 flat = new Vec3(point.x - center.x, 0, point.z - center.z);
        Vec3 h = MovementPredictor.limit(flat, limit);
        return new Vec3(center.x + h.x, Math.clamp(point.y, level.getMinBuildHeight()+12.0,
                level.getMaxBuildHeight()-12.0), center.z + h.z);
    }

    public static boolean valid(ServerPlayer p, ServerLevel level) {
        return p != null && p.level() == level && p.isAlive() && !p.isRemoved()
                && !p.isCreative() && !p.isSpectator() && !p.hasDisconnected()
                && level.getEntity(p.getUUID()) == p;
    }

    public static boolean allows(EnderDragon dragon, ServerPlayer player) {
        if (!(dragon.level() instanceof ServerLevel level) || !valid(player, level)) return false;
        var field = SovereignDomain.eternity(dragon);
        return field != null && field.contains(player.getX(), player.getZ());
    }

    /** The End has no skylight. Light-engine sky brightness cannot tell whether a roof exists. */
    public static boolean exposed(ServerLevel level, BlockPos pos) {
        return ChunkAvailability.hasChunk(level, pos) && level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                pos.getX(),pos.getZ()) <= pos.getY()+1;
    }

    public static boolean loaded(ServerLevel level, Vec3 a, Vec3 b) {
        return ChunkAvailability.hasChunks(level, BlockPos.containing(Math.min(a.x,b.x), Math.min(a.y,b.y), Math.min(a.z,b.z)),
                BlockPos.containing(Math.max(a.x,b.x), Math.max(a.y,b.y), Math.max(a.z,b.z)));
    }

    public static boolean visible(Entity eye, Vec3 a, Vec3 b) {
        return eye.level() instanceof ServerLevel level && loaded(level, a, b)
                && level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, eye))
                .getType() == HitResult.Type.MISS;
    }
}
