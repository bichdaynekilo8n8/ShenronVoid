#!/usr/bin/env python3
"""Focused production-code harness using explicit API doubles (Java 21).
Compiles the actual controller, SavedData, max-health mixin and pure rules.
Copies vitality/phase methods verbatim from production into minimal entity doubles.
This does NOT verify NeoForge event dispatch, Java 21 build, rendering or navigation.
"""
import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile

STUBS = {'com/bich/shenron/ShenronMod.java': 'package com.bich.shenron;\n'
                                     'public class ShenronMod { public static final String '
                                     'MODID="shenronvoid";\n'
                                     ' public static final Log LOGGER=new Log(); public static class Log {\n'
                                     ' public void debug(String s,Object...x){} public void warn(String '
                                     's,Object...x){} } }',
 'net/minecraft/nbt/CompoundTag.java': 'package net.minecraft.nbt; import java.util.*;\n'
                                       'public class CompoundTag { public final Map<String,Object> data=new '
                                       'HashMap<>();\n'
                                       ' public boolean hasUUID(String s){return data.get(s) instanceof '
                                       'UUID;} public UUID getUUID(String s){return (UUID)data.get(s);}\n'
                                       ' public void putUUID(String s,UUID v){data.put(s,v);} public boolean '
                                       'contains(String s){return data.containsKey(s);}\n'
                                       ' public void remove(String s){data.remove(s);} public int '
                                       'getInt(String s){return '
                                       '((Number)data.getOrDefault(s,0)).intValue();}\n'
                                       ' public void putInt(String s,int v){data.put(s,v);} public long '
                                       'getLong(String s){return '
                                       '((Number)data.getOrDefault(s,0L)).longValue();}\n'
                                       ' public void putLong(String s,long v){data.put(s,v);} public boolean '
                                       'getBoolean(String s){return Boolean.TRUE.equals(data.get(s));}\n'
                                       ' public float getFloat(String k){return '
                                       '((Number)data.getOrDefault(k,0f)).floatValue();}\n'
                                       ' public double getDouble(String k){return '
                                       '((Number)data.getOrDefault(k,0d)).doubleValue();}\n'
                                       ' public void putFloat(String k,float v){data.put(k,v);} public void '
                                       'putDouble(String k,double v){data.put(k,v);}\n'
                                       ' public void put(String k,Object v){data.put(k,v);} public ListTag '
                                       'getList(String k,int t){return (ListTag)data.getOrDefault(k,new '
                                       'ListTag());}\n'
                                       ' public void putBoolean(String s,boolean v){data.put(s,v);} }',
 'net/minecraft/core/BlockPos.java': 'package net.minecraft.core;\n'
                                     'public record BlockPos(long packed) { public static BlockPos of(long '
                                     'p){return new BlockPos(p);} public long asLong(){return packed;} }',
 'net/minecraft/world/level/ChunkPos.java': 'package net.minecraft.world.level; import '
                                            'net.minecraft.core.BlockPos;\n'
                                            'public record ChunkPos(BlockPos pos) { public long '
                                            'toLong(){return pos.asLong();} }',
 'net/minecraft/world/phys/Vec3.java': 'package net.minecraft.world.phys;\n'
                                       'public class Vec3 { public static final Vec3 ZERO=new Vec3(0,0,0); '
                                       'public final double x,y,z; public Vec3(double x,double y,double '
                                       'z){this.x=x;this.y=y;this.z=z;} }',
 'net/minecraft/world/phys/AABB.java': 'package net.minecraft.world.phys; public class AABB {\n'
                                       ' public AABB(double a,double b,double c,double d,double e,double '
                                       'f){} public AABB inflate(double a,double b,double c){return this;} }',
 'net/minecraft/core/Holder.java': 'package net.minecraft.core; public record Holder<T>(T value) {}',
 'net/minecraft/world/entity/ai/attributes/Attribute.java': 'package '
                                                            'net.minecraft.world.entity.ai.attributes; '
                                                            'public class Attribute {}',
 'net/minecraft/world/entity/ai/attributes/Attributes.java': 'package '
                                                             'net.minecraft.world.entity.ai.attributes; '
                                                             'import net.minecraft.core.Holder;\n'
                                                             'public class Attributes { public static final '
                                                             'Holder<Attribute> MAX_HEALTH=new Holder<>(new '
                                                             'Attribute()); }',
 'net/minecraft/world/entity/ai/attributes/AttributeInstance.java': 'package '
                                                                    'net.minecraft.world.entity.ai.attributes;\n'
                                                                    'public class AttributeInstance { public '
                                                                    'double base=1000; public double '
                                                                    'getBaseValue(){return base;} public '
                                                                    'void setBaseValue(double v){base=v;} }',
 'net/minecraft/world/effect/MobEffectCategory.java': 'package net.minecraft.world.effect; public enum '
                                                      'MobEffectCategory {BENEFICIAL,HARMFUL}',
 'net/minecraft/world/effect/MobEffectInstance.java': 'package net.minecraft.world.effect; import '
                                                      'net.minecraft.core.Holder;\n'
                                                      'public class MobEffectInstance {public Holder<Effect> '
                                                      'getEffect(){return new Holder<>(new Effect());}\n'
                                                      ' public static class Effect {public MobEffectCategory '
                                                      'getCategory(){return MobEffectCategory.BENEFICIAL;}} '
                                                      '}',
 'net/minecraft/world/entity/Entity.java': 'package net.minecraft.world.entity; import java.util.*; import '
                                           'net.minecraft.server.level.ServerLevel;\n'
                                           'import net.minecraft.core.BlockPos; import '
                                           'net.minecraft.nbt.CompoundTag; import '
                                           'net.minecraft.world.phys.AABB;\n'
                                           'public class Entity extends '
                                           'com.bich.shenron.mixin.LivingEntityMaxHealthMixin {\n'
                                           ' public UUID id=UUID.randomUUID(); public ServerLevel level; '
                                           'public boolean removed; public final CompoundTag tag=new '
                                           'CompoundTag();\n'
                                           ' public RemovalReason reason; public enum RemovalReason '
                                           '{KILLED,DISCARDED,UNLOADED_TO_CHUNK;\n'
                                           ' public boolean shouldDestroy(){return '
                                           'this!=UNLOADED_TO_CHUNK;}}\n'
                                           ' public ServerLevel level(){return level;} public UUID '
                                           'getUUID(){return id;} public CompoundTag '
                                           'getPersistentData(){return tag;}\n'
                                           ' public boolean isAlive(){return !removed;} public boolean '
                                           'isRemoved(){return removed;} public void '
                                           'discard(){removed=true;reason=RemovalReason.DISCARDED;}\n'
                                           ' public BlockPos blockPosition(){return new BlockPos(0);} public '
                                           'double getX(){return 0;} public double getY(){return 64;} public '
                                           'double getZ(){return 0;}\n'
                                           ' public void setPos(double x,double y,double z){} public boolean '
                                           'noPhysics;\n'
                                           ' public AABB getBoundingBox(){return new AABB(0,0,0,1,1,1);} '
                                           'public RemovalReason getRemovalReason(){return reason;}\n'
                                           ' public boolean isAlliedTo(Entity other){return false;}\n'
                                           '}',
 'net/minecraft/world/entity/LivingEntity.java': 'package net.minecraft.world.entity;\n'
                                                 'import java.util.*; import net.minecraft.world.effect.*; '
                                                 'import net.minecraft.core.Holder;\n'
                                                 'import net.minecraft.world.entity.ai.attributes.*; import '
                                                 'org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;\n'
                                                 'public class LivingEntity extends Entity { public float '
                                                 'health=1000; public final AttributeInstance maximum=new '
                                                 'AttributeInstance();\n'
                                                 ' public int deathTime; public boolean '
                                                 'isDeadOrDying(){return health<=0;}\n'
                                                 ' public void '
                                                 'addAdditionalSaveData(net.minecraft.nbt.CompoundTag '
                                                 't){t.putFloat("Health",health);t.put("Persistent",tag);}\n'
                                                 ' public void '
                                                 'readAdditionalSaveData(net.minecraft.nbt.CompoundTag t){\n'
                                                 ' '
                                                 'if(t.contains("Persistent"))tag.data.putAll(((net.minecraft.nbt.CompoundTag)t.data.get("Persistent")).data);\n'
                                                 ' health=Math.min(t.getFloat("Health"),getMaxHealth());}\n'
                                                 ' public float getHealth(){return health;} public void '
                                                 'setHealth(float h){health=Math.min(h,getMaxHealth());}\n'
                                                 ' public AttributeInstance getAttribute(Holder<Attribute> '
                                                 'a){return maximum;}\n'
                                                 " // Emulate vanilla's attribute cap; invoke the REAL "
                                                 'production mixin head injections.\n'
                                                 ' private <T> T inject(String name,T '
                                                 'fallback,Object...args) {\n'
                                                 '  try { var cb=new CallbackInfoReturnable<T>(); Class<?>[] '
                                                 'types=args.length==0?new '
                                                 'Class<?>[]{CallbackInfoReturnable.class}:new '
                                                 'Class<?>[]{Holder.class,CallbackInfoReturnable.class};\n'
                                                 '   var '
                                                 'method=com.bich.shenron.mixin.LivingEntityMaxHealthMixin.class.getDeclaredMethod(name,types); '
                                                 'method.setAccessible(true);\n'
                                                 '   if(args.length==0)method.invoke(this,cb);else '
                                                 'method.invoke(this,args[0],cb);return '
                                                 'cb.value==null?fallback:cb.value;\n'
                                                 '  }catch(Exception e){throw new RuntimeException(e);} }\n'
                                                 ' public float getMaxHealth(){return '
                                                 'inject("shenronvoid$lockMaximumHealth",(float)Math.min(1024,maximum.base));}\n'
                                                 ' public double getAttributeValue(Holder<Attribute> '
                                                 'a){return '
                                                 'inject("shenronvoid$lockMaximumHealthAttributeValue",Math.min(1024,maximum.base),a);}\n'
                                                 ' public double getAttributeBaseValue(Holder<Attribute> '
                                                 'a){return '
                                                 'inject("shenronvoid$lockMaximumHealthAttributeBaseValue",maximum.base,a);}\n'
                                                 ' public List<MobEffectInstance> getActiveEffects(){return '
                                                 'List.of();} public void '
                                                 'removeEffect(Holder<MobEffectInstance.Effect> e){}\n'
                                                 '}',
 'net/minecraft/server/level/ServerLevel.java': 'package net.minecraft.server.level;\n'
                                                'import java.util.*; import java.util.function.Predicate; '
                                                'import net.minecraft.world.entity.*; import '
                                                'net.minecraft.world.phys.AABB;\n'
                                                'public class ServerLevel {public boolean '
                                                'loaded,isClientSide=false; public long now; public int '
                                                'tickets;\n'
                                                ' public final Map<UUID,Entity> entities=new HashMap<>(); '
                                                'public Entity getEntity(UUID id){return entities.get(id);}\n'
                                                ' public Server getServer(){return new Server();} public '
                                                'class Server {public ServerLevel overworld(){return '
                                                'ServerLevel.this;}}\n'
                                                ' public final Storage storage=new Storage();public Storage '
                                                'getDataStorage(){return storage;}\n'
                                                ' public class Storage {public '
                                                'java.util.Map<String,net.minecraft.world.level.saveddata.SavedData> '
                                                'values=new java.util.HashMap<>();\n'
                                                ' @SuppressWarnings("unchecked") public <T extends '
                                                'net.minecraft.world.level.saveddata.SavedData> T '
                                                'computeIfAbsent(net.minecraft.world.level.saveddata.SavedData.Factory<T> '
                                                'f,String n){return '
                                                '(T)values.computeIfAbsent(n,k->f.constructor().get());}}\n'
                                                ' public boolean areEntitiesLoaded(long pos){return loaded;} '
                                                'public long getGameTime(){return now;}\n'
                                                ' public Source getChunkSource(){return new Source();} '
                                                'public class Source {public void addRegionTicket(Object '
                                                't,Object p,int n,Object key){tickets++;}}\n'
                                                ' public void sendParticles(Object p,double x,double '
                                                'y,double z,int n,double a,double b,double c,double speed){} '
                                                'public int getMinBuildHeight(){return -64;} public int '
                                                'getMaxBuildHeight(){return 320;}\n'
                                                ' public <T> List<T> getEntitiesOfClass(Class<T> c,AABB '
                                                'b,Predicate<T> p){return List.of();}\n'
                                                '}',
 'net/minecraft/server/level/TicketType.java': 'package net.minecraft.server.level; public class TicketType '
                                               '{public static final Object PORTAL=new Object();}',
 'com/bich/shenron/entity/LindverEntity.java': 'package com.bich.shenron.entity;\n'
                                               'import net.minecraft.world.entity.LivingEntity;import '
                                               'net.minecraft.world.entity.ai.attributes.Attributes;\n'
                                               'import net.minecraft.util.Mth;import '
                                               'net.minecraft.nbt.CompoundTag;\n'
                                               'public class LindverEntity extends LivingEntity {\n'
                                               ' public ShenronBossEntity phaseFourOwner;public boolean '
                                               'noAI;public int summon,mode;public double actionClock;\n'
                                               ' public Object target=new Object(),path=new Object();public '
                                               'static final int SUMMON_DURATION_TICKS=40;\n'
                                               ' public static final String '
                                               'DATA_BOSS_MAX_HEALTH="max",DATA_SUMMON_TICKS="summon";\n'
                                               ' public final Data entityData=new Data(); public static '
                                               'class Data {public java.util.Map<String,Object> m=new '
                                               'java.util.HashMap<>();\n'
                                               ' @SuppressWarnings("unchecked") public <T>T get(String '
                                               'k){return (T)m.getOrDefault(k,0f);} public void set(String '
                                               'k,Object v){m.put(k,v);}}\n'
                                               ' public ShenronBossEntity getPhaseFourOwnerHandle(){return '
                                               'phaseFourOwner;}\n'
                                               ' public void setPhaseFourOwnerHandle(ShenronBossEntity '
                                               'b){phaseFourOwner=b;}\n'
                                               ' public int getSummonTicksRemaining(){return summon;} public '
                                               'void forceHealth(float hp){health=hp;}\n'
                                               ' /*VITAL_METHODS*/\n'
                                               '}',
 'com/bich/shenron/entity/ShenronBossEntity.java': 'package com.bich.shenron.entity;\n'
                                                   'import java.util.*;import '
                                                   'net.minecraft.world.phys.Vec3;import '
                                                   'com.bich.shenron.combat.*;import '
                                                   'net.minecraft.world.entity.LivingEntity;\n'
                                                   'import net.minecraft.server.level.ServerLevel;import '
                                                   'net.minecraft.core.particles.ParticleTypes;\n'
                                                   'public class ShenronBossEntity extends LivingEntity {\n'
                                                   ' public boolean phase4=true;public UUID '
                                                   'phase4LindverUUID;public int tracks,updates,shockwaves;\n'
                                                   ' public boolean '
                                                   'invulnerable,invisible=true,noAI=true,noGravity;public '
                                                   'Object phase4ConfiguredBody,phase4BodyHandle;\n'
                                                   ' public int '
                                                   'hpDamageLockTicks,specialHpProtectionTicks,shieldRegenTicks,awakeningTicks,tickCount,nextFlightDecisionTick;\n'
                                                   ' public double awakeningStartY;public boolean '
                                                   'phase2SkillCasting,phase2FlightMovementLocked;\n'
                                                   ' public static final int '
                                                   'PHASE_FIVE=5,AWAKENING_DURATION=200;\n'
                                                   ' public static final String '
                                                   'DATA_PHASE="phase",DATA_PHASE5_AWAKENING_TICKS="remaining";\n'
                                                   ' public final LindverEntity.Data entityData=new '
                                                   'LindverEntity.Data();\n'
                                                   ' public boolean isPhase4(){return phase4;}public boolean '
                                                   'isPhase5(){return !phase4;}\n'
                                                   ' public UUID getPhaseFourLindverUUID(){return '
                                                   'phase4LindverUUID;}\n'
                                                   ' public boolean bindPhaseFourBody(LindverEntity '
                                                   'b){if(!isAlive()||!phase4||phase4LindverUUID!=null&&!phase4LindverUUID.equals(b.id))return '
                                                   'false;\n'
                                                   ' '
                                                   'if(!id.equals(b.tag.getUUID(ShenronPhase4Controller.OWNER_TAG)))return '
                                                   'false;phase4LindverUUID=b.id;b.phaseFourOwner=this;return '
                                                   'true;}\n'
                                                   ' public void trackPhaseFourBody(LindverEntity '
                                                   'b){tracks++;}\n'
                                                   ' public boolean isMaximumHealthLockActive(){return '
                                                   'true;} public float getLockedMaximumHealth(){return '
                                                   '3000;}\n'
                                                   ' public void releasePhaseFourRecoveryTicket(){}public '
                                                   'void enforceMaximumHealth(){phase4=false;}\n'
                                                   ' public void setHealthFromBossLogic(float '
                                                   'h){health=h;}public void restoreFullShield(){}\n'
                                                   ' public void setInvulnerable(boolean v){invulnerable=v;} '
                                                   'public void setInvisible(boolean v){invisible=v;}\n'
                                                   ' public void setNoAi(boolean v){noAI=v;} public void '
                                                   'setNoGravity(boolean v){noGravity=v;}\n'
                                                   ' public void setAirborne(boolean v){}public void '
                                                   'ensurePhase2FlightNavigation(){}\n'
                                                   ' public void setDeltaMovement(Object v){}public void '
                                                   'stopTriggeredAnim(String a,Object b){}\n'
                                                   ' public void updateBossBar(){updates++;}public void '
                                                   'updateShieldBossBar(){}\n'
                                                   ' public static class Navigation {public void '
                                                   'stop(){}}public Navigation getNavigation(){return new '
                                                   'Navigation();}\n'
                                                   ' public void setTargetFromBossLogic(Object v){}public '
                                                   'void cancelComboAttack(){}public void '
                                                   'updateAwakeningFlight(){}\n'
                                                   ' public void spawnAwakeningEffects(){}public void '
                                                   'performAwakeningShockwave(){shockwaves++;}\n'
                                                   ' public void '
                                                   'advanceAwakening(){tickPhaseFiveAwakening();}\n'
                                                   ' /*PHASE_METHODS*/\n'
                                                   '}',
 'com/bich/shenron/combat/LindverCombatController.java': 'package com.bich.shenron.combat;import '
                                                         'com.bich.shenron.entity.LindverEntity;\n'
                                                         'public class LindverCombatController {public '
                                                         'static void configurePhaseFourBoss(LindverEntity '
                                                         'b){b.initializePhaseFourBoss();b.noAI=false;}}',
 'com/bich/shenron/combat/LindverTacticalAI.java': 'package com.bich.shenron.combat; import '
                                                   'com.bich.shenron.entity.*; import '
                                                   'net.minecraft.server.level.ServerLevel; import '
                                                   'net.minecraft.world.phys.Vec3;\n'
                                                   'public class LindverTacticalAI {public static boolean '
                                                   'canStandAt(ServerLevel l,LindverEntity b,Vec3 v){return '
                                                   'true;}}',
 'net/neoforged/bus/api/EventPriority.java': 'package net.neoforged.bus.api; public enum EventPriority '
                                             '{HIGHEST,NORMAL,LOWEST}',
 'net/neoforged/bus/api/SubscribeEvent.java': 'package net.neoforged.bus.api; public @interface '
                                              'SubscribeEvent { EventPriority priority() default '
                                              'EventPriority.NORMAL;}',
 'net/neoforged/fml/common/EventBusSubscriber.java': 'package net.neoforged.fml.common; public @interface '
                                                     'EventBusSubscriber {String modid();}',
 'net/neoforged/neoforge/event/tick/EntityTickEvent.java': 'package net.neoforged.neoforge.event.tick;import '
                                                           'net.minecraft.world.entity.Entity;\n'
                                                           'public class EntityTickEvent {public record '
                                                           'Post(Entity entity){public Entity '
                                                           'getEntity(){return entity;}}}',
 'net/neoforged/neoforge/event/entity/living/LivingDeathEvent.java': 'package '
                                                                     'net.neoforged.neoforge.event.entity.living;\n'
                                                                     'import '
                                                                     'net.minecraft.world.entity.LivingEntity; '
                                                                     'public class LivingDeathEvent {public '
                                                                     'LivingEntity entity;public boolean '
                                                                     'canceled;\n'
                                                                     ' public LivingDeathEvent(LivingEntity '
                                                                     'e){entity=e;}public boolean '
                                                                     'isCanceled(){return canceled;}public '
                                                                     'LivingEntity getEntity(){return '
                                                                     'entity;}}',
 'net/neoforged/neoforge/event/entity/living/MobEffectEvent.java': 'package '
                                                                   'net.neoforged.neoforge.event.entity.living;\n'
                                                                   'import '
                                                                   'net.minecraft.world.entity.LivingEntity;import '
                                                                   'net.minecraft.world.effect.MobEffectInstance;\n'
                                                                   'public class MobEffectEvent {public '
                                                                   'static class Applicable {public enum '
                                                                   'Result {DO_NOT_APPLY}\n'
                                                                   ' public LivingEntity getEntity(){return '
                                                                   'null;}public MobEffectInstance '
                                                                   'getEffectInstance(){return null;}public '
                                                                   'void setResult(Result r){}}}',
 'org/spongepowered/asm/mixin/Mixin.java': 'package org.spongepowered.asm.mixin;public @interface Mixin '
                                           '{Class<?> value();}',
 'org/spongepowered/asm/mixin/injection/At.java': 'package org.spongepowered.asm.mixin.injection;public '
                                                  '@interface At {String value();}',
 'org/spongepowered/asm/mixin/injection/Inject.java': 'package org.spongepowered.asm.mixin.injection;public '
                                                      '@interface Inject {String method();At at();boolean '
                                                      'cancellable();}',
 'org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable.java': 'package '
                                                                               'org.spongepowered.asm.mixin.injection.callback;\n'
                                                                               'public class '
                                                                               'CallbackInfoReturnable<T> '
                                                                               '{public T value;public void '
                                                                               'setReturnValue(T '
                                                                               'v){value=v;}}',
 'net/neoforged/neoforge/event/entity/EntityJoinLevelEvent.java': 'package '
                                                                  'net.neoforged.neoforge.event.entity;\n'
                                                                  'import net.minecraft.world.entity.Entity; '
                                                                  'public class EntityJoinLevelEvent {public '
                                                                  'Entity entity;public '
                                                                  'EntityJoinLevelEvent(Entity '
                                                                  'e){entity=e;}\n'
                                                                  ' public Entity getEntity(){return '
                                                                  'entity;}public Object getLevel(){return '
                                                                  'entity.level();} }',
 'net/neoforged/neoforge/event/entity/EntityLeaveLevelEvent.java': 'package '
                                                                   'net.neoforged.neoforge.event.entity;\n'
                                                                   'import '
                                                                   'net.minecraft.world.entity.Entity; '
                                                                   'public class EntityLeaveLevelEvent '
                                                                   '{public Entity entity;public '
                                                                   'EntityLeaveLevelEvent(Entity '
                                                                   'e){entity=e;}\n'
                                                                   ' public Entity getEntity(){return '
                                                                   'entity;}public Object getLevel(){return '
                                                                   'entity.level();} }',
 'net/minecraft/nbt/ListTag.java': 'package net.minecraft.nbt; public class ListTag extends '
                                   'java.util.ArrayList<CompoundTag> {public CompoundTag getCompound(int '
                                   'i){return get(i);}}',
 'net/minecraft/nbt/Tag.java': 'package net.minecraft.nbt; public class Tag {public static final int '
                               'TAG_COMPOUND=10;}',
 'net/minecraft/core/HolderLookup.java': 'package net.minecraft.core; public class HolderLookup {public '
                                         'interface Provider {}}',
 'net/minecraft/world/level/saveddata/SavedData.java': 'package net.minecraft.world.level.saveddata;\n'
                                                       'import java.util.function.*;import '
                                                       'net.minecraft.nbt.CompoundTag;import '
                                                       'net.minecraft.core.HolderLookup;\n'
                                                       'public abstract class SavedData {public boolean '
                                                       'dirty;public void setDirty(){dirty=true;}\n'
                                                       ' public abstract CompoundTag save(CompoundTag '
                                                       'tag,HolderLookup.Provider p);\n'
                                                       ' public record Factory<T extends '
                                                       'SavedData>(Supplier<T> '
                                                       'constructor,BiFunction<CompoundTag,HolderLookup.Provider,T> '
                                                       'deserializer) {}}\n',
 'net/minecraft/util/Mth.java': 'package net.minecraft.util; public class Mth {\n'
                                ' public static float clamp(float a,float lo,float hi){return '
                                'Math.max(lo,Math.min(a,hi));}\n'
                                ' public static int clamp(int a,int lo,int hi){return '
                                'Math.max(lo,Math.min(a,hi));}}',
 'net/minecraft/core/particles/ParticleTypes.java': 'package net.minecraft.core.particles;public class '
                                                    'ParticleTypes {public static final Object FLASH=new '
                                                    'Object();}'}

