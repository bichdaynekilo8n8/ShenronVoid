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
    stub('org.joml','Vector3f','public class Vector3f {public float x,y,z;public Vector3f(float x,float y,float z){this.x=x;this.y=y;this.z=z;}}')
    stub('com.mojang.blaze3d.vertex','PoseStack','public class PoseStack {public static class Pose {} public Pose last(){return new Pose();}}')
    stub('com.mojang.blaze3d.vertex','VertexConsumer','''public class VertexConsumer {
        public int count;public float maxX=-Float.MAX_VALUE,minX=Float.MAX_VALUE;
        public VertexConsumer addVertex(PoseStack.Pose p,float x,float y,float z){count++;maxX=Math.max(maxX,x);minX=Math.min(minX,x);return this;}
        public VertexConsumer setColor(int color){return this;}}
    ''')
    stub('net.minecraft.client.renderer','RenderType','public class RenderType {public static RenderType dragonRays(){return new RenderType();}}')
    stub('net.minecraft.client.renderer','MultiBufferSource','''public class MultiBufferSource {
        public com.mojang.blaze3d.vertex.VertexConsumer out=new com.mojang.blaze3d.vertex.VertexConsumer();
        public com.mojang.blaze3d.vertex.VertexConsumer getBuffer(RenderType type){return out;}}
    ''')
    for name in ['LindverUltimateLaserRules', 'LindverUltimateLaserSystem']:
        put('com/bich/shenron/combat/'+name, (JAVA/('com/bich/shenron/combat/'+name+'.java')).read_text())
    stub('net.minecraft.world.phys','Vec3','''
        public record Vec3(double x,double y,double z) {
          public static final Vec3 ZERO=new Vec3(0,0,0);
          public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
          public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}
          public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);}
          public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
          public double lengthSqr(){return x*x+y*y+z*z;}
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
    stub('net.minecraft.core.particles','ParticleTypes','public class ParticleTypes {public static final Object ELECTRIC_SPARK=new Object();}')
    stub('net.minecraft.sounds','SoundEvents','public class SoundEvents {public static final Object BEACON_ACTIVATE=new Object(),ENDER_DRAGON_GROWL=new Object();}')
    stub('net.minecraft.sounds','SoundSource','public class SoundSource {public static final Object HOSTILE=new Object();}')
    stub('net.minecraft.nbt','CompoundTag','''
        public class CompoundTag {java.util.Map<String,Long> map=new java.util.HashMap<>();public long getLong(String k){return map.getOrDefault(k,0L);}public void putLong(String k,long v){map.put(k,v);}}
    ''')
    stub('net.minecraft.world.entity','LivingEntity','''
        import net.minecraft.world.phys.*; import net.minecraft.server.level.ServerLevel;
        public class LivingEntity {
          public java.util.UUID id=java.util.UUID.randomUUID(); public Vec3 pos=Vec3.ZERO; public ServerLevel world;
          public float health=10000,maximum=10000,absorption=0; public boolean removed=false,hurtMarked=false,enemy=true;
          public int deaths,sets,records;public float recorded;public Runnable callback;
          public java.util.UUID getUUID(){return id;}public Vec3 position(){return pos;}public ServerLevel level(){return world;}
          public boolean isAlive(){return health>0;}public boolean isRemoved(){return removed;}
          public float getHealth(){return health;}public float getMaxHealth(){return maximum;}public float getAbsorptionAmount(){return absorption;}
          public void setAbsorptionAmount(float v){absorption=v;} public void setHealth(float v){health=v;sets++;if(callback!=null)callback.run();}
          public void setLastHurtByMob(LivingEntity e){}public LivingEntity getCombatTracker(){return this;}
          public void recordDamage(net.minecraft.world.damagesource.DamageSource s,float a){records++;recorded+=a;if(callback!=null)callback.run();}
          public void die(net.minecraft.world.damagesource.DamageSource s){deaths++;if(callback!=null)callback.run();}
          public AABB getBoundingBox(){return new AABB(pos.add(-.3,0,-.3),pos.add(.3,2,.3));}
        }
    ''')
    stub('com.bich.shenron.entity','LindverEntity','''
        import net.minecraft.world.phys.*;import net.minecraft.world.entity.*;import net.minecraft.nbt.*;
        public class LindverEntity extends LivingEntity {
          public boolean noai,summon,stun,gravity;public int rage=100,mode,phase,hits;public long start;public float length; public Vec3 dir;
          public float fallDistance;public CompoundTag data=new CompoundTag();
          public boolean isNoAi(){return noai;}public boolean isSummoning(){return summon;}public boolean isNoGravity(){return gravity;}
          public void setNoGravity(boolean v){gravity=v;}public double distanceToSqr(LivingEntity e){return pos.distanceToSqr(e.pos);}
          public boolean hasLineOfSight(LivingEntity e){return true;}public float getBbHeight(){return 2;}
          public CompoundTag getPersistentData(){return data;}public LindverEntity getNavigation(){return this;}public void stop(){}
          public void setDeltaMovement(Vec3 v){}public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);}
          public void setSpeed(float f){}public void setZza(float f){}public void setXxa(float f){}
          public void setYRot(float f){}public void setYBodyRot(float f){}public void setYHeadRot(float f){}public void setXRot(float f){}
          public Object blockPosition(){return null;}public LindverEntity damageSources(){return this;}
          public net.minecraft.world.damagesource.DamageSource source(Object type,Object caster){return new net.minecraft.world.damagesource.DamageSource();}
          public void beginUltimateLaser(Vec3 d,float h,float l,long s){phase=1;dir=d;length=l;start=s;}
          public void updateUltimateLaser(int p,float l){phase=p;length=l;} public void endUltimateLaser(){phase=0;length=0;}
          public int getUltimateLaserPhase(){return phase;} public long getUltimateLaserStart(){return start;}
          public float getUltimateLaserHeight(){return 1.3f;} public float getUltimateLaserLength(){return length;}
          public org.joml.Vector3f getUltimateLaserDirection(){return new org.joml.Vector3f((float)dir.x,(float)dir.y,(float)dir.z);}
        }
    ''')
    stub('net.minecraft.server.level','ServerLevel','''
        import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.*;
        public class ServerLevel {
          public long now;public boolean isClientSide=false;public double wall=36;public int sounds,particles;public int unloadedX=Integer.MAX_VALUE;
          public java.util.List<LivingEntity> entities=new java.util.ArrayList<>();public long getGameTime(){return now;}
          public LivingEntity getEntity(java.util.UUID id){return entities.stream().filter(e->!e.removed&&e.id.equals(id)).findFirst().orElse(null);}
          public boolean hasChunkAt(net.minecraft.core.BlockPos p){return p.x()!=unloadedX;}
          public HitResult clip(ClipContext c){double distance=c.from.distanceTo(c.to);return wall<distance?new HitResult(HitResult.Type.BLOCK,c.from.lerp(c.to,wall/distance)):new HitResult(HitResult.Type.MISS,c.to);}
          public <T extends LivingEntity> java.util.List<T> getEntitiesOfClass(Class<T> cls,AABB box,java.util.function.Predicate<T> filter){return entities.stream().filter(cls::isInstance).map(cls::cast).filter(filter).toList();}
          public void playSound(Object p,Object at,Object sound,Object source,float v,float pitch){sounds++;}
          public void sendParticles(Object type,double x,double y,double z,int n,double a,double b,double c,double speed){particles++;}
        }
    ''')
    stub('com.bich.shenron.registry','ModDamageTypes','public class ModDamageTypes {public static final Object SHENRON_VOID=new Object();}')
    stub('com.bich.shenron.combat','ShenronStunHandler','public class ShenronStunHandler {public static boolean isStunned(com.bich.shenron.entity.LindverEntity e){return e.stun;}}')
    stub('com.bich.shenron.combat','LindverTacticalAI','''public class LindverTacticalAI {public static boolean isEnemy(net.minecraft.server.level.ServerLevel l,com.bich.shenron.entity.LindverEntity c,net.minecraft.world.entity.LivingEntity t){return t!=null&&t!=c&&t.world==l&&t.isAlive()&&!t.removed&&t.enemy;}}''')
    stub('com.bich.shenron.combat','LindverRageSystem','''public class LindverRageSystem {public static int getRage(com.bich.shenron.entity.LindverEntity e){return e.rage;}public static boolean consumeUltimate(com.bich.shenron.entity.LindverEntity e){if(e.rage!=100)return false;e.rage=0;return true;}}''')
    controller = (JAVA/'com/bich/shenron/combat/LindverCombatController.java').read_text()
    raw = method(controller, 'public static boolean dealUltimateVoidDamage(')
    stub('com.bich.shenron.combat','LindverCombatController','''
        import java.util.UUID;import com.bich.shenron.entity.LindverEntity;import net.minecraft.world.entity.LivingEntity;import net.minecraft.world.damagesource.DamageSource;
        public class LindverCombatController {
          static final ThreadLocal<UUID> ATTACKER_IN_PROGRESS=new ThreadLocal<>();
          public static boolean guarded(LindverEntity e){return e.id.equals(ATTACKER_IN_PROGRESS.get());}
          public static boolean hasActiveAttack(LindverEntity e){return e.mode!=0;}
          public static int getCurrentSkillId(LindverEntity e){return e.mode;}
          public static void cancelUltimate(LindverEntity e){e.mode=0;LindverUltimateLaserSystem.finish(e);}
    '''+raw+'}')
    put('UltimateHarness','''
        import com.bich.shenron.combat.*;import com.bich.shenron.entity.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;
        public class UltimateHarness {
          static int checks;static void check(boolean x,String m){checks++;if(!x)throw new AssertionError(m);}
          static ServerLevel l;static LindverEntity c;static LivingEntity t;
          static void setup(){l=new ServerLevel();c=new LindverEntity();c.world=l;t=new LivingEntity();t.world=l;t.pos=new Vec3(20,0,0);l.entities.add(t);}
          static void cast(){check(LindverUltimateLaserSystem.start(l,c,t),"accepted cast");c.mode=14;}
          static void step(long tick){l.now=tick;LindverUltimateLaserSystem.advance(l,c);}
          public static void main(String[] args){
            setup();c.rage=99;check(!LindverUltimateLaserSystem.start(l,c,t),"reject 99");check(c.rage==99,"rejection keeps rage");c.rage=100;cast();check(c.rage==0&&c.phase==1,"atomic spend/charge");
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
              LindverUltimateLaserSystem.validate(l,c);check(!LindverUltimateLaserSystem.isActive(c)&&c.phase==0,"cancel reason "+reason);check(c.rage==0,"no refund on cancel");
            }
            setup();cast();step(100);t.removed=true;step(110);check(LindverUltimateLaserSystem.isActive(c),"firing remains locked after victim dies/leaves");LindverUltimateLaserSystem.levelUnloaded(l);check(!LindverUltimateLaserSystem.isActive(c),"level unload clears channel");
            setup();cast();Vec3 locked=c.dir;t.pos=new Vec3(20,0,20);step(100);check(t.sets==0&&c.dir==locked,"dodge and no homing");LindverUltimateLaserSystem.finish(c);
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
            check(buffers.out.count==528,"bounded firing geometry: 528 vertices");
            l.now=160;buffers=new net.minecraft.client.renderer.MultiBufferSource();
            com.bich.shenron.client.renderer.LindverUltimateLaserRenderer.render(c,0,stack,buffers);
            check(buffers.out.count==0,"client stops stale visual at expiry");
            LindverUltimateLaserSystem.finish(c);
            System.out.println("PASS: "+checks+" assertions (actual Ultimate system, rules and raw damage method; game doubles).");
          }
        }
    ''')
    files = [str(p) for p in root.rglob('*.java')]
    subprocess.run(['javac', '-d', str(root/'classes'), *files], check=True)
    subprocess.run(['java', '-cp', str(root/'classes'), 'UltimateHarness'], check=True)
# Validate all authored bones and retain previous clips when a baseline is available.
animations = json.loads((ROOT/'src/main/resources/assets/shenronvoid/animations/entity/lindver.animation.json').read_text())['animations']
bones={b['name'] for b in json.loads((ROOT/'src/main/resources/assets/shenronvoid/geo/entity/lindver.geo.json').read_text())['minecraft:geometry'][0]['bones']}
for name in ['animation.lindver.ultimate_charge','animation.lindver.ultimate_fire']:
    assert set(animations[name]['bones']) <= bones, name+' references missing bones'
print('PASS: Ultimate animation JSON and rig bone references.')
