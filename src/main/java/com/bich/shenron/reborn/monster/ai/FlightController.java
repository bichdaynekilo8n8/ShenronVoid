package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.reborn.BEDConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;
import static com.bich.shenron.reborn.monster.ai.State.Flight.*;

public final class FlightController {
    State.Flight mode = PATROL;
    private final FlightRoute route = new FlightRoute();
    private final FlightPhysics physics=new FlightPhysics();
    private long leftUntil,rightUntil,checkWings;
    private Vec3 lastApplied;
    private long liftStarted,climbUntil;
    private int turnTicks;
    private FlightEnvelope world;
    private DomainAwareness arena;
    private DragonFlightGraph graph;
    private FlightPose pose, safePose, previousSafePose;
    private Vec3 previousSafe;
    private long nextEscape, nextLift, detourUntil;
    private Vec3 waypoint, last, safe, escape, progressPoint, takeoff;
    private long probeAt, dodgeUntil, nextDodge, escapeUntil, restoredAt = -1000, movedAt = -1;
    private double distance, actual;
    private int blocked, failures, recoveries, emergencyExits;
    private boolean danger;

    void bind(EnderDragon d, DomainAwareness arena) {
        if (world == null || !this.arena.center.equals(arena.center) || this.arena.radius != arena.radius
                || this.arena.layout != arena.layout) {
            this.arena = arena;
            world = new FlightEnvelope(d,arena);
            graph = new DragonFlightGraph(arena.center, arena.radius, arena.layout);
            safe = previousSafe = null;
            reset();
        }
        if(lastApplied!=null && lastApplied.distanceToSqr(d.position())>36) {
            safe=previousSafe=lastApplied=null;
            pose=null;
            reset();
        }
        if (pose == null) pose = FlightPose.level(d.getYRot());
    }

    public FlightPose pose(EnderDragon d) {
        if (world == null) bind(d,new DomainAwareness(d));
        return pose;
    }

    void reset() {
        route.clear();
        physics.reset();
        leftUntil=rightUntil=checkWings=climbUntil=0;
        waypoint = last = progressPoint = escape = takeoff = null;
        detourUntil = nextLift = nextEscape = probeAt = dodgeUntil = nextDodge = escapeUntil = 0;
        blocked = failures = turnTicks = 0;
        danger = false;
    }

    boolean evading(long now) { return mode == EVASIVE_FLIGHT && now < dodgeUntil; }
    boolean avoiding(long now) { return escaping() || now < detourUntil; }

    public boolean stalled() { return blocked >= 8*BEDConfig.INTELLIGENCE.stall(); }
    public boolean escaping() { return blocked >= 4*BEDConfig.INTELLIGENCE.stall() || escape != null; }
    boolean attackWindow() { return graph!=null && graph.allowedToCast(); }
    boolean preparationWindow() { return graph!=null && graph.preparationWindow(); }
    public void handoff(EnderDragon dragon, long now) {
        route.clear();
        waypoint = null;
        if (graph != null) graph.handoff(dragon.position(), dragon.getDeltaMovement(), Perception.front(dragon), now);
    }

    public static void forming(EnderDragon dragon, Vec3 target, long now) {
        var flight = com.bich.shenron.reborn.monster.ServerData.intelligence(dragon).flight;
        flight.bind(dragon, new DomainAwareness(dragon));
        flight.navigate(dragon, target, target, now, .74);
        FlightPose flightPose = flight.pose(dragon);
        var parts = dragon.getSubEntities();
        for (int i = 0; i < parts.length; i++) parts[i].setPos(flightPose.point(dragon, i));
    }

    public static boolean availableForCombat(EnderDragon dragon) {
        var flight = com.bich.shenron.reborn.monster.ServerData.intelligence(dragon).flight;
        flight.bind(dragon, new DomainAwareness(dragon));
        var position = dragon.position();
        var pose = flight.pose(dragon);
        return flight.world.clear(position, pose) && flight.world.spanClear(position, pose, position, pose);
    }

    String status() {
        return mode+" waypoint="+progressPoint+" speed="+actual+" velocity="+physics.velocity+" blocked="+blocked+" failures="+failures
                +" obstacle="+world.reason+" replans="+route.replans+" teleports="+recoveries
                +" emergency="+emergencyExits+" route="+(graph == null ? "none" : graph.state())+" turn="+physics.turnRate();
    }

    static float yaw(Vec3 dir) { return (float)Math.toDegrees(Mth.atan2(dir.x, -dir.z)); }

