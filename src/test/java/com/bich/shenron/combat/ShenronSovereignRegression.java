package com.bich.shenron.combat;

import com.bich.shenron.client.animation.ShenronPhase5Pose;
import com.bich.shenron.client.animation.LindverFarewellPose;

/** Dependency-free checks: run with java -ea after compiling these three production classes. */
public final class ShenronSovereignRegression {
    public static void main(String[] args) {
        check(ShenronPhase5Rules.DURATION==400,"twenty-second duration");
        check(ShenronPhase5Rules.WAVE_RADIUS*2==64,"64-block wave diameter");
        double previous=-1;
        for(int t=0;t<=400;t++) {
            double height=ShenronPhase5Rules.elevation(t);
            check(height>=previous-1e-8 && height>=0 && height<=3.60001,"anchored ascent");
            if(t<=244)check(height==0,"stand before ascending");
            if(t>=300)check(Math.abs(height-3.6)<1e-5,"hold height while compressing");
            previous=height;
        }
        check(ShenronPhase5Rules.materializationOpacity(59)==0,"Lindver owns first three seconds");
        check(ShenronPhase5Rules.materializationOpacity(100)==1,"materialization complete at five seconds");
        check(ShenronPhase5Rules.farewellOpacity(60)==0,"farewell complete at three seconds");
        String[] order={"right_greave","left_greave","waist","chest","back","right_gauntlet",
                "left_gauntlet","right_pauldron","left_pauldron","crown","crest"};
        for(int i=0;i<order.length;i++) {
            String name="void_armor_"+order[i];
            check(ShenronPhase5Rules.armorOrder(name)==i,"armor lock order");
            check(ShenronPhase5Rules.armorAssembly(name,160+i*4)==0,"piece begins outside body");
            check(ShenronPhase5Rules.armorAssembly(name,178+i*4)==1,"piece locks completely");
        }
        // Rendering after joining/reloading must depend only on the authoritative tick.
        for(float t=0;t<=400;t+=.25F)for(int i=0;i<ShenronPhase5Pose.BONES.length;i++)for(int a=0;a<3;a++) {
            float value=ShenronPhase5Pose.rotation(i,a,t);
            check(Float.isFinite(value),"finite Shenron pose");
            check(value==ShenronPhase5Pose.rotation(i,a,t),"deterministic late-join pose");
            check(Float.isFinite(ShenronPhase5Pose.position(i,a,t)),"finite root translation");
            if(t<399.75)check(Math.abs(value-ShenronPhase5Pose.rotation(i,a,t+.001F))<.02,"no step discontinuity");
        }
        for(float t=0;t<=60;t+=.25F)for(int i=0;i<LindverFarewellPose.BONES.length;i++)for(int a=0;a<3;a++) {
            check(Float.isFinite(LindverFarewellPose.rotation(i,a,t)),"finite farewell rotation");
            check(LindverFarewellPose.scale(i,a,t)>0,"nonzero folded-wing scale");
        }
        // Verify inherited combat selection weights are unchanged.
        check(ShenronPhase5Rules.skillWeight("INHERITED_SLASH")==3000,"inherited slash weight");
        check(ShenronPhase5Rules.skillWeight("SHADOW_CLONES")==0,"no duplicate Phase-2 shadows");
        System.out.println("PASS: timeline, ascent, armor, opacity, absolute poses and inherited weights");
    }
    private static void check(boolean value,String message) { if(!value)throw new AssertionError(message); }
}
