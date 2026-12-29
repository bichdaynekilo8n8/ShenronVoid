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

/** Charge samples and the authoritative release or cancellation of one cast. */
public record AreaCurseVisualPacket(ResourceLocation dimension, UUID cast, int owner, Vec3 center, float height, int step)
        implements CustomPacketPayload {
    public static final int IMPACT = AreaCurseRules.WINDUP_TICKS;
    public static final int CANCELLED = -1;
    public static final int VIEW_RADIUS = 72;
    private static final Type<AreaCurseVisualPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "area_curse_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, AreaCurseVisualPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeUUID(packet.cast);
                buf.writeVarInt(packet.owner);
                buf.writeVec3(packet.center);
                buf.writeFloat(packet.height);
                buf.writeByte(packet.step);
            },
            buf -> new AreaCurseVisualPacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(),
                    buf.readVec3(), buf.readFloat(), buf.readByte()));

    public static void send(ServerLevel level, ShenronBossEntity boss, UUID cast, Vec3 center, int step) {
        var packet = new AreaCurseVisualPacket(level.dimension().location(), cast, boss.getId(), center, boss.getBbHeight(), step);
        PacketDistributor.sendToPlayersNear(level, null, center.x, center.y, center.z, VIEW_RADIUS + 16, packet);
    }

    @Override public Type<AreaCurseVisualPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("area_curse_visual_2").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final AreaCurseVisualPacket packet;

        private Received(AreaCurseVisualPacket packet) {
            this.packet = packet;
        }
    }
}
