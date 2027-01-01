package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FractureField;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.FracturePacket.ActiveEffect;
import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.RelicVisualPath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Priority.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class RelicCinematics {
    private static final Vec3 UP = SkillMeshes.UP;
    private static final double GOLDEN = 2.39996323;
    private static final CombatBursts.Cue[] RELIC_CUES = java.util.Arrays.stream(CombatBursts.Cue.values())
            .filter(CombatBursts.Cue::relic).toArray(CombatBursts.Cue[]::new);
    private static final RelicEnergy[] ENERGY = RelicEnergy.values();
    private static final Map<Identity, Passage> PASSAGES = new HashMap<>();
    private static final EnumMap<RelicEnergy, Look> SOURCES = new EnumMap<>(RelicEnergy.class);
    private static final Look SILVER = new Look(RELIC_SILVER_CORE,RELIC_SILVER_BURST);
    private static final Look UNION = new Look(RELIC_CONVERGENCE_CORE,RELIC_CONVERGENCE_BURST);
    private static ClientLevel world;
    private static long lastTick = Long.MIN_VALUE;
    private static long sweep;

    static {
        SOURCES.put(RelicEnergy.ABYSSAL,new Look(RELIC_ABYSS_CORE,RELIC_ABYSS_BURST));
        SOURCES.put(RelicEnergy.DESTRUCTION,new Look(RELIC_RUIN_CORE,RELIC_RUIN_BURST));
        SOURCES.put(RelicEnergy.ETERNITY,new Look(RELIC_ETERNITY_CORE,RELIC_ETERNITY_BURST));
    }

    record Look(SkillMeshes.Asset core, SkillMeshes.Asset burst) {
        void model(Object key, Vec3 at, Vec3 axis, double width, double height, double depth, double gain, double age) {
            SkillMeshes.model(core,key,at,axis,width,height,depth,gain,age,BODY);
        }

        void ground(Object key, Vec3 at, double radius, double gain, double age) {
            SkillMeshes.ground(burst,key,at,radius,radius,gain,age,CUE);
        }
    }

    private record Identity(Kind kind, RelicEnergy energy, long start, int actor, FracturePacket.Link link) {}
    private record Lane(Object owner, int lane) {}

    static final class Passage {
        final Identity id;
        final long owner;
        final Lane[] lanes = new Lane[24];
        final long received;
        Effect effect;
        Vec3 source;
        Vec3 sourceRight, sourceLeft;
        Vec3 from, to;
        java.util.UUID seal;
        long seen;
        boolean trackedHolder, trackedBoss;
        int previous = -1;
        long cancel = -1;
        double retract;

        Passage(Identity id, Effect effect, long received) {
            this.id = id;
            this.received = received;
            this.owner = 0x52454C4943000000L ^ ((id.start * 131 + id.hashCode()) << 2);
            this.effect = effect;
            for (int i=0;i<lanes.length;i++) lanes[i]=new Lane(id,i);
        }
    }

    private RelicCinematics() {}

    static Look silver() { return SILVER; }

    static Look look(RelicEnergy energy) { return energy == null ? UNION : SOURCES.get(energy); }

    static int detail(Minecraft mc, boolean reduced) {
        if (reduced || mc.getFps() < 36) return 0;
        int requested = CovenantClientConfig.GUARDIAN_QUALITY.get().ordinal();
        return Math.min(requested, mc.getFps() < 52 ? 1 : 3);
    }

    static boolean handles(Kind kind) {
        return switch (kind) {
            case CLAIM, RELIC_TARGET, RELIC_CHANNEL, ABSORPTION, FINAL_CONVERGENCE,
                    AWAKENING, GUARDIAN_READY, GUARDIAN_DENIED, GUARDIAN_ACTIVE -> true;
            default -> false;
        };
    }

    private static Passage passage(ActiveEffect active) {
        var effect=active.effect();
        long start = effect.kind()==Kind.RELIC_TARGET ? 0 : effect.started() >= 0 ? effect.started() : active.at();
        var id=new Identity(effect.kind(),effect.energy(),start,
                effect.kind()==Kind.ABSORPTION || effect.kind()==Kind.FINAL_CONVERGENCE ? 0 : effect.actorId(),effect.link());
        var state=PASSAGES.computeIfAbsent(id,k -> new Passage(k,effect,active.at()));
        if (state.effect.actorId()!=effect.actorId()) {
            state.trackedHolder=false;
            state.seal=null;
            state.cancel=-1;
        }
        if (!state.effect.origin().equals(effect.origin())) state.source=null;
        state.effect=effect;
        return state;
    }

    static void draw(RenderLevelStageEvent event, Minecraft mc, boolean reduced) {
        var level=mc.level;
        if (!CovenantClientConfig.REALITY_EFFECTS.get() || level == null || ShaderPackState.shadowPass()) return;
        int detail=detail(mc,reduced);
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye=event.getCamera().getPosition();
        var ribbons = new RelicEnergyRender(event, detail, 0x52454c4943000000L);
        for (var active : RelicPreview.effects(level)) {
            var e=active.effect();
            if (!handles(e.kind())) continue;
            double age=sceneAge(level,active,partial);
            if (age < 0 || age >= e.duration()) continue;
            var state=passage(active);
            double tail=state.cancel < 0 ? 1 : 1-smooth(level.getGameTime()-state.cancel+partial,0,12);
            if (tail <= 0 || state.cancel >= 0 && e.kind()==Kind.RELIC_CHANNEL) continue;
            var target=state.cancel >= 0 && state.to != null ? state.to : target(level,state,partial);
            double distance=Math.min(eye.distanceTo(e.origin()),eye.distanceTo(target));
            boolean longLink=e.energy()==RelicEnergy.ETERNITY && e.kind().relicLink();
            if (distance>(longLink ? 264 : 138)) continue;
            var bounds=new AABB(e.origin(),target).inflate(longLink ? 12 : 8);
            if (!bounds.contains(eye) && !event.getFrustum().isVisible(bounds)) continue;
            double gain=tail*e.strength()*(1-smooth(distance,longLink?194:78,longLink?264:138));
            if (reduced) gain*=.79;
            switch(e.kind()) {
                case ABSORPTION -> absorption(level,state,target,age,gain,partial,detail==0,ribbons);
                case CLAIM -> claim(level,state,target,age,gain,ribbons);
                case FINAL_CONVERGENCE -> convergence(level,state,target,age,gain,detail,ribbons);
                case RELIC_CHANNEL, RELIC_TARGET -> RelicResonanceRenderer.draw(level,state.effect,state.lanes,target,age,
                        Math.max(age,level.getGameTime()-state.received+partial),gain,partial,detail==0,ribbons);
                case AWAKENING -> awakening(level,state,target,age,gain,partial,detail==0,ribbons);
                case GUARDIAN_READY, GUARDIAN_DENIED, GUARDIAN_ACTIVE -> {
                    double t=age/e.duration();
                    look(e.energy()).model(state.lanes[0],target.add(0,.7+t,0),UP,.38+t,.63,.38+t,
                            gain*Math.sin(t*Math.PI)*.55,age);
                }
                default -> { }
            }
        }
        for (var state:PASSAGES.values()) {
            if (state.id.kind!=Kind.RELIC_CHANNEL || state.cancel<0 || state.from==null || state.to==null) continue;
            double age=level.getGameTime()-state.cancel+partial;
            if(age>=0 && age<12) {
                RelicResonanceRenderer.channel(ribbons,state.effect.energy(),state.from,state.to,
                        state.retract*RelicVisualPath.channelTravel(age,true),.17,(1-smooth(age,0,12))*.83,state.previous+age);
            }
        }
    }

    private static double sceneAge(ClientLevel level, ActiveEffect active,double partial) {
        var e=active.effect();
        if(e.kind()==Kind.AWAKENING && e.started()>=0)
            return Math.max(e.elapsed(),level.getGameTime()-e.started()+partial);
        return active.age(level.getGameTime(),partial);
    }

    static double targetGlowAge(ActiveEffect active,double age) {
        return age + Math.max(0,active.at()-passage(active).received);
    }

    private static Vec3 target(ClientLevel level, Passage state, float partial) {
        var effect = state.effect;
        int id=effect.kind().relicLink() ? effect.holderId() : effect.actorId();
        if(level.getEntity(id) instanceof Player player && player.isAlive()) {
            if (effect.kind().relicLink()) return RelicHand.destination(player,effect.offHand(),effect.energy(),partial);
            var energy=effect.kind()==Kind.FINAL_CONVERGENCE || effect.kind()==Kind.CLAIM ? null : effect.energy();
            return RelicHand.destination(player,state.seal,energy,partial);
        }
        return effect.destination()==null ? effect.origin() : effect.destination();
    }

    private static void anchor(ClientLevel level,Passage state,float partial) {
        if(state.source!=null) return;
        var effect=state.effect;
        var receipt=effect.source();
        if(receipt!=null && level.getEntity(receipt.id()) instanceof LivingEntity boss
                && boss.getUUID().equals(receipt.uuid()) && boss.position().distanceToSqr(effect.origin())<18*18) {
            state.source=GuardianAwakeningVfx.socketPoint(boss,effect.energy(),0,partial);
            state.sourceRight=GuardianAwakeningVfx.socketPoint(boss,effect.energy(),1,partial);
            state.sourceLeft=GuardianAwakeningVfx.socketPoint(boss,effect.energy(),2,partial);
        } else {
            Vec3 fallback=effect.origin();
            long tick=effect.started();
            var captured=receipt==null ? null : GuardianAwakeningVfx.archived(receipt.uuid(),0,tick,fallback);
            state.source=captured==null ? fallback : captured;
            var right=receipt==null ? null : GuardianAwakeningVfx.archived(receipt.uuid(),1,tick,fallback);
            var left=receipt==null ? null : GuardianAwakeningVfx.archived(receipt.uuid(),2,tick,fallback);
            state.sourceRight=right==null ? state.source.add(1.13,-.38,0) : right;
            state.sourceLeft=left==null ? state.source.add(-1.13,-.38,0) : left;
        }
    }

    static Vec3 absorptionAt(ClientLevel level,ActiveEffect active) {
        var state=passage(active);
        anchor(level,state,0);
        var fx=state.effect;
        return RelicVisualPath.absorption(fx.energy(),state.source,target(level,state,0),active.age(level.getGameTime(),0));
    }

    private static void absorption(ClientLevel level,Passage state,Vec3 target,double age,double gain,float partial,
                                   boolean reduced, RelicEnergyRender ribbons) {
        var energy=state.effect.energy();
        if(energy==null) return;
        anchor(level,state,partial);
        var style=look(energy);
        var visual=RelicEnergyRender.Profile.of(energy);
        Vec3 center=RelicVisualPath.absorption(energy,state.source,target,age);
        Vec3 prior=RelicVisualPath.absorption(energy,state.source,target,age-1.25);
        Vec3 axis=center.subtract(prior).add(0,.02,0);
        double seal=smooth(age,196,223);
        double form=smooth(age,15,78);
        double visible=gain*smooth(age,0,14)*(1-smooth(age,219,240));
        double heartbeat=energy==RelicEnergy.ABYSSAL ? 1+.12*RelicVisualPath.heartbeatPulse(age) : 1;
        double size=(.31+.69*form)*(1-.86*seal)*heartbeat*ribbons.nearScale(center);
        double height=switch (energy) {
            case ABYSSAL -> 1.46;
            case DESTRUCTION -> .86;
            case ETERNITY -> 1.18;
        };
        style.model(state.lanes[0],center,axis,size,size*height,size,visible,age);
        ribbons.veil(visual,center,size*1.68,visible*.61,age);
        if(age<124) {
            int count=energy==RelicEnergy.DESTRUCTION ? 3 : reduced ? 2 : 4;
            double strength=visible*(1-smooth(age,92,124));
            for(int i=0;i<count;i++) {
                double a=i*GOLDEN+age*.067;
                Vec3 from=energy==RelicEnergy.DESTRUCTION ? i==0 ? state.source : i==1 ? state.sourceRight : state.sourceLeft
                        : state.source.add(Math.cos(a)*.96,-.16+i*.4,Math.sin(a)*.96);
                RelicResonanceRenderer.channel(ribbons,energy,from,center,1,.24+form*.24,strength*.83,age+i*7);
            }
        }
        if (age > 112 && age < 226) {
            double power=visible*smooth(age,112,135)*(1-smooth(age,207,226));
            ribbons.veil(visual, center, .31 + size * .73, power * .57, age);
        }
        if (age > 194) {
            double wind=smooth(age,194,206)*(1-smooth(age,209,232));
            double local=ribbons.nearScale(target);
            Vec3 crossing=target.subtract(center).normalize();
            Vec3 side=crossing.cross(UP).normalize();
            if (side.lengthSqr()<1e-8) side=new Vec3(1,0,0);
            Vec3 ring=side;
            ribbons.stream(visual,t -> {
                double angle=age*.26+t*Math.TAU*(energy==RelicEnergy.DESTRUCTION ? 1.3 : .86);
                double radius=(1-t)*(.69-.53*seal)*local;
                return center.lerp(target,t).add(ring.scale(radius*Math.cos(angle))).add(0,radius*Math.sin(angle),0);
            },.17*local,visible*wind,age,true);
            double scale=seal*local;
            style.model(state.lanes[11],target,UP,.31*scale,.29*scale,.31*scale,visible*wind*.84,age);
        }
    }

    private static void claim(ClientLevel level, Passage state,Vec3 target,double age,double gain,RelicEnergyRender ribbons) {
        double progress=smooth(age,1,19)*(1-smooth(age,33,44));
        Vec3 center=RelicVisualPath.claim(state.effect.origin(),target,age);
        Vec3 last=RelicVisualPath.claim(state.effect.origin(),target,age-4);
        double taper=ribbons.nearScale(center);
        SILVER.model(state.lanes[0],center,center.subtract(last),.21*taper,.36*taper,.19*taper,gain*progress,age);
        ribbons.stream(RelicEnergyRender.Profile.SILVER,
                t -> RelicVisualPath.claim(state.effect.origin(),target,age-(1-t)*12),.14+.15*taper,gain*progress,age,true);
        if(age>24) {
            double closure=smooth(age,24,31)*(1-smooth(age,35,44));
            double scale=ribbons.nearScale(target);
            SILVER.model(state.lanes[2],target,UP,.27*scale,.47*scale,.27*scale,gain*closure,age);
        } else ground(level,SILVER,state.lanes[3],state.effect.origin(),.7+age*.065,gain*(1-smooth(age,9,25)),age);
    }

    static void ground(ClientLevel level,Look look,Object key,Vec3 center,double radius,double gain,double age) {
        double y=FractureField.floor(level,center.add(0,1,0),8);
        if(Double.isFinite(y)) look.ground(key,new Vec3(center.x,y+.036,center.z),radius,gain,age);
    }

    private static void convergence(ClientLevel level,Passage state,Vec3 at,double age,double gain,int detail,
                                    RelicEnergyRender ribbons) {
        double release=smooth(age,108,115)*(1-smooth(age,120,140));
        double fade=smooth(age,16,31)*(1-smooth(age,101,110));
        double local=ribbons.nearScale(at);
        for(var energy:ENERGY) {
            int i=energy.ordinal();
            Vec3 lead=at.lerp(RelicVisualPath.convergence(energy,at,age,0),local);
            Vec3 last=at.lerp(RelicVisualPath.convergence(energy,at,age,5),local);
            var style=look(energy);
            style.model(state.lanes[i],lead,lead.subtract(last),.31*local,.43*local,.31*local,fade*gain,age);
            var profile=RelicEnergyRender.Profile.of(energy);
            ribbons.stream(profile,t -> at.lerp(RelicVisualPath.convergence(energy,at,age,
                    (1-t)*(energy==RelicEnergy.DESTRUCTION?8:16)),local),.24*local,fade*gain*.95,age,true);
            ribbons.veil(profile,lead,.48*local,fade*gain*.49,age);
        }
        double compression=smooth(age,89,106)*(1-smooth(age,109,117));
        double core=(.13+.41*compression)*local;
        UNION.model(state.lanes[9],at,UP,core,core,core,compression*gain,age);
        if (detail>=2 && local>.75) FractureLens.skill(at,2.75,compression*gain*.43,age,true);
        if(release>.01) {
            for (var energy : ENERGY) {
                double angle=energy.ordinal()*Math.TAU/3+age*.16;
                Vec3 color=at.add(Math.cos(angle)*release*.52*local,0,Math.sin(angle)*release*.52*local);
                ribbons.veil(RelicEnergyRender.Profile.of(energy),color,(.65+release*.38)*local,release*gain*.62,age);
            }
            double pulseScale=local*local;
            double radius=(1.2+release*1.15)*pulseScale;
            SILVER.model(state.lanes[10],at,UP,radius,(.22+release*.38)*pulseScale,radius,
                    release*gain*(CovenantClientConfig.REALITY_REDUCED_FLASH.get()?.42:.67),age);
            for(int i=0;i<3+detail*2;i++) {
                var point=at.add(Math.cos(i*GOLDEN),0,Math.sin(i*GOLDEN)).lerp(at,1-((age-108)*.22));
                ground(level,UNION,state.lanes[13+i],point,1.2+(age-108)*.28,release*gain*.52,age+i);
            }
        }
        if(age>=119) UNION.model(state.lanes[21],at,UP,.24*local,.37*local,.24*local,(1-smooth(age,131,140))*gain,age);
    }

    private static void awakening(ClientLevel level,Passage state,Vec3 target,double age,double gain,float partial,
                                  boolean reduced, RelicEnergyRender ribbons) {
        var e=state.effect;
        if(e.energy()==null) return;
        var boss=GuardianAwakeningVfx.actor(level,e);
        Vec3 core=boss==null ? e.origin().add(0,2,0):GuardianAwakeningVfx.socketPoint(boss,e.energy(),0,partial);
        var style=look(e.energy());
        var profile=com.bich.shenron.world.fracture.GuardianAwakening.forEnergy(e.energy());
        double release=age-profile.burst;
        double a=gain*smooth(age,2,16)*(1-smooth(age,profile.burst+11,profile.burst+42));
        double size=(e.energy()==RelicEnergy.ETERNITY?1.8:.72)*(1+.85*smooth(release,-2,5));
        style.model(state.lanes[0],core,UP,size,size*1.34,size,a,age);
        var visual=RelicEnergyRender.Profile.of(e.energy());
        ribbons.veil(visual,core,size*1.42,a*.52,age);
        if(age<profile.transform && target.distanceTo(core)>1)
            RelicResonanceRenderer.channel(ribbons,e.energy(),target,core,smooth(age,profile.infusion,profile.infusion+12),.28,
                    a*(1-smooth(age,profile.transform-9,profile.transform)),age);
        double spread=smooth(age,profile.transform,profile.compression);
        if (boss!=null && a>.02 && spread>.01) {
            for (int i=1;i<=3;i++) {
                var socket=GuardianAwakeningVfx.socketPoint(boss,e.energy(),i,partial);
                RelicResonanceRenderer.channel(ribbons,e.energy(),core,socket,spread,.21,a*.74,age+i*5);
            }
        }
        if(release>=0) ground(level,style,state.lanes[4],core,1+release*.47,a*(reduced?.48:.78),age);
    }

    static void photon(ClientLevel level) {
        if (!CovenantClientConfig.REALITY_EFFECTS.get()) return;
        long now = level.getGameTime();
        var cinematic = RelicPreview.scene(level);
        if (cinematic != null && !cinematic.packet().created() && !cinematic.packet().collected())
            FracturePresentationVfx.formation(level, cinematic.packet().scene(), cinematic.age(now, 0));

        for (var active : RelicPreview.effects(level)) {
            var e = active.effect();
            var energy = e.energy();
            var style = FracturePresentationVfx.style(energy);
            double age = sceneAge(level, active, 0);
            if (age < 0 || age >= e.duration() || e.strength() <= 0) continue;
            long cast = e.started() >= 0 ? e.started() : active.at();
            switch (e.kind()) {
                case RELIC_CHANNEL -> {
                    if (energy == null || e.link() == null || !(level.getEntity(e.holderId()) instanceof Player player)
                            || !player.isAlive()) continue;
                    if (!RelicPreview.owns(e) && player == Minecraft.getInstance().player && (!player.isUsingItem()
                            || e.offHand() != (player.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND))) continue;
                    var from = RelicHand.capturedPosition(player, e.offHand(), 0, energy.ordinal() + 1);
                    var core = RelicResonanceRenderer.core(level, e, 0);
                    if (from == null && RelicPreview.owns(e)) from = e.destination();
                    if (from == null || core == null) continue;
                    var head = RelicVisualPath.channelHead(energy, from, core, age);
                    double load = smooth(age, 12, 154);
                    double power = smooth(age, 0, 10) * (1 - .75 * smooth(age, 195, e.duration()));
                    power *= .7 + .25 * RelicEnergyRender.Profile.of(energy).pulse(age, .5);
                    FracturePresentationVfx.stream(level, style + "_beam", e.link().boss(), cast, 0,
                            from, head, .105 + .17 * load, power);
                    FracturePresentationVfx.point(level, style + "_core", e.link().boss(), cast, 1, head,
                            .18 + .53 * load, power * .81);
                    if (age > 102 && showLinkBranches()) {
                        var boss = level.getEntity(e.actorId());
                        if (boss instanceof LivingEntity living && living.getUUID().equals(e.link().boss())) {
                            int lanes = energy == RelicEnergy.DESTRUCTION ? 3 : 2;
                            double split = smooth(age, 102, 157);
                            for (int lane = 0; lane < lanes; lane++) {
                                var socket = GuardianAwakeningVfx.socketPoint(living, energy,
                                        energy == RelicEnergy.ETERNITY ? lane + 2 : lane + 1, 0);
                                FracturePresentationVfx.stream(level, style + "_beam", e.link().boss(), cast, lane + 2,
                                        core, core.lerp(socket, split), .12 + .06 * split, power * split * .62);
                            }
                        }
                    }
                }
                case ABSORPTION, CLAIM, FINAL_CONVERGENCE -> {
                    var state = passage(active);
                    if (state.cancel >= 0) continue;
                    Vec3 end = target(level, state, 0);
                    var owner = level.getEntity(e.actorId());
                    var uuid = e.source() != null ? e.source().uuid() : owner == null
                            ? new java.util.UUID(0x52454c4943465800L, cast) : owner.getUUID();
                    if (e.kind() == Kind.ABSORPTION && energy != null) {
                        anchor(level, state, 0);
                        var at = RelicVisualPath.absorption(energy, state.source, end, age);
                        double power = smooth(age, 5, 52) * (1 - smooth(age, 219, e.duration()));
                        FracturePresentationVfx.point(level, style + "_wake", uuid, cast, 0, at, .34, power);
                        if (age < 124) {
                            FracturePresentationVfx.stream(level, style + "_beam", uuid, cast, 1, state.source,
                                    at, .42, power * (1 - smooth(age, 94, 124)));
                        }
                        if (age >= 194) {
                            FracturePresentationVfx.stream(level, style + "_beam", uuid, cast, 2, at,
                                    end, .21, power * smooth(age, 194, 212));
                        }
                        if (age >= 218 && age <= 220)
                            FracturePresentationVfx.once(level, style + "_burst", uuid, cast, 3, cast + 218, end, .53, .87);
                    } else if (e.kind() == Kind.CLAIM) {
                        var at = RelicVisualPath.claim(e.origin(), end, age);
                        FracturePresentationVfx.point(level, style + "_wake", uuid, cast, 5, at, .24,
                                smooth(age, 0, 8) * (1 - smooth(age, 29, 44)));
                    } else if (e.kind() == Kind.FINAL_CONVERGENCE) {
                        for (var current : ENERGY) {
                            int lane = current.ordinal();
                            var at = RelicVisualPath.convergence(current, end, age, 0);
                            double gather = smooth(age, 18, 52) * (1 - smooth(age, 102, 111));
                            FracturePresentationVfx.point(level, FracturePresentationVfx.style(current) + "_wake",
                                    uuid, cast, lane, at, .28, gather);
                        }
                        if (age >= 110 && age <= 112)
                            FracturePresentationVfx.once(level, style + "_burst", uuid, cast, 9, cast + 110, end, 1.4, 1.15);
                    }
                }
                case GUARDIAN_DENIED -> {
                    if (level.getEntity(e.actorId()) instanceof Player player && age <= 2)
                        FracturePresentationVfx.once(level, "relic/destruction_burst", player.getUUID(),
                                cast, 0, cast, e.origin(), .31, .73);
                }
                default -> { }
            }
        }
    }

    private static boolean showLinkBranches() {
        return VfxDirector.decorationRoom() && !CinematicMaterials.reduced();
    }

    static void tick(Minecraft mc) {
        var level=mc.level;
        if(level!=world){clear();world=level;}
        if(level==null || mc.isPaused() || mc.player==null) return;
        long now=level.getGameTime();
        // Sound leases advance every client tick even when the server clock is corrected or frozen.
        boolean visuals=lastTick!=now && CovenantClientConfig.REALITY_EFFECTS.get();
        sweep++;
        lastTick=now;
        var cinematic=RelicPreview.scene(level);
        if(cinematic!=null && !cinematic.packet().created() && !cinematic.packet().collected()) {
            var shot=cinematic.packet().scene();
            int age=(int)cinematic.age(now,0);
            RelicAudioController.formation(shot,age);
            if(visuals && age>=40 && age<=426 && age%13==3) {
                var gathering=shot.dragon().lerp(shot.relic().add(EndFractureCinematic.heart(shot,age)),smooth(age,55,250));
                particles(level,CombatBursts.Cue.RELIC_FORMATION,shot.relic(),now,gathering,UP);
            }
        } else RelicAudioController.endFormation();
        for(var active:RelicPreview.effects(level)) {
            var effect=active.effect();
            var kind=effect.kind();
            if(!handles(kind)) continue;
            var state=passage(active);
            int age=(int)sceneAge(level,active,0);
            state.seen=sweep;
            if (state.cancel>=0) continue;
            var recipient=level.getEntity(kind.relicLink() ? effect.holderId() : effect.actorId());
            boolean hasHolder=recipient instanceof Player player && player.isAlive();
            if (hasHolder && !kind.relicLink() && state.seal==null) {
                var holder=(Player)recipient;
                var stack=RelicHand.offHand(holder) ? holder.getOffhandItem() : holder.getMainHandItem();
                if (RelicHand.held(holder)) state.seal=stack.get(com.bich.shenron.world.fracture.RelicComponents.SEAL.get());
            }
            var target=target(level,state,0);
            if(kind==Kind.RELIC_CHANNEL) {
                var boss=level.getEntity(effect.actorId());
                boolean hasBoss=boss instanceof LivingEntity actor && actor.isAlive() && actor.getUUID().equals(effect.link().boss());
                // A far dragon may be outside entity tracking at the start of the channel.
                if (state.trackedHolder && !hasHolder || state.trackedBoss && !hasBoss) {
                    cancel(level,state,now,visuals,false);
                    continue;
                }
                state.trackedHolder|=hasHolder;
                state.trackedBoss|=hasBoss;
                state.from=target;
                state.to=RelicResonanceRenderer.core(level,effect,0);
                if (visuals && age>75 && age%12==3) particles(level,bossCue(effect.energy()),state.id,now,state.to,UP);
            } else if(kind==Kind.ABSORPTION && effect.energy()!=null) {
                if (state.trackedHolder && !hasHolder) {
                    cancel(level,state,now,visuals,false);
                    continue;
                }
                state.trackedHolder|=hasHolder;
                state.to=target;
                anchor(level,state,0);
                Vec3 at=RelicVisualPath.absorption(effect.energy(),state.source,target,age);
                state.from=at;
                if(visuals && age%9==4) particles(level,bossCue(effect.energy()),state.id,now,at,at.subtract(
                        RelicVisualPath.absorption(effect.energy(),state.source,target,age-2)));
                if(visuals && cross(state,age,207))
                    particles(level,CombatBursts.Cue.RELIC_SEALING,state.id,now,at,UP);
            } else if(visuals && kind==Kind.CLAIM && age%7==4) {
                particles(level,CombatBursts.Cue.RELIC_CLAIM,state.id,now,
                        RelicVisualPath.claim(effect.origin(),target,age),UP);
            } else if(visuals && kind==Kind.FINAL_CONVERGENCE && cross(state,age,110)) {
                particles(level,CombatBursts.Cue.RELIC_CONVERGENCE,state.id,now,target,UP);
            }
            RelicAudioController.update(level,state,target,age);
            state.previous=Math.max(state.previous,age);
        }
        PASSAGES.values().removeIf(state -> {
            if(state.seen==sweep) return false;
            if (state.effect.kind()==Kind.RELIC_CHANNEL && (FracturePacket.interrupted(level,state.effect)
                    || RelicPreview.interrupted(state.effect))) {
                cancel(level,state,now,visuals,true);
            }
            if (state.cancel>=0)
                return now-state.cancel>=12;
            if (state.previous >= 0 && state.previous < state.effect.duration()-2) {
                SpatialSoundController.cancel(state.owner);
                if (state.effect.kind()==Kind.ABSORPTION && state.effect.energy()==RelicEnergy.DESTRUCTION) {
                    SpatialSoundController.cancel(state.owner+1);
                    SpatialSoundController.cancel(state.owner+2);
                }
            }
            return true;
        });
    }

    private static void cancel(ClientLevel level, Passage state, long now, boolean visuals, boolean explicit) {
        if (state.cancel>=0) return;
        state.cancel=now;
        state.retract=RelicVisualPath.channelTravel(state.previous,false);
        if (explicit) RelicAudioController.interrupt(state);
        else {
            SpatialSoundController.cancel(state.owner);
            if (state.effect.kind()==Kind.ABSORPTION && state.effect.energy()==RelicEnergy.DESTRUCTION) {
                SpatialSoundController.cancel(state.owner+1);
                SpatialSoundController.cancel(state.owner+2);
            }
        }
        for (var particle:RELIC_CUES) CombatBursts.stop(particle,state.id);
        if (visuals && explicit) particles(level,CombatBursts.Cue.RELIC_CANCEL,state.id,now,state.from,UP);
    }

    private static CombatBursts.Cue bossCue(RelicEnergy energy) {
        return switch(energy) {
            case ABYSSAL -> CombatBursts.Cue.RELIC_ABYSS_MIST;
            case DESTRUCTION -> CombatBursts.Cue.RELIC_RUIN_EMBERS;
            case ETERNITY -> CombatBursts.Cue.RELIC_ETERNITY_SPLINTERS;
        };
    }

    private static void particles(ClientLevel level,CombatBursts.Cue cue,Object key,long beat,Vec3 at,Vec3 direction) {
        if(at!=null && level.hasChunkAt(BlockPos.containing(at))) CombatBursts.play(cue,key,beat,at,direction);
    }

    static float ambientLight(ClientLevel level,Vec3 eye) {
        if (level!=world || !CovenantClientConfig.REALITY_EFFECTS.get()) return 1;
        double dark=0;
        double pulse=0;
        for(var state:PASSAGES.values()) {
            if(state.id.kind==Kind.ABSORPTION && state.from!=null) {
                double near=1-smooth(eye.distanceTo(state.from),1.5,7.5);
                pulse=Math.max(pulse,.09*near*smooth(state.previous,124,153)*(1-smooth(state.previous,200,220)));
            }
            if(state.id.kind!=Kind.FINAL_CONVERGENCE || state.previous<0) continue;
            double near=1-smooth(eye.distanceTo(state.effect.origin()),4,25);
            double age=state.previous;
            dark=Math.max(dark,.32*near*smooth(age,0,28)*(1-smooth(age,105,118)));
            if(!CovenantClientConfig.REALITY_REDUCED_FLASH.get())
                pulse=Math.max(pulse,.24*near*smooth(age,109,112)*(1-smooth(age,114,123)));
        }
        return (float)(1-dark+pulse);
    }

    static boolean cross(Passage state,int age,int mark) {
        return CinematicMix.crossed(state.previous,age,mark);
    }

    static void reload() {
        for (var state:PASSAGES.values())
            for (var particle:RELIC_CUES) CombatBursts.stop(particle,state.id);
    }

    static void clear() {
        reload();
        PASSAGES.clear();
        lastTick=Long.MIN_VALUE;
        world=null;
    }
}
