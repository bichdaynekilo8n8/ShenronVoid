package com.bich.shenron.client.renderer.layer;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;
import static java.lang.Math.*;

/**
 * Phase 5 back ornament in posed body space (16 model pixels per block).
 * The three levels of detail and crystal are baked into the bundled ornament model.
 */
final class SovereignWheelMesh {
    private SovereignWheelMesh() {}
    static final double HEIGHT = 24.25 / 16;
    static final double RANGE = 96;
    static final int OPEN = 218, SETTLE = 294;
    private static final double[] SPEED = { .006, -.011, .019 };
    // The original pelvis blades orbit at R=.75 and have their own animation.
    static final double BACK = .285;
    private static final double[] Z = { .62, .747, .87 };

    /** Groups of four consecutive vertices, in native NEW_ENTITY winding order. */
    interface Sink {
        void vertex(float x, float y, float z, int argb);
    }

    static double smooth(double v) {
        v = clamp(v, 0, 1);
        return v * v * (3 - 2 * v);
    }

    /** Read-only cinematic time. The last frame continues into the combat clock. */
    static double unfold(double tick, int band) {
        double start = OPEN + 11 * (2 - band);
        return smooth((tick - start) / (SETTLE - start));
    }

    static double angle(int band, double time) {
        return SPEED[band] * time + (band == 1 ? PI / 8 : 0);
    }

    /** Integrate the speed change instead of multiplying an absolute angle on a cast edge. */
    static final class Motion {
        final Matrix4f local = new Matrix4f();
        private double previous = Double.NaN;
        private int detail = -1;
        double time, charge, cinematic = -1;

        void sample(double age, double scene, boolean powered) {
            if (!Double.isFinite(age) || !Double.isFinite(scene)) return;
            if (scene >= 0) {
                // Server metadata may briefly trail the last interpolated sample.
                cinematic = max(cinematic, min(scene, 400));
                double t = max(0, cinematic - OPEN), f = min(1, t / 40);
                time = 40 * (f*f*f - .5*f*f*f*f) + max(0, t - 40);
                charge = 0;
            } else if (!Double.isFinite(previous)) {
                time = age;
                charge = powered ? 1 : 0;
            } else {
                cinematic = -1;
                // A stale partial frame must never reset the accumulated phase to entity age.
                double dt = age - previous;
                if (dt < 0) {
                    if (dt < -2) previous = age;
                    return;
                }
                double target = powered ? 1 : 0;
                double decay = exp(-dt / 5);
                time += dt + 1.25 * (target * dt + (charge - target) * 5 * (1 - decay));
                charge = target + (charge - target) * decay;
            }
            previous = age;
        }

        int detail(double distanceSquared, int setting) {
            int q = quality(distanceSquared,setting);
            // Step down at 24/48. On return, wait one block before promoting detail.
            if (detail == 0 && q > 0 && distanceSquared >= 47*47) q = 0;
            else if (detail >= 0 && detail < 2 && q == 2 && distanceSquared >= 23*23) q = 1;
            return detail = q;
        }
    }

    // 0 minimal, 1 reduced, 2 full detail. Particle settings are a ceiling, never a floor.
    static int quality(double distanceSquared, int setting) {
        if (!Double.isFinite(distanceSquared) || distanceSquared < 0 || distanceSquared >= RANGE*RANGE) return -1;
        return min(clamp(setting, 0, 2), distanceSquared < 24*24 ? 2 : distanceSquared < 48*48 ? 1 : 0);
    }

