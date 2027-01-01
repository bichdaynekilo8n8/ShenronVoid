package com.bich.shenron.client.renderer;

import com.bich.shenron.reborn.monster.DragonPhase2;
import com.bich.shenron.reborn.monster.DragonPhase3;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.AbyssalTiming;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.WeakHashMap;

import static com.bich.shenron.client.renderer.GuardianAssets.Part.*;
import static com.bich.shenron.client.renderer.GuardianAssets.draw;
import static com.bich.shenron.client.renderer.CombatBursts.Cue.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Animation sockets are captured in the main entity pass. Emission starts on client ticks. */
public final class GuardianAwakeningVfx {
    private static final WeakHashMap<LivingEntity, Surface> SURFACES = new WeakHashMap<>();
    private static final java.util.Map<java.util.UUID, Archive> ARCHIVE = new java.util.HashMap<>();

    private static final class Archive {
        final Vec3[] points = new Vec3[10];
        final long[] ticks = {-1,-1,-1,-1,-1,-1,-1,-1,-1,-1};
        long expires;
    }
    private static final Quaternionf DIRECTION = new Quaternionf();
    private static final Vector3f POINT = new Vector3f();
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static ClientLevel level;

    private static final class Socket {
        final Matrix4f matrix = new Matrix4f();
        final Matrix3f normal = new Matrix3f();
        double x, y, z;
        long tick = -100;
        float partial;
    }

    private static final class Surface {
        final Socket[] bones;
        final CombatBursts.Owner intro;
        final ArrayList<Vec3> sources = new ArrayList<>(12);
        long last = -1, scan = -100, attack = -100, burst = -1;
        boolean acting;

        Surface(LivingEntity boss) {
            bones = new Socket[boss instanceof Warden ? 10 : 6];
            long start = GuardianAppearance.started(boss);
            intro = new CombatBursts.Owner(boss.getId(), start, true);
            for (int i = 0; i < bones.length; i++) bones[i] = new Socket();
        }

        Vec3 point(LivingEntity boss, int slot, float partial) {
            Socket bone = bones[slot];
            if (boss.level().getGameTime() - bone.tick <= 2)
                return boss.getPosition(partial).add(bone.x, bone.y, bone.z);
            return boss.getPosition(partial).add(0, boss instanceof EnderDragon ? 3 : boss.getBbHeight() * .62, 0);
        }
    }

    private GuardianAwakeningVfx() {}

    static void clear() {
        SURFACES.clear();
        ARCHIVE.clear();
        level = null;
        GuardianAtmosphere.reset();
    }

    private static Surface surface(LivingEntity boss) {
        Surface s = SURFACES.get(boss);
        if (s == null || s.intro.started() != GuardianAppearance.started(boss)) {
            s = new Surface(boss);
            SURFACES.put(boss, s);
        }
        return s;
    }

    static void capture(LivingEntity boss, boolean incoming, int slot, PoseStack pose,
                        float x, float y, float z, float partial) {
        if (!CinematicRenderPipeline.mainView()) return;
        var s = surface(boss);
        Socket bone = s.bones[slot];
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double ox = boss.xo + (boss.getX() - boss.xo) * partial;
        double oy = boss.yo + (boss.getY() - boss.yo) * partial;
        double oz = boss.zo + (boss.getZ() - boss.zo) * partial;
        pose.last().pose().transformPosition(x, y, z, POINT);
        double dx = POINT.x + eye.x - ox, dy = POINT.y + eye.y - oy, dz = POINT.z + eye.z - oz;
        if (dx * dx + dy * dy + dz * dz > (boss instanceof EnderDragon ? 576 : 64)) return;
        double mix = incoming && GuardianModels.age(boss,partial) < GuardianAwakening.DURATION && bone.tick == boss.level().getGameTime() && bone.partial == partial
                ? GuardianModels.profile(boss).formed(GuardianModels.age(boss, partial)) : 1;
        bone.x += (dx - bone.x) * mix;
        bone.y += (dy - bone.y) * mix;
        bone.z += (dz - bone.z) * mix;
        bone.tick = boss.level().getGameTime();
        bone.partial = partial;
        bone.matrix.set(pose.last().pose()).translate(x, y, z);
        bone.normal.set(pose.last().normal());
        var history=ARCHIVE.computeIfAbsent(boss.getUUID(),id -> new Archive());
        if (incoming || history.ticks[slot] != bone.tick) {
            history.points[slot]=new Vec3(ox+bone.x,oy+bone.y,oz+bone.z);
            history.ticks[slot]=bone.tick;
        }
        history.expires=bone.tick+240;
    }

