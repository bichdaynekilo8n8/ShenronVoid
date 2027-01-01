package com.bich.shenron.odm;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.animatable.SingletonGeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar;
import software.bernie.geckolib.util.GeckoLibUtil;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

public class ODMBootsItem extends Item implements GeoItem, ICurioItem {
   public static final float FALL_DAMAGE_REDUCTION = 0.7F;
   private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

   public ODMBootsItem(Properties properties) {
      super(properties);
      SingletonGeoAnimatable.registerSyncedAnimatable(this);
   }

   @Override
   public boolean canEquip(SlotContext context, ItemStack stack) {
      return OdmHarness.accepts(context, OdmHarness.BOOTS_SLOT);
   }

   @Override
   public int getEnchantmentValue(ItemStack stack) { return 9; }

   @Override
   public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
      return repair.is(net.minecraft.world.item.Items.IRON_INGOT) || super.isValidRepairItem(stack, repair);
   }

   public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
      tooltipComponents.add(Component.translatable("odm.shenronvoid.fall_reduction", Math.round(FALL_DAMAGE_REDUCTION * 100))
            .withStyle(ChatFormatting.GREEN));
      super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
   }

   public void registerControllers(ControllerRegistrar controllers) {
      controllers.add(new AnimationController<>(this, "odm_boots_controller", 0, state -> PlayState.STOP));
   }

   public AnimatableInstanceCache getAnimatableInstanceCache() {
      return this.cache;
   }
}
