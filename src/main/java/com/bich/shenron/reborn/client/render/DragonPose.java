package com.bich.shenron.reborn.client.render;

import java.util.*;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import com.bich.shenron.reborn.monster.ai.FlightPose;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.keyframe.KeyframeStack;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.loading.object.BakedAnimations;
import static com.bich.shenron.reborn.client.render.DragonMotion.*;
import static com.bich.shenron.reborn.client.render.DragonMotion.Clip.*;

/** Single writer for the shared Gecko model. Only immutable tracks and scratch buffers live here. */
final class DragonPose {
    private static final double RAD=Math.PI/180;

    private static final int CHANNELS=6;
    private final Map<String,Integer> indices=new HashMap<>();
    private final GeoBone[] bones;
    private final Curve[][] tracks=new Curve[Clip.ALL.length][];
    private final int[] neck=new int[6], tail=new int[12], legs=new int[4];
    private final int[] shoulders=new int[2], wrists=new int[2], upper=new int[2], elbow=new int[2], tips=new int[2];
    private final int[] joints=new int[12], lower=new int[4], paw=new int[4], claw=new int[4], fingers=new int[8];
    private final Matrix4d limb=new Matrix4d(), inverse=new Matrix4d();
    private final Vector3d goal=new Vector3d(), rotation=new Vector3d();
    private final double[] lengths=new double[12];
    private final int rootSlot, pitch, bank, body, chest, abdomen, pelvis, jaw, tongue, orb;
    private final double[] pose;
    private final boolean[] wing;
    final DragonMembrane membrane;
    final BakedGeoModel geometry;
    final BakedAnimations animations;

    DragonPose(BakedGeoModel model,BakedAnimations animations) {
        geometry=model;
        this.animations=animations;
        var list=new ArrayList<GeoBone>();
        for(var root:model.topLevelBones()) index(root,list);
        bones=list.toArray(GeoBone[]::new);
        membrane=new DragonMembrane(bones);
        pose=new double[bones.length*CHANNELS];
        rootSlot=slot("root"); pitch=slot("flight_control"); bank=slot("bank_control"); body=slot("body");
        chest=slot("chest"); abdomen=slot("abdomen"); pelvis=slot("pelvis");
        jaw=slot("jaw"); tongue=slot("tongue"); orb=slot("tail_orb");
        for(int i=0;i<6;i++) neck[i]=slot(i==5?"head":"neck"+(i+1));
        for(int i=0;i<12;i++) tail[i]=slot("tail"+(i+1));
        for(int i=0;i<2;i++) {
            String side=i==0?"_left":"_right";
            upper[i]=slot("wing"+side); elbow[i]=slot("forearm"+side); tips[i]=slot("wing_end"+side);
            shoulders[i]=slot("shoulder"+side); wrists[i]=slot("wingtip"+side);
            int j=i*6;
            joints[j]=shoulders[i]+2; joints[j+1]=upper[i]+2; joints[j+2]=elbow[i]+2;
            joints[j+3]=wrists[i]+2; joints[j+4]=tips[i]+2;
            joints[j+5]=shoulders[i]+1;
            for(int n=0;n<4;n++) fingers[4*i+n]=slot("finger"+(n+1)+side);
            for(int k=i;k<4;k+=2) {
                String suffix=(k<2?"_front":"_rear")+side;
                legs[k]=slot("leg_upper"+suffix);
                lower[k]=slot("leg_lower"+suffix);
                paw[k]=slot("paw"+suffix);
                claw[k]=slot("claw"+suffix);
                lengths[k]=(bones[legs[k]/6].getPivotY()-bones[lower[k]/6].getPivotY())/16.;
                lengths[4+k]=(bones[lower[k]/6].getPivotY()-bones[paw[k]/6].getPivotY())/16.;
                lengths[8+k]=bones[paw[k]/6].getPivotY()/16.;
            }
        }
        wing=new boolean[bones.length];
        cacheWingMask();
        for(Clip c:Clip.ALL) {
            var clip=animations.getAnimation("animation.better_ender_dragon."+c.key);
            if (clip==null) throw new IllegalArgumentException("Missing dragon animation "+c.key);
            var curves=new ArrayList<Curve>();
            for(var track:clip.boneAnimations()) {
                int offset=slot(track.boneName());
                compile(curves,offset,track.rotationKeyFrames(),c.loop);
                compile(curves,offset+3,track.positionKeyFrames(),c.loop);
            }
            tracks[c.ordinal()]=curves.toArray(Curve[]::new);
        }
    }
    private void index(GeoBone bone,List<GeoBone> list) {
        indices.put(bone.getName(),list.size()*CHANNELS);
        list.add(bone);
        for(var child:bone.getChildBones()) index(child,list);
    }
    private int slot(String name) {
        return Objects.requireNonNull(indices.get(name),name);
    }
    private void compile(List<Curve> out,int slot,KeyframeStack<Keyframe<MathValue>> stack,boolean loop) {
        if (!stack.xKeyframes().isEmpty()) out.add(new Curve(slot,stack.xKeyframes(),loop));
        if (!stack.yKeyframes().isEmpty()) out.add(new Curve(slot+1,stack.yKeyframes(),loop));
        if (!stack.zKeyframes().isEmpty()) out.add(new Curve(slot+2,stack.zKeyframes(),loop));
    }

