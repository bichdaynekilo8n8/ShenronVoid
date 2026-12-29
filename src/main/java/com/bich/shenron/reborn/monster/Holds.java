package com.bich.shenron.reborn.monster;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;

public final class Holds {
   private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("betterenderdragon", "grab_hold");
   private static final Map<LivingEntity, Holds.Hold> HELD = new IdentityHashMap<>();

   private Holds() {
   }

   public static void register() {
      NeoForge.EVENT_BUS.addListener(Post.class, event -> tick());
      NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> releaseAll());
   }

   public static boolean isHeld(LivingEntity target) {
      return HELD.containsKey(target);
   }

   static boolean isHeldBy(LivingEntity target, Mob holder) {
      Holds.Hold hold = HELD.get(target);
      return hold != null && hold.holder() == holder;
   }

   static void hold(LivingEntity target, Mob holder, int ticks) {
      HELD.put(target, new Holds.Hold(holder, holder.level().getGameTime() + ticks));
      modify(target, Attributes.MOVEMENT_SPEED, -1.0, Operation.ADD_MULTIPLIED_TOTAL);
      modify(target, Attributes.JUMP_STRENGTH, -1.0, Operation.ADD_MULTIPLIED_TOTAL);
      modify(target, Attributes.KNOCKBACK_RESISTANCE, 1.0, Operation.ADD_VALUE);
      stop(target);
   }

   static void release(LivingEntity target) {
      if (HELD.remove(target) != null) {
         unmodify(target);
      }
   }

   static void releaseBy(Mob holder) {
      HELD.entrySet().removeIf(e -> {
         if (e.getValue().holder() != holder) return false;
         unmodify(e.getKey());
         return true;
      });
   }

   private static void tick() {
      Iterator<Entry<LivingEntity, Holds.Hold>> it = HELD.entrySet().iterator();

      while (it.hasNext()) {
         Entry<LivingEntity, Holds.Hold> entry = it.next();
         LivingEntity target = entry.getKey();
         Mob holder = entry.getValue().holder();
         boolean over = target.isRemoved()
            || target.level() != holder.level() || target.isPassenger()
            || target instanceof net.minecraft.server.level.ServerPlayer p && (p.hasDisconnected() || p.isSpectator() || p.isCreative())
            || !target.isAlive()
            || !holder.isAlive()
            || holder.isRemoved()
            || holder.level().getGameTime() >= entry.getValue().until();
         if (over) {
            it.remove();
            unmodify(target);
         } else {
            stop(target);
         }
      }
   }

   private static void releaseAll() {
      HELD.keySet().forEach(Holds::unmodify);
      HELD.clear();
   }

   private static void stop(LivingEntity target) {
      if (!(target instanceof Player)) {
         Vec3 motion = target.getDeltaMovement();
         target.setDeltaMovement(0.0, Math.min(motion.y, 0.0), 0.0);
      }
   }

   private static void modify(LivingEntity target, Holder<Attribute> attribute, double amount, Operation operation) {
      AttributeInstance instance = target.getAttribute(attribute);
      if (instance != null && !instance.hasModifier(ID)) {
         instance.addTransientModifier(new AttributeModifier(ID, amount, operation));
      }
   }

   private static void unmodify(LivingEntity target) {
      for (Holder<Attribute> attribute : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH, Attributes.KNOCKBACK_RESISTANCE)) {
         AttributeInstance instance = target.getAttribute(attribute);
         if (instance != null) {
            instance.removeModifier(ID);
         }
      }
   }

   private record Hold(Mob holder, long until) {
   }
}
