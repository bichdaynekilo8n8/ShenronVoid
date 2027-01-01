package com.bich.shenron.reborn.monster.ai;

import com.bich.shenron.reborn.BEDConfig;
import com.bich.shenron.reborn.monster.BEDAttachments;
import com.bich.shenron.reborn.monster.FlightCue;
import com.bich.shenron.reborn.monster.DragonPhase3;
import com.bich.shenron.reborn.monster.Holds;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;
import static com.bich.shenron.reborn.monster.ai.Action.*;
import static com.bich.shenron.reborn.BEDConfig.INTELLIGENCE;

/** One transient brain per attachment. DragonSkills owns animation keyframes and vanilla phase handoff. */
public final class Controller {
    private GroundController walker = new GroundController();
    private boolean unsafeGround;
    private final Perception sensors = new Perception();
    private final ThreatTracker threats = new ThreatTracker();
    private final TargetSelector selector = new TargetSelector();
    private final UtilityAI utility = new UtilityAI();
    private final ComboPlanner combo = new ComboPlanner();
    private final HazardCoordinator hazards = new HazardCoordinator();
    private final Debug debug = new Debug();
    private final ArrayList<Entity> effects = new ArrayList<>();
    private final ArrayList<Entity> castShots = new ArrayList<>();
    private final ArrayList<Attempt> attempts = new ArrayList<>();
    public final FlightController flight = new FlightController();
    private final Map<String,Long> clocks;
    private DomainAwareness arena;
    private Perception.Contact focus;
    private long decisionAt, domainAt, recovery, begin, lastDecision, relocateUntil;
    private int phase = 1;
    private State state = State.OBSERVE;
    private boolean control, orbOut;

    private record Attempt(UUID target, Action action, long expires) {}

    public Controller(Map<String,Long> clocks) { this.clocks = clocks; }
    public boolean controls() { return control; }
    public boolean dormant() { return !control && state == State.OBSERVE && effects.isEmpty(); }

    public boolean trackedBeamAllowed(Vec3 point, double spacing) {
        int n = 0;
        for (Entity e : effects) {
            if (e instanceof com.bich.shenron.reborn.entity.SkyBeam beam && !beam.isRemoved() && !beam.cosmetic()) {
                if (++n >= 60 || point.subtract(beam.position()).horizontalDistanceSqr() < spacing*spacing) return false;
            }
        }
        return true;
    }

    public void shot(Entity effect) {
        castShots.add(effect);
        track(effect);
    }

    public void track(Entity effect) {
        effects.removeIf(Entity::isRemoved);
        if (effects.size() >= 96) effects.removeFirst().discard();
        effects.add(effect);
    }

    public void suspend(long now) {
        control = false;
        state = State.TRANSITION;
        flight.reset();
        walker = new GroundController();
        unsafeGround = false;
        recovery = relocateUntil = 0;
        focus = null;
        decisionAt = domainAt = 0;
        combo.cancel(now);
        hazards.clear();
        attempts.clear();
        for (var e : effects) if (!e.isRemoved()) e.discard();
        effects.clear();
        castShots.clear();
    }

    public void beginTick(EnderDragon d, ServerLevel level, long now, Vec3 orb) {
        begin = INTELLIGENCE.debug() ? System.nanoTime() : 0;
        control = true;
        orbOut = orb != null;
        phase = DragonPhase3.phase(d);
        if (arena == null || now >= domainAt) {
            arena = new DomainAwareness(d);
            domainAt = now + 16;
        }
        flight.bind(d,arena);
        sensors.update(d, level, now, arena, threats, orb, phase);
        for (int i = attempts.size()-1; i >= 0; i--) {
            Attempt test = attempts.get(i);
            if (now > test.expires) {
                threats.memory.get(test.target, now).outcome(test.action, now, false);
                attempts.remove(i);
            }
        }
    }

    public void endTick(EnderDragon dragon, ServerLevel level, long now, ServerPlayer castingAt) {
        var contact = castingAt == null ? focus : sensors.contacts.get(castingAt.getUUID());
        Entity target = contact != null && contact.visible ? level.getEntity(contact.id) : null;
        int id = target == null || !target.isAlive() ? 0 : target.getId();
        int maneuver = flight.evading(now) ? FlightCue.EVADE
                : flight.avoiding(now) ? FlightCue.DETOUR : FlightCue.FREE;
        FlightCue last = dragon.getExistingDataOrNull(BEDAttachments.FLIGHT);
        var pose=flight.pose(dragon);
        if(Math.min(pose.left(),pose.right())>.3f) maneuver=FlightCue.NARROW;
        int axes=pose.axes();
        if (last == null || last.target()!=id || last.maneuver()!=maneuver || (now&1)==0 && last.axes()!=axes)
            dragon.setData(BEDAttachments.FLIGHT,new FlightCue(id,maneuver,axes));
        debug.sample(begin, now, state, focus, utility, combo, flight);
    }

