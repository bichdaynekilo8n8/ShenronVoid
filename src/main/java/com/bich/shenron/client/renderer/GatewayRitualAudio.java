package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.TrinityOrbitSolver;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Scene;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.SpatialSoundController.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Bus.*;
import static com.bich.shenron.client.renderer.SpatialSoundController.Priority.*;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.*;
import static com.bich.shenron.world.fracture.GatewayRitualTimeline.Phase.*;

final class GatewayRitualAudio {
    private static final String[] CORE={"relic.abyssal.trail","relic.destruction.trail","relic.eternity.trail"};
    private static final String[] SIGNATURE={"relic.abyssal.soul","relic.destruction.flame","relic.eternity.chime"};

    private GatewayRitualAudio() {}

    static void opening(Minecraft mc,Scene scene,GatewayAudioController.Track beat) {
        int d=scene.duration(), t=beat.age;
        var focus=TrinityOrbitSolver.singularity(scene);
        double range=mc.player.distanceToSqr(focus);
        if (range>104*104) return;
        int collapse=at(d,CONVERGENCE), silence=at(d,DIMENSIONAL_ECLIPSE), hit=strike(d), tear=hit;
        double quiet=ease(t,silence-7,silence+3)*(1-ease(t,hit,hit+11))*(1-ease(Math.sqrt(range),14,51));
        duck(ENVIRONMENT,1-.81*quiet);
        duck(REALM,1-.85*quiet);
        duck(PORTAL,1-.92*quiet);
        duck(RELIC,1-.65*quiet);

        if (beat.at(0)) beat.cue("gateway.ritual_begin",focus,.61);
        if (beat.at(at(d,WORLD_ECLIPSE))) {
            beat.cue("gateway.separation",scene.center(),.46);
            beat.cue("gateway.runes",scene.center(),.42);
            GatewayAudioController.contact(mc, beat.owner, scene.center(), .48);
        }
        if (beat.at(at(d,HEAVENLY_WRATH))) beat.cue("gateway.wind",focus,.53,.74);
        int wrath = at(d,HEAVENLY_WRATH), rise = at(d,ASCENSION);
        if (beat.at(wrath+3)) beat.cue("gateway.thunder_far",focus.add(26,12,18),.44,.76);
        if (beat.at((wrath+rise)/2)) beat.cue("gateway.thunder_rolling",focus.add(-16,8,12),.54,.88);
        if (beat.at(rise-9)) beat.cue("gateway.thunder_near",focus.add(7,3,-8),.51,.96);
        if (beat.at(at(d,ASCENSION))) beat.cue("relic.shell_open",focus,.52);
        if (beat.at(at(d,REALMS_ARRIVAL))) beat.cue("gateway.orb_launch",focus,.52);
        double gain=ease(t,at(d,REALMS_ARRIVAL),at(d,ACCELERATION))*(1-ease(t,collapse,silence));
        for (int lane=0;lane<3;lane++) {
            Vec3 point=TrinityOrbitSolver.opening(scene,lane,t);
            if (beat.at(at(d,REALMS_ARRIVAL)+lane*4)) beat.cue(SIGNATURE[lane],point,.41);
            if (gain>.014) {
                double speed=TrinityOrbitSolver.opening(scene,lane,t-1).distanceTo(point);
                loop(beat.owner,CORE[lane],point,gain*(.12+.28*ease(speed,0,.43)),
                        .82+lane*.055+.34*ease(speed,0,.52),72,RITUAL,MOVING);
            }
        }
        if (beat.at(collapse)) beat.cue("gateway.gravity",focus,.52,.89);
        if (beat.at((collapse+silence)/2)) beat.cue("gateway.vacuum",focus,.49,.84);
        if (beat.at(silence+Math.max(2,(hit-silence)/3))) beat.cue("relic.core_pulse",focus,.23,.74);
        if (beat.at(hit)) {
            one(beat.owner,"gateway.shockwave",focus,.62,1.05,106,RITUAL,IMPACT,28);
            one(beat.owner,"gateway.bass",focus,.61,.9,116,RITUAL,IMPACT,28);
        }
        if (beat.at(hit+4)) beat.cue("gateway.debris",focus,.29);
        if (beat.at(tear)) beat.cue("gateway.reality_tear",focus,.65,.97);
        if (beat.at(at(d,STABILIZATION))) beat.cue("gateway.stabilize",focus,.56);
        if (beat.at(d-4)) beat.cue("relic.shell_close",focus,.37);
    }

    static void closing(Scene scene,GatewayAudioController.Track beat) {
        var focus=TrinityOrbitSolver.singularity(scene);
        int age=beat.age;
        if (beat.at(0)) beat.cue("gateway.suction",focus,.62,.82);
        if (beat.at(20)) beat.cue("gateway.collapse",focus,.64,.88);
        for (int lane=0;lane<3;lane++) {
            var point=TrinityOrbitSolver.retreat(scene,lane,age);
            double gain=ease(age,17,31)*(1-ease(age,39,CLOSE));
            if (gain>.02) loop(beat.owner,CORE[lane],point,gain*.19,.89+lane*.07,48,PORTAL,MOVING);
        }
    }

    static void failure(Scene scene,GatewayAudioController.Track beat,Vec3 center) {
        if (beat.at(0)) beat.cue("gateway.fail",center,.48,.85);
        if (beat.at(14)) beat.cue("relic.power_down",TrinityOrbitSolver.singularity(scene),.36);
    }
}
