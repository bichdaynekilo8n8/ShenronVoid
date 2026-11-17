package com.bich.shenron.client.animation;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

import java.util.WeakHashMap;

/** A final, reversible look layer. Never edits root motion or any authored animation. */
public final class ShenronAwakeningGazePose {
    private static final float RAD = (float) (Math.PI / 180);
    private final WeakHashMap<ShenronBossEntity, Aim> actors = new WeakHashMap<>();
    private final Applied neckApplied = new Applied(), headApplied = new Applied();

    /** Shared GeckoLib rigs must be restored before the next entity/frame is animated. */
    public void restore() { neckApplied.restore(); headApplied.restore(); }

    public void apply(GeoModel<ShenronBossEntity> model, ShenronBossEntity entity, float partial) {
        if (!entity.hasAwakeningGaze()) { actors.remove(entity); return; }
        GeoBone neck = model.getAnimationProcessor().getBone("neck");
        GeoBone head = model.getAnimationProcessor().getBone("head");
        if (neck == null || head == null || head.getParent() != neck) return;
        Aim aim = actors.computeIfAbsent(entity, ignored -> new Aim());
        double now = entity.level().getGameTime() + partial;
        float dt = aim.initialized ? (float) Math.clamp(now - aim.lastFrame, 0, 2) : 0;
        aim.lastFrame = now;
        var id = entity.getAwakeningGazeTargetUUID();
        var player = id.map(entity.level()::getPlayerByUUID).orElse(null);
        if (player != null && player.isAlive() && !player.isSpectator()) {
            aim.target = player.getEyePosition(partial); aim.lastTarget = now;
        } else if (id.isPresent()) {
            // A client need not track the remote player. Vanilla head/pitch updates are the fallback.
            float yaw = Mth.rotLerp(partial, entity.yHeadRotO, entity.getYHeadRot());
            float pitch = Mth.lerp(partial, entity.xRotO, entity.getXRot());
            aim.target = entity.getEyePosition(partial).add(Vec3.directionFromRotation(pitch, yaw).scale(32));
            aim.lastTarget = now;
        }
        if (aim.target == null) return;
        float weight = smooth(Math.clamp(entity.getCinematicElapsed() / 8F, 0, 1))
                * (1 - smooth((float) Math.clamp((now - aim.lastTarget - 20) / 20, 0, 1)));
        if (weight <= 0) return;
        Vec3 origin = entity.getPosition(partial);
        aim.targetLocal.set((float) (aim.target.x - origin.x), (float) (aim.target.y - origin.y), (float) (aim.target.z - origin.z));
        float yaw = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
        aim.base.identity().rotateY((180 - yaw) * RAD).scale(entity.getScale()).translate(0, .01F, 0);

        pivotFrame(aim.frame.set(aim.base), neck);
        solve(aim.frame, aim.targetLocal, neck.getRotZ(), 0, 0, aim.angles);
        float nx = Math.clamp(aim.angles.x * .30F, -30 * RAD, 30 * RAD);
        float ny = Math.clamp(aim.angles.y * .30F, -30 * RAD, 30 * RAD);
        if (!aim.initialized) { aim.neckX = nx; aim.neckY = ny; }
        else { aim.neckX = approach(aim.neckX, nx, dt * 8 * RAD); aim.neckY = approach(aim.neckY, ny, dt * 10 * RAD); }
        neckApplied.capture(neck);
        neck.setRotX(blend(neck.getRotX(), aim.neckX, weight));
        neck.setRotY(blend(neck.getRotY(), aim.neckY, weight));
        neckApplied.written();

        // Solve again in the animated head-parent space, including the corrected neck.
        // Eyes are at [0,28,-4], head pivot at [0,24,0] in all three shipped humanoid rigs.
        pivotFrame(aim.frame.set(aim.base), head);
        solve(aim.frame, aim.targetLocal, head.getRotZ(), .25F, -.25F, aim.angles);
        float hx = Math.clamp(aim.angles.x, -65 * RAD, 65 * RAD);
        float hy = Math.clamp(aim.angles.y, -60 * RAD, 60 * RAD);
        if (!aim.initialized) { aim.headX = hx; aim.headY = hy; }
        else { aim.headX = approach(aim.headX, hx, dt * 12 * RAD); aim.headY = approach(aim.headY, hy, dt * 16 * RAD); }
        headApplied.capture(head);
        head.setRotX(blend(head.getRotX(), aim.headX, weight));
        head.setRotY(blend(head.getRotY(), aim.headY, weight));
        headApplied.written();
        aim.initialized = true;
    }