    public static void stop(EnderDragon d) {
        d.yRotA = 0;
        d.setDeltaMovement(Vec3.ZERO);
    }

    public boolean touchesWall(EnderDragon d, net.minecraft.world.phys.AABB box) {
        pose(d);
        return !world.segment(box.deflate(1e-7),Vec3.ZERO,false);
    }

    private boolean grounded(EnderDragon d) {
        return d.getPhaseManager().getCurrentPhase().isSitting()
                || mode==SAFE_LANDING && d.getY()<=landingY+.2 && supported(d);
    }

    public void settle(EnderDragon d) {
        if (movedAt == d.level().getGameTime() || pose == null) return;
        if (d.getDeltaMovement().lengthSqr() > .01 || Math.abs(pose.pitch())+Math.abs(pose.look())
                +Math.abs(pose.bank())+Math.abs(pose.trail()) > .05) rotate(d, pose.yaw(), 0);
    }

    public boolean rotate(EnderDragon d, float desired, float maxTurn) {
        float step = Mth.clamp(Mth.wrapDegrees(desired - pose(d).yaw()), -maxTurn, maxTurn);
        boolean grounded=grounded(d);
        Vec3 coast = grounded ? Vec3.ZERO : MovementPredictor.limit(d.getDeltaMovement().scale(.91), .94);
        if (coast.lengthSqr() > .002 && move(d, coast, pose.steer(step, desired, coast, 0, step, false, false), false))
            return true;
        return move(d,Vec3.ZERO,pose.steer(step,desired,Vec3.ZERO,0,step,false,grounded),false);
    }

    private void apply(EnderDragon d, Vec3 at, FlightPose next, Vec3 velocity) {
        movedAt = d.level().getGameTime();
        pose = next;
        lastApplied=at;
        d.yRotA = 0;
        d.setYRot(Mth.wrapDegrees(next.yaw()));
        d.setYHeadRot(d.getYRot()+next.look());
        d.setXRot(next.pitch());
        d.setDeltaMovement(velocity);
        d.setPos(at);
    }

    private boolean move(EnderDragon d, Vec3 motion, FlightPose next, boolean leaving) {
        if (movedAt == d.level().getGameTime()) return false;
        long now=d.level().getGameTime();
        if (!leaving && now>=checkWings) {
            checkWings=now+3;
            if(world.tight(d.position(),next,motion,-1)) leftUntil=now+12;
            if(world.tight(d.position(),next,motion,1)) rightUntil=now+12;
        }
        next=next.clearance(now<leftUntil?1:0,now<rightUntil?1:0);
        Vec3 end = d.position().add(motion);
        if (!world.sweep(d.position(),pose,end,next,leaving)) return false;
        if(!leaving && motion.horizontalDistanceSqr()>.001
                && !world.spanClear(d.position(),pose,end,next)) {
            // Commit to the blocked side through the turn, including when braking drops airspeed to zero.
            if(world.blockedWing<0) leftUntil=now+18;
            else rightUntil=now+18;
            climbUntil=now+9;
            checkWings=now;
            return false;
        }
        if (!world.overlap) {
            if (safe != null && (previousSafe == null || previousSafe.distanceToSqr(safe) > 16)) {
                previousSafe = safe;
                previousSafePose = safePose;
            }
            safe = end;
            safePose = next;
        }
        apply(d,end,next,motion);
        return true;
    }

    public boolean scripted(EnderDragon d, Vec3 point, Vec3 facing, double speed, double acceleration, float turn) {
        FlightPose p = pose(d);
        Vec3 wanted = MovementPredictor.limit(point.subtract(d.position()), speed);
        Vec3 old = MovementPredictor.limit(d.getDeltaMovement(), speed);
        Vec3 next = old.add(MovementPredictor.limit(wanted.subtract(old), acceleration));
        float aim = facing.horizontalDistanceSqr() < .001 ? p.yaw() : yaw(facing);
        float step = Mth.clamp(Mth.wrapDegrees(aim-p.yaw()),-turn,turn);
        boolean grounded=grounded(d) || mode==SAFE_LANDING && point.y<=d.getY()+.3 && supported(d);
        FlightPose steered = p.steer(step,aim,next,next.horizontalDistance()-old.horizontalDistance(),step,false,grounded);
        if(mode==SAFE_LANDING) {
            double height=next.y<0 ? Math.max(0,point.y-landingY) : Double.MAX_VALUE;
            double level=Math.clamp(height/8,0,1);
            steered=new FlightPose(steered.yaw(),(float)(steered.pitch()*level),steered.look(),
                    (float)(steered.bank()*level),steered.trail(),steered.left(),steered.right());
        }
        return move(d,next,steered,false);
    }

