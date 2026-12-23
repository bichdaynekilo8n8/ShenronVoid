package com.bich.shenron.combat;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.*;
import net.minecraft.core.Holder;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraft.sounds.*;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import java.util.function.Supplier;

/** Temporary semantic views: never modifies an attribute base, modifier, item or saved effect. */
@EventBusSubscriber(modid="shenronvoid")
public final class RealityInversion {
    public record Field(UUID owner,int entityId,Vec3 center,long start,long end) { }
    private static final Map<AttributeInstance,java.lang.ref.WeakReference<LivingEntity>> ATTRIBUTE_OWNERS=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Level,Map<UUID,Field>> FIELDS=new WeakHashMap<>();
    private record SentField(Vec3 center,long tick) { }
    private static final Map<Level,Map<UUID,SentField>> SENT=new WeakHashMap<>();
    private record StoppedField(long start,long until) { }
    private static final Map<Level,Map<UUID,StoppedField>> STOPPED=new WeakHashMap<>();
    private static final Map<Level,Set<UUID>> REVERSED=new WeakHashMap<>();
    private static final Map<net.neoforged.neoforge.common.damagesource.DamageContainer,Float> BLOCKS=new WeakHashMap<>();
    private static final ThreadLocal<Integer> RAW=ThreadLocal.withInitial(()->0),BYPASS=ThreadLocal.withInitial(()->0);
    private static final Map<ResourceLocation,java.util.function.ToDoubleBiFunction<LivingEntity,Double>> ATTRIBUTE_ADAPTERS=new java.util.concurrent.ConcurrentHashMap<>();
    private static final Set<ResourceLocation> FAILED_ADAPTERS=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final String START="ShenronInversionStart",END="ShenronInversionEnd",TURN="ShenronInversionVelocity";
    public static final ResourceKey<DamageType> DAMAGE=ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,ResourceLocation.fromNamespaceAndPath("shenronvoid","inversion"));
    private RealityInversion(){ }
    /** Opt-in integration: a mod specifies its attribute's combat semantics without mutating saved state.
     * Register on both logical sides for attributes also used by client prediction.
     */
    public static void registerAttributeAdapter(ResourceLocation attribute,
            java.util.function.ToDoubleBiFunction<LivingEntity,Double> inversion) {
        ATTRIBUTE_ADAPTERS.put(Objects.requireNonNull(attribute),Objects.requireNonNull(inversion));
        FAILED_ADAPTERS.remove(attribute);
    }
    public static <T>T raw(Supplier<T> action){RAW.set(RAW.get()+1);try{return action.get();}finally{RAW.set(RAW.get()-1);}}
    public static <T>T bypass(Supplier<T> action){BYPASS.set(BYPASS.get()+1);try{return action.get();}finally{BYPASS.set(BYPASS.get()-1);}}
    public static boolean bypassed(){return BYPASS.get()>0;}
    public static synchronized List<Field> fields(Level l){var m=FIELDS.get(l);return m==null?List.of():List.copyOf(m.values());}
    private static synchronized void put(Level l,Field f){FIELDS.computeIfAbsent(l,k->new HashMap<>()).put(f.owner,f);}
    private static synchronized void remove(Level l,UUID owner){
        var m=FIELDS.get(l);if(m!=null){m.remove(owner);if(m.isEmpty())FIELDS.remove(l);}
        var sent=SENT.get(l);if(sent!=null){sent.remove(owner);if(sent.isEmpty())SENT.remove(l);}
    }
    public static boolean active(ShenronBossEntity b){return fields(b.level()).stream().anyMatch(f->f.owner.equals(b.getUUID())&&b.level().getGameTime()<f.end);}
    public static boolean canStart(ShenronBossEntity b){
        if (b == null || b.level().isClientSide || b.isFinalRage()) return false;
        if (com.bich.shenron.command.ForceSkillTest.active(b)) return true;return !b.level().isClientSide&&!b.isFinalRage()&&com.bich.shenron.temporal.TemporalDominion.valid(b)&&!active(b)&&!ShenronPhase5Mirror.conflicts(b,"REALITY_INVERSION");}
    public static boolean begin(ShenronBossEntity b){
        if(!canStart(b))return false;var l=(ServerLevel)b.level();long now=l.getGameTime();
        Field f=new Field(b.getUUID(),b.getId(),b.position(),now,now+RealityRules.INVERSION_TICKS);put(l,f);
        ShenronMod.LOGGER.debug("[P0/Reality] Inversion started: boss={}, endsAt={}", b.getUUID(), f.end());
        b.getPersistentData().putLong(START,now);b.getPersistentData().putLong(END,f.end);broadcast(l,f,true);
        l.playSound(null,b.blockPosition(),SoundEvents.ELDER_GUARDIAN_CURSE,SoundSource.HOSTILE,2F,.65F);
        l.playSound(null,b.blockPosition(),SoundEvents.BEACON_DEACTIVATE,SoundSource.HOSTILE,2F,.5F);return true;
    }
    public static void abort(ShenronBossEntity b){
        for(Field f:fields(b.level()))if(f.owner.equals(b.getUUID())){remove(b.level(),f.owner);ShenronMod.LOGGER.debug("[P0/Reality] Inversion aborted: boss={}", f.owner());if(b.level() instanceof ServerLevel l)broadcast(l,f,false);}
        b.getPersistentData().remove(START);b.getPersistentData().remove(END);
    }
    private static boolean protectedFrom(Entity e,Field f){
        if(e.getUUID().equals(f.owner)||e instanceof ShenronAbyssVortexEntity)return true;
        Entity owner=e.level().getEntity(f.entityId);
        if(owner!=null&&!owner.getUUID().equals(f.owner))owner=null;
        if(owner!=null&&(owner.isAlliedTo(e)||e.isAlliedTo(owner)))return true;
        if(e instanceof net.minecraft.world.entity.projectile.Projectile p&&p.getOwner()!=null)
            return p.getOwner().getUUID().equals(f.owner)||(owner!=null&&owner.isAlliedTo(p.getOwner()));
        return false;
    }
    public static boolean affected(Entity e){
        // Attribute/health mixins also run from LivingEntity's constructor and NBT load.
        // ServerPlayer.gameMode (used by isSpectator) does not exist until AFTER super().
        // Only entities already added to a level may participate in combat effects;
        // loading saved health must not be interpreted as healing during inversion.
        if(e==null||!e.isAddedToLevel())return false;
        Level level=e.level();
        if(level==null)return false;
        List<Field> current=fields(level);
        if(current.isEmpty())return false;
        long now=level.getGameTime();
        boolean active=false;
        for(Field f:current)if(now<f.end){active=true;break;}
        if(!active||e.isSpectator()||!e.isAlive())return false;
        for(Field f:current)if(now<f.end&&!protectedFrom(e,f)){
            Vec3 c=f.center;Entity boss=e.level().getEntity(f.entityId);
            if (!com.bich.shenron.world.altar.AltarEncounter.affects(boss, e)) continue;
            if(boss!=null&&boss.getUUID().equals(f.owner))c=boss.position();
            if(e.getBoundingBox().intersects(new AABB(c.x-18,c.y-18,c.z-18,c.x+18,c.y+18,c.z+18)))return true;
        }return false;
    }
    public static void owner(LivingEntity entity,AttributeInstance instance){if(instance!=null)ATTRIBUTE_OWNERS.put(instance,new java.lang.ref.WeakReference<>(entity));}
    public static double instanceValue(AttributeInstance instance,double value){
        var ref=ATTRIBUTE_OWNERS.get(instance);LivingEntity owner=ref==null?null:ref.get();
        return owner==null?value:attribute(owner,instance.getAttribute(),value);
    }
    public static double attribute(LivingEntity e,Holder<Attribute> a,double value){
        if (!Double.isFinite(value)) return 0;
        if(RAW.get()>0)return value;
        if(e instanceof ShenronBossEntity boss&&boss.isFinalRage()&&power(a))return finite(value*2);
        if(!affected(e))return value;
        ResourceLocation key=a.unwrapKey().map(k->k.location()).orElse(null);
        var adapter=key==null?null:ATTRIBUTE_ADAPTERS.get(key);
        if(adapter!=null&&!FAILED_ADAPTERS.contains(key)) {
            try {
                double inverted=raw(()->adapter.applyAsDouble(e,value));
                if(Double.isFinite(inverted))return inverted;
                throw new IllegalArgumentException("non-finite attribute result");
            } catch(RuntimeException failure) {
                if(FAILED_ADAPTERS.add(key))ShenronMod.LOGGER.warn("Reality Inversion disabled attribute adapter {}: {}",key,failure.toString());
                return value;
            }
        }
        if(a.equals(Attributes.ARMOR)||a.equals(Attributes.ARMOR_TOUGHNESS)||a.equals(Attributes.ATTACK_DAMAGE)
            ||a.equals(Attributes.ATTACK_KNOCKBACK)||a.equals(Attributes.KNOCKBACK_RESISTANCE)||a.equals(Attributes.LUCK))return -value;
        // Explicit vanilla allowlist: never reflect MAX_HEALTH, SCALE, GRAVITY,
        // modded attributes or capacities that may alter bounding boxes/saved HP.
        if (!a.equals(Attributes.MOVEMENT_SPEED) && !a.equals(Attributes.FLYING_SPEED)
                && !a.equals(Attributes.ATTACK_SPEED) && !a.equals(Attributes.JUMP_STRENGTH)
                && !a.equals(Attributes.FOLLOW_RANGE)) return value;
        var instance=e.getAttribute(a);if(instance==null)return value;
        return RealityRules.reflectedRate(instance.getBaseValue(),value);
    }
    private static boolean power(Holder<Attribute> a){
        return !a.equals(Attributes.MAX_HEALTH)&&!a.equals(Attributes.MAX_ABSORPTION)&&!a.equals(Attributes.SCALE)
            &&!a.equals(Attributes.GRAVITY)&&!a.equals(Attributes.FALL_DAMAGE_MULTIPLIER)&&!a.equals(Attributes.BURNING_TIME);
    }
    private static double finite(double v){return Double.isFinite(v)?v:0;}
    public static void healAttack(LivingEntity target,float amount){
        if(!target.isAlive()||!Float.isFinite(amount)||amount<=0)return;
        float before = target.getHealth();
        bypass(()->{
            if (target instanceof ShenronBossEntity boss) boss.healFromDesignedMechanic(amount);
            else target.heal(amount);
            return null;
        });
        if (target.getHealth() > before && target.level() instanceof ServerLevel level) {
            Vec3 center = target.getBoundingBox().getCenter();
            SkillMomentPacket.instant(level, SkillMomentPacket.Kind.ATTACK_HEALED, target.getId(),
                    center, center, target.getBbWidth());
        }
    }
    public static DamageSource reversedHealing(LivingEntity e){return new DamageSource(e.level().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(DAMAGE));}
    @SubscribeEvent(priority=EventPriority.HIGHEST)public static void attack(AttackEntityEvent e){
        if(e.getEntity().level().isClientSide||bypassed()||!affected(e.getEntity())||!(e.getTarget() instanceof LivingEntity target))return;
        Player p=e.getEntity();float amount=raw(()->p.getAttributeValue(Attributes.ATTACK_DAMAGE)).floatValue();
        if(p.isAlliedTo(target)||target.isAlliedTo(p))return;
        amount*=.2F+.8F*p.getAttackStrengthScale(.5F)*p.getAttackStrengthScale(.5F);
        healAttack(target,Math.abs(amount));p.resetAttackStrengthTicker();e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)public static void heal(LivingHealEvent e){
        if(e.isCanceled()||e.getEntity().level().isClientSide||bypassed()||!affected(e.getEntity())||!Float.isFinite(e.getAmount())||e.getAmount()<=0)return;
        float amount=e.getAmount();e.setCanceled(true);
        bypass(()->{
            // Use the ordinary damage pipeline so invulnerability and other mods still work.
            LivingEntity victim=e.getEntity();
            float before = victim.getHealth() + victim.getAbsorptionAmount();
            if (victim.hurt(reversedHealing(victim),amount)
                    && victim.getHealth() + victim.getAbsorptionAmount() < before
                    && victim.level() instanceof ServerLevel level) {
                Vec3 center = victim.getBoundingBox().getCenter();
                SkillMomentPacket.instant(level, SkillMomentPacket.Kind.HEAL_DAMAGED, victim.getId(),
                        center, center, victim.getBbWidth());
            }
            return null;
        });
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)public static void incoming(LivingIncomingDamageEvent e){
        if(e.isCanceled()||bypassed()||e.getEntity().level().isClientSide||!Float.isFinite(e.getAmount())||e.getAmount()<=0)return;
        Entity source=e.getSource().getEntity();
        if(source instanceof ShenronBossEntity boss&&boss.isFinalRage()&&!ShenronCombatDamage.exactBudgetActive(e.getSource()))e.setAmount(Math.min(Float.MAX_VALUE,e.getAmount()*2F));
        if(source!=e.getEntity()&&source!=null&&affected(source)
                &&!source.isAlliedTo(e.getEntity())&&!e.getEntity().isAlliedTo(source)){
            healAttack(e.getEntity(),Math.abs(e.getAmount()));e.setCanceled(true);return;
        }
        if(affected(e.getEntity())&&source==null&&(e.getSource().is(DamageTypes.MAGIC)||e.getSource().is(DamageTypes.WITHER)
            ||e.getSource().is(DamageTypes.STARVE)||e.getSource().is(DamageTypes.DROWN)||e.getSource().is(DamageTypes.FREEZE)
            ||e.getSource().is(DamageTypes.FALL)||e.getSource().is(net.minecraft.tags.DamageTypeTags.IS_FIRE))){
            healAttack(e.getEntity(),e.getAmount());e.setCanceled(true);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)public static void shield(LivingShieldBlockEvent e){
        if(!bypassed()&&affected(e.getEntity())&&e.getBlocked()){
            BLOCKS.put(e.getDamageContainer(),e.getBlockedDamage());e.setBlocked(false);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)public static void damage(LivingDamageEvent.Pre e){
        if(bypassed()||!affected(e.getEntity()))return;
        float raw=e.getOriginalDamage(),normal=e.getNewDamage();
        float original=e.getSource().getEntity() instanceof ShenronBossEntity boss&&boss.isFinalRage()&&!ShenronCombatDamage.exactBudgetActive(e.getSource())
                ? Math.min(Float.MAX_VALUE,raw*2F):raw;
        Float blocked=BLOCKS.remove(e.getContainer());
        if(blocked!=null&&raw>0)normal*=Math.max(0,1-blocked/raw);
        float value=RealityRules.reflectedDamage(original,normal);
        float absorbed=Math.min(e.getEntity().getAbsorptionAmount(),Math.max(0,normal));
        if(absorbed>0)e.getEntity().setAbsorptionAmount(Math.max(0,e.getEntity().getAbsorptionAmount()-absorbed));
        e.getContainer().addModifier(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ABSORPTION,(c,r)->0);
        value=(float)Math.max(-Float.MAX_VALUE,Math.min(Float.MAX_VALUE,(double)value+absorbed));
        if(value<0){healAttack(e.getEntity(),-value);e.setNewDamage(0);}else e.setNewDamage(value);
    }
    private static RealityInversionPacket packet(Level level,Field f,boolean present){return new RealityInversionPacket(level.dimension().location(),f.owner,f.entityId,f.center,f.start,f.end,present);}
    private static synchronized boolean positionNeedsSync(ServerLevel l,Field f,long now){
        var all=SENT.get(l);SentField previous=all==null?null:all.get(f.owner);
        return previous==null||ShenronStage7SyncRules.fieldUpdate(now,previous.tick,
                previous.center.distanceToSqr(f.center));
    }
    private static synchronized void broadcast(ServerLevel l,Field f,boolean present){
        PacketDistributor.sendToPlayersInDimension(l,packet(l,f,present));
        if(present)SENT.computeIfAbsent(l,k->new HashMap<>()).put(f.owner,new SentField(f.center,l.getGameTime()));
        else {var all=SENT.get(l);if(all!=null){all.remove(f.owner);if(all.isEmpty())SENT.remove(l);}}
    }
    public static synchronized void accept(Level l,RealityInversionPacket p){
        if(!l.dimension().location().equals(p.dimension()))return;
        var perLevel=FIELDS.get(l);
        Field existing=perLevel==null?null:perLevel.get(p.owner());
        var stops=STOPPED.get(l);
        StoppedField stopped=stops==null?null:stops.get(p.owner());
        if(p.present()){
            if(p.entityId()<0 || !ShenronStage7SyncRules.acceptFieldStart(
                    l.getGameTime(),p.start(),p.end(),existing==null?-1:existing.start,
                    stopped==null?-1:stopped.start))return;
            put(l,new Field(p.owner(),p.entityId(),p.center(),p.start(),p.end()));
        }else{
            // A late stop from an old cast must not remove a newer cast.
            if(existing!=null&&existing.start>p.start())return;
            remove(l,p.owner());
            STOPPED.computeIfAbsent(l,k->new HashMap<>()).put(p.owner(),
                    new StoppedField(p.start(),p.end()));
        }
    }
    @SubscribeEvent public static void tick(LevelTickEvent.Post e){
        Level l=e.getLevel();long now=l.getGameTime();
        if(l.isClientSide){
            synchronized(RealityInversion.class){
                var stopped=STOPPED.get(l);
                if(stopped!=null){
                    stopped.values().removeIf(v->now>=v.until);
                    if(stopped.isEmpty())STOPPED.remove(l);
                }
            }
        }
        for(Field f:fields(l)){
            if(l instanceof ServerLevel server){
                Entity owner=server.getEntity(f.entityId);
                if(!(owner instanceof ShenronBossEntity b)||!b.getUUID().equals(f.owner)||!com.bich.shenron.temporal.TemporalDominion.valid(b)||b.isFinalRage()||now>=f.end){
                    ShenronMod.LOGGER.debug("[P0/Reality] Inversion ended: boss={}, tick={}", f.owner(), now);
                    remove(l,f.owner);broadcast(server,f,false);if(owner instanceof ShenronBossEntity b)b.getPersistentData().remove(END);continue;
                }
                Field moved=new Field(f.owner,f.entityId,b.position(),f.start,f.end);put(l,moved);
                // The owner position already arrives through vanilla entity sync.
                // Entity position is already synced by vanilla. Send at most
                // one heartbeat per 40 world ticks, or after a 2-block move.
                if(positionNeedsSync(server,moved,now))broadcast(server,moved,true);

                for(Entity subject:server.getEntities(b,b.getBoundingBox().inflate(18),v->!(v instanceof LivingEntity)&&affected(v))){
                    if(!subject.getPersistentData().getBoolean(TURN)){
                        subject.setDeltaMovement(subject.getDeltaMovement().scale(-1));subject.hasImpulse=true;subject.getPersistentData().putBoolean(TURN,true);
                        REVERSED.computeIfAbsent(l,k->new HashSet<>()).add(subject.getUUID());
                    }
                }
            }else if(now>=f.end)remove(l,f.owner);
        }
        if(l instanceof ServerLevel server){var ids=REVERSED.get(l);if(ids!=null)for(UUID id:List.copyOf(ids)){
            Entity subject=server.getEntity(id);if(subject==null){ids.remove(id);continue;}
            if(!affected(subject)){subject.setDeltaMovement(subject.getDeltaMovement().scale(-1));subject.hasImpulse=true;subject.getPersistentData().remove(TURN);ids.remove(id);}
        }}
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel l))return;
        Entity entity=e.getEntity();
        if(entity instanceof ShenronBossEntity b&&b.getPersistentData().getLong(END)>l.getGameTime()&&!b.isFinalRage()){
            Field f=new Field(b.getUUID(),b.getId(),b.position(),b.getPersistentData().getLong(START),b.getPersistentData().getLong(END));put(l,f);broadcast(l,f,true);
        }
        if(entity.getPersistentData().getBoolean(TURN))REVERSED.computeIfAbsent(l,k->new HashSet<>()).add(entity.getUUID());
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){
        restoreVelocity(e.getEntity());
        var reversed=REVERSED.get(e.getLevel());
        if(reversed!=null)reversed.remove(e.getEntity().getUUID());
        if(e.getEntity() instanceof ShenronBossEntity b&&!e.getLevel().isClientSide){
            for(Field f:fields(e.getLevel()))if(f.owner.equals(b.getUUID())){remove(e.getLevel(),f.owner);broadcast((ServerLevel)e.getLevel(),f,false);}
            b.getPersistentData().remove(START);b.getPersistentData().remove(END);
            if(e.getLevel() instanceof ServerLevel server && reversed!=null)
                for(UUID id:List.copyOf(reversed)){
                    Entity subject=server.getEntity(id);
                    if(subject==null){reversed.remove(id);continue;}
                    if(!affected(subject)){restoreVelocity(subject);reversed.remove(id);}
                }
        }
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){if(e.getEntity() instanceof ServerPlayer p)for(Field f:fields(p.level()))PacketDistributor.sendToPlayer(p,packet(p.level(),f,true));}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){if(e.getEntity() instanceof ServerPlayer p)for(Field f:fields(p.level()))PacketDistributor.sendToPlayer(p,packet(p.level(),f,true));}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){if(e.getEntity() instanceof ServerPlayer p)for(Field f:fields(p.level()))PacketDistributor.sendToPlayer(p,packet(p.level(),f,true));}
    private static void restoreVelocity(Entity entity){
        if(!entity.level().isClientSide && entity.getPersistentData().getBoolean(TURN)){
            entity.setDeltaMovement(entity.getDeltaMovement().scale(-1));entity.hasImpulse=true;
            entity.getPersistentData().remove(TURN);
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){synchronized(RealityInversion.class){
        if(e.getLevel() instanceof ServerLevel server){
            var reversed=REVERSED.get(server);
            if(reversed!=null)for(UUID id:reversed){Entity entity=server.getEntity(id);if(entity!=null)restoreVelocity(entity);}
        }
        FIELDS.remove(e.getLevel());SENT.remove(e.getLevel());STOPPED.remove(e.getLevel());REVERSED.remove(e.getLevel());
    }}
}
