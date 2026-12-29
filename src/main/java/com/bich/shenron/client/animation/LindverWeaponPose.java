package com.bich.shenron.client.animation;

import com.bich.shenron.entity.LindverWeaponDefinition;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import net.minecraft.world.phys.Vec3;
import com.bich.shenron.combat.CastingSockets;
import software.bernie.geckolib.cache.object.GeoBone;

/** Rig-space constraint; uses this frame's animated bones, not last render's tracked matrices. */
public final class LindverWeaponPose {
    private LindverWeaponPose() { }

    public static void attach(GeoBone weapon, GeoBone grip) {
        if (weapon == null || grip == null) return;
        Matrix4f parent = modelTransform(weapon.getParent());
        Matrix4f relative = parent.invert().mul(modelTransform(grip));
        Vector3f point = relative.transformPosition(new Vector3f(
                grip.getPivotX(), grip.getPivotY(), grip.getPivotZ()));
        apply(weapon, relative, point);
    }

    public static void aimImpale(GeoBone weapon, GeoBone grip) {
        if (weapon == null || grip == null) return;
        var modelGrip = modelTransform(grip).transformPosition(
                new Vector3f(grip.getPivotX(), grip.getPivotY(), grip.getPivotZ()));
        var axis = CastingSockets.impaleHoldAxis(new Vec3(modelGrip.x / 16, modelGrip.y / 16, modelGrip.z / 16));
        var rotation = new Quaternionf().rotationTo(0, 1, 0, (float) axis.x, (float) axis.y, (float) axis.z);
        var inverseParent = modelTransform(weapon.getParent()).invert();
        var orientation = inverseParent.mul(new Matrix4f().translation(modelGrip).rotate(rotation));
        apply(weapon, orientation, orientation.getTranslation(new Vector3f()));
    }

    private static void apply(GeoBone weapon, Matrix4f relative, Vector3f point) {
        Vector3f scale = relative.getScale(new Vector3f());
        float cy = (float) Math.hypot(relative.m00()/scale.x,relative.m01()/scale.x);
        float x = cy > 1e-6F ? (float) Math.atan2(relative.m12()/scale.y,relative.m22()/scale.z)
                : (float) Math.atan2(-relative.m21()/scale.z,relative.m11()/scale.y);
        float y = (float) Math.atan2(-relative.m02()/scale.x,cy);
        float z = cy > 1e-6F ? (float) Math.atan2(relative.m01(),relative.m00()) : 0;
        weapon.updateRotation(x,y,z);
        weapon.updatePosition(-(point.x - weapon.getPivotX()),
                point.y - weapon.getPivotY(), point.z - weapon.getPivotZ());
        float size = LindverWeaponDefinition.HELD_SCALE;
        weapon.setScaleX(scale.x * size);
        weapon.setScaleY(scale.y * size);
        weapon.setScaleZ(scale.z * size);
    }

    /** Same T(position) T(pivot) Rz Ry Rx S T(-pivot) order as GeckoLib RenderUtil. */
    public static Matrix4f modelTransform(GeoBone bone) {
        if (bone == null) return new Matrix4f();
        return modelTransform(bone.getParent())
                .translate(-bone.getPosX(), bone.getPosY(), bone.getPosZ())
                .translate(bone.getPivotX(), bone.getPivotY(), bone.getPivotZ())
                .rotateZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX())
                .scale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ())
                .translate(-bone.getPivotX(), -bone.getPivotY(), -bone.getPivotZ());
    }
}
