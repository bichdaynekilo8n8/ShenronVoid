package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.function.DoubleFunction;

import static com.bich.shenron.client.renderer.NativeRelicVfx.*;
import static com.bich.shenron.client.renderer.GatewayLightningVfx.unit;

/** The rift has its own sealed depth surface. Interior layers remain inside its live silhouette. */
final class GatewayRiftMesh {
    static Vec3 point(Scene scene, Vec3 base, double u, double v, double spread, double stretch, double clock) {
        double y = v * GatewayGeometry.HEIGHT;
        double phase = (scene.seed() & 1023) * .009;
        double ripple = .072 * Math.sin(39*v+phase+clock*.037) + .036*Math.cos(71*v-clock*.062);
        double width = GatewayGeometry.width(y) + ripple * Math.sin(v*Math.PI);
        double x = (GatewayGeometry.drift(y) + u * width) * spread * scene.heightScale();
        double fold = (.08*Math.sin(19*v+phase) + .17*Math.sin(6*v+u*2.6-clock*.022))
                * spread * scene.heightScale();
        var side = scene.facing().getCounterClockWise();
        var normal = scene.facing();
        return base.add(x*side.getStepX()+fold*normal.getStepX(), scene.height()*v*stretch,
                x*side.getStepZ()+fold*normal.getStepZ());
    }

    static void draw(Matrix4f matrix, Scene scene, Vec3 camera, Vec3 base, double spread, double stretch,
                     double alpha, double clock, double distance) {
        int rows = distance > 70 ? 24 : 36 + GatewayVfx.quality().arcs * 8;
        int columns = distance > 70 ? 8 : 14;
        var surface = out(DEPTH);
        Vec3[] lower = new Vec3[columns+1], upper = new Vec3[columns+1];
        int[] lowerColor = new int[columns+1], upperColor = new int[columns+1];
        Vec3 relativeBase = base.subtract(camera);
        fillRow(scene,relativeBase,spread,stretch,clock,0,lower,lowerColor);
        for (int row = 1; row <= rows; row++) {
            fillRow(scene,relativeBase,spread,stretch,clock,(double)row/rows,upper,upperColor);
            for (int column = 0; column < columns; column++) {
                quad(surface,matrix,lower[column],lower[column+1],upper[column+1],upper[column],
                        lowerColor[column],lowerColor[column+1],upperColor[column+1],upperColor[column]);
            }
            Vec3[] previous = lower;
            lower = upper;
            upper = previous;
            int[] previousColor = lowerColor;
            lowerColor = upperColor;
            upperColor = previousColor;
        }
        Vec3 normal = Vec3.atLowerCornerOf(scene.facing().getNormal());
        Vec3 front = normal.scale(Math.copySign(1, camera.subtract(base).dot(normal)));
        var stars = out(PLASMA);
        int count = distance > 72 ? 26 : 52 + 16*GatewayVfx.quality().arcs;
        Vec3 horizontal = Vec3.atLowerCornerOf(scene.facing().getCounterClockWise().getNormal());
        double angle = camera.subtract(base).normalize().dot(horizontal);
        for (int i = 0; i < count; i++) {
            long seed = scene.seed() + 17669L*i;
            double depth = unit(seed+1);
            double x = (unit(seed+2)-.5)*1.76 + angle*.15*depth;
            double v = .04+ .92 * unit(seed+3);
            double drift = .035 * Math.sin(clock * (.009 + .016*depth) + i);
            var at = point(scene,base,x+drift,v,spread,stretch,clock).add(front.scale(.022+.081*depth)).subtract(camera);
            double pulse = .52+.48*Math.sin(clock*.07+i*31);
            double size = scene.heightScale()*(.018+.057*depth)*Math.sqrt(spread);
            diamond(stars,matrix,at,horizontal.scale(size),new Vec3(0,size*(1.2+depth),0),
                    color(depth > .66 ? 0xe6d6ff : 0x9274e3, alpha*(.24+.58*pulse)*depth));
        }

        for (int side : new int[]{-1,1}) {
            for (int i=0;i<rows;i++) {
                double v = (double)i/rows, w=(i+1.0)/rows;
                var a = point(scene,base,side,v,spread,stretch,clock).add(front.scale(.04)).subtract(camera);
                var b = point(scene,base,side,w,spread,stretch,clock).add(front.scale(.04)).subtract(camera);
                double pulse = .61 + .39 * Math.sin(v*47-clock*.17+side*1.7);
                int lane = Math.floorMod((int)Math.floor(v*15-clock*.072+side),3);
                double width = (.057 + .047 * pulse) * scene.heightScale() * Math.sqrt(spread);
                line(stars,matrix,a,b,horizontal,width*4.3,GatewayVfx.COLORS[lane],alpha*.28);
                line(stars,matrix,a,b,horizontal,width*2.1,0xbf74ff,alpha*.59);
                line(stars,matrix,a,b,horizontal,width*.57,0xffefff,alpha*.9);
            }
        }
        flush();
    }

