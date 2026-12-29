package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** Short visual cues for native releases, contacts and the final dive. Flight uses entity tracking. */
public record LindverHomingBarragePacket(ResourceLocation dimension, UUID actor, int entityId, long tick, Stage stage,
                                        Vec3 position, Vec3 axis, int strength) implements CustomPacketPayload {
    public enum Stage {
        VOLLEY(9), BLOCK(13), TARGET(15), DIVE(36), SLAM(23);

        private final int life;
        Stage(int life) { this.life = life; }
        public int life() { return life; }
    }

    public static final double RANGE = 64;
    private static final Type<LindverHomingBarragePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_homing_barrage_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverHomingBarragePacket> CODEC = StreamCodec.of(
            (buffer, cue) -> {
                buffer.writeResourceLocation(cue.dimension);
                buffer.writeUUID(cue.actor);
                buffer.writeVarInt(cue.entityId);
                buffer.writeVarLong(cue.tick);
                buffer.writeEnum(cue.stage);
                buffer.writeVec3(cue.position);
                buffer.writeVec3(cue.axis);
                buffer.writeByte(cue.strength);
            }, buffer -> new LindverHomingBarragePacket(buffer.readResourceLocation(), buffer.readUUID(), buffer.readVarInt(),
                    buffer.readVarLong(), buffer.readEnum(Stage.class), buffer.readVec3(), buffer.readVec3(), buffer.readUnsignedByte()));

    public static void emit(ServerLevel level, Entity source, Stage stage, Vec3 at, Vec3 axis, int strength) {
        var cue = new LindverHomingBarragePacket(level.dimension().location(), source.getUUID(), source.getId(),
                level.getGameTime(), stage, at, axis, strength);
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, RANGE, cue);
    }

    @Override public Type<LindverHomingBarragePacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_homing_barrage_visual_1").playToClient(TYPE, CODEC, (cue, context) -> {
            if (context.player().level().dimension().location().equals(cue.dimension))
                NeoForge.EVENT_BUS.post(new Received(cue));
        });
    }

    public static final class Received extends Event {
        public final LindverHomingBarragePacket cue;

        private Received(LindverHomingBarragePacket cue) { this.cue = cue; }
    }
}
