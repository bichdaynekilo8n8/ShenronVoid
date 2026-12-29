package com.bich.shenron.combat;

import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.LindverWeaponDefinition;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Model-space attachment definitions shared by collision and presentation. Units are rig pixels. */
public final class CastingSockets {
    public enum Socket {
        PALM_L, PALM_R, DUAL_PALM, FIST, FINGER, WEAPON_GRIP, WEAPON_TIP, WEAPON_EDGE,
        MOUTH, CHEST, BODY, GROUND, SKY, TARGET, FIST_L, FIST_R, FINGER_L, FINGER_R, DUAL_CAST
    }

    public enum ShenronCast {
        NONE(0, null, null), BASIC(1, "basic_attack", Socket.FIST_R), BULLET(2, "void_pulse", Socket.PALM_R),
        SLASH(3, "abyss_strike", Socket.PALM_R), BARRAGE(4, "air_slash_barrage", Socket.DUAL_PALM),
        ARROW(5, "giant_arrow", Socket.PALM_L), BEAM(6, "phase3_beam", Socket.DUAL_PALM),
        ORB(7, "void_orb", Socket.DUAL_CAST), PUNCH(8, "injury_punch", Socket.FIST),
        GRAB(9, "throat_grab", Socket.PALM_R), ANNIHILATION(10, "absolute_annihilation", Socket.PALM_R),
        RADIAL(11, "radial_slash", Socket.BODY), HEAL(12, InheritedHealVisual.CLIP, Socket.CHEST),
        METEOR(13, "meteor_shower", Socket.SKY),
        NOVA(14, "abyss_nova", Socket.BODY), ULTIMATE(15, "void_annihilation", Socket.BODY),
        COUNTER(16, "counter_burst", Socket.BODY);

        public final String trigger;
        public final Socket socket;
        private static final int ID_MASK = 127, RAGE_BIT = 128, TICK_SHIFT = 16;
        private static final ShenronCast[] BY_ID = new ShenronCast[ID_MASK + 1];
        private final int id;

        static {
            for (var cast : values()) {
                if (cast.id < 0 || cast.id > ID_MASK || BY_ID[cast.id] != null)
                    throw new IllegalStateException("Invalid Shenron cast ID: " + cast);
                BY_ID[cast.id] = cast;
            }
        }

        ShenronCast(int id, String trigger, Socket socket) {
            this.id = id;
            this.trigger = trigger;
            this.socket = socket;
        }

        public static ShenronCast fromTrigger(String trigger) {
            for (var cast : BY_ID)
                if (cast != null && cast.trigger != null && cast.trigger.equals(trigger)) return cast;
            return NONE;
        }

        public static ShenronCast fromClock(long clock) {
            var cast = BY_ID[(int) (clock & ID_MASK)];
            return cast == null ? NONE : cast;
        }

        public long clock(long tick, float rate, int sequence) {
            return this == NONE ? 0 : tick << TICK_SHIFT | (long) (sequence & 255) << 8
                    | (rate >= 3 ? RAGE_BIT : 0) | id;
        }

        public static long startedAt(long clock) { return clock >>> TICK_SHIFT; }

        public static int playback(long clock) { return (clock & RAGE_BIT) == 0 ? 1 : 3; }

        String rigClip() {
            return switch (this) {
                case NONE, HEAL, METEOR, NOVA, ULTIMATE, COUNTER -> null;
                case BASIC -> "attack";
                default -> trigger;
            };
        }
    }

    public record Attachment(String bone, Vec3 offset) {}
    public record Frame(Vec3 point, Vec3 axis) {}

    public static final float SHENRON_SCALE = 1.2F;
    public static final float MODEL_LIFT = .01F;

    public static final int BULLET_RELEASE = 14, ARROW_RELEASE = 160, ORB_RELEASE = 79;
    private static final int[] BARRAGE_SWINGS = {8, 18, 27, 36};

    static double distanceToBarrageRelease(double tick) {
        double nearest = Double.POSITIVE_INFINITY;
        for (int swing : BARRAGE_SWINGS) nearest = Math.min(nearest, Math.abs(tick - swing));
        return nearest;
    }

