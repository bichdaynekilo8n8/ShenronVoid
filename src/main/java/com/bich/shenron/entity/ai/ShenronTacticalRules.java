package com.bich.shenron.entity.ai;

/** Pure tactical policy. Existing weights, damage, animations and cooldowns remain authoritative. */
public final class ShenronTacticalRules {
    private ShenronTacticalRules() { }

    public enum Strategy { PRESSURE, ZONE_CONTROL, TRAP, PUNISH, COUNTER, RECOVER, REPOSITION }
    static int recoveryAfter(String skill){
        return switch(skill){
            case "INHERITED_SLASH","INHERITED_HEAL","VOID_TELEPORT","RANDOM_TELEPORT",
                    "COUNTER_BURST","REFLECT_SHIELD","TEMPORAL_DOMINION" -> 4;
            default -> 8;
        };
    }

    /** Phase 2 extends the Phase-1 lifecycle and memory, retaining the existing skill executor. */
    public static class Phase2 {
        public static final int SAMPLE_TICKS=ShenronPhase1TacticalRules.SAMPLE_INTERVAL,
                OBSERVE_TICKS=ShenronPhase1TacticalRules.OBSERVE_TICKS,
                RECOVERY_TICKS=ShenronPhase1TacticalRules.RECOVERY_TICKS,
                REPOSITION_TICKS=ShenronPhase1TacticalRules.REPOSITION_TICKS,
                COMBO_TICKS=160, COMBO_COOLDOWN=160, CONTROL_GRACE=160,
                SHADOW_INTERVAL=32, SHADOW_LIFETIME=1800, SLASH_INTERVAL=24;
        public static final double SAFE_HEAL_RANGE=ShenronPhase1TacticalRules.SAFE_HEAL_RANGE,
                PREDICTION_TICKS=ShenronPhase1TacticalRules.MAX_LEAD,
                MAX_LEAD=ShenronPhase1TacticalRules.MAX_LEAD_DISTANCE, AIM_ERROR=.35;
        private static final Strategy[] STRATEGIES=Strategy.values();
        private static final double PRESSURE_WEIGHT=1.4, ZONE_WEIGHT=3.2, TRAP_WEIGHT=2.4,
                PUNISH_WEIGHT=2.8, RECOVER_WEIGHT=4, COUNTER_WEIGHT=6, REPOSITION_WEIGHT=2.2;
        private ShenronPhase1TacticalRules.State state=ShenronPhase1TacticalRules.State.IDLE;
        private Strategy strategy=Strategy.PRESSURE;
        private java.util.UUID target;
        private long nextSample, slashReady;
        protected long until, comboUntil, comboReady, controlReady;
        private int casts;
        protected String next, combo, last="";
        private Situation context;
        private ShenronCombatMemory.Habits habits=ShenronCombatMemory.Habits.EMPTY;
        private boolean controlled, counter;
        public final com.bich.shenron.combat.TacticalOpportunityPlan opportunity=new com.bich.shenron.combat.TacticalOpportunityPlan();

        public Strategy strategy(){return strategy;}
        public ShenronPhase1TacticalRules.State state(){return state;}
        public String next(){return next;}
        public String combo(){return combo;}
        public record Cooldowns(int combo,int control,int slash) { }
        public Cooldowns cooldowns(long now){return new Cooldowns((int)Math.max(0,comboReady-now),
                (int)Math.max(0,controlReady-now),(int)Math.max(0,slashReady-now));}
        public void restoreCooldowns(long now,int combo,int control,int slash){
            comboReady=now+Math.max(0,Math.min(COMBO_COOLDOWN,combo));
            controlReady=now+Math.max(0,Math.min(CONTROL_GRACE,control));
            slashReady=now+Math.max(0,Math.min(SLASH_INTERVAL,slash));
        }
        public void reset(){state=ShenronPhase1TacticalRules.State.IDLE;target=null;context=null;next=combo=null;
            opportunity.reset();
            nextSample=until=comboUntil=comboReady=controlReady=slashReady=0;casts=0;last="";
            habits=ShenronCombatMemory.Habits.EMPTY;controlled=counter=false;strategy=Strategy.PRESSURE;}
        protected void cancelPlan(){next=combo=null;comboUntil=0;}
        public void lostTarget(long now){cancelPlan();target=null;context=null;casts=0;
            opportunity.cancel(now);
            habits=ShenronCombatMemory.Habits.EMPTY;controlled=counter=false;
            state=ShenronPhase1TacticalRules.State.IDLE;nextSample=now;}
        public boolean controlOpen(long now){return now>=controlReady&&!controlled;}
        public boolean ready(long now){return context!=null&&(state==ShenronPhase1TacticalRules.State.OBSERVE
                ||state==ShenronPhase1TacticalRules.State.APPROACH)&&now>=until;}
        public boolean basicReady(long now){return ready(now)&&next==null&&!opportunity.positioning()&&strategy==Strategy.PRESSURE;}
        /** Phase 5 breaks out immediately without the usual interrupted-cast recovery. */
        protected final void resumeRestorationDecision(long now) {
            cancelPlan();
            opportunity.cancel(now);
            state = ShenronPhase1TacticalRules.State.OBSERVE;
            casts = 0;
            nextSample = until = now;
        }
        public double desiredRange(){return opportunity.range(strategy==Strategy.RECOVER?SAFE_HEAL_RANGE+2
                :strategy==Strategy.PRESSURE?ShenronPhase1TacticalRules.MELEE_SPACING:strategy==Strategy.TRAP?5.5:7);}

