package com.bich.shenron.world.altar;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.stream.IntStream;

/** Attachment points on the colonnade in each supported altar blueprint. */
public final class CovenantPillars {
    public record Pillar(BlockPos crown, int shaftBase, double shaftRadius) {
        public Vec3 tip() { return Vec3.atBottomCenterOf(crown.above()); }
    }

    private CovenantPillars() { }

    public static List<Pillar> forLayout(int version) {
        return switch (version) {
            case VoidColosseum.VERSION -> VoidColosseum.blueprint().pillars();
            case VoidColosseum.V2 -> Colosseum.PILLARS;
            case ShatteredAltar.VERSION -> Legacy.PILLARS;
            default -> List.of();
        };
    }

    public static int ignitionTick(int index, int count) {
        return index * (CovenantTimeline.SKY - 16) / count;
    }

    private static final class Colosseum {
        // Clockwise from the east stand. These are the centers of the eight authored shafts.
        private static final int[][] CENTERS = {{46, 19}, {19, 46}, {-20, 46}, {-47, 19},
                {-47, -20}, {-20, -47}, {19, -47}, {46, -20}};
        private static final List<Pillar> PILLARS = IntStream.range(0, CENTERS.length)
                .mapToObj(i -> fromBlueprint(CENTERS[i][0], CENTERS[i][1])).toList();

        private static Pillar fromBlueprint(int x, int z) {
            var arena = VoidColosseum.forLayout(VoidColosseum.V2);
            int top = (int) arena.bounds().maxY - 1;
            while (top > 32 && arena.originalAt(new BlockPos(x, top, z)).isAir()) top--;
            return new Pillar(new BlockPos(x, top, z), 33, 1.5);
        }
    }

    private static final class Legacy {
        private static final List<Pillar> PILLARS = ShatteredAltar.blueprint().modules().stream()
                .filter(module -> module instanceof AltarGeometry.Pillar)
                .map(module -> (AltarGeometry.Pillar) module)
                .filter(pillar -> pillar.id().startsWith("broken_colonnade_"))
                .map(pillar -> {
                    int top = pillar.base() + pillar.height() - 1;
                    while (pillar.sample(pillar.x(), top, pillar.z()) == null) top--;
                    return new Pillar(new BlockPos(pillar.x(), top, pillar.z()), pillar.base() + 2, pillar.radius() + .5);
                }).toList();
    }
}
