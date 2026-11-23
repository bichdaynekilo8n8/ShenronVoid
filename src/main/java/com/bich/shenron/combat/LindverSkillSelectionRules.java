package com.bich.shenron.combat;

/** Pure weighted AI selector: stable order is part of the combat contract. */
public final class LindverSkillSelectionRules {
    private LindverSkillSelectionRules() { }
    public enum CombatState { OBSERVE, PURSUE, FLANK, ATTACK, CHAIN, RECOVER, REPOSITION }
    public enum Intent { PURSUE, FLANK, PRESSURE, PUNISH, DISENGAGE, RAGE_PREPARE, ULTIMATE }
    public static final int SAMPLE_TICKS=2, OBSERVE_TICKS=2, RECOVERY_TICKS=4,
            COMBO_TIMEOUT=320, COMBO_COOLDOWN=220, TRAP_ESCAPE_TICKS=80,
            SHADOW_WARNING_TICKS=10, FALL_WARNING_TICKS=30;
    public static final double MAX_LEAD=1.2, START_ANGLE=55, AIM_TURN_DEGREES=6, ORB_TURN_DEGREES=8;
    public record Context(java.util.UUID target,double distance,double height,boolean visible,
                          boolean moving,boolean blocking,boolean healing,boolean retreating,
                          double lateral,double health,int rage,int marks,boolean stunned,double angle) { }
    /** Per-body policy on the existing controller clock; contains no scheduler/world references. */
    public static final class Behavior {
        private CombatState state=CombatState.OBSERVE;
        private Intent intent=Intent.PRESSURE;
        private java.util.UUID target;
        private long until,expires,comboReady,nextSample,controlReady;
        private int next,combo;
        private double lateral,retreat,stationary,healing;
        private Context context;
        public final TacticalOpportunityPlan opportunity=new TacticalOpportunityPlan();
        public CombatState state(){return state;}
        public Intent intent(){return intent;}
        public int next(){return next;}
        public void reset(){state=CombatState.OBSERVE;intent=Intent.PRESSURE;target=null;context=null;
            opportunity.reset();
            until=expires=comboReady=nextSample=controlReady=0;next=combo=0;lateral=retreat=stationary=healing=0;}
        public void lost(long now){long cooldown=comboReady,control=controlReady;reset();comboReady=cooldown;controlReady=control;until=now+OBSERVE_TICKS;}
        public boolean ready(long now){return context!=null&&now>=until&&state!=CombatState.ATTACK&&state!=CombatState.CHAIN
                &&state!=CombatState.RECOVER&&state!=CombatState.REPOSITION;}
        public void observe(Context c,boolean busy,long now){
            if(c==null||c.target==null||!Double.isFinite(c.distance)||c.distance<0||c.distance>128){lost(now);return;}
            if(!c.target.equals(target)){lost(now);target=c.target;nextSample=now;}
            if(now<nextSample)return;nextSample=now+SAMPLE_TICKS;context=c;
            if(!busy)opportunity.update(c.distance,now);
            if(c.visible){
                lateral=lateral*.85+Math.max(-1,Math.min(1,c.lateral))*.15;
                retreat=retreat*.9+(c.retreating?.1:0);stationary=stationary*.9+(!c.moving?.1:0);healing=healing*.9+(c.healing?.1:0);
            }else{lateral*=.85;retreat*=.9;stationary*=.9;healing*=.9;}
            if(next!=0&&now>expires){next=combo=0;}
            if(c.rage>=70){next=combo=0;}
            intent=c.rage==100?Intent.ULTIMATE:c.rage>=70?Intent.RAGE_PREPARE:
                    c.health<.3&&c.distance<4?Intent.DISENGAGE:!c.visible||c.distance>12||retreat>.4?Intent.PURSUE:
                    c.healing||healing>.4||c.blocking||stationary>.55?Intent.PUNISH:
                    Math.abs(lateral)>.4?Intent.FLANK:Intent.PRESSURE;
            if(busy)return;
            if(state==CombatState.ATTACK||state==CombatState.CHAIN){interrupted(now);return;}
            if(state==CombatState.OBSERVE||state==CombatState.PURSUE||state==CombatState.FLANK)
                state=intent==Intent.PURSUE?CombatState.PURSUE:intent==Intent.FLANK||intent==Intent.DISENGAGE
                        ||intent==Intent.RAGE_PREPARE?CombatState.FLANK:CombatState.OBSERVE;
            if(now<until)return;
            state=intent==Intent.PURSUE?CombatState.PURSUE:intent==Intent.FLANK||intent==Intent.DISENGAGE
                    ||intent==Intent.RAGE_PREPARE?CombatState.FLANK:CombatState.OBSERVE;
        }
        public boolean eligible(int skill,Context c,long now){
            if(c==null||c.target==null||!c.target.equals(target))return false;
            if(skill==14)return c.rage==100&&c.visible&&c.distance<=36&&c.angle<=START_ANGLE;
            if((skill==9||skill==11)&&(c.stunned||now<controlReady))return false;
            return switch(skill){
                case -1 -> c.visible&&c.distance<=5.5&&c.angle<=START_ANGLE;
                case 1 -> c.rage<70&&c.distance>=5&&c.distance<=20;
                case 2 -> c.visible&&c.distance>=4&&c.angle<=START_ANGLE;
                case 3 -> c.visible&&c.distance>=7;
                case 6 -> c.visible&&(!c.moving||c.healing||c.blocking||stationary>.5);
                case 8 -> c.health<.3&&c.visible&&c.distance<=8;
                case 9 -> c.visible&&c.distance<=9&&(c.retreating||Math.abs(lateral)>.35||c.distance<5);
                case 11 -> c.visible; // Native rush owns its range, floor and locked bearing.
                case 12 -> c.rage<70&&c.visible;
                case 13 -> c.angle<=75;
                default -> true;
            };
        }
        public double weight(int skill,Context c,long now){
            if(!eligible(skill,c,now))return 0;
            double factor=1;
            if(skill==next&&now<=expires)factor*=3.5;
            if(Integer.toString(skill).equals(opportunity.skill()))factor*=3;
            if(c.marks<=2&&(skill==2||skill==5))factor*=1.5;
            if(c.marks>=3&&c.marks<=6&&(skill==4||skill==7))factor*=1.6;
            if(c.marks==6&&(skill==-1||skill==2)&&c.visible)factor*=1.4;
            if(skill==11&&c.angle>START_ANGLE)factor*=.6;
            if(skill==12&&Math.abs(c.height)<=3&&c.distance<16)factor*=.35;
            factor*=switch(intent){
                case PURSUE -> skill==4||skill==7||skill==11?2:1;
                case FLANK -> skill==5||skill==9||skill==3?1.7:1;
                case PUNISH -> skill==6||skill==11||skill==-1?1.8:1;
                case DISENGAGE -> skill==9||skill==2?2:1;
                case RAGE_PREPARE -> skill==2||skill==-1?1.8:skill==4||skill==6||skill==10||skill==12?.35:1;
                default -> 1;
            };
            return factor;
        }
        public void started(int skill,long now){if(next!=0&&next!=skill){next=combo=0;}
            opportunity.committed(Integer.toString(skill),now);
            state=next==skill?CombatState.CHAIN:CombatState.ATTACK;if(next==skill)next=0;}
        public void finished(int skill,boolean completed,long now){
            if(!completed){interrupted(now);return;}
            if(skill==9){if(combo!=3)next=combo=0;else controlReady=Math.max(controlReady,now+TRAP_ESCAPE_TICKS);}
            else if(skill==5&&now>=comboReady){combo=1;next=4;expires=now+COMBO_TIMEOUT;comboReady=now+COMBO_COOLDOWN;}
            else if(skill==4&&combo==1){next=2;expires=now+COMBO_TIMEOUT;}
            else if(skill==3&&now>=comboReady){combo=2;next=7;expires=now+COMBO_TIMEOUT;comboReady=now+COMBO_COOLDOWN;}
            else if(skill==1&&now>=comboReady){combo=4;next=2;expires=now+COMBO_TIMEOUT;comboReady=now+COMBO_COOLDOWN;}
            else if(skill==2||skill==7||skill==11||skill==14){next=combo=0;}
            state=CombatState.RECOVER;
            until=now+switch(skill){
                case -1,1,2,9 -> 4;
                default -> 8;
            };
        }
        public void trapHit(java.util.UUID victim,long now){
            if(target==null||!target.equals(victim))return;
            controlReady=now+TRAP_ESCAPE_TICKS;
            if(now<comboReady)return;
            combo=3;next=11;expires=now+COMBO_TIMEOUT;comboReady=now+COMBO_COOLDOWN;
        }
        public void interrupted(long now){opportunity.cancel(now);next=combo=0;state=CombatState.RECOVER;until=now+RECOVERY_TICKS;}
    }

