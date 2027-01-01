package com.bich.shenron.reborn.client.render;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.reborn.monster.DragonSockets;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;

import static com.bich.shenron.reborn.client.render.DragonMotion.*;
import static com.bich.shenron.reborn.client.render.DragonMotion.Clip.*;

/** One set of contacts per dragon. Only sample() reads the level, once per simulation tick. */
final class DragonTerrain {
    interface Floor { double at(double x,double y,double z); }
    private EnderDragon source;
    private final Floor shapes=this::cast;
    private final BlockPos.MutableBlockPos cell=new BlockPos.MutableBlockPos();
    private final Vector3d origin=new Vector3d(), previous=new Vector3d(), point=new Vector3d();
    final Matrix4d model=new Matrix4d();
    private double yaw,oldYaw,clearance,compression,oldCompression,tilt,oldTilt,lean,oldLean;
    private final double[] stanceX=new double[4],stanceZ=new double[4];
    private long sampled=Long.MIN_VALUE;
    final Foot[] feet={new Foot(),new Foot(),new Foot(),new Foot()};
    private final double[] obstacle=new double[12],oldObstacle=new double[12];

    static final class Foot {
        final Vector3d anchor=new Vector3d(),old=new Vector3d(),start=new Vector3d(),goal=new Vector3d();
        double pitch,roll,oldPitch,oldRoll,weight,last,heading,oldHeading,fromHeading;
        boolean planted,swing;
        void reset() {
            planted=swing=false;
            weight=last=pitch=roll=oldPitch=oldRoll=heading=oldHeading=0;
        }
    }

    void bind(int index,double x,double z) {
        stanceX[index]=x;
        stanceZ[index]=z;
    }

    void reset() {
        sampled=Long.MIN_VALUE;
        for(Foot foot:feet) foot.reset();
        clearance=compression=tilt=lean=0;
        java.util.Arrays.fill(obstacle,0);
    }
    double nearFloor() { return clearance; }
    double support(float partial) { return mix(oldCompression,compression,partial); }
    double pitch(float partial) { return mix(oldTilt,tilt,partial); }
    double roll(float partial) { return mix(oldLean,lean,partial); }
    double tail(int i,float partial) { return mix(oldObstacle[i],obstacle[i],partial); }
    boolean ready() { return sampled!=Long.MIN_VALUE; }

