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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;
import static com.bich.shenron.client.renderer.RelicEnergyRender.Profile.*;

final class RelicCinematics {
    private static final Vec3 UP = SkillMeshes.UP;
    private static final double GOLDEN = 2.39996323;
    private static final RelicEnergy[] ENERGY = RelicEnergy.values();
    private static final Map<Identity, Passage> PASSAGES = new HashMap<>();
    private static ClientLevel world;
    private static long sweep;

    private record Identity(Kind kind, RelicEnergy energy, long start, int actor, FracturePacket.Link link) {}

    static final class Passage {
        final Identity id;
        final long owner;
        final long received;
        Effect effect;
        Vec3 source;
        Vec3 sourceRight, sourceLeft;
        Vec3 from, to;
        java.util.UUID seal;
        long seen;
        final RelicResonanceRenderer.Track flight = new RelicResonanceRenderer.Track();
        boolean trackedHolder;
        int previous = -1;
        long cancel = -1;

        Passage(Identity id, Effect effect, long received) {
            this.id = id;
            this.received = received;
            this.owner = 0x52454C4943000000L ^ ((id.start * 131 + id.hashCode()) << 2);
            this.effect = effect;
        }
    }

    private RelicCinematics() {}



    static int detail(Minecraft mc, boolean reduced) {
        if (reduced || mc.getFps() < 36) return 0;
        int requested = GatewayVfx.quality().arcs;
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
        if (effect.kind()==Kind.RELIC_CHANNEL && !RelicPreview.owns(effect)) state.flight.accept(effect);
        return state;
    }

    static void draw(RenderLevelStageEvent event, Minecraft mc, boolean reduced) {
        var level=mc.level;
        if (!CovenantClientConfig.REALITY_EFFECTS.get() || level == null || !CinematicRenderPipeline.mainView() || ShaderPackState.shadowPass()) return;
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
            Vec3 start=e.origin(), end=target;
            if (e.kind()==Kind.RELIC_CHANNEL) {
                start=RelicResonanceRenderer.position(state,target,age);
                end=RelicResonanceRenderer.position(state,target,age-8);
            } else if (e.kind()==Kind.AWAKENING) {
                end=e.destination()==null || RelicPreview.owns(e) ? start : e.destination();
            }
            double distance=Math.min(eye.distanceTo(start),eye.distanceTo(end));
            boolean longLink=e.energy()==RelicEnergy.ETERNITY && e.kind().relicLink();
            if (distance>(longLink ? 264 : 138)) continue;
            var bounds=new AABB(start,end).inflate(longLink ? 12 : 8);
            if (!bounds.contains(eye) && event.getFrustum() != null && !event.getFrustum().isVisible(bounds)) continue;
            double gain=tail*e.strength()*(1-smooth(distance,longLink?194:78,longLink?264:138));
            if (reduced) gain*=.79;
            switch(e.kind()) {
                case ABSORPTION -> absorption(level,state,target,age,gain,partial,detail==0,ribbons);
                case CLAIM -> claim(level,state,target,age,gain,ribbons);
                case FINAL_CONVERGENCE -> convergence(level,state,target,age,gain,detail,ribbons);
                case RELIC_CHANNEL -> RelicResonanceRenderer.flight(state,target,age,gain,ribbons);
                case RELIC_TARGET -> RelicResonanceRenderer.detect(level,state,age,
                        Math.max(age,level.getGameTime()-state.received+partial),gain,partial,detail==0,ribbons);
                case AWAKENING -> awakening(level,state,age,gain,partial,ribbons);
                case GUARDIAN_READY, GUARDIAN_DENIED, GUARDIAN_ACTIVE -> {
                    double t=age/e.duration();
                    ribbons.core(of(e.energy()),target.add(0,.7+t,0),UP,.38+t,1.2,
                            gain*Math.sin(t*Math.PI)*.55,age);
                }
                default -> { }
            }
        }
        for (var state:PASSAGES.values()) {
            if (state.id.kind!=Kind.RELIC_CHANNEL || state.cancel<0 || state.from==null) continue;
            double age=level.getGameTime()-state.cancel+partial;
            if(age>=0 && age<10 && eye.distanceToSqr(state.from)<80*80)
                ribbons.core(of(state.effect.energy()),state.from,UP,.32,1.5,
                        (1-smooth(age,0,10))*.57,state.previous+age);
        }
        ribbons.flush();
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
        if (effect.kind()==Kind.RELIC_CHANNEL && !RelicPreview.owns(effect)) return effect.origin();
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
        ribbons.core(visual,center,axis,size,height,visible,age);
        ribbons.sparks(visual,center,.52+size*1.8,visible*.8,age,true);
        ribbons.veil(visual,center,size*1.68,visible*.61,age);
        if(age<124) {
            int count=energy==RelicEnergy.DESTRUCTION ? 3 : reduced ? 2 : 4;
            double strength=visible*(1-smooth(age,92,124));
            for(int i=0;i<count;i++) {
                double a=i*GOLDEN+age*.067;
                Vec3 from=energy==RelicEnergy.DESTRUCTION ? i==0 ? state.source : i==1 ? state.sourceRight : state.sourceLeft
                        : state.source.add(Math.cos(a)*.96,-.16+i*.4,Math.sin(a)*.96);
                ribbons.stream(RelicEnergyRender.Profile.of(energy),
                        t -> RelicVisualPath.channelPoint(energy,from,center,t),.24+form*.24,strength*.83,age+i*7,true);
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
            ribbons.core(visual,target,UP,.31*scale,.94,visible*wind*.84,age);
        }
    }

