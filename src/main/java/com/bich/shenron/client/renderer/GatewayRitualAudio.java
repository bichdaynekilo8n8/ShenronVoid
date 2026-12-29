package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.GatewayGeometry;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.SpatialSoundController.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Bus.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Priority.*;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.Phase.*;

/** Cues are edges of the same corrected age that drives native, including legacy saves. */
final class GatewayRitualAudio {
    private static final String[] CORE = {"relic.abyssal.trail", "relic.destruction.trail", "relic.eternity.trail"};
    private static final String[] PILLAR = {"gateway.pillar_abyssal","gateway.pillar_destruction","gateway.pillar_eternity"};
    private static final String[] BED = {"gateway.abyssal_loop","gateway.destruction_loop","gateway.eternity_loop"};
    private static final String[] DETAIL_AT_BASE = {"relic.abyssal.soul","relic.destruction.bones","relic.eternity.chime"};
    private static final String[] SURGE = {"relic.abyssal.wave","relic.destruction.lava","relic.eternity.distortion"};

    private GatewayRitualAudio() {}

    static void opening(Minecraft mc, Scene scene, GatewayAudioController.Track beat, Vec3 center) {
        int d = scene.duration(), t = beat.age, split = at(d, SEPARATION), converge = at(d, CONVERGENCE);
        int charge = at(d, STRIKE), hit = strike(d), tear = at(d, TEAR), full = at(d, STABILIZATION);
        double distance = mc.player.position().distanceTo(center);
        if (distance > 168) return;
        var motion = ThreeRealmsRitualRenderer.motion(mc, scene, center, t, 1);
        Vec3 relic = motion.relic(), sky = center.add(0, GatewayGeometry.PILLAR_HEIGHT, 0);
        long owner = beat.owner;
        double buildup = progress(d, CONVERGENCE, t);
        double pressure = ease(t, charge, hit-8);
        double quiet = (ease(t, hit-29, hit-8) - ease(t, hit, hit+37)) * (1-ease(distance, 24, 120));
        duck(RITUAL, 1 - quiet);
        double sustain = (1 - ease(t, hit-26, hit-8) + .42*ease(t, hit+16, hit+52));
        if (beat.at(0)) beat.cue("gateway.ritual_begin", motion.hand(), .57);
        if (beat.at(split/5)) one(owner,"relic.abyssal.whisper",relic,.59,.81,65,WHISPERS,DETAIL,50);
        if (beat.at(split*2/5)) beat.cue("relic.shell_open",relic,.43);
        if (beat.at(split*3/5)) beat.cue("gateway.runes",center,.49);
        if (beat.at(split*4/5)) beat.cue("relic.abyssal.heartbeat",relic,.37);
        if (t < split) loop(owner,"relic.energy_flow",relic,.22,.76+.35*motion.launch(),67,RITUAL,MOVING);
        if (t < charge) loop(owner,"gateway.wind",center.add(0,1,0),.08+.28*ease(t,0,split),
                .76+.33*buildup,101,ENVIRONMENT,AMBIENCE);
        if (beat.at(split)) beat.cue("gateway.separation",relic,.58);
        for (int i=0; i<3; i++) {
            var pad = ThreeRealmsRitualRenderer.pad(scene,center,i);
            int launch = departure(d,i), land = landing(d,i), fire = ignition(d,i);
            int transfer = full + 5*i;
            if (t >= launch && t < land || t >= transfer && t < d) {
                var core = motion.core(scene,i,pad,t,1);
                if (beat.at(launch)) beat.cue("gateway.orb_launch",core,.29,.86+.13*i);
                loop(owner,CORE[i],core,t < land ? .34 : .21*ease(t,transfer,transfer+10),
                        .85+.24*ease(t,launch,land),76,RITUAL,MOVING);
            }
            if (beat.at(land)) {
                beat.cue("gateway.pad_impact",pad,.52,.92+i*.06);
                GatewayAudioController.contact(mc,owner,pad,.27);
            }
            if (beat.at(land+5)) beat.cue("relic.socket_lock",pad,.34);
            if (beat.at(fire)) one(owner,PILLAR[i],pad,.82,1,114,RITUAL,IMPACT,20);
            if (beat.at(fire+5)) beat.cue(DETAIL_AT_BASE[i],pad,.4);
            if (beat.at(fire+(d==1500 ? 29 : 11))) beat.cue(SURGE[i],pad,.34);
            if (t >= fire && sustain > 0 && t < transfer+6) {
                double pulse = .85 + .15*Math.sin(t*(.14+i*.11));
                loop(owner,BED[i],pad.add(0,1,0),(.28+.13*buildup)*sustain*pulse*(1-ease(t,transfer-6,transfer+6)),
                        .91+.11*buildup+.15*pressure,105,RITUAL,MOVING);
            }
        }
        if (beat.at(converge)) one(owner,"gateway.singularity",sky,.83,.91,192,RITUAL,IMPACT,40);
        if (t >= converge && t < hit-8) {
            loop(owner,"gateway.gravity",sky,.46+.28*buildup,.77+.4*buildup+.22*pressure,192,RITUAL,MOVING);
            loop(owner,"gateway.suction",center.lerp(sky,.16+.74*buildup),.33,.78+.37*buildup,169,ENVIRONMENT,AMBIENCE);
        }
        if (beat.at(converge+(charge-converge)/3)) beat.cue("gateway.debris",center.add(0,5,0),.32,.73);
        if (beat.at(converge+(charge-converge)*2/3))
            one(owner,"gateway.thunder",sky,.53,.79,183,ENVIRONMENT,AMBIENCE,80);
        if (beat.at(charge)) beat.cue("relic.channel_start",sky,.65);
        if (beat.at((charge+hit-8)/2)) beat.cue("relic.overload",relic,.51);
        if (beat.at(Math.max(charge, hit-31))) beat.cue("gateway.vacuum",center,.68);
        if (t >= prime(d) && t < hit) {
            silence(owner);
            return;
        }
        if (beat.at(hit)) {
            one(owner,"gateway.sky_strike",center,.92,1,164,THUNDER,IMPACT,32);
            GatewayAudioController.thunder(mc, beat, center, t-hit);
        }
        if (beat.at(hit+1)) one(owner,"gateway.bass",center,.76,1,132,RITUAL,IMPACT,40);
        if (beat.at(hit+4)) one(owner,"gateway.shockwave",center,.65,1,142,RITUAL,IMPACT,40);
        if (beat.at(hit+8)) {
            beat.cue("gateway.debris",center,.48);
            GatewayAudioController.contact(mc,owner,center,.36);
        }
        if (beat.at(hit+16)) beat.cue("gateway.arc",center.add(0,3,0),.31);
        if (beat.at(hit+28)) one(owner,"gateway.echo",sky,.49,.9,188,THUNDER,AMBIENCE,55);
        if (beat.at(tear)) beat.cue("gateway.reality_tear",center.add(0,4,0),.73);
        if (beat.at(tear+(full-tear)/7)) beat.cue("relic.eternity.glass",center,.28);
        if (beat.at(tear+(full-tear)/3)) beat.cue("gateway.crack",center.add(0,7,0),.44);
        if (beat.at((tear+full)/2)) beat.cue("gateway.unfold",center,.68);
        if (t >= tear && t < full)
            loop(owner,"gateway.suction",center.add(0,3,0),.38,.82+.31*progress(d,TEAR,t),79,RITUAL,AMBIENCE);
        if (beat.at(full)) beat.cue("gateway.stabilize",center,.6);
        if (beat.at(full+9)) beat.cue("gateway.return",relic,.37);
        if (t >= full+19 && t < d) loop(owner,"relic.energy_flow",relic,.24,.95,74,RITUAL,MOVING);
        if (beat.at(d-4)) beat.cue("relic.shell_close",motion.hand(),.36);
    }