    private double cast(double x,double y,double z) {
        var level=source.level();
        if(!ChunkAvailability.hasChunk(level, cell.set(x,y,z))) return Double.NaN;
        var hit=level.clip(new ClipContext(new Vec3(x,y+1.35,z),new Vec3(x,y-4,z),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,source));
        return hit.getType()==HitResult.Type.MISS?Double.NaN:hit.getLocation().y;
    }
    void sample(EnderDragon d,DragonMotion motion,boolean ground,boolean landing,double distanceSqr) {
        source=d;
        try {
            sample(shapes,motion,d.getX(),d.getY(),d.getZ(),d.getYRot(),ground,landing,
                    distanceSqr>160*160?8:distanceSqr>80*80?4:1);
        } finally { source=null; }
    }
    Matrix4d frame(float t) {
        return model.translation(mix(previous.x,origin.x,t),mix(previous.y,origin.y,t),mix(previous.z,origin.z,t))
                .rotateY(-Math.toRadians(mix(oldYaw,yaw,t))).translate(0,0,DragonSockets.MODEL_Z);
    }
    void sample(Floor floor,DragonMotion m,double x,double y,double z,double angle,boolean ground,boolean landing,int lod) {
        if(sampled==m.tick) return;
        boolean fresh=sampled==Long.MIN_VALUE;
        sampled=m.tick;
        previous.set(origin);
        origin.set(x,y,z);
        oldYaw=yaw;
        yaw+=wrap(angle-yaw);
        if(fresh) { previous.set(origin); oldYaw=yaw; }
        frame(1);
        long age=m.tick-m.start;
        boolean takeoff=m.action==TAKEOFF && age<=6;
        boolean touchdown=m.action==FRACAS && age>=21 || m.action==LAND && age>=9;
        boolean stance=(ground || touchdown || takeoff) && m.action!=RAPT
                && (m.action==null || !m.action.cinematic()) && (m.action!=TAKEOFF || takeoff);
        boolean refresh=fresh || m.tick%lod==0 || touchdown && age==23 || takeoff;
        if(refresh && (stance || landing || m.tick%4==0 || fresh)) {
            double h=floor.at(x,y,z);
            clearance=Double.isFinite(h)?ramp(1-(y-h)/3):0;
        }
        double speed=Math.hypot(x-previous.x,z-previous.z);
        double sum=0,front=0,side=0,count=0;
        for(int i=0;i<4;i++) {
            Foot f=feet[i];
            boolean fore=i<2;
            double sign=(i&1)==0?-1:1;
            f.old.set(f.anchor);
            f.oldPitch=f.pitch; f.oldRoll=f.roll; f.last=f.weight; f.oldHeading=f.heading;
            if(stance && (refresh || !f.planted)) {
                model.transformPosition(stanceX[i],0,stanceZ[i],point);
                double phase=(m.stride+(i==0 || i==3?0:.5))%1;
                boolean stepping=speed>.006 && phase>.55;
                if(!f.planted) {
                    f.anchor.set(point); f.heading=yaw;
                    f.swing=false;
                } else if((stepping || f.swing) && speed>.006) {
                    if(!f.swing) {
                        f.start.set(f.anchor); f.fromHeading=f.heading;
                        f.swing=true;
                    }
                    double u=stepping?ramp((phase-.55)/.45):1;
                    double lead=Math.min(.57,speed*5);
                    f.goal.set(point).add((x-previous.x)*lead/speed,0,(z-previous.z)*lead/speed);
                    f.start.lerp(f.goal,u,f.anchor);
                    f.heading=mix(f.fromHeading,yaw,u);
                    if(!stepping) f.swing=false;
                } else {
                    f.swing=false;
                    // Replant on a pivot turn if the previous footprint has left the reachable cone.
                    if(Math.hypot(point.x-f.anchor.x,point.z-f.anchor.z)>.83 || Math.abs(yaw-f.heading)>32) {
                        f.anchor.lerp(point,.38);
                        f.heading=mix(f.heading,yaw,.38);
                    }
                }
                double h=floor.at(f.anchor.x,y,f.anchor.z);
                f.planted=Double.isFinite(h) && Math.abs(h-y)<1.17;
                if(f.planted) {
                    double right=floor.at(f.anchor.x+.38,y,f.anchor.z);
                    double back=floor.at(f.anchor.x,y,f.anchor.z+.38);
                    double slopeX=Double.isFinite(right)?Math.clamp((right-h)/.38,-.32,.32):0;
                    double slopeZ=Double.isFinite(back)?Math.clamp((back-h)/.38,-.32,.32):0;
                    f.roll=mix(f.roll,Math.atan(slopeX),.4);
                    f.pitch=mix(f.pitch,-Math.atan(slopeZ),.4);
                    double u=f.swing?ramp((phase-.55)/.45):0;
                    f.anchor.y=h+1.52*u*(1-u);
                }
            }
            if(!stance) f.planted=false;
            double target=f.planted?1:0;
            f.weight=fresh || touchdown && age==23 ? target:Math.clamp(target,f.weight-.22,f.weight+.34);
            if(f.planted && !f.swing) {
                double height=f.anchor.y-y;
                sum+=height; front+=fore?height:-height; side+=sign*height; count++;
            }
            if(fresh || f.last==0) {
                f.old.set(f.anchor); f.oldHeading=f.heading;
                if(fresh) f.last=f.weight;
            }
        }
        oldCompression=compression; oldTilt=tilt; oldLean=lean;
        double brace=takeoff?.18*ramp(age/4.0)*(1-ramp((age-4)/2.0)):0;
        double sink=touchdown?.14*Math.exp(-Math.abs(age-(m.action==FRACAS?24:13))*.36):0;
        double response=fresh?1:.38;
        compression=mix(compression,count>0?Math.clamp(sum/count-.16-brace-sink,-.56,.38):0,response);
        tilt=mix(tilt,count>=2?Math.clamp(front/count*.65,-.18,.18):0,response);
        lean=mix(lean,count>=2?Math.clamp(side/count,-.19,.19):0,response);
        if(fresh) { oldCompression=compression; oldTilt=tilt; oldLean=lean; }
        double track=Math.toRadians(yaw),bend=tilt+Math.toRadians(m.pose[PITCH])*m.pose[AIR];
        model.transformPosition(0,3.25+compression-1.94*Math.sin(bend),39./16,point);
        double roll=Math.toRadians(-m.pose[BANK])*m.pose[AIR]+lean;
        double baseFlight=m.pose[AIR];
        for(int i=0;i<12;i++) {
            oldObstacle[i]=obstacle[i];
            double yawJoint=Math.toRadians(m.pose[TAIL+i*2+1])*baseFlight;
            double pitchJoint=Math.toRadians(m.pose[TAIL+i*2])*baseFlight;
            track-=yawJoint*Math.cos(roll)+pitchJoint*Math.sin(roll);
            bend+=pitchJoint*Math.cos(roll)-yawJoint*Math.sin(roll);
            double len=i==11?37./16:.625;
            point.add(-len*Math.sin(track)*Math.cos(bend),-len*Math.sin(bend),len*Math.cos(track)*Math.cos(bend));
            if(!fresh && (m.tick+i)%(lod*2)!=0) continue;
            double h=floor.at(point.x,point.y,point.z);
            double rise=Double.isFinite(h)?Math.clamp(h+.62-point.y,0,3):0;
            obstacle[i]=mix(obstacle[i],rise,fresh?1:.48);
            if(fresh) oldObstacle[i]=obstacle[i];
        }
    }
}
