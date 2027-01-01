package com.bich.shenron.odm;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.network.chat.Component;

import java.util.List;

final class OdmApgGun extends Item {
    private static final String LOADED = "ApgLoaded";
    private static final float SHOT_DAMAGE = 13.65f;
    private static final int FIRE_COOLDOWN = 8;
    private static final double RANGE = 64;
    private static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, OdmItems.id("apg_shot"));

    OdmApgGun(Properties properties) { super(properties); }

    static boolean loaded(ItemStack stack) {
        if (!stack.is(OdmItems.APG_GUN.get())) return false;
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return !data.contains(LOADED) || data.getBoolean(LOADED);
    }

    private static void loaded(ItemStack stack, boolean value) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> data.update(tag -> tag.putBoolean(LOADED, value)));
    }

    private static boolean equipped(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isPassenger()
                && OdmItems.isAPG(OdmHarness.getGear(player).getItem());
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var gun = player.getItemInHand(hand);
        if (!equipped(player) || player.isShiftKeyDown()) return InteractionResultHolder.pass(gun);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(gun);
    }

    @Override public int getUseDuration(ItemStack stack, net.minecraft.world.entity.LivingEntity user) { return 72000; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.CROSSBOW; }
    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) { return false; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(loaded(stack) ? "odm.shenronvoid.apg_loaded" : "odm.shenronvoid.apg_empty"));
        tooltip.add(Component.translatable("odm.shenronvoid.apg_controls", Component.keybind("key.use"),
                Component.keybind("key.attack"), Component.keybind("key.shenronvoid.reload_blade")));
    }

    static void action(ServerPlayer player, Action action) {
        if (!equipped(player) || !ODMFlight.eligible(player) || player.isShiftKeyDown()
                || player.getCooldowns().isOnCooldown(OdmItems.APG_GUN.get())) return;
        if (action.reload()) {
            var gun = player.getMainHandItem();
            if (!gun.is(OdmItems.APG_GUN.get())) gun = player.getOffhandItem();
            if (!gun.is(OdmItems.APG_GUN.get())) return;
            if (loaded(gun)) {
                loaded(gun, false);
                if (!player.isCreative()) player.getInventory().placeItemBackInInventory(OdmItems.CARTRIDGE.toStack());
            } else {
                if (!player.isCreative()) {
                    var inventory = player.getInventory();
                    int slot = inventory.findSlotMatchingItem(OdmItems.CARTRIDGE.toStack());
                    if (slot < 0) return;
                    inventory.getItem(slot).shrink(1);
                }
                loaded(gun, true);
            }
            player.getCooldowns().addCooldown(OdmItems.APG_GUN.get(), FIRE_COOLDOWN);
            player.getInventory().setChanged();
            player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.CROSSBOW_LOADING_END.value(),
                    SoundSource.PLAYERS, .65f, 1.15f);
            return;
        }
        if (!player.isUsingItem() || !player.getUseItem().is(OdmItems.APG_GUN.get())) return;
        int shots = 0;
        for (var hand : InteractionHand.values()) {
            var gun = player.getItemInHand(hand);
            if (!loaded(gun)) continue;
            if (!player.isCreative()) loaded(gun, false);
            shoot(player);
            shots++;
        }
        if (shots == 0) return;
        player.getCooldowns().addCooldown(OdmItems.APG_GUN.get(), FIRE_COOLDOWN);
        player.getInventory().setChanged();
        if (shots == 2 && !player.onGround()) {
            player.push(player.getLookAngle().scale(-1.1));
            player.hurtMarked = true;
        }
    }

    private static void shoot(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var start = player.getEyePosition();
        var direction = player.getLookAngle();
        var end = start.add(direction.scale(RANGE));
        var block = ODMFlight.trace(player, start, end, ClipContext.Block.COLLIDER);
        var stop = block.getLocation();
        var entity = ProjectileUtil.getEntityHitResult(level, player, start, stop, new AABB(start, stop).inflate(.5),
                target -> target.isAlive() && target.isPickable() && !target.isSpectator()
                        && target != player.getVehicle() && (!(target instanceof Player other) || player.canHarmPlayer(other)));
        if (entity != null) {
            var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE);
            entity.getEntity().hurt(new DamageSource(type, player, player), SHOT_DAMAGE);
            stop = entity.getLocation();
        }
        level.playSound(null, player.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, .85f, 1.1f);
        int dots = Math.clamp((int)Math.ceil(start.distanceTo(stop)), 2, 20);
        for (int i = 1; i <= dots; i++) {
            var point = start.lerp(stop, (double)i / dots);
            level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }

    record Action(boolean reload) implements CustomPacketPayload {
        static final Type<Action> TYPE = new Type<>(OdmItems.id("apg_action"));
        static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeBoolean(value.reload()), buf -> new Action(buf.readBoolean()));
        @Override public Type<Action> type() { return TYPE; }
    }
}
