package com.bich.shenron.combat;

/** Skill 33's world-tick contract, shared by authority and presentation. */
public final class CelestialRules {
    public static final int CHARGE_END=60, PORTAL_END=140, EMERGENCE_END=240,
            APPROACH=380, IMPACT=440, WAVE_END=560, END=600, RADIUS=256;
    public static final float DAMAGE=1_000_000_000F;
    public static final double PLANET_RADIUS=96, PORTAL_HEIGHT=420;
    private CelestialRules(){ }
    public static double progress(double age,double from,double to){return Math.clamp((age-from)/(to-from),0,1);}
    public static double smooth(double x){x=Math.clamp(x,0,1);return x*x*(3-2*x);}
    public static double planetHeight(double age){
        if(age<EMERGENCE_END)return 516-192*smooth(progress(age,PORTAL_END,EMERGENCE_END));
        double fall=progress(age,EMERGENCE_END,IMPACT);
        return 324-(324-PLANET_RADIUS)*fall*fall;
    }
    public static double portalEnvelope(double age){
        return smooth(progress(age,CHARGE_END,PORTAL_END))*(1-smooth(progress(age,WAVE_END,END)));
    }
    public static boolean inside(long dx,long dy,long dz){return dx*dx+dy*dy+dz*dz<=(long)RADIUS*RADIUS;}
}
