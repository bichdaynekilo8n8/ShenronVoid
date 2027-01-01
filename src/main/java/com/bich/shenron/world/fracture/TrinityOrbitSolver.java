package com.bich.shenron.world.fracture;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static com.bich.shenron.world.fracture.GatewayRitualTimeline.ease;

/** Analytically integrated angular velocity. All consumers sample the same clock and seed. */
public final class TrinityOrbitSolver {
    private static final double SLOW = .023, FAST = .21;
    private static final double ANGLE_AT_580 = SLOW * 220 + (FAST - SLOW) * 60;
    private TrinityOrbitSolver() {}

    public static Vec3 singularity(UnknownGatewayPacket.Scene scene) {
        return scene.center().add(0,scene.height()*.49,0);
    }

    public static Vec3 opening(UnknownGatewayPacket.Scene scene,int lane,double age) {
        return position(scene,lane,GatewayRitualTimeline.canonicalAge(scene.duration(),age));
    }

    public static Vec3 retreat(UnknownGatewayPacket.Scene scene,int lane,double age) {
        boolean closing=scene.stage()==UnknownGatewayPacket.Stage.CLOSING;
        double duration=closing?GatewayRitualTimeline.CLOSE:GatewayRitualTimeline.FAILURE;
        if (!closing) {
            Vec3 initial=position(scene,lane,scene.collapseAt());
            Vec3 orbit=local(scene,lane,angle(580)+age*.106, .55*ease(age,1,11),age*.014);
            return initial.lerp(orbit,ease(age,0,duration*.48)).lerp(singularity(scene),ease(age,duration*.53,duration));
        }
        double spread=ease(age,15,34)*(1-ease(age,42,duration));
        return local(scene,lane,angle(580)-.112*age,spread,age*.017);
    }

    public static double energy(double clock) {
        return ease(clock,360,410) * (1 - ease(clock,601,640));
    }

    private static Vec3 position(UnknownGatewayPacket.Scene scene,int lane,double clock) {
        double orbit = (1 - .49 * ease(clock,460,580)) * (1 - ease(clock,580,640));
        Vec3 core = local(scene,lane,angle(clock),orbit,Math.max(0,clock-460)*.005);
        if (clock >= 460) return core;
        double t = ease(clock,360,460);
        double azimuth = Math.TAU * ((((scene.seed() >>> 11) & 65535) / 65536.0) + lane / 3.0);
        Vec3 origin = singularity(scene).add(Math.cos(azimuth) * (7 + scene.height() * 1.65),
                4 + lane * 2.3, Math.sin(azimuth) * (7 + scene.height() * 1.65));
        Vec3 bend = origin.lerp(core, .58).add(-Math.sin(azimuth) * 5, 5 - lane, Math.cos(azimuth) * 5);
        return origin.lerp(bend,t).lerp(bend.lerp(core,t),t);
    }

    private static double angle(double clock) {
        if (clock <= 460) return SLOW * Math.max(0, clock - 360);
        if (clock >= 580) return ANGLE_AT_580 + FAST * (clock - 580);
        double t = (clock - 460) / 120;
        return SLOW * (clock - 360) + (FAST - SLOW) * 120 * (t*t*t - .5*t*t*t*t);
    }

    private static Vec3 local(UnknownGatewayPacket.Scene scene,int lane,double angle,double spread,double tiltClock) {
        double seed=((scene.seed()>>>11)&65535)/65536.0;
        double phase=angle+Math.TAU*(seed+lane/3.0);
        double radius=(scene.height()*.32+.14)*spread;
        var axis=new Quaternionf().rotationXYZ((float)(.20+.13*Math.sin(tiltClock+seed)),0,
                (float)(.27*Math.cos(tiltClock*.77+seed*Math.TAU)));
        var point=axis.transform(new Vector3f((float)(Math.cos(phase)*radius),(float)(Math.sin(phase)*radius),
                (float)(Math.sin(phase*2+seed*Math.TAU)*radius*.24)));
        var side=scene.facing().getCounterClockWise();
        return singularity(scene).add(side.getStepX()*point.x+scene.facing().getStepX()*point.z,
                point.y,side.getStepZ()*point.x+scene.facing().getStepZ()*point.z);
    }
}
