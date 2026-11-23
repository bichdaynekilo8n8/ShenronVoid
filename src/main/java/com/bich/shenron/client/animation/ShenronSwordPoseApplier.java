package com.bich.shenron.client.animation;

import com.bich.shenron.combat.ShenronSwordPose;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.model.GeoModel;

/** Both meshes use the exact same absolute pose, after other controllers/clamps. */
public final class ShenronSwordPoseApplier {
    private ShenronSwordPoseApplier() { }
    public static <T extends GeoAnimatable> void apply(GeoModel<T> model,double time,double floorPixels,double weight) {
        apply(model, ShenronSwordPose.sample(time,floorPixels), weight);
    }
    public static <T extends GeoAnimatable> void apply(GeoModel<T> model, ShenronSwordPose.Frame frame, double weight) {
        for(int i=0;i<ShenronSwordPose.BONES.length;i++) {
            var bone=model.getAnimationProcessor().getBone(ShenronSwordPose.BONES[i]);
            if(bone==null)continue;
            // Cancel into the current controller pose, not a weighted rest/T-pose.
            float w=(float)Math.clamp(weight,0,1);
            float target=(float)frame.pitch()[i];
            float delta=(float)Math.atan2(Math.sin(target-bone.getRotX()),Math.cos(target-bone.getRotX()));
            bone.setRotX(bone.getRotX()+delta*w);
            bone.setRotY(bone.getRotY()*(1-w));bone.setRotZ(bone.getRotZ()*(1-w));
            bone.setPosX(bone.getPosX()*(1-w));
            bone.setPosY(bone.getPosY()*(1-w)+(float)(i==0?frame.rootY():i==1?frame.pelvisY():0)*w);
            bone.setPosZ(bone.getPosZ()*(1-w));
            bone.setScaleX(bone.getScaleX()*(1-w)+w);
            bone.setScaleY(bone.getScaleY()*(1-w)+w);
            bone.setScaleZ(bone.getScaleZ()*(1-w)+w);
        }
        var orb=model.getAnimationProcessor().getBone("death_soul_orb");
        if(orb!=null)orb.setHidden(true);
    }
}
