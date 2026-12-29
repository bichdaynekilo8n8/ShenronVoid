package com.bich.shenron.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** An occurrence, never a scene snapshot: late joins must not replay the impact. */
public record CelestialImpactPacket(ResourceLocation dimension, UUID owner, BlockPos center,
                                    long castStart, long impactTick) implements CustomPacketPayload {
    public static final double VIEW_RADIUS = 512;
    public static final Type<CelestialImpactPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "celestial_impact"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CelestialImpactPacket> CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeResourceLocation(p.dimension); b.writeUUID(p.owner); b.writeBlockPos(p.center);
                b.writeLong(p.castStart); b.writeLong(p.impactTick);
            },
            b -> new CelestialImpactPacket(b.readResourceLocation(), b.readUUID(), b.readBlockPos(),
                    b.readLong(), b.readLong()));

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("celestial_impact_1").playToClient(TYPE, CODEC, (packet, context) ->
                context.enqueueWork(() -> {
                    if (context.player().level().dimension().location().equals(packet.dimension))
                        NeoForge.EVENT_BUS.post(new Received(packet));
                }));
    }

    /** Keeps the network/server classes independent of Minecraft client classes. */
    public static final class Received extends Event {
        public final CelestialImpactPacket packet;
        private Received(CelestialImpactPacket packet) { this.packet = packet; }
    }
}
