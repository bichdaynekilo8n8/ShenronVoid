package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.GuardianAwakening;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector4f;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** The world render target is processed before the HUD, never during a shadow pass. */
public final class GuardianAtmosphere {
    private static final Vector4f FOCUS = new Vector4f();
    private static volatile float attenuation = 1;
    private static float depth, exposure, shade, bloom, refract, time, kind, x, y;
    private static double dragonGain;
    private static Vec3 dragon;
    private static long dragonTick, dragonFrame;
    private static FracturePacket.Effect source;
    private static GuardianAwakening current;
    private static double age;

    private GuardianAtmosphere() {}

    public static float attenuation() { return attenuation; }

    private static void mix(Minecraft mc, float value) {
        if (attenuation == value || value != 1 && Math.abs(attenuation - value) < .01F) return;
        attenuation = value;
        // Refresh existing channels without changing or saving user options.
        mc.getSoundManager().updateSourceVolume(SoundSource.MUSIC, mc.options.getSoundSourceVolume(SoundSource.MUSIC));
    }

    static void reset() {
        exposure = 0;
        source = null;
        current = null;
        dragon = null;
        mix(Minecraft.getInstance(), 1);
    }

    static void tick(Minecraft mc) {
        source = null;
        current = null;
        float mix = 1;
        double best = 0;
        if (CovenantClientConfig.REALITY_EFFECTS.get()) {
            var view = mc.gameRenderer.getMainCamera().getPosition();
            for (var active : FracturePacket.clientEffects(mc.level)) {
                var fx = active.effect();
                var boss = GuardianAwakeningVfx.actor(mc.level, fx);
                if (boss == null) continue;
                var profile = GuardianModels.profile(boss);
                double t = GuardianModels.age(boss, 0);
                if (t < 0 || t >= GuardianAwakening.DURATION) continue;
                double near = falloff(profile, view.distanceTo(fx.origin()));
                if (profile == GuardianAwakening.SCULK)
                    mix = Math.min(mix, (float)(1 - .59 * near * smooth(t, 0, 30) * (1 - smooth(t, 98, 156))));
                if (near <= best) continue;
                best = near;
                age = t;
                source = fx;
                current = profile;
            }
        }
        mix(mc, mix);
        if (dragon != null && mc.level.getGameTime() - dragonTick > 1) dragon = null;
    }

    static void dragon(Vec3 center, long tick, double gain) {
        if (!CinematicRenderPipeline.mainView()) return;
        long frame = CinematicRenderPipeline.frameId();
        if (dragon != null && dragonFrame == frame && gain < dragonGain) return;
        dragonFrame = frame;
        dragon = center;
        dragonTick = tick;
        dragonGain = gain;
    }

    private static double falloff(GuardianAwakening p, double distance) {
        return 1 - smooth(distance, 8, p == GuardianAwakening.VOID ? 78 : 46);
    }

    static void fog(ViewportEvent.ComputeFogColor event) {
        if (current == null || source == null) return;
        var mc = Minecraft.getInstance();
        float f = (float)(.38 * smooth(age, 0, 38) * (1 - smooth(age, current.burst, 164))
                * mc.options.screenEffectScale().get() * Math.min(1, CinematicMaterials.atmosphere()));
        if (GuardianAwakeningVfx.actor(mc.level, source) == null) return;
        f *= (float)falloff(current, event.getCamera().getPosition().distanceTo(source.origin()));
        event.setRed(event.getRed() * (1 - f * (current == GuardianAwakening.SOUL ? .33F : 1)));
        event.setGreen(event.getGreen() * (1 - f * (current == GuardianAwakening.SCULK ? .55F : 1)));
        event.setBlue(event.getBlue() * (1 - f * (current == GuardianAwakening.SOUL ? .92F : .47F)));
    }

    static void project(RenderLevelStageEvent event) {
        exposure = 0;
        if (current == null && dragon == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || !CovenantClientConfig.REALITY_EFFECTS.get()
                || !PhenomenonPresentation.clearView(event.getCamera())) return;
        double comfort = mc.options.screenEffectScale().get() * Math.min(1, CinematicMaterials.atmosphere());
        if (comfort < .01) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var view = event.getCamera().getPosition();
        Vec3 focus = null;
        if (current != null && source != null) {
            var actor = GuardianAwakeningVfx.actor(mc.level, source);
            double t = actor == null ? -1 : GuardianModels.age(actor, partial);
            if (t >= 0 && t < GuardianAwakening.DURATION) {
                focus = actor.getPosition(partial).add(0, current == GuardianAwakening.VOID ? 3 : 1.9, 0);
                exposure = (float)(comfort * falloff(current, view.distanceTo(source.origin())));
                kind = current.ordinal();
                time = (float)t;
                double dt = t - current.burst;
                shade = (float)(smooth(t, 0, 35) * (1 - smooth(dt, -3, 42)));
                bloom = (float)(smooth(dt, -2, 2) * (1 - smooth(dt, 2, 17)));
                refract = (float)(current == GuardianAwakening.VOID ? .41 * shade + .55 * bloom : .72 * bloom);
            }
        }
        if (dragon != null && (mc.level.getGameTime() != dragonTick || dragonFrame != CinematicRenderPipeline.frameId())) dragon = null;
        if (focus == null && dragon != null && dragonGain > 0 && !GuardianCombatVfx.low()) {
            focus = dragon;
            kind = 2;
            time = mc.level.getGameTime() % 240 + partial;
            exposure = (float)(comfort * dragonGain * (1 - smooth(view.distanceTo(focus), 10, 43)));
            shade = bloom = 0;
            refract = .24F;
        }
        if (focus == null || exposure < .01F) return;
        FOCUS.set((float)(focus.x - view.x), (float)(focus.y - view.y), (float)(focus.z - view.z), 1);
        event.getModelViewMatrix().transform(FOCUS);
        event.getProjectionMatrix().transform(FOCUS);
        x = .5F + .5F * FOCUS.x / Math.max(.01F, FOCUS.w);
        y = .5F + .5F * FOCUS.y / Math.max(.01F, FOCUS.w);
        var projection = event.getProjectionMatrix();
        float near = Math.max(.1F, FOCUS.w - (kind == 2 ? 5F : 1.5F));
        depth = Math.clamp((1 - projection.m22() + projection.m32() / near) * .5F, 0F, 1F);
        if (FOCUS.w < .25F || x < -.1 || x > 1.1 || y < -.1 || y > 1.1) {
            x = y = .5F;
            bloom = refract = 0;
        }
        if (!CovenantClientConfig.REALITY_DISTORTION.get() || CinematicMaterials.reduced()) refract = 0;
        if (CovenantClientConfig.REALITY_REDUCED_FLASH.get()) { bloom = refract = 0; shade *= .48F; }
        if (shade + bloom + refract < .01) exposure = 0;
    }

    static void render() {
        float power = exposure;
        exposure = 0;
        if (power <= .01F) return;
        CinematicPost.apply(CinematicPost.Film.GUARDIAN, uniforms -> {
            uniforms.safeGetUniform("FocusX").set(x);
            uniforms.safeGetUniform("FocusY").set(y);
            uniforms.safeGetUniform("Profile").set(kind);
            uniforms.safeGetUniform("Clock").set(time);
            uniforms.safeGetUniform("Shade").set(shade * power);
            uniforms.safeGetUniform("Bloom").set(bloom * power);
            uniforms.safeGetUniform("Warp").set(refract * power);
            uniforms.safeGetUniform("SceneDepth").set(depth);
        });
    }
}
