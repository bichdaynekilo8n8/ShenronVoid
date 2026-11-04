#!/usr/bin/env python3
"""Java 21 regression against actual wing rules and unchanged production entity methods.
Game/GeckoLib API doubles verify decisions/controller order; not an actual mod build or render.
Run from project root: python3 src/test/python/wing_animation_harness.py
"""
import json,pathlib,subprocess,tempfile,re,math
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
 for name in ['LindverWingFlightRules','LindverMidSkillRules','LindverLateSkillRules','LindverEarlySkillRules','LindverMovementPolicy']:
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
 stub('net.minecraft.network.syncher','EntityDataSerializers','public class EntityDataSerializers { public static final Object INT=new Object(),FLOAT=new Object(),BOOLEAN=new Object(),LONG=new Object(),VECTOR3=new Object();}')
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
  public static double clamp(double n,double a,double b){return Math.max(a,Math.min(b,n));}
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
  public PlayState setAndContinue(RawAnimation a){chosen=a.name;return PlayState.CONTINUE;}
  public AnimationController<T> getController(){return controller;}
 }''')
 stub('software.bernie.geckolib.animation','AnimationController','''public class AnimationController<T> {
  public String name;public T owner;public java.util.function.Function<AnimationState<T>,PlayState> predicate;
  public java.util.function.Function<AnimationState<T>,Double> speed;
  public AnimationController(T o,String n,int ticks,java.util.function.Function<AnimationState<T>,PlayState> p){owner=o;name=n;predicate=p;}
  public AnimationController<T> setAnimationSpeedHandler(java.util.function.Function<AnimationState<T>,Double> p){speed=p;return this;}
  public AnimationController<T> triggerableAnim(String s,RawAnimation a){return this;}public void forceAnimationReset(){}
  public AnimationState<T> evaluate(){var s=new AnimationState<T>();s.entity=owner;s.controller=this;predicate.apply(s);return s;}
 }''')
 stub('software.bernie.geckolib.animation','AnimatableManager','''public class AnimatableManager {
  public static class ControllerRegistrar {public java.util.List<AnimationController<?>> controllers=new java.util.ArrayList<>();public void add(AnimationController<?> c){controllers.add(c);}}
 }''')
 stub('com.bich.shenron.combat','LindverCombatController','''public class LindverCombatController {public static double getAttackAnimationSpeed(Object e){return 1;}}''')
 stub('com.bich.shenron.combat','ShenronStunHandler','''public class ShenronStunHandler {public static boolean isStunned(com.bich.shenron.entity.LindverEntity e){return e.stunned;}}''')
 source=(MAIN/'com/bich/shenron/entity/LindverEntity.java').read_text()
 # Preserve exact production definitions/methods. Only surrounding game APIs are doubles.
 declarations=re.findall(r'private static final EntityDataAccessor<[^;]+;',source)
 declarations+=re.findall(r'private static final RawAnimation(?:\[\])? [\s\S]*?;',source)
 declarations += [re.search(r'private final LindverWingFlightRules.Tracker wingFlight[^;]*;',source).group(),
                  re.search(r'private double wingPreviousX[^;]*;',source).group(),
                  re.search(r'private long wingPreviousTick[^;]*;',source).group()]
 methods='\n'.join(extract(source,signature) for signature in [
  'public LindverWingFlightRules.Mode getWingFlightMode()', 'public void resetWingAnimation()',
  'public void refreshWingAnimation()', 'public void registerControllers(', 'protected void defineSynchedData('])
 stub('com.bich.shenron.entity','Base','''public class Base {
  protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder){}
  public void registerControllers(software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar r){}
 }''')
 write('com.bich.shenron.entity.LindverEntity','''package com.bich.shenron.entity;
 import com.bich.shenron.combat.*;import com.bich.shenron.combat.LindverMovementPolicy.State;
 import net.minecraft.network.syncher.*;import net.minecraft.util.Mth;import software.bernie.geckolib.animation.*;
 public class LindverEntity extends Base {
 '''+'\n'.join(declarations)+'''
 public SynchedEntityData entityData=new SynchedEntityData(); public net.minecraft.world.level.Level world=new net.minecraft.server.level.ServerLevel();
 public boolean dead,removed,summoning,wet,lava,passenger,noai,stunned,powered,gravity,combat,ground=true;
 public int mid,late,early;public double x,y,z,acceleration=1,visualGroundSpeed;public boolean runningAnimation;
 public LindverEntity(){defineSynchedData(new SynchedEntityData.Builder(entityData));}
 public net.minecraft.world.level.Level level(){return world;}public double getX(){return x;}public double getY(){return y;}public double getZ(){return z;}
 public boolean isDeadOrDying(){return dead;}public boolean isRemoved(){return removed;}public boolean isSummoning(){return summoning;}
 public boolean isInWaterOrBubble(){return wet;}public boolean isInLava(){return lava;}public boolean isPassenger(){return passenger;}
 public boolean isNoAi(){return noai;}public boolean isNoGravity(){return gravity;}private boolean isAirborneSkillActive(){return powered;}
 public int getMidSkillPose(){return mid;}public int getLateSkillPose(){return late;}public int getEarlySkillPose(){return early;}
 public int getUltimateLaserPhase(){return 0;}public boolean onGround(){return ground;}public double getScale(){return 1.2;}
 public double getAccelerationMultiplier(){return acceleration;}
 public net.minecraft.world.phys.AABB getBoundingBox(){return new net.minecraft.world.phys.AABB(x-.54,y,z-.54,x+.54,y+3,z+.54);}
 public void setCombat(boolean v){combat=v;entityData.set(DATA_COMBAT_ANIMATING,v);}
 '''+methods+'}')
 write('WingEntityHarness','''
 import com.bich.shenron.entity.*;import com.bich.shenron.combat.*;import static com.bich.shenron.combat.LindverWingFlightRules.Mode.*;
 @SuppressWarnings({"unchecked","rawtypes"}) public class WingEntityHarness {
 static int checks;static void check(boolean v,String s){checks++;if(!v)throw new AssertionError(s);}
 static void tick(LindverEntity e){e.world.now++;LindverWingAnimationSystem.afterCombat(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(e));}
 public static void main(String[] args){
  LindverEntity e=new LindverEntity();e.powered=true;e.gravity=true;tick(e);
  check(e.getWingFlightMode()==FOLDED,"grounded claw/laser does not become flight");
  e.mid=LindverMidSkillRules.STORM_RISE;tick(e);check(e.getWingFlightMode()==TAKEOFF,"pose primes takeoff before first displacement");
  e.world.supported=false;e.ground=true;
  for(int i=0;i<9;i++){e.y+=.2;tick(e);}
  check(e.getWingFlightMode()==CLIMB,"setPos ascent detected despite zero velocity and stale onGround");
  check(e.world.tested.maxY<=e.y+.002&&e.world.tested.minY>=e.y-.101,"thin real foot support test");
  e.mid=LindverMidSkillRules.STORM_HOVER;tick(e);check(e.getWingFlightMode()==HOVER,"stationary hover");
  e.x+=.25;tick(e);check(e.getWingFlightMode()==CRUISE,"horizontal displacement");
  e.mid=LindverMidSkillRules.DIVE_STRIKE;e.y-=.3;tick(e);check(e.getWingFlightMode()==DIVE,"spear dive keeps wings open");
  e.mid=0;e.late=LindverLateSkillRules.AERIAL_LAND;e.y-=.1;tick(e);check(e.getWingFlightMode()==BRAKE,"airborne landing brake");
  e.world.supported=true;e.ground=false;tick(e);check(e.getWingFlightMode()==LAND,"real support beats stale airborne flag");
  for(int i=0;i<8;i++)tick(e);check(e.getWingFlightMode()==FOLDED,"fold completes");
  e.late=0;e.mid=0;e.y+=80;e.x+=80;tick(e);check(e.getWingFlightMode()==FOLDED,"teleport to grounded position does not flap");
  e.powered=false;e.gravity=false;e.world.supported=false;
  for(int i=0;i<3;i++){e.y-=.2;tick(e);}check(e.getWingFlightMode()==GLIDE,"cancelled flight opens passive glide");
  e.resetWingAnimation();check(e.getWingFlightMode()==FOLDED,"entity lifecycle reset");
  e.world.isClientSide=true;e.powered=true;e.mid=1;tick(e);check(e.getWingFlightMode()==FOLDED,"client cannot set authoritative mode");e.world.isClientSide=false;
  // Actual registerControllers method: last layer must own wings even while body combat is STOPped.
  var r=new software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar();e.registerControllers(r);
  var last=r.controllers.getLast();check(last.name.equals("lindver_flight_wings"),"wing layer registered LAST after triggerable parry/claw");
  e.resetWingAnimation();e.setCombat(true);e.world.supported=false;e.mid=1;e.powered=true;tick(e);
  check(r.controllers.getFirst().evaluate().chosen==null,"body movement suppressed during skill");
  check(last.evaluate().chosen.equals("animation.lindver.wings_takeoff"),"wings still play during combat");
  e.acceleration=1.99;check(last.speed.apply((software.bernie.geckolib.animation.AnimationState)last.evaluate())==1.0,"wing speed not doubled by low HP");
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
 files=[str(f) for f in root.rglob('*.java')]
 subprocess.run(['javac','-nowarn','-d',str(root/'classes'),*files],check=True)
 for name in ['com.bich.shenron.combat.LindverWingFlightRegression','WingEntityHarness']:
  subprocess.run(['java','-cp',str(root/'classes'),name],check=True)

# Asset correctness is checked from the shipped JSON, not duplicated expected implementation code.
animations=json.loads((ROOT/'src/main/resources/assets/shenronvoid/animations/entity/lindver.animation.json').read_text())['animations']
rig={b['name'] for b in json.loads((ROOT/'src/main/resources/assets/shenronvoid/geo/entity/lindver.geo.json').read_text())['minecraft:geometry'][0]['bones']}
clips={n:a for n,a in animations.items() if n.startswith('animation.lindver.wings_')}
assert len(clips)==8
count=0
for name,clip in clips.items():
 assert len(clip['bones'])==54
 assert set(clip['bones'])<=rig
 assert all(n.startswith(('Left_Wing','Right_Wing')) for n in clip['bones']),name+' overwrites non-wing body'
 for bone,transform in clip['bones'].items():
  for channel,track in transform.items():
   keys=sorted((float(k),v) for k,v in track.items())
   assert abs(keys[0][0])<1e-6 and abs(keys[-1][0]-clip['animation_length'])<1e-6
   if clip['loop']:assert keys[0][1]==keys[-1][1],name+' loop seam'
   for time,vector in keys:
    assert len(vector)==3 and all(math.isfinite(v) for v in vector)
    if channel=='scale':assert all(v>0 for v in vector),name+' singular scale'
    count+=1
  if bone.startswith('Left_Wing') and not name.endswith(('takeoff','land')):
   mirror=clip['bones'][bone.replace('Left_Wing','Right_Wing',1)]
   for key,rotation in transform['rotation'].items():
    assert mirror['rotation'][key]==[rotation[0],-rotation[1],-rotation[2]],name+' asymmetric wing'
# No surprise attack/body asset replacement in the patch.
print(f'PASS: 8 wing-only clips, 54 valid bones/clip, {count} finite transforms, loop seams, symmetry and positive scales.')
