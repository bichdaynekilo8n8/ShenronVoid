package com.bich.shenron.world.fracture;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

import static com.bich.shenron.world.fracture.FracturePacket.Kind.*;

/** One transient use for the world's one sealed relic. No lock is written to either entity. */
public final class RelicChannel {
    public static final int DURATION = 200;
    private static final int RANGE = 29;
    private static final int END_RANGE = 256;
    private record Target(UUID holder, UUID boss, int actor, InteractionHand hand, RelicEnergy energy, long since) {
        boolean matches(ServerPlayer player, LivingEntity entity, InteractionHand which) {
            return hand == which && holder.equals(player.getUUID()) && actor == entity.getId() && boss.equals(entity.getUUID());
        }
    }
    private record Binding(Vec3 at, Vec3 velocity, UUID seal, int mask, ItemStack stack) { }

    private Target target;
    private Binding binding;
    private int held, lastUseTick;
    private long nextScan, nextPreview;
    private int previousUser, nextStart;

    public static boolean bound(Entity entity) { return anchor(entity) != null; }

    public static Vec3 anchor(Entity entity) {
        if (!(entity instanceof Warden || entity instanceof WitherBoss || entity instanceof EnderDragon)
                || !entity.isAlive()) return null;
        if (entity.level() instanceof ServerLevel level) {
            if (level.getServer().overworld() == null) return null;
            var state = FractureData.get(level.getServer()).channel;
            var t = state.target;
            if (state.binding == null || t == null || level.dimension() != t.energy.realm()
                    || t.actor != entity.getId() || !t.boss.equals(entity.getUUID())) return null;
            return state.binding.at;
        }
        var view = FracturePacket.clientLink(entity.level());
        return view != null && view.kind() == RELIC_CHANNEL && view.actorId() == entity.getId()
                && view.link().boss().equals(entity.getUUID()) ? view.origin() : null;
    }

    private static boolean eligible(FractureData data, ServerPlayer player, ItemStack stack) {
        return data.fractured && data.collected && data.returned && player.isAlive() && !player.isSpectator()
                && !player.isRemoved() && player.server.getPlayerList().getPlayer(player.getUUID()) == player
                && !data.parties.containsKey(player.getUUID()) && !data.returns.containsKey(player.getUUID())
                && stack.getCount() == 1 && RealityFracture.canonical(data, player, stack)
                && !stack.getOrDefault(RelicComponents.VEILED.get(), false)
                && stack.getOrDefault(RelicComponents.ENERGY.get(), 0) == data.energyMask
                && RealityFracture.carriedRelic(data, player) == stack;
    }

    static boolean inRange(RelicEnergy energy, double distanceSqr) {
        int radius = energy == RelicEnergy.ETERNITY ? END_RANGE : RANGE;
        return distanceSqr <= radius * radius;
    }

    private static boolean valid(FractureData data, ServerPlayer player, LivingEntity boss, RelicEnergy energy) {
        return GuardiansOfReality.participating(player, boss) && GuardiansOfReality.source(boss) == energy
                && inRange(energy, player.distanceToSqr(boss)) && !boss.isPassenger()
                && GuardianAppearance.started(boss) < 0 && GuardiansOfReality.rejection(boss, energy, data) == null;
    }

    // A direct aim wins among nearby candidates. Outside the reticle distance dominates.
    static double score(Vec3 eye, Vec3 look, Vec3 center, double distance, boolean aimed) {
        return distance + 3 * (1 - center.subtract(eye).normalize().dot(look)) - (aimed ? RANGE : 0);
    }

