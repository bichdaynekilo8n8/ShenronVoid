#!/usr/bin/env python3
"""Compile the ACTUAL Ultimate system/rules and raw damage method against minimal game doubles.
No NeoForge runtime is included in the source-only upload; this is not an in-game test.
Run: python3 src/test/python/ultimate_laser_harness.py
"""
import pathlib, tempfile, subprocess, textwrap, json, math
ROOT = pathlib.Path(__file__).resolve().parents[3]
JAVA = ROOT / 'src/main/java'

def method(text, signature):
    start = text.index(signature)
    brace = text.index('{', start)
    depth = 1
    end = brace + 1
    while depth:
        depth += (text[end] == '{') - (text[end] == '}')
        end += 1
    return text[start:end]

with tempfile.TemporaryDirectory(prefix='lindver-ultimate-') as directory:
    root = pathlib.Path(directory)
    def put(path, content):
        p = root / (path + '.java'); p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(textwrap.dedent(content), encoding='utf-8')
    def stub(package, name, body):
        put(package.replace('.', '/') + '/' + name, 'package '+package+'; '+body)
    put('com/bich/shenron/client/renderer/LindverUltimateLaserRenderer',
        (JAVA/'com/bich/shenron/client/renderer/LindverUltimateLaserRenderer.java').read_text())
    put('com/bich/shenron/client/renderer/ShenronVisualBudget',
        (JAVA/'com/bich/shenron/client/renderer/ShenronVisualBudget.java').read_text())
    stub('net.minecraft.util','Mth','''public class Mth {
        public static float clamp(float x,float a,float b){return Math.max(a,Math.min(b,x));}
        public static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));}
        public static double lerp(double t,double a,double b){return a+(b-a)*t;}
        public static float rotLerp(float t,float a,float b){float d=(b-a)%360;if(d>=180)d-=360;if(d< -180)d+=360;return a+t*d;}
    }''')
    stub('org.joml','Vector3f','public class Vector3f {public float x,y,z;public Vector3f(float x,float y,float z){this.x=x;this.y=y;this.z=z;}}')
    stub('com.mojang.blaze3d.vertex','PoseStack','public class PoseStack {public static class Pose {} public Pose last(){return new Pose();}public void pushPose(){}public void popPose(){}public void translate(double x,double y,double z){}}')
    stub('com.mojang.blaze3d.vertex','VertexConsumer','''public class VertexConsumer {
        public int count,colors;public long alphaSum;public float maxX=-Float.MAX_VALUE,minX=Float.MAX_VALUE;
        public VertexConsumer addVertex(PoseStack.Pose p,float x,float y,float z){count++;maxX=Math.max(maxX,x);minX=Math.min(minX,x);return this;}
        public VertexConsumer setColor(int color){colors++;alphaSum+=(color>>>24);return this;}}
    ''')
    stub('net.minecraft.client.renderer','RenderType','public class RenderType {public static RenderType dragonRays(){return new RenderType();}}')
    stub('net.minecraft.client.renderer','MultiBufferSource','''public class MultiBufferSource {
        public com.mojang.blaze3d.vertex.VertexConsumer out=new com.mojang.blaze3d.vertex.VertexConsumer();
        public com.mojang.blaze3d.vertex.VertexConsumer getBuffer(RenderType type){return out;}}
    ''')
    for name in ['ShenronSwordRules', 'ShenronShadowRules', 'LindverUltimateLaserRules', 'LindverUltimateLaserSystem', 'ShenronPhase5LindverUltimateShadow', 'LindverSkillSelectionRules', 'SkillCoverage', 'TacticalOpportunityPlan', 'RealityRules', 'CelestialRules']:
        put('com/bich/shenron/combat/'+name, (JAVA/('com/bich/shenron/combat/'+name+'.java')).read_text())
    stub('net.minecraft.world.phys','Vec3','''
        public record Vec3(double x,double y,double z) {
          public static final Vec3 ZERO=new Vec3(0,0,0);
          public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
          public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}
          public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);}
          public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
          public double lengthSqr(){return x*x+y*y+z*z;}
          public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}
          public double horizontalDistance(){return Math.hypot(x,z);}
          public Vec3 normalize(){return scale(1/Math.sqrt(lengthSqr()));}
          public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();}
          public double distanceTo(Vec3 v){return Math.sqrt(distanceToSqr(v));}
          public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
          public Vec3 lerp(Vec3 v,double d){return add(v.subtract(this).scale(d));}
        }
    '''.replace('record Vec3(double x,double y,double z)', 'class Vec3').replace('public static final Vec3 ZERO=', 'public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} public static final Vec3 ZERO='))
    stub('net.minecraft.world.phys','AABB','''
        public class AABB {
          public final double minX,minY,minZ,maxX,maxY,maxZ;
          public AABB(Vec3 a,Vec3 b){minX=Math.min(a.x,b.x);maxX=Math.max(a.x,b.x);minY=Math.min(a.y,b.y);maxY=Math.max(a.y,b.y);minZ=Math.min(a.z,b.z);maxZ=Math.max(a.z,b.z);}
          public AABB inflate(double r){return new AABB(new Vec3(minX-r,minY-r,minZ-r),new Vec3(maxX+r,maxY+r,maxZ+r));}
          public Vec3 getCenter(){return new Vec3((minX+maxX)/2,(minY+maxY)/2,(minZ+maxZ)/2);}
        }
    ''')
    stub('net.minecraft.world.phys','HitResult','''
        public class HitResult { public enum Type {MISS,BLOCK} public Type type; public Vec3 at;
          public HitResult(Type t,Vec3 p){type=t;at=p;} public Type getType(){return type;} public Vec3 getLocation(){return at;}}
    ''')
    stub('net.minecraft.core','BlockPos','''
        public record BlockPos(int x,int y,int z){public static BlockPos containing(net.minecraft.world.phys.Vec3 p){return new BlockPos((int)Math.floor(p.x),(int)Math.floor(p.y),(int)Math.floor(p.z));}}
    ''')
    stub('net.minecraft.world.level','ClipContext','''
        public class ClipContext {public enum Block {COLLIDER} public enum Fluid {NONE} public net.minecraft.world.phys.Vec3 from,to;
          public ClipContext(net.minecraft.world.phys.Vec3 f,net.minecraft.world.phys.Vec3 t,Block b,Fluid v,Object e){from=f;to=t;}}
    ''')
    stub('net.minecraft.world.damagesource','DamageSource','public class DamageSource {}')
    stub('net.minecraft.core.particles','ParticleTypes','public class ParticleTypes {public static final Object ELECTRIC_SPARK=new Object(),LARGE_SMOKE=new Object(),REVERSE_PORTAL=new Object();}')
    stub('net.minecraft.sounds','SoundEvents','public class SoundEvents {public static final Object BEACON_ACTIVATE=new Object(),ENDER_DRAGON_GROWL=new Object();}')
    stub('net.minecraft.sounds','SoundSource','public class SoundSource {public static final Object HOSTILE=new Object();}')
    stub('net.minecraft.nbt','CompoundTag','''
        public class CompoundTag {java.util.Map<String,Object> map=new java.util.HashMap<>();
          public long getLong(String k){return ((Number)map.getOrDefault(k,0L)).longValue();}public void putLong(String k,long v){map.put(k,v);}
          public void putBoolean(String k,boolean v){map.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(map.get(k));}
          public void putUUID(String k,java.util.UUID v){map.put(k,v);}public java.util.UUID getUUID(String k){return (java.util.UUID)map.get(k);}
          public boolean contains(String k){return map.containsKey(k);}public boolean hasUUID(String k){return map.get(k) instanceof java.util.UUID;}public void remove(String k){map.remove(k);}
          public void putInt(String k,int v){map.put(k,v);}public int getInt(String k){return ((Number)map.getOrDefault(k,0)).intValue();}
          public void putDouble(String k,double v){map.put(k,v);}}
    
    ''')
    stub('net.minecraft.world.entity','Entity','''public abstract class Entity {
        public abstract net.minecraft.world.level.Level level();public abstract java.util.UUID getUUID();public abstract boolean isAlive();public abstract boolean isRemoved();
    }''')
    stub('net.minecraft.world.entity','MoverType','public enum MoverType {SELF,PLAYER,PISTON,SHULKER_BOX,SHULKER}')
    stub('net.minecraft.world.entity','LivingEntity','''
        import net.minecraft.world.phys.*; import net.minecraft.server.level.ServerLevel;
        public class LivingEntity extends Entity {
          public java.util.UUID id=java.util.UUID.randomUUID(); public Vec3 pos=Vec3.ZERO; public ServerLevel world;
          public float health=10000,maximum=10000,absorption=0; public boolean removed=false,hurtMarked=false,enemy=true;
          public int deaths,sets,records;public float recorded;public Runnable callback;
          public java.util.UUID getUUID(){return id;}public Vec3 position(){return pos;}public net.minecraft.world.level.Level level(){return world;}
          public boolean isAlive(){return health>0;}public boolean isRemoved(){return removed;}
          public float getHealth(){return health;}public float getMaxHealth(){return maximum;}public float getAbsorptionAmount(){return absorption;}
          public void setAbsorptionAmount(float v){absorption=v;} public void setHealth(float v){health=v;sets++;if(callback!=null)callback.run();}
          public void setLastHurtByMob(LivingEntity e){}public LivingEntity getCombatTracker(){return this;}
          public void recordDamage(net.minecraft.world.damagesource.DamageSource s,float a){records++;recorded+=a;if(callback!=null)callback.run();}
          public void die(net.minecraft.world.damagesource.DamageSource s){deaths++;if(callback!=null)callback.run();}
          public java.util.Set<java.util.UUID> allies=new java.util.HashSet<>();
          public boolean isAlliedTo(Entity e){return e==this||allies.contains(e.getUUID());}
          public double getX(){return pos.x;}public double getY(){return pos.y;}public double getZ(){return pos.z;}
          public void move(MoverType type,Vec3 v){pos=pos.add(v);}
          public AABB getBoundingBox(){return new AABB(pos.add(-.3,0,-.3),pos.add(.3,2,.3));}
        }
    ''')
    stub('com.bich.shenron.entity','LindverEntity','''
        import net.minecraft.world.phys.*;import net.minecraft.world.entity.*;import net.minecraft.nbt.*;
        public class LindverEntity extends LivingEntity {
          public boolean noai,summon,stun,gravity,shadow,ultimate,passenger;public int rage=100,mode,phase,hits,tickCount;public long start;public float length; public Vec3 dir;
          public Vec3 previousLaserDirection;public int laserDirectionReceivedTick;
          public float yaw,bodyYaw,headYaw,pitch;public Vec3 velocity=Vec3.ZERO;
          public float fallDistance;public CompoundTag data=new CompoundTag();
          public boolean isPhaseFiveShadow(){return shadow;}public boolean isPhaseFiveUltimateShadow(){return ultimate;}
          public void setPhaseFiveShadow(boolean v){shadow=v;}public void setPhaseFiveUltimateShadow(boolean v){ultimate=v;}
          public void setCustomNameVisible(boolean v){}public void setTarget(LivingEntity t){}public void setOnGround(boolean v){}
          public void moveTo(double x,double y,double z,float yaw,float pitch){pos=new Vec3(x,y,z);}
          public boolean isPassenger(){return passenger;}public void discard(){removed=true;}
          public float getYRot(){return yaw;}public Vec3 getLookAngle(){double a=Math.toRadians(yaw);return new Vec3(-Math.sin(a),0,Math.cos(a));}
          public Vec3 getPosition(float partial){return pos;}public boolean locked,nativeAim;
          public void setUltimateLaserAimLocked(boolean value){locked=value;}public boolean isUltimateLaserAimLocked(){return locked;}
          public boolean isNoAi(){return noai;}public boolean isSummoning(){return summon;}public boolean isNoGravity(){return gravity;}
          public void setNoGravity(boolean v){gravity=v;}public double distanceToSqr(LivingEntity e){return pos.distanceToSqr(e.pos);}
          public boolean hasLineOfSight(LivingEntity e){return true;}public float getBbHeight(){return 2;}
          public CompoundTag getPersistentData(){return data;}public LindverEntity getNavigation(){return this;}public void stop(){}
          public void setDeltaMovement(Vec3 v){velocity=v;}public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);}
          public void setSpeed(float f){}public void setZza(float f){}public void setXxa(float f){}
          public void setYRot(float f){yaw=f;}public void setYBodyRot(float f){bodyYaw=f;}public void setYHeadRot(float f){headYaw=f;}public void setXRot(float f){pitch=f;}
          public Object blockPosition(){return null;}public LindverEntity damageSources(){return this;}
          public net.minecraft.world.damagesource.DamageSource source(Object type,Object caster){return new net.minecraft.world.damagesource.DamageSource();}
          public void beginUltimateLaser(Vec3 d,float h,float l,long s){phase=1;dir=d;length=l;start=s;}
          public void updateUltimateLaser(int p,Vec3 d,float l){phase=p;dir=d;length=l;} public void endUltimateLaser(){phase=0;length=0;}
          public int getUltimateLaserPhase(){return phase;} public long getUltimateLaserStart(){return start;}
          public float getUltimateLaserHeight(){return 1.3f;} public float getUltimateLaserLength(){return length;}
          public org.joml.Vector3f getUltimateLaserDirection(){return new org.joml.Vector3f((float)dir.x,(float)dir.y,(float)dir.z);}
        }
    ''')
    stub('net.minecraft.world.level','Level','''public class Level {
        public boolean isClientSide=false;public long getGameTime(){return 0L;}
    }''')
    stub('net.minecraft.server.level','ServerLevel','''
        import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.*;
        public class ServerLevel extends Level {
          public long now;public boolean placementAllowed=true;public double wall=36;public int sounds,particles;public int unloadedX=Integer.MAX_VALUE;
          public java.util.List<LivingEntity> entities=new java.util.ArrayList<>();@Override public long getGameTime(){return now;}
          public boolean addFreshEntity(LivingEntity e){e.world=this;entities.add(e);LindverCombatControllerDummy(e);return true;}
          private void LindverCombatControllerDummy(LivingEntity e){if(e instanceof com.bich.shenron.entity.LindverEntity c)com.bich.shenron.combat.LindverCombatController.cancelUltimate(c);}
          public ServerLevel getServer(){return this;}public ServerLevel getPlayerList(){return this;}
          public ServerPlayer getPlayer(java.util.UUID id){return getEntity(id) instanceof ServerPlayer p?p:null;}
          public Entity getEntity(java.util.UUID id){return entities.stream().filter(e->!e.removed&&e.id.equals(id)).findFirst().orElse(null);}
          public boolean hasChunkAt(net.minecraft.core.BlockPos p){return p.x()!=unloadedX;}
          public HitResult clip(ClipContext c){double distance=c.from.distanceTo(c.to);return wall<distance?new HitResult(HitResult.Type.BLOCK,c.from.lerp(c.to,wall/distance)):new HitResult(HitResult.Type.MISS,c.to);}
          public <T extends LivingEntity> java.util.List<T> getEntitiesOfClass(Class<T> cls,AABB box,java.util.function.Predicate<T> filter){return entities.stream().filter(cls::isInstance).map(cls::cast).filter(filter).toList();}
          public void playSound(Object p,Object at,Object sound,Object source,float v,float pitch){sounds++;}
          public void sendParticles(Object type,double x,double y,double z,int n,double a,double b,double c,double speed){particles++;}
        }
    ''')
    stub('com.bich.shenron.registry','ModDamageTypes','public class ModDamageTypes {public static final Object SHENRON_VOID=new Object();}')
    stub('com.bich.shenron.combat','ShenronStunHandler','public class ShenronStunHandler {public static boolean isStunned(com.bich.shenron.entity.LindverEntity e){return e.stun;}}')
    ai_source=(JAVA/'com/bich/shenron/combat/LindverTacticalAI.java').read_text()
    stub('com.bich.shenron.combat','LindverTacticalAI','''import java.util.UUID;import net.minecraft.server.level.ServerLevel;import net.minecraft.server.level.ServerPlayer;import com.bich.shenron.entity.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.player.Player;
        public class LindverTacticalAI {
          public static boolean adaptive(LindverEntity c){return c.nativeAim&&!c.isPhaseFiveShadow();}
          public static boolean isCombatAlly(ServerLevel l,LindverEntity c,LivingEntity t){return c.allies.contains(t.id);}
          public static boolean canStandAt(ServerLevel l,LindverEntity c,net.minecraft.world.phys.Vec3 p){return l.placementAllowed&&p.y==0;}
    '''+method(ai_source,'public static boolean isEnemy(')+'}')
    stub('net.minecraft.world.entity.player','Player','public class Player extends net.minecraft.world.entity.LivingEntity {public boolean isCreative(){return false;}public boolean isSpectator(){return false;}}')
    stub('com.bich.shenron.combat','ShenronPhase4Controller','''public class ShenronPhase4Controller {
        public static final String OWNER_TAG="phase4owner";public static com.bich.shenron.entity.ShenronBossEntity findOwner(com.bich.shenron.entity.LindverEntity c){return null;}}
    ''')
    stub('com.bich.shenron.entity','ShenronBossEntity','''import net.minecraft.world.entity.*;import net.minecraft.nbt.CompoundTag;
        public class ShenronBossEntity extends LivingEntity {
          public boolean phase5=true,awakening,clone,deathCharging,cinematic,landing;public CompoundTag data=new CompoundTag();
          public boolean isPhase5Mirror(){return false;}public java.util.UUID getAllianceRootUUID(){return id;}public boolean isFinalRage(){return false;}public int getFinalRageTicks(){return 0;}public boolean canUseFullPhase5Skills(){return phase5&&!awakening&&!deathCharging&&!cinematic&&!landing;}public boolean isPhase5(){return phase5;}public boolean isAwakening(){return awakening;}public boolean isShadowClone(){return clone;}
          public boolean isDeathCharging(){return deathCharging;}public boolean isDeathCinematic(){return cinematic;}public boolean isDeathLanding(){return landing;}
          public CompoundTag getPersistentData(){return data;}public float getYRot(){return 0;}public java.util.UUID getShadowOwnerUUID(){return null;}
          public boolean isValidCombatTarget(LivingEntity t){return t!=null&&t.world==world&&t.isAlive()&&!t.removed&&!isAlliedTo(t)&&t.enemy;}}
    ''')
    stub('com.bich.shenron.temporal','TemporalEntityTime','public class TemporalEntityTime {public static long time(net.minecraft.world.entity.LivingEntity e){return e.level().getGameTime();}}')
    stub('com.bich.shenron.registry','ModEntities','''public class ModEntities {public static final ModEntities LINDVER=new ModEntities();
        public ModEntities get(){return this;}public com.bich.shenron.entity.LindverEntity create(net.minecraft.server.level.ServerLevel l){var c=new com.bich.shenron.entity.LindverEntity();c.world=l;return c;}}
    ''')
    stub('com.bich.shenron.combat','ShenronPhase5LindverShadow','''import com.bich.shenron.entity.*;import net.minecraft.world.entity.*;import net.minecraft.server.level.*;
        public class ShenronPhase5LindverShadow {
          public static final String OWNER="ShenronVoidP5ShadowOwner",VICTIM="ShenronVoidP5ShadowVictim";
          public static boolean belongsTo(LindverEntity c,ShenronBossEntity o){return c.shadow&&c.data.hasUUID(OWNER)&&c.data.getUUID(OWNER).equals(o.id);}
          public static boolean isLockedVictim(LindverEntity c,LivingEntity t){return c.data.hasUUID(VICTIM)&&c.data.getUUID(VICTIM).equals(t.id);}
          public static void dissolve(ServerLevel l,LindverEntity c){LindverCombatController.cancelUltimate(c);c.discard();}}
    ''')
    stub('com.bich.shenron.combat','LindverRageSystem','''public class LindverRageSystem {
        public static boolean chargeInheritedUltimate(com.bich.shenron.entity.LindverEntity e){e.rage=100;return e.isPhaseFiveUltimateShadow();}
        public static int getRage(com.bich.shenron.entity.LindverEntity e){return e.rage;}
        public static boolean consumeUltimate(com.bich.shenron.entity.LindverEntity e){if(e.rage!=100)return false;e.rage=0;return true;}
        public static void onSkillCast(com.bich.shenron.entity.LindverEntity e){e.rage=Math.min(100,e.rage+2);}
        public static void onSkillHit(com.bich.shenron.entity.LindverEntity e){e.rage=Math.min(100,e.rage+8);}
    }''')
    stub('com.bich.shenron.combat','LindverDeathMarkSystem','''import net.minecraft.server.level.ServerLevel;
        import com.bich.shenron.entity.LindverEntity;import net.minecraft.world.entity.LivingEntity;
        public class LindverDeathMarkSystem {
            public static void onDirectVoidHit(ServerLevel level,LindverEntity caster,LivingEntity target){}
        }''')
    entity_stub = root/'com/bich/shenron/entity/LindverEntity.java'
    entity_source = (JAVA/'com/bich/shenron/entity/LindverEntity.java').read_text()
    entity_stub.write_text(entity_stub.read_text().replace('import net.minecraft.world.phys.*;',
        'import net.minecraft.util.Mth;import net.minecraft.world.phys.*;').rstrip()[:-1]
        + method(entity_source, 'public Vec3 getVisualUltimateLaserDirection(') + method(entity_source, 'public void move(') + method(entity_source, 'public boolean isAlliedTo(') + '}')
    controller = (JAVA/'com/bich/shenron/combat/LindverCombatController.java').read_text()
    raw = method(controller, 'public static boolean dealUltimateVoidDamage(')
    stub('com.bich.shenron.combat','LindverCombatController','''
        import java.util.UUID;import net.minecraft.server.level.ServerLevel;import net.minecraft.nbt.CompoundTag;import com.bich.shenron.entity.LindverEntity;import net.minecraft.world.entity.LivingEntity;import net.minecraft.world.damagesource.DamageSource;
        public class LindverCombatController {
          static final String ATTACK_MODE_TAG="ShenronVoidLindverAttackMode",ATTACK_VICTIM_TAG="ShenronVoidLindverAttackVictim",
              ATTACK_TIME_TAG="ShenronVoidLindverAttackTime",SPEAR_CHARGE_TAG="ShenronVoidLindverSpearCharge";
          static final int ATTACK_ULTIMATE_LASER=14;
          public static void configureStandalone(LindverEntity c){}
          public static void recordNativeRelease(LindverEntity c,int skill){}
          public static void recordNativeOutcome(LindverEntity c,int skill,boolean hit){}
          public static boolean tryShadow(ServerLevel l,LindverEntity c,LivingEntity t){return startShadowUltimate(l,c,t);}
          static final ThreadLocal<UUID> ATTACKER_IN_PROGRESS=new ThreadLocal<>();
          public static boolean guarded(LindverEntity e){return e.id.equals(ATTACKER_IN_PROGRESS.get());}
          public static boolean hasActiveAttack(LindverEntity e){return getCurrentSkillId(e)!=0;}
          public static int getCurrentSkillId(LindverEntity e){return e.data.getInt(ATTACK_MODE_TAG)!=0?e.data.getInt(ATTACK_MODE_TAG):e.mode;}
          public static void cancelUltimate(LindverEntity e){e.mode=0;e.data.remove(ATTACK_MODE_TAG);LindverUltimateLaserSystem.finish(e);}
    '''+raw+method(controller,'static boolean startShadowUltimate(')+'}')
    put('UltimateHarness','''
        import com.bich.shenron.combat.*;import com.bich.shenron.entity.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;
        public class UltimateHarness {
          static int checks;static void check(boolean x,String m){checks++;if(!x)throw new AssertionError(m);}
          static ServerLevel l;static LindverEntity c;static LivingEntity t;
          static void setup(){l=new ServerLevel();c=new LindverEntity();c.world=l;t=new LivingEntity();t.world=l;t.pos=new Vec3(20,0,0);l.entities.add(t);}
          static void cast(){check(LindverUltimateLaserSystem.start(l,c,t),"accepted cast");c.mode=14;}
          static void step(long tick){l.now=tick;LindverUltimateLaserSystem.advance(l,c);}
          public static void main(String[] args){
            setup();c.rage=99;check(!LindverUltimateLaserSystem.start(l,c,t),"reject 99");check(c.rage==99,"rejection keeps rage");c.rage=100;cast();check(c.rage==2&&c.phase==1,"atomic spend and +2 cast Rage/charge");
            check(!LindverUltimateLaserSystem.start(l,c,t),"no overlap");
            // A high-HP target survives all six hits; duplicate/reentrant callbacks cannot add damage.
            t.health=100000;t.maximum=1000;float initial=t.health;
            t.callback=()->{check(LindverCombatController.guarded(c),"guard covers health/combat/death");LindverUltimateLaserSystem.advance(l,c);};
            int pulses=0;
            for(int tick=1;tick<=160;tick++){
              float before=t.health;step(tick);step(tick);step(tick);
              if(t.health<before){pulses++;check(tick==100+(pulses-1)*10,"exact pulse age");check(before-t.health==1089,"raw formula, no attack scaling");}
              if(tick<100)check(t.health==initial&&c.phase==1,"five second safe charge");
            }
            check(pulses==6&&t.sets==6&&t.records==6,"six hits and six single mutations");
            check(!LindverUltimateLaserSystem.isActive(c)&&c.phase==0&&!c.gravity,"cleanup at160");
            check(!LindverCombatController.guarded(c),"guard restored after callback");
            c.rage=100;check(!LindverUltimateLaserSystem.canStart(l,c,t),"persistent cooldown");l.now=360;check(LindverUltimateLaserSystem.canStart(l,c,t),"ready after ten second recovery");
            setup();cast();t.health=100000;t.maximum=1000;step(99);step(109);check(t.sets==0,"skipped pulse is not replayed");step(110);check(t.sets==1,"only current scheduled pulse");step(160);check(t.sets==1,"no catchup at expiry");
            for(int reason=0;reason<8;reason++){
              setup();cast();
              switch(reason){case 0:c.noai=true;break;case 1:c.stun=true;break;case 2:c.summon=true;break;case 3:t.removed=true;break;case 4:c.health=0;break;case 5:c.pos=new Vec3(3,0,0);break;case 6:c.mode=0;break;case 7:l.now=-1;break;}
              LindverUltimateLaserSystem.validate(l,c);check(!LindverUltimateLaserSystem.isActive(c)&&c.phase==0,"cancel reason "+reason);check(c.rage==2,"no refund on cancel; +2 cast Rage retained");
            }
            setup();cast();step(100);t.removed=true;step(110);check(!LindverUltimateLaserSystem.isActive(c)&&c.phase==0,"target loss cancels firing and its visual");LindverUltimateLaserSystem.levelUnloaded(l);check(!LindverUltimateLaserSystem.isActive(c),"level unload clears channel");
            setup();c.nativeAim=true;c.yaw=-90;cast();
            step(89);check(!c.locked,"native aim stays open before tick 90");
            step(90);Vec3 nativeLock=c.dir;check(c.locked,"native aim lock is synchronized at tick 90");
            t.pos=new Vec3(0,8,24);step(99);step(100);
            check(c.locked && c.phase==2 && c.dir==nativeLock,"native aim stays locked from 90 through release");
            LindverUltimateLaserSystem.finish(c);
            // The final charge sample owns release, and no subsequent target motion can redirect it.
            setup();cast();Vec3 initialDir=c.dir;t.pos=new Vec3(20,0,20);step(99);
            check(c.dir.distanceTo(initialDir)>.5&&c.phase==1,"charge tracks changed target");
            t.pos=new Vec3(0,4,20);step(100);Vec3 locked=c.dir;
            check(c.phase==2&&t.sets==1,"release aims current target including elevation");
            t.pos=new Vec3(20,0,0);step(110);check(t.sets==1&&c.dir==locked,"no homing after release");LindverUltimateLaserSystem.finish(c);
            // Verify every charge tick, arbitrary yaw/pitch, rotation ownership, anchor and new hit axes.
            setup();cast();Vec3 anchor=c.pos;
            for(int tick=1;tick<=100;tick++){
              double a=tick*.09;t.pos=new Vec3(Math.cos(a)*20,Math.sin(a*2)*5,Math.sin(a)*20);
              c.velocity=new Vec3(1,2,3);step(tick);
              Vec3 expected=t.getBoundingBox().getCenter().subtract(anchor.add(0,1.3f,0)).normalize();
              check(c.dir.distanceTo(expected)<1e-6,"per-tick exact aim "+tick);
              check(c.pos.distanceTo(anchor)<1e-12&&c.velocity.lengthSqr()==0,"stationary throughout charge");
              check(c.yaw==c.bodyYaw&&c.yaw==c.headYaw,"body and head share aim");
              check(Math.abs(c.pitch+Math.toDegrees(Math.asin(c.dir.y)))<1e-4,"pitch follows aim");
            }
            locked=c.dir;int releaseHits=t.sets;
            for(int tick=101;tick<160;tick++){
              t.pos=new Vec3(-locked.z*20,0,locked.x*20);step(tick);
              check(c.dir==locked&&c.pos.distanceTo(anchor)==0,"fixed channel during all 60 fire ticks");
              check(t.sets==releaseHits,"new position outside locked hitbox");
            }
            LindverUltimateLaserSystem.finish(c);
            for(int tick:new int[]{1,99,100}){
              setup();cast();t.pos=new Vec3(37,0,0);step(tick);
              check(!LindverUltimateLaserSystem.isActive(c)&&c.phase==0,"out-of-range charge cancels at "+tick);
            }
            setup();cast();t.pos=new Vec3(20,0,20);step(99);locked=c.dir;
            t.pos=new Vec3(-20,0,0);step(109);check(c.dir==locked&&c.phase==2,"skipped boundary cannot track in fire");LindverUltimateLaserSystem.finish(c);
            setup();cast();t.pos=new Vec3(0,1.3f-1,0);step(50);check(c.dir.lengthSqr()>.99,"overlap retains finite bearing");LindverUltimateLaserSystem.finish(c);
            setup();cast();t.health=0;step(100);check(c.phase==0,"death at release cancels safely");
            setup();cast();step(100);locked=c.dir;t.pos=new Vec3(1000,0,0);step(110);check(c.dir==locked&&c.phase==2,"range loss after release does not retarget/cancel");LindverUltimateLaserSystem.finish(c);
            // Actual client direction helper: shortest angular path and immediate fire lock.
            setup();cast();c.previousLaserDirection=new Vec3(0,0,-1);c.dir=new Vec3(0,0,1);
            for(int i=0;i<=10;i++)check(Math.abs(c.getVisualUltimateLaserDirection(i/10f).lengthSqr()-1)<1e-6,"opposite-bearing interpolation is finite");
            c.phase=2;check(c.getVisualUltimateLaserDirection(0).distanceTo(c.dir)<1e-6,"fire ignores interpolation history");LindverUltimateLaserSystem.finish(c);
            setup();l.wall=8;cast();step(100);check(c.length==8&&t.sets==0,"wall clips visuals and damage together");LindverUltimateLaserSystem.finish(c);
            setup();l.unloadedX=10;cast();check(c.length<11,"intermediate unloaded chunk bounds ray");LindverUltimateLaserSystem.finish(c);
            setup();LivingEntity v=new LivingEntity();v.world=l;v.health=2000;v.absorption=500;
            LindverCombatController.dealUltimateVoidDamage(c,v,new net.minecraft.world.damagesource.DamageSource(),1000);
            check(v.health==1500&&v.absorption==0&&v.sets==1,"absorption uses shared damage budget");
            v.health=20;v.absorption=0;v.callback=()->check(LindverCombatController.guarded(c),"lethal callback guard");
            LindverCombatController.dealUltimateVoidDamage(c,v,new net.minecraft.world.damagesource.DamageSource(),118.8f);check(v.health==0&&v.deaths==1,"one attributed void death");
            check(Math.abs(LindverUltimateLaserRules.damage(20)-118.8f)<.0001,"player formula");
            check(LindverUltimateLaserRules.damage(Float.NaN)==99,"nonfinite max health handled");
            // Axis-aligned and rotated finite prism boundary checks.
            double[][] axes={{0,0,1},{0,1,0},{1,0,0}};
            check(LindverUltimateLaserRules.intersects(new double[]{18,0,0},axes,36,new double[]{-.1,-.1,-.1},new double[]{.1,.1,.1}),"origin-inside hit");
            check(!LindverUltimateLaserRules.intersects(new double[]{18,0,0},axes,36,new double[]{36.01,-.1,-.1},new double[]{37,.1,.1}),"flat range cap");
            check(!LindverUltimateLaserRules.intersects(new double[]{18,0,0},axes,36,new double[]{10,1.36,-.1},new double[]{11,2,.1}),"outside width");
            check(!LindverUltimateLaserRules.intersects(new double[]{18,0,0},axes,0,new double[]{0,0,0},new double[]{1,1,1}),"zero beam no hit");
            for(int i=0;i<360;i++){
              double a=i*Math.PI/180,d=Math.cos(a),s=Math.sin(a);double[][] rotated={{-s,0,d},{0,1,0},{d,0,s}};
              double x=d*10,z=s*10;check(LindverUltimateLaserRules.intersects(new double[]{18*d,0,18*s},rotated,36,new double[]{x-.1,-.1,z-.1},new double[]{x+.1,.1,z+.1}),"rotated center hit");
              x+=-s*2;z+=d*2;check(!LindverUltimateLaserRules.intersects(new double[]{18*d,0,18*s},rotated,36,new double[]{x-.1,-.1,z-.1},new double[]{x+.1,.1,z+.1}),"rotated outside miss");
            }
            setup();t.pos=new Vec3(20,.3,0);cast();l.now=10;
            var stack=new com.mojang.blaze3d.vertex.PoseStack();var buffers=new net.minecraft.client.renderer.MultiBufferSource();
            com.bich.shenron.client.renderer.LindverUltimateLaserRenderer.render(c,0,stack,buffers);
            check(buffers.out.count==432,"bounded charge geometry: 432 vertices");
            check(buffers.out.maxX<36.01&&buffers.out.minX>-.01,"render starts at origin, finite length");
            step(100);buffers=new net.minecraft.client.renderer.MultiBufferSource();
            com.bich.shenron.client.renderer.LindverUltimateLaserRenderer.render(c,0,stack,buffers);
            check(buffers.out.count==336,"bounded firing geometry: prism rails and one pulse front");
            double fullBeamAlpha=buffers.out.alphaSum/(double)buffers.out.colors;
            l.now=157;buffers=new net.minecraft.client.renderer.MultiBufferSource();
            com.bich.shenron.client.renderer.LindverUltimateLaserRenderer.render(c,0,stack,buffers);
            check(buffers.out.count==336&&buffers.out.alphaSum/(double)buffers.out.colors<fullBeamAlpha/2,
                  "release fade lowers opacity without shortening the exact hitbox");
            l.now=160;buffers=new net.minecraft.client.renderer.MultiBufferSource();
            com.bich.shenron.client.renderer.LindverUltimateLaserRenderer.render(c,0,stack,buffers);
            check(buffers.out.count==0,"client stops stale visual at expiry");
            LindverUltimateLaserSystem.finish(c);
            // Skill 21: separate lease, zero Rage, one native channel, fixed initial aim.
            setup();var owner=new ShenronBossEntity();owner.world=l;l.entities.add(owner);
            java.util.UUID skill19=java.util.UUID.randomUUID();owner.data.putUUID("ShenronVoidP5ShadowActive",skill19);
            check(ShenronPhase5LindverUltimateShadow.summon(l,owner,t),"skill21 summons");
            LindverEntity shade=(LindverEntity)l.entities.stream().filter(e->e instanceof LindverEntity).findFirst().orElseThrow();
            check(shade.rage==2,"shadow spends its inherited full Rage and receives the native cast reward");
            check(shade.data.getLong("ShenronVoidLindverUltimateReadyAt")==LindverUltimateLaserRules.TOTAL_TICKS+LindverUltimateLaserRules.COOLDOWN_TICKS,
                  "shared cooldown belongs to the shade");
            check(owner.data.getUUID("ShenronVoidP5ShadowActive").equals(skill19),"skill19 lease untouched");
            check(!ShenronPhase5LindverUltimateShadow.canSummon(owner),"one ultimate shade per owner");
            check(!LindverUltimateLaserSystem.canStart(l,shade,t),"shadow cannot start native ultimate");
            Vec3 shadeAnchor=shade.pos,shadowDir=shade.dir;
            shade.move(net.minecraft.world.entity.MoverType.PISTON,new Vec3(4,5,6));
            check(shade.pos.distanceTo(shadeAnchor)==0,"actual entity move override rejects piston displacement");
            t.pos=new Vec3(20,3,16);
            for(int tick=1;tick<100;tick++){
              l.now=tick;LindverUltimateLaserSystem.validate(l,shade);
              check(ShenronPhase5LindverUltimateShadow.tick(l,shade),"one-shot lifecycle active during charge");
              LindverUltimateLaserSystem.advance(l,shade);
              check(shade.pos.distanceTo(shadeAnchor)==0,"shadow remains anchored during aim tracking");
              if(tick==90){check(shade.locked&&shade.dir.distanceTo(shadowDir)>.1,"shadow tracks before the native lock");shadowDir=shade.dir;}
              if(tick>90)check(shade.dir==shadowDir,"shadow retains its locked direction");
            }
            check(!ShenronPhase5LindverUltimateShadow.summon(l,owner,t),"no overlapping summon");
            t.health=100000;t.maximum=1000;
            var ally=new LivingEntity();ally.world=l;ally.pos=t.pos;owner.allies.add(ally.id);l.entities.add(ally);
            var nativeLindver=new LindverEntity();nativeLindver.world=l;nativeLindver.pos=t.pos;l.entities.add(nativeLindver);
            owner.pos=t.pos;
            var otherShenron=new ShenronBossEntity();otherShenron.world=l;otherShenron.pos=t.pos;l.entities.add(otherShenron);
            int beforeHits=t.sets;
            for(int tick=100;tick<160;tick++){
              l.now=tick;check(ShenronPhase5LindverUltimateShadow.tick(l,shade),"shade survives until full laser finishes");
              LindverUltimateLaserSystem.advance(l,shade);
              check(shade.dir==shadowDir,"shadow firing remains fixed");
            }
            check(t.sets-beforeHits==6,"shadow uses all six original damage pulses");
            check(ally.sets==0&&owner.sets==0&&nativeLindver.sets==0&&otherShenron.sets==0,"beam excludes every Shenron, Lindver and owner's allies");
            check(nativeLindver.rage==100&&nativeLindver.data.getLong("ShenronVoidLindverUltimateReadyAt")==0,"native Lindver unchanged");
            l.now=160;check(!ShenronPhase5LindverUltimateShadow.tick(l,shade)&&shade.removed&&shade.phase==0,"dissolve only after 160 ticks");
            check(ShenronPhase5LindverUltimateShadow.canSummon(owner),"lease released at end");
            check(!LindverCombatController.tryShadow(l,shade,t),"completed shade cannot cast twice");
            check(owner.data.getUUID("ShenronVoidP5ShadowActive").equals(skill19),"skill19 state survives skill21 cleanup");
            // A deleted target during firing does not prematurely cut off the committed laser.
            for(int reason=0;reason<7;reason++){
              setup();owner=new ShenronBossEntity();owner.world=l;l.entities.add(owner);
              check(ShenronPhase5LindverUltimateShadow.summon(l,owner,t),"lifecycle setup");
              shade=(LindverEntity)l.entities.stream().filter(e->e instanceof LindverEntity).findFirst().orElseThrow();
              switch(reason){case 0:owner.health=0;break;case 1:owner.removed=true;break;case 2:owner.phase5=false;break;
                case 3:shade.passenger=true;break;case 4:LindverCombatController.cancelUltimate(shade);break;
                case 5:t.removed=true;LindverUltimateLaserSystem.validate(l,shade);break;
                case 6:l.now=100;LindverUltimateLaserSystem.advance(l,shade);t.removed=true;break;}
              boolean active=ShenronPhase5LindverUltimateShadow.tick(l,shade);
              check(active==(reason==6),"safe owner/target/abort handling "+reason);
              if(reason==6){l.now=160;ShenronPhase5LindverUltimateShadow.tick(l,shade);}
              check(shade.removed&&ShenronPhase5LindverUltimateShadow.canSummon(owner)==(reason>=3),"cleanup/release for reason "+reason);
            }
            setup();owner=new ShenronBossEntity();owner.world=l;l.entities.add(owner);l.placementAllowed=false;
            check(!ShenronPhase5LindverUltimateShadow.summon(l,owner,t),"unsafe spawn fails without adding a shade");
            check(ShenronPhase5LindverUltimateShadow.canSummon(owner),"failed spawn leaves no lease");
            System.out.println("PASS: "+checks+" assertions (actual Ultimate system, rules and raw damage method; game doubles).");
          }
        }
    ''')
    stub('com.bich.shenron.command','CommandImmortality','''public class CommandImmortality {
      public static void record(net.minecraft.world.entity.LivingEntity target,float damage){}
    }''')
    stub('com.bich.shenron.command','ForceSkillTest','''public class ForceSkillTest {
      public static boolean active(net.minecraft.world.entity.Entity e){return false;}
    }''')
    stub('com.bich.shenron.combat','ShenronPhase5AbsoluteAnnihilation','''public class ShenronPhase5AbsoluteAnnihilation {
      public static final int CHARGE_TICKS=240,WAVE_TICKS=60;
    }''')
    stub('com.bich.shenron.world.altar','AltarEncounter','''public class AltarEncounter {
      public static <T extends net.minecraft.world.entity.Entity> T inherit(net.minecraft.world.entity.Entity owner,T child){return child;}
      public static boolean contains(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 at){return true;}
      public static boolean affects(net.minecraft.world.entity.Entity e,net.minecraft.world.entity.Entity target){return true;}
    }''')
    stub('com.bich.shenron.world.altar','ArenaResonanceProfile','public enum ArenaResonanceProfile {LINDVER_ULTIMATE_LASER,LINDVER_SHADOW_ULTIMATE}')
    stub('com.bich.shenron.world.altar','ArenaResonance','''public class ArenaResonance {
      public static void begin(Object entity,ArenaResonanceProfile profile,Object point){}
      public static void impact(Object entity,ArenaResonanceProfile profile,Object point){}
      public static void beam(Object entity,ArenaResonanceProfile profile,Object from,Object to){}
    }''')
    stub('net.minecraft.server.level','ServerPlayer','public class ServerPlayer extends net.minecraft.world.entity.player.Player {}')
    stub('com.bich.shenron.client.renderer','ShaderPackState','public class ShaderPackState {static boolean shadowPass(){return false;}}')
    stub('com.bich.shenron.client.renderer','CinematicMaterials','public class CinematicMaterials {static boolean reduced(){return false;}}')
    stub('com.bich.shenron.client.renderer','PhotonCombatVfx','''public class PhotonCombatVfx {
      enum Cue { LINDVER_BEAM }
      static void play(Cue cue,java.util.UUID caster,long tick,net.minecraft.world.phys.Vec3 at,net.minecraft.world.phys.Vec3 direction){}
    }''')
    stub('com.bich.shenron.client.renderer','Phase3BeamMesh','''public class Phase3BeamMesh {
      static class Basis {static Basis from(net.minecraft.world.phys.Vec3 direction){return new Basis();}}
      static void visualBeam(Object pose,Basis axis,double length,double radius,double time,int sides,float fade,int halo,int core){}
    }''')
    stub('com.bich.shenron.client.renderer','ShenronVfxGeometry','''public class ShenronVfxGeometry {
      static final net.minecraft.client.renderer.RenderType SILVER=new net.minecraft.client.renderer.RenderType();
      static void surface(com.mojang.blaze3d.vertex.VertexConsumer out){}
    }''')
    files = [str(p) for p in root.rglob('*.java')]
    subprocess.run(['javac', '-d', str(root/'classes'), *files], check=True)
    subprocess.run(['java', '-cp', str(root/'classes'), 'UltimateHarness'], check=True)
# Validate all authored bones and retain previous clips when a baseline is available.
animations = json.loads((ROOT/'src/main/resources/assets/shenronvoid/animations/entity/lindver.animation.json').read_text())['animations']
bones={b['name'] for b in json.loads((ROOT/'src/main/resources/assets/shenronvoid/geo/entity/lindver.geo.json').read_text())['minecraft:geometry'][0]['bones']}
for name in ['animation.lindver.ultimate_charge','animation.lindver.ultimate_fire']:
    assert set(animations[name]['bones']) <= bones, name+' references missing bones'
print('PASS: Ultimate animation JSON and rig bone references.')
