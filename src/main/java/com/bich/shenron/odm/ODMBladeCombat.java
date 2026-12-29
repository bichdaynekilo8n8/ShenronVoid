package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.RealityInversion;
import com.bich.shenron.combat.ShenronStunHandler;
import com.bich.shenron.odm.network.BladeAnimSyncPayload;
import com.bich.shenron.odm.network.BladeAnimSyncPayload.Slash;
import com.bich.shenron.odm.network.BladeBlockBrokenPayload;
import com.bich.shenron.temporal.TemporalDominion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class ODMBladeCombat {
    private record Blades(ItemStack main, ItemStack off) {
        static Blades heldBy(Player player) {
            var main = player.getMainHandItem();
            var off = player.getOffhandItem();
            return new Blades(BladeItem.isLoaded(main) ? main : ItemStack.EMPTY,
                    BladeItem.isLoaded(off) ? off : ItemStack.EMPTY);
        }

        boolean empty() { return main.isEmpty() && off.isEmpty(); }
        Slash slash(boolean charged) { return Slash.of(!main.isEmpty(), !off.isEmpty(), charged); }
        boolean matches(Player player) {
            Blades current = heldBy(player);
            return current.main == main && current.off == off;
        }
    }

    private record Charge(Blades blades, ServerLevel level, boolean directional) {}
    private static final class Attack {
        final Blades blades;
        final ServerLevel level;
        final long end;
        final boolean directional;
        final Set<Integer> hits = new HashSet<>();
        boolean cancelled;

        Attack(Blades blades, ServerLevel level, long end, boolean directional) {
            this.blades = blades;
            this.level = level;
            this.end = end;
            this.directional = directional;
        }
    }
    private static final Map<UUID, Charge> CHARGES = new HashMap<>();
    private static final Map<UUID, Attack> ATTACKS = new HashMap<>();
    private static final Map<UUID, Long> GUARD_INPUT = new HashMap<>();

    private ODMBladeCombat() {}

    private static boolean available(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isPassenger()
                && !ShenronStunHandler.isStunned(player);
    }

    static void reload(ServerPlayer player) {
        if (!available(player) || player.containerMenu != player.inventoryMenu) return;
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        boolean mainGrip = main.getItem() instanceof BladeItem;
        boolean offGrip = off.getItem() instanceof BladeItem;
        int needed = (mainGrip ? 1 : 0) + (offGrip ? 1 : 0);
        if (needed == 0) return;
        var inventory = player.getInventory();
        if (BladeItem.isLoaded(main) || BladeItem.isLoaded(off)) {
            for (ItemStack grip : new ItemStack[]{main, off}) {
                int edge = BladeItem.edge(grip);
                BladeItem.wear(grip, edge, player);
                if (edge == BladeItem.MAX_EDGE && !player.isCreative()) {
                    ItemStack component = OdmItems.BLADE_COMPONENT.toStack();
                    if (!inventory.add(component) && !component.isEmpty()) player.drop(component, false);
                }
            }
            player.level().playSound(null, player, SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 1,
                    1.5F + player.getRandom().nextFloat() * 0.1F);
        } else {
            if (BladeItem.shouldEject(main) || BladeItem.shouldEject(off)) return;
            if (!player.isCreative()) {
                int available = 0;
                for (ItemStack stack : inventory.items) {
                    if (stack.is(OdmItems.BLADE_COMPONENT.get())) available += stack.getCount();
                }
                if (available < needed) {
                    if (player.connection != null)
                        player.displayClientMessage(Component.translatable("odm.shenronvoid.no_blades"), true);
                    return;
                }
                for (ItemStack stack : inventory.items) {
                    if (!stack.is(OdmItems.BLADE_COMPONENT.get())) continue;
                    int consumed = Math.min(needed, stack.getCount());
                    stack.shrink(consumed);
                    needed -= consumed;
                    if (needed == 0) break;
                }
            }
            if (mainGrip) BladeItem.load(main);
            if (offGrip) BladeItem.load(off);
            player.level().playSound(null, player, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 1, 1);
        }
        cancelCharge(player);
        ATTACKS.remove(player.getUUID());
        inventory.setChanged();
        if (player.connection != null) player.inventoryMenu.broadcastChanges();
    }

    static void guard(ServerPlayer player, boolean active) {
        boolean before = BladeBlockTracker.isBlocking(player);
        if (active && canGuard(player)) {
            GUARD_INPUT.put(player.getUUID(), player.level().getGameTime());
            BladeBlockTracker.setBlocking(player, true);
            cancelCharge(player);
        } else {
            GUARD_INPUT.remove(player.getUUID());
            BladeBlockTracker.setBlocking(player, false);
        }
        boolean blocking = BladeBlockTracker.isBlocking(player);
        if (before != blocking) syncAnimation(player, blocking ? Slash.GUARD_START : Slash.GUARD_STOP);
    }

    private static boolean canGuard(ServerPlayer player) {
        return available(player) && BladeItem.isLoaded(player.getMainHandItem()) && !player.isUsingItem()
                && !player.isShiftKeyDown() && !ODMFlight.boosting(player) && !ATTACKS.containsKey(player.getUUID());
    }

    static void beginCharge(ServerPlayer player) {
        if (!canAttack(player) || !ODMConfig.CHARGED.get() || ATTACKS.containsKey(player.getUUID())) return;
        Blades blades = Blades.heldBy(player);
        if (blades.empty()) return;
        if (CHARGES.putIfAbsent(player.getUUID(), new Charge(blades, player.serverLevel(), directional(player))) == null) {
            syncAnimation(player, Slash.hold(!blades.main.isEmpty(), !blades.off.isEmpty()));
        }
    }

    static void cancelCharge(ServerPlayer player) {
        if (CHARGES.remove(player.getUUID()) != null) syncAnimation(player, Slash.CHARGE_STOP);
    }

    static void releaseCharge(ServerPlayer player) {
        Charge charge = CHARGES.remove(player.getUUID());
        if (charge == null) return;
        if (charge.level != player.level() || !canAttack(player) || !ODMConfig.CHARGED.get()
                || !charge.blades.matches(player)) {
            syncAnimation(player, Slash.CHARGE_STOP);
            return;
        }
        startAttack(player, charge.blades, charge.directional, true);
    }

    private static boolean canAttack(ServerPlayer player) {
        return available(player) && !player.isShiftKeyDown() && !player.isUsingItem() && !BladeBlockTracker.isBlocking(player)
                && TemporalDominion.rate(player) >= 1 && !RealityInversion.affected(player)
                && (player.getMainHandItem().isEmpty() || player.getMainHandItem().getItem() instanceof BladeItem);
    }

    private static boolean directional(ServerPlayer player) {
        Vec3 velocity = player.getDeltaMovement();
        double speed = velocity.length();
        return speed >= 0.01 && Math.abs(velocity.y) / speed > 0.6;
    }

    private static void startAttack(ServerPlayer player, Blades blades, boolean directional, boolean charged) {
        var level = player.serverLevel();
        long end = level.getGameTime() + (directional ? 7 : 10);
        if (ATTACKS.putIfAbsent(player.getUUID(), new Attack(blades, level, end, directional)) != null) return;
        com.bich.shenron.combat.ShenronAbsoluteCommand.playerAttack(player);
        player.level().playSound(null, player, OdmItems.sound("bladeswing"), SoundSource.PLAYERS, 0.1F,
                0.65F + player.getRandom().nextFloat() * 0.05F);
        syncAnimation(player, blades.slash(charged));
    }

    private static void hitTargets(ServerPlayer player, Attack attack) {
        var box = player.getBoundingBox();
        var cone = box.inflate(2);
        var radial = box.inflate(1);
        boolean useCone = attack.directional || player.onGround();
        var look = player.getLookAngle();
        boolean first = attack.hits.isEmpty();
        for (LivingEntity target : attack.level.getEntitiesOfClass(LivingEntity.class, useCone ? cone : radial)) {
            if (target == player || !target.isAlive() || attack.hits.contains(target.getId()) || player.isAlliedTo(target)
                    || !player.hasLineOfSight(target) || target instanceof Player other && !player.canHarmPlayer(other)) continue;
            boolean inRadial = !attack.directional && radial.intersects(target.getBoundingBox());
            if (!inRadial && (!useCone || look.dot(target.position().subtract(player.position()).normalize()) <= Math.cos(Math.PI / 8))) continue;
            if (target.hurt(player.damageSources().playerAttack(player), target instanceof Player ? 4.5F : 9F)) {
                attack.hits.add(target.getId());
            }
        }
        if (first && !attack.hits.isEmpty()) {
            BladeItem.wearOnSlash(attack.blades.main, attack.blades.off, player);
        }
    }

    static void slash(ServerPlayer player) {
        if (!canAttack(player) || ODMConfig.CHARGED.get() || CHARGES.containsKey(player.getUUID())) return;
        Blades blades = Blades.heldBy(player);
        if (!blades.empty()) startAttack(player, blades, directional(player), false);
    }

    private static void syncAnimation(ServerPlayer player, Slash action) {
        if (player.connection != null) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new BladeAnimSyncPayload(player.getId(), action));
        }
    }

    static void syncTracking(ServerPlayer watcher, ServerPlayer target) {
        if (BladeBlockTracker.isBlocking(target)) {
            PacketDistributor.sendToPlayer(watcher, new BladeAnimSyncPayload(target.getId(), Slash.GUARD_START));
        }
        Charge charge = CHARGES.get(target.getUUID());
        if (charge != null) {
            var blades = charge.blades;
            PacketDistributor.sendToPlayer(watcher, new BladeAnimSyncPayload(target.getId(),
                    Slash.hold(!blades.main.isEmpty(), !blades.off.isEmpty())));
        }
    }

    @SubscribeEvent static void attack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isAutoSpinAttack()) return;
        if (!(player.getMainHandItem().getItem() instanceof BladeItem)
                && !(player.getMainHandItem().isEmpty() && BladeItem.isLoaded(player.getOffhandItem()))) return;
        event.setCanceled(true);
        slash(player);
    }

    @SubscribeEvent static void block(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !BladeBlockTracker.isBlocking(player)
                || event.getSource().getSourcePosition() == null
                || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_SHIELD)) return;
        if (!canGuard(player)) return;
        ItemStack blade = player.getMainHandItem();
        var toward = event.getSource().getSourcePosition().subtract(player.position()).multiply(1, 0, 1).normalize();
        if (toward.dot(player.getLookAngle().multiply(1, 0, 1).normalize()) <= 0) return;
        if (event.getAmount() >= 10 || BladeItem.edge(blade) <= 2) {
            BladeBlockTracker.breakBlock(player);
            syncAnimation(player, Slash.GUARD_STOP);
            if (player.connection != null) PacketDistributor.sendToPlayer(player, new BladeBlockBrokenPayload());
        } else {
            event.setAmount(event.getAmount() * 0.25F);
        }
        Blades blades = Blades.heldBy(player);
        BladeItem.wear(blades.main, 2, player);
        BladeItem.wear(blades.off, 2, player);
    }

    @SubscribeEvent static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        long now = player.level().getGameTime();
        Long guardTime = GUARD_INPUT.get(player.getUUID());
        if (guardTime != null) {
            if (!canGuard(player) || now - guardTime > 15) guard(player, false);
            else BladeBlockTracker.updateSlowdown(player);
        }
        Charge charge = CHARGES.get(player.getUUID());
        if (charge != null && (!canAttack(player) || charge.level != player.level() || !charge.blades.matches(player)))
            cancelCharge(player);
        Attack attack = ATTACKS.get(player.getUUID());
        if (attack == null) return;
        if (attack.level != player.level() || now >= attack.end || !player.isAlive()) {
            ATTACKS.remove(player.getUUID());
        } else if (!canAttack(player) || !attack.blades.matches(player)) {
            attack.cancelled = true;
        } else if (!attack.cancelled) {
            hitTargets(player, attack);
        }
    }

    @SubscribeEvent static void disconnect(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        guard(player, false);
        BladeBlockTracker.onPlayerDisconnect(player.getUUID());
        CHARGES.remove(player.getUUID());
        ATTACKS.remove(player.getUUID());
    }

    @SubscribeEvent static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        equipmentChanged(player);
    }

    static void equipmentChanged(ServerPlayer player) {
        guard(player, false);
        cancelCharge(player);
        ATTACKS.remove(player.getUUID());
    }
}
