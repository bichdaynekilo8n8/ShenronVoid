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

/** Each native strike exposes its release position and an optional confirmed target contact. */
public record LindverClawFrenzyPacket(ResourceLocation dimension, UUID actor, int entityId, int stage,
                                    long tick, Vec3 feet, float yaw, float height, double reach, Vec3 contact)
        implements CustomPacketPayload {
    public static final double RANGE = 80;
    public static final Type<LindverClawFrenzyPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_claw_frenzy_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverClawFrenzyPacket> CODEC = StreamCodec.of(
            (buf, cue) -> {
                buf.writeResourceLocation(cue.dimension); buf.writeUUID(cue.actor); buf.writeVarInt(cue.entityId);
                buf.writeVarInt(cue.stage); buf.writeVarLong(cue.tick); buf.writeVec3(cue.feet);
                buf.writeFloat(cue.yaw); buf.writeFloat(cue.height); buf.writeDouble(cue.reach);
                buf.writeBoolean(cue.contact != null);
                if (cue.contact != null) buf.writeVec3(cue.contact);
            }, buf -> new LindverClawFrenzyPacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarLong(), buf.readVec3(), buf.readFloat(), buf.readFloat(), buf.readDouble(),
                    buf.readBoolean() ? buf.readVec3() : null));

    static void strike(ServerLevel level, LindverEntity actor, int stage, double reach, Vec3 contact) {
        Vec3 feet = actor.position();
        var cue = new LindverClawFrenzyPacket(level.dimension().location(), actor.getUUID(), actor.getId(), stage,
                level.getGameTime(), feet, actor.getYRot(), actor.getBbHeight(), reach, contact);
        PacketDistributor.sendToPlayersNear(level, null, feet.x, feet.y, feet.z, RANGE, cue);
    }

    @Override public Type<LindverClawFrenzyPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_claw_frenzy_visual_1").playToClient(TYPE, CODEC, (cue, context) -> {
            if (context.player().level().dimension().location().equals(cue.dimension)) NeoForge.EVENT_BUS.post(new Received(cue));
        });
    }

    public static final class Received extends Event {
        public final LindverClawFrenzyPacket cue;
        private Received(LindverClawFrenzyPacket cue) { this.cue = cue; }
    }
}
