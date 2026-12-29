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

import javax.annotation.Nullable;
import java.util.UUID;

/** One server-authored swing, with an optional damage-confirmed contact. */
public record VoidStrikePacket(ResourceLocation dimension, UUID caster, long cast, long tick, Vec3 origin, float yaw, float size,
                               @Nullable Vec3 contact) implements CustomPacketPayload {
    public static final Type<VoidStrikePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "void_strike"));
    private static final StreamCodec<RegistryFriendlyByteBuf, VoidStrikePacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeUUID(packet.caster);
                buf.writeVarLong(packet.cast);
                buf.writeVarLong(packet.tick);
                buf.writeVec3(packet.origin);
                buf.writeFloat(packet.yaw);
                buf.writeFloat(packet.size);
                buf.writeBoolean(packet.contact != null);
                if (packet.contact != null) buf.writeVec3(packet.contact);
            },
            buf -> new VoidStrikePacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarLong(), buf.readVarLong(),
                    buf.readVec3(), buf.readFloat(),
                    buf.readFloat(), buf.readBoolean() ? buf.readVec3() : null));

    public static void send(ShenronBossEntity boss, Vec3 origin, float yaw, @Nullable Vec3 contact) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        float size = boss.isPhase1() ? 1.0F : boss.isPhase2() ? 1.12F : 1.20F;
        PacketDistributor.sendToPlayersNear(level, null, origin.x, origin.y, origin.z, 56,
                new VoidStrikePacket(level.dimension().location(), boss.getUUID(), boss.socketCastId(), level.getGameTime(),
                        origin, yaw, size, contact));
    }

    @Override public Type<VoidStrikePacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("void_strike_2").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final VoidStrikePacket packet;

        private Received(VoidStrikePacket packet) {
            this.packet = packet;
        }
    }
}
