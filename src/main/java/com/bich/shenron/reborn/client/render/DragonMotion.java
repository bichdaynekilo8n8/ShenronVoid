package com.bich.shenron.reborn.client.render;

import com.bich.shenron.reborn.monster.FlightCue;
import com.bich.shenron.reborn.monster.ai.FlightPose;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import static com.bich.shenron.reborn.client.render.DragonMotion.Clip.*;

/** A 20 Hz integrator. Neither extra shader passes nor skipped render frames advance it. */
final class DragonMotion {
    enum Clip {
        FLY("fly",38), SLOW("fly_slow",43), FAST("fly_fast",32.4), HOVER("hover",25.6),
        GLIDE("glide",52), FAST_GLIDE("glide_fast",45), CLIMB("climb",33.2), DESCEND("descend",40.8),
        DIVE("dive",38), BRAKE("air_brake",28.8), TURN("sharp_turn",34), APPROACH("landing_approach",30),
        PERCH("perch_idle",80), WALK("walk",32),
        DIVE_START("dive_start",13,false), RECOVER("dive_recover",17,false),
        SETTLE("landing_recover",11,false), LAND("land",24,false), TAKEOFF("takeoff",20,false),
        ROAR("roar",32,false), BREATH("breath",60,false), BITE("attack_charge",24,false),
        FIREBALL("attack_fireball",20,false), BUFFET("wing_buffet",18,false),
        SWEEP("tail_sweep",32,false), RAPT("rapt",60,false), FRACAS("fracas",44,false),
        GALE("wing_gale",64,false), PLASMA("plasma_barrage",80,false), LASER("crystal_laser",80,false),
        VOID_STRAFING_RUN("void_strafing_run",78,false), ECLIPSE_DIVE("eclipse_dive",83,false),
        CRYSTAL_RESONANCE("crystal_resonance",79,false), VOID_CYCLONE("void_cyclone",121,false),
        ABYSSAL_SWEEP("abyssal_sweep",105,false), PREDATORS_FEINT("predators_feint",68,false),
        ETERNITY_CROSS("eternity_cross",125,false), FALL_OF_ETERNITY("fall_of_eternity",288,false),
        ETERNITY_EXHAUSTED("eternity_exhausted",160,false),
        SPAWN("spawn",168,false), DEATH("death",200,false);
        final String key;
        final double ticks;
        final boolean loop;
        Clip(String key, double ticks) { this(key,ticks,true); }
        Clip(String key, double ticks, boolean loop) { this.key=key; this.ticks=ticks; this.loop=loop; }
        static final Clip[] ALL = values();
        static final Map<String,Clip> ACTIONS = new HashMap<>();
        static { for (var c : ALL) if (c.ordinal() >= LAND.ordinal()) ACTIONS.put(c.key,c); }
        boolean cinematic() { return this==SPAWN || this==DEATH; }
        boolean fullBody() { return cinematic() || this==LAND || this==TAKEOFF || this==FRACAS || this==RAPT; }
    }

