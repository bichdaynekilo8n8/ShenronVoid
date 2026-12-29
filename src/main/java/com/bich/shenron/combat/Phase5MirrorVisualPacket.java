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

/** One receipt per Skill 25 visual transition. Persistent state comes from the tracked entity. */
public record Phase5MirrorVisualPacket(ResourceLocation dimension, UUID actor, Stage stage, long tick,
                                       Vec3 position, float yaw, float scale) implements CustomPacketPayload {
    public enum Stage { CAST, CANCEL, ARRIVAL, SHATTER }
    public static final Type<Phase5MirrorVisualPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "phase5_mirror_visual"));

    private static final StreamCodec<RegistryFriendlyByteBuf, Phase5MirrorVisualPacket> CODEC = StreamCodec.of(
            (buf, data) -> {
                buf.writeResourceLocation(data.dimension);
                buf.writeUUID(data.actor);
                buf.writeEnum(data.stage);
                buf.writeVarLong(data.tick);
                buf.writeVec3(data.position);
                buf.writeFloat(data.yaw);
                buf.writeFloat(data.scale);
            }, buf -> new Phase5MirrorVisualPacket(buf.readResourceLocation(), buf.readUUID(), buf.readEnum(Stage.class),
                    buf.readVarLong(), buf.readVec3(), buf.readFloat(), buf.readFloat()));

    public static void emit(ShenronBossEntity actor, Stage stage, long tick) {
        if (!(actor.level() instanceof ServerLevel level)) return;
        Vec3 at = actor.position();
        var packet = new Phase5MirrorVisualPacket(level.dimension().location(), actor.getUUID(), stage, tick,
                at, actor.getYRot(), actor.getScale());
        if (stage == Stage.CANCEL) PacketDistributor.sendToPlayersInDimension(level, packet);
        else PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, 96, packet);
    }

    @Override public Type<Phase5MirrorVisualPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("phase5_mirror_visual_1").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final Phase5MirrorVisualPacket packet;
        private Received(Phase5MirrorVisualPacket packet) { this.packet = packet; }
    }
}
