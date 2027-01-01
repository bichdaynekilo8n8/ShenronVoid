package com.bich.shenron.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;


/** Tick-owned per-cast state. No emissions or world raycasts happen in the render pass. */
final class SharedVfxState {
    static final int GROUND_SEGMENTS = 32;

    SharedVfx.Options options;
    Vec3 previousEnd, end;
    boolean ready;
    private boolean contacted;
    private long lastAge = -1;

    long impactTick = Long.MIN_VALUE;
    Vec3 impactPoint;
    private boolean pendingContact;
    private boolean skipInitialImpact;
    private boolean guardianBurst;

    SharedVfxState(SharedVfx.Options options) { this.options = options; }

    void correct(SharedVfx.Options next) {
        if (next.contact() != null && !next.contact().equals(options.contact())) {
            contacted = false;
            pendingContact = true;
        }
        if (!java.util.Objects.equals(next.target(), options.target())) {
            ready = false;
        }
        options = next;
    }

    int duration(VfxDefinition definition) {
        return options.duration() == 0 ? definition.duration() : options.duration();
    }

    boolean continuous() { return options.playback() == SharedVfx.Playback.CONTINUOUS; }

    boolean expired(VfxDefinition definition, long age) { return !continuous() && age >= duration(definition); }

    SharedVfx.Profile profile(SharedVfx.Preset preset) {
        return options.profile() == null ? preset.profile() : options.profile();
    }

    boolean targetRemoved(ClientLevel level) {
        return options.contact() == null && VfxAttachment.detached(options.target(), level);
    }

    double progress(VfxDefinition definition, double age) {
        return Math.clamp(age / duration(definition), 0, 1);
    }

    double intensity(VfxDefinition definition, double age) {
        int duration = duration(definition);
        double fadeIn = Math.min(definition.fadeIn(), duration * .45);
        double fadeOut = continuous() ? 0 : Math.min(definition.fadeOut() * profile(definition.shared()).persistence, duration * .45);
        double arrival = fadeIn == 0 ? 1 : SharedVfx.Easing.SMOOTH.apply(age / fadeIn);
        double departure = fadeOut == 0 ? 1 : SharedVfx.Easing.SMOOTH.apply((duration - age) / fadeOut);
        return arrival * departure * options.intensity().at(progress(definition, age));
    }

    double size(SharedVfx.Preset preset) {
        double radius = options.radius() > 0 ? options.radius() : preset.size();
        double limit = preset.library() != null && preset.library().family() == SharedVfx.Family.SHOCKWAVE ? 160 : 32;
        return Math.min(limit, radius * options.scale());
    }

    double waveRadius(SharedVfx.Preset preset, double progress) {
        return size(preset) * (.06 + .94 * SharedVfx.Easing.EASE_OUT.apply(progress));
    }

