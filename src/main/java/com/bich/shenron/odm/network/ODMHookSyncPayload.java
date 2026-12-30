package com.bich.shenron.odm.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.util.List;

public record ODMHookSyncPayload(int playerId, int acknowledgedInput, Wire left, Wire right, boolean isBoosting, float gasPressure,
                                 boolean ropeTilt, int orbitDir, boolean climbing, boolean perching,
                                 boolean flying, boolean guarding, boolean reeling, Vec3 thrust, int maneuver) implements CustomPacketPayload {
    public static final int EXTEND_TICKS = 3;
    public static final int RETRACT_TICKS = 4;
    public enum Phase { IDLE, EXTENDING, LATCHED, RETRACTING }

    public ODMHookSyncPayload(int playerId, int acknowledgedInput, Wire left, Wire right, boolean boosting, float pressure,
                              boolean ropeTilt, int orbit, boolean climbing, boolean perching, boolean flying,
                              boolean guarding, boolean reeling) {
        this(playerId, acknowledgedInput, left, right, boosting, pressure, ropeTilt, orbit, climbing, perching,
                flying, guarding, reeling, Vec3.ZERO, 0);
    }

    public record Wire(Phase phase, int castId, int age, Vec3 anchor, Vec3 origin, int duration,
                       List<Vec3> wraps, float tension, float slack, Vec3 anchorVelocity) {
        public static final Wire IDLE = new Wire(Phase.IDLE, 0, 0, Vec3.ZERO, Vec3.ZERO);
        public Wire(Phase phase, int castId, int age, Vec3 anchor, Vec3 origin) {
            this(phase, castId, age, anchor, origin, EXTEND_TICKS, List.of(), 0, 0, Vec3.ZERO);
        }

        private static Wire read(RegistryFriendlyByteBuf buf) {
            Phase phase = buf.readEnum(Phase.class);
            return phase == Phase.IDLE ? IDLE : new Wire(phase, buf.readVarInt(), buf.readUnsignedByte(), buf.readVec3(), buf.readVec3(),
                    buf.readUnsignedByte(), buf.readCollection(net.minecraft.network.FriendlyByteBuf.limitValue(java.util.ArrayList::new, 5),
                    b -> b.readVec3()), buf.readFloat(), buf.readFloat(), buf.readVec3());
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeEnum(phase);
            if (phase == Phase.IDLE) return;
            buf.writeVarInt(castId);
            buf.writeByte(age);
            buf.writeVec3(anchor);
            buf.writeVec3(origin);
            buf.writeByte(duration);
            buf.writeCollection(wraps, (b, p) -> b.writeVec3(p));
            buf.writeFloat(tension);
            buf.writeFloat(slack);
            buf.writeVec3(anchorVelocity);
        }
    }

    public static final Type<ODMHookSyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("shenronvoid", "odm_hook_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ODMHookSyncPayload> STREAM_CODEC = StreamCodec.of((buf, p) -> {
        buf.writeVarInt(p.playerId);
        buf.writeVarInt(p.acknowledgedInput);
        p.left.write(buf);
        p.right.write(buf);
        buf.writeByte((p.isBoosting ? 1 : 0) | (p.ropeTilt ? 2 : 0) | (p.climbing ? 4 : 0)
                | (p.perching ? 8 : 0) | (p.flying ? 16 : 0) | (p.guarding ? 32 : 0) | (p.reeling ? 64 : 0));
        buf.writeByte(Math.round(p.gasPressure * 255));
        buf.writeByte(p.orbitDir);
        buf.writeVec3(p.thrust);
        buf.writeByte(p.maneuver);
    }, buf -> {
        int id = buf.readVarInt(), acknowledged = buf.readVarInt();
        Wire left = Wire.read(buf), right = Wire.read(buf);
        int flags = buf.readUnsignedByte();
        float pressure = buf.readUnsignedByte() / 255F;
        return new ODMHookSyncPayload(id, acknowledged, left, right, (flags & 1) != 0, pressure, (flags & 2) != 0,
                buf.readByte(), (flags & 4) != 0, (flags & 8) != 0, (flags & 16) != 0, (flags & 32) != 0, (flags & 64) != 0,
                buf.readVec3(), buf.readUnsignedByte());
    });

    @Override public Type<ODMHookSyncPayload> type() { return TYPE; }
}
