package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import java.nio.file.*;

/** Opt-in disposable dedicated-server regression (-Dshenron.combatSmoke=true).
 * Include only this smoke source in a test run, never in a release. Restart the same test
 * server after COMBAT_P0_RESTART_CHECKPOINT; the second process must print COMBAT_P0_PASS.
 * Reflection only prepares edge cases; every tested hit uses real NeoForge damage events.
 */
@EventBusSubscriber(modid="shenronvoid")
public final class ShenronCombatFoundationSmokeTest {
    private static final boolean ENABLED=Boolean.getBoolean("shenron.combatSmoke");
    private static ServerLevel level;
    private static ShenronBossEntity rage;
    private static Pig attacker;
    private static CompoundTag unloaded;
    private static Path checkpoint;
    private static long resumeAt,deathStarted=-1;
    private static int checks,expected;
    private static final java.util.List<ShenronBossEntity> shieldProbes = new java.util.ArrayList<>();
    private static long shieldBrokenAt;
    private static boolean suppressLaser, attemptForeignHeal;
    private static boolean started,restarted,chunkReloaded,deathReloaded,finished;
    private static void check(boolean pass,String message) {
        checks++; if(!pass)throw new AssertionError("COMBAT_P0_FAIL: "+message);
    }
    private static void near(float actual,float wanted,String message) {
        check(Math.abs(actual-wanted)<.002F,message+" actual="+actual+" expected="+wanted);
    }
    private static void field(ShenronBossEntity b,String name,int value) {
        try { var f=ShenronBossEntity.class.getDeclaredField(name);f.setAccessible(true);f.setInt(b,value); }
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void hp(ShenronBossEntity b,float value) {
        try { var m=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);m.setAccessible(true);m.invoke(b,value); }
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static ShenronBossEntity fresh(int phase) {
        var b=ModEntities.SHENRON.get().create(level);check(b!=null,"factory");b.setPos(4,200,4);
        check(b.configurePhaseForCommand(phase,null),"configure phase");b.setNoAi(true);b.setNoGravity(true);
        check(level.addFreshEntity(b),"spawn");return b;
    }
    private static ShenronBossEntity load(CompoundTag tag) {
        var b=ModEntities.SHENRON.get().create(level);check(b!=null,"reload factory");b.load(tag);
        check(level.addFreshEntity(b),"reload spawn");return b;
    }
    private static void expose(ShenronBossEntity b,float health) {
        b.setShield(0);field(b,"hpDamageLockTicks",0);field(b,"specialHpProtectionTicks",0);hp(b,health);
        b.invulnerableTime=0;b.getRandom().setSeed(0); // next dodge roll >10%, deterministic
    }
    private static DamageSource attack(){return attacker.damageSources().mobAttack(attacker);}
    @SubscribeEvent public static void start(ServerStartedEvent e)throws Exception {
        if(!ENABLED)return;level=e.getServer().overworld();
        checkpoint=e.getServer().getWorldPath(LevelResource.ROOT).resolve("combat-p0-checkpoint.nbt");
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){level.setChunkForced(x,z,true);level.getChunk(x,z);}
        var old=new java.util.ArrayList<Entity>();
        for(Entity actor:level.getAllEntities())if(actor instanceof ShenronBossEntity||actor instanceof Pig)old.add(actor);
        for(Entity actor:old)actor.discard();
        attacker=EntityType.PIG.create(level);check(attacker!=null,"attacker factory");
        attacker.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);attacker.setHealth(1000);
        attacker.setPos(8,200,8);attacker.setNoAi(true);attacker.setNoGravity(true);level.addFreshEntity(attacker);
        if(Files.exists(checkpoint)) {
            var saved=NbtIo.readCompressed(checkpoint,NbtAccounter.unlimitedHeap());expected=saved.getInt("ShenronFinalRageTicks");
            check(expected==200,"disk checkpoint tick 200");rage=load(saved);restarted=true;chunkReloaded=true;started=true;
            near(rage.getHealth(),3200,"restart half HP");check(rage.isFinalRage()&&!rage.canUseFullPhase5Skills(),"restart skill lock");
            System.out.println("COMBAT_P0_RESTART_RESUMED ticks="+expected);
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void zeroDamage(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre event) {
        if (ENABLED && suppressLaser && event.getEntity() == attacker) event.setNewDamage(0F);
        if (ENABLED && attemptForeignHeal && event.getEntity() instanceof ShenronBossEntity boss)
            boss.setHealth(999F);
    }
    private static void laser(ShenronBossEntity boss) {
        try {
            var goal=new com.bich.shenron.entity.ai.ShenronPhase2CombatGoal(boss);
            var m=goal.getClass().getDeclaredMethod("fireSkyLaser",ServerLevel.class,Vec3.class);
            m.setAccessible(true);m.invoke(goal,level,attacker.position());
        } catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void damageAndPhaseChecks() {
        shieldBrokenAt = level.getGameTime();
        for (int phase : new int[]{1, 2, 3, 5}) {
            var probe = fresh(phase);
            probe.setShield(10);probe.getRandom().setSeed(0);
            probe.hurt(attack(), 100);
            near(probe.getShield(), 0, "timer fixture break phase " + phase);
            check(probe.getShieldRegenerationDelay() == 200, "all phases regenerate in 200 ticks");
            shieldProbes.add(probe);
        }
        var b=fresh(1);float initial=b.getShield();b.hurt(attack(),1000000);
        near(b.getShield(),initial-100,"one shield deduction");near(b.getHealth(),1000,"no HP loss through shield");
        for(float invalid:new float[]{-1,Float.NaN,Float.POSITIVE_INFINITY})b.hurt(attack(),invalid);
        near(b.getShield(),initial-100,"invalid damage rejected");field(b,"shieldDamageLockTicks",0);hp(b,500);
        b.hurt(attack(),1000);near(b.getShield(),initial-200,"HP passive never reduces shield loss");
        b.setShield(10);field(b,"shieldDamageLockTicks",0);b.hurt(attack(),100);
        near(b.getShield(),0,"break");near(b.getHealth(),500,"breaking hit no overflow");
        b.hurt(attack(),100);near(b.getHealth(),500,"break protection");
        expose(b,500);attemptForeignHeal=true;b.hurt(attack(),1000000);attemptForeignHeal=false;
        near(b.getHealth(),445,"cap then passive once; event cannot inject healing");
        b.heal(999);b.setHealth(999);near(b.getHealth(),445,"external healing blocked");
        b.setHealth(1);near(b.getHealth(),445,"external HP damage blocked");
        b.getAttribute(Attributes.MAX_HEALTH).setBaseValue(99999);b.enforceCombatIntegrity();near(b.getMaxHealth(),1000,"MAX_HEALTH lock");
        b.healFromDesignedMechanic(5);near(b.getHealth(),450,"authored heal preserved");
        float before=b.getShield();b.setShield(Float.NaN);near(b.getShield(),before,"NaN shield write ignored");b.discard();
        b=fresh(2);b.setShield(1000);
        Vec3 laserTargetStart=attacker.position();attacker.setPos(12,200,12);
        suppressLaser=true;laser(b);near(b.getShield(),1000,"zero-damage laser cannot heal shield");
        suppressLaser=false;laser(b);near(b.getShield(),1130,"successful laser heals once");
        attacker.setPos(laserTargetStart.x,laserTargetStart.y,laserTargetStart.z);
        attacker.setHealth(attacker.getMaxHealth());b.discard();
        for(int phase:new int[]{1,2,3}) {
            b=fresh(phase);expose(b,1);b.hurt(attack(),100);
            check(phase==1 ? b.isAwakening() : b.getCombatPhase()==phase+1,"lethal phase "+phase);near(b.getHealth(),b.getMaxHealth(),"new phase HP");
            near(b.getShield(),b.getMaxShield(),"new phase shield");var tag=b.saveWithoutId(new CompoundTag());
            b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);b=load(tag);
            check(b.getCombatPhase()==phase+1,"phase reload");near(b.getHealth(),b.getMaxHealth(),"reload HP");
            near(b.getShield(),b.getMaxShield(),"reload shield");b.discard();
        }
        b=fresh(5);hp(b, 1234.25F);b.setShield(222.5F);
        var partial = b.saveWithoutId(new CompoundTag());b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        b=load(partial);near(b.getHealth(),1234.25F,"partial HP roundtrip");
        near(b.getShield(),222.5F,"partial shield roundtrip");b.discard();
        rage=fresh(5);var copy=ModEntities.SHENRON.get().create(level);check(copy!=null,"clone factory");
        copy.initializeShadowClone(rage);copy.setPos(4,200,5);level.addFreshEntity(copy);
        check(ShenronOrbitalShields.summon(rage),"orbital fixture");
        float ward=rage.getOrbitalShieldDurability(0);
        rage.hurt(rage.damageSources().fellOutOfWorld(),1000);
        near(rage.getOrbitalShieldDurability(0),ward,"void immunity before orbital shield");
        // Clear the outer ward to exercise the actual lethal body hit below.
        for(int i=0;i<5;i++)rage.setOrbitalShieldDurability(i,0);
        float allyShield=rage.getShield();rage.hurt(copy.damageSources().mobAttack(copy),100);
        near(rage.getShield(),allyShield,"allied damage blocked");
        var shot=new Snowball(level,rage);level.addFreshEntity(shot);
        check(ShenronPhase5MeteorShower.begin(rage),"meteor fixture");
        try {
            var apply = ShenronAbyssVortex.class.getDeclaredMethod("apply", ServerLevel.class, LivingEntity.class, ShenronBossEntity.class);
            apply.setAccessible(true);apply.invoke(null, level, attacker, rage);
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        check(attacker.hasEffect(com.bich.shenron.registry.ModMobEffects.VORTEX), "vortex status fixture");
        rage.markSilverAfterglow(attacker, 100, 1);
        CelestialTerrain.get(level).enqueue(rage.getUUID(), rage.blockPosition());
        expose(rage,1);rage.hurt(attack(),100);
        check(!attacker.hasEffect(com.bich.shenron.registry.ModMobEffects.VORTEX), "vortex DoT removed immediately");
        check(!CelestialTerrain.get(level).pending(rage.getUUID()), "terrain task cancelled");
        check(rage.isFinalRage()&&rage.getFinalRageTicks()==0,"lethal enters rage at zero");
        check(copy.isRemoved()&&shot.isRemoved(),"summon/projectile immediate cleanup");
        check(!ShenronPhase5MeteorShower.active(rage),"meteor lease erased");near(rage.getHealth(),1,"fatal retains 1HP");
        System.out.println("COMBAT_P0_DAMAGE_PHASE_PASS checks="+checks);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)public static void tick(LevelTickEvent.Post e)throws Exception {
        if(!ENABLED||finished||e.getLevel()!=level)return;
        if (!shieldProbes.isEmpty()) {
            long elapsed = level.getGameTime() - shieldBrokenAt;
            for (var probe : java.util.List.copyOf(shieldProbes)) {
                if (elapsed < 200) near(probe.getShield(), 0, "no early shield regeneration");
                else {
                    near(probe.getShield(), probe.getMaxShield(), "full shield exactly at 200 ticks");
                    probe.discard();shieldProbes.remove(probe);
                }
                if (elapsed < 20) check(probe.isHpDamageLocked(), "break protection lasts 20 ticks");
                else check(!probe.isHpDamageLocked(), "break protection expires at 20 ticks");
            }
        }
        if(!started){if(!level.isPositionEntityTicking(attacker.blockPosition()))return;started=true;damageAndPhaseChecks();return;}
        if(rage==null) {
            if(level.getGameTime()<resumeAt)return;rage=load(unloaded);unloaded=null;
            check(rage.getFinalRageTicks()==expected,"unloaded time cannot advance rage");near(rage.getHealth(),1600,"reload quarter HP");
            chunkReloaded=true;return;
        }
        if(rage.isFinalRage()) {
            expected++;
            check(rage.getFinalRageTicks()==expected,"one advance per level tick actual="+rage.getFinalRageTicks()+" expected="+expected+" ticking="+level.isPositionEntityTicking(rage.blockPosition()));
            near(rage.getHealth(),RealityRules.rageHealth(6400,expected),"linear healing");rage.advanceFinalRage();
            check(rage.getFinalRageTicks()==expected,"duplicate callback cannot advance");
            Vec3 pos=rage.position();rage.knockback(20,1,1);rage.push(1,1,1);rage.teleportTo(100,100,100);
            check(!rage.randomTeleport(100,100,100,false),"random teleport blocked");
            rage.setPos(90, 90, 90);rage.moveTo(80, 80, 80, 0, 0);rage.setPosRaw(70,70,70);
            check(rage.position().equals(pos)&&rage.getDeltaMovement().lengthSqr()==0,"knockback/teleport blocked");
            rage.hurt(attack(),Float.MAX_VALUE);rage.die(attack());rage.heal(999);rage.setHealth(0);
            ShenronStunHandler.stun(rage,200,10);check(!ShenronStunHandler.isStunned(rage),"stun blocked");
            check(!ShenronCombatDamage.hitLaser(rage,attacker),"attack helper blocked");
            check(!ShenronCombatDamage.hitPhase3ThrowCollision(rage, attacker), "delayed throw blocked");
            near(ShenronCombatDamage.hitPhase3Drain(rage, attacker), 0, "delayed drain blocked");
            check(!ShenronCombatDamage.hitUncappedSword(rage, attacker), "delayed sword blocked");
            check(!ShenronSwordDamage.apply(rage, attacker, 1), "raw sword blocked");
            if (expected == 1) {
                var annihilate=ShenronPhase5AbsoluteAnnihilation.class.getDeclaredMethod("annihilate", ServerLevel.class, ShenronBossEntity.class, LivingEntity.class);
                annihilate.setAccessible(true);float beforeAnnihilation=attacker.getHealth();
                annihilate.invoke(null, level, rage, attacker);
                near(attacker.getHealth(), beforeAnnihilation, "deferred generic-kill wave blocked");
            }
            check(!attacker.hurt(rage.damageSources().mobAttack(rage),1),"lingering damage blocked");
            near(rage.getHealth(),RealityRules.rageHealth(6400,expected),"rage health protected");
            if(expected==100&&!chunkReloaded){unloaded=rage.saveWithoutId(new CompoundTag());rage.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);rage=null;resumeAt=level.getGameTime()+20;return;}
            if(expected==200&&!restarted) {
                NbtIo.writeCompressed(rage.saveWithoutId(new CompoundTag()),checkpoint);rage.discard();finished=true;
                System.out.println("COMBAT_P0_RESTART_CHECKPOINT checks="+checks);level.getServer().halt(false);
            }
        } else {
            if(deathStarted<0) {
                expected++;check(expected==400&&rage.getFinalRageTicks()==400,"death exactly at tick 400");
                check(rage.isDeathCharging(),"rage enters existing Death");
                check(!ShenronCombatDamage.hitLaser(rage, attacker), "no laser after rage");
                check(!attacker.hurt(rage.damageSources().mobAttack(rage), 1), "stale attack cannot resume during Death");
                attacker.invulnerableTime = 0;
                float waveHealth = attacker.getHealth();
                check(rage.dealDeathShockwaveDamage(attacker, 1), "authored Death damage preserved");
                check(attacker.getHealth() < waveHealth, "Death wave deals real damage");
                check(rage.saveWithoutId(new CompoundTag()).getBoolean("ShenronFinalRageUsed"),"one-shot latch saved");deathStarted=level.getGameTime();
            }
            if(!deathReloaded&&level.getGameTime()-deathStarted==40) {
                var tag=rage.saveWithoutId(new CompoundTag());rage.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);rage=load(tag);
                check(rage.isDeathCharging()&&!rage.isFinalRage(),"death reload without rage replay");deathReloaded=true;
            }
            if(rage.isRemoved()) {
                check(deathReloaded,"death reload exercised");finished=true;
                System.out.println("COMBAT_P0_PASS checks="+checks+" rageTicks=400 restart=true deathRemoved=true");level.getServer().halt(false);
            } else check(level.getGameTime()-deathStarted<1400,"death must not remain immortal");
        }
    }
}
