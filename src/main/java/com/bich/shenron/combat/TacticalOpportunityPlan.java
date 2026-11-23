package com.bich.shenron.combat;

/** Bounded movement hint consumed by existing locomotion. Never starts a skill. */
public final class TacticalOpportunityPlan {
    private String skill;
    private double range, error;
    private long deadline, progressAt, retryAt, movementWaitUntil;
    public String skill(){return skill;}
    public boolean active(){return skill!=null;}
    public boolean positioning(){return active()&&!window();}
    public double range(double fallback){return active()&&range>0?range:fallback;}
    public boolean window(){return active()&&range<0;}
    public void prepareWindow(String name,long now){
        if(active()||now<retryAt)return;
        skill=name;range=-1;deadline=now+600;progressAt=now;error=0;
    }
    public boolean needsMovement(double distance,double height){
        return active()&&range>0&&(Math.abs(distance-range)>(range<=3?.35:1.3)
                ||range<=6&&Math.abs(height)>1);
    }
    public boolean waitForMovement(double distance,double height,long now){
        return now<movementWaitUntil&&needsMovement(distance,height);
    }
    public void reset(){skill=null;deadline=progressAt=retryAt=0;}
    public void cancel(long now){skill=null;retryAt=now+100;}
    public void committed(String name,long now){if(name.equals(skill))cancel(now);}
    public void update(double distance,long now){
        if(!active())return;
        if(window()){if(now>=deadline)cancel(now);return;}
        double current=Math.abs(distance-range);
        if(current<error-.5){error=current;progressAt=now;}
        if(now>=deadline||now-progressAt>=30)cancel(now);
    }
    public boolean prepare(String name,double desired,double distance,long now){
        if(active()||now<retryAt||!Double.isFinite(distance)||!Double.isFinite(desired)||desired<=0||Math.abs(distance-desired)<1)return false;
        skill=name;range=desired;error=Math.abs(distance-range);progressAt=now;deadline=now+70;
        movementWaitUntil=now+10;
        return true;
    }
}