    static void closing(Minecraft mc, Scene scene, GatewayAudioController.Track beat, Vec3 center) {
        int t = beat.age;
        if (beat.at(0)) beat.cue("relic.overload",center,.44);
        if (t < 84) loop(beat.owner,"gateway.suction",center,.37,.81+.43*ease(t,0,84),65,PORTAL,MOVING);
        if (beat.at(46)) beat.cue("gateway.collapse",center,.71);
        if (beat.at(87)) beat.cue("gateway.snap",center,.58);
        if (scene.carrierId() != 0 && mc.level.getEntity(scene.carrierId()) instanceof net.minecraft.world.entity.player.Player holder) {
            var hand = RelicHand.destination(holder,null,1);
            var core = center.add(0,scene.legacy() ? 4*2.65/11 : 4,0).lerp(hand,ease(t,26,CLOSE));
            if (t >= 26 && t < CLOSE && core.distanceToSqr(center) <= 625)
                loop(beat.owner,"relic.energy_flow",core,.3,1.09,50,RELIC,MOVING);
            if (beat.at(96)) beat.cue("relic.socket_lock",hand,.4);
        }
    }

    static void failure(Scene scene, GatewayAudioController.Track beat, Vec3 center) {
        if (beat.at(0)) beat.cue("relic.overload",center,.49);
        if (beat.at(12)) beat.cue("relic.channel_cancel",center.add(0,4,0),.48);
        if (beat.at(24)) beat.cue("gateway.vacuum",center.add(0,scene.carrierId() >= 700 ? 74 : 4,0),.57);
        if (beat.at(43)) beat.cue("gateway.fail",center,.74);
        for (int i=0;i<scene.pads().size();i++) {
            var core = ThreeRealmsRitualRenderer.pad(scene,center,i).lerp(center.add(0,4.1,0),ease(beat.age,0,FAILURE));
            loop(beat.owner,CORE[i],core,.22*(1-ease(beat.age,30,FAILURE)),.81,62,RITUAL,MOVING);
        }
    }
}