    private static void claim(ClientLevel level, Passage state,Vec3 target,double age,double gain,RelicEnergyRender ribbons) {
        double progress=smooth(age,1,19)*(1-smooth(age,33,44));
        Vec3 center=RelicVisualPath.claim(state.effect.origin(),target,age);
        Vec3 last=RelicVisualPath.claim(state.effect.origin(),target,age-4);
        double taper=ribbons.nearScale(center);
        ribbons.core(SILVER,center,center.subtract(last),.25*taper,1.7,gain*progress,age);
        ribbons.stream(RelicEnergyRender.Profile.SILVER,
                t -> RelicVisualPath.claim(state.effect.origin(),target,age-(1-t)*12),.14+.15*taper,gain*progress,age,true);
        if(age>24) {
            double closure=smooth(age,24,31)*(1-smooth(age,35,44));
            double scale=ribbons.nearScale(target);
            ribbons.core(SILVER,target,UP,.27*scale,1.74,gain*closure,age);
        } else ground(level,ribbons,SILVER,state.effect.origin(),.7+age*.065,gain*(1-smooth(age,9,25)),age);
    }

    static void ground(ClientLevel level,RelicEnergyRender ribbons,RelicEnergyRender.Profile profile,Vec3 center,double radius,double gain,double age) {
        double y=FractureField.floor(level,center.add(0,1,0),8);
        if(Double.isFinite(y)) ribbons.sigil(profile,new Vec3(center.x,y+.036,center.z),radius,gain,age);
    }

    private static void convergence(ClientLevel level,Passage state,Vec3 at,double age,double gain,int detail,
                                    RelicEnergyRender ribbons) {
        double release=smooth(age,108,115)*(1-smooth(age,120,140));
        double fade=smooth(age,16,31)*(1-smooth(age,101,110));
        double local=ribbons.nearScale(at);
        for(var energy:ENERGY) {
            Vec3 lead=at.lerp(RelicVisualPath.convergence(energy,at,age,0),local);
            Vec3 last=at.lerp(RelicVisualPath.convergence(energy,at,age,5),local);
            var profile=of(energy);
            ribbons.core(profile,lead,lead.subtract(last),.33*local,1.4,fade*gain,age);
            ribbons.stream(profile,t -> at.lerp(RelicVisualPath.convergence(energy,at,age,
                    (1-t)*(energy==RelicEnergy.DESTRUCTION?8:16)),local),.24*local,fade*gain*.95,age,true);
            ribbons.veil(profile,lead,.48*local,fade*gain*.49,age);
        }
        double compression=smooth(age,89,106)*(1-smooth(age,109,117));
        double core=(.13+.41*compression)*local;
        ribbons.core(SILVER,at,UP,core,1,compression*gain,age);
        ribbons.sparks(SILVER,at,1.1*local,compression*gain,age,true);
        if(release>.01) {
            for (var energy : ENERGY) {
                double angle=energy.ordinal()*Math.TAU/3+age*.16;
                Vec3 color=at.add(Math.cos(angle)*release*.52*local,0,Math.sin(angle)*release*.52*local);
                ribbons.veil(RelicEnergyRender.Profile.of(energy),color,(.65+release*.38)*local,release*gain*.62,age);
            }
            double pulseScale=local*local;
            double radius=(1.2+release*1.15)*pulseScale;
            ribbons.veil(SILVER,at,radius,
                    release*gain*(CovenantClientConfig.REALITY_REDUCED_FLASH.get()?.42:.67),age);
            for(int i=0;i<3+detail*2;i++) {
                var point=at.add(Math.cos(i*GOLDEN),0,Math.sin(i*GOLDEN)).lerp(at,1-((age-108)*.22));
                ground(level,ribbons,SILVER,point,1.2+(age-108)*.28,release*gain*.52,age+i);
            }
        }
        if(age>=119) ribbons.core(SILVER,at,UP,.24*local,1.5,(1-smooth(age,131,140))*gain,age);
    }