    // Existing controller pool: skills 2..13, buff #1, basic melee.
    public static String coverageSkill(int index) {
        return index<12?Integer.toString(index+2):index==12?"1":"MELEE";
    }
    public static int chooseCoverage(int[] weights, SkillCoverage coverage, boolean comboPending) {
        return chooseCoverage(weights,coverage,comboPending,null);
    }
    public static int chooseCoverage(int[] weights, SkillCoverage coverage, boolean comboPending,String prepared) {
        String[] names=new String[weights.length];
        boolean[] rare=new boolean[weights.length];
        for(int i=0;i<names.length;i++){
            names[i]=coverageSkill(i);
            rare[i]=i==6||i==9; // Low-health claw and the geometry-checked Impale rush.
        }
        return coverage.choose(names,weights,rare,.5,prepared);
    }

    public static int eligibleWeight(int base, int eligibility, boolean offCooldown) {
        return eligibility > 0 && offCooldown ? Math.max(0, base) : 0;
    }

    public static int totalWeight(int... weights) {
        int sum = 0;
        for (int weight : weights) sum = Math.addExact(sum, Math.max(0, weight));
        return sum;
    }

    /** A roll selects exactly one nonzero channel; -1 means no eligible action. */
    public static int choose(int roll, int... weights) {
        if (roll < 0 || roll >= totalWeight(weights)) return -1;
        for (int i = 0; i < weights.length; i++) {
            int weight = Math.max(0, weights[i]);
            if (roll < weight) return i;
            roll -= weight;
        }
        return -1;
    }

    /** Context scores win; eligible-but-skipped moves get a bounded coverage guarantee. */
    public static int choosePriority(int[] weights, int[] missedOffers) {
        if (weights == null || missedOffers == null || weights.length != missedOffers.length)
            return -1;
        int winner = -1;
        double best = -1;
        boolean urgent = false;
        int longestWait = -1;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] <= 0) continue;
            int misses = Math.max(0, Math.min(4096, missedOffers[i]));
            boolean starving = misses >= 12;
            if (urgent && !starving) continue;
            double priority = weights[i] * (1.0D + Math.min(12, misses) * 0.12D);
            // Oldest eligible action wins among overdue actions. Comparing
            // only base weight would starve rare moves indefinitely.
            if ((starving && !urgent) || winner < 0
                    || (starving && urgent && misses > longestWait)
                    || (starving == urgent && misses == longestWait && priority > best)
                    || (!starving && !urgent && priority > best)) {
                winner = i;
                best = priority;
                urgent = starving;
                longestWait = misses;
            }
        }
        return winner;
    }
}
