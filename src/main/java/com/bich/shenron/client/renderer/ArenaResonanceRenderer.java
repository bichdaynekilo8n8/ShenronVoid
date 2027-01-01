package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.ArenaBoundary;
import com.bich.shenron.world.altar.ArenaResonancePacket;
import com.bich.shenron.world.altar.ArenaResonanceProfile;
import com.bich.shenron.world.altar.CovenantPacket;
import com.bich.shenron.world.altar.CovenantPillars;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.lang.ref.WeakReference;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

import com.bich.shenron.client.renderer.SkillMeshes.*;

/** Depth-tested arena meshes using the real floor and authored colonnade. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ArenaResonanceRenderer {
    private static final Vec3 CORE = AltarEncounter.anchor().add(0, .10, 0);
    private static final int MAX_RENDERED = 7;
    private static final int MAX_FLOOR_COLUMNS = 512;
    private static final Map<Long, Double> FLOOR = new HashMap<>();
    private static WeakReference<ClientLevel> floorLevel = new WeakReference<>(null);
    private static long floorTick;

    private ArenaResonanceRenderer() { }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event)) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        Vec3 camera = event.getCamera().getPosition();
        if (level == null || !level.dimension().equals(UnknownRealm.KEY) || CovenantPacket.scene(level) != null) return;
        if (floorLevel.get() != level || floorTick != level.getGameTime()) {
            FLOOR.clear();
            floorLevel = new WeakReference<>(level);
            floorTick = level.getGameTime();
        }
        var cues = ArenaResonancePacket.visible(level);
        if (cues.isEmpty()) return;
        cues.removeIf(cue -> cue.profile() == ArenaResonanceProfile.INHERITED_SLASH
                || cue.profile() == ArenaResonanceProfile.INHERITED_HEAL
                || cue.profile().ordinal() >= ArenaResonanceProfile.SKY_LASERS.ordinal()
                    && cue.profile().ordinal() <= ArenaResonanceProfile.REALITY_INVERSION.ordinal()
                || !ArenaBoundary.visibleFrom(cue.layout(), camera, 144));
        if (cues.isEmpty()) return;
        cues.sort(Comparator.comparingLong(ArenaResonancePacket::impact).reversed()
                .thenComparingDouble(cue -> camera.distanceToSqr(cue.focus())));
        double time = level.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        int rendered = 0;
        for (var cue : cues) {
            var arena = ArenaBoundary.forLayout(cue.layout());
            var focus = BlockPos.containing(cue.focus());
            if (arena == null || !arena.contains(focus) || !ChunkAvailability.hasChunk(level, focus)) continue;
            double radius = cue.profile().radius;
            AABB bounds = new AABB(cue.focus(), cue.focus()).inflate(radius + 4, 24, radius + 4);
            if (rendered > 0 && !event.getFrustum().isVisible(bounds)) continue;
            effect(level, arena, cue, time, rendered == 0);
            if (++rendered == MAX_RENDERED) break;
        }
    }

    private static double ease(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void effect(ClientLevel level, ArenaBoundary arena, ArenaResonancePacket cue,
                               double time, boolean primary) {
        var profile = cue.profile();
        boolean impact = cue.impact() >= 0;
        double age = Math.max(0, time - cue.started());
        double elapsed = impact ? Math.max(0, time - cue.impact()) : 0;
        double progress = impact ? ease(elapsed / Math.min(21, profile.recovery * .65)) : ease(age / 18);
        double life = impact ? 1 - ease((elapsed - 4) / Math.max(1, profile.recovery - 4))
                : (.31 + .11 * Math.sin(age * .23)) * ease((age + 1) / 6);
        double energy = Math.clamp(life * ArenaResonanceProfile.intensity(cue.phase()), 0, 1);
        if (energy < .015) return;
        double radius = profile.radius * (.84 + cue.phase() * .045);
        var center = floor(level, arena, cue.focus());
        if (center == null) center = cue.focus().add(0, .12, 0);
        var key = new Key(cue, cue.started(), 0);
        Asset mark = switch (profile.form) {
            case CRESCENT -> Asset.SWORD_TELEGRAPH;
            case LATTICE -> Asset.SILVER_MARK;
            case STORM -> Asset.STORM_MARK;
            case GATES -> Asset.SHADOW_GATE;
            case FAULT -> Asset.SWORD_FAULT;
            case SEAL -> Asset.CURSE_SEAL;
            case CHAINS -> Asset.GRASP_CONTACT;
            case SPIRAL -> Asset.ACCRETION;
            case IMPLOSION -> Asset.BLACK_COLLAPSE;
            case LANCE -> Asset.LASER_MARK;
            case FACETS -> Asset.REFLECT_HIT;
            case CLOCK -> Asset.DOMINION_CLOCK;
            case SKY_RIFT -> Asset.SKY_RIFT;
        };
        double size = radius * (impact ? .72 + .28 * progress : .8 + .2 * progress);
        SkillMeshes.ground(mark, key, center, size, size, energy, age, Priority.CUE);
        if (!primary) return;
        boolean returnFlow = cue.stage(time) == ArenaResonancePacket.Stage.RECOVERY;
        SkillMeshes.beam(Asset.ABSORPTION_FLOW, new Key(cue, cue.started(), 1),
                returnFlow ? center : CORE, returnFlow ? CORE : center, .13, energy * .68, age, Priority.BODY);
        int links = Math.clamp((cue.phase() + 1) / 2, 1, 3);
        CovenantPillars.forLayout(cue.layout()).stream().filter(p -> ChunkAvailability.hasChunk(level, p.crown()))
                .sorted(Comparator.comparingDouble(p -> p.tip().distanceToSqr(cue.focus())))
                .limit(links).forEach(p -> SkillMeshes.beam(Asset.STORM_BOLT,
                        new Key(p.crown(), cue.started(), 2), p.tip(), CORE, .16, energy * .6, age, Priority.DECORATION));
    }

    private static Vec3 floor(ClientLevel level, ArenaBoundary arena, Vec3 point) {
        var column = BlockPos.containing(point.x, point.y + .9, point.z);
        if (!arena.contains(column.getX(), column.getZ()) || !ChunkAvailability.hasChunk(level, column)) return null;
        Double y = FLOOR.get(column.asLong());
        if (y == null) {
            if (FLOOR.size() >= MAX_FLOOR_COLUMNS) return null;
            y = Double.NaN;
            var cursor = column.mutable();
            for (int i = 0; i <= 10; i++, cursor.move(Direction.DOWN)) {
                var shape = level.getBlockState(cursor).getCollisionShape(level, cursor);
                if (shape.isEmpty() || !arena.contains(cursor)) continue;
                y = cursor.getY() + shape.max(Direction.Axis.Y) + .065;
                break;
            }
            FLOOR.put(column.asLong(), y);
        }
        return Double.isFinite(y) ? new Vec3(point.x, y, point.z) : null;
    }
}
