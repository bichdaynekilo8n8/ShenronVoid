package com.bich.shenron.combat;

/** Production kinematics/clock/damage contract checks; java -ea, no Minecraft client required. */
public final class ShenronSwordRegression {
    private static int checks;
    private static void check(boolean value,String message) {checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args) {
        check(ShenronPhase5Rules.skillWeight("GIANT_SWORD")==80,"skill 5 weight");
        check(ShenronPhase5Rules.skillWeight("GIANT_SHADOW")==200,"skill 20 weight");
        check(ShenronSwordRules.componentDamage(20,3000,1)==4020,"each full native component");
        check(ShenronSwordRules.componentDamage(20,3000,15)==60300,"each shadow component 15x once");
        check(ShenronSwordRules.componentDamage(Double.NaN,3000,1)==0,"invalid damage rejected");
        for(double floor:new double[]{-16,-8,0,8,16}) {
            var impact=ShenronSwordPose.sample(199,floor);
            check(Math.abs(impact.contactTip().y()-floor)<1e-9,"lower edge of the tip on sampled surface");
            for(double time=24;time<=199;time+=.125) {
                var f=ShenronSwordPose.sample(time,floor);
                check(Math.abs(f.pitch()[11])<Math.toRadians(45),"wrist remains anatomical");
                check(Math.abs(f.tip().x()-f.grip().x())<1e-10,"no lateral sword sweep");
                check(f.contactTip().y()>=floor-1e-8,"tip edge cannot cross ground before contact");
                if(time<=180)check(Math.abs(f.handAngle()-Math.PI)<1e-10,"blade faces sky during charge");
                double length=Math.hypot(f.tip().y()-f.grip().y(),f.tip().z()-f.grip().z());
                check(Math.abs(length-ShenronSwordRules.REACH_PIXELS)<1e-8,"blade length invariant");
                var next=ShenronSwordPose.sample(time+.0001,floor);
                for(int i=0;i<f.pitch().length;i++)check(Math.abs(f.pitch()[i]-next.pitch()[i])<.001,"no pose discontinuity");
            }
        }
        for(double time=0;time<=248;time+=.125) {
            var f=ShenronSwordPose.sample(time,0);
            for(double angle:f.pitch())check(Double.isFinite(angle),"finite body pose");
            check(ShenronSwordRules.opacity(time)>=0&&ShenronSwordRules.opacity(time)<=1,"bounded fade");
        }
        var rest=ShenronSwordPose.sample(248,0);
        for(double angle:rest.pitch())check(Math.abs(angle)<1e-6,"returns to idle without leftover joints");
        check(ShenronSwordRules.opacity(231)==0,"weapon fully gone before recovery");
        check(ShenronShadowRules.opacity(100)==.5F,"shadow 50 percent opacity");
        check(ShenronShadowRules.END_TICK==231,"shadow and sword disappear together");
        for(double yaw:new double[]{0,.4,1.3,-2.5}) {
            double x=Math.sin(yaw),z=Math.cos(yaw);
            check(ShenronSwordRules.inSector(30*x,30*z,0,2,x,z,1),"native boundary included");
            check(!ShenronSwordRules.inSector(30.01*x,30.01*z,0,2,x,z,1),"native outside excluded");
            check(ShenronSwordRules.inSector(450*x,450*z,0,2,x,z,15),"shadow boundary included");
            check(!ShenronSwordRules.inSector(-x,-z,0,2,x,z,15),"rear safe zone retained");
        }
        System.out.println("PASS: "+checks+" shared sword kinematics, contact, timeline and damage assertions");
    }
}
