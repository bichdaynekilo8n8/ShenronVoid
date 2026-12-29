package com.bich.shenron.client.animation;

import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronDeathHeadSocket;
import com.bich.shenron.entity.ShenronDeathCinematic;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

import static com.bich.shenron.entity.ShenronDeathCinematic.*;

/** Seekable final pose. Local rotations follow the actual parent chain of the rig. */
public final class ShenronSovereignDeathPose {
    public ShenronSovereignDeathPose() { }
    private final java.util.IdentityHashMap<GeoBone,float[]> previous = new java.util.IdentityHashMap<>();
    public void restore() {
        previous.forEach((b,v)->{
            b.setRotX(v[0]);b.setRotY(v[1]);b.setRotZ(v[2]);
            b.setPosX(v[3]);b.setPosY(v[4]);b.setPosZ(v[5]);
            b.setScaleX(v[6]);b.setScaleY(v[7]);b.setScaleZ(v[8]);b.setHidden(v[9]!=0);
        });previous.clear();
    }
    private static final float RAD = (float)(Math.PI / 180);
    private static final float[] TIMES = {0, 22, 50, 80, 190, 220, 258, 300, 420,
            448, 475, 518, 570};
    // root Y/Z, root pitch, pelvis, body, chest, head; right arm/elbow,
    // left arm/elbow, right hip/knee, left hip/knee. Rotations in degrees.
    private static final float[][] KEYS = {
            {0,0,0,0,0,0,0,0,0,0,0,0,0,0,0},
            {0,0,0,0,-8,-3,-15,22,-55,10,-15,14,-28,-10,-18},
            {0,0,0,0,-12,-4,-24,36,-72,22,-36,35,-72,-27,-42},
            {0,0,0,0,-16,-6,-28,44,-90,35,-55,50,-100,-43,-35},
            {0,0,0,0,-16,-6,-28,44,-90,35,-55,50,-100,-43,-35},
            {0,0,0,0,-18,-5,-24,33,-69,34,-54,50,-100,-43,-35},
            {0,0,0,0,-20,-5,-25,16,-36,31,-47,50,-100,-43,-35},
            {0,0,0,0,-22,-5,-31,12,-24,28,-38,50,-100,-43,-35},
            {0,0,0,0,-22,-5,-29,12,-24,28,-38,50,-100,-43,-35},
            {0,0,0,0,-13,-2,-10,9,-18,16,-24,35,-69,-25,-28},
            {0,0,0,0,-4,-1,6,6,-10,8,-12,10,-24,-10,-12},
            {0,0,0,0,0,0,3,2,-7,4,-8,4,-10,-3,-4},
            {0,0,0,0,ShenronDeathHeadSocket.BODY_PITCH,0,ShenronDeathHeadSocket.HEAD_PITCH,3,-8,3,-8,4,-10,-3,-4}
    };

    public static float time(ShenronBossEntity boss, float partial) {
        if (boss.isDeathCharging()) return Math.min(80, (boss.getDeathChargeTicks()+partial)*.4F);
        var scene = com.bich.shenron.world.altar.ShenronMusicPacket.lastCovenant(boss.level());
        int age = scene != null && scene.packet().bossId().equals(boss.getUUID())
                ? scene.ticks(boss.level().getGameTime()) : boss.getDeathCinematicTicks();
        return Math.min(END, age + partial);
    }
    public static float sample(float time, int channel) {
        time=Mth.clamp(time,0,ShenronDeathCinematic.RELEASE);
        if(channel==0||channel==1) {
            // Thigh 6, shin 5, sole 1 model units. Keep the soles on the
            // ground while the hips lower; release support only as levitation starts.
            float hip=sample(time,11)*RAD,knee=sample(time,12)*RAD;
            float support=channel==0?(float)(6*Math.cos(hip)+5*Math.cos(hip+knee)+1-12)
                    :(float)(6*Math.sin(hip)+5*Math.sin(hip+knee));
            return support
                    *(1-ShenronPhase5Rules.between(time,455,480));
        }
        int i=0;
        while(i<TIMES.length-2 && time>TIMES[i+1]) i++;
        float u=ShenronPhase5Rules.between(time,TIMES[i],TIMES[i+1]);
        return Mth.lerp(u,KEYS[i][channel],KEYS[i+1][channel]);
    }
    public static float alpha(String name, float progress, float height) {
        if (name.equals("sovereign_core")) return 1 - fade(progress, .965F, 1);
        if (name.startsWith("sovereign_horn") || name.startsWith("sovereign_eye")
                || name.equals("head") || name.equals("void_armor_crown") || name.equals("void_armor_crest"))
            return 1 - fade(progress, .89F, 1);
        int order=ShenronPhase5Rules.armorOrder(name);
        if(order>=0) {
            float start = .045F + order * .069F;
            return 1 - fade(progress, start, start + .25F);
        }
        if (name.startsWith("void_armor_orbit")) return 1 - fade(progress, .41F, .86F);
        float start = Math.clamp(height / 32F, 0, 1) * .76F;
        return 1 - fade(progress, start, start + .24F);
    }

