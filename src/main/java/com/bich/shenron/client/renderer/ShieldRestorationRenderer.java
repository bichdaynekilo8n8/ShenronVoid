package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.ShieldRestorationVisualPacket;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import static com.bich.shenron.combat.ShieldRestorationVisualPacket.Stage;

import java.util.LinkedHashMap;
import java.util.UUID;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShieldRestorationRenderer {
    private static final int MAX_CASTS = 32;
    private static final LinkedHashMap<UUID, Effect> EFFECTS = new LinkedHashMap<>();
    private static ClientLevel level;

    private record Effect(ShieldRestorationVisualPacket packet, long received) {
        void clearCharge() {
            if (level != null && packet.stage() == Stage.ASSEMBLE)
                CombatVfxReceipts.stop(level, shieldKey(packet));
        }

        int lifetime() {
            return packet.stage() == Stage.ASSEMBLE ? 360 : 12;
        }
    }

    private ShieldRestorationRenderer() {}

    @SubscribeEvent
    public static void receive(ShieldRestorationVisualPacket.Received event) {
        reset();
        if (level == null) return;
        var packet = event.packet;
        if (packet.cast().duration() <= 0 || packet.scale() <= 0 || packet.height() <= 0) return;
        Effect old = EFFECTS.get(packet.actor());
        boolean sameCast = old != null && old.packet.cast().id().equals(packet.cast().id());
        if (packet.stage() == Stage.CANCEL && !sameCast) return;
        var viewer = Minecraft.getInstance().player;
        if (!sameCast && packet.stage() == Stage.COMPLETE
                && (viewer == null || viewer.distanceToSqr(packet.feet()) > 88 * 88)) return;
        if (sameCast && (old.packet.stage() != Stage.ASSEMBLE || old.packet.step() > packet.step()
                || old.packet.step() == packet.step() && packet.stage() == Stage.ASSEMBLE)) return;
        if (!sameCast && old != null && old.packet.tick() > packet.tick()) return;
        if (old == null && EFFECTS.size() >= MAX_CASTS) EFFECTS.pollFirstEntry().getValue().clearCharge();

        if (old != null && (!sameCast || packet.stage() != Stage.ASSEMBLE)) old.clearCharge();

        var at = packet.feet();
        if (packet.stage() == Stage.COMPLETE) {
            CombatVfxReceipts.play(level, "shared/healing_bloom", packet.actor(), packet.tick(), 0,
                    packet.tick(), 22, at, null, packet.scale() * 1.65, 0xa7e9ff, .98);
        }
        EFFECTS.put(packet.actor(), new Effect(packet, level.getGameTime()));
    }

    private static void reset() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            EFFECTS.values().forEach(Effect::clearCharge);
            EFFECTS.clear();
            level = current;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        reset();
        if (level == null) return;
        long now = level.getGameTime();
        EFFECTS.values().removeIf(effect -> {
            long age = now - effect.received();
            var packet = effect.packet();
            var boss = actor(packet);
            if (age < effect.lifetime() && (packet.stage() != Stage.ASSEMBLE || age <= 12 || boss != null)) {
                if (packet.stage() == Stage.ASSEMBLE && boss != null) {
                    double progress = Math.clamp((packet.step() + age) / (double) packet.cast().duration(), 0, 1);
                    var origin = new VfxAttachment.Actor(boss, new net.minecraft.world.phys.Vec3(0, boss.getBbHeight() * .52, 0));
                    var shield = shieldKey(packet);
                    CombatVfxReceipts.sustain(level, shield, origin, null,
                            packet.scale() * (1.1 + .58 * progress), 0xa2dcff, .35 + .58 * progress, false);
                }
                return false;
            }
            effect.clearCharge();
            return true;
        });
    }

    private static VfxDirector.Key shieldKey(ShieldRestorationVisualPacket packet) {
        return CombatVfxReceipts.key("shared/energy_shield", packet.actor(), packet.cast().id().getLeastSignificantBits(), 0);
    }

    private static ShenronBossEntity actor(ShieldRestorationVisualPacket packet) {
        return level.getEntity(packet.entityId()) instanceof ShenronBossEntity boss
                && boss.getUUID().equals(packet.actor()) && boss.isPhase5() && boss.isAlive() && !boss.isRemoved() ? boss : null;
    }

}
