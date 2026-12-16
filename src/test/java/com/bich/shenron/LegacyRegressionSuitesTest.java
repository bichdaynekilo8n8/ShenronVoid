package com.bich.shenron;

import com.bich.shenron.combat.*;
import com.bich.shenron.hud.LindverHudMotionRegression;
import com.bich.shenron.temporal.TemporalClockTest;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.DynamicTest.dynamicTest;

/** Run the fourteen pre-existing main()-based regression classes during Gradle test. */
class LegacyRegressionSuitesTest {
    @TestFactory
    Stream<DynamicTest> legacyRegressionMains() {
        Map<String, Runnable> regressions = new LinkedHashMap<>();
        regressions.put("EternityRegression", () -> com.bich.shenron.reborn.monster.ai.EternityRegression.main());
        regressions.put("ShenronTacticalRegression", () ->
                com.bich.shenron.entity.ai.ShenronTacticalRegression.main(new String[0]));
        regressions.put("Phase123TacticalPolicyTest", () ->
                com.bich.shenron.entity.ai.Phase123TacticalPolicyTest.main(new String[0]));
        regressions.put("LindverStageFourP0Regression", () -> LindverStageFourP0Regression.main(new String[0]));
        regressions.put("LindverDragonShadowFlightTest", () -> LindverDragonShadowFlightTest.main(new String[0]));
        regressions.put("LindverLateSkillRegression", () -> LindverLateSkillRegression.main(new String[0]));
        regressions.put("LindverLinkLoadingRegression", () -> LindverLinkLoadingRegression.main(new String[0]));
        regressions.put("LindverLinkedParityRegression", () -> LindverLinkedParityRegression.main(new String[0]));
        regressions.put("LindverMidSkillRegression", () -> LindverMidSkillRegression.main(new String[0]));
        regressions.put("LindverPhaseFourRegression", () -> LindverPhaseFourRegression.main(new String[0]));
        regressions.put("LindverSecondaryMotionRegression", () -> LindverSecondaryMotionRegression.main(new String[0]));
        regressions.put("LindverWingFlightRegression", () -> LindverWingFlightRegression.main(new String[0]));
        regressions.put("ShenronInjuryRulesRegression", () -> ShenronInjuryRulesRegression.main(new String[0]));
        regressions.put("ShenronFinalRageRegression", () -> ShenronFinalRageRegression.main(new String[0]));
        regressions.put("ShenronShadowRegression", () -> ShenronShadowRegression.main(new String[0]));
        regressions.put("ShenronSovereignP0Regression", () -> ShenronSovereignP0Regression.main(new String[0]));
        regressions.put("ShenronSovereignRegression", () -> ShenronSovereignRegression.main(new String[0]));
        regressions.put("ShenronSwordRegression", () -> ShenronSwordRegression.main(new String[0]));
        regressions.put("LindverHudMotionRegression", () -> LindverHudMotionRegression.main(new String[0]));
        regressions.put("TemporalClockTest", () -> TemporalClockTest.main(new String[0]));
        return regressions.entrySet().stream().map(e -> dynamicTest(e.getKey(), e.getValue()::run));
    }
}
