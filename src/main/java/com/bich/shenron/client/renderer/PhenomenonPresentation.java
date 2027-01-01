package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FractureTimeline;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.PhenomenonRules;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FracturePacket.Effect;
import static com.bich.shenron.world.fracture.FracturePacket.Kind;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class PhenomenonPresentation {
    private record Key(Kind kind, long seed, long started) {}
    private static final Map<Key, CatastropheVfx> ACTIVE = new HashMap<>();
    private static WeakReference<ClientLevel> lastLevel = new WeakReference<>(null);
    private static long lastTick = Long.MIN_VALUE;
    private static double density = 1, fog;
    private PhenomenonPresentation() {}

    static boolean clearView(Camera camera) {
        return camera.getFluidInCamera() == FogType.NONE && (!(camera.getEntity() instanceof LivingEntity eye)
                || !eye.hasEffect(MobEffects.DARKNESS) && !eye.hasEffect(MobEffects.BLINDNESS));
    }

    static float fade(ClientLevel level, double partial) {
        return PhenomenonRules.stabilityFactor(FracturePacket.clientStabilizationAge(level,partial));
    }

    static int range() {
        return Math.min(CovenantClientConfig.REALITY_RANGE.get(),CovenantClientConfig.REALITY_PARTICLES.get().range);
    }

    static int budget() {
        int particles = CovenantClientConfig.REALITY_PARTICLES.get().particles;
        return (int)(Math.min(CinematicMaterials.reduced() ? 400 : 4000,particles) * density);
    }

    static double distance(Effect e, Vec3 p) {
        double best = p.distanceToSqr(e.origin());
        for (var tr : e.phenomenon().tracks())
            best = Math.min(best,Math.min(p.distanceToSqr(tr.from()),p.distanceToSqr(tr.to())));
        if (e.kind() == Kind.VOID_HEARTBEAT || e.kind() == Kind.REALITY_COLLAPSE || e.kind() == Kind.SKY_PULSE)
            best = Math.min(best,Math.pow(Math.max(0,horizontal(e.origin(),p)-MAX_WAVE),2));
        return Math.sqrt(best);
    }

    static float eclipse(ClientLevel level) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var eclipse = CosmicSky.eclipse(level, camera.getPosition(), 0);
        return eclipse == null ? 0 : (float)eclipse.darkness();
    }

    static float localSkyLight(ClientLevel level) {
        if (lastLevel.get() != level || ACTIVE.isEmpty()) return 1;
        var mc = Minecraft.getInstance();
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        boolean reduce = CovenantClientConfig.REALITY_REDUCED_FLASH.get();
        double shadow = 0, flash = 0;
        for (var scene : ACTIVE.values()) {
            var e = scene.event;
            if (e.kind() == Kind.DUST || e.kind() == Kind.BLACK_RAIN || e.kind() == Kind.VOID_FOG)
                shadow = Math.max(shadow, .39 * scene.gain * (1 - smooth(horizontal(eye,e.origin()),14,57)));
            if (e.kind() == Kind.VOID_THUNDERSTORM)
                shadow = Math.max(shadow, .46 * scene.gain * (1 - smooth(horizontal(eye, e.origin()), 33, 110)));
            if (e.kind() == Kind.VOID_HEARTBEAT || e.kind() == Kind.REALITY_COLLAPSE)
                shadow = Math.max(shadow, .28 * scene.gain * (1 - smooth(horizontal(eye, e.origin()), 9, MAX_WAVE)));
            if (reduce || !strikeEvent(e.kind())) continue;
            for (int i = 0; i < e.phenomenon().tracks().size(); i++) {
                var tr = e.phenomenon().tracks().get(i);
                double age = scene.age - impact(tr);
                if (e.phenomenon().fired(i) && age >= 0 && age < 4)
                    flash = Math.max(flash, .24 * scene.gain * (1 - smooth(age, 0, 4)) * (1 - smooth(eye.distanceTo(tr.to()), 6, 36)));
            }
        }
        return (float)(1 - shadow + flash);
    }

    static double weatherFog(ClientLevel level, Vec3 eye, double partial) {
        if (lastLevel.get() != level || UnknownGatewayPacket.suppresses(level, eye)) return 0;
        var eclipse = CosmicSky.eclipse(level, eye, (float) partial);
        return Math.max(fog, eclipse == null ? 0 : .29 * eclipse.darkness());
    }

    private static double sampleFog(ClientLevel level, Vec3 eye) {
        if (ACTIVE.isEmpty() || UnknownGatewayPacket.suppresses(level,eye)) return 0;
        double result = 0;
        for (var scene : ACTIVE.values()) {
            var e = scene.event;
            double r = weatherRadius(PhenomenonRules.stage(e.energyMask()));
            double d = horizontal(eye,e.origin());
            double local = switch (e.kind()) {
                case VOID_FOG -> {
                    double ground = floor(level,eye,10);
                    if (!fogColumn(level,e.origin(),eye,ground,PhenomenonRules.stage(e.energyMask()))) yield 0;
                    double h = fogHeight(PhenomenonRules.stage(e.energyMask()), scene.age,scene.seed,eye.x,eye.z);
                    yield .9 * (1-smooth(eye.y-ground,h*.65,h+2)) * (1-smooth(d,r*.77,r+2));
                }
                case BLACK_SUN, RETURN -> 0;
                case DUST -> {
                    boolean shelter = level.dimension() == net.minecraft.world.level.Level.OVERWORLD
                            && !open(level,eye) && !clear(level,eye,eye.add(0,7,0));
                    yield (shelter ? .11 : .59) * (1-smooth(eye.distanceTo(e.origin()),7,r+19));
                }
                case HELLFIRE_STORM -> .34 * (1-smooth(eye.distanceTo(e.origin()),7,r));
                case VOID_THUNDERSTORM, BLACK_RAIN -> open(level, eye) ? .25 * (1-smooth(d,12,r+9)) : 0;
                default -> 0;
            };
            result = Math.max(result,local * scene.gain * (1-smooth(d,range()*.7,range())));
        }
        return result;
    }

    static double shake(Effect e, Vec3 viewer, double age) {
        if (!e.kind().environmental() || e.phenomenon() == null) return 0;
        double d = viewer.distanceTo(e.origin());
        double near = 1-smooth(d,7,60);
        double amount = switch (e.kind()) {
            case RETURN -> .28 * FractureTimeline.heartbeat(age) + .36 * thump(age - FractureTimeline.BREACH)
                    + .42 * thump(age - FractureTimeline.ROAR);
            case TREMOR -> .34 * near * (thump(age - 38) + .45 * thump(age - 58));
            case NETHER_CEILING_FRACTURE -> thump(age-54)*near*.55;
            case VOID_HEARTBEAT, REALITY_COLLAPSE -> {
                double t = age-pulse(e.kind(),e.duration())-horizontal(viewer,e.origin())/SPEED;
                yield (1-smooth(d,95,MAX_WAVE))*Math.max(thump(t),thump(t-SECOND_BEAT));
            }
            default -> 0;
        };
        for (int lane = 0; strikeEvent(e.kind()) && lane < e.phenomenon().tracks().size(); lane++) {
            var track = e.phenomenon().tracks().get(lane);
            if (!track.hazardous() || !e.phenomenon().fired(lane)) continue;
            double dist = viewer.distanceTo(track.to());
            amount = Math.max(amount, .45 * thump(age - impact(track) - dist / 15) * (1 - smooth(dist, 6, 64)));
        }
        return amount;
    }

    private static double thump(double t) { return smooth(t,-1,2)*(1-smooth(t,3,15)); }

    static void tick(Minecraft mc) {
        var level = mc.level;
        if (level != lastLevel.get()) {
            stop();
            lastLevel = new WeakReference<>(level);
        }
        if (level == null || mc.player == null || mc.isPaused()) return;
        long now = level.getGameTime();
        if (now == lastTick) return;
        lastTick = now;
        Vec3 eye = mc.player.getEyePosition();
        if (CovenantClientConfig.REALITY_EFFECTS.get() && !UnknownGatewayPacket.suppresses(level, eye)) {
            if (now % 20 == 0) {
                int fps = mc.getFps();
                if (!CovenantClientConfig.ADAPTIVE_FPS.get()) density = 1;
                else if (fps > 0 && fps < 43) density = Math.max(.28, density * .76);
                else if (fps > 57) density = Math.min(1, density + .06);
            }
            float stability = fade(level, 0);
            for (var active : FracturePacket.clientEffects(level)) {
                var e = active.effect();
                var data = e.phenomenon();
                if (!e.kind().environmental() || data == null) continue;
                boolean ritual = e.kind() == Kind.RETURN;
                double distance = ritual || e.kind() == Kind.RESONANCE && e.actorId() == mc.player.getId() ? 0 : distance(e, eye);
                double fade = ritual || data.preview() ? 1 : stability;
                int age = (int) active.age(now, 0);
                if (fade <= 0 || distance >= range() || age < 0 || age >= e.duration()) continue;
                var key = new Key(e.kind(), data.seed(), e.started());
                var scene = ACTIVE.computeIfAbsent(key, ignored -> new CatastropheVfx(e));
                var quality = budget();
                int detail = distance > 74 || quality < 600 ? 0 : distance > 38 || quality < 1400 ? 1 : 2;
                double gain = (.40 + .60 * e.strength()) * fade * (ritual ? 1 : envelope(age, e.duration()))
                        * (1 - smooth(distance, range() * .72, range()));
                scene.tick(level, e, eye, age, detail, gain);
            }
        }
        ACTIVE.values().removeIf(scene -> {
            if (scene.seen == now) return false;
            scene.stop();
            return true;
        });
        fog = sampleFog(level, eye);
    }

    static void render(RenderLevelStageEvent event) {
        if (!clearView(event.getCamera()) || ACTIVE.isEmpty()) return;
        var camera = event.getCamera().getPosition();
        var level = lastLevel.get();
        if (level == null || UnknownGatewayPacket.suppresses(level, camera)) return;
        var pose = event.getPoseStack();
        boolean drew = false;
        pose.pushPose();
        try {
            pose.translate(-camera.x, -camera.y, -camera.z);
            for (var scene : ACTIVE.values()) drew |= scene.render(level, pose, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        } finally {
            pose.popPose();
        }
        if (drew) FractureAssets.flush();
    }

    static void stop() {
        ACTIVE.values().forEach(CatastropheVfx::stop);
        ACTIVE.clear();
        lastLevel = new WeakReference<>(null);
        lastTick = Long.MIN_VALUE;
        fog = 0;
        density = 1;
    }
}
