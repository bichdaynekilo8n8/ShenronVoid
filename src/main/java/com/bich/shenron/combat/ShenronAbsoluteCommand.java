package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Skill 34. Sampling and leases use server ticks, never accelerated entity ticks. */
@EventBusSubscriber(modid = "shenronvoid")
public final class ShenronAbsoluteCommand {
    public static final int CAST = AbsoluteCommandRules.CAST_TICKS,
            PENALTY = AbsoluteCommandRules.PENALTY_TICKS;
    private static final ResourceLocation MODIFIER = ResourceLocation.fromNamespaceAndPath("shenronvoid", "absolute_command_health");
    private static final String ESCROW = "ShenronAbsoluteCommandHealth";
    private static final Map<MinecraftServer, Map<UUID, Cast>> CASTS = new WeakHashMap<>();
    private ShenronAbsoluteCommand() { }

    private static final class Subject {
        final Vec3 anchor;
        Vec3 last;
        long lastMoved;
        boolean moved, attacked, consumed, shieldUsed, corrected, brokeState, stopped;
        Subject(ServerPlayer p, long now) { anchor = last = p.position(); lastMoved = now; }
    }
    private static final class Cast {
        final UUID owner;
        final ResourceKey<Level> dimension;
        final long end;
        final int command;
        final boolean autonomous, altar;
        final Map<UUID, Subject> subjects = new HashMap<>();
        Cast(ShenronBossEntity b, long now) {
            owner = b.getUUID(); dimension = b.level().dimension(); end = now + CAST;
            autonomous=b.usesPhase5Tactics();
            altar=AltarEncounter.bound(b);
            var eligible=new java.util.ArrayList<Integer>();
            var subjects=candidates(b);
            for(int id=0;id<AbsoluteCommandRules.COMMAND_COUNT;id++){
                final int order=id;
                if(!autonomous||subjects.stream().allMatch(p->feasible(p,b,order)))eligible.add(id);
            }
            command=eligible.isEmpty()?0:eligible.get(b.getRandom().nextInt(eligible.size()));
        }
    }
    private static long now(MinecraftServer server) { return server.overworld().getGameTime(); }
    private static Cast own(ShenronBossEntity b) {
        if (b.level().isClientSide || b.getServer() == null) return null;
        var casts = CASTS.get(b.getServer()); return casts == null ? null : casts.get(b.getUUID());
    }
    public static boolean casting(ShenronBossEntity b) { return own(b) != null; }
    public static int remaining(ShenronBossEntity b) {
        Cast cast = own(b); return cast == null ? 0 : (int)Math.max(0, cast.end - now(b.getServer()));
    }
    private static boolean assigned(MinecraftServer server, UUID player) {
        var casts = CASTS.get(server);
        return casts != null && casts.values().stream().anyMatch(c -> c.subjects.containsKey(player));
    }
    private static List<ServerPlayer> candidates(ShenronBossEntity b) {
        var level = (ServerLevel)b.level();
        var data = AbsoluteCommandData.get(level.getServer());
        return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()
                && !p.isCreative() && !b.isAlliedTo(p)
                && AltarEncounter.affects(b,p)
                && (!b.usesPhase5Tactics()||!ShenronStunHandler.isStunned(p)
                    &&com.bich.shenron.temporal.TemporalDominion.rate(p)>0)
                && AbsoluteCommandRules.inside(p.getX() - b.getX(), p.getZ() - b.getZ())
                && !data.leases.containsKey(p.getUUID()) && !assigned(level.getServer(), p.getUUID())).toList();
    }
    public static boolean canStart(ShenronBossEntity b) {
        if (com.bich.shenron.command.ForceSkillTest.active(b)) return true;
        return !b.isFinalRage() && b.level() instanceof ServerLevel level && com.bich.shenron.temporal.TemporalDominion.valid(b)
                && b.getHealth() >= b.getMaxHealth() * .5F && !casting(b)
                && !AbsoluteCommandData.get(level.getServer()).pending(b.getUUID(), now(level.getServer()))
                && !candidates(b).isEmpty();
    }
    public static boolean begin(ShenronBossEntity b) {
        if (!canStart(b)) return false;
        var level = (ServerLevel)b.level(); long now = now(level.getServer());
        Cast cast = new Cast(b, now);
        for (var p : candidates(b)) {
            Subject subject = new Subject(p, now);
            subject.corrected = !violates(cast, subject, p, b, now);
            cast.subjects.put(p.getUUID(), subject);
            send(p, cast, CAST, AbsoluteCommandPacket.COMMAND);
            // Direct packets reach every subject, even outside the sound's normal attenuation radius.
            p.playNotifySound(SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, .65F, .55F);
            p.playNotifySound(SoundEvents.WARDEN_AMBIENT, SoundSource.HOSTILE, 1F, .6F);
        }
        CASTS.computeIfAbsent(level.getServer(), ignored -> new HashMap<>()).put(cast.owner, cast);
        b.cancelComboAttack(); b.getNavigation().stop();
        return true;
    }
    private static boolean feasible(ServerPlayer player,ShenronBossEntity boss,int command){
        if(ShenronStunHandler.isStunned(player)||com.bich.shenron.temporal.TemporalDominion.rate(player)<=0)return false;
        if(command==8)return player.getY()>=boss.getY()-.05;
        if(command==9)return player.getY()<=boss.getY()+.05;
        if(command==6){
            for(int i=0;i<8;i++){double a=i*Math.PI/4;
                var body=player.getBoundingBox().move(Math.cos(a)*.6,0,Math.sin(a)*.6);
                if(player.level().noCollision(player,body)&&!player.level().containsAnyLiquid(body))return true;
            }
            return false;
        }
        return true;
    }
    private static void send(ServerPlayer p, Cast c, int ticks, int stage) {
        PacketDistributor.sendToPlayer(p, new AbsoluteCommandPacket(c.owner, c.command, ticks, stage));
    }
    public static void abort(ShenronBossEntity b) {
        if (b.getServer() == null) return;
        var casts = CASTS.get(b.getServer()); if (casts == null) return;
        Cast c = casts.remove(b.getUUID()); if (c == null) return;
        for (UUID id : c.subjects.keySet()) {
            var p = b.getServer().getPlayerList().getPlayer(id);
            if (p != null) send(p, c, 0, AbsoluteCommandPacket.CLEAR);
        }
    }
    private static boolean weapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        if (item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem
                || item instanceof ProjectileWeaponItem
                || stack.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP)) return true;
        // Covers mod weapons which use attribute components instead of vanilla subclasses.
        boolean[] armed = {false};
        stack.getAttributeModifiers().forEach(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.equals(Attributes.ATTACK_DAMAGE) && modifier.amount() > 0) armed[0] = true;
        });
        return armed[0];
    }
    private static boolean eating(ItemStack item) {
        UseAnim use = item.getUseAnimation(); return use == UseAnim.EAT || use == UseAnim.DRINK;
    }
    private static void sample(Subject s, ServerPlayer p, long now) {
        if (s.anchor.distanceToSqr(p.position()) > .01D) s.moved = true;
        if (p.position().subtract(s.last).horizontalDistanceSqr() > .0004D) { s.lastMoved = now; s.last = p.position(); }
        if (p.isUsingItem() && eating(p.getUseItem())) s.consumed = true;
    }
    private static boolean lookingAt(ServerPlayer p, ShenronBossEntity b) {
        Vec3 eye = p.getEyePosition();
        var box = b.getBoundingBox().inflate(.25D);
        if (box.contains(eye)) return true;
        var hit = box.clip(eye, eye.add(p.getViewVector(1F).scale(p.distanceTo(b) + b.getBbHeight() + 2D)));
        return hit.isPresent() && p.level().clip(new net.minecraft.world.level.ClipContext(eye, hit.get(),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }
    private static boolean violates(Cast c, Subject s, ServerPlayer p, ShenronBossEntity b, long now) {
        // Initial state violations can be corrected during the response window.
        // Once compliant, breaking the order again is latched by the continuous sampler.
        return switch (c.command) {
            case 0 -> weapon(p.getMainHandItem()) || weapon(p.getOffhandItem());
            case 1 -> lookingAt(p, b);
            case 2 -> s.shieldUsed || p.isBlocking() || (p.isUsingItem()
                    && p.getUseItem().canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK));
            case 3 -> s.moved;
            case 4 -> p.getAbilities().flying || p.isFallFlying()
                    || p.hasEffect(net.minecraft.world.effect.MobEffects.LEVITATION)
                    || p.getVehicle() instanceof net.minecraft.world.entity.FlyingMob
                    || (p.isPassenger() && (p.getRootVehicle().isNoGravity()
                        || p.getRootVehicle() instanceof net.minecraft.world.entity.LivingEntity rider && rider.isFallFlying()));
            case 5 -> s.consumed;
            case 6 -> now - s.lastMoved >= 10;
            case 7 -> s.attacked;
            case 8 -> p.getY() < b.getY() - .05D;
            case 9 -> p.getY() > b.getY() + .05D;
            default -> false;
        };
    }
    private static void punish(ServerPlayer p, Cast cast, long now) {
        UUID owner = cast.owner;
        if (cast.altar && !AltarEncounter.activeFor(p, owner)) {
            send(p,cast,0,AbsoluteCommandPacket.CLEAR);
            return;
        }
        var data = AbsoluteCommandData.get(p.getServer());
        if (!p.isAlive() || data.leases.containsKey(p.getUUID())) return;
        var attribute = p.getAttribute(Attributes.MAX_HEALTH); if (attribute == null) return;
        attribute.removeModifier(MODIFIER);
        float originalMax = p.getMaxHealth(), health = p.getHealth();
        attribute.addPermanentModifier(new AttributeModifier(MODIFIER, -.5D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        float taken = AbsoluteCommandRules.healthEscrow(originalMax, health);
        p.setHealth(Math.max(1F, Math.min(p.getMaxHealth(), health - taken)));
        // Store the actual amount clamped away, including caps imposed by other max-health modifiers.
        float escrow = Math.max(0, health - p.getHealth());
        p.getPersistentData().putFloat(ESCROW, escrow);
        data.put(p.getUUID(), new AbsoluteCommandData.Lease(owner, now + PENALTY, escrow, cast.altar));
        PacketDistributor.sendToPlayer(p, new AbsoluteCommandPacket(owner, -1, PENALTY, AbsoluteCommandPacket.SEALED));
        burst(p, false);
    }
    private static void restore(ServerPlayer p, boolean heal) {
        var data = AbsoluteCommandData.get(p.getServer());
        var lease = data.remove(p.getUUID());
        var attr = p.getAttribute(Attributes.MAX_HEALTH);
        boolean hadModifier = attr != null && attr.getModifier(MODIFIER) != null;
        if (attr != null) attr.removeModifier(MODIFIER);
        float health = lease == null ? p.getPersistentData().getFloat(ESCROW) : lease.health();
        p.getPersistentData().remove(ESCROW);
        if (heal && p.isAlive() && (lease != null || hadModifier)) {
            p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + Math.max(0, health)));
            burst(p, true);
            if (lease != null) PacketDistributor.sendToPlayer(p,
                    new AbsoluteCommandPacket(lease.owner(), -1, 60, AbsoluteCommandPacket.RESTORED));
        } else if (lease != null) PacketDistributor.sendToPlayer(p,
                new AbsoluteCommandPacket(lease.owner(), -1, 0, AbsoluteCommandPacket.CLEAR));
    }
    private static void burst(ServerPlayer p, boolean restored) {
        var level = p.serverLevel();
        level.sendParticles(restored ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.SOUL,
                p.getX(), p.getY() + 1, p.getZ(), 35, .5, .8, .5, .06);
        p.playNotifySound(restored ? SoundEvents.BEACON_ACTIVATE : SoundEvents.ELDER_GUARDIAN_CURSE,
                SoundSource.HOSTILE, 1F, restored ? 1.2F : .65F);
    }
    private static void circle(ServerLevel level, ShenronBossEntity b, long now) {
        if (now % 4 != 0) return;
        for (int i = 0; i < 24; i++) {
            double angle = i * Math.PI / 12 + now * .025D;
            level.sendParticles(ParticleTypes.ENCHANT, b.getX() + Math.cos(angle) * 3.5D,
                    b.getY() + .15D, b.getZ() + Math.sin(angle) * 3.5D, 1, 0, .2, 0, .1);
            if (i % 3 == 0) level.sendParticles(ParticleTypes.END_ROD,
                    b.getX() + Math.cos(-angle) * 2, b.getY() + 1.7D,
                    b.getZ() + Math.sin(-angle) * 2, 1, 0, 0, 0, 0);
        }
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer(); long now = now(server);
        var data = AbsoluteCommandData.get(server);
        for (var p : server.getPlayerList().getPlayers()) {
            var lease = data.leases.get(p.getUUID());
            if (lease != null) {
                if (!p.isAlive()) restore(p, false);
                else if (now >= lease.end() || lease.altar() && !AltarEncounter.activeFor(p,lease.owner())) restore(p, true);
                else if (now % 10 == 0) PacketDistributor.sendToPlayer(p,
                        new AbsoluteCommandPacket(lease.owner(), -1, (int)Math.min(PENALTY, lease.end() - now), AbsoluteCommandPacket.SEALED));
            }
        }
        var casts = CASTS.get(server); if (casts == null) return;
        for (var c : List.copyOf(casts.values())) {
            var level = server.getLevel(c.dimension);
            var entity = level == null ? null : level.getEntity(c.owner);
            if (!(entity instanceof ShenronBossEntity b) || !com.bich.shenron.temporal.TemporalDominion.valid(b)) {
                for (UUID id : c.subjects.keySet()) { var p = server.getPlayerList().getPlayer(id); if (p != null) send(p,c,0,0); }
                casts.remove(c.owner); continue;
            }
            circle(level, b, now);
            for (var entry : List.copyOf(c.subjects.entrySet())) {
                var p = server.getPlayerList().getPlayer(entry.getKey());
                if (p == null || !p.isAlive()) { c.subjects.remove(entry.getKey()); continue; }
                if (c.altar && !AltarEncounter.affects(b,p)) {
                    send(p,c,0,AbsoluteCommandPacket.CLEAR);c.subjects.remove(entry.getKey());continue;
                }
                if (p.level() != level || p.isSpectator()) {
                    punish(p, c, now); c.subjects.remove(entry.getKey()); continue;
                }
                Subject subject = entry.getValue();
                // External control or terrain changes revoke this subject instead of issuing an impossible penalty.
                if(c.autonomous&&(ShenronStunHandler.isStunned(p)||com.bich.shenron.temporal.TemporalDominion.rate(p)<=0
                        ||c.command==6&&!feasible(p,b,c.command))){
                    send(p,c,0,AbsoluteCommandPacket.CLEAR);c.subjects.remove(entry.getKey());continue;
                }
                sample(subject, p, now);
                boolean violation = violates(c, subject, p, b, now);
                if (!violation) subject.corrected = true;
                else if (subject.corrected) subject.brokeState = true;
                if (c.command == 6 && now - subject.lastMoved >= 10) subject.stopped = true;
                if (now >= c.end) {
                    if (violation || subject.brokeState || subject.stopped) punish(p, c, now);
                    else send(p, c, 60, AbsoluteCommandPacket.OBEYED);
                } else if (now % 2 == 0) send(p, c, (int)(c.end - now), AbsoluteCommandPacket.COMMAND);
            }
            if (now >= c.end) {
                ArenaResonance.impact(b, ArenaResonanceProfile.ABSOLUTE_COMMAND, b.position());
                casts.remove(c.owner);
            }
        }
        if (casts.isEmpty()) CASTS.remove(server);
    }
    private static void attack(ServerPlayer p) {
        var casts = CASTS.get(p.getServer()); if (casts == null) return;
        for (var c : casts.values()) { var s = c.subjects.get(p.getUUID()); if (s != null) s.attacked = true; }
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void attack(AttackEntityEvent e) {
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer p) attack(p);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void damage(LivingIncomingDamageEvent e) {
        // Includes arrows, tridents, magic projectiles and other player-attributed attacks.
        if (!e.isCanceled() && e.getSource().getEntity() instanceof ServerPlayer p
                && e.getEntity() != p) attack(p);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void use(LivingEntityUseItemEvent.Start e) {
        if (!e.isCanceled() && e.getDuration() > 0 && e.getEntity() instanceof ServerPlayer p) {
            var casts = CASTS.get(p.getServer()); if (casts == null) return;
            for (var c : casts.values()) {
                var s = c.subjects.get(p.getUUID()); if (s == null) continue;
                if (eating(e.getItem())) s.consumed = true;
                if (e.getItem().canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK)) s.shieldUsed = true;
            }
        }
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var lease=AbsoluteCommandData.get(p.getServer()).leases.get(p.getUUID());
        if(lease!=null&&lease.altar())restore(p,true);
        var casts = CASTS.get(p.getServer()); if (casts == null) return;
        for (var c : casts.values()) if (c.subjects.remove(p.getUUID()) != null) punish(p, c, now(p.getServer()));
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void projectile(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (!e.isCanceled() && !e.getLevel().isClientSide && !e.loadedFromDisk()
                && e.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile projectile
                && projectile.getOwner() instanceof ServerPlayer p) attack(p);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        var lease=AbsoluteCommandData.get(p.getServer()).leases.get(p.getUUID());
        if(lease!=null&&lease.altar())restore(p,true);
        var casts = CASTS.get(p.getServer()); if (casts == null) return;
        for (var c : casts.values()) if (c.subjects.remove(p.getUUID()) != null && !c.altar) punish(p, c, now(p.getServer()));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) reconcile(p);
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) reconcile(p);
    }
    private static void reconcile(ServerPlayer p) {
        var data = AbsoluteCommandData.get(p.getServer()); var lease = data.leases.get(p.getUUID());
        if (lease == null || now(p.getServer()) >= lease.end()
                || lease.altar()&&!AltarEncounter.activeFor(p,lease.owner())) restore(p, true);
        else {
            var attr = p.getAttribute(Attributes.MAX_HEALTH);
            if (attr != null && attr.getModifier(MODIFIER) == null)
                attr.addPermanentModifier(new AttributeModifier(MODIFIER, -.5D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            p.setHealth(Math.min(p.getHealth(), p.getMaxHealth()));
            PacketDistributor.sendToPlayer(p, new AbsoluteCommandPacket(lease.owner(), -1,
                    (int)Math.min(PENALTY, lease.end() - now(p.getServer())), AbsoluteCommandPacket.SEALED));
        }
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public static void death(LivingDeathEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer p)) return;
        restore(p, false);
        var casts = CASTS.get(p.getServer()); if (casts != null)
            for (var c : casts.values()) if (c.subjects.remove(p.getUUID()) != null) send(p,c,0,0);
    }
    @SubscribeEvent public static void clone(PlayerEvent.Clone e) {
        if (e.isWasDeath() && e.getEntity() instanceof ServerPlayer p) restore(p, false);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (e.getEntity() instanceof ShenronBossEntity b && !e.getLevel().isClientSide) abort(b);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { CASTS.remove(e.getServer()); }
}
