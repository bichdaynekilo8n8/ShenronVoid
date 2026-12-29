package com.bich.shenron.entity.ai;

import java.util.UUID;

/** Phase-1 policy and per-boss FSM. No world/entity references or persisted combat queues. */
public final class ShenronPhase1TacticalRules {
    public static final int FOLLOW_UP_TICKS=4;
    public static final int SAMPLE_INTERVAL=2, OBSERVE_TICKS=2, RECOVERY_TICKS=4,
            TURN_RECOVERY_TICKS=8, REPOSITION_TICKS=4, COMBO_TIMEOUT=110,
            PULSE_COOLDOWN=32, STRIKE_COOLDOWN=22, TELEPORT_COOLDOWN=64;
    public static final double SAFE_HEAL_RANGE=8, RANGED_RANGE=28, TELEPORT_RANGE=24, MAX_LEAD=2.0,
            MAX_LEAD_DISTANCE=1.25, TURN_RATE=18, START_ANGLE=45, SLASH_HALF_ANGLE=55;
    public static final double MELEE_SPACING=.95, STRAFE_STEP=.25;
    public static final int AIM_LOCK_BEFORE_IMPACT=3;
    public enum State { IDLE, APPROACH, OBSERVE, ATTACK, RECOVERY, REPOSITION }
    public enum Combo { NONE, CHASE, DEFENSE, SURVIVAL }
    public enum Teleport { NONE, CHASE, ESCAPE, SIGHT }
    public record Context(UUID target, double distance, double height, boolean sight, boolean melee,
                          double angle, double health, double shield, boolean blocking,
                          boolean moving, boolean retreating, boolean healing, boolean still,
                          int dodges, double lateralBias, boolean healReady, boolean busy) { }
    public record Cooldowns(int pulse,int strike,int teleport) { }
    private com.bich.shenron.combat.SkillCoverage coverage = new com.bich.shenron.combat.SkillCoverage();
    public com.bich.shenron.combat.SkillCoverage coverage(){return coverage;}
    public void restoreCoverage(com.bich.shenron.combat.SkillCoverage value){coverage=value;}
    private State state=State.IDLE;
    private Combo combo=Combo.NONE;
    private Teleport teleport=Teleport.NONE;
    private UUID target;
    private long until, expires, pulseReady, strikeReady, teleportReady;
    private int attacks, comboStep;
    private boolean repositionAfterRecovery;
    private Action previous;
    private Action offered;
    private final com.bich.shenron.combat.TacticalOpportunityPlan opportunity=new com.bich.shenron.combat.TacticalOpportunityPlan();

    public ShenronPhase1TacticalRules() { }
    public State state(){return state;}
    public Combo combo(){return combo;}
    public Teleport teleport(){return teleport;}
    public Action offered(){return offered;}
    public Cooldowns cooldowns(long now){return new Cooldowns((int)Math.max(0,pulseReady-now),
            (int)Math.max(0,strikeReady-now),(int)Math.max(0,teleportReady-now));}
    public void restoreCooldowns(long now,int pulse,int strike,int teleport){
        pulseReady=now+Math.max(0,Math.min(PULSE_COOLDOWN,pulse));
        strikeReady=now+Math.max(0,Math.min(STRIKE_COOLDOWN,strike));
        teleportReady=now+Math.max(0,Math.min(TELEPORT_COOLDOWN,teleport));
    }
    public double desiredRange(){return combo==Combo.SURVIVAL ? SAFE_HEAL_RANGE+2 : opportunity.range(MELEE_SPACING);}
    public void reset(){state=State.IDLE;combo=Combo.NONE;teleport=Teleport.NONE;target=null;
        offered=null;opportunity.reset();attacks=comboStep=0;repositionAfterRecovery=false;until=expires=pulseReady=strikeReady=teleportReady=0;previous=null;}
    private void forgetTarget(){
        long pulse=pulseReady,strike=strikeReady,blink=teleportReady;
        reset();pulseReady=pulse;strikeReady=strike;teleportReady=blink;
    }
    public void lostTarget(){forgetTarget();}
    private void enter(State next,long now,int duration){state=next;until=now+duration;offered=null;teleport=Teleport.NONE;}
    public void interrupted(long now){opportunity.cancel(now);combo=Combo.NONE;comboStep=0;attacks=0;repositionAfterRecovery=true;enter(State.RECOVERY,now,RECOVERY_TICKS);}

