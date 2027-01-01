package com.bich.shenron.client.renderer;

import com.bich.shenron.combat.ShenronPhase5Ritual;

import java.util.List;

import static com.bich.shenron.client.renderer.CombatBursts.Cue.*;
import static com.bich.shenron.client.renderer.ShenronCinematicVfx.Socket.*;

/** Authored presentation profiles. Gameplay clocks and boss music selection stay on their existing paths. */
enum ShenronPhaseProfile {
    SILVER("silver", 0xcdeeff, TRANSITION_SILVER, TRANSITION_SILVER_MOTE, 10, 78, 157, 200,
            cue(12, CHEST, "seal", 0, .62, .25, 0),
            cue(42, CHEST, "splinter", 1, .72, .45, .14),
            cue(80, CHEST, "inhale", 1, .64, .69, 0),
            cue(117, RIGHT, "plate", 0, .57, .40, 0),
            cue(138, CHEST, "ascend", 0, .59, 0, 0),
            cue(164, HEAD, "roar", 2, .99, 1, .59),
            cue(188, null, "tail", 0, .47, .34, .12)),
    ABYSSAL("abyss", 0x9b66ef, TRANSITION_ABYSS, TRANSITION_ABYSS_MOTE, 15, 115, 327, 344,
            cue(25, CHEST, "pulse", 1, .48, .1, 0),
            cue(80, CHEST, "corrosion", 0, .74, .60, .12),
            cue(180, BACK, "tear", 1, .87, .80, .26),
            cue(300, CHEST, "absorb", 1, .79, .65, .21),
            cue(352, CHEST, "hush", 1, .55, 0, 0),
            cue(360, CHEST, "implosion", 0, .95, 1, .63),
            cue(384, HEAD, "roar", 6, .92, .84, .42)),
    INVOCATION("invocation", 0xd791a8, TRANSITION_COVENANT, TRANSITION_COVENANT_MOTE, 16, 56, 106, 138,
            cue(20, RIGHT, "chant", 1, .61, .27, 0),
            cue(42, RIGHT, "crush", 0, .77, .78, .14),
            cue(69, LINDVER, "rupture", 2, .81, .52, .24),
            cue(92, LINDVER, "chain", 5, .66, .30, 0),
            // These receipts cannot precede the server-linked body.
            cue(100, LINDVER, "arrival", 0, .86, 1, .32),
            cue(110, LINDVER, "step", 0, .68, .55, .18),
            cue(120, CHEST, null, 0, 0, .57, 0),
            cue(130, LINDVER, "transfer", 2, .54, .35, 0),
            cue(140, LINDVER, "shut", 0, .63, .84, .27)),
    REBIRTH("rebirth", 0xffcf85, TRANSITION_REBIRTH, TRANSITION_REBIRTH_MOTE, 69, 145, 349, 377,
            cue(22, LINDVER, "farewell", 0, .63, .48, 0),
            cue(64, CHEST, "reconstruct", 3, .68, .74, .13),
            cue(ShenronPhase5Ritual.heartbeatTick(0), CHEST, null, 0, 0, .65, .17),
            cue(ShenronPhase5Ritual.heartbeatTick(1), HEAD, null, 0, 0, .84, .20),
            cue(ShenronPhase5Ritual.heartbeatTick(2), CHEST, null, 0, 0, 1, .24),
            cue(218, HEAD, "crown", 0, .67, .49, .17),
            cue(246, null, null, 0, 0, .67, .17),
            cue(380, HEAD, "roar", 2, .75, 1, .71)),
    RAGE("rage", 0xf54650, TRANSITION_RAGE, TRANSITION_RAGE_MOTE, 1, 25, 878, 900,
            cue(1, CHEST, "shatter", 0, .98, 1, .51),
            cue(6, CHEST, "heartbeat", 1, .88, .68, .23),
            cue(22, HEAD, "scream", 5, .95, .77, .24),
            cue(230, BACK, "arc", 0, .52, .52, 0),
            cue(337, RIGHT, "arc", 0, .61, .46, 0),
            cue(462, CHEST, "heartbeat", 1, .65, .55, .10),
            cue(606, LEFT, "arc", 0, .69, .64, .13),
            cue(725, CHEST, "heartbeat", 1, .72, .70, .10),
            cue(816, BACK, "overload", 0, .77, .93, .29),
            cue(892, CHEST, "handoff", 7, .69, .84, .28));

    record Cue(int tick, ShenronCinematicVfx.Socket anchor, String sound,
               int lead, double gain, double burst, double shake) {
        int soundTick() { return tick - lead; }
    }

    final String audio;
    final int tint;
    final CombatBursts.Cue burst, mote;
    final int loopIn, loopPeak, loopFade, loopEnd;
    final List<Cue> cues;

    ShenronPhaseProfile(String audio, int tint, CombatBursts.Cue burst, CombatBursts.Cue mote,
                        int loopIn, int loopPeak, int loopFade, int loopEnd, Cue... cues) {
        this.audio = audio;
        this.tint = tint;
        this.burst = burst;
        this.mote = mote;
        this.loopIn = loopIn;
        this.loopPeak = loopPeak;
        this.loopFade = loopFade;
        this.loopEnd = loopEnd;
        this.cues = List.of(cues);
    }

    private static Cue cue(int tick, ShenronCinematicVfx.Socket anchor, String sound,
                           int lead, double gain, double burst, double shake) {
        return new Cue(tick, anchor, sound, lead, gain, burst, shake);
    }

    static ShenronPhaseProfile of(ShenronCinematicVfx.Scene scene) {
        return switch (scene) {
            case SILVER -> SILVER;
            case ABYSSAL -> ABYSSAL;
            case INVOCATION -> INVOCATION;
            case REBIRTH -> REBIRTH;
            case RAGE -> RAGE;
            default -> null;
        };
    }

    double shade(double tick) {
        return switch (this) {
            case SILVER -> .38 * window(tick, 0, 42, 116, 149);
            case ABYSSAL -> .78 * window(tick, 10, 154, 360, 400);
            case INVOCATION -> .63 * window(tick, 20, 72, 110, 145);
            case REBIRTH -> .72 * window(tick, 205, 282, 378, 400);
            case RAGE -> .35 * window(tick, 0, 39, 864, 900) + .19 * ease(tick, 600, 892);
        };
    }

    double shock(double t) {
        double pulse = 0;
        for (var cue : cues) if (cue.shake > 0)
            pulse = Math.max(pulse, cue.shake * window(t, cue.tick - 1, cue.tick + 1, cue.tick + 3, cue.tick + 18));
        return pulse;
    }

    static double ease(double tick, double a, double b) {
        double x = Math.clamp((tick - a) / (b - a), 0, 1);
        return x * x * (3 - 2 * x);
    }

    static double window(double tick, double a, double b, double c, double d) {
        return ease(tick, a, b) * (1 - ease(tick, c, d));
    }
}
