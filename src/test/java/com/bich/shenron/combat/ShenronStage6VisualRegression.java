package com.bich.shenron.combat;

import com.bich.shenron.client.event.ShenronMusicRules;
import com.bich.shenron.client.event.ShenronPhaseHudLabels;
import com.bich.shenron.client.renderer.ShenronVisualBudget;
import com.bich.shenron.hud.client.LindverHudMotion;

/** Headless animation geometry, HUD and soundtrack control regressions. */
public final class ShenronStage6VisualRegression {
    private static int checks;
    private ShenronStage6VisualRegression() { }

    public static void main(String[] args) {
        // A narrow terminal tip cube reaches Y=127.2, beyond the broad blade.
        check(ShenronSwordRules.TIP_PIXELS == 127.2D, "geometry-derived sword tip");
        for (double floor : new double[]{-12, -4, 0, 4, 12}) {
            var frame = ShenronSwordPose.sample(ShenronSwordRules.IMPACT, floor);
            check(Math.abs(frame.tip().y() - floor) < 1.0E-8D, "sword contacts surface");
            check(Math.abs(frame.tip().x() - frame.grip().x()) < 1.0E-8D, "vertical slash");
        }
        for (double tick = 0; tick <= ShenronSwordRules.END; tick += .25D) {
            var frame = ShenronSwordPose.sample(tick, 0);
            check(Double.isFinite(frame.tip().y()) && Double.isFinite(frame.grip().y()), "finite pose");
            check(ShenronSwordRules.opacity(tick) >= 0 && ShenronSwordRules.opacity(tick) <= 1,
                    "bounded dissolve opacity");
        }
        check(ShenronMusicRules.trackGroup(4) == 4, "Lindver track");
        check(ShenronMusicRules.trackGroup(5) == 5, "sovereign track");
        check(ShenronMusicRules.trackGroup(1) == 1, "original track");
        check(ShenronMusicRules.shouldRestart(false, true, false, true, 2), "new boss switches");
        check(ShenronMusicRules.shouldRestart(true, false, false, true, 2), "new phase switches");
        check(!ShenronMusicRules.shouldRestart(true, true, true, false, 1), "no per-tick restart");
        check(!ShenronMusicRules.shouldRestart(true, true, true, false, 39), "retries back off");
        check(ShenronMusicRules.shouldRestart(true, true, true, false, 40), "retry at threshold");
        check(!ShenronMusicRules.shouldRestart(true, true, false, true, 300), "active music stable");
        check(ShenronPhaseHudLabels.title(1, false).endsWith("I"), "Phase I HUD");
        check(ShenronPhaseHudLabels.title(2, false).endsWith("II"), "Phase II HUD");
        check(ShenronPhaseHudLabels.title(3, false).endsWith("III"), "Phase III HUD");
        check(ShenronPhaseHudLabels.title(4, false).startsWith("LINDVER"), "Lindver HUD");
        check(ShenronPhaseHudLabels.title(5, false).startsWith("SOVEREIGN"), "Sovereign HUD");
        check(ShenronPhaseHudLabels.title(5, true).contains("FINAL RAGE"), "Rage HUD");

        check(ShenronVisualBudget.segments(0) == 64, "near full detail");
        check(ShenronVisualBudget.segments(72 * 72) == 64, "detail boundary inclusive");
        check(ShenronVisualBudget.segments(128 * 128) == 32, "middle LOD");
        check(ShenronVisualBudget.segments(150 * 150) == 16, "far LOD");
        check(ShenronVisualBudget.segments(161 * 161) == 0, "cull beyond range");
        check(ShenronVisualBudget.segments(Double.NaN) == 0, "non-finite LOD safe");
        check(ShenronVisualBudget.alpha(280, 3F) == 255, "bounded VFX alpha");
        check(ShenronVisualBudget.alpha(170, Float.NaN) == 0, "non-finite fade is transparent");
        for (double age = -10; age <= 242; age += .25) {
            float fade = ShenronVisualBudget.envelope(age, 240, 8, 10);
            check(fade >= 0 && fade <= 1 && Float.isFinite(fade), "finite three-stage VFX");
            if (age < 0 || age >= 240) check(fade == 0, "no leaked VFX after cancellation");
        }
        check(ShenronVisualBudget.envelope(8, 240, 8, 10) == 1F, "warning fully charged");
        check(ShenronVisualBudget.envelope(235, 240, 8, 10) == .5F, "closing trail fades");

        var hud = new LindverHudMotion(1.0F, 1.0F);
        hud.observe(0.3F, 0.0F);
        hud.advance(1.0F / 60.0F);
        check(hud.health < 1 && hud.health > .3F, "HP interpolation");
        check(hud.armor < 1 && hud.armor > 0, "Shield interpolation");
        check(hud.breakFlash > 0.9F, "Shield break cue");
        hud.advance(0.0F);
        check(hud.breakFlash > 0.9F, "pause keeps break cue");
        for (int frame = 0; frame < 120; frame++) hud.advance(1.0F / 60);
        check(Math.abs(hud.health - .3F) < .001F, "HP converges");
        check(hud.armor < .001F, "Shield converges");

        System.out.println("ShenronStage6VisualRegression: PASS (" + checks + " checks)");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
}