STUBS.update({
    'net/minecraft/world/damagesource/DamageTypes.java': 'package net.minecraft.world.damagesource;public class DamageTypes {public static final String GENERIC_KILL="kill";}',
    'net/minecraft/world/damagesource/DamageSource.java': 'package net.minecraft.world.damagesource;public class DamageSource {public String type;public DamageSource(String t){type=t;}public boolean is(String t){return t.equals(type);}}',
    'net/neoforged/neoforge/event/entity/living/LivingIncomingDamageEvent.java': 'package net.neoforged.neoforge.event.entity.living;import net.minecraft.world.entity.LivingEntity;import net.minecraft.world.damagesource.DamageSource;public class LivingIncomingDamageEvent {public LivingEntity entity;public DamageSource source;public float amount;public boolean canceled;public LivingIncomingDamageEvent(LivingEntity e,DamageSource s,float a){entity=e;source=s;amount=a;}public LivingEntity getEntity(){return entity;}public DamageSource getSource(){return source;}public float getAmount(){return amount;}public void setAmount(float a){amount=a;}public boolean isCanceled(){return canceled;}public void setCanceled(boolean v){canceled=v;}}',
    'net/neoforged/neoforge/event/entity/living/LivingDamageEvent.java': 'package net.neoforged.neoforge.event.entity.living;import net.minecraft.world.entity.LivingEntity;import net.minecraft.world.damagesource.DamageSource;public class LivingDamageEvent {public static class Pre {public LivingEntity entity;public DamageSource source;public float amount;public Pre(LivingEntity e,DamageSource s,float a){entity=e;source=s;amount=a;}public LivingEntity getEntity(){return entity;}public DamageSource getSource(){return source;}public float getNewDamage(){return amount;}public void setNewDamage(float a){amount=a;}} public static class Post extends Pre {public Post(LivingEntity e,DamageSource s,float a){super(e,s,a);}}}',
    'com/bich/shenron/combat/LindverHomingBarrageSystem.java': 'package com.bich.shenron.combat;import com.bich.shenron.entity.LindverEntity;public class LindverHomingBarrageSystem {public static boolean isActive(LindverEntity b){return false;}}',
})
STUBS['net/minecraft/world/entity/ai/attributes/Attributes.java'] = STUBS['net/minecraft/world/entity/ai/attributes/Attributes.java'].replace('MAX_HEALTH=new Holder<>(new Attribute());','MAX_HEALTH=new Holder<>(new Attribute()),ATTACK_DAMAGE=new Holder<>(new Attribute());')
STUBS['net/minecraft/world/entity/LivingEntity.java'] = STUBS['net/minecraft/world/entity/LivingEntity.java'].replace(' public int deathTime;', ' public boolean hurt(net.minecraft.world.damagesource.DamageSource s,float amount){health-=amount;return true;} public int deathTime;').replace('public double getAttributeValue(Holder<Attribute> a){return', 'public double getAttributeValue(Holder<Attribute> a){if(a.equals(Attributes.ATTACK_DAMAGE))return 36;return')
STUBS['com/bich/shenron/entity/LindverEntity.java'] = STUBS['com/bich/shenron/entity/LindverEntity.java'].replace('public int getSummonTicksRemaining()', 'public boolean isSummoning(){return summon>0;} public int getSummonTicksRemaining()')
STUBS['com/bich/shenron/combat/LindverCombatController.java'] = '''package com.bich.shenron.combat;
import com.bich.shenron.entity.LindverEntity;import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.damagesource.*;
import net.minecraft.util.Mth;import java.util.UUID;import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.entity.living.*;
public class LindverCombatController {
 public static final float MAX_DAMAGE_PER_HIT=100;public static final String LAST_DAMAGE_TICK_TAG="hit";
 private static final ThreadLocal<UUID> ATTACKER_IN_PROGRESS=new ThreadLocal<>();
 public static boolean isLindver(LindverEntity b){return b!=null;}
 public static void configurePhaseFourBoss(LindverEntity b){b.initializePhaseFourBoss();b.noAI=false;}
 /*DAMAGE_METHODS*/
}'''