        public void observe(java.util.UUID id,Situation sample,ShenronCombatMemory.Habits memory,
                            boolean healing,boolean controlled,double angle,boolean busy,boolean counter,long now){
            if(id==null||sample==null||!Double.isFinite(sample.distance)||sample.distance>96
                    ||!Double.isFinite(sample.horizontal)||!Double.isFinite(sample.height)||!Double.isFinite(angle)){
                lostTarget(now);return;
            }
            if(!id.equals(target)){cancelPlan();opportunity.cancel(now);target=id;casts=0;nextSample=now;
                if(!busy){state=ShenronPhase1TacticalRules.State.APPROACH;until=Math.max(until,now+OBSERVE_TICKS);}}
            if(now<nextSample)return;nextSample=now+SAMPLE_TICKS;
            this.context=sample;this.habits=memory;this.controlled=controlled;this.counter=counter;
            if(!busy)opportunity.update(sample.distance,now);
            // Strategy belongs to the sampled context, not to a single deadline tick.
            // The scheduler may start a cast between two observation samples.
            strategy=choose(sample,memory,healing,counter);
            if(next!=null&&now>comboUntil)cancelPlan();
            if(busy){state=ShenronPhase1TacticalRules.State.ATTACK;return;}
            if(state==ShenronPhase1TacticalRules.State.ATTACK){interrupted(now);return;}
            if(now<until)return;
            state=sample.sight?ShenronPhase1TacticalRules.State.OBSERVE:ShenronPhase1TacticalRules.State.APPROACH;
        }
        public static Strategy choose(Situation s,ShenronCombatMemory.Habits h,boolean healing,boolean counter){
            Strategy best=Strategy.PRESSURE;double score=0;
            for(Strategy candidate:STRATEGIES){
                double weight=switch(candidate){
                    case PRESSURE -> PRESSURE_WEIGHT+(s.horizontal<=6?.2:0);
                    case ZONE_CONTROL -> !s.sight||s.airborne||s.distance>14?ZONE_WEIGHT:0;
                    case TRAP -> s.learned.dodges()>=2||Math.abs(h.lateralBias())>.4||h.retreating()>.4
                            ?TRAP_WEIGHT+Math.abs(h.lateralBias())*.4+h.retreating()*.4:0;
                    case PUNISH -> healing||s.blocking||h.still()>.55?PUNISH_WEIGHT+(healing?.6:0):0;
                    case COUNTER -> counter&&s.horizontal<=6.5?COUNTER_WEIGHT:0;
                    case RECOVER -> s.health<.65&&(s.shield<.35||s.health<.4)?RECOVER_WEIGHT+(1-s.health):0;
                    case REPOSITION -> s.horizontal<3&&s.shield<.3?REPOSITION_WEIGHT:0;
                };
                if(weight>score){score=weight;best=candidate;}
            }
            return best;
        }
        public boolean eligible(String skill,Situation s,boolean controlled,double angle,long now){
            if(!suitable(skill,s))return false;
            if((skill.equals("AREA_CURSE")||skill.equals("VOID_GRASP"))&&(now<controlReady||controlled))return false;
            return switch(skill){
                case "INHERITED_HEAL" -> s.health<1&&s.distance>=SAFE_HEAL_RANGE&&!controlled;
                case "INHERITED_SLASH" -> now>=slashReady&&s.sight&&s.distance<=12&&angle<=45;
                case "ABYSS_NOVA" -> s.sight&&s.horizontal<=5.8;
                case "VOID_GRASP" -> s.sight&&s.horizontal>=3&&s.horizontal<=7;
                case "GIANT_SWORD" -> s.sight&&!controlled&&now>=controlReady
                        &&(!s.moving||s.blocking||habits.still()>.55);
                case "COUNTER_BURST" -> counter;
                default -> true;
            };
        }
        public double weight(String skill,Situation s,long now){
            double factor=1;
            factor*=switch(strategy){
                case PRESSURE -> skill.equals("VOID_TELEPORT")||skill.equals("INHERITED_SLASH")?1.5:1;
                case ZONE_CONTROL -> skill.equals("DARK_METEOR")||skill.equals("SKY_LASERS")||skill.equals("AREA_CURSE")?2.2:.65;
                case TRAP -> skill.equals("DARK_METEOR")||skill.equals("VOID_GRASP")||skill.equals("ABYSS_NOVA")?2:.8;
                case PUNISH -> skill.equals("GIANT_SWORD")||skill.equals("SKY_LASERS")||skill.equals("INHERITED_SLASH")?1.8:1;
                case COUNTER -> skill.equals("COUNTER_BURST")?3:1;
                case RECOVER -> skill.equals("INHERITED_HEAL")?3:skill.equals("VOID_TELEPORT")?2.5:.65;
                case REPOSITION -> skill.equals("VOID_TELEPORT")?2:.75;
            };
            if(skill.equals("INHERITED_SLASH"))factor*=.55;
            if(skill.equals(last))factor*=.4;
            if(skill.equals(next)&&now<=comboUntil)factor*=3;
            if(skill.equals(opportunity.skill()))factor*=3;
            return factor;
        }
        public boolean plannedNova(){return "ABYSS_NOVA".equals(next)&&"VOID_GRASP".equals(last);}
        public void started(String skill,long now){
            if(next!=null&&!next.equals(skill))cancelPlan();
            if(skill.equals(next))next=null;
            state=ShenronPhase1TacticalRules.State.ATTACK;casts++;
            if(skill.equals("INHERITED_SLASH"))slashReady=now+SLASH_INTERVAL;
            if(skill.equals("VOID_GRASP")||skill.equals("AREA_CURSE"))controlReady=now+CONTROL_GRACE;
        }
        protected void plan(String name,String skill,long now){combo=name;next=skill;comboUntil=now+COMBO_TICKS;}
        public void finished(String skill,boolean completed,boolean landed,boolean reacted,long now){
            last=skill;
            if(!completed){interrupted(now);return;}
            if(skill.equals("VOID_GRASP")){
                if(landed)plan("MOVEMENT_TRAP","ABYSS_NOVA",now);else cancelPlan();
            }else if(next==null&&now>=comboReady){
                switch(skill){
                    case "DARK_METEOR" -> {if(reacted){plan("MOVEMENT_TRAP","VOID_GRASP",now);comboReady=now+COMBO_COOLDOWN;}}
                    case "SHADOW_CLONES" -> {plan("RANGED_COUNTER","VOID_TELEPORT",now);comboReady=now+COMBO_COOLDOWN;}
                    case "AREA_CURSE" -> {if(landed){plan("CURSE_WINDOW","SKY_LASERS",now);comboReady=now+COMBO_COOLDOWN;}}
                    case "SKY_LASERS" -> {if(landed){plan("HEAVY_RISK","GIANT_SWORD",now);comboReady=now+COMBO_COOLDOWN;}}
                    case "VOID_TELEPORT" -> {if(landed&&"RANGED_COUNTER".equals(combo))plan(combo,"INHERITED_SLASH",now);}
                    default -> cancelPlan();
                }
            }
            if(skill.equals("VOID_TELEPORT")&&landed&&"RANGED_COUNTER".equals(combo))plan(combo,"INHERITED_SLASH",now);
            if(skill.equals("VOID_TELEPORT")&&!landed)cancelPlan();
            if(skill.equals("SKY_LASERS")&&"CURSE_WINDOW".equals(combo)){
                cancelPlan();
                if(landed)plan("HEAVY_RISK","GIANT_SWORD",now);
            }
            if(skill.equals("INHERITED_SLASH")||skill.equals("GIANT_SWORD")||skill.equals("ABYSS_NOVA"))cancelPlan();
            // The previous cast already supplied its windup and execution window.
            // Reuse the sampled context for a prompt, fully gated director decision.
            state=ShenronPhase1TacticalRules.State.OBSERVE;
            until=now+recoveryAfter(skill);
            if(casts>=2)casts=0;
        }
        public void interrupted(long now){cancelPlan();casts=0;strategy=Strategy.REPOSITION;
            opportunity.cancel(now);
            state=ShenronPhase1TacticalRules.State.RECOVERY;until=now+RECOVERY_TICKS;}
    }
    /** Phase 3 specializes the existing lifecycle; casts, cooldowns and memory stay shared. */
    public static class Phase3 extends Phase2 {
        public enum Tactic { ANALYZE, ZONE_CONTROL, ENCIRCLE, PREDICT, PUNISH, COUNTER, RECOVER, REPOSITION }
        public static final int TACTIC_HOLD=60, EVIDENCE_TICKS=15, GROUP_INTERVAL=40,
                ROUTE_CACHE=10, REFLECT_TELEGRAPH=10, THROW_RECOVERY=36, CURSE_RECOVERY=90,
                MAX_PROJECTILES=88, MAX_TORNADOES=4;
        public static final double GRAB_RANGE=3.2, ESCAPE_DISTANCE=10, ROUTE_STEP=.5,
                TORNADO_LANE_OFFSET=7, BLACK_HOLE_OFFSET=6, ORB_LANE_OFFSET=8, ORB_ESCAPE_MARGIN=6.5;
        private Tactic tactic=Tactic.ANALYZE, candidate=Tactic.ANALYZE;
        private long candidateSince, tacticUntil;
        private java.util.UUID observedTarget;
        private boolean absorption, rangedPressure;
        public Tactic tactic(){return tactic;}
        public void evidence(boolean absorption,boolean rangedPressure){
            this.absorption=absorption;this.rangedPressure=rangedPressure;
        }
        @Override public void reset(){super.reset();observedTarget=null;tactic=candidate=Tactic.ANALYZE;
            candidateSince=tacticUntil=0;absorption=rangedPressure=false;}
        @Override public void lostTarget(long now){super.lostTarget(now);observedTarget=null;
            tactic=candidate=Tactic.ANALYZE;candidateSince=tacticUntil=now;absorption=rangedPressure=false;}
        @Override public void observe(java.util.UUID id,Situation s,ShenronCombatMemory.Habits h,
                boolean healing,boolean controlled,double angle,boolean busy,boolean counter,long now){
            super.observe(id,s,h,healing,controlled,angle,busy,counter,now);
            if(state()==ShenronPhase1TacticalRules.State.IDLE)return;
            if(!id.equals(observedTarget)){observedTarget=id;tactic=candidate=Tactic.ANALYZE;candidateSince=now;tacticUntil=now;}
            Tactic desired=s.health<.4?Tactic.RECOVER:rangedPressure?Tactic.COUNTER:
                    !s.sight||s.airborne||s.distance>18?Tactic.ZONE_CONTROL:
                    healing||s.blocking||h.still()>.6||absorption?Tactic.PUNISH:
                    Math.abs(h.lateralBias())>.45||s.learned.dodges()>=2?Tactic.PREDICT:
                    h.retreating()>.45?Tactic.ENCIRCLE:Tactic.ANALYZE;
            if(desired!=candidate){candidate=desired;candidateSince=now;}
            if(now>=tacticUntil&&now-candidateSince>=EVIDENCE_TICKS){tactic=candidate;tacticUntil=now+TACTIC_HOLD;}
        }
        public static boolean controlSkill(String skill){return switch(skill){
            case "THROAT_GRAB","AREA_CURSE","VOID_GRASP","BLACK_HOLE","VOID_ORB" -> true;
            default -> false;
        };}
        @Override public boolean eligible(String skill,Situation s,boolean controlled,double angle,long now){
            if(!super.eligible(skill,s,controlled,angle,now))return false;
            if(controlSkill(skill)&&(controlled||now<controlReady))return false;
            return switch(skill){
                case "THROAT_GRAB" -> s.sight&&s.distance<=GRAB_RANGE&&angle<=45;
                case "REFLECT_SHIELD" -> rangedPressure;
                case "ABSORPTION_PUNISH" -> absorption&&s.sight&&s.distance<=28;
                case "GIANT_ARROW" -> s.sight&&(s.distance>=9||s.airborne);
                case "VOID_ORB" -> s.sight&&s.distance>=12;
                case "RADIAL_SLASH" -> s.horizontal<=7||s.learned.dodges()>=2&&s.horizontal<=12;
                default -> true;
            };
        }
        @Override public double desiredRange(){return opportunity.range(tactic==Tactic.RECOVER?10:tactic==Tactic.ANALYZE?3:7);}
        @Override public boolean basicReady(long now){return ready(now)&&next==null&&!opportunity.positioning()
                &&(tactic==Tactic.ANALYZE||tactic==Tactic.PUNISH||tactic==Tactic.COUNTER);}
        @Override public void interrupted(long now){super.interrupted(now);tactic=Tactic.REPOSITION;tacticUntil=now+TACTIC_HOLD;}
        @Override public double weight(String skill,Situation s,long now){
            double weight=switch(tactic){
                case ZONE_CONTROL -> switch(skill){case "TORNADO_FIELD","BLACK_HOLE","VOID_ORB","GIANT_ARROW","PHASE3_BEAM","DARK_METEOR" -> 2.5;default -> .75;};
                case ENCIRCLE -> skill.equals("PHASE3_CLONES")||skill.equals("TORNADO_FIELD")?2.7:1;
                case PREDICT -> skill.equals("RADIAL_SLASH")||skill.equals("VOID_ORB")||skill.equals("AIR_SLASH_BARRAGE")?2.2:1;
                case PUNISH -> skill.equals("PHASE3_BEAM")||skill.equals("ABSORPTION_PUNISH")||skill.equals("THROAT_GRAB")?2.3:1;
                case COUNTER -> skill.equals("REFLECT_SHIELD")?3:skill.equals("VOID_TELEPORT")?2:1;
                case RECOVER -> skill.equals("INHERITED_HEAL")||skill.equals("VOID_TELEPORT")?3:.7;
                default -> 1;
            };
            if(s.airborne&&(skill.equals("GIANT_ARROW")||skill.equals("PHASE3_BEAM")||skill.equals("SKY_LASERS")))weight*=1.6;
            if(skill.equals("PHASE3_CLONES")&&tactic!=Tactic.RECOVER&&tactic!=Tactic.COUNTER)weight*=1.8;
            if(skill.equals("INHERITED_SLASH"))weight*=.5;
            if(skill.equals(last))weight*=.35;
            if(skill.equals(next)&&now<=comboUntil)weight*=3;
            return weight;
        }
        @Override public void started(String skill,long now){super.started(skill,now);
            if(controlSkill(skill))controlReady=now+CONTROL_GRACE;
        }
        @Override public void finished(String skill,boolean completed,boolean landed,boolean reacted,long now){
            String previousCombo=combo;boolean canOpen=now>=comboReady;
            super.finished(skill,completed,landed,reacted,now);
            if(!completed)return;
            // Follow-ups still pass selection and native gates; control escape windows stay explicit.
            switch(skill){
                case "PHASE3_CLONES" -> {cancelPlan();if(canOpen){plan("ENCIRCLE","TORNADO_FIELD",now);comboReady=now+COMBO_COOLDOWN;}}
                case "TORNADO_FIELD" -> {cancelPlan();if(landed&&"ENCIRCLE".equals(previousCombo))plan("ENCIRCLE","AIR_SLASH_BARRAGE",now);}
                case "THROAT_GRAB" -> {cancelPlan();controlReady=Math.max(controlReady,now+THROW_RECOVERY);
                    if(landed&&canOpen){plan("THROW","AIR_SLASH_BARRAGE",now);comboReady=now+COMBO_COOLDOWN;}}
                case "AREA_CURSE" -> controlReady=now+CURSE_RECOVERY;
                case "REFLECT_SHIELD" -> {if(landed&&canOpen&&absorption){plan("REFLECT_PUNISH","ABSORPTION_PUNISH",now);comboReady=now+COMBO_COOLDOWN;}}
                case "ABSORPTION_PUNISH" -> {if(landed&&"REFLECT_PUNISH".equals(previousCombo))plan("REFLECT_PUNISH","PHASE3_BEAM",now);}
                case "AIR_SLASH_BARRAGE","BLACK_HOLE" -> cancelPlan();
                default -> { }
            }
        }
    }
    /** Sovereign extends the shared lifecycle, observations and Phase-3 spatial policy. */
    public static final class Phase5 extends Phase3 {
        public enum Step { ANALYZE, PLAN, POSITION, EXECUTE, EVALUATE, ADAPT, RECOVER }
        private Step step=Step.ANALYZE;
        private final java.util.Map<String,Double> failures=new java.util.HashMap<>();
        private long decayAt, defenseUntil, defenseWindow;
        private int defenses;
        private boolean rage, healing;
        private double targetArmor;
        public void resumeAfterRestoration(long now) {
            resumeRestorationDecision(now);
            step = Step.EVALUATE;
        }
        public Step step(){return step;}
        public int[] defenseCooldowns(long now){return new int[]{defenses,(int)Math.max(0,defenseUntil-now),(int)Math.max(0,defenseWindow-now)};}
        public void restoreDefense(long now,int[] saved){if(saved.length==3){defenses=Math.max(0,Math.min(2,saved[0]));defenseUntil=now+Math.max(0,Math.min(120,saved[1]));defenseWindow=now+Math.max(0,Math.min(240,saved[2]));}}
        public void confirmedHit(String skill){failures.computeIfPresent(skill,(k,v)->Math.max(0,v-.75));}
        public void sovereignEvidence(boolean rage,boolean healing,double armor){this.rage=rage;this.healing=healing;targetArmor=armor;}
        @Override public void reset(){super.reset();failures.clear();step=Step.ANALYZE;decayAt=defenseUntil=defenseWindow=0;defenses=0;rage=healing=false;}
        @Override public void lostTarget(long now){super.lostTarget(now);step=Step.ANALYZE;}
        @Override public void observe(java.util.UUID id,Situation s,ShenronCombatMemory.Habits h,
                boolean healing,boolean controlled,double angle,boolean busy,boolean counter,long now){
            super.observe(id,s,h,healing,controlled,angle,busy,counter,now);
            if(id==null||s==null){step=Step.ANALYZE;return;}
            if(rage&&!busy&&(state()==ShenronPhase1TacticalRules.State.RECOVERY||state()==ShenronPhase1TacticalRules.State.REPOSITION
                    ||state()==ShenronPhase1TacticalRules.State.OBSERVE))until=Math.min(until,now+2);
            if(now>=decayAt){failures.replaceAll((k,v)->v*.8);decayAt=now+80;}
            if(busy)step=Step.EXECUTE;
            else if(step==Step.EVALUATE)step=Step.ADAPT;
            else if(state()==ShenronPhase1TacticalRules.State.RECOVERY)step=Step.RECOVER;
            else if(state()==ShenronPhase1TacticalRules.State.REPOSITION||!s.sight)step=Step.POSITION;
            else step=next==null?Step.PLAN:Step.POSITION;
        }
        @Override public boolean eligible(String skill,Situation s,boolean controlled,double angle,long now){
            if(!super.eligible(skill,s,controlled,angle,now))return false;
            if(rage&&(skill.equals("INHERITED_HEAL")||com.bich.shenron.combat.ShenronPhase5Rules.defense(skill)))return false;
            if(com.bich.shenron.combat.ShenronPhase5Rules.defense(skill)&&now<defenseUntil)return false;
            return switch(skill){
                case "INHERITED_SLASH" -> s.distance<=6&&angle<=45;
                case "INJURY_PUNCH" -> s.sight&&s.distance<=12&&!controlled&&controlOpen(now);
                case "REALITY_INVERSION" -> !controlled;
                case "RANDOM_TELEPORT" -> !controlled&&controlOpen(now);
                default -> true;
            };
        }
        @Override public double desiredRange(){return opportunity.range(rage?2.8:super.desiredRange());}
        @Override public boolean basicReady(long now){return !opportunity.positioning()&&(rage?ready(now):super.basicReady(now));}
        @Override public double weight(String skill,Situation s,long now){
            double weight=super.weight(skill,s,now)/(1+failures.getOrDefault(skill,0D));
            if(skill.equals(next)&&now<=comboUntil)weight*=2;
            if(rage)weight*=1+com.bich.shenron.combat.RealityRules.ragePower(skill)*2;
            if(healing&&skill.equals("REALITY_INVERSION"))weight*=4;
            else if(skill.equals("REALITY_INVERSION")&&(s.learned.ranged()>.35||targetArmor>=15))weight*=2;
            return weight;
        }
        @Override public void started(String skill,long now){super.started(skill,now);step=Step.EXECUTE;
            if(com.bich.shenron.combat.ShenronPhase5Rules.defense(skill)){
                if(now>=defenseWindow){defenses=0;defenseWindow=now+com.bich.shenron.combat.ShenronPhase5Rules.DEFENSE_WINDOW;}
                if(++defenses>=2)defenseUntil=now+com.bich.shenron.combat.ShenronPhase5Rules.DEFENSE_OPENING;
            }
        }
        @Override public void finished(String skill,boolean completed,boolean landed,boolean reacted,long now){
            String previous=combo;boolean mayOpen=now>=comboReady;
            super.finished(skill,completed,landed,reacted,now);
            String reflectedFollowUp = "REFLECT_PUNISH".equals(combo) ? next : null;
            cancelPlan();step=Step.EVALUATE;
            if(!completed)return;
            // Observed outcome only; delayed projectiles report through the shared hit callback.
            if(switch(skill){case "INHERITED_SLASH","THROAT_GRAB","INJURY_PUNCH","AIR_SLASH_BARRAGE","GIANT_ARROW","PHASE3_BEAM" -> true;default -> false;})
                failures.compute(skill,(key,count)->Math.clamp((count==null?0:count)+(landed?-.5:reacted?1D:.5),0,4));
            String follow=switch(skill){
                case "VOID_ORB" -> !landed?null:switch(previous==null?"":previous){
                    case "TIME" -> "PHASE3_BEAM";
                    case "MIRROR" -> null;
                    case "GRAVITY" -> "RADIAL_SLASH";
                    default -> "AIR_SLASH_BARRAGE";
                };
                case "AIR_SLASH_BARRAGE" -> !landed?null:"VORTEX".equals(previous)?"GIANT_ARROW":
                        "CHASE".equals(previous)?"INHERITED_SLASH":null;
                case "ABYSS_VORTEX" -> mayOpen&&landed?"AIR_SLASH_BARRAGE":null;
                case "BLACK_HOLE" -> mayOpen&&landed?"VOID_ORB":null;
                case "AREA_CURSE" -> mayOpen&&landed?"SKY_LASERS":null;
                case "SKY_LASERS" -> "CURSE_WINDOW".equals(previous)&&landed?"GIANT_SWORD":null;
                case "REFLECT_SHIELD","ABSORPTION_PUNISH" -> reflectedFollowUp;
                case "LINDVER_SHADOW" -> mayOpen&&landed?"TORNADO_FIELD":null;
                case "TORNADO_FIELD" -> "FORMATION".equals(previous)&&landed?"SKY_LASERS":null;
                case "TEMPORAL_DOMINION","PHASE5_MIRROR" -> mayOpen&&landed?"VOID_ORB":null;
                case "REALITY_INVERSION" -> mayOpen&&landed?"VOID_ORB":null;
                case "ORBITAL_SHIELDS" -> mayOpen&&landed?"RANDOM_TELEPORT":null;
                case "RANDOM_TELEPORT" -> "DEFENSE_BREAK".equals(previous)&&landed?"INJURY_PUNCH":null;
                default -> null;
            };
            if(follow!=null&&(mayOpen||previous!=null)){
                String name=previous!=null?previous:switch(skill){case "LINDVER_SHADOW" -> "FORMATION";case "TEMPORAL_DOMINION" -> "TIME";case "PHASE5_MIRROR" -> "MIRROR";case "ORBITAL_SHIELDS" -> "DEFENSE_BREAK";case "REALITY_INVERSION" -> "INVERT";case "BLACK_HOLE" -> "GRAVITY";case "ABYSS_VORTEX" -> "VORTEX";case "AREA_CURSE" -> "CURSE_WINDOW";case "REFLECT_SHIELD" -> "REFLECT_PUNISH";default -> "CHASE";};
                plan(name,follow,now);comboUntil=now+com.bich.shenron.combat.ShenronPhase5Rules.PLAN_TIMEOUT;
                if(mayOpen)comboReady=now+com.bich.shenron.combat.ShenronPhase5Rules.PLAN_COOLDOWN;
            }
            if(rage)until=now+com.bich.shenron.combat.ShenronPhase5Rules.RAGE_RECOVERY;
        }
    }
    // Shenron's internal phase IDs are 0 (Phase 1), 2, 3, 4, 5; ID 1 is Awakening.
    public static boolean enabled(int phase) { return phase == 0 || phase == 2 || phase == 3; }
    public record Situation(double distance, double horizontal, double height, boolean sight,
                            double health, double shield, boolean blocking, boolean moving,
                            boolean airborne, int nearbyEnemies,
                            ShenronCombatMemory.Profile learned, ShenronCombatMemory.Motion motion,
                            double facing, boolean clearCastSpace) {
        public Situation(double distance, double horizontal, double height, boolean sight,
                         double health, double shield, boolean blocking, boolean moving,
                         boolean airborne, int nearbyEnemies, ShenronCombatMemory.Profile learned) {
            this(distance, horizontal, height, sight, health, shield, blocking, moving, airborne,
                    nearbyEnemies, learned, ShenronCombatMemory.Motion.STILL, 0, true);
        }
        /** Preserve the signature used by older tactical tests/integrations. */
        public Situation(double distance, double horizontal, double height, boolean sight,
                         double health, double shield, boolean blocking, boolean moving,
                         boolean airborne, ShenronCombatMemory.Profile learned) {
            this(distance, horizontal, height, sight, health, shield, blocking,
                    moving, airborne, 1, learned);
        }
    }

