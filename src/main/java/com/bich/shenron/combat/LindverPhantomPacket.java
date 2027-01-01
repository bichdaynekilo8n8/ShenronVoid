package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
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

/** The terminal visual survives the combat entity's immediate server removal. */
public record LindverPhantomPacket(ResourceLocation dimension, UUID phantom, long tick, Vec3 feet, float height)
        implements CustomPacketPayload {
    public static final int VIEW_RADIUS = 64;
    private static final Type<LindverPhantomPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_phantom_end"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverPhantomPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeUUID(packet.phantom);
                buf.writeVarLong(packet.tick);
                buf.writeVec3(packet.feet);
                buf.writeFloat(packet.height);
            },
            buf -> new LindverPhantomPacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarLong(), buf.readVec3(), buf.readFloat()));

    static void dissolve(ServerLevel level, LindverEntity shade) {
        Vec3 at = shade.position();
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, VIEW_RADIUS + 8,
                new LindverPhantomPacket(level.dimension().location(), shade.getUUID(), level.getGameTime(), at, shade.getBbHeight()));
    }

    @Override public Type<LindverPhantomPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_phantom_2").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final LindverPhantomPacket packet;

        private Received(LindverPhantomPacket packet) {
            this.packet = packet;
        }
    }
}
