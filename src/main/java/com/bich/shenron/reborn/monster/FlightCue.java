package com.bich.shenron.reborn.monster;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Vanilla carries position, pitch and yaw. Only quantized secondary axes travel with the AI cue. */
public record FlightCue(int target, int maneuver, int axes) {
    public static final int FREE = 0, DETOUR = 1, EVADE = 2, NARROW = 3;
    public FlightCue(int target,int maneuver) { this(target,maneuver,0); }
    public float roll() { return (byte)axes*.5f; }
    public float trail() { return (byte)(axes>>8)*.5f; }
    public float look() { return (byte)(axes>>16)*.5f; }
    public float left() { return ((axes>>>24)&15)/15f; }
    public float right() { return (axes>>>28)/15f; }
    public static final FlightCue NONE = new FlightCue(0, FREE);
    static final StreamCodec<ByteBuf, FlightCue> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FlightCue::target, ByteBufCodecs.VAR_INT, FlightCue::maneuver,
            ByteBufCodecs.INT, FlightCue::axes, FlightCue::new);
}
