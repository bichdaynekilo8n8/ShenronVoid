package com.bich.shenron.client.animation;

import com.bich.shenron.combat.ShenronSwordPose;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.model.GeoModel;

/** Both meshes use the exact same absolute pose, after other controllers/clamps. */
public final class ShenronSwordPoseApplier {
    private ShenronSwordPoseApplier() { }
    public static <T extends GeoAnimatable> void apply(GeoModel<T> model,double time,double floorPixels,double weight) {
        ShenronSwordPose.Frame frame=ShenronSwordPose.sample(time,floorPixels);
        for(int i=0;i<ShenronSwordPose.BONES.length;i++) {
            var bone=model.getAnimationProcessor().getBone(ShenronSwordPose.BONES[i]);
            if(bone==null)continue;
            bone.setRotX((float)(frame.pitch()[i]*weight));bone.setRotY(0);bone.setRotZ(0);
            bone.setPosX(0);bone.setPosY((float)((i==0?frame.rootY():i==1?frame.pelvisY():0)*weight));bone.setPosZ(0);
            bone.setScaleX(1);bone.setScaleY(1);bone.setScaleZ(1);
        }
        var orb=model.getAnimationProcessor().getBone("death_soul_orb");
        if(orb!=null)orb.setHidden(true);
    }
}
