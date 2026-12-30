package com.bich.shenron.odm.network;

import com.bich.shenron.ShenronMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Input only. Hook origins, targets, and player movement are resolved on the server. */
public record ODMHookUpdatePayload(int held, int pressed, int sequence, float strafe, float forward, Aim aim,
                                   int clientTick, int released, float yaw, float pitch) implements CustomPacketPayload {
    public record Aim(Vec3 offset, Vec3 direction) {}
    public static final int LEFT = 1, RIGHT = 2, RELEASE = 4, TORPEDO = 8, PERCH_TAP = 16;
    public static final int GAS_PRESS = 32, BURST = 64;
    public static final int BOOST = 1, ORBIT_LEFT = 2, ORBIT_RIGHT = 4, REEL = 8,
            HOLD_LEFT = 16, HOLD_RIGHT = 32, CLIMB = 64, BACK = 128, DIVE = 256;
    public static final int HOOK_KEYS = HOLD_LEFT | HOLD_RIGHT;
    public static final Type<ODMHookUpdatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "odm_hook_update"));
    public static final StreamCodec<FriendlyByteBuf, ODMHookUpdatePayload> STREAM_CODEC =
            StreamCodec.of((buf, packet) -> {
                buf.writeVarInt(packet.held());
                buf.writeByte(packet.pressed());
                buf.writeVarInt(packet.sequence());
                buf.writeFloat(packet.strafe());
                buf.writeFloat(packet.forward());
                buf.writeBoolean(packet.aim() != null);
                if (packet.aim() != null) {
                    buf.writeVec3(packet.aim().offset());
                    buf.writeVec3(packet.aim().direction());
                }
                buf.writeVarInt(packet.clientTick());
                buf.writeVarInt(packet.released());
                buf.writeFloat(packet.yaw());
                buf.writeFloat(packet.pitch());
            }, buf -> new ODMHookUpdatePayload(buf.readVarInt(), buf.readUnsignedByte(), buf.readVarInt(), buf.readFloat(), buf.readFloat(),
                    buf.readBoolean() ? new Aim(buf.readVec3(), buf.readVec3()) : null,
                    buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat()));
    public ODMHookUpdatePayload(int held, int pressed, int sequence, float strafe, float forward, Aim aim) {
        this(held, pressed, sequence, strafe, forward, aim, 0, 0, 0, 0);
    }
    public ODMHookUpdatePayload(int held, int pressed) { this(held, pressed, 0, 0, 0, null); }
    public boolean succeeds(int priorSequence, int priorTick) {
        return (sequence == 0 || sequence > priorSequence) && clientTick >= priorTick;
    }
    @Override public Type<ODMHookUpdatePayload> type() { return TYPE; }
}
