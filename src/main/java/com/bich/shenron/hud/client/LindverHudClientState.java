package com.bich.shenron.hud.client;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.ShenronPhase5HudEffects;
import com.bich.shenron.hud.LindverHudSyncPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import static com.bich.shenron.hud.LindverHudSyncPayload.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverHudClientState {
    public static final class State {
        public LindverHudSyncPayload sample;
        public final LindverTitleAnimation titleAnimation = new LindverTitleAnimation();
        public final LindverHudParticles particles = new LindverHudParticles();
        public LindverHudMotion motion;
        public final int seed;
        private float partial;
        private long lastSeenTick;
        private double lastFrame;
        private double phaseEntry = Double.NEGATIVE_INFINITY;
        private State(LindverHudSyncPayload p) { seed = p.ownerId().hashCode(); }

        private void acceptSample(LindverHudSyncPayload p, long tick) {
            if (sample != null && (sample.phase() != p.phase() || sample.has(GLASS) != p.has(GLASS)))
                phaseEntry = lastFrame;
            boolean reset = sample == null || sample.phase() != p.phase()
                    || ((sample.flags() ^ p.flags()) & (CINEMATIC | FINAL | DEATH | GLASS)) != 0;
            if (reset || sample.clock() != p.clock() || sample.laserPhase() != p.laserPhase()) partial = 0;
            if (reset) {
                motion = new LindverHudMotion(p.hp(), p.armor(), seed);
                // A late join starts at the current color, without a false Rage entry flash.
                if (sample == null && p.has(FINAL | VOID_RAGE)) motion.rage = 1;
                particles.reset();
            } else if (!p.has(CINEMATIC | FINAL | DEATH)) {
                motion.observe(p.hp(), p.armor());
            }
            if (p.has(COMPLETED) && sample != null && sample.laserPhase() == 2) motion.recovery = 1;
            if (p.laserPhase() != 0) motion.recovery = 0;
            sample = p;
            lastSeenTick = tick;
        }

        public void frame(float fraction) {
            boolean paused = Minecraft.getInstance().isPaused();
            double now = titleAnimation.advance(System.nanoTime(), paused);
            float dt = (float)(now-lastFrame);
            lastFrame = now;
            // A held server sample (temporal pause, WAIT or packet jitter) must never rewind.
            if (!paused) partial = Math.max(partial, LindverHudMotion.clamp(fraction));
            float charge = sample.has(CAST) ? .22f+.78f*HudTiming.smooth(0,100,clock()) : 0;
            motion.advance(dt, sample.has(VOID_RAGE), sample.has(FINAL), charge, sample.phase());
        }
        public float clock() { return sample.clock()+partial; }
        public float phaseLight() { return BossHudStyle.phaseGlow((lastFrame - phaseEntry) * 20); }
        public boolean ritual() { return sample.phase()==5 && sample.has(CINEMATIC); }
    }

    private static final Map<UUID, State> BARS = new HashMap<>();
    private static final Map<UUID, UUID> ACTIVE = new HashMap<>();
    private static Object lastLevel;
    private LindverHudClientState() {}

    private static void world(Object level) {
        if (level == lastLevel) return;
        BARS.clear(); ACTIVE.clear(); lastLevel = level;
        ShenronPhase5HudEffects.world(level);
    }
    private static void forget(UUID id) {
        State old = BARS.remove(id);
        if (old != null) ACTIVE.remove(old.sample.ownerId(), id);
        ShenronPhase5HudEffects.remove(id);
    }
    public static void accept(LindverHudSyncPayload p) {
        var level = Minecraft.getInstance().level;
        world(level);
        if (!p.visible()) { forget(p.barId()); return; }
        if (level == null) return;
        UUID current = ACTIVE.get(p.ownerId());
        if (current != null && !current.equals(p.barId())) {
            State previous = BARS.get(current);
            // A final Lindver armor packet cannot reclaim a rebirth already in progress.
            if (previous != null && previous.sample.phase()==5 && p.has(GLASS)) return;
            forget(current);
        }
        ACTIVE.put(p.ownerId(), p.barId());
        State state = BARS.get(p.barId());
        if (state == null) { state = new State(p); BARS.put(p.barId(), state); }
        state.acceptSample(p, level.getGameTime());
    }
    public static State get(UUID id) { world(Minecraft.getInstance().level); return BARS.get(id); }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { world(null); }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        world(level);
        if (level == null || BARS.isEmpty()) return;
        long now = level.getGameTime();
        var it = BARS.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            State s = entry.getValue();
            if (now-s.lastSeenTick > 160 || now < s.lastSeenTick) {
                ACTIVE.remove(s.sample.ownerId(), entry.getKey());
                ShenronPhase5HudEffects.remove(entry.getKey());
                it.remove();
            }
        }
    }
}