    public static boolean detail(LivingEntity boss) {
        return !GuardianCombatVfx.low() && Minecraft.getInstance().gameRenderer.getMainCamera()
                .getPosition().distanceToSqr(boss.position()) < (boss instanceof EnderDragon ? 72 * 72 : 40 * 40);
    }

    public static void action(EnderDragon dragon, boolean active) {
        Surface s = surface(dragon);
        if (active && !s.acting) s.attack = dragon.level().getGameTime();
        s.acting = active;
    }

    private static double pulse(double age) {
        if (age < 0 || age >= 16) return 0;
        return 1 - smooth(age, 0, 6) + .54 * smooth(age, 5, 8) * (1 - smooth(age, 8, 16));
    }

    private static double reaction(LivingEntity boss, double age) {
        var p = GuardianModels.profile(boss);
        if (age < GuardianAwakening.DURATION) {
            if (p == GuardianAwakening.SCULK) {
                for (int i = 0; i < 16; i++)
                    if (GuardianAwakening.heartbeat((long)age - i)) return pulse(i + age % 1);
            }
            return smooth(age, p.compression - 10, p.burst) * (1 - smooth(age, p.burst, p.burst + 24));
        }
        var cast = GuardianAppearance.combat(boss);
        double now = GuardianAppearance.started(boss) + age;
        double elapsed = now - cast.tick();
        if (boss instanceof EnderDragon dragon) {
            if (DragonPhase2.inTransition(dragon) || DragonPhase3.inTransition(dragon)) return 1;
            var s = SURFACES.get(boss);
            return s == null ? 0 : Math.max(s.acting ? .62 : 0, pulse(now - s.attack));
        }
        double boost = 0;
        if (boss instanceof Warden)
            boost = Math.max(pulse(now - GuardianAppearance.beat(boss)), pulse(now - GuardianAppearance.sense(boss)));
        if (cast.attack() != GuardianAttack.IDLE && elapsed >= 0) {
            var schedule = boss instanceof Warden ? AbyssalTiming.timeline(cast.abyssalState(), cast.phase()) : null;
            var timing = boss instanceof WitherBoss ? cast.witherCast() : null;
            int duration = timing != null ? timing.duration() : schedule == null ? cast.attack().total() : schedule.duration();
            if (elapsed >= duration) return boost;
            int release = timing != null ? timing.windup() : schedule == null ? cast.attack().windup : schedule.release();
            int activeEnd = schedule == null ? release + cast.attack().execution : schedule.activeEnd();
            boost = Math.max(boost, .68 * smooth(elapsed, -1, Math.max(1, release))
                    * (1 - smooth(elapsed, activeEnd, duration + 1)));
            boost = Math.max(boost, pulse(elapsed - release));
        }
        return boost;
    }

    public static double emission(LivingEntity boss, float partial) {
        double age = GuardianModels.age(boss, partial);
        if (age < 0) return 0;
        int phase = boss instanceof EnderDragon d ? DragonPhase3.phase(d) : Math.max(1, GuardianAppearance.combat(boss).phase());
        boolean calm = CovenantClientConfig.REALITY_REDUCED_FLASH.get();
        double pulse = calm ? .025 : .105;
        double strength = .53 + .09 * (phase - 1) + pulse * Math.sin(age * (boss instanceof WitherBoss ? .24 : .142))
                + (calm ? .14 : .45) * reaction(boss, age);
        double fade = 1 - smooth(boss.deathTime, 0, boss instanceof WitherBoss ? 200 : 100);
        return Math.clamp(strength * fade * CovenantClientConfig.GUARDIAN_AURA.get() * CinematicMaterials.emission(), 0, 1);
    }

