package com.bich.shenron.client.animation;

import java.util.IdentityHashMap;
import software.bernie.geckolib.cache.object.GeoBone;

/** Restores the authored pose before GeckoLib takes its next controller snapshots.
 * A GeoModel's bones are shared by every rendered entity, including extra render passes. */
public final class ProceduralPoseSnapshot {
    private final IdentityHashMap<GeoBone, float[]> base = new IdentityHashMap<>();
    private long lastInstance = Long.MIN_VALUE;
    private double lastTime = Double.NaN;
    private GeoBone lastRig;

    /** GeckoLib skips identical re-renders; leave the already composed pose intact too. */
    public boolean isRepeat(long instance, double time, Iterable<GeoBone> bones) {
        var iterator = bones.iterator();
        GeoBone rig = iterator.hasNext() ? iterator.next() : null;
        boolean repeat = instance == lastInstance && time == lastTime && rig == lastRig;
        lastInstance = instance; lastTime = time; lastRig = rig;
        return repeat;
    }

    public void capture(Iterable<GeoBone> bones) {
        base.clear();
        for (GeoBone b : bones) {
            base.put(b, new float[]{b.getRotX(), b.getRotY(), b.getRotZ(),
                    b.getPosX(), b.getPosY(), b.getPosZ(),
                    b.getScaleX(), b.getScaleY(), b.getScaleZ(), b.isHidden() ? 1 : 0});
        }
    }

    public void restore() {
        base.forEach((b, v) -> {
            b.setRotX(v[0]); b.setRotY(v[1]); b.setRotZ(v[2]);
            b.setPosX(v[3]); b.setPosY(v[4]); b.setPosZ(v[5]);
            b.setScaleX(v[6]); b.setScaleY(v[7]); b.setScaleZ(v[8]);
            b.setHidden(v[9] != 0);
        });
        base.clear();
    }
}
