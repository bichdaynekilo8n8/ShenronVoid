package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record SkyLaserPacket(ResourceLocation dimension, int caster, long cast, int slot,
                             Column column, long impactAt, float halfWidth, Stage stage) implements CustomPacketPayload {
    public record Column(Vec3 source, Vec3 end, boolean surface) {
        public AABB bounds(double halfWidth) {
            return new AABB(source, end).inflate(halfWidth, 0, halfWidth);
        }
    }

    public static Column trace(ServerLevel level, Entity caster, Vec3 point) {
        Vec3 from = point.add(0, 23, 0);
        Vec3 lowest = point.add(0, -1.5, 0);
        var hit = level.clip(new ClipContext(from, lowest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        return hit.getType() == HitResult.Type.BLOCK ? new Column(from, hit.getLocation(), true)
                : new Column(from, lowest, false);
    }

    public enum Stage { WARNING, IMPACT, CANCEL }
    private static final Type<SkyLaserPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "sky_laser"));
    private static final StreamCodec<RegistryFriendlyByteBuf, SkyLaserPacket> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceLocation(p.dimension);
                buf.writeVarInt(p.caster);
                buf.writeVarLong(p.cast);
                buf.writeVarInt(p.slot);
                buf.writeVec3(p.column.source);
                buf.writeVec3(p.column.end);
                buf.writeBoolean(p.column.surface);
                buf.writeVarLong(p.impactAt);
                buf.writeFloat(p.halfWidth);
                buf.writeEnum(p.stage);
            },
            buf -> new SkyLaserPacket(buf.readResourceLocation(), buf.readVarInt(), buf.readVarLong(), buf.readVarInt(),
                    new Column(buf.readVec3(), buf.readVec3(), buf.readBoolean()), buf.readVarLong(), buf.readFloat(), buf.readEnum(Stage.class)));

    public static void send(ServerLevel level, int caster, long cast, int slot, Column column, long impactAt, Stage stage) {
        send(level, caster, cast, slot, column, impactAt, .9F, stage);
    }

    public static void send(ServerLevel level, int caster, long cast, int slot, Column column, long impactAt,
                            float halfWidth, Stage stage) {
        PacketDistributor.sendToPlayersNear(level, null, column.end.x, column.end.y, column.end.z, 72,
                new SkyLaserPacket(level.dimension().location(), caster, cast, slot, column, impactAt, halfWidth, stage));
    }

    @Override public Type<SkyLaserPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("sky_laser_2").playToClient(TYPE, CODEC, (packet, context) -> context.enqueueWork(() -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        }));
    }

    public static final class Received extends Event {
        public final SkyLaserPacket packet;
        private Received(SkyLaserPacket packet) { this.packet = packet; }
    }
}
