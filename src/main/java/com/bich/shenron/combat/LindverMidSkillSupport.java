package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.world.altar.AltarEncounter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Scoped Skill 5-8 safety and lifecycle. Never steers ordinary movement or other skills. */
@EventBusSubscriber(modid=ShenronMod.MODID)
public final class LindverMidSkillSupport {
    private LindverMidSkillSupport() {}
    public static boolean loaded(ServerLevel level,AABB box) {
        if(!LindverMidSkillRules.finite(box.minX,box.minY,box.minZ)
                ||!LindverMidSkillRules.finite(box.maxX,box.maxY,box.maxZ)
                ||box.minY<level.getMinBuildHeight()||box.maxY>=level.getMaxBuildHeight()
                ||Math.abs(box.minX)>29999984||Math.abs(box.maxX)>29999984
                ||Math.abs(box.minZ)>29999984||Math.abs(box.maxZ)>29999984)return false;
        int minX=Mth.floor(box.minX)>>4,maxX=Mth.floor(box.maxX)>>4;
        int minZ=Mth.floor(box.minZ)>>4,maxZ=Mth.floor(box.maxZ)>>4;
        if(maxX-minX>8||maxZ-minZ>8)return false;
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++) {
            BlockPos pos=new BlockPos(x<<4,0,z<<4);
            if(!ChunkAvailability.hasChunk(level, pos))return false;
        }
        return level.getWorldBorder().isWithinBounds(BlockPos.containing(box.minX,box.minY,box.minZ))
                &&level.getWorldBorder().isWithinBounds(BlockPos.containing(box.maxX,box.maxY,box.maxZ));
    }
    public static boolean blocksClear(ServerLevel level,AABB box) {
        return loaded(level,box)&&!level.getBlockCollisions(null,box).iterator().hasNext();
    }
    /** One swept broad-phase in open air; subdivide only when the broad box touches geometry. */
    public static boolean move(ServerLevel level,LindverEntity boss,Vec3 to) {
        if(!LindverMidSkillRules.finite(to.x,to.y,to.z))return false;
        Vec3 from=boss.position(),delta=to.subtract(from);AABB base=boss.getBoundingBox();
        AABB sweep=base.expandTowards(delta);
        if(!loaded(level,sweep))return false;
        if(AltarEncounter.fits(boss,level,sweep)&&level.noCollision(boss,sweep)) { boss.setPos(to.x,to.y,to.z);return true; }
        int samples=Math.max(1,(int)Math.ceil(delta.length()/0.26D));
        if(samples>128)return false;
        Vec3 last=from;
        for(int i=1;i<=samples;i++) {
            Vec3 at=from.lerp(to,i/(double)samples);
            AABB destination=base.move(at.subtract(from));
            if(!AltarEncounter.fits(boss,level,destination)||!level.noCollision(boss,destination)) {
                boss.setPos(last.x,last.y,last.z);return false;
            }
            last=at;
        }
        boss.setPos(to.x,to.y,to.z);return true;
    }
    public static boolean safeFloor(ServerLevel level,LindverEntity boss,Vec3 feet) {
        AABB box=boss.getBoundingBox().move(feet.subtract(boss.position()));
        if(!AltarEncounter.fits(boss,level,box)||!loaded(level,box)||!level.noCollision(boss,box))return false;
        // Check the support footprint, not just a single ray at its center.
        for(double x:new double[]{box.minX+0.05D,box.maxX-0.05D})
            for(double z:new double[]{box.minZ+0.05D,box.maxZ-0.05D}) {
                BlockPos p=BlockPos.containing(x,feet.y-0.10D,z);
                var s=level.getBlockState(p);
                if(s.getCollisionShape(level,p).isEmpty()||!s.getFluidState().isEmpty()
                        ||s.is(BlockTags.FIRE)||s.is(Blocks.MAGMA_BLOCK)||s.is(Blocks.CACTUS)
                        ||s.is(Blocks.CAMPFIRE)||s.is(Blocks.SOUL_CAMPFIRE)||s.is(Blocks.POWDER_SNOW))return false;
            }
        return true;
    }
    public static boolean validCaster(ServerLevel level,LindverEntity boss,net.minecraft.world.entity.LivingEntity target) {
        return boss.level()==level&&boss.isAlive()&&!boss.isRemoved()&&!ShenronStunHandler.isStunned(boss)
                &&LindverTacticalAI.isEnemy(level,boss,target);
    }
    @SubscribeEvent public static void beforeTick(EntityTickEvent.Pre event) {
        if(event.getEntity() instanceof LindverEntity boss&&boss.level() instanceof ServerLevel level&&boss.isAlive())
            LindverCombatController.validateMidCast(level,boss);
    }
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event) {
        if(event.getEntity() instanceof LindverEntity boss&&event.getLevel() instanceof ServerLevel level)
            LindverCombatController.cancelMidSkills(level,boss);
    }
    @SubscribeEvent public static void left(EntityLeaveLevelEvent event) {
        if(event.getEntity() instanceof LindverEntity boss&&event.getLevel() instanceof ServerLevel level)
            LindverCombatController.cancelMidSkills(level,boss);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void died(LivingDeathEvent event) {
        if(!event.isCanceled()&&event.getEntity() instanceof LindverEntity boss&&boss.level() instanceof ServerLevel level)
            LindverCombatController.cancelMidSkills(level,boss);
    }
}