    void tick(ClientLevel level, VfxDefinition definition, VfxDirector.Instance instance, long now) {
        var preset = definition.shared();
        var profile = profile(preset);
        var source = instance.current;
        var at = source.position();
        long age = now - instance.start;
        double progress = progress(definition, age);
        if (lastAge < 0 && age > 1) {
            skipInitialImpact = switch (preset.kind()) {
                case BEAM -> progress >= .23;
                case LIGHTNING -> progress >= .10;
                case ORB -> continuous() || progress >= .78;
                case IMPACT, DEBRIS -> true;
                default -> false;
            };
        }
        boolean freshPhase = (lastAge >= 0 && age - lastAge <= 2) || age <= 1;
        lastAge = age;
        var contact = options.contact();
        var target = options.target();
        var targetPose = target == null || contact != null ? null : target.sample(level);
        if (target != null && contact == null && (targetPose == null || !SharedVfx.finite(targetPose.position()))) {
            ready = false;
            return;
        }
        Vec3 next = contact != null ? contact.point() : targetPose != null ? targetPose.position()
                : source.transform(preset.span());
        Vec3 delta = next.subtract(at);
        double limit = options.range() > 0 ? options.range() : 256;
        if (delta.lengthSqr() > limit * limit) {
            next = at.add(delta.normalize().scale(limit));
            contact = null;
        }
        var kind = preset.kind();
        boolean beam = kind == SharedVfx.Kind.BEAM || kind == SharedVfx.Kind.LIGHTNING
                || kind == SharedVfx.Kind.LIBRARY && preset.library().layers().stream()
                .anyMatch(layer -> layer.shape() == VfxLibrary.Shape.BEAM);
        if (contact == null && options.clip() && beam
                && delta.lengthSqr() > 1e-8 && loaded(level, at) && loaded(level, next)) {
            var hit = clip(level, at, next);
            if (hit.getType() == HitResult.Type.BLOCK) {
                next = hit.getLocation();
                contact = new SharedVfx.Contact(next, Vec3.atLowerCornerOf(hit.getDirection().getNormal()),
                        level.getBlockState(hit.getBlockPos()), 1);
            }
        }
        previousEnd = !ready || end.distanceToSqr(next) > 32 * 32 ? next : end;
        end = next;
        ready = true;

        var guardian = GuardianReferenceVfx.look(instance.key.effect().getPath());
        if (guardian != null) {
            if (instance.fadeTicks == 0) {
                boolean first = !continuous() && age >= 1 && age <= 6 && !guardianBurst;
                var origin = guardian.shape() == GuardianReferenceVfx.Shape.BOLT ? end : at;
                GuardianReferenceVfx.particles(level, guardian, origin, size(preset), intensity(definition, age),
                        now, instance.seed, first, false);
                guardianBurst |= first;
            }
            return;
        }

        Vec3 orb = at;
        if (kind == SharedVfx.Kind.ORB) {
            orb = orbPosition(at, end, progress);
        }

        boolean freshReceipt = options.contact() != null && lastAge <= 3;
        if (instance.fadeTicks > 0 || !freshPhase && !pendingContact && !freshReceipt) return;
        var eye = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (new net.minecraft.world.phys.AABB(at, end).inflate(size(preset) * 2).distanceToSqr(eye) > 128 * 128) return;
        boolean strike = switch (kind) {
            case BEAM -> contact != null && progress >= .23;
            case LIGHTNING -> contact != null && progress >= .10 && progress < .60;
            case ORB -> contact != null ? continuous() || progress >= .78
                    : end.distanceToSqr(at) > .01 && lastCommit(definition, age, .78);
            case IMPACT, DEBRIS -> age <= 1 || contact != null;
            default -> false;
        };
        if (strike && !contacted && (!skipInitialImpact || pendingContact || freshReceipt)) {
            contacted = true;
            pendingContact = false;
            Vec3 point = contact != null ? contact.point() : kind == SharedVfx.Kind.ORB ? orb : at;
            Vec3 normal = contact != null ? contact.normal() : new Vec3(0, 1, 0);
            impactTick = now;
            impactPoint = point.add(normal.scale(.055));
            SharedVfxArt.impact(level, instance.key, instance.seed, point, normal, contact, profile,
                    options.rgb(), size(preset), kind != SharedVfx.Kind.DEBRIS);
        }

        double power = intensity(definition, age);
        if (kind == SharedVfx.Kind.SMOKE && age % 5 == 0)
            SharedVfxArt.smoke(level, instance.key, instance.seed + age, at, size(preset), profile, false, power);
        if (kind == SharedVfx.Kind.SHOCKWAVE && (options.terrain() || preset.terrain()) && age % 4 == 1 && progress < .8) {
            double angle = Math.TAU * Math.floorMod(instance.seed + age * 5, GROUND_SEGMENTS) / GROUND_SEGMENTS;
            double radius = waveRadius(preset, progress);
            var point = floor(level, at.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
            if (point != null) SharedVfxArt.smoke(level, instance.key, instance.seed + age, point, size(preset) * .25,
                    profile, false, power);
        }
    }

    private boolean lastCommit(VfxDefinition definition, long age, double phase) {
        return progress(definition, age) >= phase && progress(definition, age - 2) < phase;
    }

    static Vec3 orbPosition(Vec3 start, Vec3 end, double progress) {
        double travel = SharedVfx.Easing.SMOOTH.apply((progress - .18) / .60);
        return start.lerp(end, travel).add(0, Math.sin(travel * Math.PI) * Math.min(1.5, start.distanceTo(end) * .12), 0);
    }

    static boolean loaded(ClientLevel level, Vec3 point) {
        return level.hasChunkAt(BlockPos.containing(point));
    }

    static BlockHitResult clip(ClientLevel level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
    }

    private static Vec3 floor(ClientLevel level, Vec3 point) {
        if (!loaded(level, point)) return null;
        var hit = clip(level, point.add(0, 1.25, 0), point.add(0, -2.75, 0));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(0, .04, 0) : null;
    }
}
