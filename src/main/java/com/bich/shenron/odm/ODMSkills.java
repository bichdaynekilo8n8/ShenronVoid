package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.odm.network.ReverseGripsPayload;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = ShenronMod.MODID)
final class ODMSkills extends SavedData {
    private static final TagKey<EntityType<?>> XP_TARGETS = TagKey.create(Registries.ENTITY_TYPE, OdmItems.id("odm_xp_targets"));
    private static final Factory<ODMSkills> FACTORY = new Factory<>(
            () -> new ODMSkills(new CompoundTag()), (tag, lookup) -> new ODMSkills(tag), null);
    private final CompoundTag players;

    enum Skill {
        TORPEDO_DASH("torpedo_dash", 300), REVERSE_GRIP("reverse_grips", 600);

        final String id;
        final int cost;

        Skill(String id, int cost) {
            this.id = id;
            this.cost = cost;
        }

        int mask() { return 1 << ordinal(); }
    }

    private ODMSkills(CompoundTag players) { this.players = players; }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        return players.copy();
    }

    private static ODMSkills get(ServerPlayer player) {
        return player.server.overworld().getDataStorage().computeIfAbsent(FACTORY, "shenronvoid_odm_skills");
    }

    private CompoundTag entry(ServerPlayer player) {
        return players.getCompound(player.getUUID().toString());
    }

    private void store(ServerPlayer player, CompoundTag entry) {
        players.put(player.getUUID().toString(), entry);
        setDirty();
    }

    static boolean active(ServerPlayer player, Skill skill) {
        return (get(player).entry(player).getInt("Active") & skill.mask()) != 0;
    }

    static void action(ServerPlayer player, Action packet) {
        if (!player.isAlive() || player.isSpectator()) return;
        Skill skill = null;
        for (Skill option : Skill.values()) {
            if (option.id.equals(packet.skill())) skill = option;
        }
        if (skill == null || packet.action() < 0 || packet.action() > 2) return;
        var data = get(player);
        var entry = data.entry(player);
        int mask = skill.mask();
        int unlocked = entry.getInt("Unlocked");
        int active = entry.getInt("Active");
        int xp = entry.getInt("XP");
        if (packet.action() == 0) {
            if ((unlocked & mask) != 0 || xp < skill.cost) return;
            entry.putInt("XP", xp - skill.cost);
            entry.putInt("Unlocked", unlocked | mask);
        } else if ((unlocked & mask) == 0) {
            return;
        }
        int updated = packet.action() == 2 ? active & ~mask : active | mask;
        if (active == updated && packet.action() != 0) return;
        entry.putInt("Active", updated);
        data.store(player, entry);
        sync(player, 0);
        if (skill == Skill.REVERSE_GRIP && active != updated && player.connection != null) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new ReverseGripsPayload(player.getUUID(), (updated & mask) != 0));
        }
    }

    static void sync(ServerPlayer player, int gained) {
        if (player.connection == null) return;
        var entry = get(player).entry(player);
        PacketDistributor.sendToPlayer(player, new State(entry.getInt("XP"), entry.getInt("Unlocked"), entry.getInt("Active"), gained));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onBladeKill(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)
                || !event.getSource().is(DamageTypes.PLAYER_ATTACK) || !event.getEntity().getType().is(XP_TARGETS)
                || !(BladeItem.isLoaded(player.getMainHandItem()) || BladeItem.isLoaded(player.getOffhandItem()))) return;
        int amount = Math.clamp(Math.round((25 + event.getEntity().getBbHeight() * 8) / 5) * 5, 5, 1000);
        awardXp(player, amount);
    }

    static void awardXp(ServerPlayer player, int amount) {
        if (amount <= 0) return;
        var data = get(player);
        var entry = data.entry(player);
        entry.putInt("XP", (int) Math.min(Integer.MAX_VALUE, (long) entry.getInt("XP") + amount));
        data.store(player, entry);
        sync(player, amount);
    }

    record Action(String skill, int action) implements CustomPacketPayload {
        static final Type<Action> TYPE = new Type<>(OdmItems.id("odm_skill_action"));
        static final StreamCodec<FriendlyByteBuf, Action> CODEC = StreamCodec.of(
                (buf, packet) -> { buf.writeUtf(packet.skill, 32); buf.writeByte(packet.action); },
                buf -> new Action(buf.readUtf(32), buf.readUnsignedByte()));
        @Override public Type<Action> type() { return TYPE; }
    }

    record State(int xp, int unlocked, int active, int gained) implements CustomPacketPayload {
        static final Type<State> TYPE = new Type<>(OdmItems.id("odm_skill_state"));
        static final State EMPTY = new State(0, 0, 0, 0);
        static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buf, packet) -> {
                    buf.writeVarInt(packet.xp);
                    buf.writeByte(packet.unlocked);
                    buf.writeByte(packet.active);
                    buf.writeVarInt(packet.gained);
                },
                buf -> new State(buf.readVarInt(), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readVarInt()));
        @Override public Type<State> type() { return TYPE; }
    }
}
