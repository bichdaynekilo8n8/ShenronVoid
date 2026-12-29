package com.bich.shenron.world;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Restore login momentum without the vanilla entity-motion packet's velocity cap. */
public record VerticalLoopResumePacket(int entityId, Vec3 motion) implements CustomPacketPayload {
    private static final Type<VerticalLoopResumePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "vertical_loop_resume"));
    private static final StreamCodec<RegistryFriendlyByteBuf, VerticalLoopResumePacket> CODEC = StreamCodec.of(
            (buffer, packet) -> {
                buffer.writeVarInt(packet.entityId);
                buffer.writeDouble(packet.motion.x);
                buffer.writeDouble(packet.motion.y);
                buffer.writeDouble(packet.motion.z);
            },
            buffer -> new VerticalLoopResumePacket(buffer.readVarInt(),
                    new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble())));

    @Override
    public Type<VerticalLoopResumePacket> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("vertical_loop_1").optional();
        registrar.playToClient(TYPE, CODEC, (packet, context) ->
                context.enqueueWork(() -> {
                    var player = context.player();
                    if (!player.level().isClientSide() || !player.level().dimension().equals(UnknownRealm.KEY)
                            || !VerticalSpaceLoop.finite(packet.motion)) return;
                    var root = player.getRootVehicle();
                    if (root.getId() == packet.entityId) root.setDeltaMovement(packet.motion);
                }));
        VerticalLoopObserverPacket.register(registrar);
    }

    static void send(ServerPlayer player, Entity root, Vec3 motion) {
        if (NetworkRegistry.hasChannel(player.connection, TYPE.id())) {
            PacketDistributor.sendToPlayer(player, new VerticalLoopResumePacket(root.getId(), motion));
        }
    }
}
