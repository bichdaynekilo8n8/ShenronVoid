package com.bich.shenron.combat;

/** Presentation-only curves for the 200-tick Silver Awakening. No gameplay clock or state. */
public final class SilverAwakeningRules {
    private SilverAwakeningRules() { }
    private static final double[] TARGET={0,40,80,120,160,164,172,188,200};
    private static final double[] SOURCE={0,68,88,119,144,154,154,167,200};
    public static final int SILVER=0xE8ECF2, WHITE=0xF5FAFF, BLUE=0xC7E7F2, SLATE=0x5E6A7A;
    public static final int[] BOLTS={64,68,72,76,120,122,160,162,164,166};

    public static double smooth(double x){x=Math.clamp(x,0,1);return x*x*x*(x*(6*x-15)+10);}
    public static double envelope(double t,double a,double b,double c,double d){
        return smooth((t-a)/(b-a))*(1-smooth((t-c)/(d-c)));
    }
    public static double curve(double t,double[] times,double[] values){
        if(t<=times[0])return values[0];
        for(int i=1;i<times.length;i++)if(t<=times[i])
            return values[i-1]+(values[i]-values[i-1])*smooth((t-times[i-1])/(times[i]-times[i-1]));
        return values[values.length-1];
    }
    public static double sourceTick(double t){return curve(t,TARGET,SOURCE);}
    private static final double[] CRACK_T={0,40,80,104,144},CRACK_A={0,.55,.8,.65,0};
    private static final double[] GLOW_T={0,40,80,120,160,164,172,188,194,200},GLOW_A={.1,.28,.4,.45,.56,.72,.52,.68,.3,.3};
    private static final double[] RING_T={32,40,80,120,160,188,198},RING_R={1.35,1.45,1.65,1.45,1.3,1.15,2.2};
    public static float crack(double t){return (float)curve(t,CRACK_T,CRACK_A);}
    public static float glow(double t,float ordinary){double w=envelope(t,0,8,194,200);return (float)(ordinary*(1-w)+curve(t,GLOW_T,GLOW_A)*w);}
    public static float pulse(double t,float ordinary){double w=envelope(t,0,8,194,200);return (float)(ordinary*(1-w)+.18*w);}
    public static double ringRadius(double t){return curve(t,RING_T,RING_R);}
    public static float flash(double t){return (float)(.06*envelope(t,164,165,165,168)+.08*envelope(t,188,190,190,194));}
    /** 0 Minimal, 1 Decreased, 2 All. Distance can only lower the user's quality. */
    public static int quality(int setting,double distanceSquared){
        if(distanceSquared>96*96||!Double.isFinite(distanceSquared))return -1;
        int distance=distanceSquared>64*64?0:distanceSquared>32*32?1:2;
        return Math.min(Math.clamp(setting,0,2),distance);
    }
    public static double tailRadius(double age){return 10*smooth(age/8);}
    public static float tailAlpha(double age){return age<0||age>=8?0:(float)(.5*Math.pow(1-age/8,2));}
}
