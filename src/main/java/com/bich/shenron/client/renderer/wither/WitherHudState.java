package com.bich.shenron.client.renderer.wither;

import com.bich.shenron.mixin.FractureWitherAccess;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.bich.shenron.world.fracture.GuardianAwakening;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import static com.bich.shenron.world.fracture.GuardianAttack.*;

/** Visual history belongs to one boss-bar UUID. All action times are server timestamps. */
final class WitherHudState {
    private static final int NONE = -100000;
    private final double[] shotAt = {NONE, NONE, NONE};
    final boolean[] dangerous = new boolean[3];
    final float[] recoil = new float[3], pitch = new float[3], yaw = new float[3];
    final int[] targets = new int[3];
    private long previousHeads = -1, heads = -1, lastShots = -1;
    private double headUpdate, last, start, hit = NONE;
    private boolean initialized;
    private int lastPhase;
    private double phaseTick = -100;
    private int hp10 = -1, max10 = -1, percent = -1;
    private float hp, ratio;
    private String activity, mode;
    Component numbers, label, title;
    float constant, entry, opacity, death, cracks, spawn, flash, power, armour, elapsed;
    float fill, trail, damage, lean, forward, charge, barrage, open, surge, laser, beam, laserPitch, range, phaseLight;
    boolean spawning, blue, powered, stunned, dying, aiming, reduced;
    final float[] seed = new float[48];

    WitherHudState(int rng) {
        for (int i = 0; i < seed.length; i++) {
            rng = rng * 1664525 + 1013904223;
            seed[i] = (rng >>> 8) * 0x1.0p-24f;
        }
    }

    static float deathFrame(boolean awakened, int ticks, float partial) {
        return clamp((ticks+partial)/(awakened ? 200f : 20f))*200;
    }

    static GuardianAttack current(GuardianAppearance.Combat cast, double age) {
        return age >= 0 && age < cast.witherCast().duration() ? cast.attack() : IDLE;
    }

    static float recoil(double age, boolean dangerous) {
        return age < 0 ? 0 : 1 - smooth((float)age / (dangerous ? 9 : 6));
    }

