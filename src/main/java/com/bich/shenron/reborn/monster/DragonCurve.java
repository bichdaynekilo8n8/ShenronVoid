package com.bich.shenron.reborn.monster;

/** Shared monotone Hermite interpolation for numeric bone channels in ticks. */
public class DragonCurve {
    protected final double[] time,value;
    private final double[] slope;

    protected DragonCurve(int n) {
        time=new double[n];
        value=new double[n];
        slope=new double[n];
    }
    protected final void prepare(boolean loop) {
        int n=time.length;
        for(int i=1;i<n-1;i++) slope[i]=tangent(i-1,i);
        if (loop && n>2) slope[0]=slope[n-1]=tangent(n-2,0);
    }
    private double tangent(int l,int r) {
        if(time[l+1]<=time[l] || time[r+1]<=time[r]) return 0;
        double a=(value[l+1]-value[l])/(time[l+1]-time[l]);
        double b=(value[r+1]-value[r])/(time[r+1]-time[r]);
        return a*b>0 ? 2*a*b/(a+b) : 0;
    }
    /** Continue only the tangent at cancellation, dissipating its velocity without visiting later keys. */
    public double release(double age,double elapsed) {
        double value=at(age);
        if(age<=0 || elapsed<=0 || age>=time[time.length-1]) return value;
        double velocity=(value-at(age-.05))/.05;
        return value+velocity*1.35*(-Math.expm1(-elapsed/1.35));
    }
    public double at(double t) {
        int lo=0,hi=time.length-1;
        if (t<=time[0]) return value[0];
        if (t>=time[hi]) return value[hi];
        while(hi-lo>1) {
            int m=(hi+lo)>>>1;
            if (t<time[m]) hi=m; else lo=m;
        }
        double h=time[hi]-time[lo],u=(t-time[lo])/h;
        return value[lo]+(value[hi]-value[lo])*u*u*(3-2*u)
                +h*u*(1-u)*((1-u)*slope[lo]-u*slope[hi]);
    }
}
