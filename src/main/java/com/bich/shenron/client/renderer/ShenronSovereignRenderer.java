package com.bich.shenron.client.renderer;

import com.bich.shenron.client.renderer.SkillMeshes.*;

import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.entity.LindverEntity;
import com.bich.shenron.entity.ShenronBossEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

/** Bounded, deterministic 3D FX. No effect entities, block writes, server particles or global GL state. */
public final class ShenronSovereignRenderer {
    private ShenronSovereignRenderer() { }

    public static void render(ShenronBossEntity boss, float partial, PoseStack stack,
                              MultiBufferSource buffers) {
        if (!boss.shouldRenderSovereign() || boss.isDeathCinematic()
                || boss.isDeathLanding() || boss.isDeathCharging()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || boss.level() != mc.level || boss.isRemoved() || boss.isInvisible()) return;
        boolean ritual = boss.isPhaseFiveAwakening();
        if(ritual&&!boss.canRenderRebirth())return;
        if (!ritual && !boss.hasShield()) return;
        double time = ritual ? boss.getCinematicTicks(partial)
                : boss.tickCount + partial;
        double distance=boss.distanceToSqr(ritual?mc.gameRenderer.getMainCamera().getPosition():mc.player.position());
        if(distance>96*96)return;
        var owner = boss.getUUID();
        Vec3 heart = boss.getPosition(partial).add(coreOffset(boss, partial));
        if (!ritual) {
            SkillMeshes.model(Asset.SILVER_WARD, new Key(owner, 3, 0), boss.getPosition(partial).add(0, 1.4, 0),
                    SkillMeshes.FORWARD, 1.12, 1.4, 1.12, .27, time, Priority.BODY);
            return;
        }
        float t = (float) time;
        if (t >= 400) return;
        Vec3 ground = boss.getRebirthAnchor();
        if (t < 102)
            SkillMeshes.beam(Asset.ABSORPTION_FLOW, new Key(owner, 3, 1), boss.getRebirthSoulOrigin(partial),
                    heart, .34, 1 - ShenronPhase5Rules.between(t, 88, 102), t, Priority.BODY);
        for (int i = 0; i < 3; i++) {
            float age = t - com.bich.shenron.combat.ShenronPhase5Ritual.heartbeatTick(i);
            if (age < 0 || age >= 26) continue;
            double beat = age / 26D;
            double prominence = 1 - .75 * ShenronPhase5Rules.between(t, 160, 178);
            SkillMeshes.ground(Asset.SILVER_MARK, new Key(owner, 3, 2 + i), heart,
                    .5 + 3 * beat, .5 + 3 * beat, prominence * (1 - beat), t, Priority.BODY);
        }
        double pull = ShenronPhase5Rules.compression(t);
        double radius = (2.25 + .25 * Math.sin(time * .025)) * (1 - .90 * pull);
        double glow = ShenronPhase5Rules.between(t, 214, 240) * (1 - ShenronPhase5Rules.between(t, 380, 395));
        SkillMeshes.model(Asset.SHIELD_ASSEMBLY, new Key(owner, 3, 5), heart, SkillMeshes.FORWARD,
                radius, radius, radius, glow, time, Priority.BODY);
        SkillMeshes.ground(Asset.SUMMON_RUNES, new Key(owner, 3, 6), ground.add(0, .06, 0),
                radius * 2, radius * 2, glow, time, Priority.CUE);
        CovenantStormRenderer.wave(owner, 10, ground, time - 380, 20, ShenronPhase5Rules.WAVE_RADIUS, .92);
    }

    public static Vec3 coreOffset(ShenronBossEntity boss,float partial) {
        float t=boss.isPhaseFiveAwakening()?boss.getCinematicTicks(partial):400;
        var m=new org.joml.Matrix4f();
        // The first four exported joints are root -> pelvis -> waist -> body.
        for(int index=0;index<4;index++) {
            float pivot=index==0?0:.75F;
            m.translate(com.bich.shenron.client.animation.ShenronPhase5Pose.position(index,0,t)/16,
                    com.bich.shenron.client.animation.ShenronPhase5Pose.position(index,1,t)/16,
                    com.bich.shenron.client.animation.ShenronPhase5Pose.position(index,2,t)/16);
            m.translate(0,pivot,0);
            m.rotateZ(com.bich.shenron.client.animation.ShenronPhase5Pose.rotation(index,2,t));
            m.rotateY(com.bich.shenron.client.animation.ShenronPhase5Pose.rotation(index,1,t));
            m.rotateX(com.bich.shenron.client.animation.ShenronPhase5Pose.rotation(index,0,t));
            m.translate(0,-pivot,0);
        }
        var v=m.transformPosition(new org.joml.Vector3f(0,1.25F,-4.95F/16));
        v.mul(1.2F*boss.getScale());
        v.rotateY((float)Math.toRadians(180-boss.yBodyRot));
        return new Vec3(v.x,v.y,v.z);
    }

    public static void renderFarewell(LindverEntity body,float partial,PoseStack stack,
                                       MultiBufferSource buffers) {
        float t=Math.min(60,body.getFarewellTicks()+partial);
        if(t>=60)return;
        float crack=ShenronPhase5Rules.between(t,12,32);
        float dissolve=ShenronPhase5Rules.between(t,30,60);
        if(crack<=0)return;
        double spread = .75 + dissolve;
        SkillMeshes.model(Asset.SILVER_SHARDS, new Key(body.getUUID(), 3, 7), body.getPosition(partial).add(0, 1.2, 0),
                SkillMeshes.FORWARD, spread, 1.2, spread, crack * (1 - dissolve), t, Priority.BODY);
    }

    public static void core(PoseStack stack,MultiBufferSource buffers,float t,boolean ritual) {
        float pulse=ritual?com.bich.shenron.combat.ShenronCinematicPresentation.sovereignRingPulse(t):.45F;
        var point = SkillMeshes.socket(stack, 0, 0, 0);
        double radius = .14 + .06 * pulse;
        SkillMeshes.model(Asset.RAGE_CORE, new Key(point, 3, 8), point, SkillMeshes.FORWARD,
                radius, radius, radius, .82, t, Priority.BODY);
    }

    public static void armorLockGlint(PoseStack stack, MultiBufferSource buffers, float amount) {
        var point = SkillMeshes.socket(stack, 0, 0, 0);
        SkillMeshes.model(Asset.SILVER_SHARDS, new Key(point, 3, 9), point, SkillMeshes.FORWARD,
                .22, .22, .22, amount, amount, Priority.DECORATION);
    }
}
