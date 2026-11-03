package com.bich.shenron.combat;

import java.util.Random;
import java.util.UUID;

/** Standalone regression checks; compile with LindverLateSkillRules without game dependencies. */
public final class LindverLateSkillRegression {
    private static int checks;
    private static void check(boolean good,String message) { checks++;if(!good)throw new AssertionError(message); }
    public static void main(String[] args) {
        for(long start:new long[]{0,17,12000,900000}) {
            for(double acceleration:new double[]{1,1.35,1.7,1.99}) {
                double virtual=0;int activeTicks=0,landTicks=0;
                for(long world=start;world<=start+800;world++) {
                    virtual+=acceleration;
                    boolean active=!LindverLateSkillRules.aerialExpired(world,start);
                    check(active==(world-start<800),"800 world ticks independent of HP acceleration");
                    if(active)activeTicks++;
                    if(active&&LindverLateSkillRules.landing(world-start))landTicks++;
                }
                check(activeTicks==800,"forty seconds at twenty TPS");
                check(landTicks==24,"landing remains inside the 800-tick duration");
                check(virtual>800,"virtual action clock may differ from world clock");
            }
            check(LindverLateSkillRules.aerialExpired(start-1,start),"clock rollback retires flight");
        }
        check(!LindverLateSkillRules.newWorldTick(21,21),"duplicate callbacks do not advance flight");
        check(!LindverLateSkillRules.newWorldTick(20,21),"old callbacks do not advance flight");
        check(LindverLateSkillRules.newWorldTick(22,21),"new tick advances flight");
        for(boolean solo:new boolean[]{false,true})for(boolean owner:new boolean[]{false,true})for(boolean shield:new boolean[]{false,true})
            check(LindverLateSkillRules.shieldAllowsAerial(solo,owner,shield)==(solo||(owner&&shield)),"linked shield gate and standalone exception");
        for(int offset=0;offset<20;offset++) {
            int holdHits=0;boolean already=false;
            for(long held=0;held<=65;held++) {
                if(LindverLateSkillRules.holdHit(held,already)) { already=true;holdHits++;check(held==30,"hold hit at world tick thirty"); }
                check(LindverLateSkillRules.holdFinished(held)==(held>=60),"hold lasts sixty world ticks");
            }
            check(holdHits==1,"hold damage once");
        }
        UUID owner=UUID.randomUUID(),other=UUID.randomUUID();
        check(LindverLateSkillRules.samePin(owner,owner,2,2),"current owner/cast owns pin");
        check(!LindverLateSkillRules.samePin(owner,other,2,2),"another caster cannot release pin");
        check(!LindverLateSkillRules.samePin(owner,owner,3,2),"old cast cannot own pin");
        check(!LindverLateSkillRules.samePin(owner,null,2,2),"missing owner is invalid");
        Random random=new Random(912);
        for(int run=0;run<1000;run++) {
            int[] waves=new int[5];double previous=0;
            while(previous<106) {
                double elapsed=previous+1+random.nextDouble()*.99;
                for(int w=0;w<5;w++)if(LindverLateSkillRules.crossed(previous,elapsed,30+w*10))waves[w]++;
                previous=elapsed;
            }
            int orbs=0;for(int wave:waves){check(wave==1,"one crossing per homing wave");orbs+=wave*5;}
            check(orbs==25,"five simultaneous five-orb waves");
        }
        check(!LindverLateSkillRules.finite(Double.NaN,0,1),"reject invalid coordinates");
        for(long born:new long[]{0,7,1001}) {
            check(!LindverLateSkillRules.trapExpired(born+119,born),"trap remains live through tick 119");
            check(LindverLateSkillRules.trapExpired(born+120,born),"trap expires exactly at tick 120");
            check(LindverLateSkillRules.trapExpired(born+150,born),"missed callback cannot extend trap lifetime");
        }
        System.out.println("PASS: "+checks+" Skill 9-12 regression assertions; full Minecraft integration remains untested.");
    }
}
