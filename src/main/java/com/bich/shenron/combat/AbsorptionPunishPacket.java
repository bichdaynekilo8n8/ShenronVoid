package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** One impact cue for a confirmed loss of Absorption from Skill 16. */
public record AbsorptionPunishPacket(ResourceLocation dimension, UUID hit, int owner, Vec3 source,
                                     Vec3 chest, float width, float height, float removed)
        implements CustomPacketPayload {
    public static final double VIEW_RADIUS = 64;
    public static final double CHEST_HEIGHT = .58;
    private static final Type<AbsorptionPunishPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "absorption_punish"));
    private static final StreamCodec<RegistryFriendlyByteBuf, AbsorptionPunishPacket> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeResourceLocation(packet.dimension);
                buf.writeUUID(packet.hit);
                buf.writeVarInt(packet.owner);
                buf.writeVec3(packet.source);
                buf.writeVec3(packet.chest);
                buf.writeFloat(packet.width);
                buf.writeFloat(packet.height);
                buf.writeFloat(packet.removed);
            },
            buf -> new AbsorptionPunishPacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(),
                    buf.readVec3(), buf.readVec3(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

    static void send(ServerLevel level, ShenronBossEntity boss, AABB target, float removed) {
        Vec3 source = target.getCenter();
        Vec3 chest = boss.position().add(0, boss.getBbHeight() * CHEST_HEIGHT, 0);
        Vec3 midpoint = source.lerp(chest, .5);
        var packet = new AbsorptionPunishPacket(level.dimension().location(), UUID.randomUUID(), boss.getId(),
                source, chest, (float) Math.max(target.getXsize(), target.getZsize()), (float) target.getYsize(), removed);
        PacketDistributor.sendToPlayersNear(level, null, midpoint.x, midpoint.y, midpoint.z,
                VIEW_RADIUS + midpoint.distanceTo(source), packet);
    }

    @Override
    public Type<AbsorptionPunishPacket> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("absorption_punish_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final AbsorptionPunishPacket packet;

        private Received(AbsorptionPunishPacket packet) {
            this.packet = packet;
        }
    }
}
