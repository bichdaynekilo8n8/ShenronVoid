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

/** Charge work or a segment already resolved by the server, in the same cast timeline. */
public record VoidOrbPacket(ResourceLocation dimension, UUID cast, int owner, Stage stage,
                            Vec3 from, Vec3 to, Vec3 heading, float progress) implements CustomPacketPayload {
    public enum Stage { CHARGE, FLIGHT, IMPACT, CANCEL }

    public static final int VIEW_RADIUS = 64;
    public static final int IDLE_SYNC = 8;
    private static final Type<VoidOrbPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "void_orb"));
    private static final StreamCodec<RegistryFriendlyByteBuf, VoidOrbPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeUUID(packet.cast);
                buf.writeVarInt(packet.owner);
                buf.writeEnum(packet.stage);
                if (packet.stage == Stage.CANCEL) return;
                buf.writeVec3(packet.to);
                Vec3 step = packet.to.subtract(packet.from);
                buf.writeFloat((float) step.x);
                buf.writeFloat((float) step.y);
                buf.writeFloat((float) step.z);
                buf.writeFloat((float) packet.heading.x);
                buf.writeFloat((float) packet.heading.y);
                buf.writeFloat((float) packet.heading.z);
                buf.writeFloat(packet.progress);
            },
            buf -> {
                var dimension = buf.readResourceLocation();
                UUID cast = buf.readUUID();
                int owner = buf.readVarInt();
                Stage stage = buf.readEnum(Stage.class);
                if (stage == Stage.CANCEL) return new VoidOrbPacket(dimension, cast, owner, stage,
                        Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, 0);
                Vec3 to = buf.readVec3();
                Vec3 from = to.subtract(buf.readFloat(), buf.readFloat(), buf.readFloat());
                Vec3 heading = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
                return new VoidOrbPacket(dimension, cast, owner, stage, from, to, heading, buf.readFloat());
            });

    static void send(ServerLevel level, ShenronBossEntity boss, UUID cast, Stage stage,
                     Vec3 from, Vec3 to, Vec3 heading, double progress) {
        var packet = new VoidOrbPacket(level.dimension().location(), cast, boss.getId(), stage,
                from, to, heading, (float) progress);
        PacketDistributor.sendToPlayersNear(level, null, to.x, to.y, to.z, VIEW_RADIUS + 12, packet);
    }

    @Override public Type<VoidOrbPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("void_orb_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final VoidOrbPacket packet;

        private Received(VoidOrbPacket packet) {
            this.packet = packet;
        }
    }
}