    private static void fillRow(Scene scene, Vec3 base, double spread, double stretch, double clock,
                                double v, Vec3[] points, int[] colors) {
        for (int column = 0; column < points.length; column++) {
            double u = -1+2.0*column/(points.length-1);
            points[column] = point(scene,base,u,v,spread,stretch,clock);
            colors[column] = shade(scene,u,v,clock);
        }
    }

    private static int shade(Scene scene, double u, double v, double clock) {
        double seed = (scene.seed() & 16383)*.0009;
        double filament = Math.sin(u*7+Math.sin(v*9-clock*.014+seed)*2+v*12+clock*.017);
        double clouds = Math.sin(13*v+8*u-clock*.019) * Math.cos(5*v-11*u+seed+clock*.008);
        double veil = Math.pow(Math.max(0, (.54 + .26*filament + .24*clouds)), 2.3)
                * (1 - .65*Math.abs(u)) * (.45+.55*Math.sin(Math.PI*v));
        return color(mix(0x090518, mix(0x503c89,0x27175b,.5+.5*clouds),veil),1);
    }

    static void line(VertexConsumer out, Matrix4f matrix, Vec3 a, Vec3 b, Vec3 across, double width,
                     int rgb, double alpha) {
        var offset = across.scale(width);
        int mid=color(rgb,alpha), rim=color(rgb,0);
        quad(out,matrix,a.subtract(offset),b.subtract(offset),b,a,rim,rim,mid,mid);
        quad(out,matrix,a,b,b.add(offset),a.add(offset),mid,mid,rim,rim);
    }

    static void ribbon(Matrix4f matrix,Vec3 eye,DoubleFunction<Vec3> path,double width,int tint,
                       double opacity,int samples) {
        var out=out(PLASMA);
        var previous=path.apply(0);
        int core=mix(tint,0xfff3ff,.73);
        for (int i=1;i<=samples;i++) {
            double t=(double)i/samples;
            var current=path.apply(t);
            var across=current.subtract(previous).cross(eye.subtract(previous)).normalize();
            if (across.lengthSqr()>.01) {
                double envelope=1-.91*t;
                var a=previous.subtract(eye);
                var b=current.subtract(eye);
                line(out,matrix,a,b,across,width*envelope,tint,opacity*envelope*.48);
                line(out,matrix,a,b,across,width*envelope*.23,core,opacity*envelope*.83);
            }
            previous=current;
        }
    }

    static void bolt(Matrix4f matrix, Vec3 camera, Vec3 from, Vec3 to, long seed, double width, double alpha) {
        var direction = to.subtract(from);
        double length = direction.length();
        if (length < .08 || alpha < .015) return;
        var across = direction.cross(camera.subtract(from)).normalize();
        if (across.lengthSqr() < .001) across = direction.cross(new Vec3(1, .01, 0)).normalize();
        var cross = direction.cross(across).normalize();
        int segments = Math.clamp((int)Math.ceil(length*1.5), 4, 20);
        var out = out(PLASMA);
        Vec3 last = from.subtract(camera);
        for (int i=1;i<=segments;i++) {
            double t=(double)i/segments;
            double jitter = Math.sin(Math.PI*t) * Math.min(.78,length*.18);
            var next=from.lerp(to,t)
                    .add(across.scale(jitter*(unit(seed+13L*i)-.5)))
                    .add(cross.scale(jitter*(unit(seed-19L*i)-.5))).subtract(camera);
            line(out,matrix,last,next,across,width*2.3,0x963dff,alpha*.49);
            line(out,matrix,last,next,across,width*.46,0xf9e6ff,alpha);
            if (!GatewayVfx.reduced() && i % 4 == 0 && i < segments) {
                var fork = next.add(direction.scale(.15)).add(across.scale((unit(seed+i)-.5)*length*.44));
                var elbow = next.lerp(fork,.53).add(cross.scale(length*.08));
                line(out,matrix,next,elbow,across,width*.67,0xc78aff,alpha*.66);
                line(out,matrix,elbow,fork,across,width*.38,0xc78aff,alpha*.42);
            }
            last=next;
        }
    }

    private GatewayRiftMesh() {}
}