    /** A committed pass steers the body along its route and spends only the neck's range on targeting. */
    public boolean castStep(EnderDragon d,Vec3 waypoint,Vec3 look,double speed) {
        FlightPose p=pose(d);
        Vec3 old=d.getDeltaMovement();
        Vec3 want=MovementPredictor.limit(waypoint.subtract(d.position()),speed);
        Vec3 next=old.add(MovementPredictor.limit(want.subtract(old),.22));
        float heading=next.horizontalDistanceSqr()<.01?p.yaw():yaw(next);
        float aim=yaw(look.subtract(d.position()));
        float step=Mth.clamp(Mth.wrapDegrees(heading-p.yaw()),-7,7);
        var steer=p.steer(step,aim,next,next.horizontalDistance()-old.horizontalDistance(),step,false,grounded(d));
        return move(d,next,steer,false);
    }

    public boolean castRoute(EnderDragon d,Vec3[] points) {
        FlightPose start=pose(d);
        for (int i=1;i<points.length;i++) {
            Vec3 direction=points[i].subtract(points[i-1]);
            float heading=direction.horizontalDistanceSqr()<1?start.yaw():yaw(direction);
            if (Math.abs(Mth.wrapDegrees(heading-start.yaw()))> (i==1?45:67)) return false;
            FlightPose end=FlightPose.level(heading);
            if (!clearLeg(points[i-1],start,points[i],end)) return false;
            start=end;
        }
        return true;
    }

    public boolean corridor(EnderDragon d, Vec3 end) {
        FlightPose p = pose(d);
        Vec3 delta = end.subtract(d.position());
        float heading = delta.horizontalDistanceSqr() < .01 ? p.yaw() : yaw(delta);
        FlightPose exit = FlightPose.level(heading);
        Vec3 out=delta.multiply(1,0,1).normalize().scale(2);
        return clearLeg(d.position(), p, end, exit)
                && clearLeg(end, exit, end.add(out).add(0,.72,0), exit);
    }

    public boolean path(EnderDragon d, Vec3 facing, Vec3... through) {
        return clearRoute(d, d.position(), facing, through);
    }

    /** Shared skill route check. Supply approach, contact and exit points in traversal order. */
    public boolean clearRoute(EnderDragon d, Vec3 start, Vec3 facing, Vec3... through) {
        FlightPose previous = pose(d), aligned = FlightPose.level(yaw(facing));
        for (Vec3 end : through) {
            if (!clearLeg(start, previous, end, aligned)) return false;
            start = end;
            previous = aligned;
        }
        return true;
    }

    private boolean clearLeg(Vec3 from, FlightPose start, Vec3 to, FlightPose end) {
        int pieces = Math.max(1, (int)Math.ceil(from.distanceTo(to) / 24));
        for (int i = 0; i < pieces; i++) {
            float a = (float)i / pieces, b = (float)(i + 1) / pieces;
            Vec3 p = from.lerp(to, a), q = from.lerp(to, b);
            FlightPose u = start.blend(end, a), v = start.blend(end, b);
            if (!world.sweep(p, u, q, v, false) || !world.spanClear(p, u, q, v)) return false;
        }
        return true;
    }

    public boolean carry(net.minecraft.world.entity.Entity target, Vec3 grab, Vec3 top) {
        var box = target.getBoundingBox().deflate(.001);
        Vec3 offset = grab.subtract(target.position());
        if (!world.segment(box,offset,false)) return false;
        if (top.equals(grab)) return true;
        box = box.move(offset);
        int n = Math.max(1,(int)Math.ceil(top.distanceTo(grab)/4));
        Vec3 step = top.subtract(grab).scale(1.0/n);
        for (int i=0; i<n; i++,box=box.move(step)) if (!world.segment(box,step,false)) return false;
        return true;
    }

    public boolean supported(EnderDragon d) {
        return GroundController.supported((ServerLevel)d.level(),d.position());
    }

    public Vec3 landing(EnderDragon d, Vec3 aim, double floor) {
        return GroundController.landing((ServerLevel)d.level(),aim,floor);
    }