    public static int barrageRelease(int blade) { return BARRAGE_SWINGS[barrageSwing(blade)]; }

    public static Socket barrageHand(int blade) {
        return (barrageSwing(blade) & 1) == 0 ? Socket.PALM_R : Socket.PALM_L;
    }

    private static int barrageSwing(int blade) {
        if (blade < 0 || blade >= 18) throw new IndexOutOfBoundsException(blade);
        return blade / 9 * 2 + (blade % 9 < 5 ? 0 : 1);
    }

    private CastingSockets() {}

    /** Offsets describe a point on the mesh relative to the named bone's pivot. */
    public static Attachment attachment(boolean lindver, Socket socket) {
        if (lindver) return switch (socket) {
            case PALM_L -> at("LeftHandLocator", 0, 0, 0);
            case PALM_R -> at("RightHandLocator", 0, 0, 0);
            case FIST -> at("RightHandLocator", 0, -.25, 0);
            case FINGER -> at("ysmGlowLeftClaw_Mid_2", .8, -3.36, 0);
            case WEAPON_GRIP -> at("BladeLocator", 0, 0, 0);
            case WEAPON_TIP -> at(LindverWeaponDefinition.ROOT_BONE, 0, LindverWeaponDefinition.NATIVE_TIP * 16, 0);
            case WEAPON_EDGE -> at(LindverWeaponDefinition.GRIP_BONE, 0,
                    LindverWeaponDefinition.NATIVE_TIP * 16 * LindverWeaponDefinition.HELD_SCALE * .78, 0);
            case MOUTH -> at("Head", 0, 1.12, -3.475);
            case CHEST -> at("UpperBody", 0, 0, -2.15);
            case BODY -> at("AllBody", 0, 0, 0);
            default -> throw new IllegalArgumentException("Socket requires a spatial context: " + socket);
        };
        return CastingRig.Shenron.RIG.attachment(socket);
    }

    static boolean shenronOnly(Socket socket) {
        return socket == Socket.FIST_L || socket == Socket.FIST_R || socket == Socket.FINGER_L || socket == Socket.FINGER_R;
    }

    public static int form(ShenronBossEntity entity) {
        return entity.isPhase5() ? 5 : entity.isPhase2() || entity.isPhase4() ? 2 : 1;
    }

    public static Attachment shenronAttachment(ShenronBossEntity entity, Socket socket) {
        return CastingRig.Shenron.forForm(form(entity)).attachment(socket);
    }

    @FunctionalInterface
    public interface PoseConsumer {
        void accept(String bone, Vec3 position, Vec3 rotation, Vec3 scale);
    }

    public static void applyShenronPose(ShenronBossEntity entity, float partial, PoseConsumer consumer) {
        if (!entity.isAlive() || entity.isCombatSuppressed()) return;
        String clip = clip(entity);
        if (clip != null) CastingRig.Shenron.forForm(form(entity)).pose(clip, age(entity, partial), consumer);
    }

    private static String clip(ShenronBossEntity entity) {
        if (entity.isAnnihilationCharging()) return "absolute_annihilation";
        if (entity.throatGrabAge(0) >= 0) return "throat_grab";
        return entity.socketCast().rigClip();
    }

    private static double age(ShenronBossEntity entity, float partial) {
        float fraction = entity.temporalRenderPartial(partial);
        if (entity.isAnnihilationCharging()) return entity.getAnnihilationChargeTicks() + fraction * entity.getCombatPlaybackRate();
        if (entity.throatGrabAge(0) >= 0) return entity.throatGrabAge(fraction);
        return entity.socketCastAge(partial);
    }

    private static final java.util.WeakHashMap<ShenronBossEntity, RenderSample> RENDER_SAMPLES = new java.util.WeakHashMap<>();

    private static final class RenderSample {
        final Frame[] sockets = new Frame[Socket.values().length];
        String clip;
        long cast;
        double age;
        Vec3 base;
        int form;
        float yaw, scale;
    }

    public static Frame interpolated(ShenronBossEntity entity, Socket socket, float partial) {
        return renderFrame(entity, socket, partial, com.bich.shenron.temporal.TemporalDominion.partial(entity, partial));
    }

