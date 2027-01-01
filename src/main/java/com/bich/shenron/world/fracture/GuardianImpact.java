package com.bich.shenron.world.fracture;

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

/** Discrete contacts that are not part of a tracked beam or projectile snapshot. */
public record GuardianImpact(ResourceLocation dimension, UUID owner, long tick, long cast,
                             Cue cue, Vec3 at, Vec3 direction) implements CustomPacketPayload {
    public enum Cue {
        SCULK_CONTACT, SCULK_LANDING, SCULK_FISSURE, SCULK_ECHO, SCULK_SONIC,
        WITHER_COLLISION, WITHER_LIGHTNING, WITHER_SKULL, WITHER_BARRAGE,
        DRAGON_FANG, DRAGON_TAIL, DRAGON_WING, DRAGON_LANDING, DRAGON_ORB, DRAGON_PLASMA, WITHER_TECHNIQUE
    }

    private static final Type<GuardianImpact> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "guardian_impact"));
    private static final StreamCodec<RegistryFriendlyByteBuf, GuardianImpact> CODEC = StreamCodec.of(
            (buf, hit) -> {
                buf.writeResourceLocation(hit.dimension);
                buf.writeUUID(hit.owner);
                buf.writeVarLong(hit.tick);
                buf.writeVarLong(hit.cast);
                buf.writeEnum(hit.cue);
                buf.writeVec3(hit.at);
                buf.writeVec3(hit.direction);
            }, buf -> new GuardianImpact(buf.readResourceLocation(), buf.readUUID(), buf.readVarLong(), buf.readVarLong(),
                    buf.readEnum(Cue.class), buf.readVec3(), buf.readVec3()));

    public static void send(ServerLevel level, Entity owner, long cast, Cue cue, Vec3 at, Vec3 direction) {
        var hit = new GuardianImpact(level.dimension().location(), owner.getUUID(), level.getGameTime(), cast, cue, at, direction);
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, 96, hit);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("guardian_impact_1").playToClient(TYPE, CODEC, (hit, context) -> {
            if (context.player().level().dimension().location().equals(hit.dimension))
                NeoForge.EVENT_BUS.post(new Received(hit));
        });
    }

    @Override public Type<GuardianImpact> type() { return TYPE; }

    public static final class Received extends Event {
        public final GuardianImpact hit;
        private Received(GuardianImpact hit) { this.hit = hit; }
    }
}
