package com.bich.shenron.mixin.reborn;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.dimension.end.DragonRespawnAnimation;
import org.spongepowered.asm.mixin.gen.Invoker;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EndDragonFight.class)
public interface EnderDragonFightAccessor {
   @Accessor("portalLocation")
   BlockPos betterenderdragon$exitPortalLocation();

   @Accessor("respawnStage")
   DragonRespawnAnimation shenron$respawnStage();

   @Invoker("createNewDragon")
   EnderDragon shenron$createDragon();

   @Accessor("dragonKilled")
   void shenron$setDragonKilled(boolean killed);

   @Accessor("dragonUUID")
   void shenron$setDragonId(UUID id);
}
