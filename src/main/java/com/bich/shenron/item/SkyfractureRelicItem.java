package com.bich.shenron.item;

import com.bich.shenron.client.renderer.SkyfractureRelicRenderer;
import com.bich.shenron.world.fracture.RealityFracture;
import com.bich.shenron.world.fracture.RelicChannel;
import com.bich.shenron.world.fracture.RelicComponents;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.UnknownGateway;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.function.Consumer;
import java.util.List;

public final class SkyfractureRelicItem extends Item implements GeoItem {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.skyfracture_relic.idle");
    private static final RelicEnergy[] ENERGIES = RelicEnergy.values();
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);

    public SkyfractureRelicItem(Properties properties) {
        super(properties);
    }

    public static boolean veiled(ItemStack stack) {
        return stack.getOrDefault(RelicComponents.VEILED.get(), false);
    }

    @Override public Component getName(ItemStack stack) {
        return veiled(stack) ? Component.translatable("item.shenronvoid.dragon_heart") : super.getName(stack);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (veiled(stack) || RelicEnergy.awakened(stack.getOrDefault(RelicComponents.ENERGY.get(), 0)))
            return InteractionResultHolder.pass(stack);
        return RelicChannel.use(player, hand) ? InteractionResultHolder.consume(stack) : InteractionResultHolder.pass(stack);
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return RelicChannel.DURATION; }

    @Override public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (user instanceof ServerPlayer player) RelicChannel.advance(player, remaining);
    }

    @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        if (user instanceof ServerPlayer player) RelicChannel.release(player);
    }

    @Override public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (user instanceof ServerPlayer player) RelicChannel.finish(player);
        return stack;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (veiled(context.getItemInHand())) return InteractionResult.PASS;
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (context.getClickedFace() != Direction.UP || context.getPlayer() == null
                || !context.getPlayer().isShiftKeyDown()) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer player) UnknownGateway.use(player, pos, context.getItemInHand());
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public boolean canFitInsideContainerItems(ItemStack stack) { return false; }

    @Override public boolean onDroppedByPlayer(ItemStack stack, net.minecraft.world.entity.player.Player player) {
        return false;
    }

    @Override public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        return RealityFracture.droppedTick(entity);
    }

    @Override public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide) RealityFracture.inventoryTick(stack, entity);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (veiled(stack)) {
            tooltip.add(Component.translatable("item.shenronvoid.dragon_heart.lore").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (stack.has(RelicComponents.ID.get())) {
            tooltip.add(Component.translatable("item.shenronvoid.skyfracture_relic.seal").withStyle(ChatFormatting.DARK_PURPLE));
            tooltip.add(Component.translatable("item.shenronvoid.skyfracture_relic.bridge").withStyle(ChatFormatting.DARK_PURPLE));
        }
        int mask = stack.getOrDefault(RelicComponents.ENERGY.get(), 0) & RelicEnergy.ALL;
        int charges = Integer.bitCount(mask);
        tooltip.add(Component.translatable("item.shenronvoid.skyfracture_relic.charge", charges,
                Component.translatable("item.shenronvoid.skyfracture_relic.stage." + charges))
                .withStyle(charges == 3 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
        for (RelicEnergy energy : ENERGIES) {
            if (energy.present(mask))
                tooltip.add(Component.translatable("item.shenronvoid.skyfracture_relic.attuned", energy.displayName())
                        .withStyle(style -> style.withColor(energy.color())));
            else tooltip.add(Component.translatable("item.shenronvoid.skyfracture_relic.missing", energy.displayName(), energy.hint())
                    .withStyle(ChatFormatting.GRAY));
        }
        if (RelicEnergy.awakened(mask))
            tooltip.add(Component.translatable("item.shenronvoid.skyfracture_relic.gateway").withStyle(ChatFormatting.LIGHT_PURPLE));
        else tooltip.add(Component.translatable("item.shenronvoid.skyfracture_relic.detection").withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("item.shenronvoid.skyfracture_relic.custody"));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animations;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "idle", 0, state -> state.setAndContinue(IDLE)));
    }

    @Override
    public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) {
        consumer.accept(new GeoRenderProvider() {
            private SkyfractureRelicRenderer renderer;

            @Override
            public SkyfractureRelicRenderer getGeoItemRenderer() {
                if (renderer == null) renderer = new SkyfractureRelicRenderer();
                return renderer;
            }
        });
    }
}
