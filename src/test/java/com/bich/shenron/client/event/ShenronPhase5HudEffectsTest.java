package com.bich.shenron.client.event;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ShenronPhase5HudEffectsTest {
    private static ShenronPhase5HudEffects.State state() {
        var state = new ShenronPhase5HudEffects.State(new UUID(17, 31), 7);
        sample(state, 1, 1, false, false, false, 0, 0);
        return state;
    }

    private static void sample(ShenronPhase5HudEffects.State s, float hp, float armor,
                               boolean ritual, boolean rage, boolean death, float progress, double now) {
        s.observe(hp, armor, ritual, rage, death, progress, now);
        s.advance(now);
    }

    @Test void unchangedNetworkSamplesNeverRestartDamageImpactOrShatter() {
        var s = state();
        sample(s, .8F, .6F, false, false, false, 0, .1);
        assertEquals(.1, s.damageAt);
        assertEquals(.1, s.impactAt);
        float largeHit = s.damageStrength;
        for (int frame = 1; frame <= 144; frame++)
            sample(s, .8F, .6F, false, false, false, 0, .1 + frame / 144.0);
        assertEquals(.1, s.damageAt);
        assertEquals(.1, s.impactAt);
        assertEquals(0, s.envelope(s.damageAt, .28));
        assertEquals(0, s.envelope(s.impactAt, .25));
        sample(s, .79F, 0, false, false, false, 0, 1.2);
        assertTrue(s.damageStrength < largeHit);
        assertEquals(1.2, s.shatterAt);
        for (int frame = 1; frame <= 144; frame++)
            sample(s, .79F, 0, false, false, false, 0, 1.2 + frame / 144.0);
        assertEquals(1.2, s.shatterAt);
        assertEquals(0, s.envelope(s.shatterAt, .8));
        sample(s, .79F, .2F, false, false, false, 0, 2.3);
        sample(s, .79F, 0, false, false, false, 0, 2.4);
        assertEquals(2.4, s.shatterAt, "each genuinely restored shield can break once again");
    }

    @Test void rebirthExtendsOnlyTheRestoredIntervalWithoutRestartingEachPacket() {
        var s = state();
        sample(s, 1, 0, false, false, false, 0, .1);
        sample(s, 1, .1F, false, false, false, 0, .2);
        assertEquals(.2, s.rebirthAt);
        assertEquals(0, s.rebirthFrom);
        sample(s, 1, .2F, false, false, false, 0, .25);
        assertEquals(.2, s.rebirthAt);
        assertEquals(.2F, s.rebirthTo);
        sample(s, 1, .3F, false, false, false, 0, .6);
        assertEquals(.6, s.rebirthAt);
        assertEquals(.2F, s.rebirthFrom);
        assertEquals(.3F, s.rebirthTo);
    }

    @Test void awakeningAndRageBoundariesDoNotMasqueradeAsDamage() {
        var s = state();
        sample(s, .0002F, 0, true, false, false, 0, .1);
        assertEquals(-100, s.damageAt);
        assertEquals(-100, s.shatterAt);
        assertEquals(.25F, s.intensity());
        for (int tick = 0; tick <= 400; tick++) {
            float hp = Math.max(1F / 6400, tick / 400F);
            sample(s, hp, 0, tick < 400, false, false, 0, 1 + tick / 20.0);
            assertEquals(hp, s.health, "presentation never writes or extrapolates HP");
        }
        sample(s, 1, 1, false, false, false, 0, 21.1);
        sample(s, 1F / 6400, 1, false, true, false, 0, 21.2);
        assertEquals(-100, s.damageAt);
        assertEquals(21.2, s.rageAt);
        for (int tick = 0; tick < 900; tick++) {
            sample(s, tick / 900F, 1, false, true, false, tick / 900F, 21.2 + tick / 20.0);
            assertEquals(21.2, s.rageAt, "Rage entry burst fires once");
            assertTrue(s.particleCount() <= 14);
        }
        sample(s, 1, 1, false, true, true, 1, 67);
        assertFalse(s.rage, "death wins even with a stale Rage bit");
        assertEquals(67, s.deathAt);
        assertEquals(0, s.particleCount());
        assertEquals(0, s.intensity());
        sample(s, 1, 1, false, false, true, 1, 67.5);
        assertEquals(67, s.deathAt);
        assertEquals(0, s.envelope(s.deathAt, .4));
    }

    @Test void criticalThresholdsAndLateTrackingAreStable() {
        var s = state();
        sample(s, .3F, 1, false, false, false, 0, .1);
        assertEquals(.25F, s.intensity());
        sample(s, .299F, 1, false, false, false, 0, .2);
        assertEquals(.65F, s.intensity());
        sample(s, .149F, 1, false, false, false, 0, .3);
        assertEquals(.65F, s.intensity());
        var late = new ShenronPhase5HudEffects.State(UUID.randomUUID(), 13);
        sample(late, .2F, 0, false, true, false, .75F, 100);
        assertEquals(-100, late.damageAt);
        assertEquals(-100, late.shatterAt);
        assertEquals(-100, late.rageAt, "late join doesn't replay a past entry event");
        assertEquals(1, late.intensity());
    }

    @Test void bossesAndWorldsNeverShareEventHistory() {
        var registry = new ShenronPhase5HudEffects.Registry();
        Object world = new Object(); registry.world(world);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var first = registry.get(a, 1); var second = registry.get(b, 2);
        sample(first, 1, 1, false, false, false, 0, 0);
        sample(second, 1, 1, false, false, false, 0, 0);
        sample(first, .5F, 0, false, false, false, 0, .1);
        assertEquals(-100, second.damageAt);
        assertEquals(-100, second.shatterAt);
        assertSame(first, registry.get(a, 1));
        registry.world(world); assertEquals(2, registry.entries.size());
        registry.world(new Object()); assertTrue(registry.entries.isEmpty());
        assertNotSame(first, registry.get(a, 1));
        registry.world(null); assertTrue(registry.entries.isEmpty());
    }

    @Test void particleMotionMatchesFrameRatesAndPausesWithoutBacklog() {
        var low = state(); var high = state();
        sample(low, 1, 0, false, false, false, 0, .1);
        sample(high, 1, 0, false, false, false, 0, .1);
        // Fixed-speed fragments use elapsed client time, not a per-frame increment.
        for (int i = 1; i <= 30; i++) low.advance(.1 + i / 60.0);
        for (int i = 1; i <= 144; i++) high.advance(.1 + i / 288.0);
        for (int i = 0; i < 14; i++) if (low.shard[i] && low.life[i] > 0) {
            assertEquals(low.px[i], high.px[i], .0001F);
            assertEquals(low.py[i], high.py[i], .0001F);
        }
        float[] paused = low.py.clone();
        int count = low.particleCount();
        for (int i = 0; i < 144; i++) low.advance(.6);
        assertArrayEquals(paused, low.py);
        assertEquals(count, low.particleCount());
        low.advance(100);
        assertEquals(1, low.particleCount(), "a long hidden interval emits no accumulated backlog");
        low.advance(Double.NaN); assertTrue(Double.isFinite(low.time));
    }

    @Test void effectHighlightsStayWithinActualFillAtDifferentHudWidths() {
        for (int width : new int[]{1, 8, 92, 184}) {
            assertEquals(10, ShenronPhase5HudEffects.fillEnd(10, 10 + width, 0));
            assertEquals(10 + width, ShenronPhase5HudEffects.fillEnd(10, 10 + width, 1));
            for (int percent = 0; percent <= 100; percent++) {
                float actual = percent / 100F;
                int end = ShenronPhase5HudEffects.fillEnd(10, 10 + width, actual);
                assertTrue(end >= 10 && end <= 10 + width * actual);
            }
        }
    }
}
