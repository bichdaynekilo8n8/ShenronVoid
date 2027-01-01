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
    public static float music(double t){return (float)curve(t,0,1,72,.55,80,.35,96,1,172,.55,180,.30,196,1,292,.50,300,.25,316,.65,332,.25,344,.05,360,.05,376,.35,392,.60,400,.45);}
}
