package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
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

/** Authoritative contact receipts for native executors without an equivalent visual payload. */
public record SkillMomentPacket(ResourceLocation dimension, Kind kind, int owner, long cast,
                                long tick, int step, Vec3 from, Vec3 to, float size) implements CustomPacketPayload {
    public enum Kind {
        GRAB_THROW, GRAB_CRUSH, SWORD_IMPACT, GIANT_SHADOW_IMPACT, TELEPORT,
        ANNIHILATION_WAVE, ATTACK_HEALED, HEAL_DAMAGED, CLONE_DISSOLVE, LINDVER_DISSOLVE,
        SCYTHE_IMPACT, ORBITAL_HIT, ORBITAL_SHATTER, CLONE_CHARGE, ANNIHILATION_RELEASE, METEOR_RELEASE,
        SHIELD_CONTACT, SHIELD_BREAK, SHIELD_REFORM, AFTERGLOW, CONTROL_MARK,
        BOSS_DEPARTURE, BOSS_ARRIVAL, NOVA_IMPACT, COUNTER_IMPACT, ARROW_CANCEL,
        ULTIMATE_WARN, ULTIMATE_IMPACT, CAST_TRACE, BLACK_HOLE_WARN, WARDEN_SONIC, FLOOR_CONTACT, TERRAIN_FRAGMENT,
        SHADE_MARK, SHADE_BURST, DEBUG_BOX
    }

    private static final Type<SkillMomentPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "skill_moment"));
    private static final StreamCodec<RegistryFriendlyByteBuf, SkillMomentPacket> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeResourceLocation(p.dimension);
                buf.writeEnum(p.kind);
                buf.writeVarInt(p.owner);
                buf.writeVarLong(p.cast);
                buf.writeVarLong(p.tick);
                buf.writeVarInt(p.step);
                buf.writeVec3(p.from);
                buf.writeVec3(p.to);
                buf.writeFloat(p.size);
            },
            buf -> new SkillMomentPacket(buf.readResourceLocation(), buf.readEnum(Kind.class), buf.readVarInt(),
                    buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readVec3(), buf.readVec3(), buf.readFloat()));

    public static void send(ServerLevel level, Kind kind, int owner, long cast, int step, Vec3 from, Vec3 to, float size) {
        var packet = new SkillMomentPacket(level.dimension().location(), kind, owner, cast, level.getGameTime(),
                step, from, to, size);
        double view = kind == Kind.ANNIHILATION_WAVE ? 112 : 84;
        if (from.distanceToSqr(to) < 1) {
            PacketDistributor.sendToPlayersNear(level, null, from.x, from.y, from.z, view, packet);
        } else {
            double limit = view * view;
            for (var player : level.players())
                if (player.distanceToSqr(from) < limit || player.distanceToSqr(to) < limit)
                    PacketDistributor.sendToPlayer(player, packet);
        }
    }

    public static void instant(ServerLevel level, Kind kind, int owner, Vec3 from, Vec3 to, float size) {
        send(level, kind, owner, level.getGameTime(), 0, from, to, size);
    }

    public static void debugBounds(net.minecraft.server.level.ServerPlayer viewer, int owner,
                                   net.minecraft.world.phys.AABB box) {
        var level = viewer.serverLevel();
        long now = level.getGameTime();
        PacketDistributor.sendToPlayer(viewer, new SkillMomentPacket(level.dimension().location(), Kind.DEBUG_BOX,
                owner, now, now, 0, new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.maxY, box.maxZ), 1));
    }

    @Override public Type<SkillMomentPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("skill_moment_3").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().dimension().location().equals(packet.dimension))
                NeoForge.EVENT_BUS.post(new Received(packet));
        });
    }

    public static final class Received extends Event {
        public final SkillMomentPacket packet;
        private Received(SkillMomentPacket packet) { this.packet = packet; }
    }
}