    static final int PITCH=0, BANK=1, LOOK=2, TILT=3, LEFT=4, TUCK=5, YAW_LAG=6,
            SWAY=7, AIR=8, TAIL=9, ORB=TAIL+24, RIGHT=ORB+2, NECK=RIGHT+1,
            LIFT=NECK+12, DRIVE=LIFT+1, DRAG=DRIVE+1, PRESSURE=DRAG+1, FOLD=PRESSURE+2;
    final DragonTerrain terrain=new DragonTerrain();
    private static final double[] LIMIT={29,54,33,100,88,47};
    private final double[] tailSpeed=new double[26];
    private double liftVelocity;
    private static final int CHANNEL_COUNT=FOLD+10;
    final double[] previous=new double[CHANNEL_COUNT], pose=new double[CHANNEL_COUNT];
    final double[] weight=new double[LAND.ordinal()], oldWeight=weight.clone(), source=weight.clone();
    private static final int HISTORY=56;
    private final double[] hipYaw=new double[HISTORY], hipPitch=hipYaw.clone(), x=hipYaw.clone(), y=hipYaw.clone(), z=hipYaw.clone();
    private final double[] spring=new double[12];
    final double[] angles=new double[12], oldAngles=angles.clone(), omega=angles.clone();
    long jointsAt=Long.MIN_VALUE;
    void joint(int i,double target,boolean init) {
        int joint=i%6;
        double limit=Math.toRadians(LIMIT[joint]);
        target=Math.clamp(target,-limit,limit);
        if(init) {
            angles[i]=oldAngles[i]=target;
            omega[i]=0;
            return;
        }
        double current=angles[i],error=target-current;
        double acc=Math.toRadians(joint>=3?3:2.4);
        double cap=Math.toRadians(joint>=3?11:8);
        // Two coincident real poles, with the distal joints trailing the scapula.
        double k=.78-.062*joint;
        double desired=(1-k)*(1-k)*omega[i]+k*k*error;
        double brake=Math.sqrt(.25*acc*acc+2*acc*Math.abs(error))-.5*acc;
        cap=Math.min(cap,brake);
        omega[i]+=Math.clamp(Math.clamp(desired,-cap,cap)-omega[i],-acc,acc);
        oldAngles[i]=current;
        angles[i]=Math.clamp(current+omega[i],-limit,limit);
    }
    // Clip phase is shared by the whole chain. These are forces, not independent wing clocks.
    private void stroke(double demand,boolean ground,boolean reset) {
        double phase=wingPhase%1;
        double up=ramp(phase/.15)*(1-ramp((phase-.25)/.16));
        double power=ramp((phase-.29)/.14)*(1-ramp((phase-.57)/.16));
        double load=Math.clamp(.9+demand+.19*(1-horizontal)+Math.max(0,-pose[PITCH])*.001, .55,1.45);
        double flap=ground?0:1-weight[GLIDE.ordinal()]-weight[FAST_GLIDE.ordinal()]
                -weight[DIVE.ordinal()]-weight[DIVE_START.ordinal()];
        double impulse=power*flap*load;
        approach(DRIVE,impulse,.68);
        approach(DRAG,up*flap*load,.62);
        double reaction=pose[DRIVE]-.72*pose[DRAG]-.16*flap;
        liftVelocity=.46*liftVelocity+.16*(reaction-pose[LIFT]);
        pose[LIFT]+=liftVelocity;
        for(int side=0;side<2;side++) {
            double target=pose[side==0?LEFT:RIGHT];
            int joint=FOLD+side*5;
            for(int i=0;i<5;i++) {
                if(reset) pose[joint+i]=target;
                else approach(joint+i,target,target>pose[joint+i]?.84-i*.115:.55-i*.075);
            }
            int wrist=side*6+3;
            double gust=Math.clamp((omega[wrist]-omega[wrist-1])*(side==0?1:-1),-.14,.14);
            double pressure=(.26*pose[DRAG]-.15*pose[DRIVE]+gust+.035*Math.min(1,horizontal))
                    *(1-target)*(1-weight[DIVE.ordinal()]);
            approach(PRESSURE+side,pressure,.38);
        }
    }
    private double px,py,pz,strokeStart;
    private int gliding,coastLimit,strokes;
    private boolean coast;
    private final long[] entered=new long[weight.length];
    private int cursor, fade, coastTicks;
    private double yaw, rate, horizontal, vertical, acceleration;
    double wingPhase, lastPhase, stride, lastStride;
    long tick=Long.MIN_VALUE, start, release, previousStart;
    Clip base, action, outgoing;

    static double mix(double a,double b,double u) { return a+(b-a)*u; }
    static double ramp(double u) { u=Math.clamp(u,0,1); return u*u*(3-2*u); }
    static double wrap(double v) { return v-360*Math.floor((v+180)/360); }
    double value(int k,float partial) { return mix(previous[k],pose[k],partial); }
    private void approach(int k,double goal,double response) { pose[k]=mix(pose[k],goal,response); }
    void action(Clip next,long at,long now) {
        if (action==next && (next==null || at==start)) return;
        if (action!=null) {
            outgoing=action;
            previousStart=start;
            release=now;
        }
        action=next;
        start=at;
    }
    static double attackWeight(Clip c,double elapsed) {
        return c==SPAWN ? 1 : ramp(elapsed/(c==DEATH ? 3 : c==TAKEOFF || c==LAND ? 3 : 4));
    }
    double releasedWeight(double time) {
        return outgoing==null ? 0 : attackWeight(outgoing, release-previousStart)
                * (1-ramp((time-release)/(outgoing.fullBody()?14:10)));
    }
    double sampleTime(Clip c,float partial) {
        return switch(c) {
            case WALK -> (mix(lastStride,stride,partial)%1)*c.ticks;
            case PERCH -> ((tick-entered[c.ordinal()]+(double)partial)%c.ticks);
            case DIVE_START, RECOVER, SETTLE -> Math.min(c.ticks,tick-entered[c.ordinal()]+(double)partial);
            default -> (mix(lastPhase,wingPhase,partial)%1)*c.ticks;
        };
    }