    /** Time-aware cubic Hermite. The two ends of a cycle use the same limited tangent. */
    static final class Curve extends com.bich.shenron.reborn.monster.DragonCurve {
        final int slot;
        Curve(int slot,List<Keyframe<MathValue>> keys,boolean loop) {
            super(keys.size());
            this.slot=slot;
            int n=keys.size();
            double t=0;
            for(int i=0;i<n;i++) {
                var key=keys.get(i);
                time[i]=t+=key.length();
                value[i]=key.endValue().get();
            }
            prepare(loop);
        }
    }

    private void layer(Clip c,double t,double alpha,boolean additive) {
        layer(c,t,alpha,additive,0);
    }
    private void layer(Clip c,double t,double alpha,boolean additive,double decay) {
        if (alpha<=0) return;
        // Sparse channels are the mask. A cinematic also fades unkeyed channels to bind pose.
        if (!additive && c.cinematic()) {
            for(int i=0;i<pose.length;i++) pose[i]*=1-alpha;
            additive=true;
        }
        for(Curve curve:tracks[c.ordinal()]) {
            int i=curve.slot;
            double v=decay>0?curve.release(t,decay):curve.at(t);
            if (additive) pose[i]+=alpha*v;
            else if(i%CHANNELS<3) pose[i]+=alpha*Math.IEEEremainder(v-pose[i],Math.PI*2);
            else pose[i]=mix(pose[i],v,alpha);
        }
    }
    private static boolean ranged(Clip c) {
        return c==LASER || c==PLASMA || c==FIREBALL || c==VOID_STRAFING_RUN || c==ABYSSAL_SWEEP
                || c==PREDATORS_FEINT || c==FALL_OF_ETERNITY;
    }
    private static boolean locksHead(Clip c) { return c==SWEEP || c==BITE || c==ROAR || c==ECLIPSE_DIVE; }

    private void spread(double alpha) {
        for(Curve c:tracks[GLIDE.ordinal()]) {
            int k=c.slot;
            if (k%CHANNELS<3 && wing[k/CHANNELS]) pose[k]=mix(pose[k],c.at(0),alpha);
        }
    }
    private void cacheWingMask() {
        for(int i=0;i<bones.length;i++) {
            var parent=bones[i].getParent();
            wing[i]=i*CHANNELS==shoulders[0] || i*CHANNELS==shoulders[1]
                    || parent!=null && wing[slot(parent.getName())/CHANNELS];
        }
    }

    void bind(DragonTerrain terrain) {
        for(int i=0;i<4;i++) {
            var foot=bones[paw[i]/CHANNELS];
            terrain.bind(i,foot.getPivotX()/16.,foot.getPivotZ()/16.);
        }
    }

    void advance(DragonMotion m) {
        if(m.tick==m.jointsAt) return;
        compose(m,1,0);
        for(int i=0;i<joints.length;i++) m.joint(i,pose[joints[i]],m.jointsAt!=m.tick-1);
        m.jointsAt=m.tick;
    }

