package com.bich.shenron.odm.network;

import com.bich.shenron.odm.OdmItems;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** Input only. Hook origins, targets, and player movement are resolved on the server. */
public record ODMHookUpdatePayload(int held, int pressed, int sequence, float strafe, float forward, Aim aim) implements CustomPacketPayload {
    public record Aim(Vec3 offset, Vec3 direction) {}
    public static final int LEFT = 1, RIGHT = 2, RELEASE = 4, TORPEDO = 8, PERCH_TAP = 16;
    public static final int BOOST = 1, ORBIT_LEFT = 2, ORBIT_RIGHT = 4, REEL = 8,
            HOLD_LEFT = 16, HOLD_RIGHT = 32, CLIMB = 64, BACK = 128;
    public static final int HOOK_KEYS = HOLD_LEFT | HOLD_RIGHT;
    public static final Type<ODMHookUpdatePayload> TYPE = new Type<>(OdmItems.id("odm_hook_update"));
    public static final StreamCodec<FriendlyByteBuf, ODMHookUpdatePayload> STREAM_CODEC =
            StreamCodec.of((buf, packet) -> {
                buf.writeByte(packet.held());
                buf.writeByte(packet.pressed());
                buf.writeVarInt(packet.sequence());
                buf.writeFloat(packet.strafe());
                buf.writeFloat(packet.forward());
                buf.writeBoolean(packet.aim() != null);
                if (packet.aim() != null) {
                    buf.writeVec3(packet.aim().offset());
                    buf.writeVec3(packet.aim().direction());
                }
            }, buf -> new ODMHookUpdatePayload(buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readVarInt(), buf.readFloat(), buf.readFloat(),
                    buf.readBoolean() ? new Aim(buf.readVec3(), buf.readVec3()) : null));
    public ODMHookUpdatePayload(int held, int pressed) { this(held, pressed, 0, 0, 0, null); }
    @Override public Type<ODMHookUpdatePayload> type() { return TYPE; }
}