    private LivingEntity select(FractureData data, ServerPlayer player, RelicEnergy energy) {
        var level = player.serverLevel();
        if (energy == null || energy.present(data.energyMask) || data.essences.containsKey(energy)
                || GuardiansOfReality.busy(data, energy)) return null;
        if (energy == RelicEnergy.ETERNITY) {
            var fight = level.getDragonFight();
            UUID uuid = fight == null ? null : fight.getDragonUUID();
            return uuid != null && level.getEntity(uuid) instanceof EnderDragon dragon && valid(data, player, dragon, energy)
                    ? dragon : null;
        }
        var eye = player.getEyePosition();
        var look = player.getLookAngle();
        var end = eye.add(look.scale(RANGE));
        var box = player.getBoundingBox().inflate(RANGE);
        LivingEntity best = null;
        double lowest = Double.POSITIVE_INFINITY;
        for (var boss : level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e instanceof Warden || e instanceof WitherBoss)) {
            if (!valid(data, player, boss, energy)) continue;
            var bounds = boss.getBoundingBox();
            double candidate = score(eye, look, bounds.getCenter(), player.distanceTo(boss),
                    bounds.contains(eye) || bounds.clip(eye, end).isPresent());
            if (target != null && target.boss.equals(boss.getUUID())) candidate -= .65;
            if (candidate < lowest) { lowest = candidate; best = boss; }
        }
        return best;
    }

    public static boolean use(Player user, InteractionHand hand) {
        if (user.isUsingItem()) return false;
        if (!(user instanceof ServerPlayer player)) {
            var preview = FracturePacket.clientLink(user.level());
            if (preview == null || preview.kind() != RELIC_TARGET || preview.holderId() != user.getId()
                    || preview.offHand() != (hand == InteractionHand.OFF_HAND)) return false;
            user.startUsingItem(hand);
            return true;
        }
        var data = FractureData.get(player.server);
        return data.channel.start(data, player, hand);
    }

    private boolean start(FractureData data, ServerPlayer player, InteractionHand hand) {
        long now = player.level().getGameTime();
        var stack = player.getItemInHand(hand);
        if (binding != null || previousUser == player.getId() && player.tickCount < nextStart || !eligible(data, player, stack)) return false;
        previousUser = player.getId();
        nextStart = player.tickCount + 5;
        var energy = RelicEnergy.forRealm(player.level().dimension());
        var boss = select(data, player, energy);
        if (boss == null) {
            Vec3 at = player.position().add(0, player.getBbHeight() * .62, 0);
            FracturePacket.send(player, data,
                    new FracturePacket.Effect(GUARDIAN_DENIED, at, player.getId(), at, null, 1, now, 0, data.energyMask));
            return false;
        }
        player.startUsingItem(hand);
        if (!player.isUsingItem() || player.getUseItem() != stack) return false;
        target = new Target(player.getUUID(), boss.getUUID(), boss.getId(), hand, energy, now);
        binding = new Binding(boss.position(), boss.getDeltaMovement(), data.seal, data.energyMask, stack);
        held = 0;
        lastUseTick = player.tickCount - 1;
        boss.setDeltaMovement(Vec3.ZERO);
        broadcast(player.serverLevel(), data, boss, player, RELIC_CHANNEL, false);
        return true;
    }

    private LivingEntity connected(FractureData data, ServerPlayer player) {
        if (binding == null || !target.holder.equals(player.getUUID()) || player.level().dimension() != target.energy.realm()
                || !player.isUsingItem() || player.getUsedItemHand() != target.hand || player.getUseItem() != binding.stack
                || player.getItemInHand(target.hand) != binding.stack || data.energyMask != binding.mask
                || !binding.seal.equals(data.seal) || !eligible(data, player, binding.stack)) return null;
        return player.serverLevel().getEntity(target.boss) instanceof LivingEntity boss && boss.getId() == target.actor
                && valid(data, player, boss, target.energy) ? boss : null;
    }

    public static void advance(ServerPlayer player, int remaining) {
        var data = FractureData.get(player.server);
        var state = data.channel;
        if (state.binding == null || !state.target.holder.equals(player.getUUID())) {
            player.stopUsingItem();
            return;
        }
        if (state.connected(data, player) == null || remaining != DURATION - state.held
                || player.tickCount <= state.lastUseTick) {
            state.clear(player.server, data, true);
            return;
        }
        state.lastUseTick = player.tickCount;
        state.held++;
    }

    public static void finish(ServerPlayer player) {
        var data = FractureData.get(player.server);
        var state = data.channel;
        if (state.binding == null || !state.target.holder.equals(player.getUUID())) return;
        var boss = state.connected(data, player);
        var t = state.target;
        boolean success = boss != null && state.held == DURATION && player.tickCount == state.lastUseTick
                && GuardiansOfReality.begin(player, t.hand, boss, t.energy, data);
        state.clear(player.server, data, !success);
        if (!success) player.displayClientMessage(Component.translatable("message.shenronvoid.guardian.unstable"), true);
    }

    public static void release(ServerPlayer player) {
        var state = FractureData.get(player.server).channel;
        if (state.binding != null && state.target.holder.equals(player.getUUID())) state.leave(player);
    }

    void leave(Entity actor) {
        if (target == null || !(actor.level() instanceof ServerLevel level)
                || !(actor.getUUID().equals(target.holder) || actor.getUUID().equals(target.boss))) return;
        clear(level.getServer(), FractureData.get(level.getServer()), true);
    }

    private void clear(MinecraftServer server, FractureData data, boolean cancel) {
        var level = server.getLevel(target.energy.realm());
        var holder = server.getPlayerList().getPlayer(target.holder);
        var boss = level == null ? null : level.getEntity(target.boss);
        var previous = binding;
        binding = null;
        if (level != null && previous != null) broadcast(level, data, boss, holder, RELIC_STOP, cancel);
        else if (holder != null && holder.level() == level)
            FracturePacket.send(holder, data, effect(boss, holder, RELIC_STOP, data.energyMask, level.getGameTime()));
        target = null;
        nextScan = 0;
        if (previous == null || !cancel) return;
        if (boss != null && boss.isAlive() && !boss.isRemoved()) boss.setDeltaMovement(previous.velocity);
        if (holder != null && holder.getUseItem() == previous.stack) holder.stopUsingItem();
    }

    void tick(MinecraftServer server, FractureData data, long now) {
        var holder = data.holder == null ? null : server.getPlayerList().getPlayer(data.holder);
        if (binding != null) {
            if (holder == null || connected(data, holder) == null || now > target.since + DURATION + 1)
                clear(server, data, true);
            return;
        }
        if (target == null && now < nextScan) return;
        InteractionHand hand = holder != null && RealityFracture.isRelic(holder.getMainHandItem())
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (holder == null || !eligible(data, holder, holder.getItemInHand(hand))) {
            if (target != null) clear(server, data, true);
            return;
        }
        var energy = RelicEnergy.forRealm(holder.level().dimension());
        if (target != null && (energy != target.energy || hand != target.hand || !target.holder.equals(data.holder)))
            clear(server, data, true);
        if (now < nextScan) return;
        nextScan = now + 5;
        var boss = select(data, holder, energy);
        if (boss == null) {
            if (target != null) clear(server, data, true);
            return;
        }
        if (target == null || !target.matches(holder, boss, hand)) {
            target = new Target(holder.getUUID(), boss.getUUID(), boss.getId(), hand, energy, now);
            holder.displayClientMessage(Component.translatable("message.shenronvoid.guardian.detected", energy.displayName()), true);
            nextPreview = now;
        }
        if (now >= nextPreview) {
            nextPreview = now + 20;
            FracturePacket.send(holder, data, effect(boss, holder, RELIC_TARGET, data.energyMask, now));
        }
    }

    private FracturePacket.Effect effect(Entity boss, ServerPlayer holder, FracturePacket.Kind kind, int mask, long now) {
        return effect(boss, holder, kind, mask, now, false);
    }

    private FracturePacket.Effect effect(Entity boss, ServerPlayer holder, FracturePacket.Kind kind, int mask, long now, boolean interrupted) {
        Vec3 origin = boss == null ? Vec3.ZERO : boss.position();
        return new FracturePacket.Effect(kind, origin, target.actor, holder == null ? origin : holder.position(),
                // A completed stop has zero recoil. Interrupted stops still use the existing packet layout.
                target.energy, kind == RELIC_STOP && !interrupted ? 0 : 1, kind == RELIC_TARGET ? now : target.since,
                kind == RELIC_CHANNEL ? (int)Math.clamp(now - target.since, 0, DURATION) : 0, mask, null,
                new FracturePacket.Link(target.boss, holder == null ? 0 : holder.getId(), target.hand == InteractionHand.OFF_HAND));
    }

    private void broadcast(ServerLevel level, FractureData data, Entity boss, ServerPlayer holder, FracturePacket.Kind kind, boolean interrupted) {
        var effect = effect(boss, holder, kind, data.energyMask, level.getGameTime(), interrupted);
        for (var viewer : level.players()) FracturePacket.send(viewer, data, effect);
    }

    void sync(ServerPlayer viewer, FractureData data, long now) {
        if (target == null || target.energy.realm() != viewer.level().dimension()) return;
        if (binding == null && !target.holder.equals(viewer.getUUID())) return;
        var boss = viewer.serverLevel().getEntity(target.boss);
        var holder = viewer.server.getPlayerList().getPlayer(target.holder);
        if (boss != null && holder != null)
            FracturePacket.send(viewer, data, effect(boss, holder, binding == null ? RELIC_TARGET : RELIC_CHANNEL, data.energyMask, now));
    }
}