    public static void aura(LivingEntity boss, PoseStack pose, MultiBufferSource buffers, float partial) {
        Surface s = SURFACES.get(boss);
        if (s == null || boss.isDeadOrDying() || boss.isInvisible() || !CinematicRenderPipeline.mainView()) return;
        double age = GuardianModels.age(boss, partial);
        if (age >= GuardianAwakening.DURATION) return;
        var profile = GuardianModels.profile(boss);
        double power = emission(boss, partial) * smooth(age, profile.firstForm(), profile.compression);
        double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(boss.position());
        power *= smooth(distance, .95, 3) * (1 - smooth(distance, 60, 93));
        if (power <= .012) return;
        boolean high = detail(boss);
        double response = reaction(boss, age);
        double size = 1 + response * .25;
        long tick = boss.level().getGameTime();
        for (int i = 0; i < Math.min(6,s.bones.length); i++) {
            Socket socket = s.bones[i];
            if (socket.tick != tick || socket.partial != partial || !high && i != 0 && i != 5) continue;
            pose.pushPose();
            try {
                pose.last().pose().set(socket.matrix);
                pose.last().normal().set(socket.normal);
                double time = age + 11 * i;
                switch (profile) {
                    case VOID -> {
                        if (i < 2 || i == 4) draw(CROWN, pose, buffers, time, (i == 0 ? 1.8 : .79) * size, power);
                        if (i == 2 || i == 3 || i == 5) {
                            double takeoff = smooth(age, 127, 144) * (1 - smooth(age, 150, 175));
                            double speed = Math.min(1, boss.getDeltaMovement().length());
                            pose.scale(1, 1, (float)(1.15 + takeoff * 1.75 + .75 * speed));
                            draw(STREAM, pose, buffers, time, size * (i == 5 ? 1.4 : 1), power * .84);
                        }
                    }
                    case SOUL -> {
                        if (i == 0) draw(FURNACE, pose, buffers, age, size * .87, power);
                        if (i > 0 && i < 4) {
                            double open = smooth(age, i == 2 ? 67 : i == 1 ? 75 : 83, 94);
                            draw(WRAITH, pose, buffers, time, size * .95, power * open);
                        }
                    }
                    case SCULK -> {
                        if (i == 0) {
                            draw(CHOIR, pose, buffers, time, size, power);
                            if (response > .1 && high) {
                                pose.mulPose(DIRECTION.rotationX((float)Math.PI * .5F));
                                draw(ECHO, pose, buffers, (1 - response) * 15 + 4, 1.35, power * response * .59);
                            }
                        }
                        if (i == 2 || i == 3) draw(SENSORS, pose, buffers, time, .8 * size, power);
                    }
                }
            } finally { pose.popPose(); }
        }
    }

    static LivingEntity actor(ClientLevel current, FracturePacket.Effect fx) {
        if (fx.kind() != FracturePacket.Kind.AWAKENING || current == null || fx.energy() == null
                || !fx.energy().accepts(current.dimension())) return null;
        return current.getEntity(fx.actorId()) instanceof LivingEntity boss && boss.isAlive()
                && !boss.isInvisible() && GuardianAppearance.started(boss) == fx.started()
                && GuardianModels.profile(boss) == GuardianAwakening.forEnergy(fx.energy()) ? boss : null;
    }

    static double age(ClientLevel current, FracturePacket.ActiveEffect active, double partial) {
        if (active.effect().kind() != FracturePacket.Kind.AWAKENING) return active.age(current.getGameTime(), partial);
        var boss = actor(current, active.effect());
        return boss == null ? GuardianAwakening.DURATION : GuardianModels.age(boss, (float)partial);
    }

