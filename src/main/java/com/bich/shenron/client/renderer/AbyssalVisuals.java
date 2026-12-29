package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.AbyssalCues;
import com.bich.shenron.world.fracture.AbyssalTiming;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.client.renderer.SkillMeshes.Asset.*;
import static com.bich.shenron.client.renderer.SkillMeshes.Priority.*;
import static com.bich.shenron.world.fracture.AbyssalCombat.*;
import static com.bich.shenron.world.fracture.AbyssalCues.Anchor.LEFT_FOOT;
import static com.bich.shenron.world.fracture.AbyssalCues.Anchor.RIGHT_FOOT;
import static com.bich.shenron.world.fracture.AbyssalCues.Anchor.LEFT_HAND;
import static com.bich.shenron.world.fracture.AbyssalCues.Anchor.RIGHT_HAND;

/** Warden-only material submission. Persistent meshes refresh in the primary view; bursts advance on client ticks. */
final class AbyssalVisuals {
    static final int TEAL = 0x008d91, CYAN = 0x00f5e1, CORE = 0xd1ffff;
    private static final Vec3 UP = new Vec3(0,1,0);
    private static final AbyssalCues.Anchor[] FEET = {LEFT_FOOT,RIGHT_FOOT};

    private AbyssalVisuals() {}

    static int color(int phase) {
        return phase >= 3 ? CORE : phase == 2 ? CYAN : TEAL;
    }

    private static Vec3 at(Warden boss, AbyssalCues.Anchor socket, float partial) {
        return GuardianAwakeningVfx.abyssalPoint(boss,socket.ordinal(),partial);
    }

