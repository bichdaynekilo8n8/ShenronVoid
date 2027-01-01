package com.bich.shenron.world.fracture;

public final class GatewayRitualTimeline {
    public static final int CLOSE = 60, FAILURE = 36;
    public enum Phase {
        DEPLOYMENT, WORLD_ECLIPSE, HEAVENLY_WRATH, ASCENSION, REALMS_ARRIVAL,
        ACCELERATION, CONVERGENCE, DIMENSIONAL_ECLIPSE, MANIFESTATION, STABILIZATION
    }
    private static final int[] FIRST = {0,60,160,260,360,460,580,640,700,800};
    private static final int[] REOPEN = {0,22,59,94,127,162,217,246,269,316};
    private static final Phase[] PHASES = Phase.values();

    private GatewayRitualTimeline() {}

    public static int at(int duration,Phase phase) {
        if (duration==UnknownGateway.REOPEN_DURATION) return REOPEN[phase.ordinal()];
        return (int)Math.round(FIRST[phase.ordinal()]*(double)duration/UnknownGateway.DURATION);
    }

    public static Phase phase(int duration,double age) {
        for (int i=PHASES.length-1;i>0;i--)
            if (age>=at(duration,PHASES[i])) return PHASES[i];
        return Phase.DEPLOYMENT;
    }

    public static double canonicalAge(int duration,double age) {
        if (age>=duration) return UnknownGateway.DURATION;
        var phase=phase(duration,age);
        int i=phase.ordinal(), start=at(duration,phase);
        int end=i+1<PHASES.length ? at(duration,PHASES[i+1]) : duration;
        int canonicalEnd=i+1<PHASES.length ? FIRST[i+1] : UnknownGateway.DURATION;
        double span=Math.max(1,end-start);
        double t=Math.clamp((age-start)/span,0,1), t2=t*t, t3=t2*t;
        double slope=(canonicalEnd-FIRST[i])/span;
        double left=i==0?slope:harmonic(slope,(FIRST[i]-FIRST[i-1])/(double)(start-at(duration,PHASES[i-1])));
        double right=i+1==PHASES.length?slope:harmonic(slope,
                ((i+2==PHASES.length?UnknownGateway.DURATION:FIRST[i+2])-canonicalEnd)
                        /(double)((i+2==PHASES.length?duration:at(duration,PHASES[i+2]))-end));
        return FIRST[i]+(canonicalEnd-FIRST[i])*(3*t2-2*t3)+span*(left*(t3-2*t2+t)+right*(t3-t2));
    }

    private static double harmonic(double a,double b) {
        return 2*a*b/(a+b);
    }

    public static double progress(int duration,Phase phase,double age) {
        int next=phase.ordinal()+1;
        return ease(age,at(duration,phase),next<PHASES.length ? at(duration,PHASES[next]) : duration);
    }

    public static int strike(int duration) { return at(duration,Phase.MANIFESTATION); }

    public static double aperture(int duration,double age) {
        double clock=canonicalAge(duration,age);
        return .83*ease(clock,700,800)+.17*ease(clock,800,873);
    }

    public static double ease(double x,double from,double to) {
        double t=Math.clamp((x-from)/Math.max(.0001,to-from),0,1);
        return t*t*(3-2*t);
    }
}