STUBS['com/bich/shenron/combat/ShenronPhase3SkillSystem.java'] = 'package com.bich.shenron.combat;import com.bich.shenron.entity.ShenronBossEntity;public class ShenronPhase3SkillSystem {public static void clearForBoss(ShenronBossEntity b){}}'
STUBS['com/bich/shenron/entity/ShenronBossEntity.java'] = STUBS['com/bich/shenron/entity/ShenronBossEntity.java'].replace(
    'public boolean isPhase4(){return phase4;}public boolean isPhase5(){return !phase4;}',
    'public boolean isPhase4(){return entityData.<Integer>get(DATA_PHASE)==4;}public boolean isPhase5(){return entityData.<Integer>get(DATA_PHASE)==5;}').replace(
    '!isAlive()||!phase4||', '!isAlive()||!isPhase4()||').replace(
    'public float getLockedMaximumHealth(){return 3000;}', 'public float getLockedMaximumHealth(){return isPhase3()?2400:3000;}').replace(
    'public void enforceMaximumHealth(){phase4=false;}', 'public void enforceMaximumHealth(){}').replace(
    ' /*PHASE_METHODS*/', '''
 public ShenronBossEntity(){entityData.set(DATA_PHASE,4);entityData.set(DATA_PHASE5_AWAKENING_TICKS,0);}
 public static final int PHASE_FOUR=4;
 public static final String DATA_PHASE3_AWAKENING="p3awake",DATA_ULTIMATE_CASTING="ult",DATA_PHASE4_SUMMON_TICKS="ritual";
 public boolean counterattackRequested;public int ultimateCastTicks;public long phase4NextSpawnTick;
 public net.minecraft.core.BlockPos phase4BodyLastPos;public LivingEntity lastAttackerTarget;public UUID lastAttackerTargetUuid;
 public java.util.List<Object> phase1Projectiles=new java.util.ArrayList<>();
 public boolean isPhase3(){return entityData.<Integer>get(DATA_PHASE)==3;}public boolean isShadowClone(){return false;}
 public void rememberLastAttacker(net.minecraft.world.damagesource.DamageSource s){}
 public void releasePursuitChunkTicket(){}public boolean isValidLastAttacker(LivingEntity e){return false;}
 public boolean isValidCombatTarget(LivingEntity e){return false;}public LivingEntity getTarget(){return null;}
 public void clearRelentlessPursuitTarget(){}public UUID getShadowOwnerUUID(){return null;}
 public void dissipateShadowClone(){}public void triggerAnim(String a,String b){}
 /*PHASE_METHODS*/''').replace(
    'import java.util.*;', 'import net.minecraft.world.damagesource.*;import java.util.*;')

