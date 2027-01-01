package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.RelicFlight;
import com.bich.shenron.world.fracture.RelicVisualPath;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;

import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class RelicResonanceRenderer {
    private record Frame(int age, Vec3 point, Vec3 velocity) {}

    static final class Track {
        private final ArrayDeque<Frame> frames = new ArrayDeque<>(12);
        private Vec3 offset;
        private boolean launched;

        void accept(Effect sample) {
            if (sample.elapsed()<RelicFlight.CHARGE || sample.destination()==null
                    || !SharedVfx.finite(sample.origin()) || !SharedVfx.finite(sample.destination())
                    || !frames.isEmpty() && frames.getLast().age>=sample.elapsed()) return;
            launched |= sample.elapsed()==RelicFlight.CHARGE && frames.isEmpty();
            frames.addLast(new Frame(sample.elapsed(),sample.origin(),sample.destination()));
            if (frames.size()>11) frames.removeFirst();
        }

        Vec3 point(Vec3 hand, double age, double viewAge) {
            if (frames.isEmpty()) return hand;
            var first=frames.getFirst();
            if (offset==null && launched) {
                var shift=hand.subtract(first.point.subtract(first.velocity));
                offset=shift.lengthSqr()<2.25 ? shift : Vec3.ZERO;
            }
            Vec3 center=interpolate(age-RelicFlight.SAMPLE_INTERVAL*.5);
            if (offset!=null) center=center.add(offset.scale(1-smooth(age,RelicFlight.CHARGE,RelicFlight.CHARGE+6)));
            if (launched) center=hand.lerp(center,smooth(viewAge,RelicFlight.CHARGE-1,RelicFlight.CHARGE+2));
            return center;
        }

        private Vec3 interpolate(double time) {
            Frame previous=null;
            for (var next:frames) {
                if (time<=next.age) {
                    if (previous==null) return next.point;
                    double dt=next.age-previous.age;
                    double t=(time-previous.age)/dt, t2=t*t, t3=t2*t;
                    var straight=previous.point.lerp(next.point,t);
                    var curve=previous.point.scale(2*t3-3*t2+1).add(previous.velocity.scale(dt*(t3-2*t2+t)))
                            .add(next.point.scale(3*t2-2*t3)).add(next.velocity.scale(dt*(t3-t2)));
                    var bend=curve.subtract(straight);
                    return straight.add(bend.scale(Math.min(1,.42/Math.max(.001,bend.length()))));
                }
                previous=next;
            }
            var last=frames.getLast();
            return last.point.add(last.velocity.scale(Math.clamp(time-last.age,0,1.5)));
        }
    }

    private RelicResonanceRenderer() {}

    static Vec3 position(RelicCinematics.Passage state, Vec3 hand, double age) {
        double motion=Math.max(RelicFlight.CHARGE,age);
        if (RelicPreview.owns(state.effect))
            return RelicVisualPath.channelPoint(state.effect.energy(),hand,state.effect.origin().add(0,2.3,0),
                    smooth(motion,RelicFlight.CHARGE,44)*(1-.4*smooth(age,44,132)));
        return state.flight.point(hand,motion,age);
    }

    static void detect(ClientLevel level,RelicCinematics.Passage state,double age,double continuous,double gain,
                       float partial,boolean reduced,RelicEnergyRender ribbons) {
        var e=state.effect;
        if (!RelicPreview.owns(e) && !e.energy().accepts(level.dimension())) return;
        var actor=level.getEntity(e.actorId());
        Vec3 body;
        LivingEntity boss=actor instanceof LivingEntity living && living.isAlive()
                && living.getUUID().equals(e.link().boss()) ? living : null;
        if (boss!=null) body=GuardianAwakeningVfx.socketPoint(boss,e.energy(),0,partial);
        else if (RelicPreview.owns(e)) body=e.origin().add(0,2.3,0);
        else return;
        double power=smooth(continuous,0,8)*(1-smooth(age,27,48))*gain;
        var profile=RelicEnergyRender.Profile.of(e.energy());
        double pulse=reduced ? .68 : profile.pulse(continuous,.48);
        double size=(profile==RelicEnergyRender.Profile.ETERNITY?.65:.29)*ribbons.nearScale(body);
        RelicCinematics.look(e.energy()).model(state.lanes[0],body,SkillMeshes.UP,size,size*1.32,size,power*pulse,continuous);
        ribbons.veil(profile,body,size*1.38,power*.25,continuous);
        if (boss==null || reduced || profile==RelicEnergyRender.Profile.ABYSSAL || !VfxDirector.decorationRoom()) return;
        boolean wither=profile==RelicEnergyRender.Profile.DESTRUCTION;
        for (int i=0;i<(wither?3:2);i++) {
            var socket=GuardianAwakeningVfx.socketPoint(boss,e.energy(),i+(wither?1:2),partial);
            double echo=(1-smooth(continuous,5+2*i,17+2*i))*smooth(continuous,2*i,5+2*i);
            if (echo>.01) ribbons.veil(profile,socket,size*(wither?.72:1.24),power*echo*.38,continuous);
        }
    }

    static void flight(RelicCinematics.Passage state,Vec3 hand,double age,double gain,RelicEnergyRender ribbons) {
        var energy=state.effect.energy();
        var profile=RelicEnergyRender.Profile.of(energy);
        var head=position(state,hand,age);
        Vec3 heading=head.subtract(position(state,hand,age-1.5)).normalize();
        if (heading.lengthSqr()<.01) heading=SkillMeshes.UP;
        double charge=smooth(age,0,RelicFlight.CHARGE);
        double launch=smooth(age,RelicFlight.CHARGE,RelicFlight.CHARGE+5);
        double pulse=profile.pulse(age,.3);
        double scale=(.16+.16*charge+.06*launch)*ribbons.nearScale(head);
        double power=gain*(.26+.65*charge)*(.78+.22*pulse);
        RelicCinematics.look(energy).model(state.lanes[0],head,heading,scale,scale*(1+.42*launch),scale,power,age);
        ribbons.veil(profile,head,scale*1.54,power*.32,age);
        if (charge>.25) CinematicLights.cinematic(state.lanes[0],"flight",head,energy.relicLight(),
                power*.35,2.8+scale*4);
        if (!CinematicMaterials.reduced() && profile!=RelicEnergyRender.Profile.ABYSSAL && age>RelicFlight.CHARGE)
            FractureLens.skill(head,scale*3,power*.11,age,profile==RelicEnergyRender.Profile.ETERNITY);

        if (age<=RelicFlight.CHARGE) return;
        var flow=switch (energy) {
            case ABYSSAL -> RELIC_ABYSS_FLOW;
            case DESTRUCTION -> RELIC_RUIN_FLOW;
            case ETERNITY -> RELIC_ETERNITY_FLOW;
        };
        double span=switch (energy) {
            case ABYSSAL -> 8.0;
            case DESTRUCTION -> 5.5;
            case ETERNITY -> 10.5;
        };
        ribbons.ribbon(profile,t -> position(state,hand,age-span*t),scale*.54,power*launch,age);
        double stretch=switch (energy) {
            case ABYSSAL -> 2.6;
            case DESTRUCTION -> 1.55+.7*pulse;
            case ETERNITY -> 3.3;
        };
        SkillMeshes.model(flow,state.lanes[1],position(state,hand,age-1.1),heading,scale*1.38,scale*stretch,
                scale*.83,power*launch*.64,age*profile.art.persistence,SkillMeshes.Priority.BODY);
    }
}