    public boolean due(long now) { return now >= decisionAt; }

    public ServerPlayer select(EnderDragon d, ServerLevel level, long now, boolean ground) {
        decisionAt = now + State.interval(phase, now + d.getId() + now/7);
        selector.resetScores();
        Perception.Contact missing = null;
        for (var c : sensors.contacts.values()) {
            if (!(level.getEntity(c.id) instanceof ServerPlayer p) || !DomainAwareness.valid(p,level)) continue;
            if (!c.visible) {
                if (missing == null || c.memory.seen > missing.memory.seen) missing = c;
                continue;
            }
            boolean immediate = c.distance < 12 && Math.abs(c.pos.y-d.getY()) <= 6;
            c.threat = ThreatTracker.score(c.memory, c.distance, c.distance > DomainAwareness.REACH ? .1 : c.sky ? 1 : .6,
                    c.chance, immediate) + (immediate && ground ? 32 : 0);
            selector.offer(c.id, c.threat);
        }
        UUID id = selector.choose(now);
        focus = id == null ? missing : sensors.contacts.get(id);
        if (id == null || !(level.getEntity(id) instanceof ServerPlayer p) || !sensors.clear(d,p)) {
            combo.cancel(now);
            if (focus != null) focus.visible = false;
            return null;
        }
        focus.memory.focus = Math.min(1, focus.memory.focus + Math.min(10, now-lastDecision)/82.0);
        lastDecision = now;
        boolean threatened = now < sensors.defendUntil && (focus.memory.crystal + focus.memory.orb > .15
                || sensors.defend != null && sensors.defend.distanceToSqr(focus.pos) < 38*38);
        combo.review(now, id, phase, ground, focus.wings, threatened, focus.distance);
        if (combo.step == ComboPlanner.Step.WAIT_ORB && (!orbOut || focus.distance > 52
                || threatened || !BEDConfig.on(BEDConfig.DRAGON_ORB))) combo.cancel(now);
        return p;
    }

    public Action choose(EnderDragon d, ServerPlayer p, long now, boolean ground, boolean wing, boolean tail,
                         boolean grab, Predicate<Action> enabled) {
        if (flight.escaping() || focus == null || !focus.visible || now < recovery || now < relocateUntil
                || !within(d,p) || d.distanceToSqr(p)>DomainAwareness.REACH*DomainAwareness.REACH || Holds.isHeld(p) || combo.step == ComboPlanner.Step.TAKEOFF
                || !ground && !flight.attackWindow() && !flight.preparationWindow()) return null;
        var c = focus;
        boolean danger = AntiCheese.retreat(c.memory,c.distance,sensors.nearBlast(d,now));
        if (combo.step == ComboPlanner.Step.DEFEND && c.distance > 32
                || combo.step == ComboPlanner.Step.INTERCEPT && (c.distance > 37 || c.angle < .68)) return null;
        boolean bitePath = !ground && c.distance >= 11 && c.distance <= 37 && c.angle > .68 && enabled.test(BITE)
                && UtilityAI.ready(clocks,BITE,now,combo.wants(BITE))
                && flight.corridor(d, intercept(d,p));
        var context = new SkillScorer.Context(phase, c.distance, c.pos.y - d.getY(), c.angle, c.chance,
                c.grounded, c.wings, c.blocking, c.bow, c.sky, !c.tower || c.portal, grab,
                bitePath, ground, wing, tail, c.cluster, c.pressure, danger, c.edge,
                INTELLIGENCE.learning(phase), INTELLIGENCE.pace());
        Action choice = utility.choose(context, c.memory, combo, now, a -> enabled.test(a)
                && (ground || flight.attackWindow() || a==VOID_STRAFING_RUN || a==CRYSTAL_RESONANCE
                      || a==ETERNITY_CROSS || a==FALL_OF_ETERNITY)
                && (a.lane != Lane.HEAVY && a != GALE || BEDConfig.num(BEDConfig.DRAGON_AIR_SKILL_CHANCE) > 0)
                && UtilityAI.ready(clocks, a, now, combo.wants(a))
                && (combo.step != ComboPlanner.Step.WAIT_ORB || a.melee() || a == GALE || c.distance > 52)
                && hazards.open(c.id, a, now+a.impact), INTELLIGENCE.debug());
        if (choice != null) {
            if (INTELLIGENCE.debug()) debug.reason("utility " + choice);
        } else debug.reason("cooldown, geometry or impact conflict");
        return choice;
    }

