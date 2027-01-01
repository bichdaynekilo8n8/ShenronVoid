package com.bich.shenron.odm;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar;
import software.bernie.geckolib.util.GeckoLibUtil;

public class ODMAPGItem extends Item implements GeoItem {
   private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
   public static final int MAX_GAS = 1000;
   private static final String GAS_KEY = "Gas";

   public ODMAPGItem(Properties properties) {
      super(properties);
   }

   public static int getGas(ItemStack stack) {
      CustomData customData = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      if (customData != null) {
         CompoundTag tag = customData.copyTag();
         if (tag.contains("Gas")) {
            return Math.clamp(tag.getInt("Gas"), 0, MAX_GAS);
         }
      }

      return MAX_GAS;
   }

   public static void setGas(ItemStack stack, int amount) {
      int clampedAmount = Math.max(0, Math.min(1000, amount));
      stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> data.update(tag -> tag.putInt("Gas", clampedAmount)));
   }

   public static boolean consumeGas(ItemStack stack, int amount, Player player) {
      if (player.isCreative()) {
         return true;
      }

      int current = getGas(stack);
      if (current <= 0) {
         return false;
      }

      setGas(stack, current - amount);
      return true;
   }

   public static boolean hasGas(ItemStack stack, Player player) {
      return player.isCreative() ? true : getGas(stack) > 0;
   }

   public void registerControllers(ControllerRegistrar controllers) {
      controllers.add(new AnimationController<>(this, 20, state -> PlayState.CONTINUE));
   }

   public AnimatableInstanceCache getAnimatableInstanceCache() {
      return this.cache;
   }

   public boolean shouldPlayAnimsWhileGamePaused() {
      return false;
   }

   public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
      int gas = getGas(stack);
      ChatFormatting gasColor = gas > 500 ? ChatFormatting.AQUA : (gas > 200 ? ChatFormatting.YELLOW : ChatFormatting.RED);
      tooltipComponents.add(Component.translatable("odm.shenronvoid.gas", gas, MAX_GAS).withStyle(gasColor));
      tooltipComponents.add(Component.translatable("odm.shenronvoid.dual_apg").withStyle(ChatFormatting.RED));
      tooltipComponents.add(Component.translatable("odm.shenronvoid.boost").withStyle(ChatFormatting.WHITE));
      tooltipComponents.add(Component.translatable("odm.shenronvoid.hold_hooks").withStyle(ChatFormatting.GRAY));
      super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
   }

}
