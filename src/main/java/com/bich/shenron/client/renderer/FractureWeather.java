package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FracturePacket.DebrisContact;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.PhenomenonRules;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import static com.bich.shenron.client.renderer.CosmicMesh.*;
import static com.bich.shenron.client.renderer.CosmicMesh.Map.*;
import static com.bich.shenron.client.renderer.PhenomenonPresentation.State;
import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class FractureWeather {
    private static final int LIMIT = 512, GRID = 17, MID = GRID / 2;
    private static final Grain[] GRAINS = new Grain[LIMIT];
    private static final Frame UP_FRAME = Frame.facing(UP);
    private static int used;

    private enum Motion { DROP, CHIP, WET }

    private static final class Grain {
        State scene;
        Motion type;
        Vec3 previous, point, velocity;
        double size, spin;
        int age, life, dye, bounces;
        Direction face;
        boolean anchored;

        void reset(State owner, Motion kind, Vec3 position, Vec3 travel, double size, int ticks, int tint, double spin) {
            scene = owner;
            type = kind;
            previous = point = position;
            velocity = travel;
            this.size = size;
            this.spin = spin;
            age = bounces = 0;
            life = ticks;
            dye = tint;
            face = Direction.UP;
            anchored = false;
        }
    }

    /** Ground samples stay fixed in world space between tick updates. */
    static final class Columns {
        final Vec3[] floor = new Vec3[GRID * GRID];
        final boolean[] clear = new boolean[GRID * GRID];
        int updated = -100;
        double step;

        void sample(ClientLevel level, State state) {
            if (state.age - updated < 10) return;
            updated = state.age;
            var origin = state.event.origin();
            int stage = PhenomenonRules.stage(state.event.energyMask());
            double radius = weatherRadius(stage);
            step = radius / MID;
            for (int z = 0; z < GRID; z++) for (int x = 0; x < GRID; x++) {
                var probe = origin.add((x - MID) * step, 9, (z - MID) * step);
                int i = z * GRID + x;
                double height = floor(level, probe, 23);
                floor[i] = Double.isFinite(height) ? new Vec3(probe.x, height, probe.z) : null;
                clear[i] = floor[i] != null && fogColumn(level, origin, floor[i], height, stage);
            }
        }
    }

    private FractureWeather() {}

    static void clear() {
        while (used > 0) GRAINS[--used].scene = null;
    }

    private static Grain add(State state, Motion mode, Vec3 at, Vec3 travel, double size, int life, int dye, double spin) {
        return add(state,mode,at,travel,size,life,dye,spin,false);
    }

    private static Grain add(State state, Motion mode, Vec3 at, Vec3 travel, double size, int life,
                             int dye, double spin, boolean contact) {
        int cap = Math.min(LIMIT-24, Math.max(68, PhenomenonPresentation.budget() / 3)) + (contact ? 24 : 0);
        if (used >= cap) return null;
        var grain = GRAINS[used];
        if (grain == null) GRAINS[used] = grain = new Grain();
        used++;
        grain.reset(state, mode, at, travel, size, life, dye, spin);
        return grain;
    }

    static void contact(ClientLevel level, State state, DebrisContact hit) {
        if (!level.hasChunkAt(BlockPos.containing(hit.position()))) return;
        Vec3 normal = Vec3.atLowerCornerOf(hit.face().getNormal());
        Vec3 source = hit.position().subtract(normal.scale(.041));
        var material = StrikeSurface.at(level, source.add(0, .041, 0));
        var frame = Frame.facing(normal);
        boolean hot = molten(state.event.kind());
        int count = CinematicMaterials.reduced() ? 4 : 9;
        for (int i = 0; i < count; i++) {
            double angle = i * GOLDEN + noise(state.seed, hit.lane() * 19+i);
            var velocity = frame.point(Vec3.ZERO,Math.cos(angle)*.14,Math.sin(angle)*.14,.13+noise(state.seed,i)*.23);
            add(state,Motion.CHIP,hit.position().add(normal.scale(.077)),velocity,
                    .10+.14*noise(state.seed+hit.lane(),i),24+i%8,hot ? 0xff9a64 : material.materialColor,angle,true);
        }
    }

    static void spawn(ClientLevel level, State s, Vec3 eye) {
        if (s.gain < .004) return;
        var event = s.event;
        var kind = event.kind();
        var origin = event.origin();
        int stage = PhenomenonRules.stage(event.energyMask());
        int clock = s.age;
        if (kind == Kind.VOID_FOG) s.columns.sample(level,s);
        if (kind == Kind.BLACK_RAIN) {
            if (clock < LEAD_TICKS * .42 || horizontal(eye, origin) > weatherRadius(stage) + 20) return;
            int count = CinematicMaterials.reduced() ? 5 : Math.min(15, 7 + PhenomenonPresentation.budget() / 290);
            for (int i = 0; i < count; i++) {
                int key = clock * 211 + i * 4;
                double angle = noise(s.seed,key)*Math.TAU, r = 17 * Math.sqrt(noise(s.seed,key+1));
                var near = eye.add(Math.cos(angle)*r,0,Math.sin(angle)*r);
                if (horizontal(near, origin) > weatherRadius(stage) || !level.hasChunkAt(BlockPos.containing(near))) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(near.x),(int)Math.floor(near.z));
                if (Math.abs(top-origin.y)>15) continue;
                var spawn = new Vec3(near.x,top+8+noise(s.seed,key+3)*7,near.z);
                Vec3 flow = wind(s.seed,clock,spawn);
                add(s, Motion.DROP, spawn, new Vec3(flow.x*.35,-1.06-noise(s.seed,key+2)*.44,flow.z*.35),
                        .54+noise(s.seed,key+3)*.62,26,0xd1a7f2,angle);
            }
            return;
        }
        if (clock % 4 != 0) return;
        int count = switch (kind) {
            case DUST, HELLFIRE_STORM -> 6 + stage;
            case TREMOR, VOID_HEARTBEAT, REALITY_COLLAPSE, NETHER_CEILING_FRACTURE -> 3 + stage;
            default -> 0;
        };
        if (CinematicMaterials.reduced()) count = Math.min(3,count);
        for (int i = 0; i < count; i++) {
            int key = clock * 89 + i;
            double a = i*GOLDEN + noise(s.seed,key)*Math.TAU;
            double radius = switch (kind) {
                case VOID_HEARTBEAT, REALITY_COLLAPSE -> {
                    int t = clock - pulse(kind,event.duration());
                    yield Math.clamp((t >= SECOND_BEAT ? t - SECOND_BEAT : t) * SPEED, 0, MAX_WAVE);
                }
                case TREMOR -> Math.min(13,tremorFront(clock));
                default -> 2 + noise(s.seed,key+54)*(kind == Kind.DUST ? 25 : 7);
            };
            Vec3 sample = origin.add(Math.cos(a)*radius, 4, Math.sin(a)*radius);
            double y = floor(level,sample,14);
            if (kind == Kind.NETHER_CEILING_FRACTURE && !event.phenomenon().tracks().isEmpty()) {
                var track = event.phenomenon().tracks().get(i % event.phenomenon().tracks().size());
                if (clock > impact(track) || !ceilingSource(level,track.from())) continue;
                sample = track.from().add(0,-.13,0);
            } else {
                if (!Double.isFinite(y) || sample.distanceToSqr(eye)>65*65) continue;
                sample = new Vec3(sample.x,y+.12,sample.z);
            }
            Vec3 drift = wind(s.seed,clock,sample);
            double lift = kind == Kind.NETHER_CEILING_FRACTURE ? -.055 : .13 + .19*noise(s.seed,key+8);
            int dye = StrikeSurface.at(level,sample).materialColor;
            add(s,Motion.CHIP,sample,new Vec3(drift.x*.19,lift,drift.z*.19),.075+noise(s.seed,key+5)*.18,
                    23 + i % 8,dye,a);
        }
    }

    static void tick(ClientLevel level, Vec3 eye) {
        for (int i = used-1; i >= 0; i--) {
            var g = GRAINS[i];
            if (g.scene.retired || ++g.age >= g.life || !step(level,g,eye)) {
                g.scene = null;
                GRAINS[i] = GRAINS[--used];
                GRAINS[used] = g;
            }
        }
    }

    private static boolean step(ClientLevel level, Grain g, Vec3 eye) {
        if (g.point.distanceToSqr(eye) > 103*103 || !level.hasChunkAt(BlockPos.containing(g.point))) return false;
        if (g.anchored) return true;
        g.previous = g.point;
        if (g.type == Motion.CHIP) {
            var flow = wind(g.scene.seed,g.scene.age,g.point);
            g.velocity = g.velocity.scale(.946).add(flow.x*.018,-.041,flow.z*.018);
            if (g.scene.event.kind() == Kind.HELLFIRE_STORM) {
                var origin = g.scene.event.origin();
                var axis = vortex(origin,g.scene.seed,g.scene.age,Math.max(0,g.point.y-origin.y));
                var d = axis.subtract(g.point).normalize();
                g.velocity = g.velocity.add(d.x*.065-d.z*.09,.083,d.z*.065+d.x*.09);
            }
        }
        var next = g.point.add(g.velocity);
        if (!loaded(level,g.point,next)) return false;
        var hit = level.clip(new ClipContext(g.point,next,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) {
            g.point = next;
            return true;
        }
        var normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        if (g.type == Motion.DROP) {
            Vec3 at = hit.getLocation().add(normal.scale(.018));
            StrikeSurface material = StrikeSurface.at(level,hit.getLocation().subtract(normal.scale(.045)).add(0,.042,0));
            var owner = g.scene;
            var frame = Frame.facing(normal);
            for (int i = 0; i < 2; i++) {
                double angle = g.spin + i * 2.39;
                var velocity = frame.point(Vec3.ZERO,Math.cos(angle)*.086,Math.sin(angle)*.086,.13+i*.04);
                add(owner,Motion.CHIP,at.add(normal.scale(.037)),velocity,.067,8,material.wetColor(),angle);
            }
            g.reset(owner,Motion.WET,at,Vec3.ZERO,material == StrikeSurface.WATER ? .69 : .42,
                    material == StrikeSurface.WOOD ? 52 : material == StrikeSurface.WATER ? 19 : 37,material.wetColor(),g.spin);
            g.face = hit.getDirection();
            g.anchored = true;
            PhenomenonPresentation.rainContact(level,owner,at,eye,material);
            return true;
        }
        g.point = hit.getLocation().add(normal.scale(.029));
        g.velocity = g.velocity.subtract(normal.scale(1.36*g.velocity.dot(normal))).scale(.62);
        g.anchored = ++g.bounces >= 2 || g.velocity.lengthSqr() < .012;
        return true;
    }

    static void draw(PoseStack pose, ClientLevel level, Vec3 eye, double partial) {
        var rain = world(pose,OIL_RAIN);
        for (int i = 0; i < used; i++) {
            var g = GRAINS[i];
            if (g.type != Motion.DROP || g.point.distanceToSqr(eye) > 76*76) continue;
            var at = g.previous.lerp(g.point,partial);
            tube(rain,new Vec3[]{at.subtract(g.velocity.scale(g.size)),at},.049,4,1,tint(alpha(g,partial)*.83,g.dye));
        }
        var rock = world(pose,BASALT_CHIP);
        for (int i = 0; i < used; i++) {
            var g = GRAINS[i];
            if (g.type != Motion.CHIP || g.point.distanceToSqr(eye) > 76*76) continue;
            prism(rock,UP_FRAME,g.previous.lerp(g.point,partial),g.size,g.spin+g.age*.138,tint(alpha(g,partial),g.dye));
        }
        int left = CinematicMaterials.reduced() ? 15 : 38;
        for (int i = used-1; i >= 0 && left > 0; i--) {
            var g = GRAINS[i];
            if (g.type != Motion.WET || g.point.distanceToSqr(eye) > 42*42) continue;
            double f = (g.age+partial)/g.life;
            int color = tint(alpha(g,partial)*.8,g.dye);
            if (g.face == Direction.UP) TerrainDecals.ground(pose,level,g.point,g.size*(.72+f*.70),WET_STONE,color);
            else if (i%3 == 0) TerrainDecals.face(pose,level,g.point,g.face,WET_STONE,color);
            left--;
        }
    }

    private static double alpha(Grain grain, double partial) {
        return (grain.scene.retired ? 0 : Math.max(.22,grain.scene.gain)) * (1-smooth((grain.age+partial)/grain.life,.52,1));
    }

    static void volume(PoseStack pose, ClientLevel level, State state, Vec3 eye, double age, double gain, boolean detail) {
        switch (state.event.kind()) {
            case VOID_FOG -> fog(pose,state,eye,age,gain,detail);
            case DUST -> dust(pose,level,state,eye,age,gain,detail);
            case BLACK_RAIN -> rainCanopy(pose,state,age,gain,detail);
            default -> { }
        }
    }

    static int detail(boolean nearby) {
        if (!nearby || CinematicMaterials.reduced()) return 0;
        return com.bich.shenron.world.altar.CovenantClientConfig.VISUAL_QUALITY.get().ordinal();
    }

    private static void fog(PoseStack pose, State state, Vec3 eye, double age, double gain, boolean detail) {
        var grid = state.columns;
        int layers = 3 + detail(detail);
        var out = world(pose,FOG_VOLUME);
        var origin = state.event.origin();
        int stage = PhenomenonRules.stage(state.event.energyMask());
        var drift = wind(state.seed,age,origin).scale(age*.005);
        for (int layer = layers - 1; layer >= 0; layer--) {
            double fraction = (layer+.33) / layers;
            for (int z = 0; z < GRID - 1; z++) for (int x = 0; x < GRID - 1; x++) {
                int i = z*GRID+x;
                if (!grid.clear[i] || !grid.clear[i+1] || !grid.clear[i+GRID] || !grid.clear[i+GRID+1]) continue;
                Vec3 a = grid.floor[i], b = grid.floor[i+1], c = grid.floor[i+GRID+1], d = grid.floor[i+GRID];
                if (Math.abs(a.y-c.y)>2.1 || Math.abs(b.y-d.y)>2.1 || a.distanceToSqr(eye)>85*85) continue;
                double depth = smooth(horizontal(a,eye),.8,3.4)
                        * (1-smooth(horizontal(a,origin),weatherRadius(stage)*.78,weatherRadius(stage)));
                if (depth < .01) continue;
                double u=(a.x-origin.x)*.073 - drift.x, v=(a.z-origin.z)*.073-drift.z;
                double supply = .55 + .45*noise(state.seed,i+layer*137);
                quad(out,fogPoint(a,state,stage,age,fraction),fogPoint(b,state,stage,age,fraction),
                        fogPoint(c,state,stage,age,fraction),fogPoint(d,state,stage,age,fraction),
                        u,v,u+grid.step*.073,v+grid.step*.073,tint(gain*depth*supply*(.66-fraction*.23), detail ? 0x6e648e : 0x635580));
            }
        }
        for (int i = 0; i < (detail ? 3 : 1); i++) {
            int index = 28 + (int)(noise(state.seed,391+i) * (GRID*GRID-56));
            var at = grid.floor[index];
            if (!grid.clear[index] || at == null || at.distanceToSqr(eye) < 28 || at.distanceToSqr(eye) > 46*46) continue;
            double beat = age * .021 + i*2.4;
            double fade = smooth(Math.sin(beat),.31,.91) * (1-smooth(eye.distanceTo(at),23,43));
            if (fade > .08) {
                double facing = noise(state.seed,i+310) * Math.TAU;
                FractureAssets.model(pose,FractureAssets.WHISPER,at,.85+.24*i,facing,0,age,
                        gain*fade*.47,0x514265,.18,net.minecraft.client.renderer.LightTexture.pack(6,7));
            }
        }
    }

    private static Vec3 fogPoint(Vec3 floor, State state, int stage, double age, double fraction) {
        double height=fogHeight(stage,age,state.seed,floor.x,floor.z);
        return floor.add(0,.11+height*fraction,0);
    }

    private static void dust(PoseStack pose, ClientLevel level, State state, Vec3 eye, double age, double gain, boolean detail) {
        Vec3 origin = state.event.origin();
        int stage = PhenomenonRules.stage(state.event.energyMask());
        double t = age/state.event.duration();
        Vec3 wind = wind(state.seed,age,origin).multiply(1,0,1).normalize();
        Vec3 across = wind.cross(UP);
        var center = origin.add(wind.scale(-56 + 92*smooth(t,0,.89)));
        if (eye.distanceToSqr(center)>135*135) return;
        int tint = level.dimension() == Level.NETHER ? 0x916758 : level.dimension() == Level.END ? 0x9782b3
                : StrikeSurface.at(level, origin) == StrikeSurface.SAND ? 0xd7ad70 : 0xa88a70;
        int lod = detail(detail);
        int layers = 2 + lod, cols = 8 + 2*lod, rows = 3 + Math.min(2,lod);
        double width = 30 + stage*6, height = 12+stage*3;
        var out = world(pose,DUST_VOLUME);
        for (int l = layers-1; l>=0; l--) {
            Vec3 base = center.subtract(wind.scale(l*6.1));
            Vec3[] strip = new Vec3[cols+1];
            for (int x=0;x<=cols;x++) {
                double u=(double)x/cols;
                Vec3 search=base.add(across.scale((2*u-1)*width)).add(wind.scale(Math.sin(u*10+age*.035+l)*4));
                double y=floor(level,search.add(0,11,0),26);
                if (!Double.isFinite(y) || Math.abs(y-origin.y)>12) continue;
                strip[x]=new Vec3(search.x,y+.06,search.z);
            }
            for (int x=0;x<cols;x++) for (int y=0;y<rows;y++) {
                Vec3 a=strip[x], b=strip[x+1];
                if (a==null||b==null||Math.abs(a.y-b.y)>4.5) continue;
                double u=(double)x/cols,s=(double)(x+1)/cols,v=(double)y/rows,w=(double)(y+1)/rows;
                double local = smooth(horizontal(eye,a),1.1,7.2);
                double density = gain*local*(.88-l*.105);
                Vec3 pa=dustPoint(a,wind,height,u,v), pb=dustPoint(b,wind,height,s,v);
                Vec3 pc=dustPoint(b,wind,height,s,w), pd=dustPoint(a,wind,height,u,w);
                double scroll=age*.0042+l*.29;
                int ca=dustDye(strip,x,u,v,density,tint), cb=dustDye(strip,x+1,s,v,density,tint);
                int cc=dustDye(strip,x+1,s,w,density,tint), cd=dustDye(strip,x,u,w,density,tint);
                out.vertex(pa,u*1.67+scroll,v,ca);
                out.vertex(pb,s*1.67+scroll,v,cb);
                out.vertex(pc,s*1.67+scroll,w,cc);
                out.vertex(pa,u*1.67+scroll,v,ca);
                out.vertex(pc,s*1.67+scroll,w,cc);
                out.vertex(pd,u*1.67+scroll,w,cd);
            }
        }
    }

    private static int dustDye(Vec3[] strip, int i, double u, double height, double density, int dye) {
        boolean broken = i > 0 && strip[i-1] == null || i+1 < strip.length && strip[i+1] == null;
        double edge = broken ? .06 : smooth(u,0,.15)*smooth(1-u,0,.15);
        return tint(density * edge * (1-smooth(height,.56,1)),dye);
    }

    private static Vec3 dustPoint(Vec3 base, Vec3 wind, double tall, double u,double v) {
        return base.add(wind.scale(2.7 + 4.9*v*v + 2.6*Math.sin(u*19+v*5))).add(0,tall*v*(.71+.34*Math.sin(Math.PI*u)+.11*Math.sin(u*18)),0);
    }

    private static void rainCanopy(PoseStack pose, State state, double age, double gain, boolean detail) {
        var out=world(pose,STORM);
        Vec3 origin=state.event.origin();
        int lod=detail(detail);
        int n=5+lod, depth=2+lod;
        for (int i=depth-1;i>=0;i--) {
            Vec3 flow=wind(state.seed+i,age,origin).scale(age*(.042+i*.016));
            Vec3 center=origin.add(flow.x,19+i*7,flow.z);
            double size=31+i*11;
            for (int z=0;z<n;z++) for (int x=0;x<n;x++) {
                double u=(double)x/n,v=(double)z/n,a=(double)(x+1)/n,b=(double)(z+1)/n;
                quad(out,cloud(center,size,u,v),cloud(center,size,a,v),cloud(center,size,a,b),cloud(center,size,u,b),
                        u,v,a,b,tint(gain*(.92-i*.14),0x726480));
            }
        }
    }

    private static Vec3 cloud(Vec3 center,double size,double u,double v) {
        double x=u*2-1,z=v*2-1;
        return center.add(x*size,5*(1-x*x-z*z)+2.4*Math.sin(u*8)*Math.sin(v*9),z*size);
    }
}