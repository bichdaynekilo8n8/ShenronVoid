package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ai.ShenronPhase2CombatGoal;
import com.bich.shenron.registry.ModEntities;
import com.bich.shenron.registry.ModMobEffects;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Real NeoForge/mixin regression. Opt in with -I src/test/phase5.gradle runGameTestServer. */
@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class Phase5GameTests {
    private static void hp(ShenronBossEntity boss, float value) {
        try {
            var method=ShenronBossEntity.class.getDeclaredMethod("setHealthFromBossLogic",float.class);
            method.setAccessible(true);method.invoke(boss,value);
        } catch(ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }

    @GameTest(template = "empty", batch = "phase5_injury")
    @SuppressWarnings("unchecked")
    public static void injuryPunchSendsOnlyConfirmedImpact(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(18003, 100, 3));
        Vec3 origin = Vec3.atBottomCenterOf(floor);
        level.setChunkForced(floor.getX() >> 4, floor.getZ() >> 4, true);
        var boss = ModEntities.SHENRON.get().create(level);
        boss.configurePhaseForCommand(5, null);
        boss.setPos(origin);
        boss.setNoAi(true);
        boss.setNoGravity(true);
        boss.setYRot(0);
        boss.setXRot(0);
        level.addFreshEntity(boss);
        var victim = EntityType.PIG.create(level);
        victim.setNoAi(true);
        victim.setNoGravity(true);
        victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);
        victim.setHealth(10000);
        victim.setPos(origin.add(0, 0, 4.7));
        level.addFreshEntity(victim);

        var profile = new GameProfile(UUID.randomUUID(), "InjuryObserver");
        var observer = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        observer.setPos(origin);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        List<InjuryPunchPacket> cues = new ArrayList<>();
        List<InjuryMarkPacket> marks = new ArrayList<>();
        new ServerGamePacketListenerImpl(level.getServer(), connection, observer,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    if (custom.payload() instanceof InjuryPunchPacket cue) cues.add(cue);
                    if (custom.payload() instanceof InjuryMarkPacket mark) marks.add(mark);
                }
            }
        };
        var playersField = PlayerList.class.getDeclaredField("players");
        playersField.setAccessible(true);
        var players = (List<ServerPlayer>) playersField.get(level.getServer().getPlayerList());
        players.add(observer);
        var board = level.getScoreboard();
        var team = board.addPlayerTeam("injury_probe");
        try {
            int impact = ShenronInjuryRules.IMPACT_TICK;
            ShenronPhase5InjuryPunch.tick(level, boss, victim, 0);
            ShenronPhase5InjuryPunch.tick(level, boss, victim, impact);
            h.assertTrue(cues.size() == 2 && cues.getFirst().cue() == InjuryPunchPacket.Cue.CHARGE
                            && cues.getLast().cue() == InjuryPunchPacket.Cue.HIT
                            && cues.getLast().cast().equals(cues.getFirst().cast())
                            && cues.getLast().forward().dot(boss.getLookAngle()) > .999,
                    "One confirmed hit carries the original direction and charge cast ID");
            var effect = victim.getEffect(ModMobEffects.INJURY);
            h.assertTrue(Math.abs(victim.getHealth() - 8920) < .1 && effect != null && effect.getAmplifier() == 0
                            && effect.getDuration() == ShenronInjuryRules.EFFECT_TICKS,
                    "Native hitbox edge damage and Injury duration are preserved");
            InjuryMarkPacket.startTracking(new PlayerEvent.StartTracking(observer, victim));
            h.assertTrue(marks.size() == 1 && marks.getFirst().stacks() == 1
                            && marks.getFirst().victim().equals(victim.getUUID()),
                    "A late observer receives the real effect stack");

            victim.removeEffect(ModMobEffects.INJURY);
            float health = victim.getHealth();
            for (Vec3 offset : List.of(new Vec3(0, 0, 5.5), new Vec3(0, 0, -3))) {
                victim.setPos(origin.add(offset));
                ShenronPhase5InjuryPunch.tick(level, boss, victim, impact);
                h.assertTrue(cues.getLast().cue() == InjuryPunchPacket.Cue.MISS, "Range and angle misses emit only a swing");
            }
            victim.setPos(origin.add(0, 0, 3));
            board.addPlayerToTeam(boss.getScoreboardName(), team);
            board.addPlayerToTeam(victim.getScoreboardName(), team);
            ShenronPhase5InjuryPunch.tick(level, boss, victim, impact);
            h.assertTrue(cues.getLast().cue() == InjuryPunchPacket.Cue.MISS, "Allied victim never produces an impact");
            board.removePlayerFromTeam(victim.getScoreboardName(), team);
            for (int y = 0; y < 3; y++)
                level.setBlockAndUpdate(floor.offset(0, y, 2), Blocks.OBSIDIAN.defaultBlockState());
            ShenronPhase5InjuryPunch.tick(level, boss, victim, impact);
            h.assertTrue(cues.getLast().cue() == InjuryPunchPacket.Cue.MISS && victim.getHealth() == health
                            && !victim.hasEffect(ModMobEffects.INJURY),
                    "A wall blocks combat and the impact cue");
            ShenronPhase5InjuryPunch.tick(level, boss, victim, 0);
            ShenronPhase5InjuryPunch.cancel(boss);
            h.assertTrue(cues.getLast().cue() == InjuryPunchPacket.Cue.CANCEL
                            && cues.stream().filter(cue -> cue.cue() == InjuryPunchPacket.Cue.HIT).count() == 1,
                    "Interrupted charge is cleared without generating another hit");
        } finally {
            board.removePlayerTeam(team);
            players.remove(observer);
            channel.finishAndReleaseAll();
            boss.discard();
            victim.discard();
        }
        h.succeed();
    }

    @GameTest(template="empty", timeoutTicks=2200)
    public static void inversionThenFightingRage(GameTestHelper h) {
        var level=h.getLevel();
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        var at=h.absolutePos(new BlockPos(12003,80,3));
        for(int x=-64;x<=64;x++)for(int z=-64;z<=64;z++)
            level.setBlock(at.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
        for(int x=(at.getX()-64)>>4;x<=(at.getX()+64)>>4;x++)
            for(int z=(at.getZ()-64)>>4;z<=(at.getZ()+64)>>4;z++)level.setChunkForced(x,z,true);
        var boss=ModEntities.SHENRON.get().create(level);
        h.assertTrue(boss!=null&&boss.configurePhaseForCommand(5,null),"Phase 5 fixture");
        boss.setPos(at.getX(),at.getY(),at.getZ());boss.setNoAi(true);level.addFreshEntity(boss);
        var enemy=EntityType.HUSK.create(level);
        enemy.setPos(boss.getX()+8,boss.getY(),boss.getZ());enemy.setNoAi(true);enemy.setNoGravity(true);
        enemy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);enemy.setHealth(500);
        enemy.getAttribute(Attributes.ARMOR).setBaseValue(100);
        enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1000);level.addFreshEntity(enemy);
        var patient=EntityType.PIG.create(level);
        patient.setPos(boss.getX()+10,boss.getY(),boss.getZ());patient.setNoAi(true);patient.setNoGravity(true);
        patient.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);patient.setHealth(100);level.addFreshEntity(patient);
        var modifier=new AttributeModifier(ResourceLocation.fromNamespaceAndPath("shenronvoid","inversion_probe"),
                3,AttributeModifier.Operation.ADD_VALUE);
        enemy.getAttribute(Attributes.ATTACK_DAMAGE).addTransientModifier(modifier);
        h.assertTrue(RealityInversion.begin(boss),"Skill 36 starts");
        long inversionStart=level.getGameTime();
        h.assertTrue(!RealityInversion.affected(boss),"caster excluded");
        h.assertTrue(enemy.getAttributeValue(Attributes.ARMOR)==-100,"100 armor becomes -100");
        h.assertTrue(enemy.getAttributeValue(Attributes.ATTACK_DAMAGE)==-1003,"signed attack view");
        h.assertTrue(enemy.getAttribute(Attributes.ATTACK_DAMAGE).getBaseValue()==1000,"base untouched");
        enemy.heal(20);h.assertTrue(enemy.getHealth()==480,"heal becomes corresponding damage");
        enemy.setHealth(490);h.assertTrue(enemy.getHealth()==470,"direct healing becomes damage once");
        enemy.heal(Float.NaN);h.assertTrue(Float.isFinite(enemy.getHealth()),"NaN healing ignored");
        enemy.doHurtTarget(patient);h.assertTrue(patient.getHealth()>100,"inverted attack heals victim");
        Vec3 before=enemy.position();enemy.setNoAi(false);enemy.setSpeed(.25F);enemy.setYRot(0);
        enemy.setDeltaMovement(Vec3.ZERO);
        enemy.travel(new Vec3(0,0,1));enemy.setNoAi(true);
        h.assertTrue(enemy.getDeltaMovement().z<0,"travel input reversed: velocity="+enemy.getDeltaMovement()
                +" speed="+enemy.getSpeed()+" affected="+RealityInversion.affected(enemy));enemy.setPos(before);enemy.setDeltaMovement(Vec3.ZERO);
        enemy.getAttribute(Attributes.ARMOR).setBaseValue(0);
        enemy.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE,100,0));
        RealityInversion.bypass(()->{enemy.setHealth(500);return null;});enemy.invulnerableTime=0;
        enemy.hurt(boss.damageSources().mobAttack(boss),10);
        h.assertTrue(Math.abs(enemy.getHealth()-488)<.01,"20 percent damage reduction becomes 20 percent amplification");
        enemy.removeAllEffects();enemy.getAttribute(Attributes.ARMOR).setBaseValue(100);
        var ally=ModEntities.SHENRON.get().create(level);ally.initializeShadowClone(boss);
        ally.setPos(boss.position());ally.setNoAi(true);level.addFreshEntity(ally);
        h.assertTrue(!RealityInversion.affected(ally),"allied clone excluded");ally.discard();
        var originalAttack=enemy.getAttribute(Attributes.ATTACK_DAMAGE).getModifiers();
        h.runAfterDelay(140,()->{
            h.assertTrue(level.getGameTime()-inversionStart>=140&&!RealityInversion.affected(enemy),"expires at seven seconds");
            h.assertTrue(enemy.getAttributeValue(Attributes.ARMOR)==100,"armor restored exactly");
            h.assertTrue(enemy.getAttributeValue(Attributes.ATTACK_DAMAGE)==1003
                    &&enemy.getAttribute(Attributes.ATTACK_DAMAGE).getModifiers().equals(originalAttack),"modifiers preserved");
            h.assertTrue(RealityInversion.begin(boss),"second independent cast: alive="+boss.isAlive()
                    +" phase="+boss.getCombatPhase()+" suppressed="+boss.isCombatSuppressed()
                    +" active="+RealityInversion.active(boss)+" fields="+RealityInversion.fields(level)
                    +" rage="+boss.isFinalRage()+" hp="+boss.getHealth());
            boss.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            h.assertTrue(!RealityInversion.affected(enemy),"unload immediately restores victims");
            enemy.discard();patient.discard();
        });
        h.startSequence().thenIdle(145).thenExecute(()->runRage(h,at));
    }

    private static void runRage(GameTestHelper h,BlockPos at) {
        var level=h.getLevel();
        var boss=ModEntities.SHENRON.get().create(level);boss.configurePhaseForCommand(5,null);
        boss.setPos(at.getX(),at.getY(),at.getZ());level.addFreshEntity(boss);
        var target=EntityType.PIG.create(level);target.setPos(boss.getX()+14,boss.getY(),boss.getZ());
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000000);target.setHealth(target.getMaxHealth());
        target.setNoAi(true);target.setNoGravity(true);level.addFreshEntity(target);boss.setTarget(target);
        double attack=RealityInversion.raw(()->boss.getAttributeValue(Attributes.ATTACK_DAMAGE));
        double move=RealityInversion.raw(()->boss.getAttributeValue(Attributes.MOVEMENT_SPEED));
        double speed=RealityInversion.raw(()->boss.getAttributeValue(Attributes.ATTACK_SPEED));
        hp(boss,1);boss.hurt(boss.damageSources().genericKill(),10000);
        h.assertTrue(boss.isFinalRage()&&!boss.isNoAi()&&!boss.isCombatSuppressed(),"fatal hit enters fighting Rage: hp="
                +boss.getHealth()+" shield="+boss.getShield()+" dead="+boss.isDeadOrDying());
        h.assertTrue(boss.getAttributeValue(Attributes.ATTACK_DAMAGE)==attack*2,"strength doubles once");
        h.assertTrue(boss.getAttributeValue(Attributes.MOVEMENT_SPEED)==move*2
                &&boss.getAttributeValue(Attributes.ATTACK_SPEED)==speed*2,"movement and attack speed double exactly once");
        h.assertTrue(!RealityInversion.begin(boss),"special rejected during Rage");
        h.assertTrue(!ShenronPhase2CombatGoal.requestForcedSkill(boss,"36"),"forced special rejected");
        var source=level.getServer().createCommandSourceStack().withLevel(level).withPermission(2);
        h.assertTrue(!com.bich.shenron.command.ForceSkillTest.start(source,boss,"REALITY_INVERSION")
                &&boss.isFinalRage(),"debug command cannot reset Rage to cast a special");
        h.assertTrue(com.bich.shenron.command.ForceSkillTest.start(source,boss,"INHERITED_SLASH")
                &&boss.isFinalRage()&&!boss.isNoAi(),"ordinary forced cast preserves Rage and AI");
        float targetHealth=target.getHealth();target.invulnerableTime=0;
        target.hurt(boss.damageSources().mobAttack(boss),10);
        h.assertTrue(Math.abs(targetHealth-target.getHealth()-20)<.1,"outgoing damage doubles exactly once");
        // The raw Giant Sword can legitimately kill even a million-HP dummy.
        // Preserve a live opponent for the full 900 ticks while recording accepted damage.
        com.bich.shenron.command.CommandImmortality.set(target,true);
        var timeCaster=ModEntities.SHENRON.get().create(level);timeCaster.configurePhaseForCommand(5,null);
        timeCaster.setPos(boss.position().add(25,0,0));timeCaster.setNoAi(true);timeCaster.setNoGravity(true);level.addFreshEntity(timeCaster);
        h.assertTrue(com.bich.shenron.temporal.TemporalDomain.beginCharge(timeCaster),"external time-stop fixture starts");
        Vec3 origin=boss.position();long start=level.getGameTime();
        var state=new Object(){ShenronBossEntity current=boss;int moved,casts,hits,lastSecond;long previousHits;
            boolean resumed; Vec3 last=origin; String ending="";
            int laserFiring, absoluteWaves, celestialStart=-1, celestialEnd=-1;};
        h.onEachTick(()->{
            var b=state.current;
            long age=level.getGameTime()-start;
            if(age<=165)com.bich.shenron.temporal.TemporalDomain.chargeTick(timeCaster);
            if(b.isFinalRage()) {
                h.assertTrue(!b.isNoAi()&&!b.isCombatSuppressed(),"AI enabled throughout Rage");
                h.assertTrue(!b.isBasicAttackMovementLocked(),"ordinary Rage attacks never acquire a movement lock");
                h.assertTrue(!b.getCombatBrain().opportunity.positioning(),"Rage never waits on a diversity positioning lease");
                h.assertTrue(com.bich.shenron.temporal.TemporalDominion.rate(b)==1
                        &&!com.bich.shenron.temporal.TemporalDominion.skip(b),"Final Rage cannot be frozen by an external time field");
                h.assertTrue(b.getFinalRageTicks()<=900,"clock bounded");
                float expected=RealityRules.rageHealth(b.getMaxHealth(),b.getFinalRageTicks());
                h.assertTrue(Math.abs(b.getHealth()-expected)<.01,"server recovery follows clock");
                b.hurt(b.damageSources().genericKill(),Float.MAX_VALUE);b.setHealth(0);b.die(b.damageSources().genericKill());
                h.assertTrue(b.getHealth()==expected&&b.isFinalRage(),"damage/direct writes/death cannot interrupt Rage");
                h.assertTrue(b.getAttributeValue(Attributes.ATTACK_DAMAGE)==attack*2,"no stacking");
                if(b.position().distanceToSqr(state.last)>.0001)state.moved++;
                state.last=b.position();
                String skill=ShenronPhase2CombatGoal.getActiveSkillName(b);
                int tick = b.getFinalRageTicks();
                if (!level.getEntitiesOfClass(com.bich.shenron.entity.LindverEntity.class,
                        b.getBoundingBox().inflate(80), shade -> shade.isPhaseFiveUltimateShadow()
                                && shade.getUltimateLaserPhase()==2 && ShenronPhase5LindverShadow.belongsTo(shade,b)).isEmpty())
                    state.laserFiring++;
                if (ShenronPhase5AbsoluteAnnihilation.releasedInRage(b) && ShenronPhase5AbsoluteAnnihilation.active(b))
                    state.absoluteWaves++;
                if (CelestialAnnihilation.casting(b) && state.celestialStart < 0) state.celestialStart = tick;
                if (!CelestialAnnihilation.casting(b) && state.celestialStart >= 0 && state.celestialEnd < 0)
                    state.celestialEnd = tick;
                h.assertTrue(!RealityRules.special(skill.replace("QUEUED_","")),"only ordinary casts");
                if(!skill.equals("IDLE")||b.isComboAttackActive())state.casts++;
                // Released projectiles/fields continue offense after their casting pose ends.
                long acceptedHits=target.getPersistentData().getLong("ShenronImmortalHits");
                if(b.getFinalRageTicks()>=880)state.ending="t="+b.getFinalRageTicks()+" skill="+skill+" distance="+b.distanceTo(target)
                        +" position="+b.position()+" target="+target.position()+" brain="+b.getCombatBrain().state()
                        +" plan="+b.getCombatBrain().opportunity.skill()+" special="+b.isSpecialSkillCasting();
                if (b.getFinalRageTicks() >= 880 && (!skill.equals("IDLE") || b.isComboAttackActive()
                        || CelestialAnnihilation.casting(b) || acceptedHits > state.previousHits)) state.lastSecond++;
                state.previousHits=acceptedHits;
                if(b.getFinalRageTicks()%20==0){
                    b.setTarget(target);
                    target.setPos(at.getX()+Math.sin(age*.03)*12,at.getY()+2,at.getZ()+Math.cos(age*.03)*12);
                }
                if(b.getFinalRageTicks()==450&&!state.resumed){
                    CompoundTag tag=b.saveWithoutId(new CompoundTag());b.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    var restored=ModEntities.SHENRON.get().create(level);restored.load(tag);level.addFreshEntity(restored);
                    restored.setTarget(target);state.current=restored;state.resumed=true;
                    h.assertTrue(restored.isFinalRage()&&!restored.isNoAi(),"reload resumes fighting Rage");
                }
                h.assertTrue(age<905,"Rage cannot stall indefinitely");
            } else if(!b.isRemoved()) {
                h.assertTrue(b.getFinalRageTicks()==900&&b.isCombatSuppressed(),"tick 900 enters existing Death");
                h.assertTrue(!com.bich.shenron.command.ForceSkillTest.start(source,b,"INHERITED_SLASH")
                        &&b.isCombatSuppressed(),"manual test cannot resurrect an active Death Cinematic");
                h.assertTrue(state.moved>40&&state.casts>30,"sustained pursuit and ordinary skills");
                h.assertTrue(state.laserFiring >= 59 && state.absoluteWaves >= 39
                                && state.celestialStart >= RealityRules.RAGE_CELESTIAL_EARLIEST
                                && state.celestialEnd - state.celestialStart >= 599 && state.celestialEnd < 900,
                        "All three ultimates finish inside Rage: laser=" + state.laserFiring + " wave=" + state.absoluteWaves
                                + " Celestial=" + state.celestialStart + ".." + state.celestialEnd);
                h.assertTrue(state.lastSecond>0,"offense continues in the final second: "+state.ending);
                h.assertTrue(target.getPersistentData().getLong("ShenronImmortalHits")>0,"Rage attacks reached the native damage pipeline");
                h.assertTrue(b.saveWithoutId(new CompoundTag()).getBoolean("ShenronFinalRageUsed"),"one-shot latch persists");
                b.die(b.damageSources().genericKill());h.assertTrue(!b.isFinalRage(),"Death cannot trigger Rage twice");
            } else {
                h.assertTrue(state.resumed,"reload covered");target.discard();timeCaster.discard();
                System.out.println("PHASE5_PASS ticks=900 moved="+state.moved+" castTicks="+state.casts
                        +" laserFire="+state.laserFiring+" absoluteWave="+state.absoluteWaves
                        +" celestial="+state.celestialStart+".."+state.celestialEnd);
                h.succeed();
            }
        });
    }
}
