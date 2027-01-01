package com.bich.shenron.world.fracture;

import com.bich.shenron.world.ChunkAvailability;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

import static com.bich.shenron.world.fracture.FracturePacket.Kind.*;

/** Owns one airborne cast for the world's canonical relic. */
public final class RelicChannel {
    private static final int RANGE = 29;
    private static final int END_RANGE = 256;

    private record Target(UUID holder, UUID boss, int actor, InteractionHand hand, RelicEnergy energy, long since) {
        boolean matches(ServerPlayer player, LivingEntity entity, InteractionHand which) {
            return hand == which && holder.equals(player.getUUID()) && actor == entity.getId() && boss.equals(entity.getUUID());
        }
    }

    private static final class Cast {
        final UUID seal;
        final int mask;
        final ItemStack stack;
        RelicFlight.Sample core;
        boolean launched;

        Cast(UUID seal, int mask, ItemStack stack, Vec3 origin) {
            this.seal = seal;
            this.mask = mask;
            this.stack = stack;
            core = new RelicFlight.Sample(origin, Vec3.ZERO);
        }
    }

    private Target target;
    private Cast cast;
    private long nextScan, nextPreview;
    private int previousUser, nextStart;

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
            return preview != null && preview.kind() == RELIC_TARGET && preview.holderId() == user.getId()
                    && preview.offHand() == (hand == InteractionHand.OFF_HAND);
        }
        var data = FractureData.get(player.server);
        return data.channel.start(data, player, hand);
    }

    private boolean start(FractureData data, ServerPlayer player, InteractionHand hand) {
        long now = player.level().getGameTime();
        var stack = player.getItemInHand(hand);
        if (cast != null || previousUser == player.getId() && player.tickCount < nextStart || !eligible(data, player, stack))
            return false;
        previousUser = player.getId();
        nextStart = player.tickCount + 8;
        var energy = RelicEnergy.forRealm(player.level().dimension());
        var boss = select(data, player, energy);
        if (boss == null) {
            Vec3 at = player.position().add(0, player.getBbHeight() * .62, 0);
            FracturePacket.send(player, data,
                    new FracturePacket.Effect(GUARDIAN_DENIED, at, player.getId(), at, null, 1, now, 0, data.energyMask));
            return false;
        }
        target = new Target(player.getUUID(), boss.getUUID(), boss.getId(), hand, energy, now);
        cast = new Cast(data.seal, data.energyMask, stack, handPosition(player, hand));
        broadcast(player.serverLevel(), data, boss, player, RELIC_CHANNEL, false);
        return true;
    }

    private static Vec3 handPosition(ServerPlayer player, InteractionHand hand) {
        boolean right = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND);
        double yaw = Math.toRadians(player.getYRot());
        double side = right ? .37 : -.37;
        return player.getEyePosition().add(-Math.cos(yaw) * side, -.43, -Math.sin(yaw) * side)
                .add(player.getLookAngle().scale(.46));
    }

    private LivingEntity connected(FractureData data, ServerPlayer player) {
        if (cast == null || !target.holder.equals(player.getUUID()) || player.level().dimension() != target.energy.realm()
                || player.getItemInHand(target.hand) != cast.stack || data.energyMask != cast.mask
                || !cast.seal.equals(data.seal) || !eligible(data, player, cast.stack)) return null;
        return player.serverLevel().getEntity(target.boss) instanceof LivingEntity boss && boss.getId() == target.actor
                && valid(data, player, boss, target.energy) ? boss : null;
    }

    private void fly(MinecraftServer server, FractureData data, ServerPlayer holder, long now) {
        var boss = holder == null ? null : connected(data, holder);
        int age = (int)(now - target.since);
        if (boss == null || age < 0 || age >= RelicFlight.TIMEOUT) { clear(server, data, true); return; }
        var level = holder.serverLevel();
        if (RelicFlight.stage(age,false,GuardianAwakening.forEnergy(target.energy)) == RelicFlight.Stage.CHARGE) {
            cast.core = new RelicFlight.Sample(handPosition(holder, target.hand), Vec3.ZERO);
            return;
        }
        if (!cast.launched) {
            cast.launched = true;
            cast.core = new RelicFlight.Sample(handPosition(holder,target.hand),Vec3.ZERO);
        }
        var aim = boss instanceof EnderDragon dragon ? dragonBody(dragon)
                : boss.getBoundingBox().getCenter().add(0, boss.getBbHeight() * .08, 0);
        var before = cast.core.position();
        var next = RelicFlight.advance(target.energy, cast.core, aim, age);
        double arrival = arrival(boss, before, next.position());
        Vec3 until = before.lerp(next.position(), Math.min(1, arrival));
        if (!clearShot(level, holder, before, until)) { clear(server, data, true); return; }
        if (arrival <= 1) {
            cast.core = new RelicFlight.Sample(until, next.velocity());
            boolean success = GuardiansOfReality.begin(holder, boss, target.energy, data, until);
            clear(server, data, !success);
            if (!success) holder.displayClientMessage(Component.translatable("message.shenronvoid.guardian.unstable"), true);
            return;
        }
        cast.core = next;
        if (age == RelicFlight.CHARGE || age % RelicFlight.SAMPLE_INTERVAL == 0)
            broadcast(level, data, boss, holder, RELIC_CHANNEL, false);
    }

    private static Vec3 dragonBody(EnderDragon dragon) {
        for (var part:dragon.getSubEntities())
            if (part.name.equals("body")) return part.getBoundingBox().getCenter();
        return dragon.getBoundingBox().getCenter();
    }

    static double arrival(LivingEntity boss, Vec3 from, Vec3 to) {
        if (!(boss instanceof EnderDragon dragon)) return contact(boss, from, to);
        double time = Double.POSITIVE_INFINITY;
        for (var part : dragon.getSubEntities()) time = Math.min(time, contact(part, from, to));
        return time;
    }

    private static double contact(Entity shape, Vec3 from, Vec3 to) {
        Vec3 movement = shape.position().subtract(shape.xo, shape.yo, shape.zo);
        if (movement.lengthSqr() > 36) movement = Vec3.ZERO;
        return RelicFlight.contact(from, to, shape.getBoundingBox(), movement);
    }

    static boolean clearShot(ServerLevel level, Entity caster, Vec3 from, Vec3 to) {
        var box = new AABB(from,to).inflate(RelicFlight.CORE_RADIUS);
        var lo = BlockPos.containing(box.minX,box.minY,box.minZ);
        var hi = BlockPos.containing(box.maxX,box.maxY,box.maxZ);
        var border = level.getWorldBorder();
        if (level.isOutsideBuildHeight(lo) || level.isOutsideBuildHeight(hi)
                || box.minX < border.getMinX() || box.maxX > border.getMaxX()
                || box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()
                || !ChunkAvailability.hasChunks(level, lo,hi)) return false;
        for (var shape : level.getBlockCollisions(caster,box))
            for (var block : shape.toAabbs())
                if (RelicFlight.contact(from,to,block,Vec3.ZERO)<=1) return false;
        return true;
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
        if (level != null && cast != null) broadcast(level, data, boss, holder, RELIC_STOP, cancel);
        else if (holder != null && holder.level() == level)
            FracturePacket.send(holder, data, effect(boss, holder, RELIC_STOP, data.energyMask, level.getGameTime()));
        target = null;
        cast = null;
        nextScan = 0;
    }

    void tick(MinecraftServer server, FractureData data, long now) {
        var holder = data.holder == null ? null : server.getPlayerList().getPlayer(data.holder);
        if (cast != null) {
            fly(server, data, holder, now);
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
        boolean moving = kind != RELIC_TARGET && cast != null;
        if (moving) origin = cast.core.position();
        Vec3 motion = moving ? cast.core.velocity() : holder == null ? origin : holder.position();
        double proximity = holder != null && boss != null ? 1 - holder.distanceTo(boss) / (target.energy == RelicEnergy.ETERNITY ? END_RANGE : RANGE) : 0;
        float strength = kind == RELIC_TARGET ? (float)(.26 + .74 * Math.clamp(proximity, 0, 1))
                : kind == RELIC_STOP && !interrupted ? 0 : 1;
        int elapsed = moving ? (int)Math.clamp(now - target.since, kind == RELIC_STOP ? 1 : 0, RelicFlight.TIMEOUT) : 0;
        return new FracturePacket.Effect(kind, origin, target.actor, motion,
                target.energy, strength, !moving ? now : target.since, elapsed, mask, null,
                new FracturePacket.Link(target.boss, holder == null ? 0 : holder.getId(), target.hand == InteractionHand.OFF_HAND));
    }

    private void broadcast(ServerLevel level, FractureData data, Entity boss, ServerPlayer holder, FracturePacket.Kind kind, boolean interrupted) {
        var effect = effect(boss, holder, kind, data.energyMask, level.getGameTime(), interrupted);
        for (var viewer : level.players()) {
            if (kind==RELIC_STOP || viewer==holder || viewer.distanceToSqr(effect.origin())<160*160)
                FracturePacket.send(viewer,data,effect);
        }
    }

    void sync(ServerPlayer viewer, FractureData data, long now) {
        if (target == null || target.energy.realm() != viewer.level().dimension()) return;
        if (cast == null && !target.holder.equals(viewer.getUUID())) return;
        var boss = viewer.serverLevel().getEntity(target.boss);
        var holder = viewer.server.getPlayerList().getPlayer(target.holder);
        if (boss != null && holder != null)
            FracturePacket.send(viewer, data, effect(boss, holder, cast == null ? RELIC_TARGET : RELIC_CHANNEL, data.energyMask, now));
    }
}
