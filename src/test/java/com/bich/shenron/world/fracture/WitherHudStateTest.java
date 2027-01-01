package com.bich.shenron.world.fracture;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class WitherHudStateTest {
    @Test void packedLegionStateHandlesMaximaAndClears() {
        for (int cap : new int[]{10, 20, 30, 36}) {
            var state = new GuardianAppearance.Legion(cap - 1, cap, cap, cap - 2);
            assertEquals(state, GuardianAppearance.Legion.decode(state.encode()));
        }
        assertEquals(new GuardianAppearance.Legion(0, 0, 0, 0), GuardianAppearance.Legion.decode(0));
    }

    @Test void everyNewSkillHasBothHudTranslations() throws Exception {
        for (String language : new String[]{"en_us", "vi_vn"}) {
            try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                    "/assets/shenronvoid/lang/" + language + ".json"), StandardCharsets.UTF_8)) {
                var labels = JsonParser.parseReader(reader).getAsJsonObject();
                for (var attack : GuardianAttack.values()) {
                    if (!attack.witherTechnique()) continue;
                    String id = "hud.shenronvoid.wither." + attack.name().toLowerCase(Locale.ROOT);
                    assertTrue(labels.has(id), language + " " + id);
                    assertTrue(labels.get(id).getAsString().length() < 24, id);
                }
            }
        }
    }
}
