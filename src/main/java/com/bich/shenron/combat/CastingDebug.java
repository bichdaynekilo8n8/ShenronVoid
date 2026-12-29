package com.bich.shenron.combat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Show server release points and tested contact spans with F3+B when enabled on the server. */
public final class CastingDebug {
    private static final boolean ENABLED = Boolean.getBoolean("shenronvoid.debugCasting");
    private CastingDebug() {}

    public static void trace(LivingEntity caster, Vec3 origin, Vec3 contact, double radius) {
        if (!ENABLED || !(caster.level() instanceof ServerLevel level)) return;
        SkillMomentPacket.instant(level, SkillMomentPacket.Kind.CAST_TRACE, caster.getId(),
                origin, contact == null ? origin : contact, (float) Math.clamp(radius, .018, 12));
    }
}