    public boolean beginTakeoff(EnderDragon d) {
        if (d.level().getGameTime()<nextLift) return false;
        nextLift = d.level().getGameTime()+6;
        Vec3 here = d.position();
        for (int i=0; i<9; i++) {
            Vec3 goal = here.add(0,8,0);
            if (i>0) goal = goal.add(Math.sin(i*Math.PI/4)*7,0,Math.cos(i*Math.PI/4)*7);
            if (clearLeg(here,pose,goal,pose)) {
                reset();
                takeoff = goal;
                liftStarted=d.level().getGameTime();
                return true;
            }
        }
        return false;
    }

    public void lift(EnderDragon d, long now, double speed) {
        mode = SAFE_TAKEOFF;
        if(takeoff==null) return;
        if(now-liftStarted<6) {
            move(d,Vec3.ZERO,pose.steer(0,pose.yaw(),Vec3.ZERO,0,0,false,true),false);
            return;
        }
        navigate(d,takeoff,takeoff,now,Math.min(speed,.85));
    }

    public Vec3 stage(EnderDragon d, Vec3 anchor, Vec3 target, Action action) {
        Vec3 radius = anchor.subtract(target);
        Vec3 indirect = null;
        for (int i=0; i<7; i++) {
            float angle = (float)(((i+1)/2)*(i%2==1 ? 1 : -1)*Math.PI/5);
            Vec3 at = target.add(radius.yRot(angle));
            FlightPose facing = FlightPose.level(yaw(target.subtract(at)));
            if (!arena.permits(d.position(),at) || !world.clear(at,facing)
                    || !DomainAwareness.visible(d,at.add(facing.offset(0)),target.add(0,1,0))) continue;
            Vec3 forward = target.subtract(at).multiply(1,0,1).normalize();
            if (action == Action.RAPT) {
                Vec3 grab = target.add(0,2.2,0);
                Vec3 drop = grab.add(forward.scale(14)).add(0,BEDConfig.num(BEDConfig.DRAGON_RAPT_HEIGHT),0);
                if (!clearLeg(at,facing,grab,facing) || !clearLeg(grab,facing,drop,facing)
                        || !clearLeg(drop,facing,drop.add(forward.scale(10)).add(0,1.2,0),facing)) continue;
            } else if (action == Action.FRACAS) {
                Vec3 top = at.add(forward.scale(2)).add(0,4,0);
                if (!clearLeg(at,facing,top,facing) || !clearLeg(top,facing,target,facing)
                        || !clearLeg(target,facing,target.add(0,8,0),facing)) continue;
            } else if (action == Action.GALE || action == Action.LASER) {
                Vec3 strafe = target.subtract(forward.scale(action==Action.GALE ? 12 : 16))
                        .add(0,action==Action.GALE ? 5 : 10,0);
                if (!clearLeg(at,facing,strafe,facing)) continue;
            }
            if (clearLeg(d.position(),pose,at,facing)) return at;
            if (indirect == null) indirect = at;
        }
        return indirect;
    }

    public void transition(EnderDragon d) {
        pose(d);
        stop(d);
        Vec3 up = new Vec3(0,.04,0);
        if (world.clear(d.position(),pose)) {
            escape = null;
            if (!move(d,up,pose.steer(0,pose.yaw(),Vec3.ZERO),false))
                move(d,Vec3.ZERO,pose,false);
        } else escape(d,d.level().getGameTime(),true);
    }

    private double landingY;
    public void landingMode(double floor) { mode=SAFE_LANDING; landingY=floor; }

    void approach(EnderDragon d, Vec3 point, Vec3 look, long now, double speed) {
        mode = INTERCEPT;
        navigate(d, point, look, now, speed);
    }

    private void progress(Vec3 here, Vec3 goal, int interval) {
        boolean turning=progressPoint!=null && Math.abs(Mth.wrapDegrees(yaw(progressPoint.subtract(here))-pose.yaw()))>32;
        if (last != null) {
            actual = here.distanceTo(last);
            if (actual > 5) {
                reset();
                safe = previousSafe = null;
            } else if (progressPoint != null && distance > 1) {
                double gain = distance - here.distanceTo(progressPoint);
                turnTicks=turning ? turnTicks+1 : 0;
                if (actual < .025 || gain < .01 && (!turning || turnTicks>24)) blocked++;
                else if (gain > .04) blocked = failures = 0;
            } else if (actual < .025 && goal.distanceToSqr(here)>4) blocked++;
        }
        last = here;
        if (blocked == interval || blocked == 2*interval) {
            probeAt = 0;
            if (blocked == 2*interval && !route.searching()) route.clear();
        }
    }

