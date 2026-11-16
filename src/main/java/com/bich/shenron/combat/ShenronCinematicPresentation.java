package com.bich.shenron.combat;

/** Pure views of committed server work. Never advances a phase or schedules an effect. */
public final class ShenronCinematicPresentation {
    private ShenronCinematicPresentation() { }

    public static float sample(int elapsed, int duration, long sampleTick, long now,
                               float partial, boolean client, boolean blocked) {
        if (duration <= 0) return 0;
        long ahead = client && !blocked && sampleTick != Long.MIN_VALUE
                ? Math.clamp(now - sampleTick, 0L, 2L) : 0L;
        float fraction = Float.isFinite(partial) ? Math.clamp(partial, 0F, 1F) : 0F;
        return Math.clamp(elapsed + ahead + fraction, 0F, duration);
    }

    /** Latest current interval only; repeated/regressing metadata cannot replay it. */
    public static int soulInterval(int elapsed, int lastEmitted) {
        int interval = elapsed - Math.floorMod(elapsed, 4);
        return interval >= 32 && interval < 144 && interval > lastEmitted ? interval : -1;
    }

    public static float sovereignCoreScale(float t){
        float authored=.75F+.40F*ShenronPhase5Rules.corePulse(t)+.25F*ShenronPhase5Rules.compression(t);
        return authored+(1-authored)*ShenronPhase5Rules.between(t,392,400);
    }
    public static float sovereignRingPulse(float t){
        float pulse=ShenronPhase5Rules.corePulse(t);
        return pulse+(.45F-pulse)*ShenronPhase5Rules.between(t,392,400);
    }
    public static float armorGlint(String bone,float t){
        int order=ShenronPhase5Rules.armorOrder(bone);if(order<0)return 0;
        float age=t-(178+4*order);return age<0||age>=4?0:1-ShenronPhase5Rules.between(age,0,4);
    }
    public static double environmentDistance(double distance){return 1-ShenronPhase5Rules.between((float)distance,40,48);}
}