    /** Sampled observable facts, never client inputs. Every waiting state has a deadline. */
    public void update(Context c,long now,double roll){
        offered=null;teleport=Teleport.NONE;
        if(c==null||c.target==null||!Double.isFinite(c.distance)||c.distance<0||c.distance>96
                ||!Double.isFinite(c.height)||!Double.isFinite(c.angle)||!Double.isFinite(c.health)
                ||!Double.isFinite(c.shield)){forgetTarget();return;}
        if(!c.target.equals(target)){forgetTarget();target=c.target;enter(State.APPROACH,now,0);}
        if(c.busy){state=State.ATTACK;return;}
        opportunity.update(c.distance,now);
        if(combo!=Combo.NONE&&now>expires){combo=Combo.NONE;comboStep=0;attacks=0;enter(State.REPOSITION,now,REPOSITION_TICKS);}
        if(state==State.ATTACK){interrupted(now);return;} // A goal disappeared without completion.
        if(state==State.RECOVERY){
            if(now<until)return;
            boolean reposition=repositionAfterRecovery||attacks>=2;repositionAfterRecovery=false;
            if(attacks>=2){attacks=0;combo=Combo.NONE;comboStep=0;}
            enter(reposition?State.REPOSITION:State.APPROACH,now,reposition?REPOSITION_TICKS:0);
        }
        if(state==State.REPOSITION){if(now<until)return;enter(State.APPROACH,now,0);}
        if(c.healReady&&c.health<=.65&&combo==Combo.NONE){combo=Combo.SURVIVAL;expires=now+COMBO_TIMEOUT;comboStep=0;}
        if(combo==Combo.SURVIVAL){
            if(c.healReady&&c.distance>=SAFE_HEAL_RANGE&&c.distance<=RANGED_RANGE){offer(Action.PHASE1_HEAL);return;}
            if(now>=teleportReady&&comboStep==0&&c.distance<=TELEPORT_RANGE){teleport=Teleport.ESCAPE;return;}
            if(!c.healReady){combo=Combo.NONE;comboStep=0;}
        }
        if(combo==Combo.CHASE&&comboStep==1&&now>=teleportReady){
            if(c.melee&&c.sight)comboStep=2;
            else if(c.distance<=TELEPORT_RANGE){teleport=c.sight?Teleport.CHASE:Teleport.SIGHT;return;}
        }
        if((!c.sight||c.distance>14)&&c.distance<=TELEPORT_RANGE&&now>=teleportReady){teleport=c.sight?Teleport.CHASE:Teleport.SIGHT;return;}
        if(!c.sight){state=State.APPROACH;return;}
        if(combo==Combo.NONE&&c.distance<5&&now>=pulseReady
                &&coverage.uses("VOID_SLASH")>coverage.uses("VOID_PULSE")
                &&coverage.uses("VOID_SLASH")+coverage.uses("ABYSS_STRIKE")>=2+2*coverage.uses("VOID_PULSE"))
            opportunity.prepare("VOID_PULSE",7,c.distance,now);
        if(combo==Combo.NONE&&!c.melee&&c.distance>1.35
                &&2L*coverage.uses("VOID_SLASH")<coverage.uses("ABYSS_STRIKE"))
            opportunity.prepare("VOID_SLASH",.3,c.distance,now);
        // Reserve a bounded locomotion window; another melee windup would lock movement again.
        if(opportunity.waitForMovement(c.distance,c.height,now)
                ||"VOID_SLASH".equals(opportunity.skill())&&!c.melee&&opportunity.needsMovement(c.distance,c.height)){
            state=State.APPROACH;return;
        }
        if(state==State.APPROACH){enter(State.OBSERVE,now,OBSERVE_TICKS);return;}
        if(state==State.OBSERVE&&now<until)return;
        boolean followUp=(combo==Combo.DEFENSE||combo==Combo.CHASE)&&comboStep>=2;
        int slash=c.melee&&c.angle<=START_ANGLE?110:0;
        int strike=now>=strikeReady&&c.distance<=RANGED_RANGE&&Math.abs(c.height)<12
                ?30+(c.blocking?110:0)+(c.retreating?45:0)+(c.dodges>=2?45:0)+(Math.abs(c.lateralBias)>.45?25:0):0;
        int pulse=now>=pulseReady&&c.distance>=5&&c.distance<=RANGED_RANGE
                ?45+(c.distance>=10?40:0)+(Math.abs(c.height)>2?45:0)+(c.healing?85:0)
                    +(c.still?25:0)+(c.retreating?35:0)+(c.shield<.3?20:0):0;
        if(previous==Action.ABYSS_STRIKE)strike=(int)(strike*.55);
        if(previous==Action.VOID_PULSE)pulse=(int)(pulse*.55);
        if (followUp && slash > 0) slash += 35;
        // Context dominates; a small weighted choice among competitive candidates avoids a script.
        int heal = c.healReady && combo == Combo.NONE && c.distance >= SAFE_HEAL_RANGE
                && c.distance <= RANGED_RANGE ? 12 + (int) (64 * (1 - c.health)) : 0;
        int best=Math.max(Math.max(heal,slash),Math.max(strike,pulse));
        if(best==0){state=State.APPROACH;return;}
        int covered=coverage.choose(new String[]{"VOID_SLASH","ABYSS_STRIKE","VOID_PULSE","PHASE1_HEAL"},
                new int[]{slash,strike,pulse,heal},new boolean[4],roll,followUp?"VOID_SLASH":opportunity.skill());
        if(covered>=0){offer(Action.values()[covered]);return;}
        state=State.APPROACH;
    }
    private void offer(Action action){offered=action;teleport=Teleport.NONE;
        if(action==Action.PHASE1_HEAL)coverage.offered(action.name());}
    public void started(Action action,Context c,long now){
        coverage.begin(action.name());
        opportunity.committed(action.name(),now);
        previous=action;offered=null;state=State.ATTACK;
        if(action!=Action.PHASE1_HEAL)attacks++;
        if(action==Action.VOID_PULSE){pulseReady=now+PULSE_COOLDOWN;
            if(c.retreating&&attacks<2){combo=Combo.CHASE;comboStep=1;expires=now+COMBO_TIMEOUT;}}
        if(action==Action.ABYSS_STRIKE){strikeReady=now+STRIKE_COOLDOWN;
            if(c.blocking&&attacks<2){combo=Combo.DEFENSE;comboStep=2;expires=now+COMBO_TIMEOUT;}}
        if(action==Action.VOID_SLASH||action==Action.PHASE1_HEAL){combo=Combo.NONE;comboStep=0;}
    }
    public void finished(long now,boolean escaped){
        if(escaped&&combo==Combo.DEFENSE){combo=Combo.NONE;comboStep=0;}
        if(!escaped){
            if(attacks>=2){attacks=0;combo=Combo.NONE;comboStep=0;}
            repositionAfterRecovery=false;
            enter(State.OBSERVE,now,FOLLOW_UP_TICKS);return;
        }
        repositionAfterRecovery=escaped;
        enter(State.RECOVERY,now,attacks>=2?TURN_RECOVERY_TICKS:RECOVERY_TICKS);
    }
    public void teleportStarted(long now){state=State.ATTACK;offered=null;teleportReady=now+TELEPORT_COOLDOWN;}
    public void teleportFinished(long now,boolean landed,boolean escape){
        if(!landed){interrupted(now);return;}
        if(escape){combo=Combo.SURVIVAL;comboStep=1;expires=now+COMBO_TIMEOUT;}
        else if(combo==Combo.CHASE)comboStep=2;
        enter(State.OBSERVE,now,FOLLOW_UP_TICKS);
    }

