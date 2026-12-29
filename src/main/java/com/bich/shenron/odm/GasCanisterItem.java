package com.bich.shenron.odm;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.Item.TooltipContext;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.SingletonGeoAnimatable;
import software.bernie.geckolib.animatable.client.GeoRenderProvider;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar;
import software.bernie.geckolib.util.GeckoLibUtil;

public class GasCanisterItem extends Item implements GeoItem {
   public static final int MAX_GAS = 500;
   private static final String GAS_KEY = "CanisterGas";
   private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
   public static Consumer<Consumer<GeoRenderProvider>> clientRendererConsumer;

   public GasCanisterItem(Properties properties) {
      super(properties);
      SingletonGeoAnimatable.registerSyncedAnimatable(this);
   }

   public static int getGas(ItemStack stack) {
      CustomData customData = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      if (customData != null) {
         CompoundTag tag = customData.copyTag();
         if (tag.contains("CanisterGas")) {
            return Math.clamp(tag.getInt("CanisterGas"), 0, MAX_GAS);
         }
      }

      return 0;
   }

   public static void setGas(ItemStack stack, int amount) {
      int clamped = Math.max(0, Math.min(500, amount));
      stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> data.update(tag -> tag.putInt("CanisterGas", clamped)));
   }

   public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.getItemInHand(hand);
      if (level.isClientSide()) return InteractionResultHolder.success(stack);
      if (player.isShiftKeyDown()) {
         ItemStack leggings = OdmHarness.getGear(player);
         if (OdmItems.isODMGear(leggings.getItem())) {
            int canisterGas = getGas(stack);
            if (canisterGas <= 0) {
               return InteractionResultHolder.pass(stack);
            }

            int odmGas = OdmItems.getGasFromGear(leggings);
            int missing = OdmItems.getMaxGasForGear(leggings) - odmGas;
            if (missing <= 0) {
               return InteractionResultHolder.pass(stack);
            }

            int transfer = Math.min(canisterGas, missing);
            OdmHarness.updateGas(player, odmGas + transfer);
            setGas(stack, canisterGas - transfer);
            level.playSound(
               null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUCKET_FILL_LAVA, SoundSource.PLAYERS, 1.0F, 2.0F
            );
            return InteractionResultHolder.consume(stack);
         }
      } else {
         if (ODMConfig.REALISTIC_RESOURCES.get()) {
            player.displayClientMessage(Component.translatable("odm.shenronvoid.refuel_furnace").withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
         }
         int currentGas = getGas(stack);
         if (currentGas >= 500) {
            if (!level.isClientSide()) {
               player.displayClientMessage(Component.translatable("odm.shenronvoid.canister_full").withStyle(ChatFormatting.RED), true);
            }

            return InteractionResultHolder.fail(stack);
         }

         for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack invStack = player.getInventory().getItem(i);
            if (invStack.getItem() == OdmItems.ICE_BURST_CLUSTER.get()) {
               if (!player.isCreative()) {
                  invStack.shrink(1);
               }

               setGas(stack, Math.min(currentGas + 25, 500));
               level.playSound(
                  null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUCKET_FILL_LAVA, SoundSource.PLAYERS, 1.0F, 2.0F
               );
               return InteractionResultHolder.consume(stack);
            }
         }
      }

      return InteractionResultHolder.pass(stack);
   }

   public void createGeoRenderer(Consumer<GeoRenderProvider> consumer) {
      if (clientRendererConsumer != null) {
         clientRendererConsumer.accept(consumer);
      }
   }

   public void registerControllers(ControllerRegistrar controllers) {
   }

   public AnimatableInstanceCache getAnimatableInstanceCache() {
      return this.cache;
   }

   public boolean isBarVisible(ItemStack stack) {
      return getGas(stack) > 0;
   }

   public int getBarWidth(ItemStack stack) {
      return Math.round(getGas(stack) * 13.0F / 500.0F);
   }

   public int getBarColor(ItemStack stack) {
      float ratio = getGas(stack) / 500.0F;
      int r = (int)(255.0F * (1.0F - ratio));
      int g = (int)(255.0F * ratio);
      return r << 16 | g << 8;
   }

   public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
      int gas = getGas(stack);
      ChatFormatting gasColor = gas > 250 ? ChatFormatting.AQUA : (gas > 100 ? ChatFormatting.YELLOW : ChatFormatting.RED);
      tooltipComponents.add(Component.translatable("odm.shenronvoid.gas", gas, MAX_GAS).withStyle(gasColor));
      tooltipComponents.add(Component.translatable("odm.shenronvoid.refuel").withStyle(ChatFormatting.DARK_GRAY));
      tooltipComponents.add(Component.translatable("odm.shenronvoid.transfer_gas").withStyle(ChatFormatting.DARK_GRAY));
      super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
   }
}
