package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.InjuryPunchPacket;
import com.bich.shenron.combat.InjuryPunchPacket.Cue;
import com.bich.shenron.combat.ShenronInjuryRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.LinkedHashMap;


/** Samples the animated right hand without writing to GeckoLib's active render batch. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class InjuryPunchRenderer {
    private static final LinkedHashMap<Integer, Cast> CASTS = new LinkedHashMap<>();
    private static final int MAX_CASTS = 12, RESOLVE_TICKS = 14;
    private static ClientLevel level;
    private static long clock;

    private InjuryPunchRenderer() {}

    private static final class Cast {
        InjuryPunchPacket packet;
        long received;

        Cast(InjuryPunchPacket packet) { update(packet); }

        void update(InjuryPunchPacket next) {
            packet = next;
            received = clock;
        }
    }

    @SubscribeEvent
    public static void receive(InjuryPunchPacket.Received event) {
        reset(Minecraft.getInstance().level);
        if (level == null) return;
        var packet = event.packet;
        Cast cast = CASTS.get(packet.owner());
        boolean same = cast != null && cast.packet.cast().equals(packet.cast());
        if (packet.cue() == Cue.CANCEL) {
            if (same && cast.packet.cue() == Cue.CHARGE) CASTS.remove(packet.owner());
            return;
        }
        if (same && (cast.packet.cue() != Cue.CHARGE || packet.elapsed() < cast.packet.elapsed())) return;

        int oldWork = same ? cast.packet.elapsed() : -1;
        if (same) cast.update(packet);
        else {
            if (cast == null && CASTS.size() >= MAX_CASTS) CASTS.pollFirstEntry();
            cast = new Cast(packet);
            CASTS.put(packet.owner(), cast);
        }
        if (packet.cue() == Cue.HIT) {
            var at = packet.contact();
            long now = level.getGameTime();
            CombatVfxReceipts.play(level, "shared/energy_impact", packet.cast(), now, 0, now,
                    13, at, null, 1.5, 0xff76ba, 1.15);
            CombatVfxReceipts.play(level, "shared/pulse_shockwave", packet.cast(), now, 1, now,
                    18, at, null, 2.6, 0xdf8cf1, .7);
            play(at, SoundEvents.PLAYER_ATTACK_STRONG, 1.8F, .65F);
        }
        else if (packet.cue() == Cue.MISS) play(packet.fist(), SoundEvents.PLAYER_ATTACK_NODAMAGE, .92F, .69F);
        else if (packet.elapsed() != oldWork && packet.elapsed() % 20 == 0
                && packet.elapsed() < ShenronInjuryRules.CHARGE_TICKS)
            play(packet.fist(), SoundEvents.WARDEN_HEARTBEAT, 1.15F, .65F + packet.elapsed() * .005F);
    }

    private static void play(Vec3 at, SoundEvent event, float volume, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, event, SoundSource.HOSTILE, volume, pitch, false);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (level == null || mc.isPaused()) return;
        clock++;
        CASTS.values().removeIf(cast -> clock - cast.received >=
                (cast.packet.cue() == Cue.CHARGE ? 20 : RESOLVE_TICKS));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset(null);
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        level = current;
        CASTS.clear();
        clock = 0;
    }

}
