package com.bich.shenron.combat;

/** Presentation curves only. The existing synced P3 counter remains the sole clock. */
public final class AbyssalAwakeningRules {
    private AbyssalAwakeningRules() { }
    public static final int ABYSS=0x190B30, PURPLE=0x41236C, VIOLET=0xAC72FF,
            SILVER=0xE8ECF2, BLUE=0x8FD7FF, WHITE=0xF5FAFF;
    public static final int[] BOLTS={80,120,156,180,216,240,264,284,300,312,324,336,362,366};
    public static final int[] PULSES={80,180,300,360,384};
    public static double h(double x){x=Math.clamp(x,0,1);return (1-Math.cos(Math.PI*x))/2;}
    public static double out(double x){return 1-Math.pow(1-Math.clamp(x,0,1),3);}
    public static double e(double t,double a,double b,double c,double d){return h((t-a)/(b-a))*(1-h((t-c)/(d-c)));}
    public static double curve(double t,double... nodes){
        if(t<=nodes[0])return nodes[1];
        for(int i=2;i<nodes.length;i+=2)if(t<=nodes[i])return nodes[i-1]+(nodes[i+1]-nodes[i-1])*h((t-nodes[i-2])/(nodes[i]-nodes[i-2]));
        return nodes[nodes.length-1];
    }
    public static double radius(double t){return curve(t,72,1.9,120,2.25,180,2.6,200,2.6,300,2.2,344,2.1,360,2.1,368,2.8,380,3);}
    public static double ringGain(double t,int ring){return h((t-(72+24*ring))/(ring==2?20:16))*curve(t,140,1,300,1,332,.4,344,.12,360,.12,364,.85,380,0);}
    /** Integral of a 15% speed plateau; angles never jump when entering the hush. */
    public static double spinTime(double t){return t-.85*Math.clamp(t-344,0,16);}
    public static double coreRadius(double t){return curve(t,0,.04,60,.08,120,.10,200,.16,260,.22,300,.18,332,.10,360,.10,364,.26,376,.12,392,0);}
    public static double coreAlpha(double t){return curve(t,0,0,24,.2,120,.4,200,.5,300,.70,344,.30,360,.30,364,.82,376,.35,392,0);}
    public static double glowWeight(double t){return e(t,0,12,388,400);}
    public static float glow(double t,float normal,boolean pulse){
        double target=pulse?curve(t,0,.10,60,.14,120,.16,200,.18,300,.24,332,.10,344,.04,360,.04,364,.26,376,.16,392,.10)
                :curve(t,0,.30,60,.36,120,.42,200,.46,300,.54,332,.32,344,.14,360,.14,364,.68,376,.40,392,.30);
        return (float)(normal+(target-normal)*glowWeight(t));
    }
    public static float music(double t){return (float)curve(t,0,1,72,.55,80,.35,96,1,172,.55,180,.30,196,1,292,.50,300,.25,316,.65,332,.25,344,.05,360,.05,376,.35,392,.60,400,.45);}
    public static boolean pulseAlive(double t,int onset){return t>=onset&&t<Math.min(400,onset+(onset==360?32:onset==384?16:12));}
    /** Particle preference 0=Minimal, 1=Decreased, 2=All. Previous distance tier adds 2-block hysteresis. */
    public static int distanceTier(double d,int previous){
        if(!Double.isFinite(d)||d<0)return -1;
        if(d> (previous>=0?98:96))return -1;
        if(d<= (previous==2?34:previous>=0?30:32))return 2;
        if(d<= (previous>=1?66:previous==0?62:64))return 1;
        return 0;
    }
    /** Includes duplicated back faces emitted by shared line/ring primitives. */
    public static int triangleCap(int quality){return quality==2?3864:quality==1?3000:quality==0?460:0;}
}
