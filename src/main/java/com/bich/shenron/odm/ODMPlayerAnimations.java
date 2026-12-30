package com.bich.shenron.odm;

import com.bich.shenron.odm.network.BladeAnimSyncPayload.Slash;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.zigythebird.playeranim.animation.PlayerAnimResources;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.RawAnimation;
import com.zigythebird.playeranimcore.animation.layered.ModifierLayer;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import com.zigythebird.playeranimcore.easing.EasingType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ODMPlayerAnimations {
    private static final ResourceLocation BODY = OdmItems.id("odm_body");
    private static final ResourceLocation ARMS = OdmItems.id("odm_arms");
    private static final Map<UUID, State> STATES = new HashMap<>();

    private ODMPlayerAnimations() {}

    static void register() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(BODY, 100, player -> new Layer(false));
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(ARMS, 110, player -> new Layer(true));
    }

    private static final class Layer extends ModifierLayer<PlayerAnimationController> {
        private final boolean arms;
        Layer(boolean arms) { this.arms = arms; }

        @Override public PlayerAnimBone get3DTransform(PlayerAnimBone bone) {
            String name = bone.getName();
            boolean arm = name.equals("left_arm") || name.equals("right_arm");
            if (name.equals("head") || (arms ? !arm : arm)) return bone;
            return super.get3DTransform(bone);
        }
    }

    private record Action(String clip, boolean loop, long event, int duration, HumanoidArm arm) {
        static Action loop(String clip) { return new Action(clip, true, 0, 0, null); }
        static Action once(String clip, long tick, int duration) { return new Action(clip, false, tick, duration, null); }
    }

    private static final class State {
        Action body, arms;
        long seen, landed = Long.MIN_VALUE / 2, reload = Long.MIN_VALUE / 2;
        boolean flying, ejected, loadedLeft, loadedRight, highSpeed, rising, wasArmed;
        boolean wasTorpedo;
        long torpedoCoastUntil;
        ODMAdvancedPhysics.Mode maneuver = ODMAdvancedPhysics.Mode.FREE;
        long maneuverStart;
        float firstPersonGuard, previousFirstPersonGuard;
    }

    static void tick(Minecraft game) {
        long now = game.level.getGameTime();
        for (var player : game.level.players()) {
            var hooks = RemoteHookTracker.getHookData(player.getId());
            var slash = ODMAnimationHandler.currentSlash(player);
            var state = STATES.get(player.getUUID());
            boolean local = player == game.player;
            boolean guarding = local ? ODMClient.isGuarding() : ODMAnimationHandler.guarding(player.getUUID());
            boolean active = hooks != null && (hooks.leftActive || hooks.rightActive || hooks.flying || hooks.guarding)
                    || guarding || local && ODMClient.isFlying();
            boolean ejected = BladeItem.shouldEject(player.getMainHandItem()) || BladeItem.shouldEject(player.getOffhandItem());
            boolean armed = player.getMainHandItem().getItem() instanceof BladeItem || player.getOffhandItem().getItem() instanceof BladeItem;
            if (state == null && (active || slash != null || ejected || armed)) {
                state = new State();
                STATES.put(player.getUUID(), state);
            }
            if (state == null) continue;
            state.seen = now;
            boolean left = BladeItem.isLoaded(player.getMainHandItem());
            boolean right = BladeItem.isLoaded(player.getOffhandItem());
            if (ejected && !state.ejected || state.wasArmed && (left && !state.loadedLeft || right && !state.loadedRight)) {
                state.reload = now;
            }
            state.ejected = ejected;
            state.loadedLeft = left;
            state.loadedRight = right;
            state.wasArmed = armed;
            boolean flying = active && !player.onGround() && (local ? ODMClient.isFlying() : hooks != null && hooks.flying);
            if (player.onGround() && state.flying) state.landed = now;
            state.flying = flying;

            Vec3 movement = player.getPosition(1).subtract(player.xo, player.yo, player.zo);
            double speed = movement.length();
            state.highSpeed = speed > (state.highSpeed ? 0.80 : 1.02);
            if (movement.y > 0.075) state.rising = true;
            else if (movement.y < -0.075) state.rising = false;

            state.previousFirstPersonGuard = state.firstPersonGuard;
            state.firstPersonGuard = Math.clamp(state.firstPersonGuard + (guarding ? 1F / 3 : -1F / 5), 0, 1);

            Action move = movement(player, hooks, state, now);
            Action action = slash == null ? null : slash(player, slash, state, now);
            if (action == null && now - state.reload < 15) action = Action.once("reload", state.reload, 15);
            if (action == null && guarding) action = Action.loop("block");
            Action body = action != null ? action : move;
            Action arms = action != null ? action : proceduralGear(player) && hooks != null && (hooks.leftActive || hooks.rightActive)
                    ? null : move;
            if (!java.util.Objects.equals(state.body, body)) {
                blend(player, BODY, state.body, body, state, now, false);
                state.body = body;
            }
            if (!java.util.Objects.equals(state.arms, arms)) {
                blend(player, ARMS, state.arms, arms, state, now, true);
                state.arms = arms;
            }
        }
        STATES.values().removeIf(state -> state.seen != now);
    }

    private static Action movement(AbstractClientPlayer player, RemoteHookTracker.RemoteHookData hooks, State state, long now) {
        boolean latched = hooks != null && (hooks.leftActive && !hooks.leftExtending && !hooks.leftRetracting
                || hooks.rightActive && !hooks.rightExtending && !hooks.rightRetracting);
        if (TorpedoHitbox.isSmall(player)) {
            state.wasTorpedo = true;
            state.torpedoCoastUntil = 0;
            return Action.loop("double_hook_torpedo");
        }
        if (ODMNetworking.advancedProfile()) {
            ODMAdvancedPhysics.Mode mode = player == Minecraft.getInstance().player ? ODMAdvancedPrediction.state().mode()
                    : hooks == null ? ODMAdvancedPhysics.Mode.FREE
                    : ODMAdvancedPhysics.Mode.values()[Math.clamp(hooks.maneuver, 0, ODMAdvancedPhysics.Mode.values().length - 1)];
            if (state.maneuver != mode) {
                state.maneuver = mode;
                state.maneuverStart = now;
            }
            Action posture = switch (mode) {
                case LAUNCH -> Action.once("odm_launch", state.maneuverStart, 9);
                case DIVE -> Action.loop("odm_dive");
                case BRAKE -> Action.loop("odm_brake");
                case WALL_RUN -> Action.loop("odm_wall_run");
                case WALL_KICK -> Action.once("odm_wall_kick", state.maneuverStart, 7);
                case SLIDE -> Action.loop("odm_slide");
                case BURST, PULL_UP, SLINGSHOT, SLINGSHOT_RELEASE -> Action.loop("double_hook_flying_boost");
                case ROLL -> Action.once("odm_roll", state.maneuverStart, 10);
                case STAGGER -> Action.once("odm_stagger", state.maneuverStart, 8);
                default -> null;
            };
            if (posture != null) return posture;
        }
        if (latched || player.onGround()) state.torpedoCoastUntil = 0;
        else if (state.wasTorpedo) state.torpedoCoastUntil = now + 20;
        state.wasTorpedo = false;
        if (now < state.torpedoCoastUntil) return Action.loop("double_hook_torpedo");
        if (hooks != null) {
            if (hooks.perching) return Action.loop("perch");
            if (hooks.leftExtending || hooks.rightExtending) {
                String clip = hooks.leftExtending && hooks.rightExtending ? "double_hook" : hooks.leftExtending ? "left_hook" : "right_hook";
                long start = hooks.leftExtending ? hooks.left.phaseStart() : hooks.right.phaseStart();
                return Action.once(clip, start, 3);
            }
            boolean left = hooks.leftActive && !hooks.leftRetracting;
            boolean right = hooks.rightActive && !hooks.rightRetracting;
            if (left || right) {
                if (hooks.climbing) return Action.loop("right_vertical_orbit");
                if (hooks.orbitDir != 0) {
                    String side = hooks.orbitDir < 0 ? "left" : "right";
                    return Action.loop(left && right ? "double_hook_orbit_" + side : side + (hooks.isBoosting ? "_orbit_boost" : "_orbit"));
                }
                return Action.loop(hooks.isBoosting ? "double_hook_flying_boost" : "double_hook_flying");
            }
        }
        if (state.flying) return Action.loop(state.rising ? "falling_up" : "falling");
        if (now - state.landed < 10) return Action.once("land", state.landed, 10);
        return null;
    }

    private static Action slash(AbstractClientPlayer player, Slash slash, State state, long now) {
        long event = now - ODMAnimationHandler.swingAge(player);
        HumanoidArm arm = slash.dual() ? null : slash.usesMainHand() ? player.getMainArm() : player.getMainArm().getOpposite();
        String clip = slash.dual() ? slash.charged() ? "dual_power_slash" : "dual_cross_slash"
                : slash.charged() ? arm == HumanoidArm.LEFT ? "spin_slash_left" : "spin_slash_right"
                : state.flying && state.rising ? "up_slash" : "down_slash";
        return new Action(clip, false, event, slash.holdingCharge() ? -slash.ticks() : slash.ticks(), arm);
    }

    private static void blend(AbstractClientPlayer player, ResourceLocation id, Action from, Action to,
                              State state, long now, boolean arms) {
        if (!(PlayerAnimationAccess.getPlayerAnimationLayer(player, id) instanceof Layer layer)) return;
        PlayerAnimationController next = null;
        if (to != null) {
            var clip = PlayerAnimResources.getAnimationOptional(OdmItems.id(to.clip())).orElse(null);
            if (clip != null) {
                RawAnimation raw = to.loop() ? RawAnimation.begin().thenLoop(clip) : RawAnimation.begin().thenPlayAndHold(clip);
                float rate = to.duration() != 0 ? clip.length() / Math.abs(to.duration()) : 1;
                int offset = to.loop() ? 0 : Math.round(Math.max(0, now - to.event()) * rate);
                next = new PlayerAnimationController(player, (controller, data, setter) -> setter.setAnimation(raw, offset)) {
                    @Override public float getAnimationSpeed() {
                        if (to.duration() < 0 && player.level().getGameTime() - to.event() >= 3) return 0;
                        if (to.clip().equals("double_hook_torpedo") && state.torpedoCoastUntil != 0) {
                            return Math.clamp((state.torpedoCoastUntil - player.level().getGameTime()) / 20F, 0, 1);
                        }
                        return rate;
                    }

                    @Override public PlayerAnimBone get3DTransformRaw(PlayerAnimBone bone) {
                        if (arms && to.arm() != null && bone.getName().equals(
                                to.arm() == HumanoidArm.LEFT ? "right_arm" : "left_arm")) return bone;
                        return super.get3DTransformRaw(bone);
                    }
                };
                next.setFirstPersonMode(FirstPersonMode.NONE);
            }
        }
        int ticks = fadeTicks(from, to, state.highSpeed, arms);
        layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(ticks, EasingType.EASE_IN_OUT_SINE), next);
    }

    private static int fadeTicks(Action from, Action to, boolean fast, boolean arms) {
        if (attack(to)) return 2;
        if (attack(from)) return 8;
        if (from != null && from.clip().equals("double_hook_torpedo") || to != null && to.clip().equals("double_hook_torpedo")) return 10;
        if (to == null) return 5;
        if (to.clip().endsWith("_hook")) return 2;
        if (to.clip().startsWith("falling")) return 5;
        if (from == null && arms) return 3;
        return fast && to.clip().contains("flying") ? 10 : 5;
    }

    private static boolean attack(Action value) { return value != null && value.clip().contains("slash"); }

    private static boolean proceduralGear(AbstractClientPlayer player) {
        var gear = OdmHarness.getGear(player);
        return gear.is(OdmItems.TRAINING_RIG.get()) || OdmItems.isAPG(gear.getItem());
    }

    public static boolean proceduralAim(AbstractClientPlayer player) {
        return proceduralGear(player) && PlayerAnimationAccess.getPlayerAnimationLayer(player, ARMS) instanceof Layer layer && !layer.isActive();
    }

    public static void firstPersonPose(LocalPlayer player, InteractionHand hand, float partial, PoseStack poses) {
        State state = STATES.get(player.getUUID());
        if (state == null || ODMAnimationHandler.currentSlash(player) != null) return;
        float guard = Mth.lerp(partial, state.previousFirstPersonGuard, state.firstPersonGuard);
        guard = (1 - Mth.cos(guard * Mth.PI)) * 0.5F;
        float reload = Math.clamp((player.level().getGameTime() - state.reload + partial) / 15, 0, 1);
        float reloadArc = Mth.sin(reload * Mth.PI);
        boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        float side = right ? 1 : -1;
        poses.translate(-side * guard * 0.13, guard * 0.11 - reloadArc * 0.20, 0);
        poses.mulPose(Axis.XP.rotationDegrees(-guard * 20 + reloadArc * 20));
        poses.mulPose(Axis.ZP.rotationDegrees(side * (guard * 26 + reloadArc * 8)));
    }

    static int clipCount() { return PlayerAnimResources.getModAnimations("shenronvoid").size(); }
    static void clear() { STATES.clear(); }
}