    /** Additional spatial gates, applied after the existing phase/resource/cooldown gates. */
    public static boolean suitable(String skill, Situation s) {
        if (!Double.isFinite(s.distance) || !Double.isFinite(s.height)
                || !Double.isFinite(s.horizontal) || s.distance < 0 || s.horizontal < 0) return false;
        return switch (skill) {
            case "INHERITED_SLASH" -> s.sight && s.distance <= 28;
            case "SKY_LASERS", "SHADOW_CLONES" -> s.distance <= 32;
            case "AIR_SLASH_BARRAGE" -> s.sight && s.distance <= 42;
            case "GIANT_ARROW" -> s.sight && s.distance <= 48;
            case "PHASE3_BEAM" -> s.sight && s.distance <= 36;
            case "VOID_ORB" -> s.sight && s.distance <= 28;
            case "COUNTER_BURST" -> s.horizontal <= 6.5 && s.height >= -2.5 && s.height <= 3.5;
            case "DARK_METEOR" -> s.distance <= 32;
            case "VOID_TELEPORT" -> s.distance <= 24;
            case "AREA_CURSE" -> s.horizontal <= 15 && Math.abs(s.height) <= 15;
            case "ABYSS_NOVA" -> s.sight && s.horizontal <= 5.8 && s.height >= -2.5 && s.height <= 3.5;
            case "VOID_GRASP" -> s.sight && s.distance >= 3 && s.distance <= 12
                    && s.horizontal <= 7 && Math.abs(s.height) <= 3.5;
            case "THROAT_GRAB" -> s.sight && s.distance <= 28;
            case "GIANT_SWORD" -> s.sight && s.distance <= 24;
            case "TORNADO_FIELD" -> s.horizontal <= 21.5 && Math.abs(s.height) <= 12;
            case "RADIAL_SLASH" -> Math.abs(s.height) <= 4 && s.sight;
            case "BLACK_HOLE" -> s.sight && s.distance <= 36;
            default -> true;
        };
    }
    /** Multipliers act on the existing context-adjusted score, never replace the designer's points. */
    public static double utility(String skill, Situation s) {
        var m = s.learned;
        boolean dodging = m.dodges() >= 2;
        boolean blocking = s.blocking || m.blocking() >= 0.35;
        boolean flying = s.airborne || m.airborne() >= 0.55;
        boolean ranged = m.ranged() >= 0.35;
        double factor = switch (skill) {
            case "INHERITED_HEAL" -> s.health < 0.40 ? 1.8 : s.health < 0.65 ? 1.3 : 1;
            case "AREA_CURSE", "VOID_GRASP", "BLACK_HOLE" -> dodging || blocking ? 1.75 : 1;
            case "SKY_LASERS", "DARK_METEOR", "METEOR_SHOWER", "THUNDERSTORM" -> flying || dodging ? 1.6 : 1;
            case "GIANT_SWORD", "GIANT_ARROW" -> dodging || s.moving ? 0.55 : 1.2;
            case "REFLECT_SHIELD" -> ranged ? 1.8 : 0.65;
            case "VOID_TELEPORT", "RANDOM_TELEPORT" -> !s.sight || ranged || s.distance > 12 ? 1.7 : 1;
            case "THROAT_GRAB" -> blocking || dodging ? 1.5 : 1;
            case "ABYSS_NOVA", "RADIAL_SLASH", "COUNTER_BURST", "INJURY_PUNCH" -> s.horizontal <= 4 ? 1.5 : 1;
            case "AIR_SLASH_BARRAGE", "PHASE3_BEAM", "INHERITED_SLASH" -> flying || ranged ? 1.25 : 1;
            case "SHADOW_CLONES", "PHASE3_CLONES" -> s.shield < 0.3 || s.health < 0.5 ? 1.45 : 1;
            default -> 1;
        };
        // A crowd is a good reason to control space; a single opponent is not.
        if (s.nearbyEnemies >= 2 && switch (skill) {
            case "AREA_CURSE", "ABYSS_NOVA", "COUNTER_BURST", "TORNADO_FIELD",
                 "BLACK_HOLE", "SKY_LASERS", "RADIAL_SLASH", "ABYSS_VORTEX", "THUNDERSTORM", "METEOR_SHOWER" -> true;
            default -> false;
        }) factor *= 1.0D + Math.min(0.75D, 0.25D * (s.nearbyEnemies - 1));
        // A low shield should encourage safe control/recovery, not long casts
        // that leave Shenron surrounded without defensive options.
        if (s.shield < 0.30D) {
            if (skill.equals("VOID_TELEPORT") && (s.distance < 7 || !s.sight)) factor *= 1.35D;
            if (skill.equals("INHERITED_HEAL") || skill.equals("REFLECT_SHIELD")
                    || skill.equals("SHIELD_RESTORATION") || skill.equals("ORBITAL_SHIELDS")) factor *= 1.4D;
            if (skill.equals("THROAT_GRAB") && s.nearbyEnemies > 1) factor *= 0.65D;
        }
        if (!s.sight && (skill.equals("DARK_METEOR") || skill.equals("TORNADO_FIELD")))
            factor *= 1.35D;
        if (s.shield < 0.3 && (skill.equals("GIANT_SWORD") || skill.equals("GIANT_ARROW"))) factor *= 0.6;
        double crossing = Math.min(1, s.motion.lateral() * 3);
        double closing = Math.clamp(-s.motion.radial() * 4, 0, 1);
        double climbing = Math.clamp(Math.abs(s.motion.vertical()) * 3, 0, 1);
        double turning = Math.clamp((s.facing - 25) / 100, 0, 1);
        factor *= switch (skill) {
            case "GIANT_SWORD", "GIANT_ARROW", "ABYSS_SCYTHE" ->
                    (1 - .32 * crossing - .15 * turning) * (s.clearCastSpace ? 1 : .65);
            case "THROAT_GRAB", "INJURY_PUNCH" -> 1 + .22 * closing - .35 * turning;
            case "PHASE3_BEAM", "THUNDERSTORM" -> 1 + .35 * climbing;
            case "AIR_SLASH_BARRAGE", "VOID_ORB", "TORNADO_FIELD" -> 1 + .32 * crossing;
            case "COUNTER_BURST", "ABYSS_NOVA" -> 1 + .35 * closing;
            default -> 1;
        };
        return factor;
    }
    public static boolean canChain(int phase, int castPhase, boolean sameTarget, boolean ready,
                                   boolean stateValid, boolean interrupted, boolean landed,
                                   boolean suitable, long now, long expires) {
        return enabled(phase) && phase == castPhase && sameTarget && ready && stateValid
                && !interrupted && landed && suitable && now <= expires;
    }
    public static double desiredGroundRange(int phase, double shield, ShenronCombatMemory.Profile m) {
        if (m.ranged() >= 0.35) return phase == 0 ? 2.8 : 3.5;
        return phase == 0 ? 3.35 : shield < 0.3 ? 6.5 : 5.25;
    }
}
