package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.FracturePacket.Track;
import com.bich.shenron.world.fracture.PhenomenonRules;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.CosmicMesh.*;
import static com.bich.shenron.client.renderer.CosmicMesh.Map.*;
import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class OverworldPhenomenaRenderer {
    private static final int MOLTEN = 0xffbb71;
    private OverworldPhenomenaRenderer() {}

    static double envelope(double age, double duration) {
        return smooth(age,0,duration*.18)*(1-smooth(age,duration*.64,duration));
    }

    static double shake(Kind kind, double age) {
        if (kind == Kind.RETURN) return .18 * com.bich.shenron.world.fracture.FractureTimeline.heartbeat(age)
                + .35 * com.bich.shenron.world.fracture.FractureTimeline.pulse(age, 1300)
                + .66 * smooth(age,1498,1504)*(1-smooth(age,1505,1556));
        double first = smooth(age, 4, 23) * (1 - smooth(age, 58, 93));
        double aftershock = smooth(age, 91, 103) * (1 - smooth(age, 112, 136));
        return (first + aftershock * .38) * (.52 + .48 * Math.sin(age * 1.27) * Math.sin(age * 1.27));
    }

    static void draw(PoseStack p, ClientLevel level, Effect e, PhenomenonPresentation.State state,
                     Vec3 eye, double age, double gain, boolean detail) {
        int stage = PhenomenonRules.stage(e.energyMask());
        switch (e.kind()) {
            case TREMOR -> tremor(p, level, e, age, gain, stage);
            case WHISPER, SHADOW_INVASION, SOUL_ESCAPE -> apparitions(p, level, e, state, eye, age, gain, stage, detail);
            case INFERNAL_ERUPTION, LAVA_REVERSAL -> lava(p, level, e, age, gain, stage, detail);
            case HELLFIRE_STORM -> funnel(p, level, e, age, gain, stage, detail);
            case NETHER_CEILING_FRACTURE -> ceiling(p, level, e, age, gain);
            case DUST, VOID_FOG, BLACK_RAIN -> FractureWeather.volume(p, level, state, eye, age, gain, detail);
            default -> { }
        }
        if (lightDebris(e.kind())) debris(p, level, e, state, eye, age, gain, detail);
    }

    private static void tremor(PoseStack pose, ClientLevel level, Effect event, double age, double gain, int stage) {
        double front = tremorFront(age);
        double pressure = smooth(age,13,26) * (1-smooth(age,76,105));
        for (int i=0;i<(stage+3)*3 && pressure>.06;i++) {
            double angle = i * GOLDEN + noise(event.phenomenon().seed(),i)*.86;
            double r = front*(.74+.23*noise(event.phenomenon().seed(),i+71));
            if (r>17+stage*3) continue;
            var probe = event.origin().add(r*Math.cos(angle),2,r*Math.sin(angle));
            double y = floor(level,probe,6);
            if (!Double.isFinite(y)) continue;
            var at = new Vec3(probe.x,y,probe.z);
            TerrainDecals.ground(pose,level,at,.65+.055*r,TERRAIN_CRACKS,
                    tint(pressure*gain*.65,StrikeSurface.at(level,at).materialColor));
        }
        for (int i = 0; i < event.phenomenon().tracks().size(); i++) {
            var track = event.phenomenon().tracks().get(i);
            boolean fall = track.from().y - track.to().y > 2;
            Vec3 ground = fall ? track.to() : track.from();
            double distance = horizontal(ground, event.origin());
            double reveal = smooth(front, distance - 1.5, distance + .5);
            double aftermath = 1 - smooth(age, event.duration() * .73, event.duration());
            if (reveal > .005)
                TerrainDecals.ground(pose, level, ground, 1.05 + stage * .41, TERRAIN_CRACKS,
                        tint(reveal * gain * aftermath, 0xc2a091));
            if (fall && age < impact(track) && age > impact(track) - 31)
                TerrainDecals.ground(pose, level, ground, 1.27, WET_STONE, tint(gain * .55, 0x533641));
        }
    }

    private static void apparitions(PoseStack pose, ClientLevel level, Effect e, PhenomenonPresentation.State state,
                                    Vec3 eye, double age, double gain, int stage, boolean detail) {
        boolean whisper = e.kind() == Kind.WHISPER, soul = e.kind() == Kind.SOUL_ESCAPE;
        var tracks = e.phenomenon().tracks();
        double fade = 1 - smooth(age, e.duration() - 24, e.duration());
        for (int i = 0; i < tracks.size(); i++) {
            var tr = tracks.get(i);
            double t = age - tr.delay();
            if (t < 0) continue;
            Vec3 body = whisper ? tr.from().add(0, .12 * Math.sin(age * .12), 0) : ghost(level, e.kind(), tr, state.seed, i, age);
            if (body == null || !level.hasChunkAt(BlockPos.containing(body)) || eye.distanceToSqr(body) > (whisper ? 54*54 : 84*84)) continue;
            if (!whisper && !clear(level, tr.from(), body)) continue;
            if (whisper && (!clear(level, eye, body.add(0, 1.3, 0)) || !Double.isFinite(floor(level, body.add(0, 1, 0), 4)))) continue;
            boolean danger = hostile(e.kind(), i);
            double retreat = soul ? 1-smooth(t,102,128) : 1;
            double show = fade * retreat * smooth(t, 0, 14)
                    * (whisper ? state.spiritVisibility(i, age) * (1 - smooth(t, 42, 62)) : 1);
            if (show < .006) continue;
            double a = show * gain;
            boolean attack = danger && !whisper && ghostContact(e.kind(), tr, age);
            double dissolve = 1 - Math.min(fade,retreat);
            String action = t < 18 ? "emerge" : dissolve > .22 ? "dissolve" : attack ? "attack" : "";
            double phase = t < 18 ? t / 18 : dissolve>.22 ? dissolve : .37 + .28 * Math.sin(t * .31);
            Vec3 facing = whisper ? e.origin() : tr.to().add(0, 0, .001);
            double scale = (whisper ? 1.22 : soul ? .82 : 1.18) * (1 + stage * .09);
            int dye = whisper ? 0xac99bd : soul ? danger ? 0x83f4ed : 0x7ab6d1 : danger ? 0x984861 : 0x796489;
            int light = soul ? LightTexture.pack(10,10) : light(level, body);
            FractureAssets.apparition(pose, whisper ? FractureAssets.WHISPER : soul ? FractureAssets.SOUL : FractureAssets.SHADE,
                    body, scale, face(body, facing), whisper ? .037 * Math.sin(t * .16) : -.12 * Math.sin(t * .16),
                    t, a * (danger || whisper ? .96 : .59), dye, danger ? soul ? .61 : 1.18 : whisper ? .92 : .32, light, action, phase);
            if (t < 31 && !whisper && !soul) {
                TerrainDecals.ground(pose, level, tr.from(), 1.39, TERRAIN_CRACKS, tint(a, 0x9b4769));
                var out = world(pose, SHADOW_CURRENT);
                tube(out, new Vec3[]{tr.from().add(0,-.29,0), tr.from(), body.add(0,.21,0)}, .31, 5, 1, tint(a, 0x72617d));
            } else if (soul && detail && t > 8) {
                Vec3[] wake = new Vec3[6];
                for (int j = 0; j < wake.length; j++) wake[j] = ghost(e.kind(),tr,state.seed,i,age - (5-j)*2.3);
                var out = world(pose, SOUL_CURRENT);
                tube(out, wake, .19, 5, 1, tint(a * .72, dye));
                double seam = smooth(t,77,96) * (1-smooth(t,112,128));
                if (seam > .012 && clear(level,tr.from(),tr.to())) {
                    var q=tr.to().add(0,.17,0);
                    tube(out,new Vec3[]{q.add(-.77,-.15,.12),q.add(-.24,.21,-.1),q.add(.21,.17,.04),q.add(.68,-.06,.13)},
                            .18,6,1,tint(a*seam,0x8eeded));
                }
            }
        }
    }

    private static void ceiling(PoseStack pose, ClientLevel level, Effect e, double age, double gain) {
        for (var track : e.phenomenon().tracks()) {
            double t = age - impact(track);
            double stress = smooth(t, -LEAD_TICKS, -11);
            if (stress < .005 || t > 38 || !ceilingSource(level, track.from())) continue;
            TerrainDecals.face(pose, level, track.from().add(0, .079, 0), Direction.DOWN, MAGMA_CRACKS,
                    tint(gain * stress * (1 - smooth(t, 8, 38)), 0xffac91));
            if (t < 4)
                TerrainDecals.ground(pose, level, track.to(), 1.36, WET_STONE, tint(gain * stress * .86, 0xa5746c));
        }
    }

    private static void lava(PoseStack pose, ClientLevel level, Effect e, double age, double gain, int stage, boolean detail) {
        boolean reverse = e.kind() == Kind.LAVA_REVERSAL;
        long seed = e.phenomenon().seed();
        for (int lane = 0; lane < e.phenomenon().tracks().size(); lane++) {
            var tr = e.phenomenon().tracks().get(lane);
            Vec3 start = tr.from();
            double t = age - impact(tr);
            if (t < -LEAD_TICKS || t > 77 || !level.hasChunkAt(BlockPos.containing(start))) continue;
            if (tr.hazardous() && !lavaSource(level, start)) continue;
            double pressure = smooth(t, -LEAD_TICKS, -11) * (1 - smooth(t, 26, 73));
            TerrainDecals.ground(pose, level, start, reverse ? 2.46 : 2.18, reverse ? WET_STONE : MAGMA_CRACKS,
                    tint(gain * pressure, reverse ? 0xe98a3d : MOLTEN));
            if (t < 0) continue;
            double motion = reverse ? smooth(t, 0, 25) * (1 - smooth(t, 31, 58))
                    : smooth(t, 0, 8) * (1 - smooth(t, 22, 36));
            var roof = clip(level, start, tr.to().add(0, .32, 0));
            double height = Math.max(0, roof.y - start.y - .08) * motion;
            if (height < .1) continue;
            CinematicLights.fx(tr, "molten", start.add(0, height * .32, 0), 0xff5218,
                    .54 * gain * pressure, 12);
            int streams = reverse ? 2 + stage : 1;
            var out = frame(world(pose, reverse ? LAVA_RETURN_ATLAS : MOLTEN_ATLAS), (int)(t * (reverse ? .30 : .68)));
            for (int i = 0; i < streams; i++) {
                int count = detail ? 13 : 8;
                Vec3[] path = new Vec3[count];
                double theta = i * GOLDEN + t * .11;
                for (int j = 0; j < count; j++) {
                    double h = (double)j / (count - 1);
                    double radius = reverse ? .19 + (.42 + stage * .17) * Math.sin(Math.PI*h) + .13*h
                            : .12 + .42 * h * Math.sin(h * 3.8 + t*.14);
                    double twist = theta + (reverse ? h * 3.6 : .4 * h);
                    path[j] = start.add(Math.cos(twist) * radius, height * h, Math.sin(twist) * radius);
                    if (j > 0) path[j] = clip(level, path[j-1], path[j]);
                }
                tube(out, path, reverse ? .13 + stage * .053 : .45 + stage * .145, detail ? 10 : 6, 1,
                        tint(gain * pressure, reverse ? 0xffbd6d : 0xffefbd));
            }
            if (!reverse) {
                double tilt = noise(seed,lane+911) * Math.TAU + t*.11;
                int fans = 2 + stage;
                for (int i=0;i<fans;i++) {
                    double angle = tilt + i * GOLDEN;
                    var a = start.add(0,height*.48,0);
                    var b = a.add(Math.cos(angle)*.39,height*.29,Math.sin(angle)*.39);
                    var c = b.add(Math.cos(angle)*(.75+i*.14),height*.19,Math.sin(angle)*(.75+i*.14));
                    b = clip(level,a,b);
                    c = clip(level,b,c);
                    tube(out,new Vec3[]{a,b,c},.12+stage*.044,5,1,tint(gain*pressure*.81,0xffaa57));
                }
            }
            if (reverse) {
                var axis = start.add(0, height + .05, 0);
                prism(out, Frame.facing(UP), axis, .5 + stage * .09, t * .166, tint(gain * pressure, MOLTEN));
            }
            if (detail && t < 56)
                FractureLens.weather(start.add(0, height * .52, 0), Math.max(2,height*.62), gain*.37*motion, age, false);
        }
    }

    private static void funnel(PoseStack pose, ClientLevel level, Effect e, double age, double gain, int stage, boolean detail) {
        Vec3 origin = e.origin();
        long seed = e.phenomenon().seed();
        var axis = funnelAxis(level, origin, seed, age, 0);
        double terrain = floor(level, axis.add(0, 1, 0), 4);
        if (!Double.isFinite(terrain)) return;
        double top = funnelExtent(level, origin, seed, age);
        if (top < 1.1) return;
        TerrainDecals.ground(pose, level, new Vec3(axis.x, terrain, axis.z), 2.2, MAGMA_CRACKS, tint(gain * .82, MOLTEN));
        int lod = FractureWeather.detail(detail);
        int sides = 16 + 5*lod, rows = 7 + 2*lod;
        var centers = new Vec3[rows+1];
        for (int j=0;j<=rows;j++) centers[j] = funnelAxis(level,origin,seed,age,top*j/rows);
        for (int layer = 2; layer >= 0; layer--) {
            var out = layer == 2 ? world(pose, DUST_VOLUME)
                    : frame(world(pose, MOLTEN_ATLAS), (int)(age * (.37 + layer * .16)));
            int color = tint(gain * (layer == 2 ? .71 : layer == 1 ? .86 : .82),
                    layer == 2 ? 0x4b3035 : layer == 1 ? 0xff703c : 0xffffca);
            for (int j = 0; j < rows; j++) for (int i = 0; i < sides; i++) {
                double a = i * Math.TAU / sides, b = (i+1) * Math.TAU / sides;
                double u = (double)j / rows, v = (double)(j+1) / rows;
                quad(out, funnelPoint(centers[j],age,stage,top,u,a,layer),funnelPoint(centers[j],age,stage,top,u,b,layer),
                        funnelPoint(centers[j+1],age,stage,top,v,b,layer),funnelPoint(centers[j+1],age,stage,top,v,a,layer),
                        (double)i/sides, u, (i+1.)/sides, v,color);
            }
        }
        if (detail) FractureLens.weather(origin.add(0,top*.44,0),top*.73,gain*.31,age,false);
    }

    private static Vec3 funnelPoint(Vec3 axis, double age, int stage, double top,
                                    double altitude, double angle, int layer) {
        double y = top * altitude;
        double spin = angle + age * (.19 - .043 * layer) - altitude * (3 + layer * 2);
        double radius = funnelRadius(stage,y,top) * (.41 + layer*.36);
        radius *= .92 + .15*Math.sin(spin*5 + altitude*10) + .11*Math.cos(angle * 7);
        return axis.add(radius*Math.cos(spin),.22,radius*Math.sin(spin));
    }

    private static void debris(PoseStack pose, ClientLevel level, Effect e, PhenomenonPresentation.State state,
                               Vec3 eye, double age, double gain, boolean detail) {
        boolean hot = molten(e.kind());
        var impacts = e.phenomenon().contacts();
        int count = state.paths.length;
        for (int i = 0; i < count; i++) {
            var path = state.paths[i];
            double t = age - path.launch;
            if (t < 0 || path.cancelled || t > 80) continue;
            var receipt = state.debrisContact(i, impacts);
            if (receipt != null && age >= receipt.age()) {
                double elapsed = age - receipt.age();
                if (elapsed > 33 || eye.distanceToSqr(receipt.position()) > 80*80) continue;
                int tint = tint(gain * (1 - smooth(elapsed, 6, 34)), hot ? 0xdd926c : 0xc5a9b2);
                if (receipt.face() == Direction.UP)
                    TerrainDecals.ground(pose,level,receipt.position(),path.radius*2.6,hot ? MAGMA_CRACKS : TERRAIN_CRACKS,tint);
                else TerrainDecals.face(pose,level,receipt.position(),receipt.face(),TERRAIN_CRACKS,tint);
                if (elapsed < 10 && level.hasChunkAt(BlockPos.containing(receipt.position()))) {
                    Vec3 normal = Vec3.atLowerCornerOf(receipt.face().getNormal());
                    var axis = Frame.facing(normal);
                    var point = receipt.position().add(normal.scale(.12));
                    var out = world(pose,hot ? MOLTEN_ATLAS : BASALT_CHIP);
                    for (int j=0;j<3;j++) {
                        double yaw=j*GOLDEN+noise(state.seed,j+i*13)*.86;
                        Vec3 travel=axis.point(point,Math.cos(yaw)*elapsed*.16,Math.sin(yaw)*elapsed*.16,
                                Math.max(0,elapsed*(.24+j*.12)-.022*elapsed*elapsed));
                        prism(out,axis,travel,.16+path.radius*.11,yaw+elapsed*.31,
                                tint(Math.max(.48,gain)*(1-elapsed/10),hot ? 0xffa366 : 0xd6bbb0));
                    }
                }
                continue;
            }
            if (age > path.stopped + 1) continue;
            var pos = path.sample(age);
            if (pos.distanceToSqr(eye) > 84*84 || !level.hasChunkAt(BlockPos.containing(pos))) continue;
            Vec3 source = ceilingSource(level,path.start) ? path.start.add(0,.17,0) : path.start.add(0,-.12,0);
            var cell = BlockPos.containing(source);
            var material = StrikeSurface.at(level,cell);
            int dye = material.materialColor;
            if (hot) dye = MOLTEN;
            else if (level.hasChunkAt(cell)) {
                int local = level.getBlockState(cell).getMapColor(level,cell).col;
                if (local != 0) dye = local;
            }
            FractureAssets.model(pose,FractureAssets.SHARD,pos,path.radius*2.31,t*(.12+i%4*.031),t*.143,age,
                    Math.max(.44,gain),dye,hot ? 1.3 : 0, light(level,pos));
            if (hot && t > 1.1 && detail)
                tube(frame(world(pose,MOLTEN_ATLAS),(int)(t*.72)),
                        new Vec3[]{path.sample(age-1),pos},.12,5,1,tint(gain*.67,0xff7443));
        }
    }

    private static int light(ClientLevel level, Vec3 at) {
        var cell = BlockPos.containing(at);
        return level.hasChunkAt(cell) ? LevelRenderer.getLightColor(level,cell) : LightTexture.pack(7,7);
    }

    static double face(Vec3 at, Vec3 eye) { return Math.atan2(at.x-eye.x,at.z-eye.z); }
}