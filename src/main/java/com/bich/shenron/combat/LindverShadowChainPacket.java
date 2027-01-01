package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import io.netty.handler.codec.DecoderException;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.entity.LivingEntity;

/** Cosmetic cues for the native shade lanes, confirmed contacts and checked blade segments. */
public record LindverShadowChainPacket(ResourceLocation dimension, int owner, UUID ownerUuid, int cast, long tick, Cue cue, int target, UUID targetUuid,
                                       int beat, float rate, Vec3 center, List<Ray> rays) implements CustomPacketPayload {
    public enum Cue { SUMMON, WARN, DASH, RESOLVE, END, FINISH, BLADES }
    public record Ray(Vec3 from, Vec3 to, int shade) {}

    private static final int MAX_RAYS = 8;
    public static final int RANGE = 80;
    private static final Type<LindverShadowChainPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_shadow_chain"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverShadowChainPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeVarInt(packet.owner);
                buf.writeUUID(packet.ownerUuid);
                buf.writeVarInt(packet.cast);
                buf.writeVarLong(packet.tick);
                buf.writeEnum(packet.cue);
                buf.writeVarInt(packet.target);
                if (packet.target >= 0) buf.writeUUID(packet.targetUuid);
                buf.writeByte(packet.beat);
                buf.writeFloat(packet.rate);
                buf.writeVec3(packet.center);
                buf.writeByte(packet.rays.size());
                for (Ray ray : packet.rays) {
                    buf.writeVec3(ray.from());
                    buf.writeVec3(ray.to());
                    buf.writeVarInt(ray.shade());
                }
            },
            buf -> {
                var dimension = buf.readResourceLocation();
                int owner = buf.readVarInt();
                UUID ownerUuid = buf.readUUID();
                int cast = buf.readVarInt();
                long tick = buf.readVarLong();
                Cue cue = buf.readEnum(Cue.class);
                int target = buf.readVarInt();
                UUID targetUuid = target >= 0 ? buf.readUUID() : null;
                int beat = buf.readUnsignedByte();
                float rate = buf.readFloat();
                Vec3 center = buf.readVec3();
                int count = buf.readUnsignedByte();
                if (count > MAX_RAYS) throw new DecoderException("Too many Shadow Chain visual rays");
                List<Ray> rays = new ArrayList<>(count);
                for (int i = 0; i < count; i++)
                    rays.add(new Ray(buf.readVec3(), buf.readVec3(), buf.readVarInt()));
                return new LindverShadowChainPacket(dimension, owner, ownerUuid, cast, tick, cue, target, targetUuid, beat, rate, center, List.copyOf(rays));
            });

    static void send(ServerLevel level, LindverEntity caster, int cast, Cue cue, int beat, Vec3 point, List<Ray> rays) {
        send(level, caster, cast, cue, beat, point, rays, null);
    }

    static void send(ServerLevel level, LindverEntity caster, int cast, Cue cue, int beat, Vec3 point,
                     List<Ray> rays, LivingEntity victim) {
        var packet = new LindverShadowChainPacket(level.dimension().location(), caster.getId(), caster.getUUID(),
                cast, level.getGameTime(), cue, victim == null ? -1 : victim.getId(),
                victim == null ? null : victim.getUUID(), beat, (float) caster.getAccelerationMultiplier(), point, rays);
        if (cue == Cue.END) PacketDistributor.sendToPlayersInDimension(level, packet);
        else PacketDistributor.sendToPlayersNear(level, null, point.x, point.y, point.z, RANGE + 24, packet);
    }

    @Override public Type<LindverShadowChainPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_shadow_chain_2").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final LindverShadowChainPacket packet;
        private Received(LindverShadowChainPacket packet) { this.packet = packet; }
    }
}
