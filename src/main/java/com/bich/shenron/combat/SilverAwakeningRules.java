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
    public static double tailRadius(double age){return 10*smooth(age/8);}
    public static float tailAlpha(double age){return age<0||age>=8?0:(float)(.5*Math.pow(1-age/8,2));}
}
