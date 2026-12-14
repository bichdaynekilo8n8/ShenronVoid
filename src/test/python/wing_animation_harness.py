#!/usr/bin/env python3
"""Java 21 regression against actual wing rules and extracted production entity methods.
Game/GeckoLib API doubles verify decisions/controller order; not an actual mod build or render.
Run from project root: python3 src/test/python/wing_animation_harness.py
"""
import pathlib,subprocess,tempfile,re
ROOT=pathlib.Path(__file__).resolve().parents[3]
MAIN=ROOT/'src/main/java'

def extract(source,signature):
 start=source.index(signature);brace=source.index('{',start);end=brace+1;depth=1
 while depth:
  depth+=(source[end]=='{')-(source[end]=='}');end+=1
 return source[start:end]

with tempfile.TemporaryDirectory(prefix='lindver-wings-') as temporary:
 root=pathlib.Path(temporary)
 def write(name,content):
  p=root/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content)
 def stub(package,name,body):write(package+'.'+name,'package '+package+'; '+body)
 for name in ['LindverWingFlightRules','LindverMidSkillRules','LindverLateSkillRules','LindverEarlySkillRules','LindverMovementPolicy','LindverUltimateLaserRules','ShenronPhase5Rules']:
  write('com.bich.shenron.combat.'+name,(MAIN/('com/bich/shenron/combat/'+name+'.java')).read_text())
 write('com.bich.shenron.combat.LindverWingAnimationSystem',(MAIN/'com/bich/shenron/combat/LindverWingAnimationSystem.java').read_text())
 stub('com.bich.shenron','ShenronMod','public class ShenronMod {public static final String MODID="shenronvoid";}')
 stub('net.neoforged.bus.api','EventPriority','public enum EventPriority {NORMAL,LOWEST}')
 stub('net.neoforged.bus.api','SubscribeEvent','public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}')
 stub('net.neoforged.fml.common','EventBusSubscriber','public @interface EventBusSubscriber {String modid();}')
 stub('net.minecraft.server.level','ServerLevel','public class ServerLevel extends net.minecraft.world.level.Level {}')
 stub('net.neoforged.neoforge.event.tick','EntityTickEvent','''public class EntityTickEvent {
  public static class Post {Object entity;public Post(Object e){entity=e;}public Object getEntity(){return entity;}}
 }''')
 for event in ['EntityJoinLevelEvent','EntityLeaveLevelEvent']:
  stub('net.neoforged.neoforge.event.entity',event,'public class '+event+''' {
   Object entity;net.minecraft.world.level.Level level;public '''+event+'''(Object e,net.minecraft.world.level.Level l){entity=e;level=l;}
   public Object getEntity(){return entity;}public net.minecraft.world.level.Level getLevel(){return level;}
  }''')
 stub('net.neoforged.neoforge.event.entity.living','LivingDeathEvent','''public class LivingDeathEvent {
  Object entity;boolean canceled;public LivingDeathEvent(Object e,boolean c){entity=e;canceled=c;}
  public Object getEntity(){return entity;}public boolean isCanceled(){return canceled;}
 }''')
 write('com.bich.shenron.combat.LindverWingFlightRegression',(ROOT/'src/test/java/com/bich/shenron/combat/LindverWingFlightRegression.java').read_text())
 stub('net.minecraft.network.syncher','EntityDataAccessor','public class EntityDataAccessor<T> {}')
 stub('net.minecraft.network.syncher','EntityDataSerializers','public class EntityDataSerializers { public static final Object INT=new Object(),FLOAT=new Object(),BOOLEAN=new Object(),LONG=new Object(),VECTOR3=new Object(),COMPOUND_TAG=new Object(),OPTIONAL_UUID=new Object();}')
 stub('net.minecraft.nbt','CompoundTag','public class CompoundTag {}')
 stub('net.minecraft.network.syncher','SynchedEntityData','''public class SynchedEntityData {
  java.util.Map<EntityDataAccessor<?>,Object> values=new java.util.HashMap<>();
  public static <T> EntityDataAccessor<T> defineId(Class<?> owner,Object type){return new EntityDataAccessor<>();}
  @SuppressWarnings("unchecked") public <T>T get(EntityDataAccessor<T> key){return (T)values.get(key);}
  public <T>void set(EntityDataAccessor<T> key,T value){values.put(key,value);}
  public static class Builder {SynchedEntityData data;public Builder(SynchedEntityData d){data=d;}public <T>void define(EntityDataAccessor<T> key,T v){data.set(key,v);}}
 }''')
 stub('org.joml','Vector3f','public record Vector3f(float x,float y,float z) {}')
 stub('net.minecraft.world.phys','AABB','''public class AABB {
  public final double minX,minY,minZ,maxX,maxY,maxZ;
  public AABB(double x,double y,double z,double X,double Y,double Z){minX=x;minY=y;minZ=z;maxX=X;maxY=Y;maxZ=Z;}
 }''')
 stub('net.minecraft.world.level','Level','''public class Level {
  public boolean isClientSide=false,supported=true;public long now;public net.minecraft.world.phys.AABB tested;
  public long getGameTime(){return now;}
  public Iterable<Object> getBlockCollisions(Object entity,net.minecraft.world.phys.AABB feet){tested=feet;return supported?java.util.List.of(new Object()):java.util.List.of();}
 }''')
 stub('net.minecraft.util','Mth','''public class Mth {
  public static float lerp(float f,float a,float b){return a+(b-a)*f;}
  public static double clamp(double n,double a,double b){return Math.max(a,Math.min(b,n));}
  public static int clamp(int n,int a,int b){return Math.max(a,Math.min(b,n));}
  public static float clamp(float n,float a,float b){return Math.max(a,Math.min(b,n));}
  public static float wrapDegrees(float n){n%=360;return n>=180?n-360:n< -180?n+360:n;}
 }''')
 stub('software.bernie.geckolib.animation','PlayState','public enum PlayState {STOP,CONTINUE}')
 stub('software.bernie.geckolib.animation','RawAnimation','''public class RawAnimation {
  public String name="";public static RawAnimation begin(){return new RawAnimation();}
  public RawAnimation thenLoop(String s){if(name.isEmpty())name=s;return this;}
  public RawAnimation thenPlay(String s){if(name.isEmpty())name=s;return this;}
  public RawAnimation thenPlayAndHold(String s){if(name.isEmpty())name=s;return this;}
 }''')
 stub('software.bernie.geckolib.animation','AnimationState','''public class AnimationState<T> {
  public T entity;public AnimationController<T> controller;public String chosen;
  public float partial;
  public double getPartialTick(){return partial;}
  public <D>D getData(software.bernie.geckolib.constant.DataTickets.Ticket<D> ticket){return null;}
  public PlayState setAndContinue(RawAnimation a){chosen=a.name;controller.raw=a;return PlayState.CONTINUE;}
  public AnimationController<T> getController(){return controller;}
 }''')
 stub('software.bernie.geckolib.animation','AnimationController','''public class AnimationController<T> {
  public enum State {RUNNING,TRANSITIONING,STOPPED}
  public interface AnimationStateHandler<T> {PlayState handle(AnimationState<T> state);}
  public record Clip(double length){}
  public record Queued(Clip animation){}
  public String name;public int blend;public T owner;public AnimationStateHandler<T> predicate;
  public RawAnimation raw,triggered;
  public java.util.Map<String,RawAnimation> triggers=new java.util.HashMap<>();
  public java.util.function.Function<AnimationState<T>,Double> speed;
  public AnimationController(T o,String n,int ticks,AnimationStateHandler<T> p){owner=o;name=n;blend=ticks;predicate=p;}
  public AnimationController<T> setAnimationSpeedHandler(java.util.function.Function<AnimationState<T>,Double> p){speed=p;return this;}
  public AnimationController<T> triggerableAnim(String s,RawAnimation a){triggers.put(s,a);return this;}
  public AnimationController<T> receiveTriggeredAnimations(){return this;}
  public void forceAnimationReset(){raw=null;}
  public boolean isPlayingTriggeredAnimation(){return triggered!=null;}
  public RawAnimation getCurrentRawAnimation(){return raw;}
  public Queued getCurrentAnimation(){return new Queued(new Clip(32));}
  public State getAnimationState(){return State.RUNNING;}
  public void trigger(String key){triggered=triggers.get(key);raw=triggered;}
  protected double adjustTick(double time){return time;}
  public void process(software.bernie.geckolib.model.GeoModel<T> model,AnimationState<T> state,
   java.util.Map<String,software.bernie.geckolib.cache.object.GeoBone> bones,
   java.util.Map<String,software.bernie.geckolib.animation.state.BoneSnapshot> snapshots,double time,boolean crash){}
  public AnimationState<T> evaluate(){var s=new AnimationState<T>();s.entity=owner;s.controller=this;predicate.handle(s);return s;}
 }''')
 stub('software.bernie.geckolib.animation.state','BoneSnapshot','public class BoneSnapshot {}')
 stub('software.bernie.geckolib.animation','AnimatableManager','''public class AnimatableManager {
  public static class ControllerRegistrar {public java.util.List<AnimationController<?>> controllers=new java.util.ArrayList<>();public void add(AnimationController<?> c){controllers.add(c);}}
 }''')
 stub('com.bich.shenron.combat','LindverCombatController','''public class LindverCombatController {public static double getAttackAnimationSpeed(Object e){return 1;}}''')
 stub('com.bich.shenron.combat','LindverAirSlashSystem','public class LindverAirSlashSystem {public static double clipTick(float tick){return tick;}}')
 stub('com.bich.shenron.combat','ShenronStunHandler','''public class ShenronStunHandler {public static boolean isStunned(com.bich.shenron.entity.LindverEntity e){return e.stunned;}}''')
 stub('com.bich.shenron.temporal','TemporalEntityTime','''public class TemporalEntityTime {
  public static long time(com.bich.shenron.entity.LindverEntity e){return e.level().getGameTime();}
 }''')
 source=(MAIN/'com/bich/shenron/entity/LindverEntity.java').read_text()
 # Preserve exact production definitions/methods. Only surrounding game APIs are doubles.
 declarations=re.findall(r'private static final EntityDataAccessor<[^;]+;',source)
 declarations+=re.findall(r'private static final RawAnimation(?:\[\])? [\s\S]*?;',source)
 declarations += [re.search(r'private final LindverWingFlightRules.Tracker wingFlight[^;]*;',source).group(),
                  re.search(r'private double wingPreviousX[^;]*;',source).group(),
                  re.search(r'private long wingPreviousTick[^;]*;',source).group(),
                  re.search(r'private boolean wingJumpPending[^;]*;',source).group(),
                  re.search(r'private boolean flightWingsRendering[^;]*;',source).group(),
                  re.search(r'private boolean wingParryRendering[^;]*;',source).group(),
                  re.search(r'private boolean authoredActionRendering[^;]*;',source).group(),
                  re.search(r'private final com.bich.shenron.combat.LindverSecondaryMotion secondaryMotion[^;]*;',source).group()]
 methods='\n'.join(extract(source,signature) for signature in [
  'public LindverWingFlightRules.Mode getWingFlightMode()', 'public void resetWingAnimation()',
  'public void refreshWingAnimation()', 'public void refreshClientWingAnimation()', 'public void lerpTo(',
  'public boolean rendersFlightWings()', 'public com.bich.shenron.combat.LindverSecondaryMotion getSecondaryMotion()',
  'public boolean rendersWingParry()', 'public boolean usesLocomotionOffsets()', 'private boolean hasLocomotionPose()',
  'public void registerControllers(', 'private AnimationController<LindverEntity> flightPoseController(',
  'protected void defineSynchedData('])
 stub('com.bich.shenron.entity','Base','''public class Base {
  protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder){}
  public void registerControllers(software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar r){}
  public int lerpSteps;
  public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps){lerpSteps=steps;}
 }''')
 write('com.bich.shenron.entity.LindverEntity','''package com.bich.shenron.entity;
 import com.bich.shenron.combat.*;import com.bich.shenron.combat.LindverMovementPolicy.State;
 import net.minecraft.network.syncher.*;import net.minecraft.util.Mth;import software.bernie.geckolib.animation.*;
 import java.util.Map;import net.minecraft.nbt.CompoundTag;import software.bernie.geckolib.model.GeoModel;
 import software.bernie.geckolib.cache.object.GeoBone;import software.bernie.geckolib.animation.state.BoneSnapshot;
 public class LindverEntity extends Base {
 '''+'\n'.join(declarations)+'''
 public SynchedEntityData entityData=new SynchedEntityData(); public net.minecraft.world.level.Level world=new net.minecraft.server.level.ServerLevel();
 public boolean dead,removed,summoning,wet,lava,passenger,noai,stunned,powered,gravity,combat,ground=true;
 public int mid,late,early,tickCount,laser;public double x,y,z,acceleration=1;
 public float yBodyRot;public double materializationPartial;
 public LindverEntity(){defineSynchedData(new SynchedEntityData.Builder(entityData));}
 public net.minecraft.world.level.Level level(){return world;}public double getX(){return x;}public double getY(){return y;}public double getZ(){return z;}
 public boolean isDeadOrDying(){return dead;}public boolean isRemoved(){return removed;}public boolean isSummoning(){return summoning;}
 public boolean isInWaterOrBubble(){return wet;}public boolean isInLava(){return lava;}public boolean isPassenger(){return passenger;}
 public boolean isNoAi(){return noai;}public boolean isNoGravity(){return gravity;}private boolean isAirborneSkillActive(){return powered;}
 public int getMidSkillPose(){return mid;}public int getLateSkillPose(){return late;}public int getEarlySkillPose(){return early;}
 public boolean isPhaseFiveUltimateShadow(){return false;}public boolean isPhaseFourFarewell(){return false;}
 public boolean isPhaseFiveShadow(){return false;}public boolean isLinkedMaterializing(){return false;}
 public float getVisualClawScale(float t){return 1;}public float getYHeadRot(){return yBodyRot;}public float getXRot(){return 0;}
 public float getAirSlashTime(float t){return t;}public float getMaterializationTicks(float t){return t;}
 public boolean isCombatAnimationActive(){return combat;}public State getMovementState(){return combat?State.SKILL:State.IDLE;}
 public double distanceToSqr(double X,double Y,double Z){return (X-x)*(X-x)+(Y-y)*(Y-y)+(Z-z)*(Z-z);}
 public void setOldPosAndRot(){}
 public int getFarewellTicks(){return 0;}
 public net.minecraft.world.phys.Vec3 getVisualUltimateLaserDirection(float partial){return new net.minecraft.world.phys.Vec3(0,0,1);}
 public int getUltimateLaserPhase(){return laser;}public boolean onGround(){return ground;}public double getScale(){return 1.2;}
 public long getUltimateLaserStart(){return 0;}public float powerAuraWingPulse(float partial){return 0;}
 public double getAccelerationMultiplier(){return acceleration;}
 public net.minecraft.world.phys.AABB getBoundingBox(){return new net.minecraft.world.phys.AABB(x-.54,y,z-.54,x+.54,y+3,z+.54);}
 public void setCombat(boolean v){combat=v;entityData.set(DATA_COMBAT_ANIMATING,v);}
 '''+methods+'}')
 write('WingEntityHarness','''
 import com.bich.shenron.entity.*;import com.bich.shenron.combat.*;import static com.bich.shenron.combat.LindverWingFlightRules.Mode.*;
 @SuppressWarnings({"unchecked","rawtypes"}) public class WingEntityHarness {
 static int checks;static void check(boolean v,String s){checks++;if(!v)throw new AssertionError(s);}
 static void tick(LindverEntity e){e.world.now++;e.tickCount++;LindverWingAnimationSystem.afterCombat(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(e));}
 public static void main(String[] args){
  LindverEntity e=new LindverEntity();e.powered=true;e.gravity=true;tick(e);
  check(e.getWingFlightMode()==FOLDED,"grounded claw/laser does not become flight");
  e.mid=LindverMidSkillRules.STORM_RISE;tick(e);check(e.getWingFlightMode()==TAKEOFF,"pose primes takeoff before first displacement");
  e.world.supported=false;e.ground=true;
  for(int i=0;i<9;i++){e.y+=.2;tick(e);}
  check(e.getWingFlightMode()==CLIMB,"setPos ascent detected despite zero velocity and stale onGround");
  check(e.world.tested.maxY<=e.y+.002&&e.world.tested.minY>=e.y-.101,"thin real foot support test");
  e.mid=LindverMidSkillRules.STORM_HOVER;for(int i=0;i<3;i++)tick(e);check(e.getWingFlightMode()==HOVER,"stationary hover");
  for(int i=0;i<3;i++){e.x+=.25;tick(e);}check(e.getWingFlightMode()==CRUISE,"horizontal displacement");
  e.mid=LindverMidSkillRules.DIVE_STRIKE;e.y-=.3;tick(e);check(e.getWingFlightMode()==DIVE,"spear dive keeps wings open");
  e.mid=0;e.late=LindverLateSkillRules.AERIAL_LAND;e.y-=.1;tick(e);check(e.getWingFlightMode()==BRAKE,"airborne landing brake");
  e.world.supported=true;e.ground=false;tick(e);check(e.getWingFlightMode()==BRAKE,"one collision cannot fold");tick(e);check(e.getWingFlightMode()==LAND,"real support beats stale airborne flag");
  for(int i=0;i<8;i++)tick(e);check(e.getWingFlightMode()==FOLDED,"fold completes");
  e.late=0;e.mid=0;e.y+=80;e.x+=80;tick(e);check(e.getWingFlightMode()==FOLDED,"teleport to grounded position does not flap");
  e.powered=false;e.gravity=false;e.world.supported=false;
  for(int i=0;i<3;i++){e.y-=.2;tick(e);}check(e.getWingFlightMode()==GLIDE,"cancelled flight opens passive glide");
  e.resetWingAnimation();check(e.getWingFlightMode()==FOLDED,"entity lifecycle reset");
  var server=e.world;e.world=new net.minecraft.world.level.Level();e.world.isClientSide=true;
  e.powered=true;e.mid=1;tick(e);check(e.getWingFlightMode()==FOLDED,"client cannot set authoritative mode");e.world=server;
  // Actual registerControllers method: last layer must own wings even while body combat is STOPped.
  var r=new software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar();e.registerControllers(r);
  var last=r.controllers.get(r.controllers.size()-1);check(last.name.equals("lindver_flight_wings"),"wing layer registered LAST after triggerable parry/claw");
  e.resetWingAnimation();e.setCombat(true);e.world.supported=false;e.mid=1;e.powered=true;tick(e);
  check(r.controllers.get(0).evaluate().chosen==null,"body movement suppressed during skill");
  check(last.evaluate().chosen.equals("animation.lindver.wings_takeoff"),"wings still play during combat");
  e.acceleration=1.99;check(last.speed.apply((software.bernie.geckolib.animation.AnimationState)last.evaluate())==1.0,"wing speed not doubled by low HP");
  check(last.blend==LindverWingFlightRules.POSE_BLEND_TICKS,"mode handoff uses the authored transition budget");
  e.laser=1;check(last.evaluate().chosen==null,"laser keeps authored wings");e.laser=0;
  var action=r.controllers.stream().filter(c->c.name.equals("lindver_action")).findFirst().orElseThrow();
  action.trigger("wing_parry");check(last.evaluate().chosen==null && e.rendersWingParry(),"parry keeps authored wings");action.triggered=null;
  var walker=new LindverEntity();walker.world=new net.minecraft.world.level.Level();walker.world.isClientSide=true;
  var walkControllers=new software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar();walker.registerControllers(walkControllers);
  var movement=walkControllers.controllers.get(0);
  tick(walker);check(movement.evaluate().chosen.equals("animation.lindver.idle"),"stationary sample selects idle");
  for(int i=0;i<12;i++){walker.z+=.18;tick(walker);}
  check(movement.evaluate().chosen.equals("animation.lindver.walk"),"measured displacement selects walk");
  for(int i=0;i<12;i++){walker.z+=.48;tick(walker);}
  check(movement.evaluate().chosen.equals("animation.lindver.run"),"measured displacement selects run");
  tick(walker);check(movement.evaluate().chosen.equals("animation.lindver.idle"),"stop returns to authored idle");
  e.world.isClientSide=true;
  e.lerpTo(e.x+2,e.y,e.z,0,0,3);check(e.lerpSteps==3,"normal flight keeps native interpolation");
  e.lerpTo(e.x+20,e.y,e.z,0,0,3);check(e.lerpSteps==1,"blink skips interpolating through intervening space");
  e.world.isClientSide=false;
  e.dead=true;check(last.evaluate().chosen==null,"death stops wing layer immediately");
  e.dead=false;e.summoning=true;check(last.evaluate().chosen==null,"summon cannot flap");
  e.summoning=false;e.resetWingAnimation();e.world.supported=false;e.powered=true;e.mid=1;tick(e);
  check(e.getWingFlightMode().airborne(),"airborne before lifecycle events");
  LindverWingAnimationSystem.died(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(e,true));
  check(e.getWingFlightMode().airborne(),"canceled death retains flight");
  LindverWingAnimationSystem.died(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(e,false));
  check(e.getWingFlightMode()==FOLDED,"death event clears layer");tick(e);
  LindverWingAnimationSystem.left(new net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent(e,e.world));
  check(e.getWingFlightMode()==FOLDED,"leave/dimension/unload clears layer");tick(e);
  LindverWingAnimationSystem.joined(new net.neoforged.neoforge.event.entity.EntityJoinLevelEvent(e,e.world));
  check(e.getWingFlightMode()==FOLDED,"join/reload clears stale layer");
  System.out.println("PASS: "+checks+" production entity/controller integration assertions (API doubles).");
 }
 }''')
 write('com.bich.shenron.combat.LindverSecondaryMotion',(MAIN/'com/bich/shenron/combat/LindverSecondaryMotion.java').read_text())
 write('com.bich.shenron.client.animation.LindverFarewellPose',(MAIN/'com/bich/shenron/client/animation/LindverFarewellPose.java').read_text())
 write('com.bich.shenron.client.model.LindverGeoModel',(MAIN/'com/bich/shenron/client/model/LindverGeoModel.java').read_text())
 write('com.bich.shenron.entity.LindverWeaponDefinition',(MAIN/'com/bich/shenron/entity/LindverWeaponDefinition.java').read_text())
 stub('com.bich.shenron.client.animation','LindverWeaponPose','public class LindverWeaponPose {public static void attach(software.bernie.geckolib.cache.object.GeoBone weapon,software.bernie.geckolib.cache.object.GeoBone grip){}}')
 stub('net.minecraft.world.phys','Vec3','public class Vec3{public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}')
 stub('net.minecraft.resources','ResourceLocation','public record ResourceLocation(String namespace,String path){public static ResourceLocation fromNamespaceAndPath(String n,String p){return new ResourceLocation(n,p);}}')
 stub('software.bernie.geckolib.cache.object','GeoBone','''public class GeoBone {
  public float rx,ry,rz,sx=1,sy=1,sz=1;
  private float px,py,pz;private boolean hidden;
  public float getRotX(){return rx;}public float getRotY(){return ry;}public float getRotZ(){return rz;}
  public float getPosX(){return px;}public float getPosY(){return py;}public float getPosZ(){return pz;}
  public float getScaleX(){return sx;}public float getScaleY(){return sy;}public float getScaleZ(){return sz;}
  public boolean isHidden(){return hidden;}public void setHidden(boolean v){hidden=v;}
  public void setRotX(float v){rx=v;}public void setRotY(float v){ry=v;}public void setRotZ(float v){rz=v;}
  public void setPosX(float v){px=v;}public void setPosY(float v){py=v;}public void setPosZ(float v){pz=v;}
  public void setScaleX(float v){sx=v;}public void setScaleY(float v){sy=v;}public void setScaleZ(float v){sz=v;}
 }''')
 stub('software.bernie.geckolib.model','GeoModel','''public abstract class GeoModel<T> {
  public abstract net.minecraft.resources.ResourceLocation getModelResource(T e);
  public abstract net.minecraft.resources.ResourceLocation getTextureResource(T e);
  public abstract net.minecraft.resources.ResourceLocation getAnimationResource(T e);
  public void setCustomAnimations(T e,long id,software.bernie.geckolib.animation.AnimationState<T> s){}
  public void handleAnimations(T e,long id,software.bernie.geckolib.animation.AnimationState<T> s,float partial){setCustomAnimations(e,id,s);}
  public Processor processor=new Processor();public Processor getAnimationProcessor(){return processor;}
  public static class Processor {public java.util.Map<String,software.bernie.geckolib.cache.object.GeoBone> bones=new java.util.HashMap<>();
   public software.bernie.geckolib.cache.object.GeoBone getBone(String n){return bones.computeIfAbsent(n,k->new software.bernie.geckolib.cache.object.GeoBone());}
   public java.util.Collection<software.bernie.geckolib.cache.object.GeoBone> getRegisteredBones(){return bones.values();}}
 }''')
 stub('software.bernie.geckolib.constant','DataTickets','public class DataTickets {public static class Ticket<T>{}public static final Ticket<Double> TICK=new Ticket<>();}')
 stub('software.bernie.geckolib.loading.math','MolangQueries','''public class MolangQueries {
  public record Actor<T>(T animatable,software.bernie.geckolib.animation.AnimationState<?> animationState){}
  public static java.util.function.ToDoubleFunction<Actor<Object>> query;
  public static <T>void setActorVariable(String name,java.util.function.ToDoubleFunction<Actor<T>> v){
    if(!name.equals("query.lindver_flight_time"))throw new AssertionError(name);query=(java.util.function.ToDoubleFunction)v;
  }
 }''')
 write('SecondaryModelHarness','''
 import com.bich.shenron.entity.LindverEntity;import com.bich.shenron.client.model.LindverGeoModel;import software.bernie.geckolib.animation.AnimationState;
 public class SecondaryModelHarness {
  static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
  public static void main(String[]args){
   var model=new LindverGeoModel();var a=new LindverEntity();var b=new LindverEntity();var state=new AnimationState<LindverEntity>();
   a.world=new net.minecraft.world.level.Level();a.world.isClientSide=true;
   b.world=new net.minecraft.world.level.Level();b.world.isClientSide=true;
   for(int i=0;i<100;i++){a.tickCount=i;a.yBodyRot=i*2;a.refreshClientWingAnimation();
    state.partial=.5f;model.handleAnimations(a,1,state,.5f);}
   var left=model.processor.getBone("Left_Wing_Root");var right=model.processor.getBone("Right_Wing_Root");
   check(Math.abs(left.rz+right.rz)>.01,"folded procedural wings respond to a turn");
   float wingRotation=left.rz;
   float[] original=new float[11];
   for(int i=0;i<11;i++){var bone=model.processor.getBone((i==0?"Tail":"Tail"+(i+1))+"_Dynamics");original[i]=bone.ry;check(Float.isFinite(bone.rx)&&Float.isFinite(bone.ry),"valid tail joint");}
   model.handleAnimations(a,1,state,.5f);
   check(left.rz==wingRotation,"duplicate frame accumulates wing rotation");
   for(int i=0;i<11;i++)check(original[i]==model.processor.getBone((i==0?"Tail":"Tail"+(i+1))+"_Dynamics").ry,"duplicate frame accumulates rotation");
   b.tickCount=100;b.refreshClientWingAnimation();model.handleAnimations(b,2,state,.5f);model.handleAnimations(a,1,state,.5f);
   for(int i=0;i<11;i++)check(original[i]==model.processor.getBone((i==0?"Tail":"Tail"+(i+1))+"_Dynamics").ry,"another entity leaks into tail pose");
   check(model.processor.getBone("LeftClaw_Root").sx==1,"claw mesh scaling preserved");
   check(model.processor.getBone("Root_Molang").rx==0,"non-laser root not changed");
   var time=software.bernie.geckolib.loading.math.MolangQueries.query;
   check(time.applyAsDouble(new software.bernie.geckolib.loading.math.MolangQueries.Actor<>(a,state))
          ==a.getSecondaryMotion().flightTime(.5f),"Molang and motion share the same partial sample");
   check(time.applyAsDouble(new software.bernie.geckolib.loading.math.MolangQueries.Actor<>(a,state))
          !=time.applyAsDouble(new software.bernie.geckolib.loading.math.MolangQueries.Actor<>(b,state)),
         "Molang is isolated per actor");
   System.out.println("PASS: actual GeoModel compiles; 11 finite tail joints, no repeated-pass accumulation or entity leakage, claw/root preserved.");
  }
 }''')
 write('com.bich.shenron.combat.LindverSecondaryMotionRegression',
       (ROOT/'src/test/java/com/bich/shenron/combat/LindverSecondaryMotionRegression.java').read_text())
 files=[str(f) for f in root.rglob('*.java')]
 subprocess.run(['javac','-nowarn','-d',str(root/'classes'),*files],check=True)
 for name in ['com.bich.shenron.combat.LindverWingFlightRegression','com.bich.shenron.combat.LindverSecondaryMotionRegression',
              'WingEntityHarness','SecondaryModelHarness']:
  subprocess.run(['java','-cp',str(root/'classes'),name],check=True)

# Full numeric/Molang, rig and gameplay-boundary validation lives in the companion check.
import runpy
runpy.run_path(str(ROOT/'src/test/python/lindver_animation_assets.py'),run_name='__main__')