    void sample(WitherBoss boss, float pt, int phase, boolean forming) {
        double now = boss.level().getGameTime() + (double)pt;
        if (!initialized) start = last = now;
        now = Math.max(last, now);
        if (phase > 0 && lastPhase > 0 && phase != lastPhase) phaseTick = now;
        lastPhase = phase;
        phaseLight = com.bich.shenron.hud.client.BossHudStyle.phaseGlow(now - phaseTick);
        float dt = (float)(now - last);
        entry = smooth((float)(now-start)/7);
        reduced = CovenantClientConfig.REALITY_REDUCED_FLASH.get();
        long origin = GuardianAppearance.started(boss);
        boolean awakened = origin >= 0;
        var cast = GuardianAppearance.combat(boss);
        constant = (float)Math.max(0, awakened ? now-origin : boss.tickCount+pt-1);
        dying = boss.isDeadOrDying();
        death = dying ? deathFrame(awakened,boss.deathTime,pt) : 0;
        cracks = smooth((death - 90) / 106);
        opacity = smooth(entry * 2) * (1 - smooth((death - 168) / 31));
        int inv = boss.getInvulnerableTicks();
        spawning = !dying && (awakened ? forming || constant < GuardianAwakening.DURATION : inv > 0);
        spawn = !spawning ? 1 : awakened ? clamp(constant/GuardianAwakening.DURATION) : clamp(1-(inv-pt)/220);
        blue = spawning && (reduced || spawn < .64f || (int)(constant/5)%2 == 0);
        flash = spawning && !reduced ? smooth((spawn-.86f)/.14f) : 0;
        powered = !spawning && boss.isPowered();
        power = ease(power,powered ? 1 : 0,dt,4);
        double age = now - cast.tick();
        GuardianAttack action = awakened && !dying && !spawning ? current(cast, age) : IDLE;
        // HUD rig and labels sample authored clip time, identically to the world rig.
        var timing = cast.witherCast();
        elapsed = timing.animation(age);
        stunned = action == STAGGER;
        armour = ease(armour,stunned ? 0 : 1,dt,.7f);
        lean = Mth.clamp(Mth.wrapDegrees(boss.yBodyRot-boss.yBodyRotO),-18,18);
        forward = boss.walkAnimation.speed(pt)*40;
        charge = action == CHARGE ? elapsed : -1;
        barrage = action == BARRAGE ? elapsed : -1;
        aiming = action == LASER;
        range = Math.max(1,cast.range());
        sampleHeads(boss,cast,now,pt,dt);
        float shot = 0;
        long bits = GuardianAppearance.witherShots(boss);
        for (int i=0;i<3;i++) {
            if (bits >= 0 && bits != lastShots && (bits & (1L<<i)) != 0) {
                shotAt[i] = bits >> 6;
                dangerous[i] = (bits & (8L<<i)) != 0;
            }
            recoil[i] = dying || spawning || stunned ? 0 : recoil(now-shotAt[i],dangerous[i]);
            shot = Math.max(shot,recoil[i]);
        }
        lastShots = bits;
        boolean firing = timing.firing(age);
        float summon = action == POSSESSION ? smooth(elapsed / (.6f * POSSESSION.windup))
                * (1 - smooth((float)(now - cast.impact()) / POSSESSION.recovery)) : 0;
        open = ease(open, (action == BARRAGE || action == CHARGE) && age < timing.activeEnd() ? 1 : summon, dt, 3);
        surge = Math.max(Math.max(shot, summon), Math.max(laser, action == BARRAGE && firing ? .84f + .16f * sin(constant * .65f) :
                barrage >= 0 ? smooth(barrage / BARRAGE.windup) * (1 - smooth((float)(age - timing.activeEnd()) / BARRAGE.recovery)) :
                charge >= 0 ? smooth(charge / CHARGE.windup) : 0));
        if (reduced) surge *= .35f;
        float health = dying ? 0 : Math.max(0, boss.getHealth()), maximum = Math.max(.001f, boss.getMaxHealth());
        float value = spawning ? spawn : clamp(health / maximum);
        if (!initialized || spawning) fill = trail = value;
        else if (health < hp && value < ratio) { hit = now; trail = Math.max(trail, fill); }
        damage = 1 - smooth((float)(now - hit) / 7);
        fill = ease(fill, value, dt, 1.45f);
        float pending = (float)Math.max(0, now - Math.max(last, hit + 5));
        trail = value >= trail ? fill : Math.max(fill, ease(trail, value, pending, 5));
        hp = health;
        ratio = value;
        labels(health, maximum, action, phase, firing, awakened, GuardianAppearance.legion(boss));
        initialized = true;
        last = now;
    }

