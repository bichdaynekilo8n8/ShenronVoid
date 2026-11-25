package com.bich.shenron.combat;

import com.bich.shenron.world.altar.ArenaResonance;
import com.bich.shenron.world.altar.ArenaResonanceProfile;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

/** Ten world-clock strikes; each warning and impact share an immutable position. */
@net.neoforged.fml.common.EventBusSubscriber(modid="shenronvoid")
public final class ShenronPhase5Thunderstorm {
    public static final int CAST_TICKS = 68;
    private static final int FIRST_STRIKE_TICK = 8;
    private static final int STRIKE_INTERVAL = 6;
    private static final int STRIKE_COUNT = 10;
    private static final DustParticleOptions CHARGE_DUST =
            new DustParticleOptions(new Vector3f(0.53F, 0.37F, 1.0F), 1.35F);
    private static final DustParticleOptions BOLT_DUST =
            new DustParticleOptions(new Vector3f(0.67F, 0.87F, 1.0F), 1.15F);

    private ShenronPhase5Thunderstorm() { }
    private record Bolt(long due,net.minecraft.world.phys.Vec3 point) { }
    private static final class Storm {
        final long born;final java.util.UUID victim;
        final Bolt[] bolts=new Bolt[STRIKE_COUNT];final boolean[] fired=new boolean[STRIKE_COUNT];
        Storm(long born,java.util.UUID victim){this.born=born;this.victim=victim;}
    }
    private static final java.util.Map<ShenronBossEntity,Storm> STORMS=new java.util.WeakHashMap<>();
    public static void clear(ShenronBossEntity caster){STORMS.remove(caster);}
    public static boolean active(ShenronBossEntity caster){return STORMS.containsKey(caster);}
    @net.neoforged.bus.api.SubscribeEvent
    public static void leave(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event){
        if(event.getEntity() instanceof ShenronBossEntity caster)clear(caster);
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void unload(net.neoforged.neoforge.event.level.LevelEvent.Unload event){
        STORMS.keySet().removeIf(caster->caster.level()==event.getLevel());
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void worldTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level))return;
        for(var entry:java.util.List.copyOf(STORMS.entrySet())){
            var caster=entry.getKey();if(caster.level()!=level)continue;
            Storm storm=entry.getValue();long now=level.getGameTime();
            if(!caster.isAlive()||caster.isRemoved()||caster.isCombatSuppressed()||now-storm.born>=CAST_TICKS){clear(caster);continue;}
            if(!(level.getEntity(storm.victim) instanceof LivingEntity target)||!caster.isValidCombatTarget(target)){clear(caster);continue;}
            for(int i=0;i<STRIKE_COUNT;i++){
                long due=storm.born+FIRST_STRIKE_TICK+i*STRIKE_INTERVAL;
                if(storm.bolts[i]==null&&now>=due-ShenronPhase5Rules.THUNDER_WARNING){
                    storm.bolts[i]=new Bolt(due,target.position());
                    var p=storm.bolts[i].point;
                    for(int n=0;n<12;n++){double a=n*Math.PI/6;level.sendParticles(CHARGE_DUST,p.x+Math.cos(a),p.y+.12,p.z+Math.sin(a),1,0,0,0,0);}
                }
                if(!storm.fired[i]&&storm.bolts[i]!=null&&now>=due){
                    storm.fired[i]=true;var p=storm.bolts[i].point;
                    com.bich.shenron.entity.ai.ShenronPhase2CombatGoal.nativeReleased(caster,"THUNDERSTORM");
                    ArenaResonance.impact(caster, ArenaResonanceProfile.THUNDERSTORM, p);
                    renderBolt(level,p.x,p.y+target.getBbHeight()*.5,p.z);
                    level.playSound(null,p.x,p.y,p.z,SoundEvents.LIGHTNING_BOLT_IMPACT,SoundSource.HOSTILE,.72F,1.4F);
                    if(target.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(p.x-.65,p.y-.5,p.z-.65,p.x+.65,p.y+3,p.z+.65)))
                        ShenronCombatDamage.hitThunderstorm(caster,target);
                }
            }
        }
    }

    /** Elapsed time belongs to the active Goal, so no extra ticking entity is needed. */
    public static void tick(ServerLevel level, ShenronBossEntity caster,
                            LivingEntity lockedTarget, int elapsed) {
        if (!caster.canUsePhase5Offense() || !caster.isAlive()) return;
        if(elapsed==0&&lockedTarget!=null)STORMS.put(caster,new Storm(level.getGameTime(),lockedTarget.getUUID()));

        if (elapsed < FIRST_STRIKE_TICK && (elapsed & 1) == 0) {
            level.sendParticles(CHARGE_DUST,
                    caster.getX(), caster.getEyeY() - 0.2D, caster.getZ(),
                    16, 0.9D, 0.75D, 0.9D, 0.025D);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    caster.getX(), caster.getEyeY(), caster.getZ(),
                    8, 0.65D, 0.55D, 0.65D, 0.018D);
        }

    }

    private static void renderBolt(ServerLevel level, double x, double y, double z) {
        // Jagged sky-to-target electric column, visually synchronized to damage.
        // No LightningBolt entity: visual-only bolts can still interact with rods.
        double driftX = 0.0D;
        double driftZ = 0.0D;
        for (int i = 0; i <= 18; i++) {
            double progress = i / 18.0D;
            double h = y + (1.0D - progress) * 13.0D;
            if (i > 0 && i < 18) {
                driftX = (level.random.nextDouble() - 0.5D) * 0.90D;
                driftZ = (level.random.nextDouble() - 0.5D) * 0.90D;
            } else {
                driftX = 0.0D;
                driftZ = 0.0D;
            }
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    x + driftX, h, z + driftZ, 3,
                    0.11D, 0.22D, 0.11D, 0.012D);
            if ((i & 1) == 0) {
                level.sendParticles(BOLT_DUST, x + driftX, h, z + driftZ,
                        2, 0.09D, 0.17D, 0.09D, 0.008D);
            }
        }
        level.sendParticles(ParticleTypes.FLASH, x, y, z,
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                15, 0.48D, 0.60D, 0.48D, 0.075D);
    }
}
