package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Native Impale transitions only. Model pose and entity tracking provide motion between cues. */
@EventBusSubscriber(modid = ShenronMod.MODID)
public record LindverImpalePacket(ResourceLocation dimension, UUID actor, int actorId, int cast, UUID victim,
                                  int victimId, Stage stage, long tick, Vec3 point, Vec3 axis)
        implements CustomPacketPayload {
    public enum Stage { RUSH, HIT, PIN, PULSE, THROW, COLLISION, END_PIN, END_THROW, THROW_STEP }

    public static final double RANGE = 64;
    private static final Map<LivingEntity, LindverImpalePacket> PINS = new WeakHashMap<>();
    private static final Map<LivingEntity, LindverImpalePacket> THROWS = new WeakHashMap<>();
    private static final Type<LindverImpalePacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "lindver_impale_visual"));
    private static final StreamCodec<RegistryFriendlyByteBuf, LindverImpalePacket> CODEC = StreamCodec.of(
            (buffer, cue) -> {
                buffer.writeResourceLocation(cue.dimension);
                buffer.writeUUID(cue.actor);
                buffer.writeVarInt(cue.actorId);
                buffer.writeVarInt(cue.cast);
                buffer.writeUUID(cue.victim);
                buffer.writeVarInt(cue.victimId);
                buffer.writeEnum(cue.stage);
                buffer.writeVarLong(cue.tick);
                buffer.writeVec3(cue.point);
                buffer.writeVec3(cue.axis);
            }, buffer -> new LindverImpalePacket(buffer.readResourceLocation(), buffer.readUUID(), buffer.readVarInt(),
                    buffer.readVarInt(), buffer.readUUID(), buffer.readVarInt(), buffer.readEnum(Stage.class),
                    buffer.readVarLong(), buffer.readVec3(), buffer.readVec3()));

    static void emit(ServerLevel level, LindverEntity actor, int cast, LivingEntity victim, Stage stage,
                     Vec3 point, Vec3 axis) {
        var cue = new LindverImpalePacket(level.dimension().location(), actor.getUUID(), actor.getId(), cast,
                victim.getUUID(), victim.getId(), stage, level.getGameTime(), point, axis);
        if (stage == Stage.PIN) PINS.put(victim, cue);
        if (stage == Stage.THROW) {
            PINS.remove(victim);
            THROWS.put(victim, cue);
        }
        publish(level, cue);
    }

    static void endPin(ServerLevel level, LivingEntity victim) {
        end(level, PINS.remove(victim), victim.getBoundingBox().getCenter(), Stage.END_PIN, Vec3.ZERO);
    }

    static void endThrow(ServerLevel level, LivingEntity victim) {
        end(level, THROWS.remove(victim), victim.getBoundingBox().getCenter(), Stage.END_THROW, Vec3.ZERO);
    }

    static void collision(ServerLevel level, LivingEntity victim, Vec3 point, Vec3 normal) {
        end(level, THROWS.remove(victim), point, Stage.COLLISION, normal);
    }

    /** The first movement can precede the victim's regular entity tracking update. */
    static void throwStep(ServerLevel level, LivingEntity victim) {
        var cue = THROWS.get(victim);
        if (cue != null)
            end(level, cue, victim.getBoundingBox().getCenter(), Stage.THROW_STEP, cue.axis);
    }

    private static void end(ServerLevel level, LindverImpalePacket cue, Vec3 point, Stage stage, Vec3 axis) {
        if (cue != null && level.dimension().location().equals(cue.dimension))
            publish(level, new LindverImpalePacket(cue.dimension, cue.actor, cue.actorId, cue.cast, cue.victim,
                    cue.victimId, stage, level.getGameTime(), point, axis));
    }

    static void forget(LivingEntity victim) {
        PINS.remove(victim);
        THROWS.remove(victim);
    }

    private static void publish(ServerLevel level, LindverImpalePacket cue) {
        Vec3 at = cue.point;
        PacketDistributor.sendToPlayersNear(level, null, at.x, at.y, at.z, RANGE, cue);
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof LivingEntity victim)
                || player.distanceToSqr(victim) > RANGE * RANGE) return;
        var pinned = PINS.get(victim);
        var thrown = THROWS.get(victim);
        if (pinned != null) PacketDistributor.sendToPlayer(player, pinned);
        if (thrown != null) PacketDistributor.sendToPlayer(player, thrown);
    }

    @Override public Type<LindverImpalePacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("lindver_impale_visual_1").playToClient(TYPE, CODEC, (cue, context) -> {
            if (context.player().level().dimension().location().equals(cue.dimension))
                NeoForge.EVENT_BUS.post(new Received(cue));
        });
    }

    public static final class Received extends Event {
        public final LindverImpalePacket cue;

        private Received(LindverImpalePacket cue) {
            this.cue = cue;
        }
    }
}