    private static void awakening(ClientLevel level,Passage state,double age,double gain,float partial,
                                  RelicEnergyRender ribbons) {
        var e=state.effect;
        var boss=GuardianAwakeningVfx.actor(level,e);
        Vec3 fallback=e.origin().add(0,2,0);
        Vec3 contact=e.destination()==null || RelicPreview.owns(e) ? fallback : e.destination();
        Vec3 socket=boss==null ? fallback : GuardianAwakeningVfx.socketPoint(boss,e.energy(),0,partial);
        var timeline=com.bich.shenron.world.fracture.GuardianAwakening.forEnergy(e.energy());
        double transfer=smooth(age,0,timeline.infusion+3);
        double impact=1-smooth(age,1,11);
        double pressure=smooth(age,timeline.compression,timeline.burst)*(1-smooth(age,timeline.burst,timeline.burst+5));
        double visibility=1-smooth(age,timeline.burst,timeline.burst+18);
        Vec3 core=contact.lerp(socket,transfer);
        double size=(e.energy()==RelicEnergy.ETERNITY?1.48:.58)*(.78+.6*impact+.33*pressure);
        double power=gain*visibility*(.38+.55*impact+.48*pressure);
        if(CovenantClientConfig.REALITY_REDUCED_FLASH.get()) power*=.76;
        var material=RelicEnergyRender.Profile.of(e.energy());
        ribbons.core(material,core,UP,size,1.35,power,age);
        ribbons.sparks(material,core,size*2.2,power,age,true);
        ribbons.veil(material,core,size*1.54,power*.48,age);
        if (age<12) {
            CinematicLights.cinematic(state.id,"contact",contact,e.energy().relicLight(),impact*.62,3.5+size*4);
        }
    }

    static void tick(Minecraft mc) {
        var level=mc.level;
        if(level!=world){clear();world=level;}
        if(level==null || mc.isPaused() || mc.player==null) return;
        long now=level.getGameTime();
        sweep++;
        var cinematic=RelicPreview.scene(level);
        if(cinematic!=null && !cinematic.packet().created() && !cinematic.packet().collected()) {
            var shot=cinematic.packet().scene();
            int age=(int)cinematic.age(now,0);
            RelicAudioController.formation(shot,age);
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
                state.from=RelicResonanceRenderer.position(state,target,age);
            } else if(kind==Kind.ABSORPTION && effect.energy()!=null) {
                if (state.trackedHolder && !hasHolder) {
                    cancel(state,now,false);
                    continue;
                }
                state.trackedHolder|=hasHolder;
                state.to=target;
                anchor(level,state,0);
                Vec3 at=RelicVisualPath.absorption(effect.energy(),state.source,target,age);
                state.from=at;
            }
            RelicAudioController.update(level,state,target,age);
            state.previous=Math.max(state.previous,age);
        }
        PASSAGES.values().removeIf(state -> {
            if(state.seen==sweep) return false;
            if (state.effect.kind()==Kind.RELIC_CHANNEL && (FracturePacket.interrupted(level,state.effect)
                    || RelicPreview.interrupted(state.effect))) {
                cancel(state,now,true);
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

    private static void cancel(Passage state, long now, boolean explicit) {
        if (state.cancel>=0) return;
        state.cancel=now;
        if (explicit) RelicAudioController.interrupt(state);
        else {
            SpatialSoundController.cancel(state.owner);
            if (state.effect.kind()==Kind.ABSORPTION && state.effect.energy()==RelicEnergy.DESTRUCTION) {
                SpatialSoundController.cancel(state.owner+1);
                SpatialSoundController.cancel(state.owner+2);
            }
        }
        CinematicLights.stop(state.id);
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

    static void clear() {
        PASSAGES.clear();
        world=null;
    }
}
