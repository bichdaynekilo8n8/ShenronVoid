package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** A committed cinematic beat. Continuous presentation follows the synchronized boss pose. */
public record ShenronLifecycleVfxPacket(ResourceLocation dimension, UUID boss, Beat beat, long tick,
                                        Vec3 origin, int wave) implements CustomPacketPayload {
    public enum Beat { ABYSS_SEED, ABYSS_RELEASE, SILVER_ROAR, SILVER_SHOCK, DEATH_LANDING, REWARD }
    public static final int DURATION = 24;
    private static final int MAX_CLOCK_LEAD = 4;

    private static final Type<ShenronLifecycleVfxPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lifecycle_vfx"));
    private static final StreamCodec<RegistryFriendlyByteBuf, ShenronLifecycleVfxPacket> CODEC = StreamCodec.of(
            (buffer, packet) -> {
                buffer.writeResourceLocation(packet.dimension);
                buffer.writeUUID(packet.boss);
                buffer.writeEnum(packet.beat);
                buffer.writeVarLong(packet.tick);
                buffer.writeVec3(packet.origin);
                buffer.writeVarInt(packet.wave);
            },
            buffer -> new ShenronLifecycleVfxPacket(buffer.readResourceLocation(), buffer.readUUID(),
                    buffer.readEnum(Beat.class), buffer.readVarLong(), buffer.readVec3(), buffer.readVarInt()));

    @Override public Type<ShenronLifecycleVfxPacket> type() { return TYPE; }

    public static void send(ServerLevel level, ShenronBossEntity boss, Beat beat) {
        send(level, boss, beat, boss.position(), 0);
    }

    public static void send(ServerLevel level, ShenronBossEntity boss, Beat beat, Vec3 origin, int wave) {
        if (boss.level() != level || boss.isRemoved()) return;
        var packet = new ShenronLifecycleVfxPacket(level.dimension().location(), boss.getUUID(), beat,
                level.getGameTime(), origin, wave);
        PacketDistributor.sendToPlayersNear(level, null, origin.x, origin.y, origin.z, 72, packet);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lifecycle_vfx_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public record Key(UUID boss, Beat beat, long tick, int wave) {}
    public Key key() { return new Key(boss, beat, tick, wave); }

    public boolean liveAt(long now) {
        long age = now - tick;
        return age >= -MAX_CLOCK_LEAD && age < DURATION;
    }

    public static final class Received extends Event {
        public final ShenronLifecycleVfxPacket packet;
        private Received(ShenronLifecycleVfxPacket packet) { this.packet = packet; }
    }
}
