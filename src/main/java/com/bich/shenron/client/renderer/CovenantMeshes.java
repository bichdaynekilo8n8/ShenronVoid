package com.bich.shenron.client.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

import java.util.UUID;

import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Asset;
import static com.bich.shenron.client.renderer.SkillMeshes.Priority;

/** Resolve the exact OBJ and atlas frame used by both Covenant scenes. */
final class CovenantMeshes {
    record Slot(UUID owner, Enum<?> effect, int slot) {}
    private static final Asset[] SUMMON_PORTAL = {SUMMON_PORTAL_0, SUMMON_PORTAL_1, SUMMON_PORTAL_2, SUMMON_PORTAL_3};
    private static final Asset[] SUMMON_RIM = {SUMMON_RIM_0, SUMMON_RIM_1, SUMMON_RIM_2, SUMMON_RIM_3};
    private static final Asset[] DEATH_PORTAL = {DEPARTURE_PORTAL_0, DEPARTURE_PORTAL_1, DEPARTURE_PORTAL_2, DEPARTURE_PORTAL_3};
    private static final Asset[] DEATH_RIM = {DEPARTURE_RIM_0, DEPARTURE_RIM_1, DEPARTURE_RIM_2, DEPARTURE_RIM_3};
    private static final Asset[] DEATH_COLUMN = {DEPARTURE_COLUMN_0, DEPARTURE_COLUMN_1, DEPARTURE_COLUMN_2, DEPARTURE_COLUMN_3};

    private CovenantMeshes() {}

    static Asset asset(Enum<?> effect, int frame) {
        if (effect instanceof CovenantParticles.Summon summon) return switch (summon) {
            case ENGRAVING -> SUMMON_ENGRAVING;
            case RUNES -> SUMMON_RUNES;
            case VEINS, CRACK -> SUMMON_VEINS;
            case CROWN -> SUMMON_CROWN;
            case CLOUD -> SUMMON_CLOUD;
            case PORTAL -> SUMMON_PORTAL[frame];
            case RIM, REFRACTION -> SUMMON_RIM[frame];
            case SHOCK -> SUMMON_SHOCK;
            case FLARE -> SUMMON_FLARE;
            case STREAM -> BEAM_CORE;
            case LIGHTNING -> STORM_BOLT;
            case EYE -> COVENANT_EYE;
            default -> null;
        };
        return switch ((CovenantParticles.Departure) effect) {
            case SEAL -> DEPARTURE_SEAL;
            case SCRIPT -> DEPARTURE_SCRIPT;
            case FRACTURE -> DEPARTURE_FRACTURE;
            case CLOUD -> DEPARTURE_CLOUD;
            case PORTAL -> DEATH_PORTAL[frame];
            case RIM, REFRACTION -> DEATH_RIM[frame];
            case COLUMN -> DEATH_COLUMN[frame];
            case WHITE_CORE -> DEPARTURE_WHITE_CORE;
            case RIBBON -> DEPARTURE_RIBBON;
            case SHOCK -> DEPARTURE_SHOCK;
            case CORE -> DEPARTURE_CORE;
            case FLOW -> BEAM_CORE;
            case LIGHTNING -> STORM_BOLT;
            default -> null;
        };
    }

    static void submit(UUID id, Enum<?> effect, int slot, Vec3 at, Quaternionfc rotation, double x, double y,
                       double z, double alpha, double age) {
        if (alpha <= .008) return;
        double time = age / 2.75;
        int cell = Math.floorMod((int) Math.floor(time), 4);
        Asset mesh = asset(effect, cell);
        if (mesh == null) return;
        var key = new Slot(id, effect, slot);
        double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(at);
        if (mesh == BEAM_CORE || mesh == STORM_BOLT) {
            // The beam transform extends three units in local -Z. The buffered beam assets extend one in +Z.
            var axis = rotation.transform(new Vector3f(0, 0, -1));
            double width = (mesh == STORM_BOLT ? .285 : .16) * x;
            SovereignAssetRenderer.submit(mesh, key, at, new Vec3(axis), width, width, z * 3,
                    alpha, age, Priority.CUE, false, distance);
            return;
        }
        boolean blend = effect == CovenantParticles.Summon.RIM || effect == CovenantParticles.Departure.RIM
                || effect == CovenantParticles.Departure.COLUMN;
        double fraction = blend ? time - Math.floor(time) : 0;
        var priority = mesh == SUMMON_CLOUD || mesh == DEPARTURE_CLOUD ? Priority.BODY : Priority.CUE;
        if (1 - fraction > .008) SovereignAssetRenderer.submitRotated(mesh, key, at, rotation, x, y, z,
                alpha * (1 - fraction), priority, distance);
        if (fraction > .008) SovereignAssetRenderer.submitRotated(asset(effect, (cell + 1) & 3), key, at, rotation,
                x, y, z, alpha * fraction, priority, distance);
    }
}