    public void maneuver(EnderDragon d, ServerLevel level, long now, boolean ground) {
        if (focus != null && (now-focus.memory.seen > 60 || !sensors.contacts.containsKey(focus.id))) focus = null;
        state = now < recovery ? State.RECOVERY : focus == null ? State.OBSERVE : State.MANEUVER;
        if (ground) unsafeGround = !walker.walk(d, level, flight, focus);
        else flight.tick(d, level, arena, sensors, focus, now < relocateUntil ? ComboPlanner.Step.EXIT : combo.step,
                phase, now, INTELLIGENCE, now < recovery);
    }

    public void castFlight(EnderDragon d,ServerLevel level,long now,boolean exiting) {
        flight.tick(d,level,arena,sensors,focus,exiting?ComboPlanner.Step.EXIT:ComboPlanner.Step.NONE,
                phase,now,INTELLIGENCE,exiting);
        state=exiting?State.EXIT:State.EXECUTE;
    }

    public Vec3 constrain(EnderDragon d,Vec3 at) { return arena.constrain(at,(ServerLevel)d.level()); }

    public boolean reserveArea(Vec3 at,double radius,long from,long end) {
        return hazards.reserveArea(at,radius,from,end);
    }

    public void clearArea() { hazards.clearArea(); }

    public boolean areaFree(Vec3 point,double radius,long tick) {
        return hazards.areaFree(point,radius,tick);
    }

    public boolean takeoff() { return unsafeGround || combo.step == ComboPlanner.Step.TAKEOFF; }
    public void leaveGround(long now) { unsafeGround = false; walker = new GroundController(); combo.cancel(now); relocateUntil = now + 22; }

    public boolean within(EnderDragon d, ServerPlayer p) {
        return arena!=null && arena.inside(p.position()) && d.distanceToSqr(p)<=DomainAwareness.APPROACH*DomainAwareness.APPROACH;
    }

    public boolean canSee(EnderDragon d, ServerPlayer p) { return sensors.clear(d, p); }

    public void approach(EnderDragon d, Vec3 point, Vec3 look, long now) {
        state = State.PREPARE;
        flight.approach(d, arena.constrain(point, (ServerLevel)d.level()), look, now, INTELLIGENCE.speed());
    }

    public void cast(Action a, ServerPlayer p, long now) {
        combo.committed(a,p.getUUID(),now);
        utility.used(a, now);
        hazards.reserve(p.getUUID(), a, now+a.impact);
        state = State.COMMIT;
    }

    public boolean clearWindow(ServerPlayer p, Action action, long now) {
        return hazards.open(p.getUUID(), action, now + action.impact);
    }

    public void advance(Action a, int age) {
        int exit = switch (a) {
            case ECLIPSE_DIVE -> 53;
            case FALL_OF_ETERNITY -> 207;
            default -> a.movingCast() ? a.duration - 12 : Integer.MAX_VALUE;
        };
        state = age < a.impact ? State.COMMIT : age < exit ? State.EXECUTE : State.EXIT;
        if (a == BITE || a == FRACAS || a == RAPT || a == ECLIPSE_DIVE && age < exit)
            flight.mode = State.Flight.DIVE_ATTACK;
        else if (a.melee()) flight.mode = State.Flight.GROUND_COMBAT;
        else flight.mode = State.Flight.STRAFING;
    }

