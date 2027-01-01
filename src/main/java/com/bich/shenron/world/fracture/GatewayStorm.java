package com.bich.shenron.world.fracture;

import com.bich.shenron.world.fracture.GatewayGeometry.Site;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class GatewayStorm {
    private static final int[] STRIKES = {171, 194, 217, 234, 249, 702, 724, 744, 761, 777, 791};

    static void tick(ServerLevel level, FractureData data, Site site, int elapsed) {
        double age = GatewayRitualTimeline.canonicalAge(data.ritualDuration, elapsed);
        int beat = data.ritualWeatherBeat + 1;
        if (beat >= STRIKES.length || age < STRIKES[beat]) return;
        while (beat + 1 < STRIKES.length && age >= STRIKES[beat + 1]) beat++;
        data.ritualWeatherBeat = beat;
        data.setDirty();
        if (age - STRIKES[beat] > 6 || data.ritualDuration == UnknownGateway.REOPEN_DURATION && (beat & 1) != 0) return;

        var random = net.minecraft.util.RandomSource.create(data.ritualSeed ^ (beat * 0x9e3779b97f4a7c15L));
        for (int attempt = 0; attempt < 5; attempt++) {
            double angle = random.nextDouble() * Math.TAU;
            double radius = beat < 5 ? 34 - beat * 4 + random.nextDouble() * 8 : 7 + random.nextDouble() * 12;
            Vec3 point = site.center().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            BlockPos column = BlockPos.containing(point);
            if (!GatewayGeometry.loaded(level, column)) continue;
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (!level.getWorldBorder().isWithinBounds(ground) || Math.abs(ground.getY()-site.base().getY()) > 16
                    || !level.isEmptyBlock(ground) || !level.getFluidState(ground.below()).isEmpty()
                    || !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                        new AABB(ground).inflate(5, 8, 5), entity -> entity.isAlive()).isEmpty()) continue;
            var bolt = EntityType.LIGHTNING_BOLT.create(level);
            if (bolt == null) return;
            bolt.setVisualOnly(true);
            bolt.moveTo(Vec3.atBottomCenterOf(ground));
            if (!level.addFreshEntity(bolt)) return;
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,
                    ground.getX()+.5, ground.getY()+.25, ground.getZ()+.5, 9, .4, .25, .4, .035);
            if ((beat == 3 || beat == 8) && level.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK)
                    && level.getBlockState(ground.below()).is(BlockTags.DIRT) && isolatedFireSite(level,ground)) {
                var fire = BaseFireBlock.getState(level, ground);
                if (fire.canSurvive(level, ground)) level.setBlockAndUpdate(ground, fire);
            }
            return;
        }
    }

    private static boolean isolatedFireSite(ServerLevel level, BlockPos ground) {
        for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-3,-1,-3),ground.offset(3,5,3))) {
            if (!GatewayGeometry.loaded(level,pos)) return false;
            var block=level.getBlockState(pos);
            if (block.isAir()) continue;
            for (var direction : net.minecraft.core.Direction.values())
                if (block.isFlammable(level,pos,direction)) return false;
        }
        return true;
    }

    private GatewayStorm() {}
}
