package com.bich.shenron.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Persistent diversity over hard-eligible opportunities, not a cast scheduler. */
public final class SkillCoverage {
    public enum Role { MELEE, RANGED, AOE, MOBILITY, DEFENSE, HEAL, SUMMON, CONTROL, COUNTER, COMBO, ULTIMATE }
    public static Role role(String skill){
        return switch(skill){
            case "VOID_SLASH","INHERITED_SLASH","MELEE" -> Role.MELEE;
            case "ABYSS_STRIKE","SKY_LASERS","DARK_METEOR","AIR_SLASH_BARRAGE","GIANT_ARROW","PHASE3_BEAM","2","3" -> Role.RANGED;
            case "VOID_PULSE","ABYSS_NOVA","RADIAL_SLASH","TORNADO_FIELD","THUNDERSTORM","METEOR_SHOWER","5","6" -> Role.AOE;
            case "VOID_TELEPORT","RANDOM_TELEPORT","12" -> Role.MOBILITY;
            case "ORBITAL_SHIELDS","SHIELD_RESTORATION","TEMPORAL_DOMINION","1" -> Role.DEFENSE;
            case "PHASE1_HEAL","INHERITED_HEAL" -> Role.HEAL;
            case "SHADOW_CLONES","PHASE3_CLONES","LINDVER_SHADOW","GIANT_SHADOW","PHASE5_MIRROR","WARDEN_SUMMON","13" -> Role.SUMMON;
            case "AREA_CURSE","VOID_GRASP","THROAT_GRAB","BLACK_HOLE","VOID_ORB","INJURY_PUNCH","TEMPORAL_DOMAIN","ABSOLUTE_COMMAND","ABYSS_VORTEX","4","9","11" -> Role.CONTROL;
            case "COUNTER_BURST","REFLECT_SHIELD","ABSORPTION_PUNISH","REALITY_INVERSION" -> Role.COUNTER;
            case "GIANT_SWORD","ABYSS_SCYTHE","7","8","10" -> Role.COMBO;
            case "ABSOLUTE_ANNIHILATION","CELESTIAL_ANNIHILATION","LINDVER_SHADOW_ULTIMATE","14" -> Role.ULTIMATE;
            default -> throw new IllegalArgumentException("Unknown skill: "+skill);
        };
    }
    public static final int MAX_MISSES = 32;
    private final Map<String, State> states = new HashMap<>();
    private String previous = "";
    private int streak;
    private int longestStreak;
    private long decisions;
    public static final class State {
        public int uses, misses, eligible, offered, attempted, completed, interrupted, failed, hits;
        public int started;
        public boolean active, released;
        public int retry, failures;
        public String blocked = "";
        public long lastCommittedAt=-1;
        public long lastCommittedDecision;
    }
    public State state(String skill) { return states.computeIfAbsent(skill, k -> new State()); }
    public int uses(String skill) { State s=states.get(skill);return s==null?0:s.uses; }
    public int misses(String skill) { State s=states.get(skill);return s==null?0:s.misses; }
    public int streak() { return streak; }
    public int longestStreak(){return longestStreak;}
    public long decisions(){return decisions;}
    public void restoreDecisions(long value){decisions=Math.max(0,value);}
    public void restoreLongestStreak(int value){longestStreak=Math.max(streak,Math.max(0,value));}
    public String previous() { return previous; }
    public void restoreHistory(String skill, int repeats) { previous=skill; streak=Math.max(0,repeats); }
    public void restore(String skill, int used, int missed) {
        State s=state(skill); s.uses=Math.max(0,used); s.misses=Math.max(0,Math.min(MAX_MISSES,missed));
    }
    public Set<String> skills() { return Set.copyOf(states.keySet()); }
    private static int inc(int value) { return Math.min(Integer.MAX_VALUE-1,Math.max(0,value))+1; }
    public void blocked(String skill,String reason) { state(skill).blocked=reason; }
    public void offered(String skill){
        State s=state(skill);s.eligible=inc(s.eligible);s.offered=inc(s.offered);s.blocked="";
    }
    public void attempted(String skill) { State s=state(skill); s.attempted=inc(s.attempted); }
    public void failed(String skill,String reason) {
        State s=state(skill); s.failed=inc(s.failed); s.failures=Math.min(4,s.failures+1);
        s.retry=1<<s.failures; s.blocked=reason;
    }
    /** Record an instant action that begins and releases at the same event. */
    public void started(String skill) {
        started(skill,-1);
    }
    public void started(String skill,long now) {
        begin(skill);
        release(skill,now);
    }
    public void begin(String skill) {
        State s=state(skill);
        if(s.active)finished(skill,false,false);
        s.started=inc(s.started);
        s.active=true;
        s.released=false;
    }
    public void release(String skill,long now) {
        State s=state(skill);
        if(!s.active||s.released)return;
        s.released=true;
        s.uses=inc(s.uses); s.misses=0; s.retry=s.failures=0; s.blocked="";
        s.lastCommittedAt=now;
        s.lastCommittedDecision=decisions;
        streak=skill.equals(previous)?inc(streak):1; previous=skill;
        longestStreak=Math.max(longestStreak,streak);
    }
    public void finished(String skill,boolean completed,boolean hit) {
        State s=state(skill);
        if(!s.active)return;
        s.active=false;
        if(!s.released){failed(skill,"ENDED_BEFORE_RELEASE");return;}
        if(completed)s.completed=inc(s.completed); else s.interrupted=inc(s.interrupted);
        if(hit)s.hits=inc(s.hits);
    }
    /** Zero means hard-ineligible. Soft preferences retain a positive score.
     * Normalized utility prevents 3000:1 points erasing diversity. Aging continues after every cast.
     * Failed starts back off without clearing debt. The caller supplies its existing random sample.
     */
    public int choose(String[] skills,int[] weights,boolean[] rare) { return choose(skills,weights,rare,.5); }
    public int choose(String[] skills,int[] weights,boolean[] rare,double roll) {
        return choose(skills,weights,rare,roll,null);
    }
    public int choose(String[] skills,int[] weights,boolean[] rare,double roll,String prepared) {
        if(skills.length!=weights.length||skills.length!=rare.length)throw new IllegalArgumentException("pool lengths");
        int max=0,leastUsed=Integer.MAX_VALUE;
        boolean alternative=false;
        for(int i=0;i<weights.length;i++){
            max=Math.max(max,weights[i]);
            if(weights[i]>0&&state(skills[i]).retry==0){
                leastUsed=Math.min(leastUsed,uses(skills[i]));
                alternative|=!skills[i].equals(previous);
            }
        }
        if(max==0)return -1;
        decisions=Math.min(Long.MAX_VALUE-1,decisions)+1;
        double best=Double.NEGATIVE_INFINITY;
        int winner=-1, oldestDebt=0;
        double noise=Double.isFinite(roll)?Math.max(0,Math.min(.999999,roll)):.5;
        for(int i=0;i<skills.length;i++) {
            State s=state(skills[i]);
            if(weights[i]<=0)continue;
            offered(skills[i]);
            if(s.retry>0){s.retry--;continue;}
            int debt=s.misses;
            s.misses=Math.min(MAX_MISSES,s.misses+1);
            if(alternative&&streak>=2&&skills[i].equals(previous))continue;
            double utility=.4+.6*Math.sqrt((double)weights[i]/max);
            noise=(noise*.754877666+.569840291)%1;
            if(debt>=12){
                long last=winner<0?Long.MAX_VALUE:state(skills[winner]).lastCommittedDecision;
                double tieBreak=utility+.15*noise;
                if(oldestDebt<12||debt>oldestDebt||debt==oldestDebt
                        &&(s.lastCommittedDecision<last||s.lastCommittedDecision==last&&tieBreak>best)){
                    oldestDebt=debt;
                    winner=i;
                    best=tieBreak;
                }
                continue;
            }
            if(oldestDebt>=12)continue;
            double repeat=skills[i].equals(previous)?Math.min(.8,.35+.15*streak):0;
            double opening=rare[i]&&(s.uses==0||s.misses>=4)?.85:0;
            double synergy=skills[i].equals(prepared)?4:0;
            // Time spent blocked accrues bounded recency value, paid only on a real legal opening.
            double recency=Math.min(4,Math.max(0,decisions-s.lastCommittedDecision)*.06);
            // Spend a real legal opening on unseen/underused skills before replaying favorites.
            // Native eligibility, tactical combos and failed-start backoff still apply.
            double debut=s.uses==0?3:0;
            double overuse=Math.min(2.5,Math.max(0,s.uses-(long)leastUsed)*.30);
            double score=utility+.18*debt+recency+opening+debut+synergy-repeat-overuse+.15*noise*utility;
            if(score>best){best=score;winner=i;}
        }
        return winner;
    }
}