    /** Same T * pivot * Rz * Ry * Rx * scale * -pivot order as GeckoLib RenderUtil. */
    static Matrix4f append(Matrix4f matrix, GeoBone bone) {
        return matrix.translate(-bone.getPosX() / 16, bone.getPosY() / 16, bone.getPosZ() / 16)
                .translate(bone.getPivotX() / 16, bone.getPivotY() / 16, bone.getPivotZ() / 16)
                .rotateZ(bone.getRotZ()).rotateY(bone.getRotY()).rotateX(bone.getRotX())
                .scale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ())
                .translate(-bone.getPivotX() / 16, -bone.getPivotY() / 16, -bone.getPivotZ() / 16);
    }

    private static void parents(Matrix4f matrix, GeoBone bone) {
        if (bone == null) return;
        parents(matrix, bone.getParent()); append(matrix, bone);
    }

    static Matrix4f pivotFrame(Matrix4f matrix, GeoBone bone) {
        parents(matrix, bone.getParent());
        return matrix.translate(-bone.getPosX() / 16, bone.getPosY() / 16, bone.getPosZ() / 16)
                .translate(bone.getPivotX() / 16, bone.getPivotY() / 16, bone.getPivotZ() / 16);
    }

    /** Iterative eye-ray solution, compensating the parent's full pitch/yaw/roll and translations. */
    static void solve(Matrix4f pivotFrame, Vector3f target, float roll, float eyeY, float eyeZ, Vector3f angles) {
        Vector3f local = new Matrix4f(pivotFrame).invert().transformPosition(new Vector3f(target)).rotateZ(-roll);
        float pitch = 0, yaw = 0;
        Vector3f eye = new Vector3f();
        for (int i = 0; i < 5; i++) {
            eye.set(0, eyeY, eyeZ).rotateX(pitch).rotateY(yaw);
            float dx = local.x - eye.x, dy = local.y - eye.y, dz = local.z - eye.z;
            if (dx * dx + dy * dy + dz * dz < 1.0E-8F) break;
            yaw = (float) Math.atan2(-dx, -dz);
            pitch = (float) Math.atan2(dy, Math.hypot(dx, dz));
        }
        angles.set(pitch, yaw, roll);
    }

    static float approach(float from, float to, float maximum) {
        return from + Math.clamp(wrap(to - from), -maximum, maximum);
    }
    private static float blend(float from, float to, float weight) { return from + wrap(to - from) * weight; }
    private static float wrap(float angle) { return (float) Math.atan2(Math.sin(angle), Math.cos(angle)); }
    private static float smooth(float t) { return t * t * (3 - 2 * t); }

    private static final class Aim {
        final Matrix4f base = new Matrix4f(), frame = new Matrix4f();
        final Vector3f targetLocal = new Vector3f(), angles = new Vector3f();
        Vec3 target;
        double lastFrame, lastTarget;
        float neckX, neckY, headX, headY;
        boolean initialized;
    }

    static final class Applied {
        GeoBone bone;
        float baseX, baseY, lastX, lastY;
        void capture(GeoBone next) { bone = next; baseX = next.getRotX(); baseY = next.getRotY(); }
        void written() { lastX = bone.getRotX(); lastY = bone.getRotY(); }
        void restore() {
            if (bone == null) return;
            if (bone.getRotX() == lastX) bone.setRotX(baseX);
            if (bone.getRotY() == lastY) bone.setRotY(baseY);
            bone = null;
        }
    }
}