STUBS['net/minecraft/world/phys/AABB.java'] = STUBS['net/minecraft/world/phys/AABB.java'].replace('public AABB inflate(double a,double b,double c)', 'public AABB inflate(double a){return this;} public AABB inflate(double a,double b,double c)')

TEST = r'''package com.bich.shenron.combat;
import java.util.*;import com.bich.shenron.entity.*;import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.tick.EntityTickEvent;import net.neoforged.neoforge.event.entity.*;
import net.minecraft.world.entity.Entity;import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.ai.attributes.Attributes;
public class Phase4ControllerHarness {
 static int checks;static void check(boolean ok,String m){checks++;if(!ok)throw new AssertionError(m);}
 static class Scene {
  ServerLevel level=new ServerLevel();ShenronBossEntity owner=new ShenronBossEntity();LindverEntity body=new LindverEntity();
  Scene(){owner.level=level;body.level=level;owner.phase4LindverUUID=body.id;body.tag.putUUID(ShenronPhase4Controller.OWNER_TAG,owner.id);
   body.tag.putLong(ShenronPhase4Controller.OWNER_POS_TAG,0);level.entities.put(owner.id,owner);level.entities.put(body.id,body);
   owner.health=3000;ShenronPhase4Controller.onBodyJoined(new EntityJoinLevelEvent(body));}
  void post(){level.now++;ShenronPhase4Controller.afterBodyTick(new EntityTickEvent.Post(body));}
 }
 public static void main(String[] args)throws Exception {
  var s=new Scene();
  s.owner.entityData.set(ShenronBossEntity.DATA_PHASE,3);
  check(!s.owner.enterPhaseFourInsteadOfDying(new net.minecraft.world.damagesource.DamageSource("kill")),"Administrative Shenron kill does not enter Phase 4");
  check(s.owner.enterPhaseFourInsteadOfDying(new net.minecraft.world.damagesource.DamageSource("physical")),"Real Phase 3 lethal transition method enters Phase 4");
  check(s.owner.isPhase4()&&s.owner.health==1&&s.owner.noAI&&s.owner.invulnerable&&s.owner.noPhysics&&!s.owner.invisible,"Phase 4 entry protects waiting Shenron");
  check(!s.owner.enterPhaseFourInsteadOfDying(new net.minecraft.world.damagesource.DamageSource("physical")),"Phase 4 entry cannot repeat");
  s=new Scene();
  check(s.body.getHealth()==3000&&s.body.getMaxHealth()==3000,"Own 3000 HP without AttributeFix");
  check(s.body.getAttributeValue(Attributes.MAX_HEALTH)==3000,"MAX_HEALTH getter matches own ceiling");
  check(s.body.getAttributeBaseValue(Attributes.MAX_HEALTH)==3000,"Base maximum getter matches own ceiling");
  check(s.body.getBossShield()==2500,"Own 2500 shield");
  s.body.setHealth(777);s.owner.health=123;s.post();
  check(s.body.getHealth()==777&&s.owner.health==123,"Post never mirrors either HP pool");
  var acceleration=LindverEntity.class.getDeclaredMethod("calculateMissingHealthPercent");acceleration.setAccessible(true);
  check((int)acceleration.invoke(s.body)==74,"Acceleration reads own HP, not owner HP");
  s.body.setHealth(3000);
  check(!s.body.absorbBossShield(Float.NaN),"Reject invalid shield damage");
  for(int i=0;i<25;i++)check(s.body.absorbBossShield(100),"Independent shield hit");
  check(s.body.getBossShield()==0&&s.body.getHealth()==3000&&s.owner.health==123,"Shield breaks without HP spill or owner damage");
  CompoundTag saved=new CompoundTag();s.body.addAdditionalSaveData(saved);
  var reloaded=new LindverEntity();reloaded.level=s.level;reloaded.readAdditionalSaveData(saved);
  ShenronPhase4Controller.onBodyJoined(new EntityJoinLevelEvent(reloaded));
  check(reloaded.getHealth()==3000&&reloaded.getBossShield()==0,"Reload/configure does not heal broken shield");
  CompoundTag again=new CompoundTag();reloaded.addAdditionalSaveData(again);
  check(again.getInt("ShenronVoidLindverShieldRegen")==saved.getInt("ShenronVoidLindverShieldRegen"),"Shield regen deadline preserved");
  s=new Scene();s.level.entities.remove(s.owner.id);s.body.mode=16;s.body.actionClock=7.5;
  Object path=s.body.path,target=s.body.target;
  for(int i=0;i<1000;i++)s.post();
  check(!s.body.removed&&s.body.mode==16&&s.body.actionClock==7.5&&s.body.path==path&&s.body.target==target,"Missing owner never retires boss or resets combat");
  var recovery=new Scene();recovery.level.entities.remove(recovery.body.id);recovery.level.now=5;
  recovery.owner.recover();
  check(recovery.level.tickets==1,"A loaded owner requests a timed ticket for its unloaded linked body");
  check(recovery.owner.phase4LindverUUID.equals(recovery.body.id),"The timed request does not replace the linked identity");
  s.level.entities.put(s.owner.id,s.owner);s.post();
  check(ShenronPhase4Controller.findOwner(s.body)==s.owner,"Reconnect exact identity");
  s.owner.phase4LindverUUID=UUID.randomUUID();s.post();
  check(s.body.removed&&s.body.mode==0&&ShenronPhase4Controller.findOwner(s.body)==null, "A loaded owner rejects a stale body and clears its action");
  s=new Scene();s.body.reason=Entity.RemovalReason.UNLOADED_TO_CHUNK;
  ShenronPhase4Controller.onLindverRemoved(new EntityLeaveLevelEvent(s.body));
  check(s.owner.isPhase4(),"Chunk unload never advances phase");
  s.body.reason=Entity.RemovalReason.DISCARDED;ShenronPhase4Controller.onLindverRemoved(new EntityLeaveLevelEvent(s.body));
  check(s.owner.isPhase4(),"Discard never advances phase");
  s=new Scene();s.body.forceHealth(0);s.body.deathTime=0;s.post();check(s.owner.isPhase4(),"No uncommitted death transition");
  s.body.forceHealth(50);s.body.deathTime=0;s.post();check(s.owner.isPhase4(),"Canceled/revived death does not advance");
  s.body.forceHealth(0);s.body.deathTime=1;s.post();
  check(!s.owner.isPhase4()&&s.owner.isPhaseFiveAwakening(),"Confirmed death starts real Phase 5 transition method");
  check(!s.owner.invisible&&s.owner.invulnerable&&s.owner.noAI,"Visible protected awakening");
  int updates=s.owner.updates;s.post();check(s.owner.updates==updates,"Repeated corpse tick cannot restart phase transition");
  for(int i=1;i<ShenronPhase5Rules.DURATION;i++)s.owner.advanceAwakening();
  check(s.owner.isPhaseFiveAwakening(),"Awakening lasts its full native 400 ticks");
  s.owner.noPhysics=true;s.owner.advanceAwakening();
  check(!s.owner.isPhaseFiveAwakening()&&!s.owner.noAI&&!s.owner.invulnerable&&!s.owner.noPhysics&&s.owner.shockwaves==0,"Phase 5 resumes combat without replaying a damaging release");
  check(!s.body.removed,"Phase transition leaves native corpse/loot lifecycle intact");
  s=new Scene();s.level.entities.remove(s.owner.id);s.body.forceHealth(0);s.body.deathTime=1;s.post();
  var ledger=PhaseFourEncounterData.get(s.level);
  check(ledger.hasDied(s.body.id,s.owner.id)&&ledger.dirty,"Death while owner unloaded creates durable receipt");
  CompoundTag ledgerNbt=ledger.save(new CompoundTag(),null);
  var load=PhaseFourEncounterData.class.getDeclaredMethod("load",CompoundTag.class,net.minecraft.core.HolderLookup.Provider.class);
  load.setAccessible(true);var restored=(PhaseFourEncounterData)load.invoke(null,ledgerNbt,null);
  s.level.storage.values.put("shenronvoid_phase4_encounters",restored);
  s.owner.onLindverKilled(s.body.id);check(s.owner.isPhaseFiveAwakening(),"Receipt survives save/load before owner reconnects");
  check(!restored.hasDied(s.body.id,UUID.randomUUID()),"Receipt cannot authorize another encounter");
  s=new Scene();s.level.entities.remove(s.owner.id);
  var source=new net.minecraft.world.damagesource.DamageSource("physical");
  var incoming=new net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent(s.body,source,9000);
  LindverCombatController.onFinalIncoming(incoming);
  check(incoming.canceled&&s.body.getBossShield()==2250&&s.owner.health==3000,"Final damage caps shield drain at ten percent without spilling to HP");
  var victim=new net.minecraft.world.entity.LivingEntity();victim.level=s.level;
  check(LindverCombatController.dealAttributedDamage(s.body,victim,source,30)&&victim.health==970,"Real outgoing damage path works without owner and preserves native base");
  var pre=new net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre(s.body,source,9000);
  LindverCombatController.onStandaloneDamage(pre);check(pre.amount==0,"An intact shield blocks the HP stage");
  for(int i=0;i<9;i++)check(s.body.absorbBossShield(250),"Each capped hit drains a remaining shield segment");
  pre=new net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre(s.body,source,9000);
  LindverCombatController.onStandaloneDamage(pre);check(pre.amount==100,"After shield break the HP stage caps at 100");
  var solo=new LindverEntity();solo.level=s.level;check(solo.getMaxHealth()==1000,"Solo remains 1000 HP");
  System.out.println("PASS focused production-code harness: "+checks+" assertions; explicit API doubles, not Minecraft integration.");
 }
}'''


