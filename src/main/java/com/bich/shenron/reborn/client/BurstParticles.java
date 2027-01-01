package com.bich.shenron.reborn.client;

import com.bich.shenron.client.renderer.GuardianCombatVfx;
import com.bich.shenron.reborn.network.BurstPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class BurstParticles {
   private BurstParticles() {}

   static void receive(BurstPayload effect) {
      var level = Minecraft.getInstance().level;
      if (level != null && level.dimension() == Level.END)
         GuardianCombatVfx.dragonBurst(level, new Vec3(effect.x(), effect.y(), effect.z()),
               effect.radius(), effect.scale(), effect.plasma());
   }
}
