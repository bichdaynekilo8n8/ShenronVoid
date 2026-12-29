package com.bich.shenron.world.fracture;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Authoritative mouth transforms for the awakened Wither's guardians/wither.json rig. */
public final class WitherSockets {
    public static final float SCALE = 1.75F;
    public static final float MOUTH_Y = -.12F, MOUTH_Z = -.34F;
    // everything.y + body.y + heads.y, in model pixels.
    public static final float NECK_Y = 3 + 2 - 7;

    private WitherSockets() {}

    public static Vec3 muzzle(Vec3 position, float bodyYaw, int slot, float yaw, float pitch) {
        // LivingEntityRenderer translates by -1.501 after scaling and reflects the model's Y and Z axes.
        int side = slot == 0 ? 0 : slot == 1 ? 1 : -1;
        Vec3 pivot = new Vec3(side * SCALE, (1.501F - (NECK_Y + slot) / 16) * SCALE, side * SCALE / 16)
                .yRot(-bodyYaw * Mth.DEG_TO_RAD);
        Vec3 mouth = new Vec3(0, -MOUTH_Y * SCALE, -MOUTH_Z * SCALE)
                .xRot(-pitch * Mth.DEG_TO_RAD).yRot(-yaw * Mth.DEG_TO_RAD);
        return position.add(pivot).add(mouth);
    }
}