    static void render(Warden boss, float partial, PoseStack pose, MultiBufferSource buffers) {
        if (!CinematicRenderPipeline.mainView() || boss.isInvisible()) return;
        var context = Minecraft.getInstance();
        double distance = context.gameRenderer.getMainCamera().getPosition().distanceToSqr(boss.position());
        if (distance > 108*108) return;
        var cast = GuardianAppearance.combat(boss);
        int state = cast.abyssalState(), tune = cast.phase();
        double now = boss.level().getGameTime()+partial;
        double age = now-cast.tick();
        var hud = GuardianAppearance.abyssalHud(boss);
        int cue = hud != null && hud.actionStart() == cast.tick() ? hud.cue() : 0;
        var design = AbyssalCues.design(state);
        boolean calm = CovenantClientConfig.REALITY_REDUCED_FLASH.get();
        boolean rich = distance < 36*36 && CovenantClientConfig.GUARDIAN_QUALITY.get() != CovenantClientConfig.GuardianQuality.LOW;
        Vec3 forward = Vec3.directionFromRotation(0,Mth.rotLerp(partial,boss.yBodyRotO,boss.yBodyRot));
        Vec3 chest = at(boss,AbyssalCues.Anchor.HEART,partial);
        var feet = boss.getPosition(partial);
        var eye = BossCombatVfx.eye(boss, partial);
        if (boss.isDeadOrDying()) {
            double death = boss.deathTime+partial;
            double fade = 1-Mth.clamp(death/94,0,1);
            BossCombatVfx.aura(pose, buffers, eye, chest.subtract(feet).add(0, .031 * death, 0),
                    SharedVfx.Profile.ABYSSAL, death, 1.46, fade * .62, boss.getId());
            return;
        }

        long beat = GuardianAppearance.beat(boss);
        double heartbeat = beat < 0 ? 0 : 1-Mth.clamp((now-beat)/9,0,1);
        double awakening = GuardianModels.age(boss,partial);
        var rise = com.bich.shenron.world.fracture.GuardianAwakening.SCULK;
        if (awakening >= rise.firstForm() && awakening < com.bich.shenron.world.fracture.GuardianAwakening.DURATION) {
            double root = Mth.clamp((awakening-rise.firstForm())/28,0,1);
            double residual = 1-Mth.clamp((awakening-rise.burst)/27,0,1);
            SkillMeshes.ground(WARDEN_SCULK,key(boss,GuardianAppearance.started(boss),98),boss.getPosition(partial).add(0,.034,0),
                    2+root*5.2,2+root*5.2,root*residual*(calm ? .37 : .68),awakening,CUE);
            if (rich) BossCombatVfx.orb(pose, buffers, eye, chest.subtract(feet), SharedVfx.Profile.ABYSSAL,
                    awakening, .49 + .46 * root, root * residual * .73, boss.getId());
        }
        if (heartbeat > .06) {
            BossCombatVfx.flash(pose, buffers, eye, chest.subtract(feet), SharedVfx.Profile.ABYSSAL,
                    .58 + .13 * tune + .22 * heartbeat, heartbeat * (calm ? .20 : .36));
        }
        if (design == null) {
            if (tune >= 2 && rich && boss.onGround() && boss.walkAnimation.speed(partial) > .33F) {
                double step = boss.walkAnimation.position(partial);
                int stride = (int)Math.floor(step/Math.PI);
                double settle = 1 - Mth.clamp((step-stride*Math.PI)/1.3,0,1);
                var foot = FEET[stride & 1];
                if (settle > .02) {
                    Vec3 point = at(boss,foot,partial);
                    SkillMeshes.ground(WARDEN_SCULK,key(boss,stride,8),new Vec3(point.x,boss.getY()+.04,point.z),
                            .92,.92,settle*.36,now,DECORATION);
                }
            }
            CinematicLights.fx(boss,"abyssal_core",chest,color(tune),.12+.15*heartbeat,6+tune);
            return;
        }
        if (age < 0 || age >= AbyssalTiming.duration(state,tune)) return;
        double charge = AbyssalCues.charge(state,tune,age,cue);
        double impact = AbyssalCues.recoil(state,tune,age,cue);
        if (state == HEART && age >= 120) charge = .36*(1-Mth.clamp((age-120)/43,0,1));
        double gain = calm ? .54 : 1;
        Vec3 origin = at(boss,design.anchor(),partial);
        var asset = switch (design.shape()) {
            case CLAW -> WARDEN_CLAW;
            case BREAK, SPORES, BIND -> WARDEN_SCULK;
            case PRESSURE, SONIC -> WARDEN_SONIC;
            case SOUL, LINK -> WARDEN_SPORE;
        };
        double size = design.extent();
        if (charge > .02) {
            double pulse = gain*(.25+.45*charge);
            switch (design.shape()) {
                case CLAW -> SkillMeshes.model(asset,key(boss,cast.tick(),2),origin,forward,
                        1.03+.25*charge,.38,.68,pulse,age,CUE);
                case BREAK, SPORES, BIND -> {
                    SkillMeshes.ground(asset,key(boss,cast.tick(),3),feet.add(0,.035,0),
                            size*.72,size*.72,pulse*.61,age,CUE);
                    if (rich) BossCombatVfx.flash(pose, buffers, eye, origin.subtract(feet),
                            SharedVfx.Profile.ABYSSAL, .74, pulse);
                }
                case SONIC, PRESSURE, SOUL, LINK -> BossCombatVfx.orb(pose, buffers, eye, origin.subtract(feet),
                        SharedVfx.Profile.ABYSSAL, age * (1 + .12 * tune), .42 + charge * (.46 + .04 * tune),
                        pulse, cast.tick());
            }
        }
        if (impact > .03 && design.shape() == AbyssalCues.Shape.CLAW) {
            boolean alternate = state == SWIPE ? age >= AbyssalCues.beat(state,tune,1) : state == REND && cue == 3;
            Vec3 palm = at(boss,alternate ? LEFT_HAND : RIGHT_HAND,partial);
            var local = palm.subtract(feet);
            BossCombatVfx.slash(SharedVfx.id("aerial_slash"), pose, buffers, eye, local, local.add(forward),
                    SharedVfx.Profile.ABYSSAL, age, .13 + .55 * (1 - impact), size, impact * gain * .83, cast.tick());
        }
        if (state == LEAP && age >= AbyssalTiming.timeline(state,tune).release() && !boss.onGround() && rich) {
            for (var foot : FEET) {
                Vec3 point = at(boss,foot,partial);
                SkillMeshes.model(WARDEN_SPORE,key(boss,cast.tick(),20+foot.ordinal()),point,
                        boss.getDeltaMovement().scale(-1),.52,.52,1.8,.46,age,DECORATION);
            }
        }
        if (state == HEART && age >= 30 && age < 120) {
            BossCombatVfx.aura(pose, buffers, eye, chest.subtract(feet).subtract(0, 1.2, 0),
                    SharedVfx.Profile.ABYSSAL, age * 1.54, 1.35 + .35 * impact, (.52 + .18 * impact) * gain, cast.tick());
        }
        CinematicLights.fx(boss,"abyssal_core",chest,color(tune),
                gain*(.16*charge+.34*impact+.12*heartbeat),state == HEART ? 15 : 8);
    }

    static int burst(Warden boss, GuardianAppearance.Combat cast, CombatBursts.Owner owner, int drawn, long now) {
        var design = AbyssalCues.design(cast.abyssalState());
        if (design == null) return drawn;
        var hud = GuardianAppearance.abyssalHud(boss);
        int cue = hud != null && hud.actionStart() == cast.tick() ? hud.cue() : 0;
        for (int i=0; i<design.beats(); i++) {
            int beat = AbyssalCues.beat(cast.abyssalState(),cast.phase(),i);
            long event = cast.tick()+beat;
            if (beat < 0 || (drawn & (1 << i)) != 0 || event < now-3 || event > now
                    || !AbyssalCues.confirmed(cast.abyssalState(),i,cue)) continue;
            drawn |= 1 << i;
            var effect = switch (design.shape()) {
                case CLAW, BREAK, SPORES, BIND -> CombatBursts.Cue.SCULK_BLOOM;
                case PRESSURE, SONIC -> CombatBursts.Cue.SCULK_RESONANCE;
                case SOUL, LINK -> CombatBursts.Cue.SCULK_SOUL;
            };
            Vec3 point = design.shape() == AbyssalCues.Shape.BREAK ? boss.position().add(0,.12,0)
                    : at(boss,design.anchor(),1);
            CombatBursts.play(effect,owner,event,point,boss.getLookAngle());
        }
        return drawn;
    }

    private static SkillMeshes.Key key(Warden boss,long cast,int socket) {
        return new SkillMeshes.Key(boss.getUUID(),cast,200+socket);
    }
}
