package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.VoidOrbPacket;
import com.bich.shenron.combat.VoidOrbPacket.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.LinkedHashMap;
import java.util.UUID;


import static com.bich.shenron.combat.ShenronPhase3HazardRules.VOID_ORB_BLAST;
import static com.bich.shenron.combat.ShenronPhase3HazardRules.voidOrbRadius;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class VoidOrbRenderer {
    private static final int MAX_ORBS = 12, COLLAPSE = 2, BURST_TICKS = 24;
    private static final double TAIL_LENGTH = 7.2;
    private static final LinkedHashMap<UUID, Scene> SCENES = new LinkedHashMap<>();
    private static ClientLevel level;
    private static long clock;

    private record Scene(VoidOrbPacket packet, long received, Vec3 chargeFrom, double priorCharge,
                         double arrival, AABB bounds) {
        boolean impact() { return packet.stage() == Stage.IMPACT; }
    }

    private record Frame(Scene scene, Vec3 position, double radius, double tail, double time,
                         double burst, double opacity, boolean solid, boolean detailed) {}

    private VoidOrbRenderer() {}

    @SubscribeEvent
    public static void receive(VoidOrbPacket.Received event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        VoidOrbPacket packet = event.packet;
        Scene old = SCENES.get(packet.cast());
        if (packet.stage() == Stage.CANCEL) {
            SCENES.remove(packet.cast());
            return;
        }
        if (old != null && (old.impact() || packet.stage().ordinal() < old.packet.stage().ordinal())) return;
        if (old == null && SCENES.size() >= MAX_ORBS) SCENES.pollFirstEntry();
        boolean charge = packet.stage() == Stage.CHARGE;
        Vec3 chargeFrom = packet.to();
        double priorCharge = packet.progress();
        if (charge && old != null) {
            double blend = Math.clamp((clock - old.received) / chargeBlend(old.packet), 0, 1);
            chargeFrom = old.chargeFrom.lerp(old.packet.to(), blend);
            priorCharge = old.priorCharge + (old.packet.progress() - old.priorCharge) * blend;
        }
        double arrival = packet.from().distanceToSqr(packet.to()) > 1e-8 ? 1 : 0;
        AABB bounds = new AABB(packet.from(), packet.to());
        if (charge) bounds = bounds.minmax(new AABB(chargeFrom, chargeFrom)).inflate(2);
        else if (packet.stage() == Stage.IMPACT) bounds = bounds.inflate(VOID_ORB_BLAST + .1);
        else bounds = bounds.expandTowards(packet.heading().scale(-Math.min(TAIL_LENGTH, packet.progress()))).inflate(3);
        SCENES.put(packet.cast(), new Scene(packet, clock, chargeFrom, priorCharge, arrival, bounds));
        if (packet.stage() == Stage.IMPACT) {
            long impact = level.getGameTime() + (long) (arrival + COLLAPSE);
            CombatVfxReceipts.play(level, "shared/energy_impact", packet.cast(), impact, 0, impact,
                    14, packet.to(), null, .8, 0xe5bbff, 1);
        }
        if (charge && packet.progress() == 0 && old == null)
            sound(packet.to(), SoundEvents.RESPAWN_ANCHOR_CHARGE, .8F, .62F);
        if (packet.stage() == Stage.FLIGHT && packet.progress() == 0
                && (old == null || old.packet.stage() == Stage.CHARGE))
            sound(packet.to(), SoundEvents.ENDERMAN_TELEPORT, 1.05F, .62F);
    }

    private static double chargeBlend(VoidOrbPacket packet) {
        return packet.progress() >= .8 ? 1 : 3;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (level == null || mc.isPaused()) return;
        clock++;
        var iterator = SCENES.values().iterator();
        while (iterator.hasNext()) {
            var scene = iterator.next();
            long age = clock - scene.received;
            if (scene.impact()) {
                double onset = scene.arrival + COLLAPSE;
                if (age == onset) {
                    var at = scene.packet.to();
                    sound(at, SoundEvents.WARDEN_SONIC_BOOM, 1.7F, .58F);
                }
                if (age >= onset + BURST_TICKS) iterator.remove();
            } else if (age >= VoidOrbPacket.IDLE_SYNC * 2) iterator.remove();
            else {
                var packet = scene.packet;
                boolean charge = packet.stage() == Stage.CHARGE;
                Vec3 point = charge ? scene.chargeFrom.lerp(packet.to(), Math.clamp(age / chargeBlend(packet), 0, 1))
                        : packet.from().lerp(packet.to(), Math.min(1, age));
                double size = charge ? .28 + .57 * packet.progress() : .84;
                CombatVfxReceipts.sustain(level, CombatVfxReceipts.key("shenron/void_projectile", packet.cast(), 0, 0),
                        new VfxAttachment.World(point), point.add(packet.heading()), size, 0x874fc3, .92, false);
            }
        }
    }

    private static void sound(Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch, false);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        SCENES.clear();
        level = current;
        clock = 0;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!SkillMeshes.frame(event) || level == null || level != Minecraft.getInstance().level) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = clock + partial;
        for (Scene scene : SCENES.values()) {
            if (!event.getFrustum().isVisible(scene.bounds)) continue;
            var packet = scene.packet;
            double age = Math.max(0, now - scene.received), blend = Math.min(1, age);
            Vec3 center = packet.from().lerp(packet.to(), blend);
            double radius = voidOrbRadius(Math.max(0, packet.progress() - packet.from().distanceTo(packet.to()) * (1 - blend)));
            if (!scene.impact()) continue;
            double impactAge = age - scene.arrival;
            if (scene.impact() && impactAge >= COLLAPSE) {
                double progress = Math.clamp((impactAge - COLLAPSE) / BURST_TICKS, 0, 1);
                SkillMeshes.model(SkillMeshes.Asset.COMMAND_WALL, packet.cast(), center.add(0, -VOID_ORB_BLAST, 0),
                        SkillMeshes.FORWARD, VOID_ORB_BLAST, 2 * VOID_ORB_BLAST, VOID_ORB_BLAST,
                        (1 - progress) * .46, impactAge, SkillMeshes.Priority.CUE);
                double reach = VOID_ORB_BLAST * (.12 + .88 * SharedVfx.Easing.EASE_OUT.apply(progress));
                SkillMeshes.ground(SkillMeshes.Asset.ORB_BURST, packet.cast(), center,
                        reach, reach, 1 - progress, impactAge, SkillMeshes.Priority.BODY);
            } else if (radius > .01) {
                radius *= 1 - Math.clamp(impactAge / COLLAPSE, 0, 1);
                SkillMeshes.model(SkillMeshes.Asset.ORB_CORE, packet.cast(), center,
                        packet.heading(), radius, radius, radius, .82, now, SkillMeshes.Priority.CUE);
            }
        }
    }
}
