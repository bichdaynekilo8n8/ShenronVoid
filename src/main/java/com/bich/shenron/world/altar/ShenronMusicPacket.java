package com.bich.shenron.world.altar;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.bich.shenron.world.UnknownRealm;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;
import java.util.WeakHashMap;

/** Soundtrack snapshot scoped to the Unknown Realm play session. Phase zero clears the encounter. */
public record ShenronMusicPacket(UUID bossId, int phase, Cue cue, int elapsed, int predictionLimit, DeathScene deathScene)
        implements CustomPacketPayload {
    public static final String PROTOCOL = "unknown_realm_music_4";
    public static final int DEATH_FADE_END = 350;
    public static final int INVOCATION_HANDOFF = 120;
    public static final int REBIRTH_HANDOFF = 380;
    static final int CORRECTION_INTERVAL = 20;
    public static final Type<ShenronMusicPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "unknown_realm_music"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShenronMusicPacket> CODEC = StreamCodec.of(
            (buffer, packet) -> {
                buffer.writeUUID(packet.bossId());
                buffer.writeVarInt(packet.phase());
                buffer.writeEnum(packet.cue());
                buffer.writeVarInt(packet.elapsed());
                buffer.writeVarInt(packet.predictionLimit());
                if (packet.cue() == Cue.LAST_COVENANT) {
                    var scene = packet.deathScene();
                    buffer.writeVec3(scene.origin());
                    buffer.writeVarInt(scene.layout());
                    buffer.writeFloat(scene.yaw());
                    buffer.writeDouble(scene.startY());
                    buffer.writeVarInt(scene.experiencePaid());
                    buffer.writeBoolean(scene.departure() != null);
                    if (scene.departure() != null) buffer.writeVec3(scene.departure());
                    buffer.writeFloat(scene.departureYaw());
                    buffer.writeLong(scene.startTick());
                    buffer.writeVec3(scene.rewardOrigin());
                }
            },
            buffer -> {
                UUID id = buffer.readUUID();
                int phase = buffer.readVarInt();
                Cue cue = buffer.readEnum(Cue.class);
                int elapsed = buffer.readVarInt();
                int limit = buffer.readVarInt();
                DeathScene scene = cue == Cue.LAST_COVENANT
                        ? new DeathScene(buffer.readVec3(), buffer.readVarInt(), buffer.readFloat(),
                                buffer.readDouble(), buffer.readVarInt(), buffer.readBoolean() ? buffer.readVec3() : null,
                                buffer.readFloat(), buffer.readLong(), buffer.readVec3()) : null;
                return new ShenronMusicPacket(id, phase, cue, elapsed, limit, scene);
            });
    private static final WeakHashMap<Level, Received> CLIENT_SNAPSHOTS = new WeakHashMap<>();
    private static final WeakHashMap<Level, ShenronMusicPacket> COMPLETED = new WeakHashMap<>();
    private static final WeakHashMap<Level, Received> AFTERGLOWS = new WeakHashMap<>();
    private static final WeakHashMap<Level, java.util.Map<UUID, Long>> ENDINGS = new WeakHashMap<>();

    public ShenronMusicPacket(UUID bossId, int phase, Cue cue, int elapsed, int predictionLimit) {
        this(bossId, phase, cue, elapsed, predictionLimit, null);
    }

    public record DeathScene(Vec3 origin, int layout, float yaw, double startY, int experiencePaid, Vec3 departure,
                             float departureYaw, long startTick, Vec3 rewardOrigin) {
        public DeathScene(Vec3 origin, int layout, float yaw, double startY, int experiencePaid, Vec3 departure) {
            this(origin, layout, yaw, startY, experiencePaid, departure, yaw, Long.MIN_VALUE, origin);
        }

        public Vec3 body(float tick) {
            return origin.add(0, (startY - origin.y) * (1 - ShenronDeathCinematic.smooth(tick, 0, 68))
                    + ShenronDeathCinematic.rise(tick), 0);
        }
    }

    public enum Cue {
        COMBAT, ABYSSAL, INVOCATION, REBIRTH, DEATH_LANDING, DEATH_CHARGE, DEATH_ASCENT, LAST_COVENANT;

        public static Cue of(ShenronBossEntity boss) {
            if (boss.isDeathCinematic()) return boss.isLastCovenant() ? LAST_COVENANT : DEATH_ASCENT;
            if (boss.isDeathCharging()) return DEATH_CHARGE;
            if (boss.isDeathLanding()) return DEATH_LANDING;
            if (boss.isPhaseFiveAwakening()) return REBIRTH;
            if (boss.isPhaseFourSummoning()) return INVOCATION;
            if (boss.isPhase3Awakening()) return ABYSSAL;
            return COMBAT;
        }

        public float ticks(ShenronBossEntity boss) {
            return switch (this) {
                case ABYSSAL, INVOCATION -> boss.getCinematicTicks(0);
                case REBIRTH -> boss.getPhaseFiveAwakeningTicks();
                case DEATH_CHARGE -> boss.getDeathChargeTicks();
                case DEATH_ASCENT, LAST_COVENANT -> boss.getDeathCinematicTicks();
                default -> 0;
            };
        }
    }

    public static ShenronMusicPacket sample(ShenronBossEntity boss) {
        Cue cue = Cue.of(boss);
        int elapsed = (int) cue.ticks(boss);
        // A client can interpolate within a cue. Track handoffs and pauses are committed by the server.
        int limit = switch (cue) {
            case ABYSSAL -> boss.getCinematicDuration();
            case INVOCATION -> boss.isInvocationPaused() ? elapsed
                    : elapsed < INVOCATION_HANDOFF ? INVOCATION_HANDOFF - 1 : boss.getCinematicDuration();
            case REBIRTH -> elapsed < REBIRTH_HANDOFF ? REBIRTH_HANDOFF - 1 : boss.getCinematicDuration();
            case DEATH_CHARGE -> Integer.MAX_VALUE;
            case DEATH_ASCENT -> elapsed < DEATH_FADE_END ? DEATH_FADE_END - 1 : DEATH_FADE_END;
            case LAST_COVENANT -> elapsed < ShenronDeathCinematic.END ? ShenronDeathCinematic.END - 1 : ShenronDeathCinematic.END;
            default -> elapsed;
        };
        // The entity's internal Phase 1 is zero. On the wire zero means cleared.
        return new ShenronMusicPacket(boss.getUUID(), Math.max(1, boss.getCombatPhase()),
                cue, Math.min(elapsed, limit), limit, cue == Cue.LAST_COVENANT
                ? new DeathScene(boss.deathOrigin(), boss.deathDeparture() != null || AltarEncounter.ownsEncounter(boss)
                    ? AltarEncounter.layout(boss) : 0, boss.getYRot(), boss.deathStartY(),
                    boss.deathExperiencePaid(), boss.deathDeparture(), boss.deathDepartureYaw(),
                    boss.level().getGameTime() - elapsed, boss.deathRewardOrigin()) : null);
    }

    boolean shouldSend(ShenronMusicPacket previous, long ticksSinceSend) {
        return previous == null || !bossId.equals(previous.bossId) || phase != previous.phase
                || cue != previous.cue || predictionLimit != previous.predictionLimit
                || deathScene != null && previous.deathScene != null
                    && deathScene.experiencePaid != previous.deathScene.experiencePaid
                || elapsed != previous.elapsed && ticksSinceSend >= CORRECTION_INTERVAL;
    }

    public record Received(ShenronMusicPacket packet, long receivedAt) {
        public int ticks(long now) {
            if (packet.deathScene != null && packet.deathScene.startTick != Long.MIN_VALUE)
                return (int) Math.clamp(now - packet.deathScene.startTick,
                        Math.max(0, packet.elapsed - 3), packet.predictionLimit);
            int delta = (int) Math.clamp(now - receivedAt, 0, CORRECTION_INTERVAL);
            return packet.elapsed + Math.min(delta, packet.predictionLimit - packet.elapsed);
        }
    }

    public static Received clientSnapshot(Level level) {
        return CLIENT_SNAPSHOTS.get(level);
    }

    public static void clearClientSnapshot(Level level) {
        CLIENT_SNAPSHOTS.remove(level);
        COMPLETED.remove(level);
        AFTERGLOWS.remove(level);
        ENDINGS.remove(level);
    }

    public static ShenronMusicPacket consumeDeathEnding(Level level) { return COMPLETED.remove(level); }

    public static Received lastCovenant(Level level) {
        Received scene = clientSnapshot(level);
        return scene != null && scene.packet.cue == Cue.LAST_COVENANT
                && (level.dimension().equals(UnknownRealm.KEY) || level.getGameTime() - scene.receivedAt <= 40) ? scene : null;
    }

    public static Received deathAfterglow(Level level) {
        Received scene = AFTERGLOWS.get(level);
        if (scene != null && afterglowAge(level, scene) >= ShenronDeathCinematic.AFTERGLOW) {
            AFTERGLOWS.remove(level);
            return null;
        }
        return scene;
    }

    public static long afterglowAge(Level level, Received scene) {
        long start = scene.packet.deathScene.startTick;
        long end = start == Long.MIN_VALUE ? scene.receivedAt : start + ShenronDeathCinematic.END;
        return Math.max(0, level.getGameTime() - end);
    }

    @Override public Type<ShenronMusicPacket> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(PROTOCOL).playToClient(TYPE, CODEC,
                (packet, context) -> context.enqueueWork(() -> {
                    Level level = context.player().level();
                    if (!level.isClientSide || !level.dimension().equals(UnknownRealm.KEY)
                            && packet.cue() != Cue.LAST_COVENANT && packet.phase() != 0) return;
                    if (packet.phase() != 0) {
                        if (packet.cue == Cue.LAST_COVENANT && packet.elapsed == ShenronDeathCinematic.END) {
                            var endings = ENDINGS.computeIfAbsent(level, ignored -> new java.util.LinkedHashMap<>());
                            if (endings.containsKey(packet.bossId)) return;
                            if (endings.size() >= 32) endings.remove(endings.keySet().iterator().next());
                            endings.put(packet.bossId, level.getGameTime());
                            var received = new Received(packet, level.getGameTime());
                            if (afterglowAge(level, received) < ShenronDeathCinematic.AFTERGLOW) {
                                COMPLETED.put(level, packet);
                                AFTERGLOWS.put(level, received);
                            }
                            Received current = CLIENT_SNAPSHOTS.get(level);
                            if (current != null && packet.bossId.equals(current.packet.bossId)) CLIENT_SNAPSHOTS.remove(level);
                        } else {
                            var endings = ENDINGS.get(level);
                            if (packet.cue == Cue.LAST_COVENANT && endings != null && endings.containsKey(packet.bossId)) return;
                            CLIENT_SNAPSHOTS.put(level, new Received(packet, level.getGameTime()));
                        }
                    }
                    else {
                        Received current = CLIENT_SNAPSHOTS.get(level);
                        if (current != null && packet.bossId().equals(current.packet().bossId()))
                            CLIENT_SNAPSHOTS.remove(level);
                    }
                }));
    }
}
