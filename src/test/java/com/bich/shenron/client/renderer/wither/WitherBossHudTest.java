package com.bich.shenron.client.renderer.wither;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WitherBossHudTest {
    @Test
    void onlyTheAwakenedBossCanClaimItsSynchronizedBar() {
        var vanilla = new UUID(1, 1);
        var awakened = new UUID(1, 2);
        assertFalse(WitherBossHud.ownsBar(-1, vanilla, vanilla));
        assertFalse(WitherBossHud.ownsBar(30, null, awakened));
        assertFalse(WitherBossHud.ownsBar(30, awakened, vanilla));
        assertTrue(WitherBossHud.ownsBar(30, awakened, awakened));
    }
}