    private Clip choose(boolean ground,boolean hover,boolean landing,boolean evade,double speed) {
        long age = base==null ? 0 : tick-entered[base.ordinal()];
        if (ground) {
            if (action==LAND || action==FRACAS) return PERCH;
            if ((action==null && (outgoing==LAND || outgoing==FRACAS) && tick==release)
                    || (base==SETTLE && age<11 && speed<.03)) return SETTLE;
            return speed>(base==WALK?.012:.036) ? WALK : PERCH;
        }
        if (landing) return APPROACH;
        if (hover) return HOVER;
        boolean steep=vertical<-.42 && -vertical>horizontal*.69;
        if (base==DIVE || base==DIVE_START) {
            if (vertical>-.24 || -vertical<horizontal*.46 || acceleration<-.13) return RECOVER;
            return base==DIVE_START && age<12 ? DIVE_START : DIVE;
        }
        if (steep && (base!=RECOVER || age>=8)) return DIVE_START;
        if (base==RECOVER && age<14) return RECOVER;
        if (Math.abs(rate)>(base==TURN?3.1:4.8) || evade && Math.abs(rate)>1.8) return TURN;
        if (acceleration<-.072 && horizontal>.19 || base==BRAKE && age<7 && vertical<.13) return BRAKE;
        if (vertical>(base==CLIMB?.078:.155)) return CLIMB;
        if (vertical<(base==DESCEND?-.10:-.19)) return DESCEND;
        if (horizontal<(base==HOVER?.23:.13)) return HOVER;
        if (coast)
            return horizontal>(base==FAST_GLIDE?1.12:1.18) ? FAST_GLIDE : GLIDE;
        if (horizontal>(base==FAST?1.03:1.14)) return FAST;
        return horizontal<(base==SLOW?.58:.47) ? SLOW : FLY;
    }

    void step(long now, double vx,double vy,double vz,double facing, double lookYaw,double lookPitch,
              boolean ground, boolean hover, boolean landing, int maneuver) {
        boolean fresh=tick==Long.MIN_VALUE || now!=tick+1 || vx*vx+vy*vy+vz*vz>36;
        var previousPose=new FlightPose((float)(fresh?facing:yaw),(float)pose[PITCH],(float)pose[LOOK],(float)-pose[BANK],0);
        var next=fresh ? new FlightPose((float)facing,0,0,0,0)
                : previousPose.steer((float)wrap(facing-yaw),(float)(facing+lookYaw),new net.minecraft.world.phys.Vec3(vx,vy,vz));
        step(now,vx,vy,vz,facing,lookYaw,lookPitch,ground,hover,landing,maneuver,next);
    }