    private void compose(DragonMotion m,float partial,double domain) {
        Arrays.fill(pose,0);
        for(int i=0;i<m.weight.length;i++) {
            double w=mix(m.oldWeight[i],m.weight[i],partial);
            if (w>0) layer(Clip.ALL[i],m.sampleTime(Clip.ALL[i],partial),w,true);
        }
        double time=(double)m.tick+partial;
        Clip c=m.action, old=m.outgoing;
        double a=c==null?0:attackWeight(c,time-m.start);
        double release=m.releasedWeight(time);
        if(c==null || !c.cinematic()) a*=1-domain;
        if(old==null || !old.cinematic()) release*=1-domain;
        if (old!=null) layer(old,m.release-m.previousStart,release,false,time-m.release);
        if (c!=null) layer(c,time-m.start,a,false);
        double oldWeight=release*(1-a);
        double cinema=(c!=null && c.cinematic()?a:0)+(old!=null && old.cinematic()?oldWeight:0);
        double full=(c!=null && c.fullBody()?a:0)+(old!=null && old.fullBody()?oldWeight:0);
        double air=m.value(AIR,partial);
        double freedom=(1-full)*air;
        double physical=air*(1-cinema);
        pose[pitch]=m.value(PITCH,partial)*physical*RAD;
        double roll=-m.value(BANK,partial)*physical;
        pose[bank+2]=roll*RAD;
        double cast=(ranged(c)?a:0)+(ranged(old)?oldWeight:0);
        double bite=(c==BITE?a:0)+(old==BITE?oldWeight:0);
        double mask=1-cast-bite;
        for(int i=0;i<6;i++) {
            pose[rootSlot+i]*=mask;
            pose[body+i]*=mask;
        }
        double balance=(1-domain)*(1-cinema)*mask;
        double support=m.terrain.support(partial)*balance;
        pose[body+4]+=16*support;
        pose[body]+=m.terrain.pitch(partial)*balance;
        pose[body+2]+=m.terrain.roll(partial)*balance;
        // Counter-rotate the two girdles slightly as the load moves onto a diagonal pair.
        double weightShift=m.terrain.roll(partial)*balance*.17;
        pose[chest+2]+=weightShift;
        pose[pelvis+2]-=weightShift;
        double beat=m.value(LIFT,partial)*freedom*balance;
        pose[body+4]+=beat*1.45;
        pose[chest]+=beat*.018;
        pose[abdomen]-=beat*.012;
        double idle=beat*(1-(c==null?0:a)-(old==null?0:oldWeight));
        pose[jaw]-=idle*.012;
        pose[tongue]+=idle*.016;
        // Add the wind-up to secondary bones while the contact bones follow the authored clip.
        if (c==PLASMA || c==LASER || c==FIREBALL || c==ROAR) {
            double age = time - m.start;
            double pulse = a * Math.sin(Math.max(0, age) * .23);
            pose[tongue] += pulse * .046;
            pose[abdomen] -= pulse * .028;
            pose[pelvis] += pulse * .016;
        }
        double secondary=1-full;
        double breath=Math.sin(time*(2*Math.PI/73))*.42*secondary;
        double lag=m.value(YAW_LAG,partial)*freedom;
        pose[chest]+=RAD*(breath+m.value(SWAY,partial)*freedom)*mask;
        pose[chest+1]-=RAD*lag*.24*mask;
        pose[chest+2]+=RAD*roll*.058*mask;
        pose[abdomen]+=RAD*(-breath*.58-m.value(SWAY,partial)*freedom*.45);
        pose[abdomen+1]+=RAD*lag*.42;
        pose[pelvis+1]+=RAD*lag*.76;
        pose[pelvis+2]-=RAD*roll*.22;
        for(int i=0;i<2;i++) {
            double sign=i==0?1:-1;
            double dynamic=freedom*(1-domain)*(1-(c==BUFFET || c==GALE || c==BITE?a:0)
                    -(old==BUFFET || old==GALE || old==BITE?oldWeight:0));
            double drag=m.value(DRAG,partial)*dynamic, thrust=m.value(DRIVE,partial)*dynamic;
            int base=FOLD+5*i;
            for(int n=0;n<5;n++) {
                int slot=joints[i*6+n];
                double folded=switch(n) { case 0 -> -15; case 1 -> -29; case 2 -> -15; case 3 -> 18; default -> -9; };
                double drive=switch(n) {
                    case 0 -> 2.8*thrust-1.5*drag;
                    case 1 -> 3.2*thrust-2*drag;
                    case 2 -> 6*drag-2*thrust;
                    case 3 -> 3.5*drag;
                    default -> -2.5*drag;
                };
                pose[slot]=mix(pose[slot]+sign*RAD*drive,sign*RAD*folded,ramp(m.value(base+n,partial))*dynamic);
            }
            double fold=ramp(m.value(base,partial))*dynamic;
            pose[shoulders[i]+1]=mix(pose[shoulders[i]+1],sign*36*RAD,fold);
            for(int n=0;n<4;n++)
                pose[fingers[i*4+n]+2]+=sign*(4-n)*.009*m.value(PRESSURE+i,partial)*dynamic;
            double trim=roll*dynamic*(1-fold);
            pose[shoulders[i]+2]-=RAD*trim*.17;
            pose[shoulders[i]]+=RAD*sign*trim*.095;
            pose[wrists[i]+2]+=RAD*trim*.12;
            pose[legs[i]]+=RAD*m.value(TUCK,partial)*freedom*.75;
            pose[legs[i+2]]+=RAD*m.value(TUCK,partial)*freedom;
        }
        double aim=secondary*(1-(locksHead(c)?a:0)-(locksHead(old)?oldWeight:0));
        double stabilization=1;
        // In a dive the neck extends along the velocity vector. Do not counter-pitch to the horizon.
        double dive=mix(m.oldWeight[DIVE.ordinal()]+m.oldWeight[DIVE_START.ordinal()],
                m.weight[DIVE.ordinal()]+m.weight[DIVE_START.ordinal()],partial);
        if (c!=LASER && c!=PLASMA && c!=FIREBALL) {
            stabilization=1-.91*dive;
        }
        double correct=(pose[body]+pose[chest])*freedom*(1-bite);
        for(int i=0;i<neck.length;i++) {
            int k=neck[i];
            double yaw=mix(m.value(NECK+2*i,partial),m.value(LOOK,partial),cast)*aim*(1-.78*dive*mask);
            double elevation=Math.clamp(mix(m.value(NECK+2*i+1,partial),m.value(TILT,partial),cast)
                    -pose[pitch]/RAD,-42,36)*aim*stabilization;
            pose[k]+=(elevation*RAD-correct)*FlightPose.share(i);
            pose[k+1]-=yaw*RAD*FlightPose.share(i);
            pose[k+2]-=roll*RAD*FlightPose.share(i)*.9;
        }
        double tailWeight=freedom*(1-(c==SWEEP || c==BITE?a:0)-(old==SWEEP || old==BITE?oldWeight:0));
        double curve=0,bend=0,avoid=0;
        double passive=(1-cinema)*(1-domain)*(1-(c==SWEEP || c==BITE?a:0)-(old==SWEEP || old==BITE?oldWeight:0));
        for(int i=0;i<12;i++) {
            int k=tail[i];
            double rise=m.terrain.tail(i,partial);
            if(i<11) rise=Math.max(rise,m.terrain.tail(i+1,partial)*.76);
            if(i<10) rise=Math.max(rise,m.terrain.tail(i+2,partial)*.47);
            double lift=Math.min(32*RAD,Math.atan2(rise,2.4));
            double extra=Math.clamp(lift-avoid,-5*RAD,5*RAD);
            avoid+=extra;
            double elevation=pose[k]+RAD*m.value(TAIL+i*2,partial)*tailWeight-extra*passive;
            double lateral=pose[k+1]+RAD*m.value(TAIL+i*2+1,partial)*tailWeight;
            double low=Math.max(-9*RAD,-53*RAD-curve),high=Math.min(9*RAD,53*RAD-curve);
            double left=Math.max(-10*RAD,-66*RAD-bend),right=Math.min(10*RAD,66*RAD-bend);
            pose[k]=mix(elevation,Math.clamp(elevation,low,Math.max(low,high)),passive);
            pose[k+1]=mix(lateral,Math.clamp(lateral,left,Math.max(left,right)),passive);
            curve+=pose[k]; bend+=pose[k+1];
        }
        pose[orb]+=RAD*m.value(ORB,partial)*tailWeight;
        pose[orb+1]+=RAD*m.value(ORB+1,partial)*tailWeight;
        solveFeet(m.terrain,partial,balance);
        if(m.jointsAt==m.tick) for(int j=0;j<joints.length;j++)
            pose[joints[j]]=mix(m.oldAngles[j],m.angles[j],partial);
        if (domain>0 && cinema<1) {
            spread(domain*(1-cinema));
            pose[jaw]=mix(pose[jaw],-.61,domain*(1-cinema));
        }
    }

