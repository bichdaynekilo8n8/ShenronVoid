package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.Direction;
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

/** A collision-checked server segment, including the exact terminal contact when present. */
public record VoidBulletPacket(ResourceLocation dimension, int owner, int shot, int age, Stage stage,
                               Vec3 from, Vec3 to, Vec3 velocity, @Nullable Direction face) implements CustomPacketPayload {
    public enum Stage { FLIGHT, IMPACT, END }

    public static final double RADIUS = .40D;
    public static final double VIEW_RADIUS = 64D;
    public static final int IDLE_SYNC = 8;
    public static final Type<VoidBulletPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "void_bullet"));
    private static final StreamCodec<RegistryFriendlyByteBuf, VoidBulletPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeVarInt(packet.owner);
                buf.writeVarInt(packet.shot);
                buf.writeByte(packet.age);
                buf.writeEnum(packet.stage);
                buf.writeVec3(packet.from);
                buf.writeVec3(packet.to);
                buf.writeFloat((float) packet.velocity.x);
                buf.writeFloat((float) packet.velocity.y);
                buf.writeFloat((float) packet.velocity.z);
                buf.writeByte(packet.face == null ? -1 : packet.face.get3DDataValue());
            },
            buf -> {
                var dimension = buf.readResourceLocation();
                int owner = buf.readVarInt(), shot = buf.readVarInt(), age = buf.readUnsignedByte();
                var stage = buf.readEnum(Stage.class);
                Vec3 from = buf.readVec3(), to = buf.readVec3();
                Vec3 velocity = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
                int face = buf.readByte();
                return new VoidBulletPacket(dimension, owner, shot, age, stage, from, to, velocity,
                        face < 0 ? null : Direction.from3DDataValue(face));
            });

    void send(ServerLevel level) {
        PacketDistributor.sendToPlayersNear(level, null, to.x, to.y, to.z, VIEW_RADIUS + 8, this);
    }

    @Override public Type<VoidBulletPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("void_bullet_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final VoidBulletPacket packet;

        private Received(VoidBulletPacket packet) {
            this.packet = packet;
        }
    }
}
