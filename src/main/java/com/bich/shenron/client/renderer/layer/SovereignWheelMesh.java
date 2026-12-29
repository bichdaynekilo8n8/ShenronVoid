package com.bich.shenron.client.renderer.layer;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import static java.lang.Math.*;

/**
 * Phase 5 back ornament in posed body space (16 model pixels per block).
 * Bake the calligraphy and bevels once. A frame only transforms the cached vertices.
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
    private static final int PEARL = 0xdfedf3ff, ICE = 0xbfacbcff, LILAC = 0xc5c691ff,
            AMETHYST = 0xac9255fb, INK = 0x83552d9d, LIGHT = 0xf8fcfbff, AURA = 0x367d44ff;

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
    // Local 3x5 grids, each digit pair is one stroke on a different carved glyph.
    private static final String[] GLYPHS = {
            "26 6A AE 08 84", "04 4A AC AE", "2C C4 48 8E", "04 42 4A 8C CE",
            "08 84 46 6E", "26 68 84 4C", "04 48 8C 84 AE", "0A A4 42 A8 8E",
            "0C 48 8A AE", "26 64 48 8E EC", "04 4C C8 86", "06 62 6A AC AE"
    };

    private static final V[][][] BANDS = new V[3][3][];
    private static final V[] CRYSTAL;
    static {
        for (int q = 0; q < 3; q++) {
            BANDS[q][0] = dial(q);
            BANDS[q][1] = lattice(q);
            BANDS[q][2] = iris(q);
        }
        CRYSTAL = crystal();
    }

    /** Temporary builder, only used at class initialization. */
    private static final class Builder {
        private final List<V> vertices = new ArrayList<>();
        private double c = 1, s;
        void sector(double a) { c = cos(a); s = sin(a); }
        V point(double x, double y, double z, int color) {
            double px = c*x - s*y, py = s*x + c*y;
            double a = 3 * atan2(py, px);
            return new V(px, py, z, color, cos(a), sin(a));
        }
        V polar(double r, double a, double z, int tint) {
            return point(r*cos(a), r*sin(a), z, tint);
        }
        void triangle(V a, V b, V c) {
            // Split the opposite edge, not a duplicated corner. Both hardware
            // triangles have nonzero area and a usable tangent basis in Iris.
            V mid = new V((b.x+c.x)*.5,(b.y+c.y)*.5,(b.z+c.z)*.5,
                    (b.color & c.color) + (((b.color ^ c.color) & 0xfefefefe) >>> 1),
                    (b.u+c.u)*.5,(b.v+c.v)*.5);
            quad(a,b,mid,c);
        }
        void quad(V a, V b, V c, V d) {
            vertices.add(a); vertices.add(b); vertices.add(c); vertices.add(d);
        }
        void arc(double radius, double width, double a, double span, int n, double z, int color) {
            V outer = polar(radius + width*.5, a, z, color);
            V inner = polar(radius - width*.5, a, z, color);
            for (int i=1; i<=n; i++) {
                double t = a + span*i/n;
                V out = polar(radius + width*.5, t, z, color);
                V in = polar(radius - width*.5, t, z, color);
                quad(inner, outer, out, in);
                outer = out;
                inner = in;
            }
        }
        void line(double x, double y, double xx, double yy, double width, int color) {
            double d = width * .5 / hypot(xx-x, yy-y);
            double dx = (y-yy)*d, dy = (xx-x)*d;
            quad(point(x+dx,y+dy,0,color), point(x-dx,y-dy,0,color),
                    point(xx-dx,yy-dy,0,color), point(xx+dx,yy+dy,0,color));
        }
        // Hollow lozenge with a luminous inset.
        void seal(double r, double height, double width, double stroke, int color) {
            line(r-height,0,r,-width,stroke,color);
            line(r,-width,r+height,0,stroke,color);
            line(r+height,0,r,width,stroke,color);
            line(r,width,r-height,0,stroke,color);
            quad(point(r-height*.5,0,.003,LILAC),point(r,-width*.5,.003,AMETHYST),
                    point(r+height*.5,0,.003,LIGHT),point(r,width*.5,.003,LILAC));
        }
        V[] bake() { return vertices.toArray(V[]::new); }
    }

    private static void inscription(Builder b, int id) {
        String glyph = GLYPHS[id % GLYPHS.length];
        for (int i=0; i<glyph.length(); i+=3) {
            int p = Character.digit(glyph.charAt(i),16), q = Character.digit(glyph.charAt(i+1),16);
            b.line(1.179-(p/3)*.021, (p%3-1)*.031, 1.179-(q/3)*.021, (q%3-1)*.031,
                    .0095, id%3==0 ? LIGHT : PEARL);
        }
    }

    private static V[] dial(int quality) {
        Builder b = new Builder();
        int n = quality==2 ? 96 : quality==1 ? 64 : 32;
        b.arc(1.211, .016, 0, TAU, n, 0, PEARL);
        if (quality>0) {
            b.arc(1.136,.127,0,TAU,n,.012,0x48290e60);
            b.arc(1.064,.011,0,TAU,n,-.004,LILAC);
        }
        if (quality==2) b.arc(1.211,.049,0,TAU,n,.006,AURA);
        for (int i=0; i<12; i++) {
            b.sector(i*TAU/12);
            boolean cardinal = i%3==0;
            double tip = cardinal ? 1.43 : 1.326;
            V peak = b.point(tip,0,0,LIGHT), ridge = b.point(1.243,0,-.038,PEARL);
            V left = b.point(1.19,-.044,0,AMETHYST), right = b.point(1.19,.044,0,LILAC);
            b.triangle(left,peak,ridge);
            b.triangle(ridge,peak,right);
            b.triangle(left,ridge,right);
            if (quality==0) continue;
            b.seal(1.14,.084,.047,.011,cardinal ? LIGHT : ICE);
            b.arc(1.248,.009,.066,TAU/12-.132,quality==2 ? 6 : 4,.017,ICE);
            if (quality==2) {
                for (int side : new int[]{-1,1}) {
                    b.line(1.225,side*.105,tip-.054,0,.008,LILAC);
                    b.line(1.078,side*.094,1.137,side*.05,.009,ICE);
                }
                for (int j=1; j<=5; j++) {
                    b.sector((i+j/6.0)*TAU/12);
                    b.line(1.254,0,j==3?1.29:1.271,0,.009,PEARL);
                }
                for (int j=0;j<3;j++) {
                    b.sector((i+.25+.25*j)*TAU/12);
                    inscription(b,i*3+j);
                }
            } else {
                b.sector((i+.5)*TAU/12);
                inscription(b,i);
            }
        }
        return b.bake();
    }

    private static V[] lattice(int quality) {
        Builder b = new Builder();
        int n = quality==2 ? 72 : quality==1 ? 48 : 32;
        b.arc(.925,.022,0,TAU,n,.003,AMETHYST);
        if (quality>0) b.arc(.925,.052,0,TAU,n,.009,AURA);
        for (int i=0; i<8; i++) {
            b.sector(i*TAU/8);
            b.arc(.975,.012,.055,TAU/8-.11, n/8,0,ICE);
            if (quality==0) continue;
            b.seal(.948,.101,.059,.012,LIGHT);
            for (int sign : new int[]{-1,1}) {
                b.line(.957,sign*.047,.796,sign*.330,.012,PEARL);
                if (quality==2) {
                    b.line(.874,sign*.020,.895,sign*.370,.009,LILAC);
                    b.line(.815,sign*.116,.874,sign*.020,.009,ICE);
                }
            }
        }
        return b.bake();
    }

    private static V[] iris(int quality) {
        Builder b = new Builder();
        int n = quality==2 ? 12 : quality==1 ? 8 : 5;
        for (int i=0; i<6; i++) {
            b.sector(i*TAU/6);
            b.arc(.724,.029,.061,TAU/6-.122,n,-.006,LILAC);
            if (quality>0) {
                b.arc(.763,.009,.10,.68,n,.012,PEARL);
                b.arc(.724,.065,.07,.89,n,.007,AURA);
                b.seal(.723,.071,.046,.009,PEARL);
            }
            if (quality==2) {
                b.arc(.68,.008,.39,.51,7,.012,ICE);
                for (int j=1;j<=4;j++) b.arc(.777,.014,.8+j*.04,.018,1,0,LIGHT);
            }
        }
        return b.bake();
    }

    private static V[] crystal() {
        Builder b = new Builder();
        V tip = b.point(.131,0,0,LIGHT), tail = b.point(-.091,0,0,AMETHYST);
        int[] colors = {ICE,LIGHT,LILAC,INK,AMETHYST,PEARL};
        for (int i=0; i<6; i++) {
            double a=i*TAU/6, t=(i+1)*TAU/6;
            V p=b.point(0,.043*cos(a),.043*sin(a),colors[i]);
            V q=b.point(0,.043*cos(t),.043*sin(t),colors[(i+1)%6]);
            b.triangle(tip,p,q);
            b.triangle(tail,q,p);
        }
        return b.bake();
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
