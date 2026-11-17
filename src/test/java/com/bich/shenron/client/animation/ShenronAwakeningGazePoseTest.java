package com.bich.shenron.client.animation;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.cache.object.GeoBone;

import static org.junit.jupiter.api.Assertions.*;

class ShenronAwakeningGazePoseTest {
    private static final float RAD = (float) Math.PI / 180;

    @Test void eyeRayHitsFrontBackSidesAndElevatedTargetsInAnimatedParentSpace() {
        for (float bodyYaw : new float[]{0, 90, -90, 179, -179})
            for (float lean : new float[]{-80, -35, 0, 30})
                for (Vector3f target : new Vector3f[]{new Vector3f(0, 2, 12), new Vector3f(0, 2, -12),
                        new Vector3f(12, 2, 0), new Vector3f(-12, 2, 0), new Vector3f(3, 16, 5)}) {
                    Matrix4f frame = new Matrix4f().rotateY((180 - bodyYaw) * RAD)
                            .translate(0, 1.5F, 0).rotateZ(.13F).rotateY(.08F).rotateX(lean * RAD);
                    assertAim(frame, target, -.06F);
                }
    }

    private static void assertAim(Matrix4f frame, Vector3f target, float roll) {
        Vector3f angles = new Vector3f();
        ShenronAwakeningGazePose.solve(frame, target, roll, .25F, -.25F, angles);
        Matrix4f head = new Matrix4f(frame).rotateZ(roll).rotateY(angles.y).rotateX(angles.x);
        Vector3f eyes = head.transformPosition(new Vector3f(0, .25F, -.25F));
        Vector3f forward = head.transformDirection(new Vector3f(0, 0, -1)).normalize();
        Vector3f expected = new Vector3f(target).sub(eyes).normalize();
        assertTrue(forward.dot(expected) > .99999F, "eye ray must reach the actual target, including parent roll");
    }

    @Test void realSovereignKneelAndRootLoweringAreIncludedInEyeOrigin() {
        String[] names = {"root", "pelvis", "waist", "body", "chest", "neck", "head"};
        for (int tick : new int[]{0, 60, 100, 180, 220, 300, 380, 400}) {
            GeoBone parent = null;
            GeoBone head = null;
            for (int i = 0; i < names.length; i++) {
                head = new GeoBone(parent, names[i], false, 0D, false, false);
                head.setPivotY(i < 1 ? 0 : i < 4 ? 12 : i == 4 ? 20 : 24);
                head.setRotX(ShenronPhase5Pose.rotation(i, 0, tick));
                head.setRotY(ShenronPhase5Pose.rotation(i, 1, tick));
                head.setRotZ(ShenronPhase5Pose.rotation(i, 2, tick));
                head.setPosX(ShenronPhase5Pose.position(i, 0, tick));
                head.setPosY(ShenronPhase5Pose.position(i, 1, tick));
                head.setPosZ(ShenronPhase5Pose.position(i, 2, tick));
                parent = head;
            }
            Matrix4f frame = ShenronAwakeningGazePose.pivotFrame(new Matrix4f().rotateY((float) Math.PI), head);
            assertAim(frame, new Vector3f(7, 5, 14), head.getRotZ());
        }
    }

    @Test void shortestAngleInterpolationNeverSpinsAcrossTheYawSeam() {
        float current = 179 * RAD;
        float next = ShenronAwakeningGazePose.approach(current, -179 * RAD, 8 * RAD);
        assertEquals(2 * RAD, next - current, .00001F);
        for (int i = 0; i < 1000; i++) {
            float target = (float) (Math.sin(i * .07) * Math.PI);
            next = ShenronAwakeningGazePose.approach(current, target, 12 * RAD);
            assertTrue(Math.abs(next - current) <= 12 * RAD + .00001F);
            current = next;
        }
    }

    @Test void gazeRestoresBasePoseBeforeAnotherFrameOrAnotherBossUsesTheRig() {
        var head = new GeoBone(null, "head", false, 0D, false, false);
        var applied = new ShenronAwakeningGazePose.Applied();
        for (int frame = 0; frame < 1000; frame++) {
            applied.restore();
            assertEquals(0, head.getRotX()); assertEquals(0, head.getRotY());
            applied.capture(head); head.setRotX(.4F); head.setRotY(-.3F); applied.written();
        }
        applied.restore(); assertEquals(0, head.getRotX()); assertEquals(0, head.getRotY());
        applied.capture(head); head.setRotX(.5F); applied.written();
        head.setRotX(.2F); // A later owner has already authored a fresh pose.
        applied.restore(); assertEquals(.2F, head.getRotX());
    }
}
