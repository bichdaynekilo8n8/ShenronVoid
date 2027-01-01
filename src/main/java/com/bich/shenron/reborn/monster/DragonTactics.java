package com.bich.shenron.reborn.monster;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.entity.PlasmaBolt;
import com.bich.shenron.reborn.monster.ai.Action;
import com.bich.shenron.reborn.monster.ai.DomainAwareness;
import com.bich.shenron.reborn.monster.ai.State.Result;
import com.bich.shenron.reborn.world.EternityArena;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.reborn.monster.DragonCast.Shape.*;
import static com.bich.shenron.reborn.monster.ai.Action.*;

/** Tactical receipts and trajectories executed by DragonSkills and the existing FlightController. */
final class DragonTactics extends DragonSkills.Skill {
    private final ArrayList<DragonCast.Mark> marks=new ArrayList<>(16);
    private Vec3 locked, floor, previousJaw;
    private Vec3[] route;
    private int phaseNumber;
    private boolean reserved, cueChanged, landed;
    private Vec3 podiumLanding;
    private long landingProbe;
    private float burstWeight=1;

    DragonTactics(Action action,ServerPlayer target) {
        super(action,action.duration/20d,target,EnderDragonPhase.HOLDING_PATTERN);
    }

    @Override boolean locked() { return true; }
    @Override double cooldown() { return kind.cooldown; }

    @Override Result prepare(EnderDragon d,ServerLevel level,long now) {
        var ai=DragonSkills.ai(d);
        if (locked==null) {
            phaseNumber=DragonPhase3.phase(d);
            locked=ai.predict(d,target,kind.impact*.52).add(0,target.getBbHeight()*.44,0);
            floor=surface(level,locked,locked.y+5);
            if (floor==null && kind!=ABYSSAL_SWEEP && kind!=PREDATORS_FEINT) {
                reason="no safe impact surface"; return Result.FAILED;
            }
            if (kind.movingCast()) {
                route=route(d,level);
                if (route==null) { reason="no route inside domain"; return Result.FAILED; }
            }
        }
        if (route!=null) {
            Vec3 entry=route[0], direction=route[1].subtract(entry);
            double alignment=front(d).dot(horizontal(direction));
            if (d.position().distanceToSqr(entry)>7*7 || alignment<.74) {
                if (now-queued>=96) { reason="approach expired"; return Result.FAILED; }
                ai.approach(d,entry,entry.add(direction),now);
                return Result.RUNNING;
            }
            route[0]=d.position();
            if (!ai.flight.castRoute(d,route)) { reason="approach or escape obstructed"; return Result.FAILED; }
        }
        if (super.prepare(d,level,now)!=Result.COMPLETED) return Result.CANCELLED;
        if (!schedule(d,level)) { reason="no loaded attack lane"; return Result.FAILED; }
        if (kind.goldenWindow()) {
            double radius=kind==VOID_CYCLONE?22:28;
            reserved=ai.trackedBeamAllowed(floor,radius) && ai.reserveArea(floor,radius,now,now+length);
            if (!reserved) { reason="arena hazard conflict"; return Result.CANCELLED; }
        }
        return Result.COMPLETED;
    }

