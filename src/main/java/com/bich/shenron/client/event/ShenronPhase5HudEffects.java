package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static com.bich.shenron.client.event.ShenronPhase3HudEffects.mix;
import static com.bich.shenron.client.event.ShenronPhase3HudEffects.pixelLine;

/** Decorations only. The existing renderer retains sole ownership of HP, armor and layout. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronPhase5HudEffects {
    private static final Registry STATES = new Registry();
    private ShenronPhase5HudEffects() { }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { STATES.world(null); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        STATES.world(mc.level);
        if (mc.level == null) return;
        var iterator = STATES.entries.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            State state = entry.getValue();
            var entity = mc.level.getEntity(state.entityId);
            if (!(entity instanceof ShenronBossEntity boss) || !entry.getKey().equals(boss.getUUID())
                    || !boss.isPhase5() || boss.isRemoved()
                    || mc.level.getGameTime() / 20.0 - state.lastSeen > 2.0) iterator.remove();
        }
    }

    static void render(GuiGraphics g, ShenronBossEntity boss, int x, int y, int width, int height,
                       int left, int right, int top, int bottom,
                       int armorLeft, int armorRight, int armorY, int runeX,
                       float displayedHealth, float displayedArmor, float partial) {
        if (width < 32 || right <= left || height < 12) return;
        var mc = Minecraft.getInstance();
        STATES.world(mc.level);
        double now = (boss.level().getGameTime() + (mc.isPaused() ? 0 : unit(partial))) / 20.0;
        State state = STATES.get(boss.getUUID(), boss.getId());
        boolean death = boss.isDeathCharging() || boss.isDeathLanding() || boss.isDeathCinematic();
        state.observe(ratio(boss.getHealth(), boss.getMaxHealth()), ratio(boss.getShield(), boss.getMaxShield()),
                boss.isPhaseFiveAwakening(), boss.isFinalRage(), death,
                boss.getFinalRageTicks() / (float) com.bich.shenron.combat.RealityRules.RAGE_TICKS, now);
        state.advance(now);
        int hpEnd = fillEnd(left, right, Math.min(unit(displayedHealth), state.health));
        int armorEnd = fillEnd(armorLeft, armorRight, Math.min(unit(displayedArmor), state.armor));
        int rgb = state.rage ? 0xED62C7 : 0xCDBBFF;
        float strength = state.intensity();

        // All new effects stay inside this bar's artwork and below the title's baseline.
        // No pose, blend, shader, texture or base fill state is changed here.
        g.enableScissor(x, Math.max(0, y + 11), x + width, y + height);
        try {
            if (death) {
                edgePulse(g, left, right, top, bottom, state.envelope(state.deathAt, .40), 0xD76BCB);
                return; // No Rage heartbeat, particles or lightning survive the closing pulse.
            }
            heartbeat(g, state, left, right, top, bottom, state.time, rgb, strength);
            lightning(g, state, left, right, top, bottom, state.time, rgb, strength);
            if (state.ritual) {
                float t = boss.getCinematicTicks(partial);
                awakening(g, left, right, top, bottom, t);
            }
            float hit = state.envelope(state.damageAt, .28) * state.damageStrength;
            if (hit > 0) {
                // Highlight only remaining real HP; rays sit outside the fill track.
                if (hpEnd > left && bottom > top) {
                    g.enableScissor(left, top, hpEnd, bottom);
                    try { sweep(g, left, hpEnd, top, hpEnd - 1, 5, hit * .7F, 0xFFE4F6); }
                    finally { g.disableScissor(); }
                }
                int tip = Math.max(left, hpEnd - 1);
                for (int i = -1; i <= 1; i++)
                    pixelLine(g, tip, top - 1, tip + i * 4, top - 2 - (i == 0 ? 2 : 1), color(hit * .7F, 0xFFD4EE));
            }
            armor(g, state, armorLeft, armorEnd, armorRight, armorY, runeX);
            edgePulse(g, left, right, top, bottom, state.envelope(state.rageAt, .45), 0xF069C7);
            particles(g, state, left, right, top, bottom, runeX, armorY);
        } finally { g.disableScissor(); }
    }

    private static void heartbeat(GuiGraphics g, State s, int left, int right, int top, int bottom,
                                  double now, int rgb, float strength) {
        double period = s.rage ? .55 : !s.ritual && s.health < .30F ? 1.10 : 2.35;
        double phase = fract(now / period + s.offset);
        // A pair of smooth waves, separated by 18% of the cycle, travels along both rims.
        for (int beat = 0; beat < 2; beat++) {
            double travel = phase - beat * .18;
            if (travel < 0 || travel > .65) continue;
            float fade = (float) Math.sin(Math.PI * travel / .65);
            int center = left + (int) ((right - left) * travel / .65);
            float instability = s.health < .15F && !s.ritual
                    ? .82F + .18F * (float) Math.sin(now * 29 + s.offset * 13) : 1;
            sweep(g, left, right, top - 2, center, 6, strength * fade * instability * .65F, rgb);
            sweep(g, left, right, bottom, right - (center - left), 5, strength * fade * .45F, 0xE9DEFF);
        }
    }

    private static void lightning(GuiGraphics g, State s, int left, int right, int top, int bottom,
                                  double now, int rgb, float strength) {
        long slot = (long) Math.floor(now / .58);
        for (int side = 0; side < 2; side++) {
            int seed = mix((int) slot ^ s.seed ^ side * 719);
            if (Math.floorMod(seed, 100) >= strength * 85) continue;
            double age = now - slot * .58 - ((seed >>> 9) & 7) * .025;
            if (age < 0 || age > .18) continue;
            float fade = (float) Math.sin(Math.PI * age / .18);
            int start = left + Math.floorMod(seed >>> 12, Math.max(1, right - left - 18));
            // Lower arcs use the exterior of the armor rail, never the empty HP/armor tracks.
            int baseY = side == 0 ? top - 3 : bottom + 4;
            int px = start, py = baseY;
            for (int part = 0; part < 4; part++) {
                int nx = Math.min(right - 1, px + 3 + (mix(seed + part) & 3));
                int ny = baseY + (mix(seed ^ (part * 73)) & 1);
                pixelLine(g, px, py, nx, ny, color(fade * strength * .85F, rgb));
                px = nx; py = ny;
            }
            // A short hooked arc follows the outer Gothic horn, within the original footprint.
            int tip = side == 0 ? left - 6 : right + 5;
            int dir = side == 0 ? -1 : 1;
            pixelLine(g, tip, bottom + 2, tip + dir * 3, top - 2, color(fade * strength * .55F, rgb));
            pixelLine(g, tip + dir * 3, top - 2, tip, top - 6, color(fade * strength * .55F, rgb));
        }
    }

    private static void awakening(GuiGraphics g, int left, int right, int top, int bottom, float tick) {
        float progress = unit(tick / 400F);
        double cycle = fract(tick / 48.0);
        int mid = (left + right) / 2;
        int travel = (int) ((mid - left) * cycle);
        float alpha = (.12F + .25F * progress) * (float) Math.sin(Math.PI * cycle);
        sweep(g, left, right, top - 2, left + travel, 5, alpha, 0xD9CCFF);
        sweep(g, left, right, bottom, right - travel, 5, alpha, 0xD9CCFF);
        float finish = tick < 380 ? 0 : (float) Math.sin(Math.PI * unit((tick - 380) / 20F));
        edgePulse(g, left, right, top, bottom, finish * .75F, 0xEFE6FF);
    }

    private static void armor(GuiGraphics g, State s, int left, int end, int right, int y, int runeX) {
        float impact = s.envelope(s.impactAt, .25) * s.impactStrength;
        float rebirth = s.envelope(s.rebirthAt, .28);
        if (end > left && (impact > 0 || rebirth > 0)) {
            g.enableScissor(left, y, end, y + 1);
            try {
                if (impact > 0) {
                    float travel = unit((float) ((s.time - s.impactAt) / .25));
                    sweep(g, left, end, y, left + (int) ((end - left) * travel), 7, impact * .8F, 0xC6FFFF);
                }
                if (rebirth > 0) {
                    int start = fillEnd(left, right, s.rebirthFrom);
                    int restoredEnd = Math.min(end, fillEnd(left, right, s.rebirthTo));
                    int center = start + (int) ((restoredEnd - start) * unit((float) ((s.time - s.rebirthAt) / .28)));
                    sweep(g, start, restoredEnd, y, center, 4, rebirth * .7F, 0xBEFFFF);
                }
            } finally { g.disableScissor(); }
        }
        float shatter = s.envelope(s.shatterAt, .80);
        float rune = Math.max(shatter, Math.max(impact, rebirth));
        if (rune > 0) ShenronHealthBarOverlay.drawArmorRune(g, runeX, y, Math.round(220 * rune));
        if (shatter > 0) {
            // Broken armor stays black. Only exterior branches and a rune flash remain.
            for (int i = 0; i < 3; i++) {
                int px = runeX + 3 + i * 5;
                pixelLine(g, px, y + 2, px + 3, y + 4 + (i & 1), color(shatter * .65F, 0x71EFFF));
                pixelLine(g, px + 3, y + 4 + (i & 1), px + 5, y + 2, color(shatter * .45F, 0xCDFFFF));
            }
        }
    }

    private static void particles(GuiGraphics g, State s, int left, int right, int top, int bottom,
                                   int runeX, int armorY) {
        for (int i = 0; i < State.PARTICLE_LIMIT; i++) {
            if (s.life[i] <= 0) continue;
            double age = s.time - s.born[i];
            float fade = (float) Math.sin(Math.PI * unit((float) (age / s.life[i])));
            int px, py, rgb;
            if (s.shard[i]) {
                px = runeX + Math.round(s.px[i]); py = armorY + 2 + Math.round(Math.abs(s.py[i])); rgb = 0x8CF6FF;
            } else {
                px = left + Math.round((right - left) * s.px[i]);
                py = bottom + 4 + Math.round(s.py[i]); rgb = s.rage ? 0xE56BBD : 0xE69AF6;
                // Keep motes on the exterior; no pixel can impersonate remaining HP.
                if (py <= bottom + 1) py = top - 3 - (bottom + 2 - py);
            }
            g.fill(px, py, px + 1, py + 1, color(fade * (s.shard[i] ? .85F : .45F + s.intensity() * .25F), rgb));
        }
    }

    private static void edgePulse(GuiGraphics g, int left, int right, int top, int bottom, float pulse, int rgb) {
        if (pulse <= 0) return;
        int mid = (left + right) / 2;
        for (int i = 0; i < 8; i++) {
            float falloff = 1 - i / 8F;
            int offset = Math.round((right - left) * (1 - pulse) * .5F) - i;
            int a = mid - offset, b = mid + offset;
            if (a >= left && a < right) g.fill(a, top - 2, a + 1, top - 1, color(pulse * falloff, rgb));
            if (b >= left && b < right) g.fill(b, bottom, b + 1, bottom + 1, color(pulse * falloff, rgb));
        }
    }

    private static void sweep(GuiGraphics g, int left, int right, int y, int center, int radius, float alpha, int rgb) {
        for (int d = -radius; d <= radius; d++) {
            int px = center + d;
            if (px >= left && px < right) g.fill(px, y, px + 1, y + 1,
                    color(alpha * (1 - Math.abs(d) / (float) (radius + 1)), rgb));
        }
    }

    static int fillEnd(int left, int right, float progress) { return left + (int) Math.floor(Math.max(0, right - left) * unit(progress)); }
    private static int color(float alpha, int rgb) { return (Math.round(unit(alpha) * 255) << 24) | rgb; }
    private static float ratio(float current, float maximum) { return maximum > 0 ? unit(current / maximum) : 0; }
    private static float unit(float value) { return Float.isFinite(value) ? Math.clamp(value, 0F, 1F) : 0; }
    private static double fract(double value) { return value - Math.floor(value); }

    /** No Minecraft dependencies in the state machine; all events use raw synchronized samples. */
    static final class State {
        // With two existing HP twinkles and four existing break shards: at most 20 motes.
        static final int PARTICLE_LIMIT = 14;
        final int seed;
        final double offset;
        int entityId;
        float health, armor, rageProgress, damageStrength, impactStrength, rebirthFrom, rebirthTo;
        boolean initialized, ritual, rage, death, rageSeen, deathSeen;
        double time, lastSeen, previousTime, nextEmber;
        double damageAt = -100, impactAt = -100, shatterAt = -100, rebirthAt = -100, rageAt = -100, deathAt = -100;
        final float[] px = new float[PARTICLE_LIMIT], py = new float[PARTICLE_LIMIT];
        final float[] vx = new float[PARTICLE_LIMIT], vy = new float[PARTICLE_LIMIT];
        final double[] born = new double[PARTICLE_LIMIT], life = new double[PARTICLE_LIMIT];
        final boolean[] shard = new boolean[PARTICLE_LIMIT];
        int sequence;

        State(UUID id, int entityId) {
            this.entityId = entityId;
            seed = id.hashCode(); offset = (seed & 1023) / 1024.0;
        }

        void observe(float hp, float shield, boolean ritual, boolean rage, boolean death, float rageProgress, double now) {
            if (!Double.isFinite(now)) return;
            time = Math.max(time, now);
            hp = unit(hp); shield = unit(shield); rage &= !death;
            if (!initialized) {
                initialized = true; previousTime = time; nextEmber = time;
                rageSeen = rage; deathSeen = death;
            } else {
                boolean combat = !ritual && !death && !this.ritual && !this.death && this.rage == rage;
                float loss = health - hp, armorLoss = armor - shield;
                if (combat && loss > .000001F) {
                    damageAt = time; damageStrength = Math.clamp((float) Math.sqrt(loss) * 3, .08F, 1F);
                }
                if (combat && armorLoss > .000001F) {
                    impactAt = time; impactStrength = Math.clamp(armorLoss * 7, .15F, 1F);
                    if (armor > 0 && shield == 0) {
                        shatterAt = time;
                        for (int i = 0; i < 8; i++) spawn(true, time);
                    }
                }
                if (!ritual && !death && shield > armor + .000001F) {
                    // Extend an in-flight sweep instead of restarting it for every regen packet.
                    if (time - rebirthAt >= .28) { rebirthAt = time; rebirthFrom = armor; }
                    rebirthTo = shield;
                }
                if (rage && !rageSeen) {
                    rageSeen = true; rageAt = time;
                    for (int i = 0; i < 6; i++) spawn(false, time);
                }
                if (death && rageSeen && !deathSeen) { deathAt = time; deathSeen = true; }
            }
            if (death) {
                java.util.Arrays.fill(life, 0);
                damageAt = impactAt = shatterAt = rebirthAt = rageAt = -100;
            }
            this.health = hp; this.armor = shield; this.ritual = ritual;
            this.rage = rage; this.death = death; this.rageProgress = unit(rageProgress); lastSeen = time;
        }

        void advance(double now) {
            if (!initialized || !Double.isFinite(now)) return;
            time = Math.max(time, now);
            double dt = time - previousTime;
            previousTime = time;
            for (int i = 0; i < PARTICLE_LIMIT; i++) if (life[i] > 0) {
                if (time - born[i] >= life[i]) { life[i] = 0; continue; }
                float lived = (float) Math.min(dt, Math.max(0, time - born[i]));
                px[i] += vx[i] * lived; py[i] += vy[i] * lived;
            }
            if (!death && time >= nextEmber) {
                spawn(false, time); // No backlog after a hidden HUD or stalled frame.
                nextEmber = time + (rage ? .14 - .06 * rageProgress : ritual ? .35 : .65);
            }
        }

        private void spawn(boolean broken, double now) {
            for (int i = 0; i < PARTICLE_LIMIT; i++) if (life[i] <= 0 || now - born[i] >= life[i]) {
                int random = mix(seed + ++sequence * 313);
                shard[i] = broken; born[i] = now; life[i] = broken ? .8 : .8 + ((random >>> 8) & 7) * .07;
                px[i] = broken ? 0 : ((random >>> 4) & 1023) / 1023F;
                py[i] = 0;
                vx[i] = broken ? ((random & 15) - 7) * 1.7F : ((random & 7) - 3) * .004F;
                vy[i] = broken ? 2 + ((random >>> 16) & 7) : -2 - ((random >>> 16) & 3);
                return;
            }
        }

        float intensity() { return death ? 0 : rage ? 1 : !ritual && health < .30F ? .65F : .25F; }
        float envelope(double start, double duration) {
            double age = (time - start) / duration;
            return age < 0 || age >= 1 ? 0 : (float) (Math.sin(Math.PI * Math.min(1, age * 5) / 2) * (1 - age) * (1 - age));
        }
        int particleCount() { int count = 0; for (double duration : life) if (duration > 0) count++; return count; }
    }

    static final class Registry {
        final Map<UUID, State> entries = new HashMap<>();
        private Object world;
        void world(Object next) { if (next != world) { entries.clear(); world = next; } }
        State get(UUID id, int entityId) {
            State state = entries.get(id);
            if (state == null) { state = new State(id, entityId); entries.put(id, state); }
            state.entityId = entityId;
            return state;
        }
    }
}
