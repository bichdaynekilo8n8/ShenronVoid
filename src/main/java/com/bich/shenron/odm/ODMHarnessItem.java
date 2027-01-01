package com.bich.shenron.odm;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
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

public class ODMHarnessItem extends Item implements GeoItem, ICurioItem {
   private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

   public ODMHarnessItem(Properties properties) {
      super(properties);
      SingletonGeoAnimatable.registerSyncedAnimatable(this);
   }

   @Override
   public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
      if (!level.isClientSide() && entity instanceof Player) OdmHarness.migrateGear(stack);
   }

   @Override
   public boolean canEquip(SlotContext context, ItemStack stack) {
      return OdmHarness.accepts(context, OdmHarness.HARNESS_SLOT);
   }

   @Override
   public void curioTick(SlotContext context, ItemStack stack) {
      if (!context.entity().level().isClientSide()) OdmHarness.migrateGear(stack);
   }

   public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
      ItemStack gear = OdmHarness.getGear(stack);
      if (gear.isEmpty()) {
         tooltipComponents.add(Component.translatable("odm.shenronvoid.insert_gear").withStyle(ChatFormatting.GRAY));
      } else {
         tooltipComponents.add(
            Component.literal("Holding: ")
               .withStyle(ChatFormatting.GRAY)
               .append(gear.getHoverName().copy().withStyle(ChatFormatting.AQUA))
         );
      }

      super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
   }

   public void registerControllers(ControllerRegistrar controllers) {
      controllers.add(new AnimationController<>(this, "odm_harness_controller", 0, state -> PlayState.STOP));
   }

   public AnimatableInstanceCache getAnimatableInstanceCache() {
      return this.cache;
   }
}
