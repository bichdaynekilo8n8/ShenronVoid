package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

/** World visuals for Skill 34. Order text and the subject's timer still use the existing HUD packet. */
public record AbsoluteCommandVisualPacket(ResourceLocation dimension, UUID actor, int entityId, Stage stage,
                                          Vec3 anchor, long tick, int remaining, int layout, long serial) implements CustomPacketPayload {
    public enum Stage {
        FIELD, VERDICT, CANCEL_FIELD, ORDER, SEALED, OBEYED, RESTORED, CLEAR_SUBJECT,
        ENFORCEMENT_FIELD, PREPARE_SUBJECT, VIOLATED;

        public boolean field() { return this == FIELD || this == ENFORCEMENT_FIELD || this == VERDICT || this == CANCEL_FIELD; }
    }

    public static final Type<AbsoluteCommandVisualPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "absolute_command_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, AbsoluteCommandVisualPacket> CODEC = StreamCodec.of(
            (buf, cue) -> {
                buf.writeResourceLocation(cue.dimension);
                buf.writeUUID(cue.actor);
                buf.writeVarInt(cue.entityId);
                buf.writeEnum(cue.stage);
                buf.writeVec3(cue.anchor);
                buf.writeVarLong(cue.tick);
                buf.writeVarInt(cue.remaining);
                buf.writeVarInt(cue.layout);
                buf.writeVarLong(cue.serial);
            }, buf -> new AbsoluteCommandVisualPacket(buf.readResourceLocation(), buf.readUUID(), buf.readVarInt(),
                    buf.readEnum(Stage.class), buf.readVec3(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt(), buf.readVarLong()));

    static AbsoluteCommandVisualPacket at(Entity actor, Stage stage, Vec3 anchor, int remaining, int layout) {
        return new AbsoluteCommandVisualPacket(actor.level().dimension().location(), actor.getUUID(), actor.getId(), stage,
                anchor, actor.level().getGameTime(), remaining, layout, AbsoluteCommandPacket.nextSerial());
    }

    @Override public Type<AbsoluteCommandVisualPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("absolute_command_visual_2").playToClient(TYPE, CODEC, (cue, context) -> {
            if (context.player().level().dimension().location().equals(cue.dimension))
                NeoForge.EVENT_BUS.post(new Received(cue));
        });
    }

    public static final class Received extends Event {
        public final AbsoluteCommandVisualPacket cue;
        private Received(AbsoluteCommandVisualPacket cue) { this.cue = cue; }
    }
}
