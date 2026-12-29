package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.UnknownRealm;
import com.bich.shenron.world.altar.AltarEncounter;
import com.bich.shenron.world.altar.AltarSigil;
import com.bich.shenron.world.altar.AltarSigilPacket;
import com.bich.shenron.world.altar.CovenantPacket;
import com.bich.shenron.registry.ModSounds;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.IdentityHashMap;
import java.util.Map;

/** Client presentation of the authoritative dormant altar snapshot and tracked hands. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AltarSigilResonance {
    private static final Vec3 CENTER = AltarEncounter.anchor();
    // Sub-block tolerance avoids retargeting for small movements between nearly tied holders.
    private static final double SWITCH_MARGIN = .20;
    private static final Map<ItemStack, Motion> HELD = new IdentityHashMap<>();
    private static final Map<Player, Hands> PLAYERS = new IdentityHashMap<>();
    private static ClientLevel level;
    private static long tick;
    private static Motion focus;
    private static double previousStrength, strength, previousFlow, flow, previousPulse, flash;
    private static SimpleSoundInstance sound;
    private static long nextChime;

    private AltarSigilResonance() {}

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(Minecraft.getInstance());
        level = null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        ClientLevel current = mc.gameMode == null || mc.getConnection() == null ? null : mc.level;
        if (level != current) {
            clear(mc);
            level = current;
        }
        if (!available(level) || mc.player == null) {
            clear(mc);
            return;
        }
        if (mc.isPaused()) return;

        tick++;
        Motion nearest = null;
        Motion local = null;
        var sigil = ModItems.SHATTERED_VOID_SIGIL.get();
        for (Player player : level.players()) {
            if (!eligible(player)) continue;
            ItemStack mainStack = player.getMainHandItem();
            ItemStack offStack = player.getOffhandItem();
            boolean hasMain = mainStack.is(sigil);
            boolean hasOff = offStack.is(sigil);
            if (!hasMain && !hasOff) continue;
            double distance = player.position().distanceTo(CENTER);
            if (distance > AltarSigil.VIEW_DISTANCE) continue;
            double target = AltarSigil.resonanceIntensity(distance);
            Hands hands = PLAYERS.computeIfAbsent(player, ignored -> new Hands());
            // A hand swap can arrive as a new ItemStack. Transfer only an unambiguous sole core.
            Motion fromOff = hands.main == null && !hasOff ? hands.off : null;
            Motion fromMain = hands.off == null && !hasMain ? hands.main : null;
            hands.main = hasMain ? update(player, InteractionHand.MAIN_HAND, mainStack, fromOff, distance, target) : null;
            hands.off = hasOff ? update(player, InteractionHand.OFF_HAND, offStack, fromMain, distance, target) : null;
            hands.seen = tick;
            Motion candidate = hasMain ? hands.main : hands.off;
            if (player == mc.player) local = candidate;
            if (target > 0 && (nearest == null || distance < nearest.distance
                    || distance == nearest.distance && player.getUUID().compareTo(nearest.owner.getUUID()) < 0)) {
                nearest = candidate;
            }
        }
        HELD.values().removeIf(motion -> motion.seen != tick);
        PLAYERS.values().removeIf(hands -> hands.seen != tick);
        if (nearest == null || focus == null || focus.seen != tick || focus.distance >= AltarSigil.RESONANCE_DISTANCE
                || focus.distance > nearest.distance + SWITCH_MARGIN) {
            focus = nearest;
        }
        previousStrength = strength;
        strength = approach(strength, focus == null ? 0 : focus.strength);
        previousFlow = flow;
        flow += 1 + strength * 2;
        previousPulse = flash;
        if (focus != null) flash = pulse(focus.time);
        audio(mc, local);
    }

    private static Motion update(Player owner, InteractionHand hand, ItemStack stack, Motion swap,
                                 double distance, double target) {
        Motion motion = HELD.get(stack);
        if (motion == null || motion.owner != owner) {
            if (swap != null && ItemStack.isSameItemSameComponents(swap.stack, stack)) {
                HELD.remove(swap.stack);
                motion = swap;
            } else {
                motion = new Motion(owner, hand, level.getGameTime());
            }
            HELD.put(stack, motion);
        }
        motion.stack = stack;
        motion.hand = hand;
        motion.seen = tick;
        motion.distance = distance;
        motion.previousStrength = motion.strength;
        motion.strength = approach(motion.strength, target);
        motion.previousTime = motion.time;
        motion.time += 1 + motion.previousStrength + motion.strength;
        return motion;
    }

    public static Motion held(ItemStack stack, ItemDisplayContext context) {
        // The inventory mannequin uses third-person item transforms with an orthographic projection.
        if (RenderSystem.getProjectionMatrix().m23() == 0) return null;
        if (!available(level) || level != Minecraft.getInstance().level) return null;
        Motion motion = HELD.get(stack);
        return motion != null && eligible(motion.owner) && motion.owner.getItemInHand(motion.hand) == stack
                && motion.matches(context) ? motion : null;
    }

    public static boolean available(ClientLevel current) {
        if (current == null || !current.dimension().equals(UnknownRealm.KEY)) return false;
        var scene = AltarSigilPacket.scene(current);
        return scene.available() && scene.stage() == AltarSigilPacket.Stage.DORMANT && CovenantPacket.scene(current) == null;
    }

    public static double strength(float partial) { return Mth.lerp(partial, previousStrength, strength); }
    public static double flow(float partial) { return Mth.lerp(partial, previousFlow, flow); }
    public static double flash(float partial) { return Mth.lerp(partial, previousPulse, flash); }
    public static double pulse(double time) { return .5 + .5 * Math.sin(time * .19); }

    private static boolean eligible(Player owner) { return owner.isAlive() && !owner.isSpectator(); }

    private static double approach(double current, double target) {
        return Math.abs(target - current) < .001 ? target : Mth.lerp(target > current ? .34 : .27, current, target);
    }

    private static void audio(Minecraft mc, Motion local) {
        if (local == null || local.distance >= AltarSigil.RESONANCE_DISTANCE) {
            if (sound != null) {
                stopAudio(mc);
                nextChime = Math.max(nextChime, tick + 12);
            }
            return;
        }
        if (tick < nextChime || sound != null && mc.getSoundManager().isActive(sound)) return;
        boolean onset = sound == null;
        double energy = local.strength;
        sound = new SimpleSoundInstance(ModSounds.SOVEREIGN_HEARTBEAT.get().getLocation(), SoundSource.BLOCKS,
                (float) (onset ? .15 + energy * .17 : .05 + energy * .27), (float) (.84 + energy * .46),
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        mc.getSoundManager().play(sound);
        nextChime = tick + Math.round(62 - 40 * energy);
    }

    private static void stopAudio(Minecraft mc) {
        if (sound != null) mc.getSoundManager().stop(sound);
        sound = null;
    }

    private static void clear(Minecraft mc) {
        HELD.clear();
        PLAYERS.clear();
        focus = null;
        previousStrength = strength = previousFlow = flow = previousPulse = flash = 0;
        stopAudio(mc);
        nextChime = 0;
    }

    private static final class Hands {
        Motion main, off;
        long seen;
    }

    public static final class Motion {
        private final Player owner;
        private ItemStack stack;
        private InteractionHand hand;
        private long seen;
        private double distance, previousStrength, strength, previousTime, time;

        private Motion(Player owner, InteractionHand hand, double time) {
            this.owner = owner;
            this.hand = hand;
            this.previousTime = this.time = time;
        }

        public double strength(float partial) { return Mth.lerp(partial, previousStrength, strength); }
        public double time(float partial) { return Mth.lerp(partial, previousTime, time); }

        private HumanoidArm arm() {
            return hand == InteractionHand.MAIN_HAND ? owner.getMainArm() : owner.getMainArm().getOpposite();
        }

        private boolean matches(ItemDisplayContext context) {
            boolean right = arm() == HumanoidArm.RIGHT;
            return switch (context) {
                case FIRST_PERSON_RIGHT_HAND -> right && owner == Minecraft.getInstance().player;
                case FIRST_PERSON_LEFT_HAND -> !right && owner == Minecraft.getInstance().player;
                case THIRD_PERSON_RIGHT_HAND -> right;
                case THIRD_PERSON_LEFT_HAND -> !right;
                default -> false;
            };
        }
    }
}

