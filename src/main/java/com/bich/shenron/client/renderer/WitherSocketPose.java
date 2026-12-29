package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.GuardianRig;
import com.bich.shenron.world.fracture.WitherSockets;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/** Rotate the animated torso around the neck so the three aim channels stay in body-yaw space. */
final class WitherSocketPose {
    private final Matrix3f inverseRoot = new Matrix3f(), torso = new Matrix3f();
    private final Vector3f neck = new Vector3f(), offset = new Vector3f();

    void align(GuardianRig<?> rig) {
        var root = rig.bone("everything");
        var body = rig.bone("body");
        var heads = rig.bone("heads");
        inverseRoot.rotationZYX(root.zRot, root.yRot, root.xRot).transpose();
        torso.rotationZYX(body.zRot, body.yRot, body.xRot);
        inverseRoot.transform(neck.set(-root.x, WitherSockets.NECK_Y - root.y, -root.z));
        torso.transform(offset.set(heads.x, heads.y, heads.z));
        body.setPos(neck.x - offset.x, neck.y - offset.y, neck.z - offset.z);
        // JOML 1.10.5's quaternion Euler extraction skews pitch on mixed-axis rotations.
        torso.transpose().mul(inverseRoot).getEulerAnglesZYX(offset);
        heads.setRotation(offset.x, offset.y, offset.z);
    }
}
