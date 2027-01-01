package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.RelicEnergy;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.function.DoubleFunction;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Shared depth-tested materials, with the authored Relic flow and trail maps as their albedo. */
final class RelicEnergyRender {
    enum Profile {
        ABYSSAL, DESTRUCTION, ETERNITY, SILVER;

        final SharedVfx.Profile art = SharedVfx.Profile.valueOf(name());

        final RenderType ribbon = CinematicMaterials.glow(SharedVfxArt.texture(art.texture(art==SharedVfx.Profile.SILVER ? "trail" : "flight_ribbon")));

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
    private final PoseStack.Pose pose;
    private boolean hasRibbon;
    private final int detail;
    private long sequence;

    RelicEnergyRender(RenderLevelStageEvent event, int detail, long sceneId) {
        eye = event.getCamera().getPosition();
        pose = event.getPoseStack().last();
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

    private record Edge(Vec3 center, Vec3 side, double t, int alpha) {}

    void ribbon(Profile profile,DoubleFunction<Vec3> path,double width,double alpha,double age) {
        if (alpha<.015 || width<.01) return;
        Vec3 head=path.apply(0), tail=path.apply(1);
        if (head.distanceToSqr(tail)<.015) return;
        int segments=head.distanceToSqr(eye)>56*56 ? 6 : 8+detail*4;
        var out=CinematicMaterials.SHEETS.getBuffer(profile.ribbon);
        hasRibbon=true;
        var from=head;
        Edge last=null;
        for (int i=0;i<=segments;i++) {
            double t=i/(double)segments;
            Vec3 to=path.apply(Math.min(1,t+1.0/segments));
            Vec3 tangent=(i==segments ? from.subtract(last.center) : to.subtract(from)).normalize();
            Vec3 side=tangent.cross(eye.subtract(from)).normalize();
            if (side.lengthSqr()<.01 && last!=null) side=last.side.normalize();
            if (last!=null && side.dot(last.side)<0) side=side.scale(-1);
            double taper=(1-t)*(.66+.34*profile.pulse(age,t));
            int opacity=(int)(216*alpha*nearScale(from)*profile.pulse(age,t)*taper);
            var edge=new Edge(from,side.scale(width*taper),t,opacity);
            if (last!=null && from.distanceToSqr(last.center)>.000001) {
                vertex(out,last,-1); vertex(out,last,1);
                vertex(out,edge,1); vertex(out,edge,-1);
            }
            last=edge;
            from=to;
        }
    }

    private void vertex(VertexConsumer out,Edge edge,int side) {
        var p=edge.center.subtract(eye).add(edge.side.scale(side));
        out.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(255,255,255,edge.alpha)
                .setUv((side+1)*.5f,(float)edge.t).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(CinematicMaterials.emissiveLight()).setNormal(pose,0,1,0);
    }

    void flush() {
        if (hasRibbon) CinematicMaterials.SHEETS.endBatch();
    }

    void veil(Profile profile, Vec3 center, double radius, double gain, double age) {
        SharedVfxRender.pose(SharedVfx.Kind.AURA, profile.art, eye, center, center, 1, radius,
                gain * profile.pulse(age, .5), ++sequence);
    }
}