    public void finished(Action a, ServerPlayer p, long now, State.Result result, String reason, boolean hit) {
        boolean done = result == State.Result.COMPLETED;
        if (!done) {
            hazards.cancel(p.getUUID());
            for (Entity shot : castShots) if (!shot.isRemoved()) shot.discard();
            if (!castShots.isEmpty()) attempts.removeIf(test -> test.action == a && test.target.equals(p.getUUID()));
        }
        castShots.clear();
        int initiative = Math.max(1, BEDConfig.num(BEDConfig.DRAGON_AIR_SKILL_CHANCE));
        int heavy = (int)Math.round(BEDConfig.num(BEDConfig.DRAGON_SKILL_COOLDOWN)*20*Math.sqrt(20.0/initiative));
        recovery = UtilityAI.recovery(clocks,a,now,INTELLIGENCE.recovery(),heavy,done,phase);
        if (BEDConfig.on(BEDConfig.DRAGON_SHOWCASE)) {
            recovery = now + Math.max(10, Math.round(BEDConfig.num(BEDConfig.DRAGON_SKILL_COOLDOWN)*20));
            clocks.put("dragon_skill", recovery);
        }
        if (result == State.Result.FAILED) threats.memory.get(p.getUUID(),now).outcome(a,now,false);
        if (done) {
            combo.executed(a, p.getUUID(), phase, focus != null && focus.wings, now);
            if (!a.projectile()) threats.memory.get(p.getUUID(), now).outcome(a, now, hit);
        } else {
            combo.cancel(now);
            if (result == State.Result.FAILED) relocateUntil = now + 34;
            clocks.merge(a.key, now+34, Math::max);
        }
        state = State.RECOVERY;
        if (INTELLIGENCE.debug()) debug.reason(a+" "+result+" "+reason);
    }

    public Vec3 predict(EnderDragon d, ServerPlayer p, double ticks) {
        var c = sensors.contacts.get(p.getUUID());
        if (c == null || !c.visible) return c == null ? d.position() : c.pos;
        return p.position().add(MovementPredictor.lead(c.memory, d.position(), ticks,
                INTELLIGENCE.prediction(phase), INTELLIGENCE.learning(phase)));
    }

    public Vec3 intercept(EnderDragon d, ServerPlayer p) {
        Vec3 aim = predict(d,p,19);
        Vec3 heading = aim.subtract(d.position()).multiply(1,0,1).normalize();
        return aim.subtract(heading.scale(6.2)).add(0, 1.25, 0);
    }

    public Vec3 landing(EnderDragon d, ServerPlayer p) {
        var c = sensors.contacts.get(p.getUUID());
        Vec3 aim = predict(d,p,10);
        if (arena.layout != null && aim.subtract(arena.podium).horizontalDistanceSqr() < 22 * 22
                && com.bich.shenron.reborn.world.EternityArena.get((ServerLevel)d.level()).alive() == 0) {
            Vec3 rim = arena.podium.add(aim.subtract(arena.podium).multiply(1,0,1).normalize().scale(12));
            if (flight.path(d, rim.subtract(d.position()), rim.add(0, 8, 0))) return rim;
        }
        return c != null && c.visible && c.cluster > 0 ? aim.lerp(sensors.clusterCenter(c), .45) : aim;
    }

    public double spread(ServerPlayer p) {
        var c = sensors.contacts.get(p.getUUID());
        return c == null ? 0 : Math.clamp(c.memory.dodge*INTELLIGENCE.learning(phase), -1, 1);
    }

    public void damage(ServerPlayer p, float amount, long now) {
        threats.record(p.getUUID(), now, ThreatTracker.Event.DAMAGE, amount);
    }

    public void asset(ServerPlayer p, Vec3 at, boolean crystal, long now) {
        threats.record(p.getUUID(), now, crystal ? ThreatTracker.Event.CRYSTAL : ThreatTracker.Event.ORB, crystal ? 1 : .6);
        sensors.defend(at,now);
    }

    public void explosion(Vec3 at, long now) {
        sensors.blast = at;
        sensors.blastUntil = now + 36;
        for (var c : sensors.contacts.values()) {
            if (c.visible && c.pos.distanceToSqr(at) < 9*9)
                threats.record(c.id, now, ThreatTracker.Event.BLAST, .52);
        }
    }

    public boolean claim(ServerPlayer p, Action a, long now) {
        return !Holds.isHeld(p) && hazards.claim(p.getUUID(), a, now);
    }
    public boolean protectedAt(ServerPlayer p, long now) {
        return Holds.isHeld(p) || hazards.protectedAt(p.getUUID(),now);
    }

    public void launched(ServerPlayer p, Action a, long now, int travel) {
        if (attempts.size() >= 48) attempts.removeFirst();
        attempts.add(new Attempt(p.getUUID(), a, now+travel));
    }