    private Vec3[] route(EnderDragon d,ServerLevel level) {
        var ai=DragonSkills.ai(d);
        Vec3 dx=horizontal(d.position().subtract(locked));
        if (dx.lengthSqr()<.1) dx=front(d).scale(-1);
        Vec3 tangent=dx.yRot((float)Math.PI/2);
        if (tangent.dot(front(d))<0) tangent=tangent.scale(-1);
        Vec3 base=floor==null?locked:floor;
        double h=Math.clamp(d.getY()-base.y,8,14);
        Vec3[] points=switch (kind) {
            case VOID_STRAFING_RUN -> new Vec3[]{base.add(dx.scale(45)).subtract(tangent.scale(18)).add(0,h,0),
                    base.add(dx.scale(12)).add(tangent.scale(4)).add(0,h+1,0),
                    base.subtract(dx.scale(20)).add(tangent.scale(18)).add(0,h+6,0)};
            case ABYSSAL_SWEEP, VOID_CYCLONE -> {
                double radius=kind==VOID_CYCLONE?24:42;
                double y=kind==VOID_CYCLONE?17:h;
                Vec3[] arc=new Vec3[5];
                for (int i=0;i<arc.length;i++) {
                    double a=i*.33;
                    arc[i]=base.add(dx.scale(Math.cos(a)*radius)).add(tangent.scale(Math.sin(a)*radius))
                            .add(0,y+(i==4?4:0),0);
                }
                yield arc;
            }
            case ECLIPSE_DIVE -> {
                double height=phaseNumber==1?22:phaseNumber==2?19:16;
                yield new Vec3[]{base.add(dx.scale(28)).add(0,height,0),base.add(dx.scale(14)).add(0,height*.60,0),
                        base.add(dx.scale(5)).add(0,6,0),base.subtract(dx.scale(9)).add(0,4,0),
                        base.subtract(dx.scale(23)).add(0,9,0)};
            }
            case PREDATORS_FEINT -> {
                Vec3 away=tangent.scale(ai.spread(target)>.14?-1:1);
                yield new Vec3[]{base.add(dx.scale(43)).add(0,26,0),base.add(dx.scale(25)).add(0,18,0),
                        base.add(dx.scale(11)).add(away.scale(19)).add(0,21,0),
                        base.subtract(dx.scale(19)).add(away.scale(36)).add(0,29,0)};
            }
            case FALL_OF_ETERNITY -> {
                var arena=EternityArena.layout(level);
                if (arena==null) yield null;
                Vec3 center=arena.center();
                Vec3 radial=horizontal(d.position().subtract(center));
                if (radial.lengthSqr()<.1) radial=dx;
                double radius=Math.min(58,arena.towerRadius()*.58);
                double peak=arena.highest()+22;
                Vec3[] arc=new Vec3[8];
                double startY=Math.max(center.y+31,Math.min(peak-14,d.getY()));
                double sign=tangent.dot(dx.yRot((float)Math.PI/2))>0?1:-1;
                for (int i=0;i<arc.length;i++) {
                    var offset=radial.yRot((float)(i*.44*sign)).scale(radius*(1-.105*Math.max(0,i-3)));
                    arc[i]=new Vec3(center.x+offset.x,startY+(peak-startY)*Math.min(1,i/3d),center.z+offset.z);
                }
                yield arc;
            }
            default -> null;
        };
        if (points!=null) for (int i=0;i<points.length;i++) {
            if (ai.constrain(d,points[i]).distanceToSqr(points[i])>.01
                    || !ChunkAvailability.hasChunk(level, BlockPos.containing(points[i]))) return null;
        }
        return points;
    }

