package com.bich.shenron.combat;

/** Pure render-motion regression, independent of a Minecraft bootstrap. */
public final class LindverSecondaryMotionRegression {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static LindverSecondaryMotion.Sample sample(boolean hidden, boolean blink, double yaw) {
        return new LindverSecondaryMotion.Sample(true,hidden,blink,.2,.1,yaw,25,-10);
    }
    private static LindverSecondaryMotion run(int fps) {
        var m=new LindverSecondaryMotion();m.update(0,sample(false,false,0));
        for(int i=1;i<=fps*2;i++)m.update(i*20.0/fps,sample(false,false,i*90.0/fps));
        return m;
    }
    public static void main(String[] args) {
        var low=run(30);var high=run(144);
        for(int i=0;i<11;i++) {
            check(Math.abs(low.tailYaw(i)-high.tailYaw(i))<.00001,"turn inertia depends on FPS");
            check(Math.abs(low.tailPitch(i)-high.tailPitch(i))<.00001,"pitch inertia depends on FPS");
        }
        var m=new LindverSecondaryMotion();m.update(0,sample(false,false,179));
        m.update(1,sample(false,false,-179));
        for(int i=0;i<11;i++)check(Math.abs(m.tailYaw(i))<.12,"yaw wrap causes tail whip");
        float initial=m.tailYaw(5);m.update(1,sample(false,false,90));
        check(initial==m.tailYaw(5),"duplicate render pass advanced state");
        m.update(2,sample(false,true,90));
        for(int i=0;i<11;i++)check(Float.isFinite(m.tailYaw(i)),"teleport created invalid pose");
        m.update(-1,sample(false,false,0));
        check(Float.isFinite(m.tailPitch(10)),"timeline reset unsafe");
        for(int i=0;i<200;i++)m.update(i,sample(true,false,0));
        check(Math.abs(m.tailYaw(7))<1e-6&&Math.abs(m.tailPitch(7))<1e-6,"hidden/dead tail did not settle");
        var other=new LindverSecondaryMotion();other.update(0,sample(false,false,0));
        check(Math.abs(other.tailYaw(7))>.001,"another entity inherited hidden tail");
        m.update(Double.NaN,sample(false,false,0));m.update(0,sample(false,false,0));
        check(Float.isFinite(m.tailYaw(0)),"invalid input recovery");
        System.out.println("PASS: secondary motion 30/144 FPS, yaw wrap, duplicate passes, teleport, timeline reset, hidden settle, entity isolation and invalid input.");
    }
}
