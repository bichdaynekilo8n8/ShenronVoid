package com.bich.shenron.world;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Move an observer's interpolation history across the seam before vanilla updates the tracked position. */
record VerticalLoopObserverPacket(int entityId, double targetY) implements CustomPacketPayload {
    private static final Type<VerticalLoopObserverPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "vertical_loop_observer"));
    private static final StreamCodec<RegistryFriendlyByteBuf, VerticalLoopObserverPacket> CODEC = StreamCodec.of(
            (buffer, packet) -> {
                buffer.writeVarInt(packet.entityId);
                buffer.writeDouble(packet.targetY);
            },
            buffer -> new VerticalLoopObserverPacket(buffer.readVarInt(), buffer.readDouble()));

    @Override
    public Type<VerticalLoopObserverPacket> type() {
        return TYPE;
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(TYPE, CODEC, (packet, context) -> context.enqueueWork(() -> {
            var player = context.player();
            var level = player.level();
            if (!level.isClientSide() || !level.dimension().equals(UnknownRealm.KEY)) return;
            var entity = level.getEntity(packet.entityId);
            if (entity == null || entity == player || entity.isControlledByLocalInstance()) return;
            double delta = packet.targetY - entity.getY();
            if (!Double.isFinite(delta) || Math.abs(delta) <= VerticalSpaceLoop.SPAN / 2) return;
            double shift = Math.rint(delta / VerticalSpaceLoop.SPAN) * VerticalSpaceLoop.SPAN;
            if (Math.abs(delta - shift) > 16) shift = delta;
            entity.setPos(entity.getX(), entity.getY() + shift, entity.getZ());
            entity.yOld += shift;
            entity.yo += shift;
            entity.lerpTo(entity.getX(), packet.targetY, entity.getZ(), entity.getYRot(), entity.getXRot(), 3);
        }));
    }

    static void send(ServerLevel level, Entity entity, double offset) {
        if (Math.abs(offset) < VerticalSpaceLoop.SPAN / 2) return;
        var packet = new VerticalLoopObserverPacket(entity.getId(), entity.getY());
        for (var player : level.getChunkSource().chunkMap.getPlayers(entity.chunkPosition(), false)) {
            if (player != entity && player.getRootVehicle() != entity.getRootVehicle()
                    && NetworkRegistry.hasChannel(player.connection, TYPE.id())) {
                PacketDistributor.sendToPlayer(player, packet);
            }
        }
    }
}