    private static float fade(float value, float from, float to) {
        float u = Mth.clamp((value - from) / (to - from), 0, 1);
        return u * u * (3 - 2 * u);
    }

    public static float progress(ShenronBossEntity boss, float time) {
        return dissolve(time);
    }

    public void apply(GeoModel<ShenronBossEntity> model, ShenronBossEntity boss, float partial) {
        float t=time(boss,partial);
        float dissolve=progress(boss,t);
        // Reset the actual rig after all controllers. Armor stays parented to its real joint.
        for(GeoBone bone:model.getAnimationProcessor().getRegisteredBones()) {
            previous.put(bone,new float[]{bone.getRotX(),bone.getRotY(),bone.getRotZ(),
                    bone.getPosX(),bone.getPosY(),bone.getPosZ(),bone.getScaleX(),bone.getScaleY(),bone.getScaleZ(),bone.isHidden()?1:0});
            var rest=bone.getInitialSnapshot();
            bone.setHidden(bone.getName().equals("death_soul_orb"));
            if(rest==null)continue;
            bone.setRotX(rest.getRotX());bone.setRotY(rest.getRotY());bone.setRotZ(rest.getRotZ());
            bone.setPosX(rest.getOffsetX());bone.setPosY(rest.getOffsetY());bone.setPosZ(rest.getOffsetZ());
            bone.setScaleX(rest.getScaleX());bone.setScaleY(rest.getScaleY());bone.setScaleZ(rest.getScaleZ());
        }
        GeoBone root=bone(model,"root");
        if(root!=null){root.setPosY(root.getPosY()+sample(t,0));root.setPosZ(root.getPosZ()+sample(t,1));}
        rotate(model,"root",sample(t,2),0,0);
        rotate(model,"pelvis",sample(t,3),0,0);
        rotate(model,"body",sample(t,4),0,0);
        float tremor=(float)Math.sin(t*1.3)*.8F*ShenronPhase5Rules.between(t,0,15)
                *(1-ShenronPhase5Rules.between(t,45,60));
        float breath = (float) Math.sin(t * .115 - .29) * (1 - smooth(t, SILENCE, RELEASE)) * 1.12F;
        rotate(model,"chest",sample(t,5)+tremor+breath,0,tremor*.6F);
        rotate(model,"right_shoulder", breath * .66F, 0, -.9F * breath);
        rotate(model,"left_shoulder", breath * .52F, 0, .9F * breath);
        float gaze=smooth(t,FAREWELL,452)*(1-smooth(t,RELEASE,DISSOLVE));
        float yaw=Mth.clamp(Mth.wrapDegrees(Mth.rotLerp(partial,boss.yHeadRotO,boss.getYHeadRot())
                -Mth.rotLerp(partial,boss.yBodyRotO,boss.yBodyRot)),-55,55)*gaze;
        rotate(model,"neck",-5*gaze,-yaw*.3F,0);
        float parentPitch=sample(t,2)+sample(t,3)+sample(t,4)+sample(t,5)-5;
        float glance = 11 * smooth(t, SWORD - 12, SWORD + 14) * (1 - smooth(t, SWORD_RELEASE, ECHOES));
        rotate(model,"head",Mth.lerp(gaze,sample(t,6) + glance,-Mth.lerp(partial,boss.xRotO,boss.getXRot())-parentPitch),-yaw*.7F,0);
        float entry=ShenronPhase5Rules.between(t,0,30);
        rotate(model,"right_arm",sample(t,7),-12*entry,-12*entry);
        rotate(model,"right_elbow",sample(t,8),0,0);
        rotate(model,"left_arm",sample(t,9),12*entry,10*entry);
        rotate(model,"left_elbow",sample(t,10),0,0);
        float loosen = smooth(t, SWORD_RELEASE - 3, SWORD_RELEASE + 17)
                * (1 - smooth(t, 311, 381));
        rotate(model,"right_wrist", -21 * loosen - 6 * gaze, 6 * loosen, 15 * loosen);
        rotate(model,"left_wrist", -7 * gaze, 0, -5 * gaze + breath);
        rotate(model,"right_hip",sample(t,11),0,0);
        rotate(model,"right_knee",sample(t,12),0,0);
        rotate(model,"left_hip",sample(t,13),0,0);
        rotate(model,"left_knee",sample(t,14),0,0);
        rotate(model,"right_ankle",-sample(t,11)-sample(t,12),0,0);
        rotate(model,"left_ankle",-sample(t,13)-sample(t,14),0,0);
        for(GeoBone b:model.getAnimationProcessor().getRegisteredBones()) {
            String name=b.getName();int order=ShenronPhase5Rules.armorOrder(name);
            if(order<0&&!name.startsWith("void_armor_orbit")) continue;
            boolean crown = order >= 9;
            float release=crown ? .10F * smooth(t,475,SILENCE) : smooth(t,448 + Math.max(0,8-order)*3,535);
            float drift=ShenronDeathCinematic.storm(t);
            double a=(order < 0 ? name.charAt(name.length()-1) - '0' : order)*2.39996
                    + (t-448) * .022 * release;
            float spread=drift*.38F+release*(order<0?8:4.5F) + (crown ? 0 : dissolve*release*2);
            b.setPosX(b.getPosX()+(float)Math.cos(a)*spread);
            b.setPosZ(b.getPosZ()+(float)Math.sin(a)*spread*.65F);
            b.setPosY(b.getPosY()+spread*(.18F+(float)Math.sin(a)*.15F));
            b.setRotY(b.getRotY()+(drift+release)*(float)Math.sin(a)*.35F);
            b.setRotZ(b.getRotZ()+release*.35F);
        }
        GeoBone core=bone(model,"sovereign_core");
        float lastBeat=smooth(t, LAST_HEARTBEAT-3,LAST_HEARTBEAT+1)*(1-smooth(t,LAST_HEARTBEAT+1,RELEASE));
        float size=(1+.10F*(float)Math.sin(t*(.12F+.00039F*t)))
                *(1-.70F*smooth(t,SILENCE,RELEASE)+.70F*smooth(t,RELEASE,RELEASE+10))
                +.22F*lastBeat+.34F*smooth(t,END-12,END);
        if(core!=null){core.setScaleX(size);core.setScaleY(size);core.setScaleZ(size);}
        for(String n:new String[]{"sovereign_eye_left","sovereign_eye_right"}) {
            GeoBone eye=bone(model,n);
            if(eye==null)continue;
            float eyeLight=(1-.73F*smooth(t,40,155)+.37F*smooth(t,FAREWELL,475))
                    * (1 - smooth(t, END - 9, END));
            eye.setScaleY(Math.max(.02F,eyeLight));
        }
    }
    private static GeoBone bone(GeoModel<ShenronBossEntity> model,String name){return model.getAnimationProcessor().getBone(name);}
    private static void rotate(GeoModel<ShenronBossEntity> m,String name,float x,float y,float z){
        GeoBone b=bone(m,name);if(b==null)return;b.setRotX(x*RAD);b.setRotY(y*RAD);b.setRotZ(z*RAD);
    }
}
