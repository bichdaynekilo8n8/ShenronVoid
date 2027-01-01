package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import static com.bich.shenron.client.renderer.GatewayLightningVfx.unit;
import static com.bich.shenron.client.renderer.RelicEnergyRender.Profile.*;

/** The Weeping Well-inspired interior and its spirit ward share the server aperture profile. */
final class GatewaySpiritSurface {
    private static final RenderType WELL = CinematicMaterials.sheet("spirit_well", "vfx/spirit/well", false);

    private static final RenderType SOLID_WELL = CinematicRenderPipeline.mesh("spirit_well_depth",
            SharedVfxArt.texture("vfx/spirit/well"),com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,false,true);

    private GatewaySpiritSurface() {}

    static void draw(RenderLevelStageEvent event, RelicEnergyRender spirits, Scene scene, double spread,
                     double stretch, double gain, double time, int detail, boolean preview) {
        Vec3 eye = event.getCamera().getPosition();
        Vec3 normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
        Vec3 side = Vec3.atLowerCornerOf(scene.facing().getCounterClockWise().getNormal());
        Vec3 base = scene.center().add(0, scene.height() * (1 - stretch) * .47, 0);
        Vec3 face = normal.scale(Math.copySign(1, eye.subtract(base).dot(normal)));
        double tilt = eye.subtract(base).normalize().dot(side);
        double height = scene.height() * stretch;
        double scale = scene.heightScale();

        if (!preview) {
            var type = spread >= .995 ? SOLID_WELL : WELL;
            double opacity = type == SOLID_WELL ? 1 : gain;
            var out = CinematicMaterials.SHEETS.getBuffer(type);
            double scroll = .5 + .21 * Math.sin(time * .012);
            int rows = detail > 0 ? 32 : 20;
            int columns = detail > 0 ? 8 : 4;
            for (int y = 0; y < rows; y++) for (int x = 0; x < columns; x++) {
                double t0 = (double) y / rows, t1 = (double) (y + 1) / rows;
                double x0 = (double) x / columns, x1 = (double) (x + 1) / columns;
                vertex(event, out, eye, point(base, side, x0,t0, height, spread,scale,time), x0,t0, scroll, tilt,opacity);
                vertex(event, out, eye, point(base, side, x1,t0, height, spread,scale,time), x1,t0, scroll, tilt,opacity);
                vertex(event, out, eye, point(base, side, x1,t1, height, spread,scale,time), x1,t1, scroll, tilt,opacity);
                vertex(event, out, eye, point(base, side, x0,t1, height, spread,scale,time), x0,t1, scroll, tilt,opacity);
            }
            CinematicMaterials.SHEETS.endBatch(type);
        }

        if (!preview) spirits.shroud(base,scale*4.2*spread,gain,time);
        Vec3 rim = base.add(face.scale(.027));
        for (int edge = 0; edge <= 1; edge++) {
            final int x = edge;
            double width = Math.max(.055, scale * .30);
            spirits.filament(t -> point(rim,side,x,t,height,spread,scale,time),
                    width,gain*.81,time,ETERNITY.color,SILVER.hot);
            if (detail > 0) {
                spirits.filament(t -> point(rim,side,x,t,height,spread,scale,time)
                                .add(side.scale((x == 0 ? -1 : 1) * scale * Math.sin(t * 22 + time * .10) * .14)),
                        width*.71,gain*.49,time, ABYSSAL.color,ETERNITY.hot);
            }
        }
        if (preview) return;
        for (int i = 0; i < 16 + detail * 12; i++) {
            long key = scene.seed() + i * 1297L;
            double phase = unit(key);
            double z = unit(key + 14), h = unit(key + 31);
            double t = .05 + .9 * h;
            double breath = .65 + .35 * Math.cos(time * (.058 + z * .027) + phase * Math.TAU);
            double u = .5 + (unit(key + 49) - .5) * .84 + tilt * z * .12 + .037 * Math.sin(time * .028 + phase * Math.TAU);
            var at = point(rim,side,u,t,height,spread,scale,time).add(face.scale(.009 + .06 * z));
            var profile = i % 7 == 0 ? DESTRUCTION : i % 3 == 0 ? ABYSSAL : ETERNITY;
            spirits.star(profile, at, scale * spread * (.085 + .15 * z), gain * (.22 + .48 * breath) * spread,
                    phase * Math.TAU + time * .025);
        }
        double radius = Math.max(.69, 3.5 * scale * spread);
        if (detail > 0)
            spirits.sparks(ETERNITY, base.add(0,height*.49,0),radius,gain*.75,time,true);
    }

    private static Vec3 point(Vec3 base, Vec3 side, double u, double t, double height, double spread, double scale, double time) {
        double y = t * GatewayGeometry.HEIGHT;
        double boundary = GatewayGeometry.width(y) + .069 * Math.sin(t * 50 + time * .09) * Math.sin(Math.PI * t);
        double x = (GatewayGeometry.drift(y) + (u * 2 - 1) * boundary) * spread * scale;
        return base.add(side.scale(x)).add(0,height*t,0);
    }

    private static void vertex(RenderLevelStageEvent event, com.mojang.blaze3d.vertex.VertexConsumer out,
                               Vec3 eye,Vec3 at,double u,double t,double scroll,double tilt,double gain) {
        var pose=event.getPoseStack().last();
        var p=at.subtract(eye);
        double edge=Math.sin(Math.PI*u) * Math.sin(Math.PI*t);
        int shade=(int)(123+132*Math.pow(Math.max(0,edge),.25));
        out.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(shade,shade,255,(int)(255*Math.clamp(gain,0,1)))
                .setUv((float)(.15+.64*u+tilt*.13),(float)(.15+.53*t+(scroll-.5)*.55))
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(CinematicMaterials.emissiveLight()).setNormal(pose,0,1,0);
    }
}