    private record V(double x, double y, double z, int color, double u, double v) {}
    private static final V[][][] BANDS = new V[3][3][];
    private static final V[] CRYSTAL;
    static {
        String path = "/assets/shenronvoid/models/vfx/skills/sovereign_wheel.bin.gz";
        try (var stream = SovereignWheelMesh.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing " + path);
            try (var data = new DataInputStream(new GZIPInputStream(stream))) {
                for (var level : BANDS)
                    for (int band = 0; band < level.length; band++) level[band] = group(data);
                CRYSTAL = group(data);
                if (data.read() != -1) throw new IOException("Unexpected wheel model data");
            }
        } catch (IOException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    // Each group contains a big-endian count followed by XYZ, packed ARGB and two flow coordinates.
    private static V[] group(DataInputStream data) throws IOException {
        int count = data.readInt();
        if (count <= 0 || count > 65536 || count % 4 != 0) throw new IOException("Invalid wheel group");
        var vertices = new V[count];
        for (int i = 0; i < count; i++)
            vertices[i] = new V(data.readFloat(), data.readFloat(), data.readFloat(), data.readInt(),
                    data.readFloat(), data.readFloat());
        return vertices;
    }

    // In rear and grazing views only, fade foreground ornament over the projected body.
    // cx, cy, cz are the camera origin expressed in the same bone space as the mesh.
    static double clearance(double x,double y,double z,double cx,double cy,double cz) {
        // Only dim when the ornament is between the eye and the character.
        // The old hard cutoff at cz=0 popped as the camera crossed the side.
        if (cz<=-1.25) return 1;
        double vx=x-cx, vz=z-cz;
        double ahead=-(x*vx+z*vz);
        if (ahead<=0) return 1;
        double t=ahead/max(.0001,vx*vx+vz*vz);
        double px=x+t*vx, pz=z+t*vz, py=y+t*(y-cy);
        if (py<-.12 || py>2.47) return 1;
        double width=.315+.205*smooth((py-.68)/.26)*(1-smooth((py-1.48)/.18));
        double fade=smooth((px*px+pz*pz-width*width)/.135);
        double vertical=smooth((py+.12)/.19)*(1-smooth((py-2.28)/.19));
        return 1-.975*(1-fade)*vertical*smooth((cz+1.25)/1.50)*smooth(ahead/.16);
    }

    private static int tint(int color, double pulse, double power, double visibility) {
        double light=clamp(.74*pulse+.22*power,0,1);
        int r=(color>>16)&255, g=(color>>8)&255, b=color&255;
        int a=(int)(min(255,(color>>>24)*(.88+.55*pulse+.23*power))*visibility);
        return (a<<24) | ((r+(int)((255-r)*light))<<16)
                | ((g+(int)((255-g)*light))<<8) | (b+(int)((255-b)*light));
    }

    private static void emit(Sink sink,V[] mesh,Matrix4f m,double flow,double power,
                             double alpha, double cx,double cy,double cz) {
        double c=cos(flow), s=sin(flow);
        for (V p : mesh) {
            double x=m.m00()*p.x+m.m10()*p.y+m.m20()*p.z+m.m30();
            double y=m.m01()*p.x+m.m11()*p.y+m.m21()*p.z+m.m31();
            double z=m.m02()*p.x+m.m12()*p.y+m.m22()*p.z+m.m32();
            // Three moving caustics following the engraved strokes. No per-vertex trig.
            double w=max(0,p.u*c+p.v*s);
            w*=w; w*=w; w*=w;
            int color=tint(p.color,w,power,alpha*clearance(x,y,z,cx,cy,cz));
            sink.vertex((float)x,(float)y,(float)z,color);
        }
    }

    static void draw(Sink sink, Motion motion, double cinematic, double distanceSquared,
                     int setting, double cx, double cy, double cz) {
        int q=motion.detail(distanceSquared,setting);
        if (q<0 || cinematic>=0 && cinematic<=OPEN) return;
        double time=motion.time, boost=motion.charge;
        double opacity=1-smooth((sqrt(distanceSquared)-80)/16);
        // Yield to the existing rebirth compression and return with its release wave.
        if (cinematic>=0) opacity*=1-.70*smooth((cinematic-349)/27)*(1-smooth((cinematic-380)/20));
        Matrix4f m=motion.local;
        for (int i=0; i<3; i++) {
            double open=cinematic<0 ? 1 : unfold(cinematic,i);
            // No 8-bit alpha can survive below this point. In particular, tiny
            // opening crystals can otherwise collapse to a point in the GPU buffer.
            if (opacity*open < 1.0/255) continue;
            double tiltX=i==0 ? .065 : i==1 ? -.172 : .211+.045*sin(time*.047);
            double tiltY=i==0 ? -.043 : i==1 ? .109 : -.15+.044*cos(time*.042);
            double rise=i==2 ? .022*sin(.048*time) : 0;
            double scale=(.24+.76*open)*(i==2 ? 1+.018*sin(.062*time) : 1);
            m.translation(0,(float)(HEIGHT+rise),(float)(BACK+Z[i]))
                    .rotateYXZ((float)tiltY,(float)tiltX,(float)IEEEremainder(angle(i,time),TAU)).scale((float)scale);
            emit(sink,BANDS[q][i],m,(i==1?-.089:.073)*time+i*1.7,boost,opacity*open,cx,cy,cz);
        }
        double open=cinematic<0 ? 1 : unfold(cinematic,0);
        if (opacity*open < 1.0/255) return;
        // Independent inclinations, axial spin and precession. Opposite pairs stay balanced.
        int shards=q==2 ? 8 : q==1 ? 6 : 4;
        for (int i=0;i<shards;i++) {
            int pair=i/2;
            double phase=pair*PI/4+(i%2)*PI;
            double a=phase+time*(pair%2==0 ? .012+pair*.002 : -.013-pair*.002);
            double r=(.24+.76*open)*((pair%2==0 ? 1.332 : 1.02)+.028*sin(.059*time+phase));
            double z=BACK+.754+.185*sin(a*2+pair*1.42)+.038*cos(time*.021+phase);
            m.translation((float)(r*cos(a)),(float)(HEIGHT+r*sin(a)),(float)z)
                    .rotateZ((float)IEEEremainder(a+.22*sin(time*.04+i),TAU)).rotateX((float)IEEEremainder(time*.076+phase,TAU))
                    .scale((float)(open*(pair%2==0?1:.75)));
            emit(sink,CRYSTAL,m,time*.117+phase,boost,opacity*open,cx,cy,cz);
        }
    }
}