    public enum Action { VOID_SLASH, ABYSS_STRIKE, VOID_PULSE, PHASE1_HEAL }

    public static Action select(double distance, double height, double missingHealth,
                                double shieldRatio, boolean healReady, boolean blocking,
                                boolean moving, int dodges, Action previous) {
        if (!Double.isFinite(distance) || !Double.isFinite(height)
                || !Double.isFinite(missingHealth) || !Double.isFinite(shieldRatio))
            return Action.VOID_PULSE;

        int slash = distance <= 4.0D && Math.abs(height) <= 2.0D ? 95 : 5;
        int strike = 65 + (blocking ? 55 : 0) + (dodges >= 2 ? 55 : 0)
                + (moving && distance <= 16.0D ? 15 : 0);
        int pulse = distance >= 12.0D || height > 2.0D ? 130
                : distance > 4.0D ? 95 : 25;
        int heal = healReady && distance >= SAFE_HEAL_RANGE && missingHealth > 0.0D
                ? (missingHealth >= 0.5D ? 200
                : missingHealth >= 0.3D ? 145
                : missingHealth >= 0.2D && shieldRatio < 0.4D ? 125 : 50)
                : Integer.MIN_VALUE;
        if (previous == Action.ABYSS_STRIKE) strike -= 24;
        if (previous == Action.VOID_PULSE) pulse -= 20;
        if (previous == Action.VOID_SLASH) slash -= 12;
        if (heal >= Math.max(slash, Math.max(strike, pulse))) return Action.PHASE1_HEAL;
        if (strike >= slash && strike >= pulse) return Action.ABYSS_STRIKE;
        if (pulse >= slash) return Action.VOID_PULSE;
        return Action.VOID_SLASH;
    }
}