    static void tick(Minecraft mc) {
        if (level != mc.level) { clear(); level = mc.level; }
        if (level == null || mc.player == null || mc.isPaused()) return;
        long tick = level.getGameTime();
        GuardianAtmosphere.tick(mc);
        if(tick%20==0) ARCHIVE.values().removeIf(value -> tick>value.expires);
        for (var active : FracturePacket.clientEffects(level)) {
            var fx = active.effect();
            var boss = actor(level, fx);
            if (boss == null || tick >= GuardianAppearance.awakeningEnd(boss)) continue;
            var s = surface(boss);
            if (boss instanceof EnderDragon && tick - s.scan >= 20 && tick - fx.started() < 109) {
                s.scan = tick;
                pillars(boss, s);
            }
        }
        var it = SURFACES.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var boss = entry.getKey();
            var s = entry.getValue();
            if (boss == null || boss.level() != level || !boss.isAlive() || boss.isRemoved()
                    || GuardianAppearance.started(boss) != s.intro.started()) {
                it.remove();
                continue;
            }
            long age = tick - s.intro.started();
            if (age >= GuardianAwakening.DURATION && !s.sources.isEmpty()) s.sources.clear();
            if (age < 0 || boss.isInvisible() || tick == s.last || tick - s.bones[0].tick > 3 && age >= GuardianAwakening.DURATION)
                continue;
            double distance = mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(boss.position());
            if (distance > 79 * 79 || !level.hasChunkAt(boss.blockPosition())) continue;
            if (age < GuardianAwakening.DURATION) {
                if (CovenantClientConfig.REALITY_EFFECTS.get() && CinematicMaterials.atmosphere() > 0)
                    opening(boss, s, age, tick);
            }
            s.last = tick;
        }
    }

    static void photon(ClientLevel level) {
        var mc = Minecraft.getInstance();
        var observer = mc.gameRenderer.getMainCamera().getPosition();
        long tick = level.getGameTime();
        for (var entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity boss) || !boss.isAlive() || boss.isInvisible()
                    || !(boss instanceof Warden || boss instanceof WitherBoss || boss instanceof EnderDragon)
                    || boss.distanceToSqr(observer) > 84 * 84) continue;
            long cast = GuardianAppearance.started(boss);
            if (cast < 0) continue;
            long age = tick - cast;
            var phase = GuardianModels.profile(boss);
            var energy = switch (phase) {
                case SCULK -> com.bich.shenron.world.fracture.RelicEnergy.ABYSSAL;
                case SOUL -> com.bich.shenron.world.fracture.RelicEnergy.DESTRUCTION;
                case VOID -> com.bich.shenron.world.fracture.RelicEnergy.ETERNITY;
            };
            var owner = boss.getUUID();
            String preset = FracturePresentationVfx.style(energy);
            Vec3 core = socketPoint(boss, energy, 0, 0);
            if (age >= GuardianAwakening.DURATION) continue;
            if (!CovenantClientConfig.REALITY_EFFECTS.get() || age < 0) continue;
            double infusion = smooth(age, phase.infusion, phase.transform + 9);
            double pressure = smooth(age, phase.compression, phase.burst);
            double power = infusion * (1 - smooth(age, phase.burst, phase.reveal() + 5));
            if (phase == GuardianAwakening.SCULK)
                power *= .81 + .19 * Math.pow(Math.max(0, Math.sin(age * .18)), 3);
            var stage = phase.stage(age);
            if (stage == GuardianAwakening.Stage.ENERGY_INFUSION
                    || stage == GuardianAwakening.Stage.BODY_TRANSFORMATION
                    || stage == GuardianAwakening.Stage.ENERGY_COMPRESSION) {
                double radius = boss instanceof EnderDragon ? 1.9 : .82;
                FracturePresentationVfx.point(level, preset + "_core", owner, cast, 0, core,
                        radius * (.68 + .68 * infusion - .78 * pressure), .94 * power);
                int count = phase == GuardianAwakening.SOUL ? 3 : 2;
                for (int i = 0; i < count; i++) {
                    int socket = phase == GuardianAwakening.VOID ? i + 2 : i + 1;
                    Vec3 point = socketPoint(boss, energy, socket, 0);
                    if (phase == GuardianAwakening.VOID) {
                        var surface = SURFACES.get(boss);
                        if (surface != null && !surface.sources.isEmpty() && i < surface.sources.size())
                            point = surface.sources.get(i);
                    }
                    if (phase == GuardianAwakening.SCULK && age < phase.compression)
                        point = point.lerp(boss.position(), .42);
                    FracturePresentationVfx.stream(level, preset + "_beam", owner, cast, i + 1,
                            point, core, .15 + .17 * pressure, power * .82);
                }
            }
            if (age >= phase.burst && age <= phase.burst + 2)
                FracturePresentationVfx.once(level, preset + "_burst", owner, cast, 8, cast + phase.burst,
                        core, boss instanceof EnderDragon ? 3.1 : 1.58, 1.1);
            if (stage == GuardianAwakening.Stage.AWAKENED_REVEAL)
                FracturePresentationVfx.point(level, preset + "_core", owner, cast, 0, core,
                        boss instanceof EnderDragon ? 1.18 : .57, .72 * smooth(age, phase.reveal(), phase.reveal() + 14));
        }
    }

    private static void pillars(LivingEntity dragon, Surface s) {
        s.sources.clear();
        for (var crystal : level.getEntitiesOfClass(EndCrystal.class, dragon.getBoundingBox().inflate(92))) {
            if (crystal.isAlive() && level.hasChunkAt(crystal.blockPosition()))
                s.sources.add(crystal.position().add(0, 1, 0));
            if (s.sources.size() >= 12) return;
        }
        // The End's ten island towers have fixed centres and seed-dependent heights.
        var cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 10 && s.sources.size() < 12; i++) {
            double angle = 2 * (-Math.PI + Math.PI / 10 * i);
            int x = (int)Math.floor(42 * Math.cos(angle)), z = (int)Math.floor(42 * Math.sin(angle));
            if (!level.hasChunkAt(cursor.set(x, 80, z))) continue;
            for (int y = 111; y >= 75; y--) {
                if (!level.getBlockState(cursor.set(x, y, z)).is(Blocks.BEDROCK)) continue;
                Vec3 pos = new Vec3(x + .5, y + 1.5, z + .5);
                if (pos.distanceToSqr(dragon.position()) < 96 * 96 && s.sources.stream().noneMatch(p -> p.distanceToSqr(pos) < 6))
                    s.sources.add(pos);
                break;
            }
        }
    }

    private static void opening(LivingEntity boss, Surface s, long age, long tick) {
        var p = GuardianModels.profile(boss);
        boolean sparse = !detail(boss);
        long since = age - p.burst;
        boolean strike = since >= 0 && since < 4 && s.burst < 0
                && (since == 0 || s.last >= 0 && s.last - s.intro.started() < p.burst);
        if (!strike && since != 4 && age % (sparse ? 8 : age >= p.compression ? 3 : 5) != 0) return;
        Vec3 core = s.point(boss, 0, 1);
        if (strike) {
            s.burst = tick;
            CombatBursts.play(switch (p) {
                case VOID -> VOID_BREAK;
                case SOUL -> DEATH_RUPTURE;
                case SCULK -> SCULK_RESONANCE;
            }, s.intro, p.burst, core, boss.getLookAngle());
            CombatBursts.play(switch (p) {
                case VOID -> VOID_CRYSTAL;
                case SOUL -> DEATH_SOUL;
                case SCULK -> SCULK_BLOOM;
            }, s.intro, p.burst, core, UP);
            return;
        }
        if (since > 0) {
            if (p == GuardianAwakening.SCULK && since == 4)
                CombatBursts.play(SCULK_ECHO, s.intro, p.burst, core, boss.getLookAngle());
            if (p == GuardianAwakening.VOID && age >= 133)
                CombatBursts.play(VOID_WAKE, s.intro, tick, s.point(boss, 2 + (int)(age / 5 % 2), 1), boss.getLookAngle().scale(-1));
            if (p == GuardianAwakening.SOUL && since < 31)
                CombatBursts.play(DEATH_FALLOUT, s.intro, tick, core, UP);
            return;
        }
        int side = (int)(age / 5 % 2);
        switch (p) {
            case VOID -> {
                CombatBursts.play(VOID_DUST, s.intro, tick, core, UP);
                if (age >= p.infusion) {
                    Vec3 at = s.sources.isEmpty() ? s.point(boss, 2 + side, 1)
                            : s.sources.get((int)(age / 5 % s.sources.size()));
                    at = at.lerp(core, smooth(age, p.infusion, p.compression + 12));
                    CombatBursts.play(VOID_INTAKE, s.intro, tick, at, core.subtract(at));
                }
            }
            case SOUL -> {
                Vec3 at = s.point(boss, 1 + (int)(age / 5 % 3), 1);
                CombatBursts.play(age < p.infusion ? DEATH_FALLOUT : DEATH_PALL, s.intro, tick, at, UP);
                if (!sparse) CombatBursts.play(age > p.compression ? DEATH_COAL : DEATH_SOUL, s.intro, tick, core, at.subtract(core));
            }
            case SCULK -> {
                Vec3 at = s.point(boss, age < p.transform ? 4 + side : 2 + side, 1);
                CombatBursts.play(SCULK_FOG, s.intro, tick, boss.position(), UP);
                if (age > p.infusion) CombatBursts.play(SCULK_SOUL, s.intro, tick, at,
                        age < p.compression ? core.subtract(at) : at.subtract(core));
            }
        }
    }

    static Vec3 abyssalPoint(Warden boss, int slot, float partial) {
        var surface = SURFACES.get(boss);
        if (surface != null && boss.level().getGameTime()-surface.bones[slot].tick <= 2)
            return surface.point(boss,slot,partial);
        var feet = boss.getPosition(partial);
        return switch (slot) {
            case 0 -> AbyssalTiming.chest(feet);
            case 1, 8 -> boss.getEyePosition(partial);
            case 9 -> feet;
            default -> null;
        };
    }

    public static Vec3 wardenHeart(Warden boss, float partial) {
        return abyssalPoint(boss, com.bich.shenron.world.fracture.AbyssalCues.Anchor.HEART.ordinal(), partial);
    }

    static void heartFog(net.neoforged.neoforge.client.event.ViewportEvent.ComputeFogColor event) {
        if (CovenantClientConfig.REALITY_REDUCED_FLASH.get()) return;
        var camera = event.getCamera().getPosition();
        for (var actor : SURFACES.keySet()) {
            if (!(actor instanceof Warden) || actor.isRemoved() || !actor.isAlive() || actor.level() != level) continue;
            var cast = GuardianAppearance.combat(actor);
            if (cast.attack() != GuardianAttack.HEART_OF_THE_ABYSS) continue;
            double age = level.getGameTime() + event.getPartialTick() - cast.tick();
            float dim = (float)(.24*smooth(age,0,30)*(1-smooth(age,100,140))
                    *(1-smooth(camera.distanceTo(actor.position()),8,31)));
            event.setRed(event.getRed() * (1-dim));
            event.setGreen(event.getGreen() * (1-dim*.72F));
            event.setBlue(event.getBlue() * (1-dim*.55F));
            break;
        }
    }

    static Vec3 archived(java.util.UUID id,int slot,long time,Vec3 fallback) {
        var archive=ARCHIVE.get(id);
        if(archive==null || time-archive.ticks[slot]>18) return null;
        var point=archive.points[slot];
        return point!=null && point.distanceToSqr(fallback)<18*18 ? point : null;
    }

    static Vec3 socketPoint(LivingEntity boss, com.bich.shenron.world.fracture.RelicEnergy energy, int slot, float partial) {
        var cached=SURFACES.get(boss);
        if(cached!=null && slot>=0 && slot<cached.bones.length) {
            var bone=cached.bones[slot];
            if(boss.level().getGameTime()-bone.tick<=5) return boss.getPosition(partial).add(bone.x,bone.y,bone.z);
        }
        Vec3 base=boss.getPosition(partial);
        double yaw=Math.toRadians(net.minecraft.util.Mth.rotLerp(partial,boss.yBodyRotO,boss.yBodyRot));
        Vec3 side=new Vec3(Math.cos(yaw),0,Math.sin(yaw)).scale(boss.getScale());
        if(energy==com.bich.shenron.world.fracture.RelicEnergy.DESTRUCTION) {
            if(slot==0) return base.add(0,boss.getBbHeight()*.62,0);
            if(slot==1) return base.add(0,3.01*boss.getScale(),0);
            return base.add(0,2.65*boss.getScale(),0).add(side.scale(slot==2?1.19:-1.19));
        }
        var facing=boss.getLookAngle().multiply(1,0,1).normalize();
        if(energy==com.bich.shenron.world.fracture.RelicEnergy.ETERNITY) {
            var core=base.add(0,2.72,0).add(facing.scale(.92));
            return switch(slot) {
                case 2 -> core.add(side.scale(5.3)).add(0,1,0);
                case 3 -> core.subtract(side.scale(5.3)).add(0,1,0);
                case 4 -> core.add(facing.scale(3.7));
                case 5 -> core.subtract(facing.scale(5.1));
                default -> core;
            };
        }
        return base.add(0,boss.getBbHeight()*(slot==0?.63:.57),0)
                .add(facing.scale(.38)).add(side.scale(slot==0?0:(slot-2)*.42));
    }
}
