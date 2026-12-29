package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FractureField;
import com.bich.shenron.world.fracture.FracturePacket;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.fracture.FractureTimeline.*;

final class EndFractureCinematic {
    private record Key(Vec3 site,int lane) {}
    private EndFractureCinematic() {}

    static Vec3 gate(FracturePacket.Scene scene) { return scene.portal().add(0,6.2,0); }
    static double sky(double age) { return smooth(age,0,98)*(1-smooth(age,CLAIM,END)); }

    static Vec3 heart(FracturePacket.Scene scene,double age) {
        double u=smooth(age,319,CLAIM);
        return gate(scene).subtract(scene.relic()).lerp(new Vec3(0,.50,0),u)
                .add(0,.16*Math.sin(age*.071)*(1-u),0);
    }

    static void draw(ClientLevel level, FracturePacket.Scene scene,double age,boolean detail,
                     boolean assembling, RelicEnergyRender ribbons) {
        if(age<0 || age>=END) return;
        var material=RelicCinematics.silver();
        var target=scene.relic().add(heart(scene,age));
        long seed=Double.doubleToLongBits(scene.dragon().x)^Double.doubleToLongBits(scene.relic().z);
        double gravity=smooth(age,55,228);
        double light=sky(age);
        int count=assembling ? detail ? 13 : 6 : 0;
        for(int i=0;i<count;i++) {
            double onset=6+i*3, angle=i*FractureField.GOLDEN+scene.yaw()*.017;
            double drift=2+FractureField.noise(seed,i)*7;
            Vec3 start=scene.dragon().add(Math.cos(angle)*drift,1.7+i*.37,Math.sin(angle)*drift);
            double u=smooth(age,onset,203+i*6);
            Vec3 pos=shard(start,target,angle,drift,u);
            double disperse=smooth(age,onset,onset+21)*(1-smooth(u,.80,1));
            if(disperse>.01) {
                material.model(new Key(scene.relic(),i),pos,target.subtract(pos),
                        .19+FractureField.noise(seed,i+16)*.51,.56,.25,light*disperse,age+i*5);
                if (i < 3 || detail && i < 6) {
                    double lag=Math.min(u,.15);
                    ribbons.stream(RelicEnergyRender.Profile.SILVER,t -> shard(start,target,angle,drift,u-(1-t)*lag),
                            .31,light*disperse*.72,age+i*3,true);
                }
            }
        }
        double fill=assembling ? smooth(age,81,157)*(1-smooth(age,322,406)) : 0;
        var rift=RelicCinematics.look(null);
        rift.model(new Key(scene.relic(),31),target,new Vec3(.24,.54,1),1.8*(1-.54*gravity),1.35,1.28,fill*.62,age);
        if(assembling && age>=362) {
            double down=smooth(age,362,416)*(1-smooth(age,428,CLAIM));
            double pulse=smooth(age,417,424)*(1-smooth(age,426,CLAIM));
            ribbons.veil(RelicEnergyRender.Profile.SILVER,target,.49+1.28*pulse,pulse*.73,age);
            RelicCinematics.ground(level,material,new Key(scene.relic(),32),scene.relic(),1.3+down*4.9,down*.71,age);
        }
    }

    private static Vec3 shard(Vec3 start, Vec3 target, double angle, double drift, double t) {
        double turn=angle+t*6.1;
        var motion=new Vec3(Math.cos(turn)*drift,-1.7+t*3.4,Math.sin(turn)*drift);
        return start.lerp(target,t).add(motion.scale(Math.sin(t*Math.PI)));
    }
}
