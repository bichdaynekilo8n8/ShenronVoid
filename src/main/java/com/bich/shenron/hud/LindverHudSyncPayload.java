package com.bich.shenron.hud;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;

/** One bar snapshot. ownerId is always the encounter's Shenron, including during Lindver. */
public record LindverHudSyncPayload(UUID barId, UUID ownerId, float hp, float armor, int phase,
                                   int flags, int clock, int laserPhase) implements CustomPacketPayload {
    public static final int GLASS = 1, LOCKED = 2, VOID_RAGE = 4, CAST = 8,
            CINEMATIC = 16, FINAL = 32, DEATH = 64, COMPLETED = 128;
    public boolean has(int mask) { return (flags & mask) != 0; }
    // LOCKED previously had meaning only on the GLASS (Lindver) bar.
    // On Shenron's regular bar the existing clock carries whole seconds and a 3-bit count.
    public boolean restoring() { return !has(GLASS) && has(LOCKED); }
    public static int restorationClock(long ticks, int survivors) {
        return (int)((ticks + 19) / 20) << 3 | (survivors & 7);
    }
    public int restorationSeconds() { return clock >>> 3; }
    public int restorationSwords() { return clock & 7; }
    public boolean visible() { return phase > 0; }

    public static final Type<LindverHudSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("shenronvoid", "lindver_glass_hud"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LindverHudSyncPayload> STREAM_CODEC =
            StreamCodec.of((b, p) -> {
                b.writeUUID(p.barId);
                b.writeByte(p.phase);
                if (!p.visible()) return;
                b.writeUUID(p.ownerId);
                b.writeFloat(p.hp);
                b.writeFloat(p.armor);
                b.writeByte(p.flags);
                b.writeVarInt(p.clock);
                if (p.has(GLASS)) b.writeByte(p.laserPhase);
            }, b -> {
                UUID bar = b.readUUID();
                int phase = b.readUnsignedByte();
                if (phase == 0) return stop(bar);
                UUID owner = b.readUUID();
                float hp = b.readFloat(), armor = b.readFloat();
                int flags = b.readUnsignedByte(), tick = b.readVarInt();
                return new LindverHudSyncPayload(bar, owner, hp, armor, phase, flags, tick,
                        (flags & GLASS) != 0 ? b.readUnsignedByte() : 0);
            });

    public static LindverHudSyncPayload stop(UUID bar) {
        return new LindverHudSyncPayload(bar, bar, 0, 0, 0, 0, 0, 0);
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
