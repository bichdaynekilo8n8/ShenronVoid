package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioChangeEvent;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

import java.util.List;

@EventBusSubscriber(modid = ShenronMod.MODID)
public final class OdmHarness {
   public static final String HARNESS_SLOT = "shenron_odm_harness";
   public static final String BOOTS_SLOT = "shenron_odm_boots";
   private static final EquipmentSlot[] LEGACY_SLOTS = {
         EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD
   };

   private OdmHarness() {
   }

   public static ItemStack getHarness(LivingEntity entity) {
      return equipped(entity, HARNESS_SLOT, OdmItems.HARNESS.get());
   }

   public static boolean hasHarness(LivingEntity entity) {
      return !getHarness(entity).isEmpty();
   }

   public static boolean hasBoots(LivingEntity entity) {
      return !equipped(entity, BOOTS_SLOT, OdmItems.BOOTS.get()).isEmpty();
   }

   private static ItemStack equipped(LivingEntity entity, String slot, Item item) {
      if (!(entity instanceof Player)) return ItemStack.EMPTY;
      return CuriosApi.getCuriosInventory(entity).flatMap(curios -> curios.findCurio(slot, 0, false))
            .map(result -> result.stack()).filter(stack -> stack.is(item)).orElse(ItemStack.EMPTY);
   }

   static boolean accepts(SlotContext context, String slot) {
      // Curios also asks with index -1 and no wearer when resolving tooltip slot names.
      return slot.equals(context.identifier()) && context.index() <= 0 && !context.cosmetic()
            && (context.entity() == null || context.entity() instanceof Player);
   }

   static void registerSlots() {
      CuriosApi.registerCurioPredicate(OdmItems.id("odm_harness"),
            result -> accepts(result.slotContext(), HARNESS_SLOT) && result.stack().is(OdmItems.HARNESS.get()));
      CuriosApi.registerCurioPredicate(OdmItems.id("odm_boots"),
            result -> accepts(result.slotContext(), BOOTS_SLOT) && result.stack().is(OdmItems.BOOTS.get()));
   }

   public static ItemStack getGear(LivingEntity entity) {
      return getGear(getHarness(entity));
   }

   public static ItemStack getGear(ItemStack harness) {
      if (harness.isEmpty()) {
         return ItemStack.EMPTY;
      }

      ItemStack gear = harness.getOrDefault(OdmItems.ODM_HARNESS_GEAR.get(), ItemContainerContents.EMPTY).copyOne();
      return isGear(gear) ? gear : ItemStack.EMPTY;
   }

   public static void setGear(ItemStack harness, ItemStack gear) {
      if (!harness.isEmpty()) {
         if (gear != null && isGear(gear)) {
            harness.set(OdmItems.ODM_HARNESS_GEAR.get(), ItemContainerContents.fromItems(List.of(gear.copyWithCount(1))));
         } else {
            harness.remove(OdmItems.ODM_HARNESS_GEAR.get());
         }
      }
   }

   static void replaceGear(Player player, ItemStack gear) {
      ItemStack harness = getHarness(player);
      if (harness.isEmpty()) return;
      if (player instanceof ServerPlayer serverPlayer && (!getGear(harness).isEmpty() || isGear(gear))) {
         equipmentChanged(serverPlayer);
      }
      setGear(harness, gear);
   }

   static void migrateGear(ItemStack harness) {
      if (harness.has(OdmItems.ODM_HARNESS_GEAR.get())) return;
      ItemContainerContents legacy = harness.get(DataComponents.CONTAINER);
      if (legacy == null) return;
      var entries = legacy.nonEmptyItems().iterator();
      if (!entries.hasNext()) return;
      ItemStack gear = entries.next();
      if (entries.hasNext() || gear.getCount() != 1 || !isGear(gear)) return;
      setGear(harness, gear);
      harness.remove(DataComponents.CONTAINER);
   }

   public static boolean isGear(ItemStack stack) {
      return !stack.isEmpty() && OdmItems.isODMGear(stack.getItem());
   }

   public static void updateGas(LivingEntity entity, int gas) {
      if (!(entity instanceof ServerPlayer)) return;
      ItemStack harness = getHarness(entity);
      ItemStack gear = getGear(harness);
      if (!isGear(gear)) return;
      OdmItems.setGasOnGear(gear, gas);
      setGear(harness, gear);
   }

   @SubscribeEvent
   static void migrate(PlayerTickEvent.Pre event) {
      if (event.getEntity() instanceof ServerPlayer player && player.isAlive()) migrateLegacyEquipment(player);
   }

   static void migrateLegacyEquipment(ServerPlayer player) {
      for (EquipmentSlot slot : LEGACY_SLOTS) {
         ItemStack stack = player.getItemBySlot(slot);
         boolean harness = stack.is(OdmItems.HARNESS.get());
         if (harness) migrateGear(stack);
         else if (!stack.is(OdmItems.BOOTS.get()) && !isGear(stack)) continue;
         String destination = harness ? HARNESS_SLOT : stack.is(OdmItems.BOOTS.get()) ? BOOTS_SLOT : null;
         ICuriosItemHandler curios = CuriosApi.getCuriosInventory(player).orElse(null);
         if (curios != null && destination != null && stack.getCount() == 1
               && canMigrateTo(curios, player, destination, stack)) {
            player.setItemSlot(slot, ItemStack.EMPTY);
            curios.setEquippedCurio(destination, 0, stack);
         } else {
            returnLegacyEquipment(player, slot, stack);
         }
      }
   }

   private static void returnLegacyEquipment(ServerPlayer player, EquipmentSlot from, ItemStack stack) {
      int free = player.getInventory().getFreeSlot();
      player.setItemSlot(from, ItemStack.EMPTY);
      if (free >= 0) {
         player.getInventory().setItem(free, stack);
      } else {
         var level = player.serverLevel();
         var drop = new ItemEntity(level, player.getX(), player.getY() + .5, player.getZ(), stack);
         drop.setDefaultPickUpDelay();
         drop.setTarget(player.getUUID());
         if (!level.addFreshEntity(drop)) player.setItemSlot(from, stack);
      }
   }

   private static boolean canMigrateTo(ICuriosItemHandler curios, Player player, String slot, ItemStack stack) {
      return curios.getStacksHandler(slot).filter(handler -> handler.getSlots() > 0)
            .filter(handler -> handler.getStacks().getStackInSlot(0).isEmpty())
            .filter(handler -> curios.isSlotActive(slot, 0))
            .isPresent() && CuriosApi.isStackValid(new SlotContext(slot, player, 0, false, true), stack);
   }

   @SubscribeEvent
   static void curioChanged(CurioChangeEvent event) {
      if (event.getEntity() instanceof ServerPlayer player && HARNESS_SLOT.equals(event.getIdentifier())
            && event.getSlotIndex() == 0 && (!event.getFrom().is(event.getTo().getItem())
            || getGear(event.getFrom()).getItem() != getGear(event.getTo()).getItem())) {
         equipmentChanged(player);
      }
   }

   private static void equipmentChanged(ServerPlayer player) {
      ODMFlight.clear(player);
      ODMBladeCombat.equipmentChanged(player);
   }
}
