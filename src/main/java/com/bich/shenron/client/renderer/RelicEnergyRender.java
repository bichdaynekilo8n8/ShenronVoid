package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.RelicEnergy;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.function.DoubleFunction;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Shared depth-tested materials, with the authored Relic flow and trail maps as their albedo. */
final class RelicEnergyRender {
    enum Profile {
        ABYSSAL, DESTRUCTION, ETERNITY, SILVER;

        final SharedVfx.Profile art = SharedVfx.Profile.valueOf(name());

        static Profile of(RelicEnergy energy) {
            if (energy == null) return SILVER;
            return switch (energy) {
                case ABYSSAL -> ABYSSAL;
                case DESTRUCTION -> DESTRUCTION;
                case ETERNITY -> ETERNITY;
            };
        }

        double pulse(double age, double along) {
            return switch (this) {
                case ABYSSAL -> .72 + .28 * Math.pow(Math.max(0, Math.cos(age * .19 - along * 9)), 2);
                case DESTRUCTION -> .58 + .42 * Math.pow(Math.max(0, Math.cos(age * .46 - along * 24)), 3);
                case ETERNITY -> .76 + .24 * Math.sin(age * .15 - along * 13);
                case SILVER -> .82 + .18 * Math.sin(age * .24 - along * 12);
            };
        }
    }

    private final Vec3 eye;
    private final int detail;
    private long sequence;

    RelicEnergyRender(RenderLevelStageEvent event, int detail, long sceneId) {
        eye = event.getCamera().getPosition();
        this.detail = detail;
        sequence = sceneId;
    }

    double nearScale(Vec3 position) { return .24 + .76 * smooth(eye.distanceTo(position), .55, 2.5); }

    void stream(Profile profile, DoubleFunction<Vec3> path, double width, double alpha, double age, boolean tip) {
        if (alpha < .014 || width < .008) return;
        Vec3 from = path.apply(0);
        int parts = detail == 0 || from.distanceToSqr(eye) > 64 * 64 ? 1 : 3;
        for (int i = 1; i <= parts; i++) {
            double along = (double) i / parts;
            Vec3 to = path.apply(along);
            SharedVfxRender.pose(SharedVfx.Kind.STREAM, profile.art, eye, from, to, along,
                    width * (tip && i == parts ? .72 : 1), alpha * profile.pulse(age, along), ++sequence);
            from = to;
        }
    }

    void veil(Profile profile, Vec3 center, double radius, double gain, double age) {
        SharedVfxRender.pose(SharedVfx.Kind.AURA, profile.art, eye, center, center, 1, radius,
                gain * profile.pulse(age, .5), ++sequence);
    }
}
