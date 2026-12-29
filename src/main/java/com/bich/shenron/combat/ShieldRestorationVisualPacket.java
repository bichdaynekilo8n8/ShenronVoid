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

/** Visual samples of the actual cast clock and the already credited shield. */
public record ShieldRestorationVisualPacket(ResourceLocation dimension, UUID actor, int entityId, Cast cast,
                                            Stage stage, int step, long tick, Vec3 feet, float scale, float height)
        implements CustomPacketPayload {
    public enum Stage { ASSEMBLE, COMPLETE, CANCEL }

    public record Cast(UUID id, int duration, float before, float after, float maximum) {
        public static Cast credited(int duration, float before, ShenronBossEntity boss) {
            return new Cast(UUID.randomUUID(), duration, before, boss.getShield(), boss.getMaxShield());
        }

        public double strength() {
            return maximum > 0 ? Math.clamp((after - before) / (maximum * .20D), 0, 1) : 0;
        }

        public void send(ShenronBossEntity boss, Stage stage, int step) {
            if (!(boss.level() instanceof ServerLevel level)) return;
            Vec3 position = boss.position();
            var message = new ShieldRestorationVisualPacket(level.dimension().location(), boss.getUUID(), boss.getId(),
                    this, stage, step, level.getGameTime(), position, boss.getScale(), boss.getBbHeight());
            if (stage == Stage.ASSEMBLE)
                PacketDistributor.sendToPlayersNear(level, null, position.x, position.y, position.z, 88, message);
            else PacketDistributor.sendToPlayersInDimension(level, message);
        }
    }

    public static final Type<ShieldRestorationVisualPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "shield_restoration_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, ShieldRestorationVisualPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeUUID(packet.actor);
                buf.writeVarInt(packet.entityId);
                buf.writeUUID(packet.cast.id);
                buf.writeVarInt(packet.cast.duration);
                buf.writeFloat(packet.cast.before);
                buf.writeFloat(packet.cast.after);
                buf.writeFloat(packet.cast.maximum);
                buf.writeEnum(packet.stage);
                buf.writeVarInt(packet.step);
                buf.writeVarLong(packet.tick);
                buf.writeVec3(packet.feet);
                buf.writeFloat(packet.scale);
                buf.writeFloat(packet.height);
            }, buf -> new ShieldRestorationVisualPacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(),
                    new Cast(buf.readUUID(), buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat()),
                    buf.readEnum(Stage.class), buf.readVarInt(), buf.readVarLong(), buf.readVec3(), buf.readFloat(), buf.readFloat()));

    @Override public Type<ShieldRestorationVisualPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("shield_restoration_visual_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final ShieldRestorationVisualPacket packet;

        private Received(ShieldRestorationVisualPacket packet) { this.packet = packet; }
    }
}
