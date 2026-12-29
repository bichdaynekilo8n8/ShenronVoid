package com.bich.shenron.client.animation;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.Collection;
import java.util.WeakHashMap;

/**
 * GeckoLib shares one rig and only skips a repeat of its last rendered instance.
 * Interleaved shadow, world and portal passes can visit A, B, A. Replay A's local
 * pose, then let Gecko rebuild view-dependent matrices during the normal bone walk.
 */
public final class FramePoseCache {
    private static final int STRIDE = 13;
    private static final class Pose {
        final float[] values;
        long frame = Long.MIN_VALUE;
        Pose(int count) { values = new float[count * STRIDE]; }
    }

    private final WeakHashMap<Object, Pose> poses = new WeakHashMap<>();
    private GeoBone[] rig = new GeoBone[0];
    private int generation;
    private long frame;
    private Pose evaluated;
    private boolean replaying;

    /** The dispatcher has already applied TemporalDominion and per-entity tick freeze. */
    public static float partial(net.minecraft.world.entity.Entity actor, float supplied) {
        if (!actor.level().tickRateManager().runsNormally()
                || com.bich.shenron.temporal.TemporalDominion.slowed(actor)) return supplied;
        return CinematicRenderPipeline.partialTick(supplied);
    }

    public boolean replay(Object actor, Collection<GeoBone> bones) {
        return replay(actor, bones, CinematicRenderPipeline.frameId(), CinematicRenderPipeline.generation());
    }

    boolean replay(Object actor, Collection<GeoBone> bones, long currentFrame, int currentGeneration) {
        if (generation != currentGeneration || rig.length != bones.size()
                || rig.length > 0 && rig[0] != bones.iterator().next()) {
            generation = currentGeneration;
            rig = bones.toArray(GeoBone[]::new);
            poses.clear();
            evaluated = null;
            replaying = false;
        }
        frame = currentFrame;
        var snapshot = poses.get(actor);
        if (snapshot != null && snapshot.frame == frame && rig.length > 0) {
            restore(snapshot.values);
            replaying = evaluated != snapshot;
            return true;
        }
        // A controller's next animation transition samples the rig it last evaluated.
        // Never allow a replay of another actor to become its starting pose.
        if (replaying && evaluated != null) restore(evaluated.values);
        replaying = false;
        return false;
    }

    public void save(Object actor) {
        if (rig.length == 0) return;
        Pose pose = poses.computeIfAbsent(actor, ignored -> new Pose(rig.length));
        float[] v = pose.values;
        int i = 0;
        for (GeoBone bone : rig) {
            v[i++] = bone.getRotX(); v[i++] = bone.getRotY(); v[i++] = bone.getRotZ();
            v[i++] = bone.getPosX(); v[i++] = bone.getPosY(); v[i++] = bone.getPosZ();
            v[i++] = bone.getScaleX(); v[i++] = bone.getScaleY(); v[i++] = bone.getScaleZ();
            v[i++] = bone.getPivotX(); v[i++] = bone.getPivotY(); v[i++] = bone.getPivotZ();
            v[i++] = (bone.isHidden() ? 1 : 0) | (bone.isHidingChildren() ? 2 : 0)
                    | (bone.hasRotationChanged() ? 4 : 0) | (bone.hasPositionChanged() ? 8 : 0)
                    | (bone.hasScaleChanged() ? 16 : 0);
        }
        pose.frame = frame;
        evaluated = pose;
    }

    private void restore(float[] v) {
        int i = 0;
        for (GeoBone bone : rig) {
            bone.setRotX(v[i++]); bone.setRotY(v[i++]); bone.setRotZ(v[i++]);
            bone.setPosX(v[i++]); bone.setPosY(v[i++]); bone.setPosZ(v[i++]);
            bone.setScaleX(v[i++]); bone.setScaleY(v[i++]); bone.setScaleZ(v[i++]);
            bone.setPivotX(v[i++]); bone.setPivotY(v[i++]); bone.setPivotZ(v[i++]);
            int flags = (int) v[i++];
            bone.setHidden((flags & 1) != 0);
            bone.setChildrenHidden((flags & 2) != 0);
            bone.resetStateChanges();
            if ((flags & 4) != 0) bone.markRotationAsChanged();
            if ((flags & 8) != 0) bone.markPositionAsChanged();
            if ((flags & 16) != 0) bone.markScaleAsChanged();
        }
    }
}
