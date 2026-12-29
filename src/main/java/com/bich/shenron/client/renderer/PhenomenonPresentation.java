package com.bich.shenron.client.renderer;

import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FractureField;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.PhenomenonRules;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.player.Player;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import static com.bich.shenron.client.renderer.CombatBursts.Cue;
import static com.bich.shenron.world.fracture.FractureField.*;
import static com.bich.shenron.world.fracture.FracturePacket.Effect;
import static com.bich.shenron.world.fracture.FracturePacket.Kind;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class PhenomenonPresentation {
    static final class State {
        Effect event;
        private final CosmicWorld.Bolt[] bolts;
        int played;
        int announced;
        final int[] echoAt;
        private final int[] strikeFrames;
        final Flight[] paths;
        final FractureWeather.Columns columns;
        final int[] noticed;
        long debrisPlayed;
        final long seed;
        long seen;
        int age = -1;
        double gain;
        boolean retired;

        State(Effect e) {
            event = e;
            seed = e.phenomenon().seed();
            paths = flights(e.kind(),seed,e.phenomenon().tracks());
            columns = e.kind() == Kind.VOID_FOG ? new FractureWeather.Columns() : null;
            int count = e.phenomenon().tracks().size();
            bolts = new CosmicWorld.Bolt[count];
            noticed = new int[count];
            java.util.Arrays.fill(noticed,-1);
            echoAt = new int[count];
            strikeFrames = new int[count];
            java.util.Arrays.fill(strikeFrames, -1);
        }

        double spiritVisibility(int lane, double clock) {
            return noticed[lane] < 0 ? 1 : 1 - smooth(clock, noticed[lane], noticed[lane] + 5);
        }

        FracturePacket.DebrisContact debrisContact(int lane, java.util.List<FracturePacket.DebrisContact> values) {
            for (var hit : values) if (hit.lane() == lane) return hit;
            return null;
        }

        double strikeAge(Effect snapshot, int lane, double age) {
            int impact = impact(snapshot.phenomenon().tracks().get(lane));
            double elapsed = age - impact;
            if (elapsed < 0 || snapshot.phenomenon().preview() || !snapshot.phenomenon().fired(lane)) return elapsed;
            // Live confirmations use the impact tick. A late-join snapshot keeps the historic age.
            if (strikeFrames[lane] < 0 && snapshot.elapsed() == impact) strikeFrames[lane] = (int)Math.floor(age);
            return strikeFrames[lane] < 0 ? elapsed : Math.min(elapsed, age - strikeFrames[lane]);
        }

        CosmicWorld.Bolt bolt(int lane) {
            var bolt = bolts[lane];
            if (bolt == null) {
                bolt = CosmicWorld.Bolt.make(event.phenomenon().tracks().get(lane), seed, lane,
                        PhenomenonRules.stage(event.energyMask()));
                bolts[lane] = bolt;
            }
            return bolt;
        }

        void retire() {
            retired = true;
            for (var cue : Cue.values()) if (cue.environmental()) CombatBursts.stop(cue,this);
        }
    }

    private static final Map<Long, State> ACTIVE = new HashMap<>();
    private static final ArrayList<Voice> VOICES = new ArrayList<>(8);
    private static final RandomSource RANDOM = RandomSource.create();
    private static WeakReference<ClientLevel> lastLevel = new WeakReference<>(null);
    private static long lastTick = Long.MIN_VALUE;
    private static double density = 1;
    private static int cooldown;
    private PhenomenonPresentation() {}

    static State state(Effect e) {
        if (e.phenomenon() == null) return null;
        if (Minecraft.getInstance().level != lastLevel.get()) return new State(e);
        return ACTIVE.computeIfAbsent(e.phenomenon().seed(), ignored -> new State(e));
    }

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
            if (!reduce && molten(e.kind())) {
                for (var tr : e.phenomenon().tracks()) {
                    double t = scene.age - impact(tr);
                    if (t >= 0 && t < 19 && tr.from().distanceToSqr(eye) < 22*22)
                        flash = Math.max(flash,.19 * scene.gain * (1-smooth(t,5,19))
                                * (1-smooth(eye.distanceTo(tr.from()),3,22)));
                }
            }
            if (e.kind() == Kind.VOID_THUNDERSTORM)
                shadow = Math.max(shadow, .46 * scene.gain * (1 - smooth(horizontal(eye, e.origin()), 33, 110)));
            if (e.kind() == Kind.VOID_HEARTBEAT || e.kind() == Kind.REALITY_COLLAPSE)
                shadow = Math.max(shadow, .28 * scene.gain * (1 - smooth(horizontal(eye, e.origin()), 9, MAX_WAVE)));
            if (reduce || !strikeEvent(e.kind())) continue;
            for (int i = 0; i < e.phenomenon().tracks().size(); i++) {
                var tr = e.phenomenon().tracks().get(i);
                double age = scene.age - impact(tr);
                if (e.phenomenon().fired(i) && age >= 0 && age < 4)
                    flash = Math.max(flash, .51 * (1 - smooth(age, 0, 4)) * (1 - smooth(eye.distanceTo(tr.to()), 6, 36)));
            }
        }
        return (float)(1 - shadow + flash);
    }

    static double weatherFog(ClientLevel level, Vec3 eye, double partial) {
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
                    double h = fogHeight(PhenomenonRules.stage(e.energyMask()), scene.age+partial,scene.seed,eye.x,eye.z);
                    yield .9 * (1-smooth(eye.y-ground,h*.65,h+2)) * (1-smooth(d,r*.77,r+2));
                }
                case BLACK_SUN, RETURN -> .44 * eclipse(level);
                case DUST -> {
                    boolean shelter = level.dimension() == net.minecraft.world.level.Level.OVERWORLD
                            && !open(level,eye) && !clear(level,eye,eye.add(0,7,0));
                    yield (shelter ? .11 : .59) * (1-smooth(eye.distanceTo(e.origin()),7,r+19));
                }
                case HELLFIRE_STORM -> .34 * (1-smooth(eye.distanceTo(e.origin()),7,r));
                case VOID_THUNDERSTORM, BLACK_RAIN -> .25 * (1-smooth(d,12,r+9));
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
            case RETURN -> OverworldPhenomenaRenderer.shake(e.kind(),age);
            case TREMOR -> OverworldPhenomenaRenderer.shake(e.kind(),age) * near;
            case NETHER_CEILING_FRACTURE -> thump(age-54)*near*.55;
            case VOID_HEARTBEAT, REALITY_COLLAPSE -> {
                double t = age-pulse(e.kind(),e.duration())-horizontal(viewer,e.origin())/SPEED;
                yield (1-smooth(d,95,MAX_WAVE))*Math.max(thump(t),thump(t-SECOND_BEAT));
            }
            default -> 0;
        };
        if (e.kind()==Kind.VOID_THUNDERSTORM || e.kind()==Kind.ABYSS_LIGHTNING || e.kind()==Kind.INFERNAL_ERUPTION
                || e.kind()==Kind.REALITY_COLLAPSE) for (var tr:e.phenomenon().tracks()) {
            boolean lava = e.kind()==Kind.INFERNAL_ERUPTION;
            double dist = viewer.distanceTo(lava ? tr.from() : tr.to());
            double t = age-impact(tr)-dist/15;
            amount = Math.max(amount,(thump(t)+ (lava ? .4*thump(t+17) : 0)) * (1-smooth(dist,6,64))*.72);
        }
        return amount;
    }

    private static double thump(double t) { return smooth(t,-1,2)*(1-smooth(t,3,15)); }

    static void tick(Minecraft mc) {
        var level = mc.level;
        if (level != lastLevel.get()) {
            stop(mc);
            lastLevel = new WeakReference<>(level);
        }
        if (level == null || mc.player == null || mc.isPaused()) return;
        long now = level.getGameTime();
        if (now == lastTick) return;
        lastTick = now;
        float stability = fade(level,0);
        Vec3 eye = mc.player.getEyePosition();
        if (!CovenantClientConfig.REALITY_EFFECTS.get() || UnknownGatewayPacket.suppresses(level,eye)) {
            if (!ACTIVE.isEmpty()) stop(mc);
            return;
        }
        if (now % 20 == 0) {
            int fps = mc.getFps();
            if (!CovenantClientConfig.ADAPTIVE_FPS.get()) density = 1;
            else if (fps > 0 && fps < 43) density = Math.max(.28,density*.76);
            else if (fps > 57) density = Math.min(1,density+.06);
        }
        VOICES.removeIf(v -> v.isStopped() || now-v.started>3 && !mc.getSoundManager().isActive(v));
        if (cooldown > 0) cooldown--;
        for (var active : FracturePacket.clientEffects(level)) {
            var e = active.effect();
            if (!e.kind().environmental() || e.phenomenon()==null) continue;
            if (!e.phenomenon().preview() && stability <= 0) continue;
            if (distance(e,eye)>range()+8 && e.actorId()!=mc.player.getId()) continue;
            var s = ACTIVE.computeIfAbsent(e.phenomenon().seed(),ignored -> new State(e));
            s.seen = now;
            s.event = e;
            int age = (int)active.age(now,0);
            if (age == s.age) {
                if (strikeEvent(e.kind())) strikeCues(level, s, eye);
                debrisCues(level,s,eye);
                continue;
            }
            s.age = age;
            s.gain = envelope(age,e.duration())*e.strength()*(e.phenomenon().preview() ? 1 : stability);
            for (var body : s.paths) {
                body.advance(level,age);
                if (e.kind() == Kind.REALITY_COLLAPSE && body.stopped == age) {
                    emit(s,Cue.TEPHRA,body.point.add(0,.13,0),null);
                    sound(s,SoundEvents.STONE_BREAK,body.point,.48,.74);
                }
            }
            notice(level,s,eye);
            cues(level,s,eye);
            debrisCues(level,s,eye);
            FractureWeather.spawn(level,s,eye);
        }
        ACTIVE.values().removeIf(s -> {
            if (s.seen == now) return false;
            s.retire();
            return true;
        });
        FractureWeather.tick(level,eye);
    }

    static void emit(State s, Cue cue, Vec3 pos, Vec3 dir) {
        if (s.gain < .055 || noise(s.seed,s.age) > Math.min(1,s.gain*2.5)) return;
        var level = Minecraft.getInstance().level;
        if (level.hasChunkAt(BlockPos.containing(pos))) CombatBursts.play(cue,s,s.age,pos,dir);
    }

    private static final SoundEvent WIND_SOUND = sound("wind"), CRUMBLE = sound("rupture"), WHISPER = sound("whisper"),
            CHARGE = sound("charge"), PULSE = sound("pulse"), RAIN = sound("rain"), VENT = sound("vent"),
            THUNDER = sound("thunder"), HISS = sound("hiss");

    private static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("shenronvoid","fracture_"+name));
    }

    private static void cues(ClientLevel level, State s, Vec3 eye) {
        Effect e = s.event;
        var kind = e.kind();
        int age = s.age;
        Vec3 at = e.origin();
        if (kind != Kind.RETURN && age == 12) sound(s,switch(kind) {
            case VOID_HEARTBEAT, REALITY_COLLAPSE, TREMOR -> PULSE;
            case INFERNAL_ERUPTION, LAVA_REVERSAL -> SoundEvents.LAVA_AMBIENT;
            case CRACK, NETHER_CEILING_FRACTURE -> CRUMBLE;
            case BLACK_RAIN -> RAIN;
            case VOID_FOG, WHISPER, SHADOW_INVASION, SOUL_ESCAPE -> WHISPER;
            case DRAGON_AFTERIMAGE -> SoundEvents.ENDER_DRAGON_GROWL;
            case VOID_THUNDERSTORM, DUST, HELLFIRE_STORM -> WIND_SOUND;

            default -> CHARGE;
        },at,.8,.89);
        if (strikeEvent(kind)) strikeCues(level, s, eye);
        cosmicCues(level, s, eye);
        terrainCues(level, s, eye);
        switch (kind) {
            case INFERNAL_ERUPTION, LAVA_REVERSAL -> {
                for (var tr:e.phenomenon().tracks()) {
                    int t = age-impact(tr);
                    if (t == -29) sound(s,HISS,tr.from(),.63,kind == Kind.LAVA_REVERSAL ? .72 : .93);
                    if (t == 0 && (!tr.hazardous() || lavaSource(level,tr.from()))) sound(s,VENT,tr.from(),.94,1.04);
                }
            }
            case WHISPER -> {
                for (int i=0;i<e.phenomenon().tracks().size();i++) {
                    var tr=e.phenomenon().tracks().get(i);
                    int t=age-tr.delay();
                    if ((t==8 || t==33) && s.noticed[i]<0 && eye.distanceToSqr(tr.from())<45*45
                            && clear(level,eye,tr.from().add(0,1.1,0)))
                        sound(s,t==8 ? WHISPER : sound("other_side"),tr.from(),t==8 ? .72 : .39,
                                .69 + .35*noise(s.seed,i+t));
                }
            }
            case BLACK_RAIN, HELLFIRE_STORM, DUST -> {
                if (age%68==45) sound(s,kind==Kind.BLACK_RAIN ? RAIN : WIND_SOUND,at,.72,.85);
            }
            case CRACK, VOID_SINGULARITY, DISTORTION, RESONANCE, SKY_PULSE -> {
                if (kind==Kind.CRACK && age==101 && Math.floorMod(s.seed,7)==0)
                    sound(s,sound("other_side"),eye.lerp(at,.4),.47,.79);
                if (kind==Kind.RESONANCE && (e.energyMask()&1)!=0 && age==36)
                    sound(s,sound("heart"),eye,.69,.85);
                if (kind == Kind.RESONANCE && level.getEntity(e.actorId()) instanceof LivingEntity actor) at = actor.position().add(0,1,0);
                if (kind==Kind.RESONANCE && (age==19 || age==77)) sound(s,ModSounds.SOVEREIGN_ARMOR_LOCK.get(),at,.62,.85);
            }
            default -> { }
        }
        if (kind == Kind.VOID_HEARTBEAT || kind==Kind.REALITY_COLLAPSE) {
            int beat = age-pulse(kind,e.duration())-(int)(horizontal(eye,at)/SPEED);
            if (beat==0 || beat==SECOND_BEAT) sound(s,PULSE,eye.lerp(at,.15),1,beat==0 ? .98 : .77);
        }
    }

    private static void strikeCues(ClientLevel level, State state, Vec3 eye) {
        var e = state.event;
        var kind = e.kind();
        for (int i = 0; i < e.phenomenon().tracks().size(); i++) {
            var track = e.phenomenon().tracks().get(i);
            int bit = 1 << i, t = (int)Math.floor(state.strikeAge(e, i, state.age));
            Vec3 pos = track.to().add(0, .17, 0);
            boolean gaze = kind == Kind.ABYSSAL_WATCHER;
            if (t == -40 && track.hazardous()) sound(state, CHARGE, pos, .55, 1.06);
            if (gaze && t >= -38 && t < 0 && t % 11 == 0)
                dedicated(level, state, Cue.GAZE_CHARGE, track.from(), track.to().subtract(track.from()), i);
            if (!e.phenomenon().fired(i)) continue;
            if ((state.played & bit) == 0 && t >= 0 && t <= 14) {
                state.played |= bit;
                state.echoAt[i] = state.age + (int)(eye.distanceTo(pos) / 17.15);
                if (track.hazardous()) {
                    if (!level.hasChunkAt(BlockPos.containing(track.to()))) continue;
                    var surface = StrikeSurface.at(level, track.to());
                    dedicated(level, state, surface.debris, pos, UP, i);
                    dedicated(level, state, surface.residue, pos, UP, i);
                    if (surface == StrikeSurface.WATER) dedicated(level, state, Cue.ELECTRIC_ARC, pos, UP, i);
                    dedicated(level, state, gaze ? Cue.GAZE_IMPACT : kind == Kind.CRACK ? Cue.RIFT_SHARDS : Cue.BOLT_SPARKS, pos, UP, i);
                } else {
                    dedicated(level, state, Cue.ELECTRIC_ARC, track.from().lerp(track.to(), .8),
                            track.to().subtract(track.from()), i);
                    if (!CovenantClientConfig.REALITY_REDUCED_FLASH.get())
                        dedicated(level, state, Cue.STORM_FLASH, track.from().lerp(track.to(), .5), UP, i);
                }
            }
            if ((state.played & bit) != 0 && (state.announced & bit) == 0 && state.age >= state.echoAt[i]) {
                state.announced |= bit;
                sound(state, gaze ? VENT : kind == Kind.CRACK ? CRUMBLE : THUNDER,
                        pos, track.hazardous() ? .96 : .63, .84 + noise(state.seed, i) * .23);
            }
        }
    }

    private static final Vec3 UP = new Vec3(0, 1, 0);

    private static void dedicated(ClientLevel level, State s, Cue cue, Vec3 pos, Vec3 dir, int lane) {
        if (level.hasChunkAt(BlockPos.containing(pos))) CombatBursts.play(cue, s, s.age * 16L + lane, pos, dir);
    }

    private static void cosmicCues(ClientLevel level, State s, Vec3 eye) {
        if (s.age % 12 != 4 || s.gain < .035) return;
        Effect e = s.event;
        double phase = (double)s.age / e.duration();
        Vec3 at = e.origin();
        switch (e.kind()) {
            case CRACK -> {
                if (phase > .2 && phase < .85) dedicated(level, s, Cue.REALITY_DUST, eye.add(0, 2.8, 0), UP, 0);
            }
            case BLACK_SUN, RETURN -> {
                var eclipse = CosmicSky.eclipse(level, eye, 0);
                if (eclipse != null && eclipse.cover() > .71) {
                    dedicated(level, s, Cue.CORONA_WISP, eye.add(0, 7, 0), UP, 0);
                    if (eclipse.stage() == 3 && !eclipse.lunar())
                        dedicated(level, s, Cue.SOLAR_PLASMA, eye.add(0, 13, 0), UP, 0);
                }
            }
            case DISTORTION -> dedicated(level, s, Cue.VOID_STREAM, at, UP, 0);
            case VOID_SINGULARITY -> {
                var offset = new Vec3(Math.cos(s.age * .09) * 10, 1.6, Math.sin(s.age * .09) * 10);
                dedicated(level, s, Cue.ACCRETION_DUST, at.add(offset), offset.reverse(), 0);
                dedicated(level, s, Cue.GRAVITY_STREAM, at.add(offset.scale(.62)), offset.reverse(), 0);
            }
            case DRAGON_AFTERIMAGE -> {
                Vec3 body = CosmicWorld.dragonPoint(at, phase);
                dedicated(level, s, Cue.SPECTRAL_TRAIL, body, CosmicWorld.dragonPoint(at, phase - .02).subtract(body), 0);
            }
            case REALITY_COLLAPSE, SKY_PULSE, VOID_HEARTBEAT -> {
                if (e.kind() == Kind.REALITY_COLLAPSE && phase < .52) {
                    dedicated(level, s, Cue.REALITY_FRAGMENT, at.add(0, 4, 0), UP, 0);
                }
                double wave = e.kind() == Kind.SKY_PULSE ? (phase - .28) * MAX_WAVE / .54
                        : (s.age - pulse(e.kind(), e.duration())) * SPEED;
                if (wave >= 0 && wave <= MAX_WAVE && Math.abs(horizontal(at, eye) - wave) < 27) {
                    var cell = eye.add(0, 1, 0);
                    double floor = floor(level, cell, 9);
                    if (Double.isFinite(floor)) dedicated(level, s, Cue.COLLAPSE_WAVE, new Vec3(cell.x, floor + .1, cell.z), UP, 0);
                }
            }
            default -> { }
        }
    }

    private static void notice(ClientLevel level, State s, Vec3 eye) {
        if (s.event.kind() != Kind.WHISPER) return;
        Vec3 look = new Vec3(Minecraft.getInstance().gameRenderer.getMainCamera().getLookVector());
        var tracks = s.event.phenomenon().tracks();
        for (int i=0; i<tracks.size(); i++) {
            var track = tracks.get(i);
            if (s.age < track.delay()+8 || s.noticed[i]>=0) continue;
            var head = track.from().add(0,1.43,0);
            if (look.dot(head.subtract(eye).normalize())>.962 && clear(level,eye,head)) s.noticed[i]=s.age;
        }
    }

    private static void debrisCues(ClientLevel level, State s, Vec3 eye) {
        for (var hit : s.event.phenomenon().contacts()) {
            long bit = 1L << hit.lane();
            boolean live = !s.event.phenomenon().preview() && s.event.elapsed() == hit.age();
            if ((s.debrisPlayed & bit) != 0 || s.age < hit.age() || !live && s.age-hit.age()>13
                    || hit.position().distanceToSqr(eye)>82*82 || !level.hasChunkAt(BlockPos.containing(hit.position()))) continue;
            s.debrisPlayed |= bit;
            FractureWeather.contact(level,s,hit);
            var normal = Vec3.atLowerCornerOf(hit.face().getNormal());
            var at = hit.position().add(normal.scale(.085));
            var material = StrikeSurface.at(level,BlockPos.containing(hit.position().subtract(normal.scale(.055))));
            boolean lava = molten(s.event.kind());
            boolean liquid = material == StrikeSurface.WATER || material == StrikeSurface.MAGMA;
            Cue burst = lava ? liquid ? Cue.LAVA_SPLASH : Cue.MAGMA_FRAGMENT : Cue.ROCK_CHIPS;
            dedicated(level,s,burst,at,normal,hit.lane());
            dedicated(level,s,lava ? liquid ? Cue.CORROSIVE_STEAM : Cue.EMBER_BURST : Cue.FRACTURE_DUST,at,normal,hit.lane());
            if (cooldown <= 0) {
                sound(s,lava ? liquid ? HISS : VENT : CRUMBLE,at,.75,.79+noise(s.seed,hit.lane())*.24);
                cooldown = 5;
            }
        }
    }

    private static void terrainCues(ClientLevel level, State s, Vec3 eye) {
        var e = s.event;
        if (s.gain < .032) return;
        var at = e.origin();
        int age = s.age;
        var dir = wind(s.seed,age,at);
        if (e.kind() == Kind.SHADOW_INVASION || e.kind() == Kind.SOUL_ESCAPE || e.kind() == Kind.WHISPER) {
            boolean soul = e.kind() == Kind.SOUL_ESCAPE, whisper = e.kind() == Kind.WHISPER;
            for (int i=0;i<e.phenomenon().tracks().size();i++) {
                var tr=e.phenomenon().tracks().get(i);
                int t=age-tr.delay();
                if (t<0 || t%11!=0 || whisper && s.noticed[i]>=0) continue;
                Vec3 here=whisper ? tr.from() : ghost(level,e.kind(),tr,s.seed,i,age);
                if (here == null || !clear(level,tr.from(),here)) continue;
                Cue cue = soul ? t > 101 || age > e.duration()-27 ? Cue.SOUL_DISSOLVE : t < 24 ? Cue.SOUL_FLAME : Cue.SOUL_TRAIL
                        : age > e.duration()-24 ? Cue.SHADOW_DISSOLVE : Cue.SHADOW_MIST;
                dedicated(level,s,cue,here,dir,i);
                if (soul && t==0 && i%3==0) sound(s,WHISPER,here,.49,.92+noise(s.seed,i)*.33);
            }
            return;
        }
        if (e.kind() == Kind.RESONANCE && level.getEntity(e.actorId()) instanceof Player player) {
            boolean offHand = player.getOffhandItem().has(com.bich.shenron.world.fracture.RelicComponents.SEAL.get());
            var hand = RelicHand.capturedPosition(player,offHand,0);
            if (hand == null) return;
            if (age % 15 == 4) dedicated(level,s,Cue.RELIC_ORBIT,hand,UP,0);
            if (age % 21 == 7) dedicated(level,s,Cue.ENERGY_ABSORB,hand.add(dir.scale(.25)),dir.reverse(),0);
            if (age == e.duration()/2) dedicated(level,s,Cue.RESONANCE_BURST,hand,UP,0);
            return;
        }
        if (age % 12 != 4) return;
        switch (e.kind()) {
            case TREMOR -> dedicated(level,s,Cue.TERRAIN_DUST,at.add(0,.22,0),UP,0);
            case DUST -> {
                Vec3 sample = at.add(dir.scale(-43 + 76*smooth(age/(double)e.duration(),0,.89))).add(0,2.1,0);
                dedicated(level,s,StrikeSurface.at(level,at)==StrikeSurface.SAND ? Cue.SAND_CLOUD : Cue.WIND_DEBRIS,sample,dir,0);
                if(e.phenomenon().realm()!=PhenomenonRules.Realm.OVERWORLD) dedicated(level,s,Cue.ASH_FALL,sample.add(0,3,0),dir,1);
            }
            case VOID_FOG -> {
                if (horizontal(at,eye)<=weatherRadius(PhenomenonRules.stage(e.energyMask()))+6) {
                    double y=floor(level,eye,8);
                    int stage=PhenomenonRules.stage(e.energyMask());
                    if (fogColumn(level,at,eye,y,stage)) {
                        Vec3 here=new Vec3(eye.x,y+.42,eye.z).add(dir.scale(2));
                        dedicated(level,s,Cue.GROUND_FOG,here,dir,0);
                        dedicated(level,s,Cue.FOG_TENDRIL,here.add(0,1.1,0),dir,1);
                    }
                }
            }
            case BLACK_RAIN -> {
                if (open(level,eye) && horizontal(eye,at)<weatherRadius(PhenomenonRules.stage(e.energyMask())))
                    dedicated(level,s,Cue.BLACK_DROPLET,eye.add(dir.scale(3)).add(0,5,0),UP.reverse(),0);
            }
            case INFERNAL_ERUPTION, LAVA_REVERSAL -> {
                int i=0;
                for (var tr:e.phenomenon().tracks()) {
                    int t=age-impact(tr);
                    if (lavaSource(level,tr.from()) && t>-36 && t<42) {
                        Cue cue=e.kind()==Kind.LAVA_REVERSAL && t>=0 ? Cue.MOLTEN_DROP : Cue.HEAT_SMOKE;
                        dedicated(level,s,cue,tr.from().add(0,.35,0),UP,i);
                    }
                    i++;
                }
            }
            case NETHER_CEILING_FRACTURE -> {
                int i=0;
                for (var tr:e.phenomenon().tracks()) {
                    if (age<impact(tr) && ceilingSource(level,tr.from()))
                        dedicated(level,s,Cue.CEILING_DUST,tr.from(),UP.reverse(),i);
                    i++;
                }
            }
            case HELLFIRE_STORM -> {
                dedicated(level,s,Cue.FIRE_TORNADO,vortex(at,s.seed,age,2.4),UP,0);
                dedicated(level,s,Cue.FLAME_TRAIL,vortex(at,s.seed,age,4.8),UP,1);
            }
            default -> { }
        }
    }

    static void rainContact(ClientLevel level, State s, Vec3 at, Vec3 eye, StrikeSurface material) {
        if (cooldown > 0 || eye.distanceToSqr(at)>132 || !level.hasChunkAt(BlockPos.containing(at))) return;
        var cue = switch(material) {
            case WATER -> Cue.SURFACE_RIPPLE;
            case ROCK, METAL, MAGMA, OBSIDIAN -> Cue.CORROSIVE_STEAM;
            default -> Cue.RAIN_SPLASH;
        };
        dedicated(level,s,cue,at,UP,0);
        sound(s,material == StrikeSurface.WATER ? SoundEvents.GENERIC_SPLASH : HISS,at,.31,1.18);
        cooldown=7;
    }

    private static void sound(State s, SoundEvent sound, Vec3 at, double gain, double pitch) {
        if (VOICES.size() >= 8 || CovenantClientConfig.REALITY_VOLUME.get() <= 0 || s.gain < .02) return;
        var mc = Minecraft.getInstance();
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        var voice = new Voice(s,sound,at,clear(mc.level,at,eye) ? gain : gain*.46,pitch);
        mc.getSoundManager().play(voice);
        VOICES.add(voice);
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        final State owner;
        final long started;
        final double gain;
        Voice(State owner, SoundEvent sound, Vec3 at, double gain, double pitch) {
            super(sound,SoundSource.AMBIENT,RANDOM);
            this.owner=owner;
            this.started=owner.seen;
            this.gain=gain;
            this.pitch=(float)pitch;
            x=at.x; y=at.y; z=at.z;
            tick();
        }
        @Override public void tick() {
            volume=(float)(gain*owner.gain*CovenantClientConfig.REALITY_VOLUME.get());
            if (owner.retired || volume<.001) stop();
        }
    }

    static void stop(Minecraft mc) {
        FractureLens.close();
        ACTIVE.values().forEach(State::retire);
        ACTIVE.clear();
        for (var voice : VOICES) mc.getSoundManager().stop(voice);
        VOICES.clear();
        FractureWeather.clear();
        lastTick=Long.MIN_VALUE;
        density=1;
        cooldown=0;
    }
}
