package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import com.mojang.serialization.Codec;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.Util;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;
import net.minecraft.world.phys.Vec3;

/** Presentation timestamp copied from the authoritative encounter. */
public final class GuardianAppearance {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ShenronMod.MODID);
    private static final Supplier<AttachmentType<Long>> START = TYPES.register("guardian_appearance",
            () -> AttachmentType.builder(() -> -1L).serialize(Codec.LONG).sync(ByteBufCodecs.VAR_LONG).build());
    private static final Supplier<AttachmentType<Vec3>> IMPACT_ANCHOR = TYPES.register("guardian_impact_anchor",
            () -> AttachmentType.builder(() -> Vec3.ZERO).sync(StreamCodec.of(
                    (RegistryFriendlyByteBuf buf, Vec3 value) -> buf.writeVec3(value), RegistryFriendlyByteBuf::readVec3)).build());
    public record Combat(GuardianAttack attack, int phase, long tick, Vec3 from, Vec3 to, float range, long impact, int lead) {
        public static final Combat NONE = new Combat(GuardianAttack.IDLE, 0, 0, Vec3.ZERO, Vec3.ZERO, 0, -1);

        public Combat(GuardianAttack attack, int phase, long tick, Vec3 from, Vec3 to, float range, long impact) {
            this(attack, phase, tick, from, to, range, impact, -1);
        }

        public WitherCast witherCast() { return WitherCast.synced(this); }

        // Landing and emergence restart their own clips on the original attack channel.
        public int abyssalState() {
            return AbyssalTiming.state(attack, impact >= 0);
        }

        /** Authored clip time shared by the Warden rig, HUD and beam, including late tracking. */
        public double abyssalAge(double now) {
            return AbyssalTiming.sample(abyssalState(), phase, Math.max(0, now - tick));
        }

        private static final StreamCodec<RegistryFriendlyByteBuf, Combat> STREAM = StreamCodec.of(
                (buf, s) -> {
                    buf.writeEnum(s.attack);
                    buf.writeByte(s.phase);
                    buf.writeVarLong(s.tick);
                    buf.writeVec3(s.from);
                    buf.writeVec3(s.to);
                    buf.writeFloat(s.range);
                    buf.writeVarLong(s.impact);
                    buf.writeVarInt(s.lead);
                }, buf -> new Combat(buf.readEnum(GuardianAttack.class), buf.readUnsignedByte(), buf.readVarLong(),
                        buf.readVec3(), buf.readVec3(), buf.readFloat(), buf.readVarLong(), buf.readVarInt()));
    }
    private static final Supplier<AttachmentType<Combat>> COMBAT = TYPES.register("guardian_combat",
            () -> AttachmentType.builder(() -> Combat.NONE).sync(Combat.STREAM).build());
    // The UUID belongs to the actual ServerBossEvent, including after a dimension transfer.
    private static final Supplier<AttachmentType<UUID>> WITHER_BAR = TYPES.register("wither_bar",
            () -> AttachmentType.builder(() -> Util.NIL_UUID).sync(UUIDUtil.STREAM_CODEC).build());

    static void witherBar(LivingEntity boss, UUID bar) {
        if (bar == null) {
            if (boss.hasData(WITHER_BAR)) boss.removeData(WITHER_BAR);
        } else if (!bar.equals(witherBar(boss))) boss.setData(WITHER_BAR, bar);
    }

    public static UUID witherBar(LivingEntity boss) { return boss.getExistingDataOrNull(WITHER_BAR); }

    // Only send the origin of an actual hit. Clients animate the entire trail locally.
    public record WitherPulse(long tick, Vec3 at) {
        private static final StreamCodec<RegistryFriendlyByteBuf, WitherPulse> STREAM = StreamCodec.of(
                (buf, pulse) -> { buf.writeVarLong(pulse.tick); buf.writeVec3(pulse.at); },
                buf -> new WitherPulse(buf.readVarLong(), buf.readVec3()));
    }

    private static Supplier<AttachmentType<WitherPulse>> pulse(String key) {
        return TYPES.register(key, () -> AttachmentType.builder(() -> new WitherPulse(-1, Vec3.ZERO))
                .sync(WitherPulse.STREAM).build());
    }

    private static final Supplier<AttachmentType<WitherPulse>> DRAIN = pulse("wither_drain");
    private static final Supplier<AttachmentType<WitherPulse>> BLAST = pulse("wither_blast");

    static void pulse(LivingEntity boss, Vec3 at, boolean blast) {
        var type = blast ? BLAST : DRAIN;
        var previous = boss.getExistingDataOrNull(type);
        long now = boss.level().getGameTime();
        if (previous == null || previous.tick != now) boss.setData(type, new WitherPulse(now, at));
    }

    public static WitherPulse witherPulse(LivingEntity boss, boolean blast) {
        return boss.getExistingDataOrNull(blast ? BLAST : DRAIN);
    }

    static void clearPulses(LivingEntity boss) {
        if (boss.hasData(BLAST)) boss.removeData(BLAST);
        if (boss.hasData(DRAIN)) boss.removeData(DRAIN);
    }

    // Three firing flags and three blue-skull flags. Preserve simultaneous shots and let
    // late trackers discard expired impulses using the server game time.
    private static final Supplier<AttachmentType<Long>> WITHER_SHOTS = TYPES.register("wither_shots",
            () -> AttachmentType.builder(() -> -1L).sync(ByteBufCodecs.VAR_LONG).build());

    public static long witherShots(LivingEntity boss) {
        Long bits = boss.getExistingDataOrNull(WITHER_SHOTS);
        return bits == null ? -1 : bits;
    }

    public static void witherShot(LivingEntity boss, int slot, boolean blue) {
        if (slot >= 0 && slot < 3 && !boss.level().isClientSide)
            boss.setData(WITHER_SHOTS, Heads.recordShot(witherShots(boss), boss.level().getGameTime(), slot, blue));
    }

    public record AbyssalHud(UUID bar, long actionStart, int cue) {
        static final StreamCodec<RegistryFriendlyByteBuf, AbyssalHud> STREAM = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, AbyssalHud::bar,
                ByteBufCodecs.VAR_LONG, AbyssalHud::actionStart,
                ByteBufCodecs.VAR_INT, AbyssalHud::cue,
                AbyssalHud::new);
    }

    private static final Supplier<AttachmentType<AbyssalHud>> ABYSSAL_HUD = TYPES.register("abyssal_hud",
            () -> AttachmentType.builder(() -> new AbyssalHud(Util.NIL_UUID, -1, 0)).sync(AbyssalHud.STREAM).build());

    public static AbyssalHud abyssalHud(LivingEntity boss) { return boss.getExistingDataOrNull(ABYSSAL_HUD); }

    static void abyssalBar(LivingEntity boss, UUID id) {
        var hud = abyssalHud(boss);
        if (hud == null || !hud.bar().equals(id)) boss.setData(ABYSSAL_HUD, new AbyssalHud(id, -1, 0));
    }

    static void abyssalCue(LivingEntity boss, long actionStart, int cue) {
        var hud = abyssalHud(boss);
        if (hud == null || cue == 0 && hud.cue() == 0) return;
        var next = new AbyssalHud(hud.bar(), actionStart, cue);
        if (!next.equals(hud)) boss.setData(ABYSSAL_HUD, next);
    }

    // One packed server sample for all three heads (9-bit yaw, 8-bit pitch, firing bit).
    private static final Supplier<AttachmentType<Long>> HEADS = TYPES.register("guardian_wither_heads",
            () -> AttachmentType.builder(() -> -1L).sync(ByteBufCodecs.VAR_LONG).build());

    static void heads(LivingEntity boss, long bits) {
        if (bits < 0) boss.removeData(HEADS);
        else if (heads(boss) != bits) boss.setData(HEADS, bits);
    }

    public static long heads(LivingEntity boss) {
        var bits = boss.getExistingDataOrNull(HEADS);
        return bits == null ? -1L : bits;
    }

    public static final class Heads {
        private Heads() {}
        static long recordShot(long previous, long tick, int slot, boolean blue) {
            long bits = previous >> 6 == tick ? previous : tick << 6;
            return bits | (blue ? 9L : 1L) << slot;
        }

        static long bits(float yaw, float pitch, boolean firing) {
            return (Math.round(yaw * 512 / 360) & 511) | (long)Math.round((net.minecraft.util.Mth.clamp(pitch,-90,90)+90)*255/180) << 9
                    | (firing ? 1L << 17 : 0);
        }

        public static float headYaw(long bits, int slot) { return (bits >>> (18 * slot) & 511) * (360f / 512); }
        public static float headPitch(long bits, int slot) { return (bits >>> (18 * slot + 9) & 255) * (180f / 255) - 90; }
        public static boolean firing(long bits, int slot) { return bits >= 0 && (bits >>> (18 * slot + 17) & 1) != 0; }
    }

    // Transient visual cues. Only transitions and actual audible beats are sent.
    private static final Supplier<AttachmentType<Long>> BEAT = TYPES.register("guardian_beat",
            () -> AttachmentType.builder(() -> -1L).sync(ByteBufCodecs.VAR_LONG).build());
    private static final Supplier<AttachmentType<Long>> SENSE = TYPES.register("guardian_sense",
            () -> AttachmentType.builder(() -> -1L).sync(ByteBufCodecs.VAR_LONG).build());

    static void heartbeat(LivingEntity boss) { boss.setData(BEAT, boss.level().getGameTime()); }
    static void detected(LivingEntity boss) { boss.setData(SENSE, boss.level().getGameTime()); }

    public static long beat(LivingEntity boss) {
        Long tick = boss.getExistingDataOrNull(BEAT);
        return tick == null ? -1L : tick;
    }

    public static long sense(LivingEntity boss) {
        Long tick = boss.getExistingDataOrNull(SENSE);
        return tick == null ? -1L : tick;
    }

    private static final Supplier<AttachmentType<Boolean>> ARMOR = TYPES.register("guardian_wither_armor",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());

    public static boolean armor(LivingEntity boss) {
        return Boolean.TRUE.equals(boss.getExistingDataOrNull(ARMOR));
    }

    static void armor(LivingEntity boss, boolean value) {
        if (armor(boss) != value) boss.setData(ARMOR, value);
    }

    private static final Supplier<AttachmentType<Boolean>> REFLECTABLE = TYPES.register("guardian_reflectable",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());

    private static final Supplier<AttachmentType<Boolean>> BARRAGE_SKULL = TYPES.register("guardian_barrage_skull",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());

    public static boolean barrageSkull(Entity entity) {
        return Boolean.TRUE.equals(entity.getExistingDataOrNull(BARRAGE_SKULL));
    }

    static void barrageSkull(Entity entity, boolean barrage) {
        if (barrage) entity.setData(BARRAGE_SKULL, true);
    }

    private static final Supplier<AttachmentType<Boolean>> REINCARNATED = TYPES.register("reincarnated_mark",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());
    private static final Supplier<AttachmentType<Boolean>> SERVANT_SKIN = TYPES.register("wither_servant_skin",
            () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());
    private static final Supplier<AttachmentType<Integer>> LEGION = TYPES.register("wither_legion",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());
    private static final Supplier<AttachmentType<Integer>> ORDER = TYPES.register("wither_legion_order",
            () -> AttachmentType.builder(() -> 0).sync(ByteBufCodecs.VAR_INT).build());

    public static int legionOrder(LivingEntity boss) {
        var target = boss.getExistingDataOrNull(ORDER);
        return target == null ? 0 : target;
    }

    static void legionOrder(LivingEntity boss, int id) {
        if (id == 0) boss.removeData(ORDER);
        else boss.setData(ORDER, id);
    }

    public record Legion(int alive, int limit, int planned, int summoned) {
        static Legion decode(int bits) {
            return new Legion(bits & 63, bits >>> 6 & 63, bits >>> 12 & 63, bits >>> 18 & 63);
        }
        int encode() { return alive | limit << 6 | planned << 12 | summoned << 18; }
    }

    public static Legion legion(LivingEntity boss) {
        var bits = boss.getExistingDataOrNull(LEGION);
        return Legion.decode(bits == null ? 0 : bits);
    }

    static void legion(LivingEntity boss, int alive, int limit, int planned, int summoned) {
        int bits = new Legion(alive, limit, planned, summoned).encode();
        var old = boss.getExistingDataOrNull(LEGION);
        if (bits == 0) { if (old != null) boss.removeData(LEGION); }
        else if (old == null || old != bits) boss.setData(LEGION, bits);
    }

    public static boolean servantSkin(Entity entity) {
        return Boolean.TRUE.equals(entity.getExistingDataOrNull(SERVANT_SKIN));
    }

    static void servantSkin(Entity entity, boolean enabled) {
        if (enabled) entity.setData(SERVANT_SKIN, true);
        else entity.removeData(SERVANT_SKIN);
    }

    private static final Supplier<AttachmentType<Vec3>> ABYSSAL_VISUAL_AIM = TYPES.register("abyssal_visual_aim",
            () -> AttachmentType.builder(() -> Vec3.ZERO).sync(ByteBufCodecs.VECTOR3F.map(Vec3::new, Vec3::toVector3f)).build());

    public static Vec3 abyssalVisualAim(LivingEntity entity) {
        return entity.getExistingDataOrNull(ABYSSAL_VISUAL_AIM);
    }

    static void abyssalVisualAim(LivingEntity entity, Vec3 at) {
        var previous = abyssalVisualAim(entity);
        if (at == null) {
            if (previous != null) entity.removeData(ABYSSAL_VISUAL_AIM);
        } else if (previous == null || previous.distanceToSqr(at) > .0025) entity.setData(ABYSSAL_VISUAL_AIM, at);
    }

    public static boolean marked(Entity entity) {
        return Boolean.TRUE.equals(entity.getExistingDataOrNull(REINCARNATED));
    }

    static void mark(Entity entity, boolean value) {
        if (value) entity.setData(REINCARNATED, true);
        else entity.removeData(REINCARNATED);
    }

    private GuardianAppearance() { }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        WitherPhaseProfile.register(bus);
        ReincarnatedSounds.EVENTS.register(bus);
    }

    static void restore(LivingEntity boss, GuardianEncounter encounter) {
        boolean clearAwakening = boss.isAlive();
        if (boss instanceof net.minecraft.world.entity.boss.wither.WitherBoss wither) {
            if (!GuardiansOfReality.ownsWitherEncounter(wither, encounter)) encounter = null;
            armor(boss, encounter != null && encounter.witherArmor);
            clearAwakening |= !RelicEnergy.DESTRUCTION.accepts(wither.level().dimension());
            // Keep the binding on a tracked awakened corpse until its death outro ends.
            if (encounter == null && (clearAwakening || started(wither) < 0))
                GuardiansOfReality.witherBar(wither, null);
        }
        if (encounter != null) {
            if (started(boss) != encounter.started) boss.setData(START, encounter.started);
            if (!encounter.ready && encounter.impact != null && boss.level().getGameTime() < awakeningEnd(boss)) {
                Vec3 anchor = encounter.origin.add(0, boss instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon ? -1.4 : -.2, 0);
                if (!anchor.equals(boss.getExistingDataOrNull(IMPACT_ANCHOR))) boss.setData(IMPACT_ANCHOR, anchor);
            } else if (boss.hasData(IMPACT_ANCHOR)) boss.removeData(IMPACT_ANCHOR);
        } else if (clearAwakening) {
            boss.removeData(START);
            if (boss.hasData(IMPACT_ANCHOR)) boss.removeData(IMPACT_ANCHOR);
            abyssalVisualAim(boss, null);
            if (boss.hasData(ABYSSAL_HUD)) boss.removeData(ABYSSAL_HUD);
        }
    }

    public static long started(LivingEntity boss) {
        Long start = boss.getExistingDataOrNull(START);
        return start == null ? -1L : start;
    }

    public static long awakeningEnd(LivingEntity boss) {
        return started(boss) + GuardianEncounter.AWAKENING_TICKS;
    }

    public static Vec3 impactAnchor(LivingEntity boss) {
        long now = boss.level().getGameTime();
        long start = started(boss);
        return boss.isAlive() && start >= 0 && now >= start && now < start + GuardianAwakening.DURATION
                ? boss.getExistingDataOrNull(IMPACT_ANCHOR) : null;
    }

    public static Combat combat(LivingEntity boss) {
        var state = boss.getExistingDataOrNull(COMBAT);
        return state == null ? Combat.NONE : state;
    }

    static void combat(LivingEntity boss, Combat state) {
        if (!combat(boss).equals(state)) boss.setData(COMBAT, state);
    }

    public static boolean reflectable(Entity entity) {
        return Boolean.TRUE.equals(entity.getExistingDataOrNull(REFLECTABLE));
    }

    static void reflectable(Entity entity, boolean value) {
        entity.setData(REFLECTABLE, value);
    }
}
