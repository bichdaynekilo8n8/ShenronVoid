package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronGiantShadowEntity;
import com.bich.shenron.entity.ShenronGiantSwordEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ArenaBoundary;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Both casts publish the same ground confirmation and carry it through the shared wave. */
public interface EarthshatterSource {
    record GroundImpact(Vec3 point, long tick, int phase, int arenaLayout) {
        public static GroundImpact read(CompoundTag tag) {
            return tag.isEmpty() ? null : new GroundImpact(
                    new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z")),
                    tag.getLong("Tick"), tag.getInt("Phase"), tag.getInt("Arena"));
        }

        public CompoundTag write() {
            var tag = new CompoundTag();
            tag.putDouble("X", point.x);
            tag.putDouble("Y", point.y);
            tag.putDouble("Z", point.z);
            tag.putLong("Tick", tick);
            tag.putInt("Phase", phase);
            tag.putInt("Arena", arenaLayout);
            return tag;
        }
    }

    UUID getUUID();
    Level level();
    boolean isRemoved();
    int getCasterId();
    float elapsed(float partial);
    GroundImpact groundImpact();
    EarthshatterSurface earthshatterSurface(GroundImpact impact, ShenronBossEntity owner);

    default EarthshatterWave.Profile earthshatterProfile() { return EarthshatterWave.Profile.NATIVE; }

    default double earthshatterAge(GroundImpact impact, float partial) {
        return Math.max(level().getGameTime() - impact.tick() + partial, elapsed(partial) - ShenronSwordRules.IMPACT);
    }

    default ShenronBossEntity earthshatterOwner(GroundImpact impact) {
        if (!earthshatterActive(impact)) return null;
        return level().getEntity(getCasterId()) instanceof ShenronBossEntity boss
                && boss.isAlive() && !boss.isCombatSuppressed() && boss.getCombatPhase() == impact.phase() ? boss : null;
    }

    private boolean earthshatterActive(GroundImpact impact) {
        return impact != null && !isRemoved() && earthshatterAge(impact, 0) <= EarthshatterWave.DURATION
                && ChunkAvailability.hasChunk(level(), BlockPos.containing(impact.point()));
    }

    default boolean earthshatterVisible(GroundImpact impact) {
        if (earthshatterOwner(impact) != null) return true;
        // The giant's impact can be tracked by a viewer beyond the caster's own tracking range.
        return level().isClientSide && earthshatterProfile() == EarthshatterWave.Profile.SOVEREIGN
                && level().getEntity(getCasterId()) == null && earthshatterActive(impact);
    }

    default EarthshatterSurface captureEarthshatter(GroundImpact impact, ShenronBossEntity owner) {
        ArenaBoundary boundary = owner == null ? ArenaBoundary.forLayout(impact.arenaLayout()) : null;
        return EarthshatterSurface.capture(level(), impact.point(), earthshatterProfile(),
                pos -> owner != null ? AltarEncounter.affectsAt(owner, level(),
                        pos.getX() + .5, pos.getY(), pos.getZ() + .5)
                        : impact.arenaLayout() == 0 || boundary != null && boundary.contains(pos));
    }

    static List<EarthshatterSource> nearby(Level level, AABB bounds) {
        List<EarthshatterSource> sources = new ArrayList<>();
        sources.addAll(level.getEntitiesOfClass(ShenronGiantSwordEntity.class, bounds.inflate(12),
                sword -> sword.groundImpact() != null));
        // The enlarged blade lands well away from the apparition's feet, where the entity is indexed.
        double reach = (ShenronSwordRules.REACH_PIXELS + 26) * ShenronShadowRules.GIANT_SCALE / 16;
        sources.addAll(level.getEntitiesOfClass(ShenronGiantShadowEntity.class, bounds.inflate(reach),
                shadow -> shadow.groundImpact() != null));
        return sources;
    }
}