    // Stage renderers pass the frame fraction. Entity renderers already receive the adjusted pose fraction.
    public static Frame renderFrame(ShenronBossEntity entity, Socket socket, float positionPartial, float posePartial) {
        String clip = clip(entity);
        int form = form(entity);
        if (!entity.isAlive() || entity.isCombatSuppressed() || clip == null
                || !CastingRig.Shenron.forForm(form).canSample(clip, socket)) {
            if (entity.level().isClientSide) RENDER_SAMPLES.remove(entity);
            return null;
        }
        float yaw = "throat_grab".equals(clip)
                ? net.minecraft.util.Mth.rotLerp(posePartial, entity.yRotO, entity.getYRot())
                : net.minecraft.util.Mth.rotLerp(posePartial, entity.yBodyRotO, entity.yBodyRot);
        Vec3 base = entity.getPosition(positionPartial);
        double at = age(entity, posePartial);
        float scale = entity.getScale();
        if (!entity.level().isClientSide) return shenron(form, base, yaw, scale, clip, at, socket);
        var samples = RENDER_SAMPLES.computeIfAbsent(entity, ignored -> new RenderSample());
        long cast = entity.socketCastId();
        if (samples.cast != cast || !clip.equals(samples.clip) || at != samples.age
                || !base.equals(samples.base) || form != samples.form || yaw != samples.yaw || scale != samples.scale) {
            java.util.Arrays.fill(samples.sockets, null);
            samples.cast = cast;
            samples.clip = clip;
            samples.age = at;
            samples.base = base;
            samples.form = form;
            samples.yaw = yaw;
            samples.scale = scale;
        }
        int index = socket.ordinal();
        Frame cached = samples.sockets[index];
        if (cached == null) samples.sockets[index] = cached = shenron(form, base, yaw, scale, clip, at, socket);
        return cached;
    }

    private static Attachment at(String bone, double x, double y, double z) {
        return new Attachment(bone, new Vec3(x, y, z));
    }

    public static Frame shenron(ShenronBossEntity entity, String clip, double tick, Socket socket) {
        return shenron(form(entity), entity.position(), entity.yBodyRot, entity.getScale(), clip, tick, socket);
    }

    public static Frame shenron(Vec3 base, float yaw, float scale, String clip, double tick, Socket socket) {
        return shenron(1, base, yaw, scale, clip, tick, socket);
    }

    public static Frame shenron(int form, Vec3 base, float yaw, float scale, String clip, double tick, Socket socket) {
        var rig = CastingRig.Shenron.forForm(form);
        Frame model;
        if (socket == Socket.DUAL_CAST || socket == Socket.DUAL_PALM) {
            var left = rig.sample(clip, tick, Socket.PALM_L, 0, 0, 0);
            var right = rig.sample(clip, tick, Socket.PALM_R, 0, 0, 0);
            var chest = rig.sample(clip, tick, Socket.CHEST, 0, 0, 0);
            double progress = Math.clamp(tick / ORB_RELEASE, 0, 1);
            double radius = "void_orb".equals(clip) ? .12 + (ShenronPhase3HazardRules.voidOrbRadius(0) - .12)
                    * progress * progress * (3 - 2 * progress) / (SHENRON_SCALE * scale) : .25;
            model = dual(left, right, chest.point, radius);
        } else model = rig.sample(clip, tick, socket, 0, 0, 0);
        return world(model, base, yaw, SHENRON_SCALE * scale);
    }

    public static Frame dual(Frame left, Frame right, Vec3 chest, double radius) {
        Vec3 center = left.point.lerp(right.point, .5);
        Vec3 separation = right.point.subtract(left.point);
        Vec3 across = separation.normalize();
        Vec3 outward = center.subtract(chest);
        Vec3 axis = left.axis.add(right.axis).add(outward.normalize().scale(2));
        axis = axis.subtract(across.scale(axis.dot(across))).normalize();
        if (axis.lengthSqr() < .001 || axis.dot(outward) <= 0) axis = outward.normalize();
        if (axis.lengthSqr() < .001) axis = new Vec3(0, 0, -1);
        double halfSpan = separation.length() * .5;
        double inset = Math.min(radius * .45, Math.sqrt(Math.max(0, radius * radius - halfSpan * halfSpan)));
        return new Frame(center.add(axis.scale(inset)), axis);
    }