    private void navigate(EnderDragon d, Vec3 point, Vec3 look, long now, double speed) {
        Vec3 here = d.position();
        int interval = BEDConfig.INTELLIGENCE.stall();
        progress(here,point,interval);
        if (escape != null && (now >= escapeUntil || escape.distanceToSqr(here) <= .36)) {
            escape = null;
            probeAt = 0;
        }
        if (blocked >= 4*interval || escape != null) {
            if (blocked == 4 * interval && graph != null) graph.lost(now);
            if (escape(d,now,false)) return;
            if (blocked >= 30*interval && failures >= 12*interval && now-restoredAt >= 600 && world.overlap) {
                Vec3 pointSafe = safe;
                FlightPose restorePose = safePose;
                if (pointSafe == null || pointSafe.distanceToSqr(here) <= .25 || !world.clear(pointSafe,restorePose)) {
                    pointSafe = previousSafe;
                    restorePose = previousSafePose;
                }
                if (pointSafe == null || pointSafe.distanceToSqr(here) <= .25 || pointSafe.distanceToSqr(here) > 48*48
                        || !arena.permits(here,pointSafe) || !world.clear(pointSafe,restorePose)) return;
                d.teleportTo(pointSafe.x,pointSafe.y,pointSafe.z);
                apply(d,pointSafe,restorePose,Vec3.ZERO);
                d.hasImpulse = d.hurtMarked = true;
                restoredAt = now;
                recoveries++;
                reset();
            }
            return;
        }
        escape = null;
        if(now<climbUntil) {
            var rise=new Vec3(0,Math.clamp(d.getDeltaMovement().y+.08,.10,.42),0);
            if(move(d,rise,pose.steer(0,pose.yaw(),rise),false)) {
                progressPoint=here.add(0,4,0);
                distance=4;
                return;
            }
            climbUntil=0;
        }
        Vec3 via = route.next(world,here,pose,point,now);
        Vec3 target = via == null ? point : via;
        Vec3 delta = target.subtract(here);
        Vec3 v = d.getDeltaMovement();
        double braking = FlightPhysics.braking(v.length());
        if (now >= probeAt && !route.searching()) {
            probeAt = now+4;
            Vec3 ahead = here.add(MovementPredictor.limit(delta, Math.max(19*speed,braking+6)));
            FlightPose aheadPose = delta.horizontalDistanceSqr() < .1 ? pose
                    : pose.steer(Math.clamp(Mth.wrapDegrees(yaw(delta)-pose.yaw()),-24,24),pose.yaw(),v);
            boolean obstructed = !world.sweep(here,pose,ahead,aheadPose,false);
            double horizon = Math.clamp(22 + braking / 2, 22, 36);
            Vec3 projected = here.add(MovementPredictor.limit(v.scale(horizon),42));
            danger = obstructed || v.lengthSqr()>.16 && !world.sweep(here,pose,projected,aheadPose,false);
            if(!danger && v.lengthSqr()>.16 && !world.spanClear(here,pose,projected,pose)) {
                checkWings=now;
                speed*=.73;
                // A fully retracted wing still blocked ahead needs a new route, not another fold.
                var folded=new FlightPose(pose.yaw(),pose.pitch(),pose.look(),pose.bank(),pose.trail(),1,1);
                if(!world.spanClear(here,folded,projected,folded)) {
                    danger=true;
                    obstructed=true;
                }
            }
            if (obstructed || via == null && (danger || blocked >= 2*interval)) {
                route.plan(here,pose,point,now);
                if (world.overlap && escape(d,now,false)) return;
            }
        }
        // Keep the route cue stable. Only measured lateral clearance controls the wings.
        if (via != null || danger || route.searching()) detourUntil = now + 4;
        if (via != null) mode = via.y > here.y+4 ? HIGH_ALTITUDE_ORBIT : TOWER_WEAVING;
        if (danger || route.searching()) speed *= .45;
        float course = delta.horizontalDistanceSqr()<.04 ? pose.yaw() : yaw(delta);
        Vec3 gaze = look.subtract(here);
        float aim = gaze.horizontalDistanceSqr()<.01 ? course : yaw(gaze);
        // Leave room to turn without coming to a dead stop while the next A* edge is evaluated.
        boolean brakingRoute=route.searching() && danger && v.lengthSqr()>.09;
        if(route.searching() && danger && !brakingRoute) {
            speed=Math.min(speed,.28);
            delta=new Vec3(0,4,0);
        }
        FlightPose steered=physics.advance(pose,v,delta,aim,speed,evading(now),brakingRoute);
        Vec3 motion=physics.velocity;
        progressPoint=target;
        distance=delta.length();
        if(move(d,motion,steered,false)) return;
        failures++;
        probeAt = 0;
        Vec3 brakingStep=v.subtract(MovementPredictor.limit(v,.20));
        if (brakingStep.lengthSqr()>.001 && move(d,brakingStep,pose,false)) return;
        physics.reset();
        stop(d);
        if(now<leftUntil || now<rightUntil) {
            if(move(d,new Vec3(0,.08,0),pose,false)) return;
        }
        if (world.overlap || blocked >= 4*interval) escape(d,now,false);
        else if (blocked >= interval) {
            // A vertical departure preserves body heading. Never kick a stopped dragon sideways.
            if (!move(d,new Vec3(0,.13,0),pose,false) && blocked>=2*interval) escape(d,now,false);
        }
    }