    void step(long now, double vx,double vy,double vz,double facing, double lookYaw,double lookPitch,
              boolean ground, boolean hover, boolean landing, int maneuver, FlightPose flight) {
        if (now==tick) return;
        boolean reset=tick==Long.MIN_VALUE || now!=tick+1 || vx*vx+vy*vy+vz*vz>36;
        if (vx*vx+vy*vy+vz*vz>36) vx=vy=vz=0;
        tick=now;
        if (outgoing!=null && now-release>14) outgoing=null;
        double speed=Math.hypot(vx,vz);
        if (reset) {
            Arrays.fill(pose,0);
            horizontal=speed; vertical=vy; rate=acceleration=0; yaw=facing;
            base=null; coastTicks=gliding=0; outgoing=null;
            px=py=pz=strokeStart=0;
            strokes=2;
            coast=false;
            Arrays.fill(weight,0);
            Arrays.fill(spring,0);
            Arrays.fill(omega,0);
            Arrays.fill(tailSpeed,0);
            liftVelocity=0;
            terrain.reset();
            jointsAt=Long.MIN_VALUE;
            wingPhase=stride=0;
        }
        System.arraycopy(pose,0,previous,0,pose.length);
        double turn=wrap(facing-yaw);
        yaw+=turn;
        rate=mix(rate,turn,.43);
        double oldSpeed=horizontal;
        horizontal=mix(horizontal,speed,.44);
        vertical=mix(vertical,vy,.43);
        acceleration=mix(acceleration,horizontal-oldSpeed,.63);
        boolean evade=maneuver==FlightCue.EVADE;
        boolean levelFlight=horizontal>.78 && Math.abs(vertical)<.135 && Math.abs(acceleration)<.036
                && Math.abs(rate)<3.5 && !hover && !ground && !landing && !evade;
        coastTicks=levelFlight?coastTicks+1:0;
        if(coast && (!levelFlight || ++gliding>=coastLimit)) {
            coast=false;
            strokeStart=wingPhase;
            strokes=(int)Math.clamp(Math.round(2+(1.31-horizontal)*3+Math.abs(rate)*.18+Math.max(0,vertical)*4),2,4);
        }
        if (!levelFlight && !coast && (ground || hover || landing || vertical>.2)) strokeStart=wingPhase;
        if (!coast && coastTicks>=8 && wingPhase-strokeStart>=strokes) {
            coast=true;
            gliding=0;
            coastLimit=(int)Math.clamp(42+(horizontal-.78)*69-vertical*120,40,100);
        }
        Clip next=choose(ground,hover,landing,evade,speed);
        if(base!=null && next!=base && !ground && !landing && !hover && next!=RECOVER && next!=DIVE_START
                && next!=BRAKE && now-entered[base.ordinal()]<6) next=base;
        System.arraycopy(weight,0,oldWeight,0,weight.length);
        if (base!=next) {
            System.arraycopy(weight,0,source,0,weight.length);
            fade=next==HOVER || base==HOVER ? 15 : next==RECOVER ? 17
                    : next==GLIDE || next==FAST_GLIDE || base==GLIDE || base==FAST_GLIDE ? 13
                    : next==DIVE_START || next==DIVE ? 11 : next==TURN || next==BRAKE ? 8 : 10;
            base=next;
            entered[base.ordinal()]=now;
            if (reset) fade=1;
        }
        double alpha=reset ? 1 : ramp((now-entered[base.ordinal()]+1.0)/fade);
        double freq=0;
        for(int i=0;i<weight.length;i++) {
            weight[i]=mix(source[i],i==base.ordinal()?1:0,alpha);
            Clip c=Clip.ALL[i];
            freq+=weight[i]/(c.loop?c.ticks:38);
        }
        lastPhase=wingPhase;
        double clearance=terrain.nearFloor();
        double demand=Math.clamp(vertical*.28+Math.abs(rate)*.014+acceleration*.6
                +Math.abs(flight.bank())*.002+clearance*.07,-.14,.32);
        wingPhase+=freq*(1+demand);
        lastStride=stride; if (ground) stride+=Math.min(speed,.32)/2.5;
        approach(AIR,ground?0:1,reset?1:.35);
        pose[PITCH]=flight.pitch();
        pose[BANK]=-flight.bank();
        pose[LOOK]=flight.look();
        pose[TILT]=lookPitch;
        pose[LEFT]=flight.left();
        pose[RIGHT]=flight.right();
        stroke(demand,ground,reset);
        approach(TUCK,ground?0:landing?-7:Math.clamp(acceleration*28+horizontal*4-1
                -8*weight[BRAKE.ordinal()]-clearance*3,-9,6),.3);
        approach(YAW_LAG,Math.clamp(rate*1.25,-9,9),.28);
        approach(SWAY,Math.clamp(acceleration*14,-2,2),.31);
        for(int i=0;i<12;i++) {
            int k=NECK+i;
            double target=(i&1)==0 ? pose[LOOK] : pose[TILT];
            double response=.32+.022*(i/2);
            spring[i]=Math.clamp(spring[i]*(1-response)*(1-response)+response*response*(target-pose[k]),-4,4);
            pose[k]+=spring[i];
        }
        recordHips(vx,vy,vz,reset);
        if (reset) {
            System.arraycopy(weight,0,oldWeight,0,weight.length);
            System.arraycopy(pose,0,previous,0,pose.length);
        }
    }
    // Coordinates relative to spawn preserve world orientation and double precision at the world border.
    private void recordHips(double vx,double vy,double vz,boolean reset) {
        px+=vx; py+=vy; pz+=vz;
        cursor=(cursor+1)%HISTORY;
        double h=Math.toRadians(yaw),p=Math.toRadians(pose[PITCH]);
        double arm=39.0/16;
        x[cursor]=px-arm*Math.sin(h)*Math.cos(p);
        y[cursor]=py-arm*Math.sin(p);
        z[cursor]=pz+arm*Math.cos(h)*Math.cos(p);
        hipYaw[cursor]=yaw-pose[YAW_LAG];
        hipPitch[cursor]=pose[PITCH];
        if(reset) {
            Arrays.fill(x,x[cursor]); Arrays.fill(y,y[cursor]); Arrays.fill(z,z[cursor]);
            Arrays.fill(hipYaw,yaw); Arrays.fill(hipPitch,pose[PITCH]);
            return;
        }
        double distance=0, heading=yaw, pitch=pose[PITCH], yawSum=0, pitchSum=0;
        int near=cursor,age=0;
        for(int i=0;i<13;i++) {
            double length=i==12?9.1875:(i+1)*.625;
            int far=(near+HISTORY-1)%HISTORY;
            double segment=length(near,far);
            while(age<HISTORY-2 && distance+segment<length) {
                distance+=segment;
                near=far; far=(near+HISTORY-1)%HISTORY; age++;
                segment=length(near,far);
            }
            double u=Math.clamp((length-distance)/Math.max(.001,segment),0,1);
            double dx=x[near]-x[far],dz=z[near]-z[far];
            double hx=mix(hipYaw[near],hipYaw[far],u), hp=mix(hipPitch[near],hipPitch[far],u);
            if(dx*dx+dz*dz>.01) {
                double track=Math.toDegrees(Math.atan2(dx,-dz));
                hx+=Math.clamp(wrap(track-hx),-26,26)*.55;
                hp+=Math.clamp(Math.toDegrees(Math.atan2(y[near]-y[far],Math.hypot(dx,dz)))-hp,-18,18)*.35;
            }
            double active=Math.clamp((horizontal+Math.abs(vertical))/.36+Math.abs(rate)*.08,0,1);
            double roll=Math.toRadians(pose[BANK]);
            double bend=wrap(heading-hx)*active;
            double lift=(hp-pitch)*active;
            double tip=i/12.0;
            // Project the world trail into the banked local frame. On stopping, unload the old turn.
            double side=bend*Math.cos(roll)+lift*Math.sin(roll)+rate*(1-tip)*.09;
            double rise=lift*Math.cos(roll)-bend*Math.sin(roll)+acceleration*(1.4+tip)
                    +pose[LIFT]*.16*(1-tip);
            int k=TAIL+i*2;
            pitchSum+=tailJoint(k,rise,tip,pitchSum,38,6);
            yawSum+=tailJoint(k+1,side,tip,yawSum,55,8);
            heading=hx; pitch=hp;
        }
    }
    private double tailJoint(int k,double target,double tip,double sum,double total,double limit) {
        double response=.62-.23*tip;
        // Reserve curvature for downstream joints instead of exhausting it at the pelvis.
        total*=.44+.56*tip;
        double speed=(1-response)*(1-response)*tailSpeed[k-TAIL]
                +response*response*(Math.clamp(target,-limit,limit)-pose[k]);
        double next=Math.clamp(pose[k]+Math.clamp(speed,-2.6,2.6),Math.max(-limit,-total-sum),Math.min(limit,total-sum));
        tailSpeed[k-TAIL]=next-pose[k];
        return pose[k]=next;
    }
    private double length(int i,int j) {
        double dx=x[i]-x[j],dy=y[i]-y[j],dz=z[i]-z[j];
        return Math.sqrt(dx*dx+dy*dy+dz*dz);
    }
}
