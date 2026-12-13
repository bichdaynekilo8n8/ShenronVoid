package com.bich.shenron.combat;

import com.bich.shenron.command.ForceSkillTest;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.odm.ODMFlight;
import com.bich.shenron.odm.ServerHookTracker;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.temporal.TemporalDominion;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

import static com.bich.shenron.combat.AbsoluteCommandRules.*;
import static com.bich.shenron.combat.AbsoluteCommandVisualPacket.Stage;

/** Skill 34 uses the server world clock for orders, verdicts and persisted health leases. */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronAbsoluteCommand {
    private static final ResourceLocation MODIFIER = ResourceLocation.fromNamespaceAndPath("shenronvoid", "absolute_command_health");
    private static final String ESCROW = "ShenronAbsoluteCommandHealth", READY_AT = "ShenronAbsoluteCommandReadyAt";
    private static final Map<MinecraftServer, Map<UUID, Cast>> CASTS = new WeakHashMap<>();

    private ShenronAbsoluteCommand() { }

    private static final class Subject {
        final Review review = new Review();
        Vec3 accepted = Vec3.ZERO;
        long forcedUntil;
        double selfTravel;
        boolean grounded, jumped, exemptHeight, selfLevitation, detached;

        void reset(ServerPlayer player) {
            accepted = Vec3.ZERO;
            grounded = player.onGround();
            jumped = false;
            selfTravel = 0;
        }
    }

    private static final class Cast {
        final UUID owner;
        final ResourceKey<Level> dimension;
        final long enforcement, verdict, end;
        final Vec3 origin;
        final int entityId, layout, command;
        final boolean altar;
        final Map<UUID, Subject> subjects = new HashMap<>();
        Phase phase = Phase.PREPARATION;

        Cast(ShenronBossEntity boss, long tick, List<ServerPlayer> players) {
            owner = boss.getUUID();
            dimension = boss.level().dimension();
            enforcement = tick + PREPARATION_TICKS;
            verdict = enforcement + ENFORCEMENT_TICKS;
            end = verdict + VERDICT_TICKS;
            origin = boss.position();
            entityId = boss.getId();
            altar = AltarEncounter.bound(boss);
            layout = altar ? AltarEncounter.layout(boss) : -1;
            List<Integer> feasible = new ArrayList<>(COMMAND_COUNT);
            for (int i = 0; i < COMMAND_COUNT; i++) {
                int candidate = i;
                if (players.stream().allMatch(p -> feasible(p, origin.y, candidate))) feasible.add(i);
            }
            // Unequipping can always be completed during preparation.
            command = feasible.get(boss.getRandom().nextInt(feasible.size()));
            for (var player : players) subjects.put(player.getUUID(), new Subject());
        }

        int remaining(long now) {
            long deadline = switch (phase) {
                case PREPARATION -> enforcement;
                case ENFORCEMENT -> verdict;
                default -> end;
            };
            return phase.remaining(deadline, now);
        }

        AbsoluteCommandVisualPacket field(ServerLevel level, Stage stage, int ticks) {
            return new AbsoluteCommandVisualPacket(dimension.location(), owner, entityId, stage, origin,
                    level.getGameTime(), ticks, layout, AbsoluteCommandPacket.nextSerial());
        }
    }

    private static long now(MinecraftServer server) { return server.overworld().getGameTime(); }

    private static Map<UUID, Cast> casts(MinecraftServer server) { return CASTS.getOrDefault(server, Map.of()); }

    private static Cast own(ShenronBossEntity boss) {
        return boss.level().isClientSide || boss.getServer() == null ? null : casts(boss.getServer()).get(boss.getUUID());
    }

    public static boolean casting(ShenronBossEntity boss) { return own(boss) != null; }

    public static int remaining(ShenronBossEntity boss) {
        Cast cast = own(boss);
        return cast == null ? 0 : (int) Math.max(0, cast.end - now(boss.getServer()));
    }

    private static boolean eligible(ShenronBossEntity boss, ServerPlayer player) {
        return player.level() == boss.level() && player.isAlive() && !player.isCreative() && !player.isSpectator()
                && !boss.isAlliedTo(player) && !player.isAlliedTo(boss) && AltarEncounter.affects(boss, player);
    }

    private static List<ServerPlayer> candidates(ShenronBossEntity boss) {
        var level = (ServerLevel) boss.level();
        var data = AbsoluteCommandData.get(level.getServer());
        return level.players().stream().filter(p -> eligible(boss, p)
                && !ShenronStunHandler.isStunned(p) && TemporalDominion.rate(p) > 0
                && inside(p.getX() - boss.getX(), p.getZ() - boss.getZ())
                && !data.leases.containsKey(p.getUUID()) && !data.pendingVerdicts.containsKey(p.getUUID())
                && casts(level.getServer()).values().stream().noneMatch(c -> c.subjects.containsKey(p.getUUID()))).toList();
    }

    public static boolean canStart(ShenronBossEntity boss) {
        if (!(boss.level() instanceof ServerLevel level) || boss.isShadowClone() || boss.isFinalRage()
                || !TemporalDominion.valid(boss) || casting(boss)) return false;
        if (ForceSkillTest.active(boss)) return true;
        long tick = now(level.getServer());
        return tick >= boss.getPersistentData().getLong(READY_AT) && boss.getHealth() >= boss.getMaxHealth() * .5F
                && !AbsoluteCommandData.get(level.getServer()).pending(boss.getUUID(), tick) && !candidates(boss).isEmpty();
    }

    public static boolean begin(ShenronBossEntity boss) {
        if (!canStart(boss)) return false;
        ServerLevel level = (ServerLevel) boss.level();
        long tick = now(level.getServer());
        var players = candidates(boss);
        if (players.isEmpty() && !ForceSkillTest.active(boss)) return false;
        var cast = new Cast(boss, tick, players);
        CASTS.computeIfAbsent(level.getServer(), ignored -> new HashMap<>()).put(cast.owner, cast);
        boss.getPersistentData().putLong(READY_AT, cast.end + COOLDOWN_TICKS);
        boss.setAbsoluteCommandStart(level.getGameTime());
        for (var player : players) {
            send(player, cast, PREPARATION_TICKS, AbsoluteCommandPacket.PREPARATION, false);
            showSubject(player, Stage.PREPARE_SUBJECT, PREPARATION_TICKS);
            sound(player, ModSounds.SOVEREIGN_CHARGE.get(), .64F, .80F);
        }
        field(level.getServer(), cast, Stage.FIELD, PREPARATION_TICKS);
        boss.cancelComboAttack();
        boss.getNavigation().stop();
        return true;
    }

    private static boolean feasible(ServerPlayer player, double originY, int command) {
        return switch (command) {
            case 3 -> player.onGround() && !unsteady(player);
            case 6 -> !unsteady(player) && walkSpace(player);
            case 8 -> player.getY() >= originY - HEIGHT_TOLERANCE;
            case 9 -> player.getY() <= originY + HEIGHT_TOLERANCE;
            default -> true;
        };
    }

    private static boolean walkSpace(ServerPlayer player) {
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            var space = player.getBoundingBox().move(.65 * Math.cos(angle), 0, .65 * Math.sin(angle));
            if (player.level().noCollision(player, space) && !player.level().containsAnyLiquid(space)
                    && !player.level().noCollision(player, space.move(0, -.28, 0))) return true;
        }
        return false;
    }

    private static boolean unsteady(ServerPlayer player) {
        return player.isPassenger() || player.isInWater() || player.isInLava() || player.isInPowderSnow;
    }

    private static boolean weapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        if (item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem || item instanceof MaceItem
                || item instanceof ProjectileWeaponItem || stack.is(Tags.Items.MELEE_WEAPON_TOOLS)
                || stack.is(Tags.Items.RANGED_WEAPON_TOOLS) || stack.canPerformAction(ItemAbilities.SWORD_SWEEP)) return true;
        boolean[] armed = {false};
        stack.getAttributeModifiers().forEach(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ATTACK_DAMAGE) && modifier.amount() > 0) armed[0] = true;
        });
        if (!armed[0]) stack.getAttributeModifiers().forEach(EquipmentSlot.OFFHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ATTACK_DAMAGE) && modifier.amount() > 0) armed[0] = true;
        });
        return armed[0];
    }

    private static boolean shield(ItemStack item) { return item.canPerformAction(ItemAbilities.SHIELD_BLOCK); }

    private static boolean consuming(ItemStack item) {
        return item.getUseAnimation() == UseAnim.EAT || item.getUseAnimation() == UseAnim.DRINK;
    }

    private static boolean lookingAt(ServerPlayer player, ShenronBossEntity boss) {
        Vec3 eye = player.getEyePosition();
        var box = boss.getBoundingBox().inflate(.25);
        if (box.contains(eye)) return true;
        var hit = box.clip(eye, eye.add(player.getViewVector(1).scale(player.distanceTo(boss) + boss.getBbHeight() + 2)));
        return hit.isPresent() && player.level().clip(new ClipContext(eye, hit.get(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    private static boolean flying(ServerPlayer p, Subject subject, boolean forced) {
        if (forced) return false;
        if (p.getAbilities().flying || p.isFallFlying() || ODMFlight.controlling(p)
                || !p.onGround() && ServerHookTracker.hasActiveHook(p.getUUID())) return true;
        if (p.hasEffect(MobEffects.LEVITATION)) return subject.selfLevitation;
        return p.isPassenger() && p.getRootVehicle().getControllingPassenger() == p
                && (p.getRootVehicle() instanceof FlyingMob || p.getRootVehicle().isNoGravity()
                    || p.getRootVehicle() instanceof LivingEntity rider && rider.isFallFlying());
    }

    private static void inspect(Cast cast, Subject subject, ServerPlayer p, ShenronBossEntity boss, long tick) {
        if (subject.review.violated()) return;
        boolean canAct = !ShenronStunHandler.isStunned(p) && TemporalDominion.rate(p) > 0;
        boolean forced = tick < subject.forcedUntil || !canAct
                || p.hasEffect(MobEffects.LEVITATION) && !subject.selfLevitation;
        boolean steady = !forced && !unsteady(p);
        boolean moved = steady && (subject.accepted.horizontalDistanceSqr() > .0004 || subject.jumped);
        if (!steady) subject.selfTravel = 0;
        if (steady) subject.selfTravel += subject.accepted.horizontalDistance();
        if (forced) subject.exemptHeight = true;
        else if (moved) subject.exemptHeight = false;
        boolean suspended = switch (cast.command) {
            case 3 -> !steady;
            case 6 -> !steady || !p.onGround() || !walkSpace(p);
            case 8, 9 -> !steady || !p.onGround() || subject.exemptHeight;
            default -> forced;
        };
        var use = p.getUseItem();
        subject.review.sample(cast.command, new Evidence(canAct && cast.command == 0 && (weapon(p.getMainHandItem()) || weapon(p.getOffhandItem())),
                cast.command == 1 && lookingAt(p, boss), canAct && cast.command == 2 && (p.isBlocking() || p.isUsingItem() && shield(use)),
                cast.command == 3 ? subject.selfTravel > .09 || subject.jumped : moved,
                cast.command == 4 && flying(p, subject, forced), canAct && cast.command == 5 && p.isUsingItem() && consuming(use),
                false, p.getY() - cast.origin.y, suspended));
        subject.accepted = Vec3.ZERO;
        subject.jumped = false;
        subject.grounded = p.onGround();
        if (subject.review.violated()) notifyViolation(p, cast, tick);
    }

    private static Cast assigned(ServerPlayer player) {
        for (var cast : casts(player.getServer()).values()) if (cast.subjects.containsKey(player.getUUID())) return cast;
        return null;
    }

    private static boolean enforcing(Cast cast, ServerPlayer player, long tick) {
        if (cast == null || cast.phase != Phase.ENFORCEMENT || tick < cast.enforcement || tick >= cast.verdict
                || !cast.dimension.equals(player.level().dimension())) return false;
        var subject = cast.subjects.get(player.getUUID());
        return !subject.detached && !subject.review.violated() && player.isAlive() && !player.isCreative() && !player.isSpectator();
    }

    /** Called after vanilla validates and accepts a movement packet. Server-only motion never supplies movement evidence. */
    public static void acceptedMotion(ServerPlayer player, Vec3 delta) {
        Cast cast = assigned(player);
        if (cast == null || cast.command != 3 && cast.command != 6 && cast.command != 8 && cast.command != 9
                || !enforcing(cast, player, now(player.getServer()))) return;
        var subject = cast.subjects.get(player.getUUID());
        if (now(player.getServer()) < subject.forcedUntil || delta.lengthSqr() > 4 || unsteady(player)) return;
        subject.accepted = subject.accepted.add(delta);
        subject.jumped |= subject.grounded && delta.y > .15 && !player.onGround();
    }

    public static void forcedMotion(ServerPlayer player, int grace) {
        Cast cast = assigned(player);
        if (cast == null || cast.phase == Phase.VERDICT) return;
        var subject = cast.subjects.get(player.getUUID());
        subject.forcedUntil = Math.max(subject.forcedUntil, now(player.getServer()) + grace);
        subject.exemptHeight = true;
        subject.reset(player);
    }

    private static void action(ServerPlayer player, int order) {
        var cast = assigned(player);
        if (cast == null || cast.command != order) return;
        long tick = now(player.getServer());
        if (!enforcing(cast, player, tick)) return;
        cast.subjects.get(player.getUUID()).review.latch();
        notifyViolation(player, cast, tick);
    }

    /** Records the accepted start of a custom player attack, never its delayed damage. */
    public static void playerAttack(ServerPlayer player) { action(player, 7); }

    private static void notifyViolation(ServerPlayer player, Cast cast, long tick) {
        send(player, cast, cast.remaining(tick), AbsoluteCommandPacket.ENFORCEMENT, true);
        showSubject(player, Stage.VIOLATED, cast.remaining(tick));
        sound(player, ModSounds.SOVEREIGN_FRACTURE.get(), .30F, 1.14F);
    }

    private static void sound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        player.playNotifySound(sound, SoundSource.HOSTILE, volume, pitch);
    }

    private static void field(MinecraftServer server, Cast cast, Stage stage, int ticks) {
        ServerLevel level = server.getLevel(cast.dimension);
        if (level != null) PacketDistributor.sendToPlayersInDimension(level, cast.field(level, stage, ticks));
    }

    private static void send(ServerPlayer p, Cast c, int ticks, int stage, boolean violated) {
        hud(p, c.owner, c.command, ticks, stage, violated);
        if (stage == AbsoluteCommandPacket.CLEAR) showSubject(p, Stage.CLEAR_SUBJECT, 0);
        if (stage == AbsoluteCommandPacket.OBEYED) showSubject(p, Stage.OBEYED, VERDICT_TICKS);
    }

    private static void hud(ServerPlayer p, UUID owner, int command, int ticks, int stage, boolean violated) {
        PacketDistributor.sendToPlayer(p, AbsoluteCommandPacket.cue(p, owner, command, ticks, stage, violated));
    }

    private static AbsoluteCommandVisualPacket subjectCue(ServerPlayer p, Stage stage, int ticks) {
        return AbsoluteCommandVisualPacket.at(p, stage, p.position(), ticks, -1);
    }

    private static void showSubject(ServerPlayer p, Stage stage, int ticks) {
        var visual = subjectCue(p, stage, ticks);
        PacketDistributor.sendToPlayer(p, visual);
        PacketDistributor.sendToPlayersTrackingEntity(p, visual);
    }

    private static void clearField(MinecraftServer server, Cast cast) {
        for (UUID id : cast.subjects.keySet()) {
            var player = server.getPlayerList().getPlayer(id);
            if (player == null) continue;
            if (cast.phase != Phase.VERDICT) send(player, cast, 0, AbsoluteCommandPacket.CLEAR, false);
            else {
                var lease = AbsoluteCommandData.get(server).leases.get(id);
                if (lease != null && lease.owner().equals(cast.owner)) syncLease(player, lease, now(server));
            }
        }
        field(server, cast, Stage.CANCEL_FIELD, 0);
    }

    public static void abort(ShenronBossEntity boss) {
        var server = boss.getServer();
        if (server == null || !casting(boss)) return;
        var cast = casts(server).remove(boss.getUUID());
        boss.setAbsoluteCommandStart(-1);
        boss.getPersistentData().putLong(READY_AT, now(server) + COOLDOWN_TICKS);
        clearField(server, cast);
    }

    private static void punish(ServerPlayer p, UUID owner, boolean altar, long tick, int command, boolean verdict) {
        var data = AbsoluteCommandData.get(p.getServer());
        var max = p.getAttribute(Attributes.MAX_HEALTH);
        if (!p.isAlive() || p.isCreative() || p.isSpectator() || max == null || data.leases.containsKey(p.getUUID())) return;
        if (altar && !AltarEncounter.activeFor(p, owner)) return;
        max.removeModifier(MODIFIER);
        float health = p.getHealth(), taken = healthEscrow(p.getMaxHealth(), health);
        max.addPermanentModifier(new AttributeModifier(MODIFIER, -.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        p.setHealth(Math.clamp(health - taken, Math.min(1, Math.min(health, p.getMaxHealth())), p.getMaxHealth()));
        float escrow = Math.max(0, health - p.getHealth());
        p.getPersistentData().putFloat(ESCROW, escrow);
        data.put(p.getUUID(), new AbsoluteCommandData.Lease(owner, tick + PENALTY_TICKS, escrow, altar));
        hud(p, owner, command, verdict ? VERDICT_TICKS : PENALTY_TICKS,
                verdict ? AbsoluteCommandPacket.FAILED_VERDICT : AbsoluteCommandPacket.SEALED, true);
        showSubject(p, Stage.SEALED, PENALTY_TICKS);
        sound(p, ModSounds.SOVEREIGN_ARMOR_LOCK.get(), .70F, .78F);
    }

    private static void restore(ServerPlayer p, boolean heal) {
        var lease = AbsoluteCommandData.get(p.getServer()).remove(p.getUUID());
        var attr = p.getAttribute(Attributes.MAX_HEALTH);
        boolean applied = attr != null && attr.getModifier(MODIFIER) != null;
        if (applied) attr.removeModifier(MODIFIER);
        var saved = p.getPersistentData();
        float escrow = saved.contains(ESCROW) ? saved.getFloat(ESCROW) : lease == null ? 0 : lease.health();
        saved.remove(ESCROW);
        if (heal && p.isAlive() && applied && Float.isFinite(escrow)) {
            p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + Math.max(0, escrow)));
            sound(p, ModSounds.SOVEREIGN_RELEASE.get(), .63F, 1.20F);
            if (lease != null) hud(p, lease.owner(), -1, 45, AbsoluteCommandPacket.RESTORED, false);
            showSubject(p, Stage.RESTORED, 20);
        } else if (lease != null || applied) {
            if (lease != null) hud(p, lease.owner(), -1, 0, AbsoluteCommandPacket.CLEAR, false);
            showSubject(p, Stage.CLEAR_SUBJECT, 0);
        }
    }

    private static void reconcile(ServerPlayer p) {
        var data = AbsoluteCommandData.get(p.getServer());
        long tick = now(p.getServer());
        var lease = data.leases.get(p.getUUID());
        if (lease == null || tick >= lease.end() || lease.altar() && !AltarEncounter.activeFor(p, lease.owner())) {
            restore(p, true);
            UUID pending = data.takeVerdict(p.getUUID());
            if (pending != null) punish(p, pending, false, tick, -1, false);
            return;
        }
        var attr = p.getAttribute(Attributes.MAX_HEALTH);
        if (attr != null && attr.getModifier(MODIFIER) == null) {
            float health = p.getHealth();
            attr.addPermanentModifier(new AttributeModifier(MODIFIER, -.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            p.setHealth(Math.clamp(health - lease.health(), Math.min(1, Math.min(health, p.getMaxHealth())), p.getMaxHealth()));
            p.getPersistentData().putFloat(ESCROW, Math.max(0, health - p.getHealth()));
        }
        syncLease(p, lease, tick);
        showSubject(p, Stage.SEALED, lease.remaining(tick));
    }

    private static void syncLease(ServerPlayer p, AbsoluteCommandData.Lease lease, long tick) {
        hud(p, lease.owner(), -1, lease.remaining(tick), AbsoluteCommandPacket.SEALED, true);
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        long tick = now(server);
        var data = AbsoluteCommandData.get(server);
        for (var player : server.getPlayerList().getPlayers()) {
            var lease = data.leases.get(player.getUUID());
            if (lease == null) continue;
            if (!player.isAlive()) restore(player, false);
            else if (tick >= lease.end() || lease.altar() && !AltarEncounter.activeFor(player, lease.owner())) restore(player, true);
            else if (tick >= lease.end() - PENALTY_TICKS + VERDICT_TICKS && tick % 20 == 0) syncLease(player, lease, tick);
        }
        var casts = CASTS.get(server);
        if (casts == null) return;
        for (Cast cast : List.copyOf(casts.values())) {
            var level = server.getLevel(cast.dimension);
            if (level == null || !(level.getEntity(cast.owner) instanceof ShenronBossEntity boss) || !TemporalDominion.valid(boss)) {
                casts.remove(cast.owner);
                if (level != null && level.getEntity(cast.owner) instanceof ShenronBossEntity invalid) {
                    invalid.setAbsoluteCommandStart(-1);
                    invalid.getPersistentData().putLong(READY_AT, tick + COOLDOWN_TICKS);
                }
                clearField(server, cast);
                continue;
            }
            if (tick >= cast.end) {
                casts.remove(cast.owner);
                boss.setAbsoluteCommandStart(-1);
                for (UUID id : cast.subjects.keySet()) {
                    var player = server.getPlayerList().getPlayer(id);
                    var lease = data.leases.get(id);
                    if (player != null && lease != null && lease.owner().equals(cast.owner)) syncLease(player, lease, tick);
                }
            } else if (tick >= cast.verdict) {
                if (cast.phase != Phase.VERDICT) verdict(server, boss, cast, data, tick);
            } else if (tick >= cast.enforcement) {
                if (cast.phase == Phase.PREPARATION) enforce(server, boss, cast, tick);
                for (var entry : cast.subjects.entrySet()) {
                    var player = server.getPlayerList().getPlayer(entry.getKey());
                    var subject = entry.getValue();
                    if (player == null || subject.detached) continue;
                    if (eligible(boss, player)) inspect(cast, subject, player, boss, tick);
                    else detach(player, true);
                }
            }
        }
        if (casts.isEmpty()) CASTS.remove(server);
    }

    private static void enforce(MinecraftServer server, ShenronBossEntity boss, Cast cast, long tick) {
        cast.phase = Phase.ENFORCEMENT;
        field(server, cast, Stage.ENFORCEMENT_FIELD, cast.remaining(tick));
        for (var entry : cast.subjects.entrySet()) {
            var player = server.getPlayerList().getPlayer(entry.getKey());
            var subject = entry.getValue();
            if (player == null || subject.detached || !eligible(boss, player)) continue;
            subject.reset(player);
            send(player, cast, cast.remaining(tick), AbsoluteCommandPacket.ENFORCEMENT, false);
            showSubject(player, Stage.ORDER, cast.remaining(tick));
            sound(player, ModSounds.SOVEREIGN_HEARTBEAT.get(), .54F, .86F);
        }
    }

    private static void verdict(MinecraftServer server, ShenronBossEntity boss, Cast cast, AbsoluteCommandData data, long tick) {
        cast.phase = Phase.VERDICT;
        field(server, cast, Stage.VERDICT, cast.remaining(tick));
        for (var entry : cast.subjects.entrySet()) {
            var player = server.getPlayerList().getPlayer(entry.getKey());
            boolean violated = entry.getValue().review.violated();
            if (player == null) {
                if (violated && !cast.altar) data.queueVerdict(entry.getKey(), cast.owner);
            } else if (eligible(boss, player) || !cast.altar && player.isAlive() && !player.isCreative()
                    && !player.isSpectator() && !boss.isAlliedTo(player) && !player.isAlliedTo(boss)) {
                if (violated) punish(player, cast.owner, cast.altar, tick, cast.command, true);
                else if (!entry.getValue().detached) {
                    send(player, cast, cast.remaining(tick), AbsoluteCommandPacket.OBEYED, false);
                    sound(player, ModSounds.SOVEREIGN_RELEASE.get(), .37F, 1.37F);
                }
            } else send(player, cast, 0, AbsoluteCommandPacket.CLEAR, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void attack(AttackEntityEvent e) {
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer p) playerAttack(p);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void projectile(EntityJoinLevelEvent e) {
        if (e.isCanceled() || e.getLevel().isClientSide || e.loadedFromDisk()) return;
        if (e.getEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof ServerPlayer p) action(p, 7);
        if (e.getEntity() instanceof AbstractHurtingProjectile bolt && bolt.getOwner() instanceof ServerPlayer p) action(p, 7);
        if (e.getEntity() instanceof FireworkRocketEntity rocket && rocket.isShotAtAngle()
                && rocket.getOwner() instanceof ServerPlayer p) action(p, 7);
        if (e.getEntity() instanceof ThrownPotion potion && potion.getOwner() instanceof ServerPlayer p) {
            var content = potion.getItem().get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
            if (content != null) for (var effect : content.getAllEffects()) {
                if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) { action(p, 7); break; }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void use(LivingEntityUseItemEvent.Start e) {
        if (e.isCanceled() || e.getDuration() <= 0 || !(e.getEntity() instanceof ServerPlayer p)) return;
        if (shield(e.getItem())) action(p, 2);
        if (consuming(e.getItem())) action(p, 5);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void knockback(LivingKnockBackEvent e) {
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer p) forcedMotion(p, 14);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void damage(LivingIncomingDamageEvent e) {
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer p && e.getSource().getEntity() != p
                && (e.getSource().getEntity() != null || e.getSource().is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)))
            forcedMotion(p, 12);
    }

    @SubscribeEvent public static void effect(MobEffectEvent.Added e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !e.getEffectInstance().is(MobEffects.LEVITATION)) return;
        var cast = assigned(p);
        if (cast != null) cast.subjects.get(p.getUUID()).selfLevitation = e.getEffectSource() == p;
    }

    private static void detach(ServerPlayer p, boolean notify) {
        var cast = assigned(p);
        if (cast == null || cast.phase == Phase.VERDICT) return;
        cast.subjects.get(p.getUUID()).detached = true;
        if (notify) send(p, cast, 0, AbsoluteCommandPacket.CLEAR, false);
    }

    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { detach(p, true); reconcile(p); sync(p); }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) detach(p, false);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { reconcile(p); sync(p); }
    }

    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { reconcile(p); sync(p); }
    }

    private static Stage subjectStage(Cast cast, Subject subject) {
        if (cast.phase == Phase.PREPARATION) return Stage.PREPARE_SUBJECT;
        return subject.review.violated() ? Stage.VIOLATED : Stage.ORDER;
    }

    private static void sync(ServerPlayer p) {
        var server = p.getServer();
        long tick = now(server);
        for (var cast : casts(server).values()) {
            if (!cast.dimension.equals(p.level().dimension()) || cast.remaining(tick) == 0) continue;
            Stage stage = switch (cast.phase) {
                case PREPARATION -> Stage.FIELD;
                case ENFORCEMENT -> Stage.ENFORCEMENT_FIELD;
                default -> Stage.VERDICT;
            };
            PacketDistributor.sendToPlayer(p, cast.field(p.serverLevel(), stage, cast.remaining(tick)));
            var subject = cast.subjects.get(p.getUUID());
            if (subject == null || cast.phase == Phase.VERDICT || p.isCreative() || p.isSpectator()) continue;
            if (!(p.serverLevel().getEntity(cast.owner) instanceof ShenronBossEntity boss) || !eligible(boss, p)) continue;
            subject.detached = false;
            subject.reset(p);
            int hud = cast.phase == Phase.PREPARATION ? AbsoluteCommandPacket.PREPARATION : AbsoluteCommandPacket.ENFORCEMENT;
            send(p, cast, cast.remaining(tick), hud, subject.review.violated());
            showSubject(p, subjectStage(cast, subject), cast.remaining(tick));
        }
    }

    @SubscribeEvent public static void startTracking(PlayerEvent.StartTracking e) {
        if (!(e.getEntity() instanceof ServerPlayer viewer) || !(e.getTarget() instanceof ServerPlayer subject) || !subject.isAlive()) return;
        var server = viewer.getServer();
        long tick = now(server);
        var lease = AbsoluteCommandData.get(server).leases.get(subject.getUUID());
        if (lease != null && lease.end() > tick && (!lease.altar() || AltarEncounter.activeFor(subject, lease.owner()))) {
            PacketDistributor.sendToPlayer(viewer, subjectCue(subject, Stage.SEALED, lease.remaining(tick)));
            return;
        }
        var cast = assigned(subject);
        if (cast == null || cast.phase == Phase.VERDICT || !cast.dimension.equals(subject.level().dimension()) || cast.remaining(tick) == 0) return;
        var review = cast.subjects.get(subject.getUUID());
        if (!review.detached) PacketDistributor.sendToPlayer(viewer, subjectCue(subject, subjectStage(cast, review), cast.remaining(tick)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void death(LivingDeathEvent e) {
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer p) {
            restore(p, false);
            var cast = assigned(p);
            if (cast != null && cast.subjects.remove(p.getUUID()) != null) send(p, cast, 0, AbsoluteCommandPacket.CLEAR, false);
        }
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (e.getEntity() instanceof ShenronBossEntity boss && !e.getLevel().isClientSide) abort(boss);
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent e) { CASTS.remove(e.getServer()); }
}