    private boolean escape(EnderDragon d, long now, boolean transition) {
        mode = EMERGENCY_ESCAPE;
        Vec3 here = d.position();
        if (escape != null && now < escapeUntil && here.distanceToSqr(escape) > .36) {
            Vec3 delta=escape.subtract(here);
            float yaw=delta.horizontalDistanceSqr()<.01?pose.yaw():yaw(delta);
            float turn=Mth.clamp(Mth.wrapDegrees(yaw-pose.yaw()),-8,8);
            double cap=Math.abs(Mth.wrapDegrees(yaw-pose.yaw()))>10?.09:.45;
            Vec3 step=MovementPredictor.limit(delta,cap);
            if(move(d,step,pose.steer(turn,yaw,step),true) || move(d,MovementPredictor.limit(delta,.09),pose,true)) return true;
        }
        escape = null;
        if (now < nextEscape) {
            stop(d);
            failures++;
            return false;
        }
        Vec3 back = safe == null || safe.distanceToSqr(here)<.04
                ? Perception.front(d).scale(-1) : safe.subtract(here).normalize();
        Vec3 separate = world.separation;
        for (int i=-3; i<24; i++) {
            double a = (i%8)*Math.PI/4;
            Vec3 dir = i == -3 ? separate : i == -2 ? new Vec3(0,1,0) : i == -1 ? back :
                    new Vec3(Math.cos(a),i<8 ? 0 : i<16 ? 1 : -.65,Math.sin(a)).normalize();
            if (dir.lengthSqr() < .1) continue;
            Vec3 end = here.add(dir.scale(transition ? 3 : 6));
            if (!world.sweep(here,pose,end,pose,true) || !world.clear(end,pose)) continue;
            if (!move(d,dir.scale(.09),pose,true)) continue;
            physics.reset();
            route.clear();
            progressPoint = escape = end;
            distance = here.distanceTo(end);
            escapeUntil = now+38;
            emergencyExits++;
            return true;
        }
        nextEscape = now+4;
        stop(d);
        failures++;
        return false;
    }

    void tick(EnderDragon d, ServerLevel level, DomainAwareness arena, Perception sensors,
              Perception.Contact c, ComboPlanner.Step plan, int phase, long now, Config cfg, boolean recovering) {
        int crystals = com.bich.shenron.reborn.world.EternityArena.get(level).alive();
        var course = graph.choose(d, world, pose, c, crystals, recovering || plan == ComboPlanner.Step.EXIT, now);
        mode = switch (course.leg()) {
            case PATROL, OBSERVE -> course.ring() == DragonFlightGraph.Ring.HIGH ? HIGH_ALTITUDE_ORBIT : PATROL;
            case APPROACH -> INTERCEPT;
            case ATTACK_PASS -> STRAFING;
            case EXIT, CLIMB, REJOIN -> RECOVERY;
        };
        double speed = cfg.flightSpeed(phase);
        if (course.leg() == DragonFlightGraph.Leg.ATTACK_PASS) speed *= 1.06;
        if (course.leg() == DragonFlightGraph.Leg.CLIMB) speed *= .82;
        if (sensors.dodge != null && now >= nextDodge && graph.leaving()) {
            dodgeUntil = now + 10;
            nextDodge = now + 65;
        }
        if (now < dodgeUntil && graph.leaving()) mode = EVASIVE_FLIGHT;
        waypoint = arena.constrain(course.waypoint(), level);
        navigate(d, waypoint, course.look(), now, speed);
    }
}
