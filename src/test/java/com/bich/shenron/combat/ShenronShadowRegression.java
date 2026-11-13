package com.bich.shenron.combat;

/** Standalone contract checks: run with java -ea; no Minecraft client is required. */
public final class ShenronShadowRegression {
    private static int checks;
    private static void check(boolean good, String message) {
        checks++;
        if (!good) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        check(ShenronPhase5Rules.skillWeight("LINDVER_SHADOW") == 880, "skill 19 weight");
        check(ShenronPhase5Rules.skillWeight("GIANT_SHADOW") == 200, "skill 20 weight");
        check(ShenronPhase5Rules.skillWeight("LINDVER_SHADOW_ULTIMATE") == 50, "skill 21 weight");
        check(!ShenronShadowRules.isLindverAttack(0), "no basic attack");
        check(!ShenronShadowRules.isLindverAttack(1), "no buff");
        check(!ShenronShadowRules.isLindverAttack(14), "no ultimate");
        for (int skill=2; skill<=13; skill++)
            check(ShenronShadowRules.isLindverAttack(skill) != (skill==4 || skill==9 || skill==13),
                    "no summon-chain skill " + skill);
        check(ShenronShadowRules.GIANT_SCALE == 18.0F, "absolute model scale");
        check(ShenronShadowRules.RANGE == 450.0D && ShenronShadowRules.VERTICAL_RANGE == 450.0D, "15x native dimensions");
        check(ShenronShadowRules.MULTIPLIER == 15.0D, "15x damage only once");
        for (double yaw : new double[]{0, .7, 1.8, -2.4, Math.PI}) {
            double fx=Math.cos(yaw), fz=Math.sin(yaw);
            check(ShenronShadowRules.insideCleave(450*fx,450*fz,0,2,fx,fz), "far boundary included");
            check(!ShenronShadowRules.insideCleave(450.01*fx,450.01*fz,0,2,fx,fz), "outside range excluded");
            check(!ShenronShadowRules.insideCleave(-5*fx,-5*fz,0,2,fx,fz), "rear remains safe");
            for(double side:new double[]{-1,1}) {
                double edge=yaw+Math.toRadians(18*side);
                double outside=yaw+Math.toRadians(18.1*side);
                check(ShenronShadowRules.insideCleave(40*Math.cos(edge),40*Math.sin(edge),0,2,fx,fz), "edge included");
                check(!ShenronShadowRules.insideCleave(40*Math.cos(outside),40*Math.sin(outside),0,2,fx,fz), "dodge beyond side");
            }
        }
        check(ShenronShadowRules.insideCleave(0,10,449,451,0,1), "flying hitbox overlaps vertical boundary");
        check(!ShenronShadowRules.insideCleave(0,10,451,453,0,1), "above vertical boundary");
        check(!ShenronShadowRules.insideCleave(0,10,-453,-451,0,1), "below vertical boundary");
        check(!ShenronShadowRules.insideCleave(0,10,0,2,0,0), "zero facing rejected");
        check(!ShenronShadowRules.insideCleave(Double.NaN,10,0,2,0,1), "invalid geometry rejected");
        check(ShenronShadowRules.opacity(0)==.5F, "body is 50% transparent");
        check(ShenronShadowRules.opacity(198)==.5F, "opacity held through charge");
        check(ShenronShadowRules.opacity(231)==0, "fully dissolved after one hit");
        float last=.5F;
        for(float t=199;t<=231;t+=.1F) {
            float opacity=ShenronShadowRules.opacity(t);
            check(opacity>=0 && opacity<=last, "monotone bounded dissolve");
            last=opacity;
        }
        System.out.println("PASS: " + checks + " shadow rules and cleave boundary checks");
    }
}
