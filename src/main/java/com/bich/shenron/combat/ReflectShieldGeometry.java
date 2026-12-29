package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** The visual surface of the barrier. It never adds a gameplay collider. */
public final class ReflectShieldGeometry {
    public record Surface(Vec3 center, double width, double height) {
        Vec3 scale(Vec3 local) {
            return new Vec3(local.x * width, local.y * height, local.z * width);
        }

        Vec3 unit(Vec3 world) {
            return new Vec3(world.x / width, world.y / height, world.z / width);
        }
    }
    record Strike(Vec3 direction, Vec3 point) {}

    private ReflectShieldGeometry() {}

    public static Surface surface(ShenronBossEntity boss, Vec3 feet) {
        double height = boss.getBbHeight();
        return new Surface(feet.add(0, height * .52, 0), Math.max(2.55, .93 * boss.getBbWidth() + 1.15),
                Math.max(1.96, height * .60 + .73));
    }

    static Strike strike(Surface shell, DamageSource source) {
        Vec3 origin = source.getSourcePosition();
        if (source.getDirectEntity() instanceof Projectile projectile) {
            origin = projectile.position();
            Vec3 incoming = projectile.getDeltaMovement();
            if (incoming.lengthSqr() < 1e-8)
                incoming = origin.subtract(projectile.xo, projectile.yo, projectile.zo);
            if (incoming.lengthSqr() >= 1e-8) {
                Vec3 p = shell.unit(origin.subtract(shell.center));
                Vec3 velocity = shell.unit(incoming.normalize());
                double a = velocity.lengthSqr(), b = p.dot(velocity);
                double discriminant = b * b - a * (p.lengthSqr() - 1);
                if (discriminant >= 0) {
                    // This is the entry point of the incoming line, even if the hit callback
                    // runs after the projectile has already passed the visual surface.
                    double time = (-b - Math.sqrt(discriminant)) / a;
                    if (time < 128 && time > -16)
                        return at(shell, p.add(velocity.scale(time)).normalize());
                }
            }
        }
        if (origin == null) return new Strike(Vec3.ZERO, shell.center);
        Vec3 local = shell.unit(origin.subtract(shell.center)).normalize();
        return at(shell, local);
    }

    private static Strike at(Surface shell, Vec3 direction) {
        return new Strike(direction, shell.center.add(shell.scale(direction)));
    }
}
