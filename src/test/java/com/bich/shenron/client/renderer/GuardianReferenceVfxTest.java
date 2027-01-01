package com.bich.shenron.client.renderer;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class GuardianReferenceVfxTest {
    @Test void everyCombatPresetUsesItsBossPresentation() throws Exception {
        var path = Path.of("src/main/resources/assets/shenronvoid/vfx/library/presets/guardian.json");
        try (var reader = Files.newBufferedReader(path)) {
            var presets = JsonParser.parseReader(reader).getAsJsonObject();
            for (var preset : presets.keySet()) {
                if (!preset.startsWith("abyssal_") && !preset.startsWith("destruction_") && !preset.startsWith("eternity_"))
                    continue;
                var look = GuardianReferenceVfx.look("guardian/" + preset);
                assertNotNull(look, preset);
                assertEquals(switch (preset.substring(0, preset.indexOf('_'))) {
                    case "abyssal" -> GuardianReferenceVfx.Style.SCULK;
                    case "destruction" -> GuardianReferenceVfx.Style.WITHER;
                    default -> GuardianReferenceVfx.Style.DRAGON;
                }, look.style(), preset);
            }
        }
    }

    @Test void domainAmbientUsesBossStyleAndKeepsAuthoredHazardBounds() {
        assertEquals(GuardianReferenceVfx.Shape.CORE, GuardianReferenceVfx.look("domain/destruction_aura").shape());
        assertEquals(GuardianReferenceVfx.Style.DRAGON, GuardianReferenceVfx.look("domain/eternity_air").style());
        assertNull(GuardianReferenceVfx.look("domain/abyssal_warning"));
        assertNull(GuardianReferenceVfx.look("gateway/shroud"));
        assertNull(GuardianReferenceVfx.look("relic/silver_core"));
    }
}