    private void transform(int k) {
        var b=bones[k/CHANNELS];
        double x=b.getPivotX()/16.,y=b.getPivotY()/16.,z=b.getPivotZ()/16.;
        limb.translate(x-pose[k+3]/16,y+pose[k+4]/16,z+pose[k+5]/16)
                .rotateZYX(pose[k+2],pose[k+1],pose[k]).translate(-x,-y,-z);
    }

    private void solveFeet(DragonTerrain terrain,float partial,double permission) {
        if(!terrain.ready() || permission<=0) return;
        Matrix4d frame=terrain.frame(partial);
        for(int i=0;i<4;i++) {
            var foot=terrain.feet[i];
            double influence=mix(foot.last,foot.weight,partial)*permission;
            if(influence<=0) continue;
            limb.set(frame);
            transform(rootSlot); transform(pitch); transform(bank); transform(body);
            if(i<2) transform(chest);
            else { transform(abdomen); transform(pelvis); }
            var hip=bones[legs[i]/6];
            foot.old.lerp(foot.anchor,partial,goal);
            double slope=mix(foot.oldPitch,foot.pitch,partial),camber=mix(foot.oldRoll,foot.roll,partial);
            goal.y+=lengths[i+8];
            limb.invertAffine(inverse).transformPosition(goal);
            goal.sub(hip.getPivotX()/16.,hip.getPivotY()/16.,hip.getPivotZ()/16.);
            double a=lengths[i],b=lengths[4+i],distance=goal.length();
            double reach=Math.clamp(distance,Math.abs(a-b)+.01,a+b-.00001);
            double knee=Math.acos(Math.clamp((reach*reach-a*a-b*b)/(2*a*b),-1,1));
            knee=Math.min(knee,2.05)*(i<2?1:-1);
            double upperAngle=Math.atan2(-goal.z,Math.hypot(goal.x,goal.y))-Math.atan2(b*Math.sin(knee),a+b*Math.cos(knee));
            double lateral=Math.clamp(Math.atan2(goal.x,-goal.y),-.52,.52);
            influence*=1-ramp((distance-a-b-.04)/.55);
            int thigh=legs[i],shin=lower[i],ankle=paw[i];
            pose[thigh]=mix(pose[thigh],Math.clamp(upperAngle,-1.42,1.42),influence);
            pose[thigh+1]*=1-influence;
            pose[thigh+2]=mix(pose[thigh+2],lateral,influence);
            pose[shin]=mix(pose[shin],knee,influence);
            pose[shin+1]*=1-influence;
            pose[shin+2]*=1-influence;
            transform(thigh); transform(shin);
            double heading=mix(foot.oldHeading,foot.heading,partial);
            limb.invertAffine(inverse).rotateZ(camber).rotateX(slope).rotateY(-heading*RAD).getEulerAnglesZYX(rotation);
            for(int j=0;j<3;j++) {
                double target=Math.clamp(rotation.get(j),-1.49,1.49);
                pose[ankle+j]=mix(pose[ankle+j],target,influence);
                pose[claw[i]+j]*=1-influence;
            }
        }
    }

    // Membrane vertices are shared by the baked rig and live outside GeoBone transforms.
    void applyMembrane(DragonMotion m, float partial, double domain) {
        double skin=(1-domain)*m.value(AIR,partial);
        if(m.action!=null && m.action.fullBody()) skin*=1-attackWeight(m.action,m.tick+partial-m.start);
        membrane.update((float)(skin*m.value(PRESSURE,partial)),(float)(skin*m.value(PRESSURE+1,partial)));
    }
    void apply(DragonMotion m,float partial,double domain,boolean orbOut) {
        compose(m,partial,domain);
        applyMembrane(m, partial, domain);
        for(int i=0,k=0;i<bones.length;i++,k+=CHANNELS) {
            bones[i].updateRotation((float)pose[k],(float)pose[k+1],(float)pose[k+2]);
            bones[i].updatePosition((float)pose[k+3],(float)pose[k+4],(float)pose[k+5]);
        }
        bones[tongue/CHANNELS].setHidden(Math.abs(pose[jaw])<=.21);
        bones[orb/CHANNELS].setHidden(orbOut);
    }
}