def method(source, signature):
    start = source.index(signature)
    brace = source.index('{', start)
    depth = 1
    end = brace + 1
    while depth:
        depth += (source[end] == '{') - (source[end] == '}')
        end += 1
    return source[start:end]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument('--jdk', type=Path)
    args = parser.parse_args()
    javac = str(args.jdk/'bin/javac') if args.jdk else shutil.which('javac')
    java = str(args.jdk/'bin/java') if args.jdk else shutil.which('java')
    if not javac or not java:
        parser.error('A JDK 21 is required')
    main_source = args.source/'src/main/java/com/bich/shenron'
    lindver = (main_source/'entity/LindverEntity.java').read_text()
    shenron = (main_source/'entity/ShenronBossEntity.java').read_text()
    combat = (main_source/'combat/LindverCombatController.java').read_text()
    vital = [method(lindver, signature) for signature in [
        'public float getBossMaximumHealth()', 'public void setBossMaximumHealth(',
        'public boolean isPhaseFourBoss()', 'public float getBossShield()', 'public float getBossMaxShield()',
        'public void initializePhaseFourBoss()', 'public boolean absorbBossShield(',
        'private int calculateMissingHealthPercent()', 'public void addAdditionalSaveData(',
        'public void readAdditionalSaveData(']]
    stubs = dict(STUBS)
    stubs['com/bich/shenron/entity/LindverEntity.java'] = stubs['com/bich/shenron/entity/LindverEntity.java'].replace(
        '/*VITAL_METHODS*/',
        'public static final float PHASE_FOUR_HEALTH=3000,PHASE_FOUR_SHIELD=2500;'
        'private float bossShield;private int shieldRegenTicks;\n'+'\n'.join(vital))
    damage = [method(combat, signature) for signature in [
        'public static void onFinalIncoming(', 'public static void onHealthDamaged(',
        'public static void onStandaloneDamage(', 'public static boolean dealAttributedDamage(',
        'public static void recordSuccessfulIncomingDamage(']]
    stubs['com/bich/shenron/combat/LindverCombatController.java'] = stubs['com/bich/shenron/combat/LindverCombatController.java'].replace(
        '/*DAMAGE_METHODS*/', '\n'.join(damage))
    phases = [method(shenron, signature) for signature in [
        'public boolean enterPhaseFourInsteadOfDying(', 'public void onLindverKilled(', 'private void enterPhaseFive()', 'private void beginPhaseFiveRitual(', 'private void recoverPhaseFourBody(',
        'public boolean isPhaseFiveAwakening()', 'private void tickPhaseFiveAwakening()']]
    stubs['com/bich/shenron/entity/ShenronBossEntity.java'] = stubs['com/bich/shenron/entity/ShenronBossEntity.java'].replace(
        '/*PHASE_METHODS*/', '\n'.join(phases))
    # Typed keys emulate SynchedEntityData's generic contract.
    stubs['com/bich/shenron/entity/LindverEntity.java'] = stubs['com/bich/shenron/entity/LindverEntity.java'].replace(
        'public static final String DATA_BOSS_MAX_HEALTH="max",DATA_SUMMON_TICKS="summon";',
        'public static class Key<T> {} public static final Key<Float> DATA_BOSS_MAX_HEALTH=new Key<>();'
        'public static final Key<Integer> DATA_SUMMON_TICKS=new Key<>();').replace(
        'java.util.Map<String,Object> m', 'java.util.Map<Object,Object> m').replace(
        'T get(String k)', 'T get(Key<T> k)').replace('void set(String k,Object v)', 'void set(Object k,Object v)')
    stubs['com/bich/shenron/entity/ShenronBossEntity.java'] = stubs['com/bich/shenron/entity/ShenronBossEntity.java'].replace(
        'public static final String DATA_PHASE="phase",DATA_PHASE5_AWAKENING_TICKS="remaining";',
        'public static final LindverEntity.Key<Integer> DATA_PHASE=new LindverEntity.Key<>(),'
        'DATA_PHASE5_AWAKENING_TICKS=new LindverEntity.Key<>();')
    # Invocation and rebirth write synced presentation state alongside the existing authority.
    stubs['net/minecraft/resources/ResourceLocation.java'] = '''package net.minecraft.resources;
        public record ResourceLocation(String value) { public static ResourceLocation parse(String text){return new ResourceLocation(text);}
        public static ResourceLocation tryParse(String text){return text.isBlank()?null:parse(text);}
        public String toString(){return value;} }'''
    stubs['net/minecraft/sounds/SoundEvents.java'] = ('package net.minecraft.sounds;public class SoundEvents {'
        'public static final Object ENCHANTMENT_TABLE_USE=new Object();}')
    stubs['com/bich/shenron/entity/ai/ShenronPhase2CombatGoal.java'] = (
        'package com.bich.shenron.entity.ai;public class ShenronPhase2CombatGoal {'
        'public static void abortForBoss(com.bich.shenron.entity.ShenronBossEntity b){}}')
    stubs['com/bich/shenron/combat/ShenronWardenSummon.java'] = (
        'package com.bich.shenron.combat;import net.minecraft.world.entity.LivingEntity;'
        'public class ShenronWardenSummon {public static boolean marked(LivingEntity e){return false;}'
        'public static Double attribute(LivingEntity e,net.minecraft.core.Holder<?> type){return null;}}')
    def members(path, declarations):
        stubs[path] = stubs[path].rstrip()[:-1] + declarations + '}'
    members('net/minecraft/core/BlockPos.java', 'public BlockPos immutable(){return this;}')
    members('net/minecraft/server/level/ServerLevel.java', '''public record Dimension(net.minecraft.resources.ResourceLocation location){}
      public Dimension dimension(){return new Dimension(new net.minecraft.resources.ResourceLocation("minecraft:overworld"));}
    ''')
    members('net/minecraft/world/damagesource/DamageSource.java', 'public net.minecraft.world.entity.Entity getEntity(){return null;}')
    members('net/minecraft/world/entity/LivingEntity.java', '''
      public float fallDistance,yBodyRot,yRot;
      public float getYRot(){return yRot;}public void setYRot(float f){yRot=f;}public void setYHeadRot(float f){}
      public net.minecraft.world.phys.Vec3 position(){return new net.minecraft.world.phys.Vec3(getX(),getY(),getZ());}
      public int getId(){return getUUID().hashCode();}
      public net.minecraft.world.damagesource.DamageSource getLastDamageSource(){return null;}
      public LivingEntity getLastHurtByMob(){return null;}
    ''')
    owner_stub = 'com/bich/shenron/entity/ShenronBossEntity.java'
    stubs[owner_stub] = stubs[owner_stub].replace('import java.util.*;',
        'import java.util.*;import net.minecraft.nbt.CompoundTag;import net.minecraft.world.entity.Entity;import net.minecraft.sounds.SoundEvents;import net.minecraft.util.Mth;import net.minecraft.core.BlockPos;import net.minecraft.world.level.ChunkPos;import net.minecraft.server.level.TicketType;')
    stubs[owner_stub] = stubs[owner_stub].replace('public java.util.List<Object> phase1Projectiles=new java.util.ArrayList<>();',
        'public Phase1Shots phase1Projectiles=new Phase1Shots();public static class Phase1Shots {public void clear(ShenronBossEntity owner){}}')
    members(owner_stub, '''
      static final String DATA_INVOCATION_DIMENSION="dimension",DATA_INVOCATION_GENERATION="generation",
        DATA_INVOCATION_GROUND="ground",DATA_INVOCATION_BODY="invocationBody",DATA_INVOCATION_BODY_ID="bodyId",
        DATA_INVOCATION_PAUSED="paused",DATA_CINEMATIC_SAMPLE="sample",DATA_REBIRTH_ANCHOR="rebirth",DATA_AWAKENING_TICKS="awakening",PUNISHMENT_TICK="punishment";
      Vec3 phase4RitualOrigin;float phase4RitualFacing,phase5Facing;int phase4CueMask,rebirthCueMask;
      double phase5AnchorX,phase5AnchorZ;int phase5PullTicks,phase5ShieldMendTicks;public boolean noPhysics;
      UUID phase4FocusIntent;BlockPos phase4RecoveryTicket;
      long phase4RecoveryRetry,phase4RecoveryStarted;
      public void recover(){recoverPhaseFourBody((ServerLevel)level());}
      boolean spawnPhaseFourLindver(ServerLevel level){throw new AssertionError("must not replace the linked body");}

      java.util.Set<UUID> ownedPhase2Clones=new java.util.HashSet<>(),ownedPhase3Clones=new java.util.HashSet<>();
      static final int PHASE5_AWAKENING_DURATION=com.bich.shenron.combat.ShenronPhase5Rules.DURATION;
      LivingEntity phaseFourFocus(ServerLevel level){return getTarget();}
      void invocationCue(ServerLevel level,int slot,Object sound,Vec3 at,float vol,float pitch){}
      void beginAwakeningGaze(Entity source){}
      boolean punishmentActive(){return false;}
      int punishmentTick(){return -1;}
      void resetAllSkillCooldownsForCommand(){}
      void syncRebirthFarewell(int tick){}
      public void setShield(float value){}
      public void onPhaseFourBodyDiscarded(UUID id){if(id.equals(phase4LindverUUID))phase4LindverUUID=null;}

    ''')
    body_stub = 'com/bich/shenron/entity/LindverEntity.java'
    stubs[body_stub] = stubs[body_stub].replace('package com.bich.shenron.entity;', 'package com.bich.shenron.entity;import net.minecraft.world.phys.Vec3;')
    members(body_stub, '''
      static final Key<Boolean> DATA_INVOCATION_LINKED=new Key<>(),DATA_PHASE5_SHADOW=new Key<>(),DATA_PHASE5_ULTIMATE_SHADOW=new Key<>();
      static final Key<Integer> DATA_FAREWELL_TICKS=new Key<>();
      public LindverEntity(){
        entityData.set(DATA_INVOCATION_LINKED,false);entityData.set(DATA_PHASE5_SHADOW,false);
        entityData.set(DATA_PHASE5_ULTIMATE_SHADOW,false);entityData.set(DATA_FAREWELL_TICKS,0);
      }
      boolean materializationGravity;float materializationFacing;Vec3 materializationAnchor,farewellStart,farewellAnchor;
      long offset;long temporalOffset(){return offset;}void temporalOffset(long ticks){offset=ticks;}
      boolean isPhaseFiveShadow(){return Boolean.TRUE.equals(entityData.get(DATA_PHASE5_SHADOW));}
      boolean isPhaseFiveUltimateShadow(){return Boolean.TRUE.equals(entityData.get(DATA_PHASE5_ULTIMATE_SHADOW));}
      int getFarewellTicks(){Integer ticks=entityData.get(DATA_FAREWELL_TICKS);return ticks==null?0:ticks;}
      boolean isPhaseFourFarewell(){return getFarewellTicks()>0;}
      Vec3 getFarewellAnchor(){return farewellAnchor==null?position():farewellAnchor;}
      Vec3 getFarewellStart(){return farewellStart==null?position():farewellStart;}
    ''')
    stubs['com/bich/shenron/command/ForceSkillTest.java'] = (
        'package com.bich.shenron.command;public class ForceSkillTest {'
        'public static boolean active(net.minecraft.world.entity.Entity b){return false;}}')
    stubs['com/bich/shenron/combat/ShenronPhase5Ritual.java'] = (
        'package com.bich.shenron.combat;public class ShenronPhase5Ritual {'
        'public static void tick(net.minecraft.server.level.ServerLevel level,com.bich.shenron.entity.ShenronBossEntity boss,int elapsed){}}')
    stubs['com/bich/shenron/temporal/TemporalEntityTime.java'] = (
        'package com.bich.shenron.temporal;public class TemporalEntityTime {'
        'public static long time(net.minecraft.world.entity.LivingEntity e){return e.level().getGameTime();}}')
    stubs['com/bich/shenron/combat/ServerWorldTasks.java'] = (
        'package com.bich.shenron.combat;public class ServerWorldTasks {'
        'public static void enqueue(net.minecraft.server.level.ServerLevel level,Runnable action){action.run();}}')
    stubs['net/minecraft/nbt/CompoundTag.java'] = stubs['net/minecraft/nbt/CompoundTag.java'].replace('class CompoundTag {','class CompoundTag extends Tag {')
    members('net/minecraft/nbt/CompoundTag.java',
        'public void putString(String key,String value){data.put(key,value);}'
        'public String getString(String key){return String.valueOf(data.getOrDefault(key,""));}')
    ctl_stub='com/bich/shenron/combat/LindverCombatController.java'
    stubs[ctl_stub]=stubs[ctl_stub].replace('package com.bich.shenron.combat;', 'package com.bich.shenron.combat;import net.minecraft.server.level.ServerLevel;')
    members(ctl_stub, 'static final String OWNER_MISSING_TICKS_TAG="ownerMissingTicks";'
        'static void suspendLinkedBody(ServerLevel level,LindverEntity body){body.mode=0;body.path=null;body.target=null;}')
    enemy_stub='com/bich/shenron/combat/LindverTacticalAI.java'
    if enemy_stub not in stubs:
        stubs[enemy_stub]='package com.bich.shenron.combat;public class LindverTacticalAI {}'
    members(enemy_stub, 'public static boolean isEnemy(net.minecraft.server.level.ServerLevel level,'
        'com.bich.shenron.entity.LindverEntity body,net.minecraft.world.entity.LivingEntity target)'
        '{return target!=body&&target.isAlive()&&target.level()==level&&!body.isAlliedTo(target);}')
    damage_rules=(main_source/'combat/ShenronDamageRules.java').read_text()
    constant=next(line for line in damage_rules.splitlines()
                  if 'DAMAGE_REDUCTION_PER_LOST_HEALTH =' in line)
    stubs['com/bich/shenron/combat/ShenronDamageRules.java'] = (
        'package com.bich.shenron.combat;public class ShenronDamageRules {'+constant
        +method(damage_rules,'public static float getPassiveOneDamageReduction(')
        +method(damage_rules,'public static float applyPassiveOneToHealth(')+'}')
    with tempfile.TemporaryDirectory(prefix='lindver-phase4-') as folder:
        root = Path(folder)
        for name, content in stubs.items():
            path = root/name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
        (root/'Phase4ControllerHarness.java').write_text(TEST)
        files = [main_source/rel for rel in [
            'combat/ShenronPhase4Controller.java', 'combat/PhaseFourEncounterData.java',
            'combat/LindverPhaseFourRules.java', 'combat/LindverPassiveRules.java', 'combat/ShenronPhase5Rules.java', 'combat/LindverCombatRules.java', 'combat/ShenronShieldSystem.java',
            'mixin/LivingEntityMaxHealthMixin.java']]
        subprocess.run([javac, '--release', '21', '-d', str(root/'classes'),
                        *map(str, root.rglob('*.java')), *map(str, files)], check=True)
        subprocess.run([java, '-cp', str(root/'classes'),
                        'com.bich.shenron.combat.Phase4ControllerHarness'], check=True)

if __name__ == '__main__':
    main()