    public void confirmed(ServerPlayer p, Action a, long now) {
        for (int i = 0; i < attempts.size(); i++) {
            Attempt test = attempts.get(i);
            if (test.target.equals(p.getUUID()) && test.action == a) {
                threats.memory.get(test.target, now).outcome(a, now, true);
                attempts.remove(i);
                return;
            }
        }
    }

    public double supportScore(ServerPlayer p, Action a, long now, int warning) {
        UUID id = p.getUUID();
        if (!control || arena == null || !arena.inside(p.position()) || Holds.isHeld(p)
                || !hazards.open(id, a, now+warning)) return Double.NEGATIVE_INFINITY;
        boolean chain = a == ORB && combo.awaitingOrb(id,now);
        if (focus != null && focus.id.equals(id) && state == State.EXECUTE && !chain) return Double.NEGATIVE_INFINITY;
        var c = sensors.contacts.get(id);
        double value = c == null || !c.visible ? 0 : c.threat*.22 + c.pressure*20 + c.cluster*4
                + c.memory.success(a,now)*4 + (a == ORB ? c.memory.orb*12 : c.memory.heal*8);
        return value + (chain ? 30 : 0) - hazards.recent(id,a,now)*32
                - (focus != null && focus.id.equals(id) && !chain ? 7 : 0);
    }

    public Vec3 orbPost(EnderDragon dragon,ServerLevel level,long now) {
        if (arena==null || !control) return null;
        Vec3 best=null;
        double value=Double.NEGATIVE_INFINITY;
        for (var c:sensors.contacts.values()) {
            if (!c.visible || !c.sky || c.edge || c.distance>DomainAwareness.ORB_RANGE
                    || !(level.getEntity(c.id) instanceof ServerPlayer p) || !DomainAwareness.valid(p,level)) continue;
            Vec3 aim=predict(dragon,p,14);
            Vec3 from=aim.subtract(arena.podium).multiply(1,0,1);
            Vec3 at=arena.podium.add(MovementPredictor.limit(from,54)).add(0,17,0);
            if (!arena.inside(at) || !DomainAwareness.visible(dragon,at,aim.add(0,1,0))
                    || !DomainAwareness.visible(dragon,dragon.head.position(),at)) continue;
            double score=supportScore(p,ORB,now,22);
            if (score>value) { best=at;value=score; }
        }
        return best;
    }

    public ServerPlayer rainTarget(ServerLevel level, long now, int warning, double area) {
        if (!control || arena == null) return null;
        ServerPlayer best = null;
        double high = Double.NEGATIVE_INFINITY;
        for (var c : sensors.contacts.values()) {
            if (!c.visible || !c.sky || !c.grounded || c.pos.subtract(arena.podium).horizontalDistanceSqr() > area*area
                    || !(level.getEntity(c.id) instanceof ServerPlayer p) || !DomainAwareness.valid(p,level)) continue;
            double score = supportScore(p, RAIN, now, warning);
            if (score > high && hazards.recent(c.id, RAIN, now) < .65) {
                best = p;
                high = score;
            }
        }
        return best;
    }

    public void orbFired(ServerPlayer p, long now) {
        if (focus != null && focus.visible && focus.id.equals(p.getUUID())
                && state != State.COMMIT && state != State.EXECUTE && BEDConfig.on(BEDConfig.DRAGON_LASER))
            combo.executed(ORB,focus.id,phase,false,now);
    }

    public void support(ServerPlayer p, Action action, long now, int warning) {
        hazards.reserve(p.getUUID(), action, now+warning);
        launched(p,action,now,warning+6);
        if (action == RAIN && phase == 3 && focus != null && focus.id.equals(p.getUUID())
                && state != State.EXECUTE && state != State.COMMIT && BEDConfig.on(BEDConfig.DRAGON_PLASMA)
                && (!orbOut || focus.cluster > 0 || focus.memory.dodge > .3))
            combo.wrath(p.getUUID(),now);
        else if (action == RAIN && orbOut && focus != null && focus.id.equals(p.getUUID())
                && state != State.EXECUTE && state != State.COMMIT
                && BEDConfig.on(BEDConfig.DRAGON_ORB) && BEDConfig.on(BEDConfig.DRAGON_LASER)
                && BEDConfig.on(BEDConfig.DRAGON_PLASMA) && BEDConfig.num(BEDConfig.DRAGON_AIR_SKILL_CHANCE) > 0
                && clocks.getOrDefault(LASER.key,0L) <= now+75)
            combo.executed(action,p.getUUID(),phase,false,now);
    }
}
