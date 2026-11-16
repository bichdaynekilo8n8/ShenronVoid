package com.bich.shenron.combat;

/** Invocation presentation only; the owner's existing 100+40 counter owns progress. */
public final class LindverInvocationRules {
    private LindverInvocationRules() { }
    public static double smooth(double u){u=Math.clamp(u,0,1);return u*u*(3-2*u);}
    public static float ownerAlpha(double t){return (float)(1-smooth((t-120)/20));}
    public static float bodyAlpha(double m){return (float)smooth(m/40);}
    public static float bodyScale(double m){return .72F+.28F*bodyAlpha(m);}
    public static float silhouette(double m){return (float)(1-smooth(m/20));}
    public static float aperture(double t,boolean body){return (float)(body?(.7+.3*smooth((t-100)/10))*(1-smooth((t-124)/16)):.7*smooth((t-60)/20));}
}
