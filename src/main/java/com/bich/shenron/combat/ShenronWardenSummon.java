package com.bich.shenron.combat;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.world.altar.AltarEncounter;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.WardenMinionEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.util.Unit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import java.util.ArrayList;
import java.util.List;

/** Skill 31 minions and the ownership rules shared with older saved summons. */
@EventBusSubscriber(modid="shenronvoid")
public final class ShenronWardenSummon {
    private static final String MARK="ShenronSummonedWarden", OWNER="ShenronWardenOwner";
    private static final String EXPIRES="ShenronWardenExpiresAt", GROUP_UNTIL="ShenronWardenGroupUntil";
    public static final int EMERGENCE_TICKS = 134;
    public static final int GROUP_LIFETIME_TICKS = 1200;
    private ShenronWardenSummon(){ }
    public static boolean canSummon(ShenronBossEntity boss){
        if (com.bich.shenron.command.ForceSkillTest.active(boss)) return true;
        return boss != null && boss.level() instanceof ServerLevel && TemporalValid(boss)
                && boss.level().getGameTime() >= boss.getPersistentData().getLong(GROUP_UNTIL);
    }
    public static boolean marked(Entity e){return e instanceof Warden && ((e instanceof ShenronWardenAccess a && a.shenron$isSummoned()) || e.getPersistentData().getBoolean(MARK));}
    public static Double attribute(Entity e,Holder<Attribute> attribute){
        if(!marked(e))return null;
        if(attribute.equals(Attributes.MAX_HEALTH))return 1000000D;
        if(attribute.equals(Attributes.ARMOR))return 100D;
        if(attribute.equals(Attributes.ATTACK_DAMAGE))return 1000D;
        if(attribute.equals(Attributes.MOVEMENT_SPEED))return .3F*3D;
        return null;
    }
    public static boolean eligible(Warden w,Entity e){
        if(!(e instanceof Player p)||!p.isAlive()||p.isRemoved()||p.isCreative()||p.isSpectator()
                ||p.level()!=w.level()||w.isAlliedTo(p)||p.isAlliedTo(w))return false;
        if(w.level() instanceof ServerLevel level&&w.getPersistentData().hasUUID(OWNER)){
            Entity owner=level.getEntity(w.getPersistentData().getUUID(OWNER));
            if(!(owner instanceof ShenronBossEntity boss)||!TemporalValid(boss)
                    ||owner.isAlliedTo(p)||p.isAlliedTo(owner)||!AltarEncounter.affects(owner,p))return false;
        }
        return true;
    }
    public static boolean summon(ShenronBossEntity boss){
        if(!(boss.level() instanceof ServerLevel level)||!canSummon(boss))return false;
        List<WardenMinionEntity> group=new ArrayList<>(8);
        // Prepare all eight before adding any; abort rather than putting a Warden inside terrain.
        for(int slot=0;slot<8;slot++){
            WardenMinionEntity w=ModEntities.WARDEN_MINION.get().create(level);if(w==null)return false;
            boolean placed=false;
            for(int attempt=0;attempt<48&&!placed;attempt++){
                double a=slot*Math.PI/4+attempt*.37,r=6+(attempt%4)*2;
                double x=boss.getX()+Math.cos(a)*r,z=boss.getZ()+Math.sin(a)*r;
                for(int dy=4;dy>=-12;dy--){
                    BlockPos feet=BlockPos.containing(x,boss.getY()+dy,z),floor=feet.below();
                    if(feet.getY()<=level.getMinBuildHeight()||feet.getY()+3>=level.getMaxBuildHeight()
                            ||!ChunkAvailability.hasChunk(level, feet)||!level.getWorldBorder().isWithinBounds(feet))continue;
                    var ground=level.getBlockState(floor);
                    if(!ground.isFaceSturdy(level,floor,Direction.UP)||!ground.getFluidState().isEmpty()
                            ||ground.is(Blocks.MAGMA_BLOCK)||ground.is(Blocks.CAMPFIRE)||ground.is(Blocks.SOUL_CAMPFIRE))continue;
                    w.moveTo(x,feet.getY(),z,boss.getYRot(),0);
                    if(!AltarEncounter.fits(boss,level,w.getBoundingBox())||!level.noCollision(w)||level.containsAnyLiquid(w.getBoundingBox()))continue;
                    boolean overlaps=false;
                    for(Warden other:group)if(other.getBoundingBox().inflate(.25).intersects(w.getBoundingBox())){overlaps=true;break;}
                    if(!overlaps){placed=true;break;}
                }
            }
            if(!placed)return false;
            w.getPersistentData().putBoolean(MARK,true);
            ((ShenronWardenAccess)(Warden)w).shenron$setSummoned(true);
            w.getPersistentData().putUUID(OWNER,boss.getUUID());
            w.getPersistentData().putInt("ShenronSovereignRole",slot);
            w.getPersistentData().putLong(EXPIRES,level.getGameTime()+GROUP_LIFETIME_TICKS);
            w.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000000D);
            w.getAttribute(Attributes.ARMOR).setBaseValue(100D);
            w.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1000D);
            w.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.3F*3D);
            w.setHealth(1000000F);w.setPersistenceRequired();
            w.getBrain().setMemoryWithExpiry(MemoryModuleType.DIG_COOLDOWN,Unit.INSTANCE,1200);
            group.add(w);
        }
        List<Warden> added=new ArrayList<>(8);
        for(Warden w:group){if(!level.addFreshEntity(AltarEncounter.inherit(boss, w))){for(Warden previous:added)previous.discard();return false;}added.add(w);}
        boss.getPersistentData().putLong(GROUP_UNTIL,level.getGameTime()+GROUP_LIFETIME_TICKS);
        for(WardenMinionEntity w:group){
            Player target=nearest(level,w);
            if(target!=null){w.increaseAngerAt(target,150,false);w.setAttackTarget(target);}
            w.setPose(Pose.EMERGING);
            w.getBrain().setMemoryWithExpiry(MemoryModuleType.IS_EMERGING,Unit.INSTANCE,EMERGENCE_TICKS);
            w.openSummoningPortal(level);
        }
        level.playSound(null,boss.blockPosition(),SoundEvents.WARDEN_EMERGE,SoundSource.HOSTILE,2F,.8F);
        return true;
    }
    private static Player nearest(ServerLevel level,Warden w){
        var players=level.players().stream().filter(p->eligible(w,p)&&w.distanceToSqr(p)<96*96)
                .sorted(java.util.Comparator.comparing(Player::getUUID)).toList();
        if(!players.isEmpty())return players.get(Math.floorMod(w.getPersistentData().getInt("ShenronSovereignRole"),players.size()));
        Player best=null;double range=96*96;
        for(Player p:level.players())if(eligible(w,p)&&w.distanceToSqr(p)<range){range=w.distanceToSqr(p);best=p;}
        return best;
    }
    private static boolean TemporalValid(ShenronBossEntity b){return b.canUseFullPhase5Skills()&&b.isAlive()&&!b.isAwakening()&&!b.isDeathCharging()&&!b.isDeathCinematic()&&!b.isDeathLanding();}
    @SubscribeEvent public static void tick(EntityTickEvent.Pre event){
        if(!(event.getEntity() instanceof Warden w)||!marked(w)
                ||!(w.level() instanceof ServerLevel level))return;
        var data=w.getPersistentData();
        // Legacy saved summons did not have a lease; migrate on first tick.
        if(!data.contains(EXPIRES))data.putLong(EXPIRES,level.getGameTime()+GROUP_LIFETIME_TICKS);
        Entity found=data.hasUUID(OWNER)?level.getEntity(data.getUUID(OWNER)):null;
        if(!(found instanceof ShenronBossEntity owner)||!TemporalValid(owner)
                ||level.getGameTime()>=data.getLong(EXPIRES)){
            if (!w.isRemoved()) WardenSummonVisualPacket.publish(level, w, WardenSummonVisualPacket.Stage.DISSOLVE, w.position());
            w.discard();
            return;
        }
        if(com.bich.shenron.temporal.TemporalDominion.skip(w)
                ||w.tickCount%20!=Math.floorMod(w.getId(),20))return;
        w.getBrain().setMemoryWithExpiry(MemoryModuleType.DIG_COOLDOWN,Unit.INSTANCE,1200);
        var current=w.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        if(eligible(w,current)){w.increaseAngerAt(current,150,false);return;}
        w.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        Player next=nearest(level,w);
        if(next!=null){w.increaseAngerAt(next,150,false);w.setAttackTarget(next);}
    }

    @SubscribeEvent
    public static void killed(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Warden w
                && w.getRemovalReason() == Entity.RemovalReason.KILLED && marked(w))
            WardenSummonVisualPacket.publish(level, w, WardenSummonVisualPacket.Stage.DISSOLVE, w.position());
    }

    @SubscribeEvent
    public static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof WardenMinionEntity w)
            w.sendSummoningPortal(player);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void damage(LivingIncomingDamageEvent event){
        if(!(event.getSource().getEntity() instanceof Warden w)||!marked(w))return;
        if(!eligible(w,event.getEntity())){event.setCanceled(true);return;}
        if(event.getSource().is(DamageTypes.SONIC_BOOM)||event.getSource().is(DamageTypes.MOB_ATTACK))event.setAmount(1000F);
    }
}