    public static Frame lindver(LindverEntity entity, String clip, double tick, Socket socket) {
        return lindver(entity, clip, tick, socket, entity.yBodyRot, 0, 0, 0);
    }

    public static Frame lindver(LindverEntity entity, String clip, double tick, Socket socket,
                                float yaw, float pitch, float roll, float recoil) {
        return world(CastingRig.Lindver.RIG.sample(clip, tick, socket, pitch, roll, recoil),
                entity.position(), yaw, entity.getScale());
    }

    public static Frame lindverClaw(LindverEntity entity, String clip, double tick, float yaw) {
        Frame point = CastingRig.Lindver.RIG.sample(clip, tick, Socket.FINGER, 0, 0, 0, 1.8);
        return world(point, entity.position(), yaw, entity.getScale());
    }

    public static double lindverHeldTipLength() {
        return LindverWeaponDefinition.NATIVE_TIP * LindverWeaponDefinition.HELD_SCALE;
    }

    /** Keep the point on the line in front of Lindver while the animated wrist moves. */
    public static Vec3 impaleHoldAxis(Vec3 modelGrip) {
        return new Vec3(-modelGrip.x, -.32, -lindverHeldTipLength()).normalize();
    }

    public static Frame impaleHoldTip(LindverEntity entity, double tick, float yaw) {
        Frame grip = CastingRig.Lindver.RIG.sample("impale_hold", tick % 20, Socket.WEAPON_GRIP, 0, 0, 0);
        Vec3 axis = impaleHoldAxis(grip.point());
        return world(new Frame(grip.point().add(axis.scale(lindverHeldTipLength())), axis),
                entity.position(), yaw, entity.getScale());
    }

    public static Frame lindverModel(String clip, double tick, Socket socket) {
        return CastingRig.Lindver.RIG.sample(clip, tick, socket, 0, 0, 0);
    }

    public static Vec3 sword(Socket socket, Vec3 base, Vec3 facing, double scale, ShenronSwordPose.Frame frame) {
        var point = switch (socket) {
            case WEAPON_GRIP -> frame.grip();
            case WEAPON_TIP -> frame.tip();
            case WEAPON_EDGE -> frame.contactTip();
            default -> throw new IllegalArgumentException("Socket requires an actor or spatial context: " + socket);
        };
        return ShenronSwordCastSupport.worldPoint(base, facing, scale, point);
    }

    public static Vec3 scythe(Socket socket, ScythePose.Frame frame) {
        return switch (socket) {
            case WEAPON_GRIP -> frame.pivot();
            case WEAPON_TIP -> frame.world(ScythePose.TIP);
            case WEAPON_EDGE -> frame.world(ScythePose.INNER_EDGE);
            default -> throw new IllegalArgumentException("Socket requires an actor or spatial context: " + socket);
        };
    }

    public static Frame spatial(Socket socket, Vec3 ground, Vec3 sky, LivingEntity target) {
        Vec3 point = switch (socket) {
            case GROUND -> ground;
            case SKY -> sky;
            case TARGET -> target.getBoundingBox().getCenter();
            default -> throw new IllegalArgumentException("Socket requires a rig: " + socket);
        };
        return new Frame(point, new Vec3(0, 1, 0));
    }

    private static Frame world(Frame frame, Vec3 base, float yaw, float scale) {
        float radians = (float) Math.toRadians(180 - yaw);
        return new Frame(base.add(frame.point().add(0, MODEL_LIFT, 0).scale(scale).yRot(radians)),
                frame.axis().yRot(radians));
    }

    public static Vec3 axis(Socket socket) {
        return switch (socket) {
            case WEAPON_GRIP, WEAPON_TIP, WEAPON_EDGE -> new Vec3(0, 1, 0);
            default -> new Vec3(0, 0, -1);
        };
    }
}