    private void sampleHeads(WitherBoss boss, GuardianAppearance.Combat cast, double now, float pt, float dt) {
        float body = Mth.rotLerp(pt,boss.yBodyRotO,boss.yBodyRot);
        long packet = GuardianAppearance.heads(boss);
        if (packet != heads) {
            previousHeads = heads < 0 ? packet : heads;
            heads = packet;
            headUpdate = now;
        }
        float blend = clamp((float)(now-headUpdate)/3);
        for (int i=0;i<3;i++) {
            targets[i] = boss.getAlternativeTarget(i);
            if (heads >= 0 && (i != 0 || charge < 0)) {
                float t = GuardianAppearance.Heads.firing(heads,i) ? 1 : blend;
                yaw[i] = Mth.wrapDegrees(Mth.rotLerp(t,GuardianAppearance.Heads.headYaw(previousHeads,i),
                        GuardianAppearance.Heads.headYaw(heads,i))-body);
                pitch[i] = Mth.lerp(t,GuardianAppearance.Heads.headPitch(previousHeads,i),
                        GuardianAppearance.Heads.headPitch(heads,i));
            } else if (i == 0) {
                yaw[i] = Mth.wrapDegrees(Mth.rotLerp(pt,boss.yHeadRotO,boss.yHeadRot)-body);
                pitch[i] = boss.getViewXRot(pt);
            } else {
                var access = (FractureWitherAccess)boss;
                yaw[i] = Mth.wrapDegrees(Mth.rotLerp(pt,access.shenron$oldHeadYaw()[i-1],boss.getHeadYRot(i-1))-body);
                pitch[i] = Mth.lerp(pt,access.shenron$oldHeadPitch()[i-1],boss.getHeadXRot(i-1));
            }
        }
        if (aiming) {
            var ray = cast.to().subtract(cast.from());
            if (ray.lengthSqr() > .01) {
                yaw[0] = Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-ray.x,ray.z))-body);
                pitch[0] = (float)Math.toDegrees(Math.atan2(-ray.y,ray.horizontalDistance()));
            }
            laserPitch = pitch[0];
            beam = cast.witherCast().firing(now - cast.tick()) ? ease(beam,(float)ray.length(),dt,1) : 0;
        } else beam = 0;
        laser = ease(laser,aiming ? .18f+.82f*smooth(elapsed/LASER.windup) : 0,dt,2);
    }

    private String legionLabel = "";

    private void labels(float health, float maximum, GuardianAttack action, int phase, boolean firing, boolean awakened,
                        GuardianAppearance.Legion legion) {
        int h = Math.round(health * 10), m = Math.round(maximum * 10);
        if (hp10 != h || max10 != m) {
            hp10 = h;
            max10 = m;
            numbers = Component.literal(number(h) + " / " + number(m));
        }
        String status = dying ? "death" : spawning ? (awakened ? "awakening" : "spawning") : phase == 3 ? "phase3"
                : phase == 2 ? "phase2" : phase == 1 ? "phase1" : powered ? "powered" : "normal";
        String move = switch (action) {
            case STAGGER -> "stunned";
            case LASER -> firing ? "laser" : "focus";
            case BARRAGE -> firing ? "barrage" : barrage < BARRAGE.windup ? "ascend" : "descend";
            case CHARGE -> firing ? "charge" : charge < CHARGE.windup ? "windup" : "recover";
            case SKULLS -> "skulls";
            case LIGHTNING -> "lightning";
            case POSSESSION -> phase >= 2 ? "summon" : "possession";
            case TRIPLE_DEATH_RAY, SOUL_IMPLOSION, SKULL_CONSTELLATION, PHANTOM_RUSH, DEATH_ZONE,
                    SOUL_REAPER, NECROTIC_COMMAND, APOCALYPSE -> action.name().toLowerCase(java.util.Locale.ROOT);
            case PHASE -> "shift";
            default -> powered && phase > 0 && !dying && !spawning ? "powered" : "";
        };
        int pct = spawning ? (int)(spawn*100) : -1;
        String squad = legion.limit() == 0 || dying || spawning ? "" : legion.alive() + "/" + legion.limit()
                + (legion.planned() == 0 ? "" : " · +" + legion.summoned() + "/" + legion.planned());
        if (!status.equals(mode) || !move.equals(activity) || percent != pct || !squad.equals(legionLabel)) {
            mode = status;
            activity = move;
            percent = pct;
            legionLabel = squad;
            MutableComponent line = Component.translatable("hud.shenronvoid.wither." + status);
            if (spawning) line.append("  " + pct + "%");
            else if (!move.isEmpty()) line.append(" / ").append(Component.translatable("hud.shenronvoid.wither." + move));
            if (!squad.isEmpty()) line.append(" · " + squad);
            label = line;
        }
    }

    private static String number(int tenths) {
        return tenths % 10 == 0 ? Integer.toString(tenths / 10) : Float.toString(tenths / 10f);
    }

    private float ease(float from, float to, float dt, float tau) {
        return !initialized || Math.abs(to - from) < .0001f ? to : to + (from - to) * (float)Math.exp(-dt / tau);
    }

    static float clamp(float x) { return Math.min(1, Math.max(0, x)); }
    static float smooth(float x) { x = clamp(x); return x * x * (3 - 2 * x); }
    static float sin(float x) { return Mth.sin(x); }
}