    private boolean schedule(EnderDragon d,ServerLevel level) {
        marks.clear();
        Vec3 front=horizontal(locked.subtract(d.position()));
        Vec3 side=front.yRot((float)(Math.PI*.5));
        switch (kind) {
            case VOID_STRAFING_RUN, PREDATORS_FEINT -> {
                int count=kind==PREDATORS_FEINT?2:1+2*phaseNumber;
                for (int i=0;i<count;i++) {
                    Vec3 offset=side.scale((i-(count-1)*.5)*4.1).add(front.scale((i%2)*3.3));
                    Vec3 at=floor==null?locked.add(offset):surface(level,floor.add(offset),floor.y+4);
                    if (at==null) return false;
                    add(STRIKE,at,at,kind.impact+i*5,kind.impact+i*5+24,2.65f,0);
                }
            }
            case ECLIPSE_DIVE -> add(WAVE,floor,floor,kind.impact+14,kind.impact+34,6+phaseNumber,0);
            case VOID_CYCLONE -> add(VORTEX,floor,floor,kind.impact,kind.impact+17,phaseNumber==3?21:18,0);
            case ABYSSAL_SWEEP -> add(BEAM,d.head.position(),locked,kind.impact,kind.impact+65,.95f,0);
            case CRYSTAL_RESONANCE, ETERNITY_CROSS -> {
                var crystals=EternityArena.get(level).loadedCrystals(level).stream()
                        .filter(c -> DomainAwareness.visible(d,c.position().add(0,1,0),locked)).toList();
                if (crystals.size()<2) return false;
                EndCrystal first=crystals.stream().min(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(locked))).orElseThrow();
                Vec3 radial=horizontal(first.position().subtract(floor));
                EndCrystal opposite=crystals.stream().filter(c -> c!=first)
                        .min(java.util.Comparator.comparingDouble(c -> radial.dot(horizontal(c.position().subtract(floor)))))
                        .orElseThrow();
                if (kind==ETERNITY_CROSS && radial.dot(horizontal(opposite.position().subtract(floor)))>-.45)
                    return false;
                var ends=new ArrayList<EndCrystal>(4);
                ends.add(first);ends.add(opposite);
                if (kind==ETERNITY_CROSS) {
                    EndCrystal third = crystals.stream().filter(c -> c!=first && c!=opposite)
                            .min(java.util.Comparator.comparingDouble(c -> Math.abs(radial.dot(horizontal(c.position().subtract(floor))))))
                            .orElse(null);
                    if (third==null) return false;
                    Vec3 otherAxis = horizontal(third.position().subtract(floor));
                    if (Math.abs(radial.dot(otherAxis))>.62) return false;
                    EndCrystal fourth = crystals.stream().filter(c -> c!=first && c!=opposite && c!=third)
                            .min(java.util.Comparator.comparingDouble(c -> otherAxis.dot(horizontal(c.position().subtract(floor)))))
                            .orElse(null);
                    if (fourth==null || otherAxis.dot(horizontal(fourth.position().subtract(floor)))>-.45) return false;
                    ends.add(third);
                    ends.add(fourth);
                } else if (phaseNumber==3) {
                    for (var c:crystals) if (ends.size()<4 && c!=first && c!=opposite) ends.add(c);
                }
                for (int i=0;i<ends.size();i++) {
                    var c=ends.get(i);
                    var start=c.position().add(0,1,0);
                    var end=kind==ETERNITY_CROSS ? locked.add(horizontal(locked.subtract(start)).scale(11))
                            : locked.add(side.scale((i%2==0?-1:1)*(3+(i/2)*4)));
                    int age=kind.impact+(kind==ETERNITY_CROSS?i/2*20:i*5);
                    add(BEAM,start,clip(d,level,start,end),age,age+8,.82f,c.getId());
                }
                if (kind==ETERNITY_CROSS) {
                    if (!crossEscape(d,level)) return false;
                    add(WAVE,floor,floor,73,91,5.5f,0);
                }
            }
            case FALL_OF_ETERNITY -> {
                // Leave one angular sector unmarked through all three waves.
                for (int wave=0;wave<3;wave++) for (int lane=0;lane<3;lane++) {
                    double angle=(lane-1)*.57+(wave%2)*.22;
                    Vec3 offset=front.yRot((float)angle).scale(10+wave*7);
                    var at=surface(level,floor.add(offset),floor.y+5);
                    if (at!=null) add(COLUMN,at.add(0,34,0),at,72+wave*28+lane*4,82+wave*28+lane*4,3,0);
                }
                var crystals = EternityArena.get(level).loadedCrystals(level);
                for (int i=0; i<Math.min(4, crystals.size()); i++) {
                    var crystal = crystals.get(i);
                    if (DomainAwareness.visible(d, crystal.position().add(0,1,0), route[3]))
                        add(LINK,crystal.position().add(0,1,0),route[3],46,69,.29f,crystal.getId());
                }
                add(DragonCast.Shape.ORB,route[4],floor,154,189,5,0);
                add(WAVE,floor,floor,187,219,11,0);
                add(WAVE,floor,floor,212,238,17,0);
            }
            default -> { return false; }
        }
        return !marks.isEmpty();
    }

    private boolean crossEscape(EnderDragon dragon, ServerLevel level) {
        var ai = DragonSkills.ai(dragon);
        for (int heading=0; heading<8; heading++) {
            Vec3 direction = new Vec3(1,0,0).yRot((float)(heading*Math.PI/4));
            Vec3 previous = floor;
            for (int step=1; step<=10; step++) {
                Vec3 next = surface(level,floor.add(direction.scale(step)),previous.y+1.1);
                if (next==null || Math.abs(next.y-previous.y)>1.1
                        || ai.constrain(dragon,next).distanceToSqr(next)>.01 || !walkable(level,next)) break;
                previous=next;
                if (step>=9 && clearOfCross(next)) return true;
            }
        }
        return false;
    }

    static boolean walkable(ServerLevel level, Vec3 at) {
        var feet = BlockPos.containing(at);
        var ground = feet.below();
        var box = new AABB(at.x-.34,at.y,at.z-.34,at.x+.34,at.y+1.85,at.z+.34);
        return level.getWorldBorder().isWithinBounds(box) && level.noCollision(box)
                && level.getFluidState(feet).isEmpty() && level.getFluidState(ground).isEmpty()
                && level.getBlockState(ground).isFaceSturdy(level,ground,net.minecraft.core.Direction.UP);
    }

    private boolean clearOfCross(Vec3 point) {
        for (var mark:marks) {
            Vec3 ray=mark.to().subtract(mark.from()).multiply(1,0,1);
            if (ray.lengthSqr()<.001) continue;
            double along=Math.clamp(point.subtract(mark.from()).dot(ray)/ray.lengthSqr(),0,1);
            if (point.subtract(mark.from().add(ray.scale(along))).horizontalDistanceSqr()<9) return false;
        }
        return true;
    }

    @Override void onCommit(EnderDragon d,ServerLevel level,long now) {
        publish(d);
        var charge=switch (kind) {
            case CRYSTAL_RESONANCE, ETERNITY_CROSS -> SoundEvents.AMETHYST_BLOCK_RESONATE;
            case VOID_CYCLONE, VOID_STRAFING_RUN -> SoundEvents.ENDER_DRAGON_FLAP;
            case ABYSSAL_SWEEP -> SoundEvents.BEACON_POWER_SELECT;
            case PREDATORS_FEINT -> SoundEvents.ENDER_DRAGON_AMBIENT;
            default -> SoundEvents.ENDER_DRAGON_GROWL;
        };
        level.playSound(null,d.blockPosition(),charge,SoundSource.HOSTILE,2.4f,.79f);
    }

    @Override void step(EnderDragon d,ServerLevel level,int age) {
        var ai=DragonSkills.ai(d);
        if (route==null) ai.castFlight(d,level,level.getGameTime(),age>length-10);
        else if (!move(d,level,age)) { fail("committed lane blocked"); return; }
        if (kind==ECLIPSE_DIVE && age>=kind.impact && age<=kind.impact+20) {
            Vec3 jaw=socket(d,age,DragonSockets.Socket.MOUTH);
            if (previousJaw!=null && previousJaw.distanceToSqr(jaw)<20*20) {
                for (var p:level.players()) if (intersects(p,previousJaw,jaw,.68))
                    DragonSkills.hurt(d,level,p,configured(BEDConfig.DRAGON_CHARGE_BITE_DAMAGE,.64),Vec3.ZERO,true,jaw);
            }
            previousJaw=jaw;
        }
        if (kind==FALL_OF_ETERNITY && age==69)
            level.playSound(null,d.blockPosition(),SoundEvents.ENDER_DRAGON_GROWL,SoundSource.HOSTILE,4,.66f);
        if (kind==VOID_CYCLONE && age>=29 && age<kind.impact && age%3==0) pull(d,level);
        if (kind==ABYSSAL_SWEEP && age>=kind.impact && age<kind.impact+65) {
            double t=(age-kind.impact)/64d;
            Vec3 mouth=socket(d,age,DragonSockets.Socket.MOUTH);
            Vec3 aim=locked.subtract(mouth).yRot((float)Math.toRadians((2*t-1)*(phaseNumber==3?54:40)));
            aim=horizontal(aim).dot(front(d))<.26 ? front(d).scale(52).add(0,aim.y,0):aim;
            Vec3 hit=clip(d,level,mouth,mouth.add(aim.scale(Math.min(1,76/Math.max(1,aim.length())))));
            marks.set(0,new DragonCast.Mark(BEAM,mouth,hit,kind.impact,kind.impact+65,.95f,0));
            if (age%2==0) publish(d);
        }
        if (kind==ETERNITY_CROSS) {
            boolean firstAxis=false;
            boolean secondAxis=false;
            for (var mark:marks) if (mark.crystal()!=0 && ownedCrystal(level, mark.crystal())) {
                if (mark.fire()==kind.impact) firstAxis=true;
                else secondAxis=true;
            }
            if ((!firstAxis || !secondAxis) && marks.removeIf(mark -> mark.shape()==WAVE)) cueChanged=true;
        }
        for (var iterator=marks.listIterator();iterator.hasNext();) {
            var mark=iterator.next();
            if (mark.crystal()!=0 && !ownedCrystal(level, mark.crystal())) {
                iterator.remove();cueChanged=true;continue;
            }
            if (age<mark.fire() || age>=mark.until()) continue;
            switch (mark.shape()) {
                case STRIKE -> { if (age==mark.fire()) bolt(d,level,age,mark,.42); }
                case ORB -> { if (age==mark.fire()) bolt(d,level,age,mark,.72); }
                case BEAM -> {
                    Vec3 tip=clip(d,level,mark.from(),mark.to());
                    if (tip.distanceToSqr(mark.to())>.01 && mark.crystal()!=0) {
                        // A new wall cancels the advertised segment rather than moving it past the wall.
                        iterator.remove();cueChanged=true;continue;
                    }
                    if (age==mark.fire())
                        level.playSound(null,mark.from().x,mark.from().y,mark.from().z,
                                com.bich.shenron.reborn.BEDSounds.ORB_FIRE.get(),SoundSource.HOSTILE,2,.94f);
                    if ((age-mark.fire())%10==0) ray(d,level,mark.from(),tip,mark.radius());
                }
                case LINK -> { }
                case COLUMN -> { if (age==mark.fire()) area(d,level,mark,configured(BEDConfig.DRAGON_RAIN_DAMAGE,.57),0,.08); }
                case VORTEX -> { if (age==mark.fire()) area(d,level,mark,configured(BEDConfig.DRAGON_WING_GALE_DAMAGE,.60),0,.26); }
                case WAVE -> {
                    if (kind==ETERNITY_CROSS && marks.stream().filter(m->m.crystal()!=0 && m.fire()<=age).count()<2) continue;
                    if (kind==ECLIPSE_DIVE && d.position().distanceToSqr(mark.to())>16*16) continue;
                    double ring=kind==FALL_OF_ETERNITY?(age-mark.fire()+1)*mark.radius()/(mark.until()-mark.fire()):0;
                    if (ring>0 || age==mark.fire()) area(d,level,mark,configured(BEDConfig.DRAGON_CHARGE_BITE_DAMAGE,.48),ring,.22);
                }
            }
        }
        if (cueChanged) { publish(d);cueChanged=false; }
    }

    private boolean move(EnderDragon d,ServerLevel level,int age) {
        var flight=DragonSkills.ai(d).flight;
        if (kind==FALL_OF_ETERNITY && age>=207) {
            var arena=EternityArena.layout(level);
            if (arena==null) return false;
            if (landed) { com.bich.shenron.reborn.monster.ai.FlightController.stop(d); return true; }
            long now=level.getGameTime();
            if (now>=landingProbe) {
                landingProbe=now+12;
                var point=flight.landing(d,arena.center(),arena.center().y+1);
                podiumLanding=point!=null && flight.corridor(d,point)?point:null;
            }
            if (podiumLanding!=null) {
                flight.landingMode(podiumLanding.y);
                if (d.position().distanceToSqr(podiumLanding)<1.4 && flight.supported(d)) {
                    landed=true;
                    DragonEffects.shockwave(level,podiumLanding,6,.53f);
                    return true;
                }
                return flight.castStep(d,podiumLanding,locked,1.09);
            }
            DragonSkills.ai(d).castFlight(d,level,level.getGameTime(),true);
            return true;
        }
        double t=Math.clamp((age+4d)/(kind==FALL_OF_ETERNITY?203:length-4),0,1)*(route.length-1);
        int i=Math.min(route.length-2,(int)t);
        Vec3 point=route[i].lerp(route[i+1],t-i);
        double speed=BEDConfig.INTELLIGENCE.attackSpeed(phaseNumber);
        if (kind==VOID_CYCLONE || kind==ABYSSAL_SWEEP) speed*=.77;
        Vec3 look=locked;
        if (kind==ABYSSAL_SWEEP) {
            double sweep=Math.clamp((age-kind.impact)/64d,0,1)*2-1;
            look=d.position().add(locked.subtract(d.position()).yRot((float)Math.toRadians(sweep*(phaseNumber==3?54:40))));
        }
        return flight.castStep(d,point,look,speed);
    }

    private void bolt(EnderDragon d,ServerLevel level,int age,DragonCast.Mark mark,double damage) {
        Vec3 from=socket(d,age,DragonSockets.Socket.MOUTH);
        Vec3 aim=mark.to().add(0,mark.shape()==DragonCast.Shape.ORB?1.1:.45,0);
        Vec3 direction=aim.subtract(from).normalize();
        if (!DomainAwareness.visible(d,from,aim) || horizontal(direction).dot(front(d))<(mark.shape()==DragonCast.Shape.ORB?-.22:.25)) return;
        var shot=new PlasmaBolt(level,d,mark.shape()==DragonCast.Shape.ORB);
        shot.tactical(kind,(float)damage,aim);
        shot.setPos(from);
        shot.shoot(direction.x,direction.y,direction.z,1.63f,0);
        if (level.addFreshEntity(shot)) {
            DragonSkills.ai(d).shot(shot);
            DragonSkills.ai(d).launched(target,kind,level.getGameTime(),82);
            level.playSound(null,d.blockPosition(),SoundEvents.ENDER_DRAGON_SHOOT,SoundSource.HOSTILE,1.7f,.83f);
        }
    }

    private void pull(EnderDragon d,ServerLevel level) {
        for (var p:level.players()) {
            double range=p.position().distanceTo(floor);
            if (range<2 || range>21 || !DomainAwareness.allows(d,p) || !DomainAwareness.visible(d,floor.add(0,.6,0),p.getEyePosition())) continue;
            Vec3 push=horizontal(floor.subtract(p.position())).scale(.14*(1-range/24));
            if (level.noCollision(p,p.getBoundingBox().move(push))) p.push(push.x,0,push.z);
        }
    }

    private void ray(EnderDragon d,ServerLevel level,Vec3 from,Vec3 to,float radius) {
        boolean applied=false;
        for (var p:level.players()) if (intersects(p,from,to,radius)
                && DomainAwareness.visible(d,from,p.getBoundingBox().getCenter())) {
            applied |= DragonSkills.hurt(d,level,p,configured(BEDConfig.DRAGON_LASER_DAMAGE,.49*burstWeight),Vec3.ZERO,true,from);
        }
        if (applied) burstWeight=Math.max(.62f,burstWeight-.08f);
    }

    private void area(EnderDragon d,ServerLevel level,DragonCast.Mark mark,float damage,double ring,double push) {
        Vec3 center=mark.to().add(0,.57,0);
        for (var p:level.players()) {
            double range=p.position().subtract(center).horizontalDistance();
            if (Math.abs(p.getY()-center.y)>3 || range>mark.radius()
                    || ring>0 && Math.abs(range-ring)>1.5) continue;
            Vec3 knock=horizontal(p.position().subtract(center)).scale(push);
            DragonSkills.hurt(d,level,p,damage*(float)(1-.55*range/mark.radius()),knock,true,center);
        }
        if (ring==0) DragonEffects.shockwave(level,center,mark.radius(),.62f);
    }

    private float configured(net.neoforged.neoforge.common.ModConfigSpec.DoubleValue option,double scale) {
        return (float)Math.min(18,BEDConfig.num(option)*scale);
    }

    private static boolean ownedCrystal(ServerLevel level, int id) {
        return level.getEntity(id) instanceof EndCrystal crystal && crystal.isAlive()
                && EternityArena.get(level).isOwned(crystal);
    }

    static boolean intersects(ServerPlayer p,Vec3 from,Vec3 to,double width) {
        AABB box=p.getBoundingBox().inflate(width);
        return box.contains(from) || box.clip(from,to).isPresent();
    }

    static Vec3 clip(EnderDragon d,ServerLevel level,Vec3 from,Vec3 to) {
        if (!DomainAwareness.loaded(level,from,to)) return from;
        return level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,d)).getLocation();
    }

    private static Vec3 surface(ServerLevel level,Vec3 around,double maxY) {
        BlockPos column=BlockPos.containing(around);
        if (!ChunkAvailability.hasChunk(level, column)) return null;
        int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
        return y<=level.getMinBuildHeight() || y>maxY?null:new Vec3(around.x,y+.08,around.z);
    }

    private static Vec3 horizontal(Vec3 v) { return v.multiply(1,0,1).normalize(); }
    private static Vec3 front(EnderDragon d) {
        return new Vec3(Math.sin(Math.toRadians(d.getYRot())),0,-Math.cos(Math.toRadians(d.getYRot())));
    }

    private void add(DragonCast.Shape shape,Vec3 origin,Vec3 target,int fire,int end,float radius,int crystal) {
        marks.add(new DragonCast.Mark(shape,origin,target,fire,end,radius,crystal));
    }

    private void publish(EnderDragon d) {
        d.setData(BEDAttachments.CAST,new DragonCast(kind,start,phaseNumber,start^d.getUUID().getLeastSignificantBits(),marks));
    }

    @Override void release(EnderDragon d) {
        if (reserved) DragonSkills.ai(d).clearArea();
        if (start>=0) d.setData(BEDAttachments.CAST,DragonCast.NONE);
    }

    @Override EnderDragonPhase<?> nextPhase() {
        return landed?EnderDragonPhase.SITTING_SCANNING:EnderDragonPhase.HOLDING_PATTERN;
    }

    @Override void onEnd(ServerData data,long now) {
        if (kind==FALL_OF_ETERNITY) {
            data.exhaustedUntil=now+DragonSkills.ETERNITY_EXHAUSTION;
            if (landed) data.groundUntil=data.exhaustedUntil;
            data.readyAt.merge("dragon_skill",data.exhaustedUntil,Math::max);
        }
    }
}
